package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.megafight.MoveAction.Phase;
import dev.raiddenplus.megafight.MoveAction.Placement;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.*;
import org.jetbrains.annotations.Nullable;

import java.util.*;

import static dev.raiddenplus.megafight.MoveShape.*;

// Moves from both sides, from walking up to the target until they go off
final class FightMoves {
    static final int PARTNER_MIN_CHARGE_TICKS = 7;
    static final int BOSS_MIN_CHARGE_TICKS = 20;
    static final double DEFAULT_EFFECT_SECONDS = 20;
    static final Set<String> PROTECT_MOVES = Set.of("protect", "detect", "kingsshield", "spikyshield", "banefulbunker", "silktrap",
            "obstruct", "burningbulwark", "maxguard");
    private static final int STAGED_MOVE_PAUSE = 16;

    private final MegaFight fight;

    FightMoves(MegaFight fight) { this.fight = fight; }

    void startMove(Combatant user, ZaMoves.Move move, int slot, @Nullable Combatant target, @Nullable Fighter trainer) {
        if (user.isBoss()) move = fight.traits.withTypeChanges(user, move);
        if (user == fight.boss) fight.traits.onMoveUsed(user, move);
        MoveAction action = user.action = new MoveAction(user, move, slot, target, trainer, fight.tick, getPlacement(user.isBoss(), move));
        KeptAnims.Kept keptAnimations = KeptAnims.get(move.id);
        if (user == fight.boss && fight.tickingAct == null) {
            action.damageMultiplier = fight.turns.getMoveFile(move.id + (ZaBosses.getStage(move.number) == null ? ""
                    : BossFile.BOSS_MOVE_SUFFIX)).damage();
        }

        action.radius = fight.reach.getMoveRadius(action);
        action.hasPlacedEffect = AreaMoves.isAreaMove(move) && !(user.isBoss() && keptAnimations.scripted().contains(move.number))
                && MoveFx.getPlacedAnimation(move.id, user.entity) != null;
        action.usesFullZaEffect = !action.hasPlacedEffect
                && (user.isBoss() && !keptAnimations.bosses().contains(move.number) || MoveFx.usesOnlyZaEffect(move.id, user.entity));
        action.usesSecondLook = usesSecondLook(move.id, user.pokemon.getTypes());
        action.ownAnimationTicks = (int) Math.round(KeptAnims.getOwnStrikeSeconds(move.id, user.entity) * 20);
        if ((ZaMoves.isExtraMove(move.id) || move.number == CustomMoves.MOVE_NUMBER) && action.ownAnimationTicks == 0) {
            chooseLook(action);
        }
        if (action.isAgainstTrainer() || action.ownAnimationTicks > 0) {
            action.hasPlacedEffect = false;
            action.usesFullZaEffect = true;
        }
    }

    private void chooseLook(MoveAction action) {
        String species = action.user.pokemon.getSpecies().getResourceIdentifier().getPath();
        if (BattleMoveTable.hasOwnAnimation(action.move.id, species)) {
            action.ownAnimationTicks = (int) Math.round(BattleMove.DEFAULT_HIT_TIME * 20);
            return;
        }

        String fallbackLook = CustomMoves.getFallbackLook(action.move, species);
        if (fallbackLook != null) action.usesFullZaEffect = true;
        BattleMove look = null;
        if (action.usesFullZaEffect && !action.isAgainstTrainer()) {
            look = BattleMoveTable.get(fallbackLook != null ? fallbackLook : action.move.id);
        }
        if (look == null) return;
        if (look.looks.containsKey(SpecialMoves.FIGHT_LOOK)) action.lookVariant = SpecialMoves.FIGHT_LOOK;
        else if (action.move.type != look.type) action.lookVariant = ZaDamage.TYPES[action.move.type];
        else action.lookVariant = BattleMoveTable.pickLook(look.id, "", action.user.entity);
        action.battleMove = BattleMoveTable.get(look.id, action.lookVariant);
        // Most body animations don't play in Mega fights so the timing has to match the look players really see
        if (action.battleMove.userMovement.needsBodyAnimation() && action.lookVariant.startsWith(species)
                && !BattleMoves.FIGHT_BODY_MOVES.contains(look.id)) {
            action.lookVariant = action.lookVariant.substring(species.length());
            action.battleMove = BattleMoveTable.get(look.id, action.lookVariant);
        }
        action.placement = switch (action.battleMove.effectPath) {
            case LINE -> Placement.LINE;
            case AROUND, SELF, ALLY, FIELD -> Placement.AROUND_USER;
            default -> Placement.AT_TARGET;
        };

        action.hasPlacedEffect = AreaMoves.isAreaMove(action.move) && !action.move.isStatus();
        action.radius = action.battleMove.getRadius(action.move.attacks.getFirst().bullets().getFirst().radius(),
                BattleMoves.getBody(action.user.entity), BattleMoves.getBody(fight.reach.getEffectTarget(action)));
    }

