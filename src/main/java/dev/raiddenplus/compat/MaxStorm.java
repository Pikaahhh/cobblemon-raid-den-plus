package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.necro.raid.dens.common.raids.RaidInstance;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Sword's Max Raid storm for Max dens (MaxRaids), in place of the Tera raid's timer and shield. The raid ends after TURNS turns,
 * counted for whichever player has had the most (a new battle after a faint keeps counting), or after FAINTS knocked-out Pokémon,
 * helpers' included, as with Sword's NPC partners. Raid Dens' own timer holds what's left, so SvRaidTimer ends the raid as if out of
 * time, and the HUD's second bar shows it. Sword's warning lines appear as the storm grows. A Max raid has no barrier: the raiders
 * are sent the Tera shield's state with no pieces.
 */
final class MaxStorm {
    static final int TURNS = 10, FAINTS = 4;
    /** Raid Dens' timer for a full bar, in ticks. */
    private static final int FULL = 2000;
    private static final int CHECK = 4;
    /** Stand-in turns this many ticks apart or less count as one, for when several raiders wait at once. */
    private static final int STAND_IN_SAME = 20;
    /** How far through the storm each warning line appears. */
    private static final float[] LINES_AT = {0.3f, 0.6f, 0.8f};
    private static final String KEY = "raid_den_plus.max_raid.";

    private static final class Raid {
        int gone, faints, lines;
        /** Stand-in turns so far, and the tick of the last. */
        int stood;
        long stoodAt = -1000;
        /** Per player: turns used in their finished battles, their current battle, and its turns. */
        final Map<UUID, Integer> before = new HashMap<>();
        final Map<UUID, PokemonBattle> battle = new HashMap<>();
        final Map<UUID, Integer> turn = new HashMap<>();
        /** Finished battles whose last turn has been counted. */
        final Set<PokemonBattle> counted = Collections.newSetFromMap(new WeakHashMap<>());
    }

    private static final Map<RaidInstance, Raid> RAIDS = new WeakHashMap<>();
    private static final Map<UUID, SvRaidShield.State> SENT = new HashMap<>();
    private static long now;

