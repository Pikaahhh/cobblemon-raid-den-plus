package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.api.moves.Move;
import com.cobblemon.mod.common.api.moves.animations.ActionEffectTimeline;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import net.minecraft.util.Mth;

import java.util.Collections;
import java.util.List;

final class MegaFinisher {
    static final double HIT_SECONDS = BattleMove.DEFAULT_HIT_TIME;

    static String pickMove(MegaFight fight) {
        ZaMoves.Move ownFinisher = fight.turns.getFinisher();
        if (ownFinisher != null) return ownFinisher.id;
        Move strongest = null;
        for (Move move : fight.boss.entity.getPokemon().getMoveSet().getMoves()) {
            if (move.getPower() > 0 && (strongest == null || move.getPower() > strongest.getPower())) strongest = move;
        }
        if (strongest == null) return "hyperbeam";
        return strongest.getName();
    }

    static double playMove(PokemonEntity boss, String move, List<PokemonEntity> targets) {
        if (targets.isEmpty()) return 0.5;

        ActionEffectTimeline ownTimeline = MoveFx.getOwnAnimation(move, boss);
        if (ownTimeline != null) {
            MoveFx.playWhole(ownTimeline, move, boss, targets);
            return Mth.clamp(MoveFx.getSecondsToTarget(ownTimeline, move, boss, targets.getFirst()), 0.4, 4);
        }
        BattleMove battleMove = BattleMoveTable.get(move);
        double hitSeconds = HIT_SECONDS;
        if (battleMove != null) {
            for (PokemonEntity target : targets) hitSeconds = Math.max(hitSeconds, battleMove.getHitTime(BattleMoves.getGap(boss, target)));
        }
        ActionEffectTimeline timeline = MoveFx.createGeneric(move, hitSeconds - HIT_SECONDS, battleMove);
        boolean isShown = BattleMoves.shouldShow(move, boss);
        // Otherwise the hit sound would play twice
        if (isShown && timeline != null && MoveSounds.hasHitSound(move, "")) timeline = BattleMoves.withoutSounds(timeline);
        if (timeline != null) MoveFx.playWhole(timeline, move, boss, targets);
        if (isShown) {
            BattleMoves.send(boss, new BattleMoves.MoveUsedPacket(move, boss.getId(), targets.stream().map(PokemonEntity::getId).toList(),
                    Collections.nCopies(targets.size(), BattleStage.Result.HIT.ordinal()), targets.getFirst().getId(), UserPath.WHOLE_MOVE,
                    (float) hitSeconds, 0, ""));
        }
        return hitSeconds;
    }
}