    private void startLook(MoveAction action) {
        Combatant user = action.user;
        BattleMove move = action.battleMove;
        boolean isAimed = !action.move.isStatus() || action.move.extras.isAimed();
        PokemonEntity effectTarget = isAimed ? fight.reach.getEffectTarget(action) : user.entity;
        PokemonEntity firstTarget = null;
        if (isAimed || move.isAimed()) firstTarget = effectTarget;
        double distance = firstTarget == null ? 0 : BattleMoves.getGap(user.entity, effectTarget);
        double hitSeconds;
        if (SpecialMoves.isBide(action)) hitSeconds = SpecialMoves.BIDE_TICKS / 20.0;
        else if (firstTarget == null) hitSeconds = move.hitTime;
        else hitSeconds = move.getHitTime(distance);
        double releaseSeconds = move.getReleaseTime(hitSeconds, distance, firstTarget == null, move.releaseTime);
        action.windup = Math.max(PARTNER_MIN_CHARGE_TICKS, (int) Math.round(releaseSeconds * 20));
        applyTrickRoom(action);
        action.travelTicks = Math.max(0, (int) Math.round(hitSeconds * 20) - action.originalWindup);
        if (action.placement == Placement.AROUND_USER && isAimed) {
            action.radius = BattleMove.getRadiusAround(action.radius, BattleMoves.getBody(user.entity), BattleMoves.getBody(effectTarget));
        }
        action.timelineStartsAt = fight.tick + Math.round(action.scaleToWindup(Math.max(0,
                Math.round((hitSeconds - BattleMove.DEFAULT_HIT_TIME) * 20))));
        List<Integer> targetIds;
        List<Integer> resultIds;
        if (firstTarget == null) {
            targetIds = List.of();
            resultIds = List.of();
        } else {
            targetIds = List.of(firstTarget.getId());
            resultIds = List.of(BattleStage.Result.HIT.ordinal());
        }

        int hitCount = action.move.isStatus() ? 0 : Math.max(1, action.move.shotsMin);
        fight.packets.sendToAll(new BattleMoves.MoveUsedPacket(move.id, user.entity.getId(), targetIds, resultIds, fight.boss.entity.getId(),
                BattleMoves.MEGA_FIGHT, (float) hitSeconds, hitCount, action.lookVariant));
    }

    private void applyTrickRoom(MoveAction action) {
        action.originalWindup = action.windup;
        boolean isBoss = action.user.isBoss();
        if (!fight.specialMoves.isTrickRoomActive() || SpecialMoves.isBide(action) || action.isBigMove || action.stage != null
                || isBoss && fight.currentAct != null) {
            return;
        }
        action.windup = ZaMoves.swapSpeed(isBoss ? Math.max(action.getChargeTicks(), action.ownAnimationTicks) : action.windup);
        if (isBoss) action.windup = Math.max(BOSS_MIN_CHARGE_TICKS, action.windup);
        action.windupSwapped = action.windup != action.originalWindup;
        if (action.windupSwapped) {
            fight.packets.sendEffect(MegaFightNet.FX_PACE, action.move, action.user.entity.getId(), -1, action.user.entity.position(),
                    Vec3.ZERO, 0, action.windup, 0);
        }
    }

