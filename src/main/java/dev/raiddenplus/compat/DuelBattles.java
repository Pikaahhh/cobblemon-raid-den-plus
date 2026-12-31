package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.pokemon.stats.Stat;
import com.cobblemon.mod.common.battles.dispatch.BattleDispatch;
import com.cobblemon.mod.common.battles.dispatch.UntilDispatch;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.necro.raid.dens.common.raids.RaidInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.*;
import java.util.function.BooleanSupplier;

public final class DuelBattles {
    public static final class BattlePause {
        private static final class Wait {
            boolean isReleased;
        }

        private final RaidInstance raid;
        private final BooleanSupplier isOver;
        private final Map<PokemonBattle, Wait> waits = new WeakHashMap<>();

        public BattlePause(RaidInstance raid, BooleanSupplier isOver) {
            this.raid = raid;
            this.isOver = isOver;
        }

        private BattleDispatch createPause() {
            return battle -> {
                Wait wait = new Wait();
                if (!isOver.getAsBoolean()) waits.put(battle, wait);
                return new UntilDispatch(() -> wait.isReleased |= isOver.getAsBoolean());
            };
        }

        public void pauseAll() {
            for (PokemonBattle battle : getLiveBattles(raid)) if (!waits.containsKey(battle)) battle.dispatchToFront(createPause());
        }

        public boolean isPaused(PokemonBattle battle) { return waits.containsKey(battle); }

        public boolean areOthersIdle() {
            return getLiveBattles(raid).stream().allMatch(battle -> waits.containsKey(battle) || !RaidTurns.isBusy(battle));
        }

        public void playThenPause(PokemonBattle battle, Runnable action) {
            List<BattleDispatch> laterDispatches = new ArrayList<>(battle.getDispatches());
            battle.getDispatches().clear();
            try {
                action.run();
            } finally {
                battle.getDispatches().add(createPause());
                battle.getDispatches().addAll(laterDispatches);
                Wait wait = waits.remove(battle);
                if (wait != null) wait.isReleased = true;
            }
        }

        public void releaseAll() {
            for (Wait wait : waits.values()) wait.isReleased = true;
            waits.clear();
        }
    }

    public static void countTurns(RaidInstance raid) { MaxStorm.countTurns(raid); }

    public static List<PokemonBattle> getLiveBattles(RaidInstance raid) {
        return SvRaidAccess.getBattles(raid).stream().filter(battle -> !battle.getEnded()).toList();
    }

    // Shared battles stop at 1 HP
    public static boolean isBossBeaten(RaidInstance raid) {
        return raid.getCurrentHealth() <= (RaidTurns.isSharing(raid) ? 1.5f : 0);
    }

    public static void tellRaid(RaidInstance raid, Component line) {
        RaidMessages.tellRaid(raid, line, null, null);
    }

    public static void raiseBossStats(RaidInstance raid, PokemonBattle battle, List<Stat> stats, int stages) {
        if (!raid.canSync()) {
            for (Stat stat : stats) raid.getBattleState().bossSide.pokemon.boost(stat, stages);
        }
        ShowdownScripts.runInBattle(battle, "raise_boss_stats", stats.stream().map(Stat::getShowdownId).toList(), stages);
    }

    public static void matchBossStats(RaidInstance raid, PokemonBattle source) {
        List<String> otherBattles = getLiveBattles(raid).stream().filter(battle -> battle != source)
                .map(battle -> battle.getBattleId().toString()).toList();
        if (otherBattles.isEmpty()) return;
        RaidShowdown.runScript(ShowdownScripts.call("match_boss_stats", source.getBattleId().toString(), otherBattles, raid.canSync()));
    }

    public static Map<String, Integer> getBossStatStages(RaidInstance raid) {
        Map<String, Integer> statStages = new HashMap<>();
        raid.getBattleState().bossSide.pokemon.boosts.forEach((stat, stages) -> {
            if (stages != null && stages != 0) statStages.put(stat.getShowdownId(), stages);
        });
        return statStages;
    }

    public static void faintActivePokemon(PokemonBattle battle) {
        ShowdownScripts.runInBattle(battle, "faint_active");
    }

    public static void lookAtBoss(RaidInstance raid, Entity boss, float seconds) {
        for (ServerPlayer player : RaidCam.getWatchers(raid, boss)) RaidCam.lookAt(player, boss, seconds);
    }

    public static void filmMove(RaidInstance raid, PokemonEntity boss, List<PokemonEntity> targets, String move, float seconds) {
        int[] targetIds = targets.stream().mapToInt(Entity::getId).toArray();
        RaidCam.send(raid, boss, new RaidCam.Act(RaidCam.BOSS_MOVE, boss.getId(), -1, targetIds, move, false, "", seconds));
    }
}
