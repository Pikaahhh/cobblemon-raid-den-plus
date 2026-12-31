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

import java.util.*;

public final class BattleHeal {
    public static final String SNAPSHOT_KEY = "raid_den_plus.battle_heal";
    private static final int CHECK_TICKS = 5;
    private static final int JOIN_DELAY_TICKS = 40;
    private static final int START_TIMEOUT_TICKS = 200;
    private static final int STUCK_TIMEOUT_TICKS = 2400;
    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static final Map<UUID, Long> JOIN_CHECKS = new HashMap<>();
    private static long tick;

    private static final class Session {
        final long startedAt = tick;
        boolean entered;
        int idleTicks;

        Session(boolean entered) { this.entered = entered; }
    }

    public static void register() {
        CobblemonEvents.BATTLE_STARTED_PRE.subscribe(Priority.LOWEST, event -> {
            if (event.isCanceled()) return Unit.INSTANCE;
            try {
                onBattleStarted(event.getBattle());
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.error("Couldn't snapshot and heal for battle {}", event.getBattle().getBattleId(), e);
            }
            return Unit.INSTANCE;
        });

        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedInEvent.class,
                event -> JOIN_CHECKS.put(event.getEntity().getUUID(), tick + JOIN_DELAY_TICKS));
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> {
            JOIN_CHECKS.remove(event.getEntity().getUUID());
            SESSIONS.remove(event.getEntity().getUUID());
        });

        NeoForge.EVENT_BUS.addListener(ServerStoppingEvent.class, event -> {
            for (UUID id : List.copyOf(SESSIONS.keySet())) {
                ServerPlayer player = event.getServer().getPlayerList().getPlayer(id);
                if (player != null) tryRestore(player);
            }
            SESSIONS.clear();
            JOIN_CHECKS.clear();
        });
    }

    private static void onBattleStarted(PokemonBattle battle) {
        for (BattleActor actor : battle.getActors()) {
            if (!(actor instanceof PlayerBattleActor playerActor) || playerActor.getEntity() == null) continue;
            ServerPlayer player = playerActor.getEntity();
            if (SvRaidAccess.getRaidOf(player) == null) continue;
            startSession(player, true);
            // Some battles use a copy of the party
            for (BattlePokemon battlePokemon : playerActor.getPokemonList()) {
                if (battlePokemon.getEffectedPokemon() != battlePokemon.getOriginalPokemon()) battlePokemon.getEffectedPokemon().heal();
            }
        }
    }

    private static void startSession(ServerPlayer player, boolean entered) {
        if (SESSIONS.putIfAbsent(player.getUUID(), new Session(entered)) == null) snapshot(player);
        healParty(player);
    }

    public static void onRaidStart(ServerPlayer player) {
        try {
            startSession(player, false);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.error("Couldn't snapshot and heal {} for the raid", player.getName().getString(), e);
        }
    }

    public static void trySnapshot(ServerPlayer player) {
        try {
            snapshot(player);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.error("Couldn't snapshot {}'s party", player.getName().getString(), e);
        }
    }

    public static void healParty(ServerPlayer player) { getParty(player).forEach(Pokemon::heal); }
    public static void tryRestore(ServerPlayer player) {
        try {
            restore(player);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.error("Couldn't restore {}'s party, trying again when they next join", player.getName().getString(), e);
        }
    }

    private static List<Pokemon> getParty(ServerPlayer player) {
        List<Pokemon> party = new ArrayList<>();
        for (Pokemon pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) if (pokemon != null) party.add(pokemon);
        return party;
    }

    // Saved on the Pokemon so a crash doesn't lose it
    private static void snapshot(ServerPlayer player) {
        for (Pokemon pokemon : getParty(player)) {
            if (pokemon.getPersistentData().contains(SNAPSHOT_KEY)) continue;
            CompoundTag tag = new CompoundTag();
            tag.putInt("hp", pokemon.getCurrentHealth());
            tag.putInt("max", pokemon.getMaxHealth());
            PersistentStatusContainer status = pokemon.getStatus();
            tag.putString("status", status == null ? "" : status.getStatus().getName().toString());
            tag.putInt("statusSeconds", status == null ? 0 : status.getSecondsLeft());
            tag.putInt("faintedTimer", pokemon.getFaintedTimer());
            CompoundTag pp = new CompoundTag();
            for (Move move : pokemon.getMoveSet().getMoves()) pp.putInt(move.getName(), move.getCurrentPp());
            tag.put("pp", pp);
            tag.putLong("at", System.currentTimeMillis());
            pokemon.getPersistentData().put(SNAPSHOT_KEY, tag);
            pokemon.onChange(null);
        }
    }

    private static void tick(MinecraftServer server) {
        tick++;
        for (UUID id : List.copyOf(JOIN_CHECKS.keySet())) {
            if (JOIN_CHECKS.getOrDefault(id, Long.MAX_VALUE) > tick) continue;
            JOIN_CHECKS.remove(id);
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null && !SESSIONS.containsKey(id)) checkAfterJoin(player);
        }
        if (tick % CHECK_TICKS != 0) return;
        for (UUID id : List.copyOf(SESSIONS.keySet())) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null && !isOver(player, SESSIONS.get(id))) continue;
            SESSIONS.remove(id);
            if (player != null) tryRestore(player);
        }
    }

    private static boolean isRaiding(ServerPlayer player) {
        return BattleRegistry.getBattleByParticipatingPlayer(player) != null || SvRaidAccess.getRaidOf(player) != null;
    }

    private static boolean isOver(ServerPlayer player, Session session) {
        try {
            if (isRaiding(player)) {
                session.entered = true;
                session.idleTicks = 0;
                return false;
            }
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't check {}'s raid", player.getName().getString(), e);
            return false;
        }
        session.idleTicks += CHECK_TICKS;
        if (player.level().dimension().location().getNamespace().equals("cobblemonraiddens")) {
            return session.idleTicks >= STUCK_TIMEOUT_TICKS;
        }
        return session.entered || tick - session.startedAt >= START_TIMEOUT_TICKS;
    }

    private static void checkAfterJoin(ServerPlayer player) {
        try {
            if (SvRaidAccess.getRaidOf(player) != null) SESSIONS.put(player.getUUID(), new Session(true));
            else if (isRaiding(player)) JOIN_CHECKS.put(player.getUUID(), tick + JOIN_DELAY_TICKS);
            else restore(player);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.error("Couldn't check {}'s party on join", player.getName().getString(), e);
        }
    }

    private static void restore(ServerPlayer player) {
        List<Pokemon> allPokemon = getParty(player);
        for (PCBox box : Cobblemon.INSTANCE.getStorage().getPC(player).getBoxes()) allPokemon.addAll(box.getNonEmptySlots().values());
        for (Pokemon pokemon : allPokemon) {
            if (!pokemon.getPersistentData().contains(SNAPSHOT_KEY)) continue;
            CompoundTag tag = pokemon.getPersistentData().getCompound(SNAPSHOT_KEY);
            pokemon.getPersistentData().remove(SNAPSHOT_KEY);
            restore(pokemon, tag);
        }
    }

    private static void restore(Pokemon pokemon, CompoundTag tag) {
        int hp = getInt(tag, "hp", pokemon.getCurrentHealth());
        if (hp <= 0) {
            faint(pokemon);
            pokemon.setFaintedTimer(getInt(tag, "faintedTimer", pokemon.getFaintedTimer()));
        } else {
            // Pokemon can level up while they're healing so this keeps the same amount of HP missing
            int maxHealth = pokemon.getMaxHealth();
            pokemon.setCurrentHealth(Mth.clamp(hp + (maxHealth - getInt(tag, "max", maxHealth)), 1, Math.max(1, maxHealth)));
            String status = tag.getString("status");
            int seconds = getInt(tag, "statusSeconds", 0);
            if (status.isEmpty() || !(Statuses.getStatus(ResourceLocation.parse(status)) instanceof PersistentStatus savedStatus)) {
                pokemon.setStatus(null);
            } else if (seconds > 0) pokemon.setStatus(new PersistentStatusContainer(savedStatus, seconds));
            else pokemon.applyStatus(savedStatus);
        }

        CompoundTag pp = tag.getCompound("pp");
        for (Move move : pokemon.getMoveSet().getMoves()) {
            if (pp.contains(move.getName())) {
                move.setCurrentPp(Mth.clamp(getInt(pp, move.getName(), move.getCurrentPp()), 0, move.getMaxPp()));
            }
        }
        pokemon.onChange(null);
    }

    // setCurrentHealth would count it as fainting again and lower friendship
    private static void faint(Pokemon pokemon) {
        if (pokemon.getCurrentHealth() <= 0) return;
        if (pokemon.getEntity() != null) pokemon.recall();
        pokemon.setStatus(null);
        ((PokemonHealthAccessor) (Object) pokemon).raid_den_plus$setHealthField(0);
        pokemon.onChange(new HealthUpdatePacket(() -> pokemon, 0));
    }

    private static int getInt(CompoundTag tag, String key, int fallback) {
        if (tag.contains(key, Tag.TAG_ANY_NUMERIC)) return tag.getInt(key);
        return fallback;
    }
}