    private MaxStorm() {
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> MaxRaids.tickDenSizes());
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> {
            RAIDS.clear();
            SENT.clear();
        });
    }

    private static Raid of(RaidInstance raid) {
        return RAIDS.computeIfAbsent(raid, k -> new Raid());
    }

    /** Called for the raid's first battle: sets up its timer, which tick() then controls, and scales its HP. */
    static void battleAdded(RaidInstance raid) {
        if (SvRaidAccess.maxTime(raid) > 0) return;
        SvRaidAccess.initTimer(raid, FULL / 20);
        SvRaidAccess.scaleHealth(raid, MaxRaids.HP);
        of(raid);
        RaidDenPlus.LOGGER.debug("Max raid of {} stars: {} turns, {} faints, {} HP", SvRaidAccess.stars(raid), TURNS, FAINTS, Math.round(SvRaidAccess.maxHealth(raid)));
    }

    private static void tick(MinecraftServer server) {
        now++;
        Set<UUID> inOne = new HashSet<>();
        for (RaidInstance raid : SvRaidAccess.raids()) {
            try {
                if (!MaxRaids.isMax(raid) || !SvRaidAccess.active(raid) || SvRaidTimer.outOfTime(raid) || SvRaidAccess.maxTime(raid) <= 0) continue;
                Raid r = of(raid);
                count(raid, r);
                SvRaidAccess.setTime(raid, left(r));
                for (ServerPlayer player : SvRaidAccess.players(raid)) {
                    inOne.add(player.getUUID());
                    if (now % CHECK == 0) sync(player, raid);
                }
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.warn("Max raid tick failed", e);
            }
        }
        for (UUID id : List.copyOf(SENT.keySet())) {
            if (inOne.contains(id)) continue;
            SENT.remove(id);
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null) send(player, new SvRaidShield.State(0, 0, 0, false, -1));
        }
    }

    /** How far through the storm the raid is, 0 to 1. */
    private static float gone(Raid r) {
        return Math.min(1, Math.max(r.gone / (float) TURNS, r.faints / (float) FAINTS));
    }

    /** The time to give Raid Dens' timer: what's left of the bar. 0 blows everyone out. */
    private static int left(Raid r) {
        float gone = gone(r);
        return gone >= 1 ? 0 : Math.max(20, Math.round(FULL * (1 - gone)));
    }

    /** Counts the raid's turns: the most any player has had across their finished battles and the current one. A running battle
     *  counts the turns it has finished (its turn number less the one being chosen). A finished battle also counts its last turn,
     *  which was played out (the boss's move and the knock-out); otherwise a lone raider's faint would give them a free turn. */
    private static void count(RaidInstance raid, Raid r) {
        List<PokemonBattle> battles = SvRaidAccess.battles(raid);
        for (Map.Entry<UUID, PokemonBattle> was : r.battle.entrySet()) {
            PokemonBattle over = was.getValue();
            if (over == null || !over.getEnded() || !r.counted.add(over)) continue;
            int had = r.turn.getOrDefault(was.getKey(), 0);
            r.turn.put(was.getKey(), Math.max(had, over.getTurn()));
            if (over.getTurn() > had) {
                RaidDenPlus.LOGGER.debug("A battle of the Max raid is over in its turn {}: that turn counted too", over.getTurn());
            }
            int gone = r.before.getOrDefault(was.getKey(), 0) + r.turn.get(was.getKey());
            if (gone <= r.gone) continue;
            r.gone = gone;
            RaidDenPlus.LOGGER.debug("Max raid turn {} of {}, boss at {}%", r.gone, TURNS, Math.round(SvRaidAccess.hp(raid) * 100));
        }
        for (ServerPlayer player : SvRaidAccess.players(raid)) {
            UUID id = player.getUUID();
            PokemonBattle on = null;
            for (PokemonBattle battle : battles) if (!battle.getEnded() && battle.getActor(player) != null) on = battle;
            if (on == null) continue;
            if (r.battle.get(id) != on) {
                r.before.merge(id, r.turn.getOrDefault(id, 0), Integer::sum);
                r.battle.put(id, on);
                r.turn.put(id, 0);
            }
            r.turn.put(id, Math.max(0, on.getTurn() - 1));
            int gone = r.before.getOrDefault(id, 0) + r.turn.get(id);
            if (gone <= r.gone) continue;
            r.gone = gone;
            RaidDenPlus.LOGGER.debug("Max raid turn {} of {}, boss at {}%", r.gone, TURNS, Math.round(SvRaidAccess.hp(raid) * 100));
        }
        grow(raid, r);
    }

    static int turns(RaidInstance raid) {
        Raid r = RAIDS.get(raid);
        return r == null ? 0 : r.gone;
    }

    /** The turns passed for revivals: the turns used plus the stand-in ones. */
    static int passed(RaidInstance raid) {
        Raid r = RAIDS.get(raid);
        return r == null ? 0 : r.gone + r.stood;
    }

    /**
     * Counts a turn that passed with every raider knocked out. It brings revivals closer but doesn't use up one of the
     * raid's TURNS.
     */
    static void standIn(RaidInstance raid, String why) {
        Raid r = of(raid);
        if (now - r.stoodAt < STAND_IN_SAME) return;
        r.stoodAt = now;
        r.stood++;
        RaidDenPlus.LOGGER.debug("Max raid: a stand-in turn ({}; {} so far)", why, r.stood);
    }

    /** Called when a player's or helper's Pokémon faints. */
    static void fainted(RaidInstance raid) {
        Raid r = of(raid);
        r.faints++;
        RaidDenPlus.LOGGER.debug("Max raid faint {} of {}", r.faints, FAINTS);
        grow(raid, r);
    }

    private static void grow(RaidInstance raid, Raid r) {
        int lines = 0;
        for (float at : LINES_AT) if (gone(r) >= at) lines++;
        if (lines <= r.lines || gone(r) >= 1) return;
        r.lines = lines;
        SvRaidShield.say(raid, Component.translatable(KEY + "storm_" + lines));
    }

    /** Sends the Tera shield's packet with no barrier pieces, so the raiders' HUD shows a Max raid's bars. */
    private static void sync(ServerPlayer player, RaidInstance raid) {
        PokemonEntity boss = SvRaidAccess.boss(raid);
        SvRaidShield.State state = new SvRaidShield.State(0, 0, 1, false, boss == null ? -1 : boss.getId());
        if (state.equals(SENT.get(player.getUUID()))) return;
        SENT.put(player.getUUID(), state);
        send(player, state);
    }

    private static void send(ServerPlayer player, SvRaidShield.State state) {
        if (Packets.canSend(player, SvRaidShield.State.TYPE)) PacketDistributor.sendToPlayer(player, state);
    }
}