    private void followTarget(MoveAction action) {
        Vec3 targetPos = fight.reach.limitToReach(action, fight.reach.getTargetPos(action));
        Vec3 pos = action.user.entity.position();
        Vec3 toTarget = action.user.horizontalOffset(targetPos);
        if (toTarget.lengthSqr() > 1.0E-4) action.aim = toTarget.normalize();
        action.spot = switch (action.placement) {
            case AROUND_USER -> pos;
            case LINE -> pos.add((action.aim == null ? action.user.forward() : action.aim)
                    .scale(action.user.halfWidth() * MegaFight.LINE_START_SHARE));
            default -> targetPos;
        };
    }

    void cancelMove(Combatant combatant, boolean shouldRefund) {
        MoveAction action = combatant.action;
        combatant.action = null;
        if (action != null) {
            if (action.stage != null) action.stage.cancel();
            fight.packets.sendEffect(MegaFightNet.FX_STOP, action.move, combatant.entity.getId(), -1, combatant.entity.position(),
                    Vec3.ZERO, 0, 0, 0);
            if (shouldRefund && action.slot >= 0 && combatant.owner != null) combatant.owner.cooldownUntil[action.slot] = fight.tick;
        }
        if (combatant.owner != null) combatant.owner.holdingPosition = true;
        if (combatant == fight.boss && fight.nextBossMoveAt == Long.MAX_VALUE) fight.nextBossMoveAt = fight.tick + MegaFight.BOSS_MIN_PAUSE;
    }

    // Moves that already hit still get to finish their effect
    void dropMove(Combatant combatant) {
        MoveAction action = combatant.action;
        if (action != null && (action.phase != Phase.ATTACK || action.shotsLeft > 0 && fight.tick < action.nextShotAt)) {
            cancelMove(combatant, false);
        }
        combatant.action = null;
    }

    void tickAction(Combatant combatant) {
        MoveAction action = combatant.action;
        if (action.stage != null) {
            fight.footwork.holdInPlace(combatant, action.stage.canFaceTarget() ? fight.reach.getTargetPos(action) : null);
            if (!action.stage.tick() || combatant.action != action) return;
            combatant.action = null;
            if (combatant == fight.boss) {
                fight.nextBossMoveAt = fight.tick + fight.turns.scalePause(fight.isHeated ? STAGED_MOVE_PAUSE / 2 : STAGED_MOVE_PAUSE);
            }
            return;
        }

        if (!combatant.isBoss() && action.phase != Phase.ATTACK && !fight.reach.isTargetAlive(action)) {
            cancelMove(combatant, true);
            return;
        }

        switch (action.phase) {
            case APPROACH -> fight.footwork.approach(combatant, action);
            case CHARGE -> {
                if (action.battleMove != null) followTarget(action);
                else if (MoveReach.appearsAtTarget(action)) {
                    action.spot = fight.reach.limitToReach(action, fight.reach.getTargetPos(action));
                }
                Vec3 faceTowards;
                if (action.isBigMove) faceTowards = null;
                else if (action.placement != Placement.AROUND_USER) faceTowards = action.spot;
                else faceTowards = fight.reach.getTargetPos(action);
                fight.footwork.holdInPlace(combatant, faceTowards);
                startDelayedAnimation(action);
                playChargeSound(action);
                if (fight.tick - action.phaseStartedAt >= action.windup) releaseMove(action);
            }
            case ATTACK -> {
                fight.footwork.holdInPlace(combatant, null);
                if (action.battleMove != null) startDelayedAnimation(action);
                fireDueShots(action);
                if (action.shotsLeft > 0 || fight.tick < action.attackEndsAt) return;
                combatant.action = null;
                if (combatant.isBoss()) {
                    fight.turns.onBossMoveEnd(action);
                } else {
                    combatant.owner.holdingPosition = true;
                    fight.specialMoves.onMoveOver(combatant, action);
                }
            }
        }
    }

    private void fireDueShots(MoveAction action) {
        while (action.shotsLeft > 0 && fight.tick >= action.nextShotAt) {
            fight.shots.fireShot(action);
            action.shotsLeft--;
            action.nextShotAt += Math.max(1, action.shotInterval);
        }
    }

