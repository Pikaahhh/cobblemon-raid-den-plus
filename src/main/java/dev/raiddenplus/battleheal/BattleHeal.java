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

/**
 * Raiders start fully healed and get their party back as it was when the raid ends, as in the main games.
 * <ul>
 * <li>Which battles: raid battles (Cobblemon Raid Dens, so our Tera and Max dens too: a battle whose player is a raid participant).
 *     Every other battle is left alone.</li>
 * <li>The start: each player's whole party is snapshotted (each Pokémon's HP and max HP, status and its time left, each move's PP, its
 *     fainted timer), then fully healed (Pokemon.heal: HP, status, PP; a cloned battle team's copies are healed too). The snapshot is
 *     stored on the Pokémon itself (persistentData, KEY), so it's saved in the same write as the heal and follows the Pokémon by UUID
 *     when it's reordered, moved to the PC or evolved. A Pokémon that already carries one isn't snapshotted again until it's
 *     restored.</li>
 * <li>A raid is one session of several battles. The snapshot is taken as the lobby sends the raider into the den
 *     (compat.SvRaidLobby.begin calls {@link #raidStart}), or at their first raid battle if they came in another way (Raid Dens' own
 *     join). Every later battle of the raid (the revival after a faint, SvRaidTimer) starts fully healed again and keeps the
 *     snapshot.</li>
 * <li>The end: once the raider is out of every battle, out of the raid (Raid Dens' participant) and out of Raid Dens' den dimension
 *     (back home after a win, out of time, Run, the lose screen, death), or after STUCK_TICKS in the den with no raid. Each Pokémon with
 *     a snapshot is then put back: its HP (plus whatever its max HP rose by from a level gained, never below 1 unless it was fainted),
 *     its fainted state (without the faint's friendship loss or events), status and PP. Everything else stays as the battle left it:
 *     EXP, levels, evolutions, EVs, friendship, held items. A Pokémon caught in the raid has no snapshot and is never touched.</li>
 * <li>A crash or logout mid-raid: the snapshots are on the saved Pokémon, so when the player next joins (JOIN_TICKS later, after
 *     SvRaidAccess.rejoined has taken them out of a raid they dropped out of) every Pokémon still carrying one in their party or PC is
 *     put back. A stopping server restores everyone in a session at once too; if Cobblemon saved first, the next join does it.</li>
 * </ul>
 */
public final class BattleHeal {
    /** The snapshot's key in each Pokémon's persistentData. */
    public static final String KEY = "raid_den_plus.battle_heal";
    /** How often sessions are checked; how long to wait after a join (for Cobblemon's party and Raid Dens' rejoin); how long a raid
     *  session waits for the raider to show up in Raid Dens' raid; and the longest stay in the den with no raid or battle before the
     *  party is put back anyway. */
    static final int CHECK_TICKS = 5, JOIN_TICKS = 40, START_TICKS = 200, STUCK_TICKS = 2400;
    private static final String DEN_NAMESPACE = "cobblemonraiddens";

