package dev.raiddenplus.battleheal;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.moves.Move;
import com.cobblemon.mod.common.api.pokemon.status.Statuses;
import com.cobblemon.mod.common.api.storage.pc.PCBox;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.battles.actor.PlayerBattleActor;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.net.messages.client.pokemon.update.HealthUpdatePacket;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.status.PersistentStatus;
import com.cobblemon.mod.common.pokemon.status.PersistentStatusContainer;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battle.mixin.PokemonHealthAccessor;
import dev.raiddenplus.compat.SvRaidAccess;
import kotlin.Unit;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Heals raiders at the start and gives their party back as it was at the end. */
public final class BattleHeal {
    public static final String KEY = "raid_den_plus.battle_heal";
    static final int CHECK_TICKS = 5;
    static final int JOIN_TICKS = 40;
    static final int START_TICKS = 200;
    static final int STUCK_TICKS = 2400;
    private static final String DEN_NAMESPACE = "cobblemonraiddens";

    private static final class Session {
        final long started;
        boolean entered;
        int idle;

        Session(long started) {
            this.started = started;
        }
    }

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static final Map<UUID, Long> JOINED = new HashMap<>();
    private static long tick;

    public static void register() {
        CobblemonEvents.BATTLE_STARTED_PRE.subscribe(Priority.LOWEST, event -> {
            if (!event.isCanceled()) {
                try {
                    started(event.getBattle());
                } catch (RuntimeException e) {
                    RaidDenPlus.LOGGER.error("Couldn't snapshot and heal for battle {}", event.getBattle().getBattleId(), e);
                }
            }
            return Unit.INSTANCE;
        });
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedInEvent.class,
                event -> JOINED.put(event.getEntity().getUUID(), tick + JOIN_TICKS));
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> {
            UUID id = event.getEntity().getUUID();
            JOINED.remove(id);
            Session s = SESSIONS.remove(id);
            if (s != null) {
                RaidDenPlus.LOGGER.debug("{} logged out mid-raid, their party is put back when they next join",
                        event.getEntity().getName().getString());
            }
        });
        NeoForge.EVENT_BUS.addListener(ServerStoppingEvent.class, event -> {
            for (UUID id : List.copyOf(SESSIONS.keySet())) {
                ServerPlayer player = event.getServer().getPlayerList().getPlayer(id);
                if (player == null) continue;
                try {
                    restore(player, "the server is stopping");
                } catch (RuntimeException e) {
                    RaidDenPlus.LOGGER.warn("Couldn't restore {}'s party as the server stopped, it will be restored when they next join",
                            player.getName().getString(), e);
                }
            }
            SESSIONS.clear();
            JOINED.clear();
        });
    }

    private static void started(PokemonBattle battle) {
        for (BattleActor actor : battle.getActors()) {
            if (!(actor instanceof PlayerBattleActor side) || side.getEntity() == null) continue;
            ServerPlayer player = side.getEntity();
            if (SvRaidAccess.raidOf(player) == null) continue;
            UUID id = player.getUUID();
            if (!SESSIONS.containsKey(id)) {
                Session s = new Session(tick);
                s.entered = true;
                SESSIONS.put(id, s);
                snapshot(player);
            }
            heal(player, side, "raid battle");
        }
    }

    public static void raidStart(ServerPlayer player) {
        try {
            UUID id = player.getUUID();
            if (!SESSIONS.containsKey(id)) {
                SESSIONS.put(id, new Session(tick));
                snapshot(player);
            }
            heal(player, null, "raid (into the den)");
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.error("Couldn't snapshot and heal {} for the raid", player.getName().getString(), e);
        }
    }

    public static void snapshotOnly(ServerPlayer player) {
        try {
            snapshot(player);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.error("Couldn't snapshot {}'s party", player.getName().getString(), e);
        }
    }

    public static void healNow(ServerPlayer player) {
        heal(player, null, "Mega raid's battle");
    }

    public static void restoreNow(ServerPlayer player, String why) {
        try {
            restore(player, why);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.error("Couldn't restore {}'s party, trying again when they next join", player.getName().getString(), e);
        }
    }

    private static void snapshot(ServerPlayer player) {
        List<String> names = new ArrayList<>();
        int kept = 0;
        for (Pokemon pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) {
            if (pokemon == null) continue;
            if (pokemon.getPersistentData().contains(KEY)) {
                kept++;
                continue;
            }
            CompoundTag tag = new CompoundTag();
            tag.putInt("hp", pokemon.getCurrentHealth());
            tag.putInt("max", pokemon.getMaxHealth());
            PersistentStatusContainer status = pokemon.getStatus();
            tag.putString("status", status == null ? "" : status.getStatus().getName().toString());
            tag.putInt("statusSeconds", status == null ? 0 : status.getSecondsLeft());
            tag.putInt("faintedTimer", pokemon.getFaintedTimer());
            CompoundTag pp = new CompoundTag();
            for (Move move : pokemon.getMoveSet().getMoves()) {
                pp.putInt(move.getName(), move.getCurrentPp());
            }
            tag.put("pp", pp);
            tag.putLong("at", System.currentTimeMillis());
            pokemon.getPersistentData().put(KEY, tag);
            pokemon.onChange(null);
            names.add(describe(pokemon));
        }
        RaidDenPlus.LOGGER.debug("Snapshot of {}'s party for the raid: {}{}", player.getName().getString(), names,
                kept > 0 ? " (" + kept + " already had one, kept)" : "");
    }

    private static void heal(ServerPlayer player, @Nullable PlayerBattleActor side, String why) {
        int healed = 0;
        for (Pokemon pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) {
            if (pokemon == null) continue;
            pokemon.heal();
            healed++;
        }
        if (side != null) {
            for (BattlePokemon each : side.getPokemonList()) {
                if (each.getEffectedPokemon() != each.getOriginalPokemon()) each.getEffectedPokemon().heal();
            }
        }
        RaidDenPlus.LOGGER.debug("Healed {}'s party for the {} ({} Pokémon)", player.getName().getString(), why, healed);
    }

    private static void tick(MinecraftServer server) {
        tick++;
        if (!JOINED.isEmpty()) {
            for (Iterator<Map.Entry<UUID, Long>> it = JOINED.entrySet().iterator(); it.hasNext();) {
                Map.Entry<UUID, Long> due = it.next();
                if (due.getValue() > tick) continue;
                it.remove();
                ServerPlayer player = server.getPlayerList().getPlayer(due.getKey());
                if (player == null || SESSIONS.containsKey(due.getKey())) continue;
                joined(player);
            }
        }
        if (tick % CHECK_TICKS != 0 || SESSIONS.isEmpty()) return;
        for (Iterator<Map.Entry<UUID, Session>> it = SESSIONS.entrySet().iterator(); it.hasNext();) {
            Map.Entry<UUID, Session> entry = it.next();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null) {
                it.remove();
                continue;
            }
            String why;
            try {
                why = over(player, entry.getValue());
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.warn("Couldn't check {}'s raid", player.getName().getString(), e);
                why = null;
            }
            if (why == null) continue;
            it.remove();
            try {
                restore(player, why);
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.error("Couldn't restore {}'s party, trying again when they next join", player.getName().getString(), e);
            }
        }
    }

    private static @Nullable String over(ServerPlayer player, Session s) {
        PokemonBattle now = BattleRegistry.getBattleByParticipatingPlayer(player);
        if (now != null || SvRaidAccess.raidOf(player) != null) {
            s.entered = true;
            s.idle = 0;
            return null;
        }
        s.idle += CHECK_TICKS;
        boolean inDen = player.level().dimension().location().getNamespace().equals(DEN_NAMESPACE);
        if (inDen) return s.idle >= STUCK_TICKS ? "in the den with no raid for " + STUCK_TICKS / 20 + " s" : null;
        if (s.entered) return "left the raid";
        return tick - s.started >= START_TICKS ? "the raid never started" : null;
    }

    private static void joined(ServerPlayer player) {
        try {
            if (SvRaidAccess.raidOf(player) != null) {
                Session s = new Session(tick);
                s.entered = true;
                SESSIONS.put(player.getUUID(), s);
                RaidDenPlus.LOGGER.debug("{} joined while still in a raid, keeping their snapshot until it ends",
                        player.getName().getString());
                return;
            }
            if (BattleRegistry.getBattleByParticipatingPlayer(player) != null) {
                JOINED.put(player.getUUID(), tick + JOIN_TICKS);
                return;
            }
            restore(player, "back after a logout or crash mid-battle");
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.error("Couldn't check {}'s party on join", player.getName().getString(), e);
        }
    }

    static void restore(ServerPlayer player, String why) {
        List<String> names = new ArrayList<>();
        List<Pokemon> all = new ArrayList<>();
        for (Pokemon pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) {
            if (pokemon != null) all.add(pokemon);
        }
        for (PCBox box : Cobblemon.INSTANCE.getStorage().getPC(player).getBoxes()) {
            all.addAll(box.getNonEmptySlots().values());
        }
        for (Pokemon pokemon : all) {
            if (!pokemon.getPersistentData().contains(KEY)) continue;
            CompoundTag tag = pokemon.getPersistentData().getCompound(KEY);
            pokemon.getPersistentData().remove(KEY);
            put(pokemon, tag);
            names.add(describe(pokemon));
        }
        if (names.isEmpty()) return;
        RaidDenPlus.LOGGER.debug("Restored {}'s party to before the raid ({}): {}", player.getName().getString(), why, names);
    }

    private static void put(Pokemon pokemon, CompoundTag tag) {
        int hp = num(tag, "hp", pokemon.getCurrentHealth());
        if (hp <= 0) {
            faint(pokemon, num(tag, "faintedTimer", pokemon.getFaintedTimer()));
        } else {
            int max = pokemon.getMaxHealth();
            int target = Mth.clamp(hp + (max - num(tag, "max", max)), 1, Math.max(1, max));
            pokemon.setCurrentHealth(target);
            String status = str(tag, "status", "");
            PersistentStatus found = status.isEmpty() ? null
                    : (Statuses.getStatus(ResourceLocation.parse(status)) instanceof PersistentStatus p ? p : null);
            int seconds = num(tag, "statusSeconds", 0);
            if (found == null) {
                pokemon.setStatus(null);
            } else if (seconds > 0) {
                pokemon.setStatus(new PersistentStatusContainer(found, seconds));
            } else {
                pokemon.applyStatus(found);
            }
        }
        CompoundTag pp = tag.getCompound("pp");
        for (Move move : pokemon.getMoveSet().getMoves()) {
            if (pp.contains(move.getName())) {
                move.setCurrentPp(Mth.clamp(num(pp, move.getName(), move.getCurrentPp()), 0, move.getMaxPp()));
            }
        }
        pokemon.onChange(null);
    }

    private static void faint(Pokemon pokemon, int timer) {
        if (pokemon.getCurrentHealth() > 0) {
            if (pokemon.getEntity() != null) pokemon.recall();
            pokemon.setStatus(null);
            ((PokemonHealthAccessor) (Object) pokemon).raid_den_plus$setHealthField(0);
            pokemon.onChange(new HealthUpdatePacket(() -> pokemon, 0));
        }
        pokemon.setFaintedTimer(timer);
    }

    private static String describe(Pokemon pokemon) {
        PersistentStatusContainer status = pokemon.getStatus();
        return pokemon.getSpecies().getName() + " " + pokemon.getCurrentHealth() + "/" + pokemon.getMaxHealth() + " HP"
                + (status == null ? "" : " " + status.getStatus().getName().getPath());
    }

    private static String str(CompoundTag tag, String key, String fallback) {
        return tag.contains(key, Tag.TAG_STRING) ? tag.getString(key) : fallback;
    }

    private static int num(CompoundTag tag, String key, int fallback) {
        return tag.contains(key, Tag.TAG_ANY_NUMERIC) ? tag.getInt(key) : fallback;
    }
}