    void startCharge(MoveAction action) {
        Combatant user = action.user;
        action.setPhase(Phase.CHARGE, fight.tick);
        user.velocity = Vec3.ZERO;
        user.clearPath();
        action.destination = null;
        Vec3 target = fight.reach.getTargetPos(action);
        Vec3 direction = user.directionTo(target);
        action.spot = switch (action.placement) {
            case IN_FRONT -> user.entity.position().add(direction.scale(user.halfWidth() + action.radius * 0.6));
            case LINE -> user.entity.position().add(direction.scale(user.halfWidth() * MegaFight.LINE_START_SHARE));
            case AT_TARGET -> target;
            case AROUND_USER, FLYING -> user.entity.position();
        };

        if (!user.isBoss()) action.aim = direction;
        if (action.isLunging) {
            action.spot = target;
            action.aim = direction;
            action.lineLength = user.horizontalOffset(target).length() + fight.reach.getTargetHalfWidth(action);
            action.radius = user.halfWidth() + 0.4;
        } else if (action.placement == Placement.LINE) {
            action.aim = direction;
            action.lineLength = fight.reach.getLineLength(action);
            fight.reach.planBlast(action, direction, target);
        } else if (action.placement == Placement.FLYING && action.isMarked()) {
            action.aim = new Vec3(direction.x, (target.y - user.entity.getY()) / Math.max(1, user.horizontalOffset(target).length()),
                    direction.z).normalize();
            action.lineLength = fight.reach.getShotReach(action, getFirstBullet(user.isBoss(), action.move));
            fight.reach.planBlast(action, direction, target);
        } else if (action.placement == Placement.FLYING) {
            Vec3 toTarget = fight.reach.getTargetCentre(action).subtract(MoveReach.getSpawnPoint(user, direction));
            action.aim = toTarget.lengthSqr() < 1.0E-4 ? direction : toTarget.normalize();
        }

        if (!action.isBigMove) {
            action.windup = Math.max(action.isMarked() ? BOSS_MIN_CHARGE_TICKS : PARTNER_MIN_CHARGE_TICKS, action.getChargeTicks());
        }
        if (SpecialMoves.isBide(action)) action.windup = SpecialMoves.BIDE_TICKS;
        int animationTicks;
        if (action.isBigMove || action.ownAnimationTicks == 0) {
            animationTicks = 0;
        } else {
            animationTicks = Math.max(1, action.ownAnimationTicks - (Footwork.shouldRush(action)
                    ? Footwork.getRushTicks(action, fight.footwork.getRushDistance(action)) : 0));
        }

        action.windup = Math.max(action.windup, animationTicks);
        if (action.battleMove != null) {
            startLook(action);
            followTarget(action);
            if (action.placement == Placement.LINE) action.lineLength = fight.reach.getLineLength(action);
        } else {
            applyTrickRoom(action);
        }

        action.chargeSoundAt = fight.tick + MegaFightSounds.getChargeSoundDelay(action);
        playChargeSound(action);
        double animationSeconds = 0;
        if (action.battleMove == null && (action.hasPlacedEffect || user.isBoss() && !action.usesFullZaEffect)) {
            animationSeconds = MoveFx.getHeadStartSeconds(action, fight.reach.getEffectTarget(action));
        }
        if (animationTicks > 0 && action.originalWindup > animationTicks) {
            action.timelineStartsAt = fight.tick + Math.round(action.scaleToWindup(action.originalWindup - animationTicks));
        } else if (animationTicks > 0) {
            playMoveAnimation(action);
        } else if (action.battleMove != null) {
            startDelayedAnimation(action);
        } else if (animationSeconds >= 0.05) {
            action.timelineStartTick = (int) Math.floor(animationSeconds * 20);
            action.timelineStartsAt = fight.tick + Math.round(action.scaleToWindup(action.timelineStartTick));
        } else {
            action.animated = !action.isBigMove && !action.usesFullZaEffect
                    && MoveFx.playWindUp(action, fight.reach.getEffectTarget(action));
        }

        Vec3 lungeInfo = action.isLunging ? new Vec3(Footwork.getLungeTicks(action), 0, 0) : Vec3.ZERO;
        fight.packets.sendEffect(MegaFightNet.FX_CHARGE, action, fight.packets.getEffectTargetId(action), action.spot, lungeInfo,
                action.radius, action.originalWindup, user == fight.boss && fight.currentAct == null && action.stage == null
                ? MegaFightNet.FX_GOES : 0);
        if (!action.isBigMove && action.ownAnimationTicks == 0 && action.stage == null && !action.move.isStatus()) {
            int look = MegaActs.getLook(action.move.motion);
            int animation = MegaActs.FIRED;
            if (look != 0) animation = look;
            else if (looksPhysical(action)) animation = MegaActs.CLOSE;
            int travelTicks = 0;
            if (action.battleMove != null && looksPhysical(action)) travelTicks = action.travelTicks;
            fight.packets.sendActAnimation(user, animation, action.getLoopTicks(), action.windup + travelTicks);
        }

        if (!user.isBoss() || !MegaFight.UNNAMED_MOVES.contains(action.move.number)) {
            fight.log(user, Component.translatable("raid_den_plus.megafight.log.used", user.pokemon.getDisplayName(false),
                    getMoveName(action.move)), action.move);
        }
    }