    /** A raider whose party is snapshotted and healed. */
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
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> BattleHeal.tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedInEvent.class, event -> JOINED.put(event.getEntity().getUUID(), tick + JOIN_TICKS));
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> {
            UUID id = event.getEntity().getUUID();
            JOINED.remove(id);
            Session s = SESSIONS.remove(id);
            if (s != null) RaidDenPlus.LOGGER.debug("{} logged out mid-raid, their party is put back when they next join",
                    event.getEntity().getName().getString());
        });
        NeoForge.EVENT_BUS.addListener(ServerStoppingEvent.class, event -> {
            for (UUID id : List.copyOf(SESSIONS.keySet())) {
                ServerPlayer player = event.getServer().getPlayerList().getPlayer(id);
                if (player == null) continue;
                try {
                    restore(player, "the server is stopping");
                } catch (RuntimeException e) {
                    RaidDenPlus.LOGGER.warn("Couldn't restore {}'s party as the server stopped, it will be restored when they next join", player.getName().getString(), e);
                }
            }
            SESSIONS.clear();
            JOINED.clear();
        });
    }

    /** On BATTLE_STARTED_PRE (lowest priority, not cancelled): a raid battle snapshots (once a session) and heals every player in it.
     *  Other battles are left as Cobblemon has them. */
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

    /** Called by compat.SvRaidLobby.begin as this raider goes into the den, with the lobby's pick already in their party. Snapshots
     *  (once) and heals. */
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
            for (Move move : pokemon.getMoveSet().getMoves()) pp.putInt(move.getName(), move.getCurrentPp());
            tag.put("pp", pp);
            tag.putLong("at", System.currentTimeMillis());
            pokemon.getPersistentData().put(KEY, tag);
            pokemon.onChange(null);   // the store saves the snapshot even when the heal below changes nothing
            names.add(describe(pokemon));
        }
        RaidDenPlus.LOGGER.debug("Snapshot of {}'s party for the raid: {}{}", player.getName().getString(), names,
                kept > 0 ? " (" + kept + " already had one, kept)" : "");
    }

    /** Fully heals the whole party, and the battle team's copies when the battle cloned it. */
    private static void heal(ServerPlayer player, @Nullable PlayerBattleActor side, String why) {
        int healed = 0;
        for (Pokemon pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) {
            if (pokemon == null) continue;
            pokemon.heal();
            healed++;
        }
        if (side != null) {
            for (BattlePokemon each : side.getPokemonList()) if (each.getEffectedPokemon() != each.getOriginalPokemon()) each.getEffectedPokemon().heal();
        }
        RaidDenPlus.LOGGER.debug("Healed {}'s party for the {} ({} Pokémon)", player.getName().getString(), why, healed);
    }

    private static void tick(MinecraftServer server) {
        tick++;
        if (!JOINED.isEmpty()) {
            for (Iterator<Map.Entry<UUID, Long>> it = JOINED.entrySet().iterator(); it.hasNext(); ) {
                Map.Entry<UUID, Long> due = it.next();
                if (due.getValue() > tick) continue;
                it.remove();
                ServerPlayer player = server.getPlayerList().getPlayer(due.getKey());
                if (player == null || SESSIONS.containsKey(due.getKey())) continue;
                joined(player);
            }
        }
        if (tick % CHECK_TICKS != 0 || SESSIONS.isEmpty()) return;
        for (Iterator<Map.Entry<UUID, Session>> it = SESSIONS.entrySet().iterator(); it.hasNext(); ) {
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

    /** Why the session is over (the restore's reason), or null while it goes on. */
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

    /** JOIN_TICKS after a join: a raid they're still in carries on with its snapshot; otherwise anything left from a crash or logout
     *  is put back. */
    private static void joined(ServerPlayer player) {
        try {
            if (SvRaidAccess.raidOf(player) != null) {
                Session s = new Session(tick);
                s.entered = true;
                SESSIONS.put(player.getUUID(), s);
                RaidDenPlus.LOGGER.debug("{} joined while still in a raid, keeping their snapshot until it ends", player.getName().getString());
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

    /** Puts every Pokémon of theirs (party, then PC) that has a snapshot back to it, and drops the snapshot. */
    static void restore(ServerPlayer player, String why) {
        List<String> names = new ArrayList<>();
        List<Pokemon> all = new ArrayList<>();
        for (Pokemon pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) if (pokemon != null) all.add(pokemon);
        for (PCBox box : Cobblemon.INSTANCE.getStorage().getPC(player).getBoxes()) all.addAll(box.getNonEmptySlots().values());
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
            PersistentStatus found = status.isEmpty() ? null : (Statuses.getStatus(ResourceLocation.parse(status)) instanceof PersistentStatus p ? p : null);
            int seconds = num(tag, "statusSeconds", 0);
            if (found == null) pokemon.setStatus(null);
            else if (seconds > 0) pokemon.setStatus(new PersistentStatusContainer(found, seconds));
            else pokemon.applyStatus(found);
        }
        CompoundTag pp = tag.getCompound("pp");
        for (Move move : pokemon.getMoveSet().getMoves()) {
            if (pp.contains(move.getName())) move.setCurrentPp(Mth.clamp(num(pp, move.getName(), move.getCurrentPp()), 0, move.getMaxPp()));
        }
        pokemon.onChange(null);
    }

    /** Faints it again as it was before the battle, without what a new faint brings (friendship loss, the faint event, damage progress
     *  reset): the HP is set directly and the client told. */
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
