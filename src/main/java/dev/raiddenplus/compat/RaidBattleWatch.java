package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.battles.actor.PlayerBattleActor;
import com.necro.raid.dens.common.raids.RaidInstance;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Restarts raid battles that have stalled, so a raider always gets their move menu back. Every EVERY ticks, each raid
 * battle with nothing playing is checked:
 * <ul>
 * <li>Output from Showdown that never reached the battle is read.</li>
 * <li>A battle that has ended in Showdown but not here is restarted after OVER ticks.</li>
 * <li>A player's battle that hasn't asked for a move for SILENT ticks is restarted, unless it is in a shared round, which
 *     RaidTurns watches.</li>
 * </ul>
 */
final class RaidBattleWatch {
    private static final int EVERY = 10, OVER = 60, SILENT = 300;
    /** When each battle was first seen stalled. */
    private static final Map<PokemonBattle, Long> SINCE = new WeakHashMap<>();
    private static long now;

    private RaidBattleWatch() {
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> SINCE.clear());
    }

    private static void tick(MinecraftServer server) {
        if (++now % EVERY != 0) return;
        for (RaidInstance raid : new ArrayList<>(SvRaidAccess.raids())) {
            if (!SvRaidAccess.ours(raid) || !SvRaidAccess.active(raid) || SvRaidAccess.finished(raid) || SvRaidAccess.hp(raid) <= 0
                    || SvRaidTimer.outOfTime(raid)) continue;
            for (PokemonBattle battle : new ArrayList<>(SvRaidAccess.battles(raid))) {
                try {
                    look(raid, battle);
                } catch (RuntimeException e) {
                    RaidDenPlus.LOGGER.warn("Couldn't check a raid battle", e);
                }
            }
        }
    }

    private static void look(RaidInstance raid, PokemonBattle battle) {
        if (battle.getEnded()) return;
        String lost = RaidShowdown.lost(battle.getBattleId().toString());
        if (lost.startsWith("unread")) {
            RaidDenPlus.LOGGER.warn("{}'s raid battle stopped being read from Showdown ({}), resuming it", who(battle), lost);
            SINCE.remove(battle);
            return;
        }
        PlayerBattleActor player = player(battle);
        boolean over = !lost.isEmpty();
        boolean silent = !over && player != null && battle.getTurn() >= 1 && !player.getMustChoose() && !RaidTurns.shared(battle);
        boolean playing = !battle.getDispatches().isEmpty() || !battle.getDispatchResult().canProceed();
        if (playing || !over && !silent) {
            SINCE.remove(battle);
            return;
        }
        Long since = SINCE.putIfAbsent(battle, now);
        if (since == null || now - since < (over ? OVER : SILENT)) return;
        SINCE.remove(battle);
        startOver(raid, battle, over ? "over in Showdown (" + lost + ") with its end never shown" : "no turn asked for in " + SILENT / 20 + " s");
    }

    /** Restarts a player's or helper's battle. */
    static void startOver(RaidInstance raid, PokemonBattle battle, String why) {
        SvRaidHelperBattle helper = SvRaidHelperBattle.of(battle);
        if (helper != null) {
            RaidDenPlus.LOGGER.warn("Restarting {}'s raid battle: {}", who(battle), why);
            helper.stop(why);
            return;
        }
        PlayerBattleActor actor = player(battle);
        ServerPlayer player = actor == null ? null : actor.getEntity();
        if (player == null || player.hasDisconnected()) return;
        SvRaidTimer.startOver(player, raid, battle, why);
    }

    private static @Nullable PlayerBattleActor player(PokemonBattle battle) {
        for (BattleActor actor : battle.getSide1().getActors()) if (actor instanceof PlayerBattleActor player) return player;
        return null;
    }

    private static String who(PokemonBattle battle) {
        SvRaidHelperBattle helper = SvRaidHelperBattle.of(battle);
        if (helper != null) return helper.side.getName().getString();
        PlayerBattleActor player = player(battle);
        return player == null ? battle.getBattleId().toString() : player.getName().getString();
    }
}