    private void playChargeSound(MoveAction action) {
        if (action.chargeSoundAt < 0 || fight.tick < action.chargeSoundAt) return;
        action.chargeSoundAt = -1;
        fight.packets.playMoveSound(action.user, MegaFightSounds.getSoundForLook(action, "charge",
                MegaFightSounds.getChargeSound(action.move, action.user.isBoss())));
    }

    private void startDelayedAnimation(MoveAction action) {
        if (action.timelineStartsAt <= 0 || fight.tick < action.timelineStartsAt) return;
        action.timelineStartsAt = 0;
        if (action.ownAnimationTicks > 0 || action.battleMove != null) playMoveAnimation(action);
        else action.animated = MoveFx.playWindUp(action, fight.reach.getEffectTarget(action));
    }

    private void playMoveAnimation(MoveAction action) {
        action.animated = true;
        FightPackets.playAnimation(action.user.entity, getAnimationNames(action.move));
    }

    static Component getMoveName(ZaMoves.Move move) {
        return Component.translatable("cobblemon.move." + move.id);
    }

    private void releaseMove(MoveAction action) {
        Combatant user = action.user;
        ZaMoves.Move move = action.move;
        action.setPhase(Phase.ATTACK, fight.tick);
        int loopTicks = action.getLoopTicks();
        int lungeTicks = 0;
        if (action.battleMove != null) lungeTicks = action.travelTicks;
        else if (action.isLunging || Footwork.shouldRush(action)) lungeTicks = fight.footwork.startLunge(action);
        action.attackEndsAt = fight.tick + Math.max(loopTicks, lungeTicks + 4);
        fight.packets.sendEffect(MegaFightNet.FX_RELEASE, action, fight.packets.getEffectTargetId(action), action.spot, Vec3.ZERO,
                action.radius, loopTicks, 0);
        if (action.isBigMove) {
            fight.turns.releaseBigMove(action);
            playMoveAnimation(action);
            return;
        }

        if (user.isBoss()) {
            boolean isFarMove = move.approach == ZaMoves.MOVE_RANGED || action.placement == Placement.FLYING
                    || action.placement == Placement.LINE;
            action.attackEndsAt = Math.max(action.attackEndsAt, fight.tick - action.originalWindup + (isFarMove ? 46 : 45));
        }
        if (!action.hasBodyAnimation()) {
            fight.packets.playMoveSound(user, MegaFightSounds.getReleaseSound(move, user.isBoss()));
        }
        if (action.neverMisses) user.sureHitUntil = 0;
        if (action.isPlusMove) user.plusMoveUntil = 0;
        if (user.status == ZaDamage.PARALYSIS && fight.random.nextInt(4) == 0 || SpecialMoves.isBide(action) && action.damageTaken <= 0) {
            FightPackets.playAnimation(user.entity, List.of("recoil", "hurt"));
            if (action.battleMove == null) return;
            action.timelineStartsAt = 0;
            fight.packets.sendEffect(MegaFightNet.FX_STOP, move, user.entity.getId(), -1, user.entity.position(), Vec3.ZERO, 0, 0, 0);
            return;
        }

        if (!action.animated && action.battleMove == null) playMoveAnimation(action);
        if (action.ownAnimationTicks == 0) {
            int kind = MegaFightAnims.RELEASE_SPECIAL;
            if (move.isStatus()) kind = MegaFightAnims.STATUS;
            else if (looksPhysical(action)) kind = MegaFightAnims.RELEASE_PHYSICAL;
            fight.packets.sendBodyAnimation(user, kind);
        }

        if (user.owner != null && user.owner.megaEvolvedId == null) fight.trainers.addMegaEnergy(user.owner, move.megaGain);
        if (PROTECT_MOVES.contains(move.id)) {
            int ticks = Math.max(20, loopTicks);
            user.protectedUntil = fight.tick + ticks;
            fight.packets.showCue(MegaFightNet.CUE_PROTECT, user, MegaFight.PROTECT_RGB, ticks);
        }

        if (move.isStatus() && (move.extras.hpCost() <= 0 || user.hp > user.maxHp * move.extras.hpCost())) applyStatusMove(action);
        if (action.isLunging) {
            fight.footwork.startRideShot(action, lungeTicks + 2);
            return;
        }
        if (move.isStatus() && !hasTargetEffects(move)) {
            if (action.target != null && !action.usesFullZaEffect) MoveFx.playImpact(move.id, user.entity, action.target.entity, true);
        } else {
            int extraShots = move.shotsMax - move.shotsMin;
            action.shotsLeft = action.shotsFired = Math.max(1, move.shotsMin + (extraShots > 0 ? fight.random.nextInt(extraShots + 1) : 0));
        }

        int shotCount = action.shotsFired;
        if (!user.isBoss() && shotCount > 0 && !move.isStatus()) fight.attacksToCheck.add(action);
        if (shotCount <= 1) {
            action.shotInterval = 0;
        } else if (action.battleMove != null) {
            action.shotInterval = Math.max(1, (int) Math.round(action.battleMove.hitInterval * 20));
        } else {
            action.shotInterval = Math.max(2, loopTicks / shotCount);
        }

        if (action.battleMove != null) {
            int homeTicks = (int) Math.ceil(UserPath.getSecondsAfterHit(action.battleMove.userMovement) * 20);
            action.attackEndsAt = Math.max(action.attackEndsAt, fight.tick + lungeTicks + shotCount * action.shotInterval + homeTicks);
        }
        action.nextShotAt = fight.tick + lungeTicks;
        fireDueShots(action);
    }

