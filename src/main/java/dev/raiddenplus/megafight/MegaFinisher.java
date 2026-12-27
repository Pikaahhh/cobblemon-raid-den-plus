package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.api.moves.Move;
import com.cobblemon.mod.common.api.moves.animations.ActionEffectTimeline;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import net.minecraft.util.Mth;

import java.util.List;

/** The move a boss ends a regular battle with at the last knock-out. */
final class MegaFinisher {
    static final double HIT = BattleMove.HIT;
    private static final String NONE = "hyperbeam";

    private MegaFinisher() {
    }

    static String of(MegaFight fight) {
        ZaMoves.Move own = fight.finisher();
        if (own != null) return own.id();
        Move best = null;
        for (Move m : fight.boss.entity.getPokemon().getMoveSet().getMoves()) {
            if (m.getPower() > 0 && (best == null || m.getPower() > best.getPower())) best = m;
        }
        return best == null ? NONE : best.getName();
    }

    static double plays(PokemonEntity boss, String move, List<PokemonEntity> on) {
        if (on.isEmpty()) return 0.5;
        ActionEffectTimeline own = MoveFx.own(move, boss);
        if (own != null) {
            MoveFx.whole(own, move, boss, on);
            return Mth.clamp(MoveFx.reaches(own, move, boss, on.getFirst()), 0.4, 4);
        }
        BattleMove look = BattleMoveTable.get(move);
        double hit = HIT;
        if (look != null) {
            for (PokemonEntity each : on) {
                hit = Math.max(hit, look.hitAt(BattleMoves.gap(boss, each)));
            }
        }
        ActionEffectTimeline plays = MoveFx.generic(move, hit - HIT, look);
        boolean shown = BattleMoves.shown(move, boss);
        if (plays != null) {
            MoveFx.whole(shown && MoveSounds.hasHitSound(move, "") ? BattleMoves.withoutSounds(plays) : plays, move, boss, on);
        }
        if (shown) {
            BattleMoves.send(boss,
                    new BattleMoves.Used(move, boss.getId(), on.stream().map(PokemonEntity::getId).toList(),
                            on.stream().map(each -> BattleStage.Result.HIT.ordinal()).toList(), on.getFirst().getId(), UserPath.WHOLE,
                            (float) hit, 0, ""));
        }
        return hit;
    }
}
