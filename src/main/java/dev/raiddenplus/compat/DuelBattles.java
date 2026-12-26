package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.pokemon.stats.Stat;
import com.cobblemon.mod.common.battles.dispatch.BattleDispatch;
import com.cobblemon.mod.common.battles.dispatch.UntilDispatch;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.necro.raid.dens.common.raids.RaidInstance;
import dev.raiddenplus.Packets;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.BooleanSupplier;

/** What the knock-out stages do to a Mega raid's regular battles: holding them, the log, the boss's stats and the last faints. */
public final class DuelBattles {
    private DuelBattles() {
    }

    public static final class Hold {
        private static final class Wait {
            boolean let;
        }

        private final RaidInstance raid;
        private final BooleanSupplier over;
        private final Map<PokemonBattle, Wait> in = new WeakHashMap<>();

        public Hold(RaidInstance raid, BooleanSupplier over) {
            this.raid = raid;
            this.over = over;
        }

        private BattleDispatch here() {
            return b -> {
                Wait wait = new Wait();
                if (!over.getAsBoolean()) in.put(b, wait);
                return new UntilDispatch(() -> wait.let |= over.getAsBoolean());
            };
        }

        public void all() {
            for (PokemonBattle battle : live(raid)) {
                if (!in.containsKey(battle)) battle.dispatchToFront(here());
            }
        }

        public boolean holds(PokemonBattle battle) {
            return in.containsKey(battle);
        }

        public boolean quiet() {
            for (PokemonBattle battle : live(raid)) {
                if (!in.containsKey(battle) && (!battle.getDispatches().isEmpty() || !battle.getDispatchResult().canProceed()))
                    return false;
            }
            return true;
        }

        public void through(PokemonBattle battle, Runnable gives) {
            List<BattleDispatch> later = new ArrayList<>(battle.getDispatches());
            battle.getDispatches().clear();
            try {
                gives.run();
            } finally {
                battle.getDispatches().add(here());
                battle.getDispatches().addAll(later);
                Wait wait = in.remove(battle);
                if (wait != null) wait.let = true;
            }
        }

        public void clear() {
            for (Wait wait : in.values()) {
                wait.let = true;
            }
            in.clear();
        }
    }

    public static void countTurns(RaidInstance raid) {
        MaxStorm.count(raid);
    }

    public static List<PokemonBattle> live(RaidInstance raid) {
        return SvRaidAccess.battles(raid).stream().filter(battle -> !battle.getEnded()).toList();
    }

    public static boolean beaten(RaidInstance raid) {
        return raid.getCurrentHealth() <= (RaidTurns.sharing(raid) ? 1.5f : 0);
    }

    public static void say(RaidInstance raid, Component line) {
        RaidTurns.tell(raid, line, null, null);
    }

    public static void raise(RaidInstance raid, PokemonBattle battle, List<Stat> stats, int stages) {
        StringBuilder script = new StringBuilder("let p = battle.sides[1].active[0], by; if (p && !p.fainted) { ");
        for (Stat stat : stats) {
            String id = stat.getShowdownId();
            script.append("by = p.boostBy({ ")
                    .append(id)
                    .append(": ")
                    .append(stages)
                    .append(" }); if (by) battle.add('-boost', p, '")
                    .append(id)
                    .append("', by); ");
            if (!raid.canSync()) raid.getBattleState().bossSide.pokemon.boost(stat, stages);
        }
        SvRaidShield.eval(battle, script.append("}").toString());
    }

    public static void even(RaidInstance raid, PokemonBattle like) {
        List<String> others = live(raid).stream().filter(battle -> battle != like).map(battle -> "'" + battle.getBattleId() + "'").toList();
        if (others.isEmpty()) return;
        RaidShowdown.run(
                "(() => { const at = id => { const s = battleMap.get(id), b = s && s.battle; return b && b.sides[1].active[0]; }, from = at('"
                        + like.getBattleId() + "'); " + "if (!from || " + raid.canSync()
                        + " && from.ability !== 'contrary') return 'even'; " + "for (const id of [" + String.join(",", others)
                        + "]) { const p = at(id); if (p) for (const s of ['atk', 'def', 'spa', 'spd', 'spe']) p.boosts[s] = from.boosts[s]; } return 'evened'; })()");
    }

    public static Map<String, Integer> stages(RaidInstance raid) {
        Map<String, Integer> out = new HashMap<>();
        raid.getBattleState().bossSide.pokemon.boosts.forEach((stat, stages) -> {
            if (stages != null && stages != 0) out.put(stat.getShowdownId(), stages);
        });
        return out;
    }

    public static void fell(PokemonBattle battle) {
        SvRaidShield.eval(battle,
                "for (let p of battle.sides[0].active) if (p && !p.fainted && p.hp) { p.damage(p.hp); battle.add('-damage', p, p.getHealth); } battle.faintMessages();");
    }

    public static void look(RaidInstance raid, Entity boss, float seconds) {
        for (ServerPlayer player : RaidCam.watchers(raid, boss)) {
            RaidCam.look(player, boss, seconds);
        }
    }

    public static void film(RaidInstance raid, PokemonEntity boss, List<PokemonEntity> on, String move, float seconds) {
        RaidCam.Act act = new RaidCam.Act(RaidCam.BOSS, boss.getId(), -1, on.stream().mapToInt(PokemonEntity::getId).toArray(), move, false,
                boss.getPokemon().getSpecies().getName(), seconds);
        for (ServerPlayer player : RaidCam.watchers(raid, boss)) {
            if (Packets.canSend(player, RaidCam.Act.TYPE)) PacketDistributor.sendToPlayer(player, act);
        }
    }
}