    private void applyStatusMove(MoveAction action) {
        Combatant user = action.user;
        ZaMoves.Move move = action.move;
        ZaMoves.MoveExtras extras = move.extras;
        for (ZaMoves.StatChange rank : move.statChanges) {
            if (!move.changesUserStats(rank) || !rollChance(rank.chance())) continue;
            fight.traits.changeStage(user, rank.stat() == 0 ? 1 + fight.random.nextInt(5) : rank.stat(), rank.value(),
                    getEffectSeconds(move), user);
        }
        if (extras.hpCost() > 0) fight.damage.dealDamage(user, user.maxHp * extras.hpCost(), null);
        if (!extras.isAimed()) {
            fight.damage.heal(user, user.maxHp * extras.heal());
            if (extras.curesStatus()) user.status = 0;
            fight.specialMoves.onMoveUsed(user, action);
        }
    }

    static double getEffectSeconds(ZaMoves.Move move) {
        return move.effectSeconds > 0 ? move.effectSeconds : DEFAULT_EFFECT_SECONDS;
    }

    boolean rollChance(int chance) {
        return chance <= 0 || chance >= 100 || fight.random.nextInt(100) < chance;
    }

    private static boolean looksPhysical(MoveAction action) {
        if (action.isLunging || action.placement == Placement.IN_FRONT || action.move.origin == ZaMoves.ORIGIN_RUSH) return true;
        if (action.placement == Placement.LINE || action.placement == Placement.FLYING) return false;
        return action.move.isPhysical() && action.move.approach == ZaMoves.MOVE_RUN_IN;
    }
}
