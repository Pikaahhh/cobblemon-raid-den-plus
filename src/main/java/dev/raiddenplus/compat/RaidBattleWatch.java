package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.battles.actor.PlayerBattleActor;
import com.necro.raid.dens.common.raids.RaidInstance;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.WeakHashMap;

// Players get stuck with no move menu without this
final class RaidBattleWatch {
    private static final int CHECK_TICKS = 10;
    private static final int ENDED_WAIT_TICKS = 60;
    private static final int SILENT_WAIT_TICKS = 300;
    private static final Map<PokemonBattle, Long> STUCK_SINCE = new WeakHashMap<>();
    private static long currentTick;

    static void register() {
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> tick());
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> STUCK_SINCE.clear());
    }

    private static void tick() {
        if (++currentTick % CHECK_TICKS != 0) return;
        for (RaidInstance raid : SvRaidAccess.getRaids()) {
            if (!SvRaidAccess.isInOurDen(raid) || !SvRaidAccess.isActive(raid) || SvRaidAccess.getHealthShare(raid) <= 0
                    || SvRaidTimer.isOutOfTime(raid)) {
                continue;
            }
            for (PokemonBattle battle : SvRaidAccess.getBattles(raid)) {
                try {
                    checkBattle(raid, battle);
                } catch (RuntimeException e) {
                    RaidDenPlus.LOGGER.warn("Couldn't check a raid battle", e);
                }
            }
        }
    }

    private static void checkBattle(RaidInstance raid, PokemonBattle battle) {
        if (battle.getEnded()) return;

        String showdownProblem = RaidShowdown.findProblem(battle.getBattleId().toString());
        if (showdownProblem.startsWith("unread")) {
            RaidDenPlus.LOGGER.warn("{}'s raid battle stopped being read from Showdown ({}), resuming it", getRaiderName(battle),
                    showdownProblem);
            STUCK_SINCE.remove(battle);
            return;
        }

        PlayerBattleActor player = getPlayerActor(battle);
        boolean endedInShowdown = !showdownProblem.isEmpty();
        boolean silent = player != null && battle.getTurn() >= 1 && !player.getMustChoose() && !RaidTurns.isShared(battle);
        if (RaidTurns.isBusy(battle) || !endedInShowdown && !silent) {
            STUCK_SINCE.remove(battle);
            return;
        }
        Long stuckSince = STUCK_SINCE.putIfAbsent(battle, currentTick);
        if (stuckSince == null || currentTick - stuckSince < (endedInShowdown ? ENDED_WAIT_TICKS : SILENT_WAIT_TICKS)) return;
        STUCK_SINCE.remove(battle);
        restartBattle(raid, battle, endedInShowdown ? "over in Showdown (" + showdownProblem + ") with its end never shown"
                : "no turn asked for in " + SILENT_WAIT_TICKS / 20 + " s");
    }

    static void restartBattle(RaidInstance raid, PokemonBattle battle, String reason) {
        SvRaidHelperBattle helper = SvRaidHelperBattle.getHelperBattle(battle);
        if (helper != null) {
            RaidDenPlus.LOGGER.warn("Restarting {}'s raid battle: {}", getRaiderName(battle), reason);
            helper.stop(reason);
            return;
        }
        PlayerBattleActor actor = getPlayerActor(battle);
        ServerPlayer player = actor == null ? null : actor.getEntity();
        if (player != null && !player.hasDisconnected()) SvRaidTimer.restartBattle(player, raid, battle, reason);
    }

    private static @Nullable PlayerBattleActor getPlayerActor(PokemonBattle battle) {
        for (BattleActor actor : battle.getSide1().getActors()) if (actor instanceof PlayerBattleActor player) return player;
        return null;
    }

    private static String getRaiderName(PokemonBattle battle) {
        SvRaidHelperBattle helper = SvRaidHelperBattle.getHelperBattle(battle);
        BattleActor actor = helper == null ? getPlayerActor(battle) : helper.actor;
        if (actor == null) return battle.getBattleId().toString();
        return actor.getName().getString();
    }
}
