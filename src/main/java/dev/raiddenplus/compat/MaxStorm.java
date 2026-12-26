package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.necro.raid.dens.common.raids.RaidInstance;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.dev.DevCommands;
import net.minecraft.commands.Commands;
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

/** Sword's Max Raid storm for Max dens, in place of the Tera raid's timer and shield. */
final class MaxStorm {
    static final int TURNS = 10;
    static final int FAINTS = 4;
    private static final int FULL = 2000;
    private static final int CHECK = 4;
    private static final int STAND_IN_SAME = 20;
    private static final float[] LINES_AT = {0.3f, 0.6f, 0.8f};
    private static final String KEY = "raid_den_plus.max_raid.";

    private static final class Raid {
        int gone, faints, lines;
        int stood;
        long stoodAt = -1000;
        final Map<UUID, Integer> before = new HashMap<>();
        final Map<UUID, PokemonBattle> battle = new HashMap<>();
        final Map<UUID, Integer> turn = new HashMap<>();
        final Set<PokemonBattle> counted = Collections.newSetFromMap(new WeakHashMap<>());
    }

    private static final Map<RaidInstance, Raid> RAIDS = new WeakHashMap<>();
    private static boolean held;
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
            held = false;
        });
        DevCommands.register(dev -> dev.then(Commands.literal("raidstorm")
                .then(Commands.literal("hold").executes(c -> hold(true)))
                .then(Commands.literal("free").executes(c -> hold(false)))));
    }

    private static int hold(boolean on) {
        held = on;
        RaidDenPlus.LOGGER.debug("Max raids {}", on ? "never run out of turns or faints" : "run out of turns and faints");
        return 1;
    }

    private static Raid of(RaidInstance raid) {
        return RAIDS.computeIfAbsent(raid, k -> new Raid());
    }

    static void battleAdded(RaidInstance raid) {
        if (SvRaidAccess.maxTime(raid) > 0) return;
        SvRaidAccess.initTimer(raid, FULL / 20);
        SvRaidAccess.scaleHealth(raid, MaxRaids.HP);
        of(raid);
        RaidDenPlus.LOGGER.debug("Max raid of {} stars: {} turns, {} faints, {} HP", SvRaidAccess.stars(raid), TURNS, FAINTS,
                Math.round(SvRaidAccess.maxHealth(raid)));
    }

    private static void tick(MinecraftServer server) {
        now++;
        Set<UUID> inOne = new HashSet<>();
        for (RaidInstance raid : SvRaidAccess.raids()) {
            try {
                if (!MaxRaids.isMax(raid) || !SvRaidAccess.active(raid) || SvRaidTimer.outOfTime(raid) || SvRaidAccess.maxTime(raid) <= 0)
                    continue;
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

    private static float gone(Raid r) {
        return Math.min(held ? 0.95f : 1, Math.max(r.gone / (float) TURNS, r.faints / (float) FAINTS));
    }

    private static int left(Raid r) {
        float gone = gone(r);
        return gone >= 1 ? 0 : Math.max(20, Math.round(FULL * (1 - gone)));
    }

    static void count(RaidInstance raid) {
        count(raid, of(raid));
    }

    private static void count(RaidInstance raid, Raid r) {
        List<PokemonBattle> battles = SvRaidAccess.battles(raid);
        if (RaidTurns.sharing(raid)) {
            for (PokemonBattle over : r.battle.values()) {
                if (over.getEnded()) r.counted.add(over);
            }
            for (ServerPlayer player : SvRaidAccess.players(raid)) {
                for (PokemonBattle battle : battles) {
                    if (battle.getEnded() || battle.getActor(player) == null) continue;
                    int had = Math.max(0, battle.getTurn() - 1);
                    r.battle.put(player.getUUID(), battle);
                    r.turn.put(player.getUUID(), had);
                    r.before.put(player.getUUID(), r.gone - had);
                }
            }
            grow(raid, r);
            return;
        }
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
            for (PokemonBattle battle : battles) {
                if (!battle.getEnded() && battle.getActor(player) != null) on = battle;
            }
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

    static void roundOver(RaidInstance raid) {
        Raid r = of(raid);
        r.gone++;
        RaidDenPlus.LOGGER.debug("Max raid turn {} of {}, boss at {}%", r.gone, TURNS, Math.round(SvRaidAccess.hp(raid) * 100));
    }

    static int turn(RaidInstance raid, PokemonBattle battle, int own) {
        Raid r = of(raid);
        if (RaidTurns.sharing(raid)) return r.gone + (RaidTurns.playing(raid) && !RaidTurns.shared(battle) ? 2 : 1);
        for (Map.Entry<UUID, PokemonBattle> each : r.battle.entrySet()) {
            if (each.getValue() == battle) return r.before.getOrDefault(each.getKey(), 0) + own;
        }
        return r.gone + own;
    }

    static int passed(RaidInstance raid) {
        Raid r = RAIDS.get(raid);
        return r == null ? 0 : r.gone + r.stood;
    }

    static int back(RaidInstance raid) {
        return passed(raid) + (RaidTurns.sharing(raid) && !RaidTurns.playing(raid) ? 1 : 2);
    }

    static void standIn(RaidInstance raid, String why) {
        Raid r = of(raid);
        if (now - r.stoodAt < STAND_IN_SAME) return;
        r.stoodAt = now;
        r.stood++;
        RaidDenPlus.LOGGER.debug("Max raid: a stand-in turn ({}; {} so far)", why, r.stood);
    }

    static void fainted(RaidInstance raid) {
        Raid r = of(raid);
        r.faints++;
        RaidDenPlus.LOGGER.debug("Max raid faint {} of {}", r.faints, FAINTS);
        grow(raid, r);
    }

    private static void grow(RaidInstance raid, Raid r) {
        if (!MaxRaids.isMax(raid)) return;
        int lines = 0;
        for (float at : LINES_AT) {
            if (gone(r) >= at) lines++;
        }
        if (lines <= r.lines || gone(r) >= 1) return;
        r.lines = lines;
        SvRaidShield.say(raid, Component.translatable(KEY + "storm_" + lines));
    }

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
