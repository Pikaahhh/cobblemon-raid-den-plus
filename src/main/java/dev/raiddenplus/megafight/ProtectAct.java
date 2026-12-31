package dev.raiddenplus.megafight;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.*;

final class ProtectAct extends GuardAct {
    static final int PLACE = 1;
    static final int SHIELD = 2;
    static final int FADE = 3;
    static final int GLINT = 4;
    static final int BALL = 5;
    static final int WAVE = 6;
    static final int BALL_SPENT = 7;

    static final int PLACE_TICKS = 30;
    static final int COLOUR_TICKS = 100;
    static final int COLOUR_COUNT = 4;

    static final int FLICKER_TICKS = 24;
    static final int FADE_TICKS = 14;
    static final int RETURN_DELAY_TICKS = 10;
    private static final int HANDS_DOWN_TICKS = 12;
    private static final int PUSH_OUT_TICKS = 6;
    private static final int BASE_STAT_TOTAL = 500;

    static final double BALL_SPEED = 0.5;
    static final double BALL_RADIUS = 0.6;
    static final double WAVE_SPEED = 0.5;
    static final double WAVE_DISTANCE = 7;
    static final double WAVE_HALF_THICKNESS = 0.5;
    static final double WAVE_HALF_ANGLE = 40;
    static final double WAVE_HEIGHT = 0.9;

    private static final double PARTNER_DAMAGE_SCALE = 0.6;
    private static final double MIN_TRAINER_DAMAGE = 15;
    private static final double MAX_TRAINER_DAMAGE = 45;

    private record WaitingReturn(MoveAction sentAction, Combatant attacker, boolean wasProjectile, long returnsAt) {}

    private record ReturnedShot(Shot shot, boolean isWave) {}

    private final List<WaitingReturn> waitingReturns = new ArrayList<>();
    private final List<ReturnedShot> returnedShots = new ArrayList<>();
    private final Set<MoveAction> seenActions = new HashSet<>();
    final double radius;
    private boolean stopsSpecial;
    private int colourIndex;
    private double shownProgress;

    ProtectAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AROUND_USER);
        radius = GuardShape.getShieldRadius(boss.halfWidth(), boss.entity.getBbHeight());
        stopsSpecial = fight.random.nextBoolean();
        phase = PLACE;
        fight.turns.onBigMoveStart();
        logMove(move);
        playPose("protect", MegaActs.CLOSE, 0, PLACE_TICKS - HANDS_DOWN_TICKS);
        playChargeSound(move);
        sendShield();
    }

    private Vec3 getCentre() {
        return bossPos().add(0, GuardShape.getShieldCentreHeight(radius, boss.entity.getBbHeight()), 0);
    }

    private boolean hasMoreColours() { return colourIndex + 1 < COLOUR_COUNT; }

    private void sendShield() {
        shownProgress = fight.phases.getCheckProgress();
        int ticks = FADE_TICKS;
        if (phase == PLACE) ticks = PLACE_TICKS - phaseTicks;
        else if (phase == SHIELD) ticks = COLOUR_TICKS - phaseTicks;
        int flags = 0;
        if (stopsSpecial) flags |= 1;
        if (hasMoreColours()) flags |= 2;
        sendPhase(phase, getCentre(), boss.forward(), radius, Math.max(1, ticks), flags, shownProgress);
    }

    @Override
    double changeDamageTaken(Shot shot, Combatant attacker, double damage) {
        ZaMoves.Move sentMove = shot.action.move;
        if (phase != SHIELD || sentMove.isPhysical() == stopsSpecial) return damage;
        if (seenActions.add(shot.action)) {
            boolean wasProjectile = shot.isFlying || shot.isLine || shot.rayEnd != null || sentMove.approach == ZaMoves.MOVE_RANGED;
            waitingReturns.add(new WaitingReturn(shot.action, attacker, wasProjectile, fight.tick + RETURN_DELAY_TICKS));
            if (getAttackerPos(attacker) instanceof Vec3 pos) {
                sendPhase(GLINT, getEdgeTowards(pos), pos, 1, RETURN_DELAY_TICKS, 0, sentMove.type);
            }
        }
        return -1;
    }

    @Override boolean isImmovable() { return phase == SHIELD; }

    @Override
    boolean step() {
        standFacing(null);
        updateReturns();
        switch (phase) {
            case PLACE -> {
                if (phaseTicks == PLACE_TICKS - HANDS_DOWN_TICKS) playSound(boss.centre(), MegaFightSounds.HIT_BLOCKED, 1, 0.7);
                if (phaseTicks < PLACE_TICKS) return false;
                enterPhase(SHIELD);
                raiseShield();
                playReleaseSound(move, getCentre());
                fight.phases.startDamageCheck("");
                sendShield();
            }
            case SHIELD -> {
                double progress = fight.phases.getCheckProgress();
                if (progress > shownProgress) {
                    if ((int) (progress * 4) > (int) (shownProgress * 4)) playSound(getCentre(), MegaFightSounds.HIT_BLOCKED, 1, 1.3);
                    sendShield();
                }
                if (phaseTicks == COLOUR_TICKS - FLICKER_TICKS && hasMoreColours()) {
                    playSound(getCentre(), MegaFightSounds.HIT_BLOCKED, 0.6, 1.6);
                }
                if (phaseTicks < COLOUR_TICKS) return false;
                phaseTicks = 0;
                if (++colourIndex < COLOUR_COUNT) {
                    stopsSpecial = !stopsSpecial;
                    playSound(getCentre(), MegaFightSounds.HIT_BLOCKED, 0.9, 1);
                } else {
                    phase = FADE;
                    dropShield();
                    fight.damageCheck = null;
                }
                sendShield();
            }
            default -> {
                return phaseTicks >= FADE_TICKS && waitingReturns.isEmpty() && (returnedShots.isEmpty() || phaseTicks >= FADE_TICKS * 6)
                        && finish();
            }
        }
        return false;
    }

    private void raiseShield() {
        boss.shieldRadius = radius;
        fight.solids.setRing(bossPos(), radius);
        for (Fighter fighter : fight.fighters.values()) {
            Combatant combatant = fighter.activePartner();
            if (combatant == null || !combatant.isAlive()) continue;
            Vec3 outwards = horizontalOffset(bossPos(), combatant.entity.position());
            double overlap = radius + combatant.halfWidth() - outwards.length();
            if (overlap > 0) combatant.slide(outwards.lengthSqr() < 0.01 ? boss.forward() : outwards, overlap, PUSH_OUT_TICKS, fight.tick);
        }
    }

    private void dropShield() {
        boss.shieldRadius = 0;
        fight.solids.setRing(null, 0);
    }

    private void updateReturns() {
        waitingReturns.removeIf(waiting -> {
            if (fight.tick < waiting.returnsAt) return false;
            if (getAttackerPos(waiting.attacker) instanceof Vec3 pos) sendBack(waiting, pos);
            return true;
        });
        returnedShots.removeIf(returned -> {
            Shot shot = returned.shot;
            boolean hasHit = !returned.isWave && (!shot.hitCombatants.isEmpty() || !shot.hitTrainers.isEmpty());
            if (!shot.isSpent && !hasHit && fight.tick <= shot.endsAt) return false;
            if (!returned.isWave) sendPhase(BALL_SPENT, shot.pos, Vec3.ZERO, shot.radius, 0, 0, shot.id);
            return true;
        });
    }

    private @Nullable Vec3 getAttackerPos(Combatant attacker) {
        Vec3 pos = positionOf(attacker.owner);
        if (pos != null) return pos;
        if (attacker.isAlive()) return attacker.entity.position();
        return null;
    }

    private Vec3 getEdgeTowards(Vec3 pos) {
        Vec3 centre = getCentre();
        double heightOffset = fight.arena.getFloorY(centre) + 1.2 - centre.y;
        return new Vec3(centre.x, centre.y + heightOffset, centre.z)
                .add(directionOr(horizontalOffset(centre, pos), 0.01, boss.forward())
                .scale(Math.sqrt(Math.max(0.5, radius * radius - heightOffset * heightOffset))));
    }

    private void sendBack(WaitingReturn waiting, Vec3 pos) {
        ZaMoves.Move sentMove = waiting.sentAction.move;
        MoveAction action = new MoveAction(boss, sentMove, -1, null, null, fight.tick, MoveAction.Placement.FLYING);
        action.damageScale = PARTNER_DAMAGE_SCALE;
        double trainerDamage = Mth.clamp(ZaDamage.computeTrainerDamage(sentMove.power, BASE_STAT_TOTAL), MIN_TRAINER_DAMAGE,
                MAX_TRAINER_DAMAGE);
        Vec3 from = getEdgeTowards(pos);
        playReleaseSound(sentMove, from);
        if (waiting.wasProjectile) {
            Vec3 direction = pos.add(0, 0.9, 0).subtract(from);
            int ticks = (int) Math.ceil(direction.length() / BALL_SPEED) + 10;
            Vec3 velocity = (direction.length() < 0.2 ? boss.forward() : direction.normalize()).scale(BALL_SPEED);
            Shot shot = addHit(action, from, velocity, BALL_RADIUS, ticks, trainerDamage);
            returnedShots.add(new ReturnedShot(shot, false));
            sendPhase(BALL, from, velocity, BALL_RADIUS, ticks, sentMove.type, shot.id);
            return;
        }

        Vec3 floorPos = onFloor(bossPos());
        Vec3 direction = directionOr(horizontalOffset(floorPos, pos), 0.01, boss.forward());
        int ticks = (int) Math.ceil(WAVE_DISTANCE / WAVE_SPEED);
        long sentAt = fight.tick;
        Shot shot = addHit(action, floorPos, radius, ticks, trainerDamage);
        shot.hitTest = box -> GuardShape.isInWave(box.getCenter().x - floorPos.x, box.minY - floorPos.y, box.getCenter().z - floorPos.z,
                direction.x, direction.z, radius + (fight.tick - sentAt) * WAVE_SPEED);
        returnedShots.add(new ReturnedShot(shot, true));
        sendPhase(WAVE, floorPos, direction, radius, ticks, sentMove.type, shot.id);
    }

    @Override
    void cleanUp() {
        dropShield();
        waitingReturns.clear();
        returnedShots.clear();
        super.cleanUp();
    }
}
