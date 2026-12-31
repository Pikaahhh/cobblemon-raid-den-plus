package dev.raiddenplus.megafight;

import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

final class MuddyWaterAct extends GuardAct {
    static final int WALK_TO_MIDDLE = 1;
    static final int DROP_ROCKS = 2;
    static final int GATHER_WATER = 3;
    static final int FLOOD = 4;
    static final int DRAIN = 5;

    static final int MAX_WALK_TICKS = 80;
    static final int ROCK_WARNING_TICKS = 46;
    static final int ROCK_FALL_TICKS = 14;
    static final int GATHER_TICKS = 96;
    static final int FLOOD_TICKS = 124;
    static final int DRAIN_TICKS = 24;
    static final int HIT_EVERY_TICKS = 20;

    static final double WATER_SPEED = 0.6;
    static final double DRY_MARGIN = 0.3;
    static final double WATER_HEIGHT = 1.6;
    private static final double ROCK_TRAINER_DAMAGE = 25;
    private static final double WATER_TRAINER_DAMAGE = 13;
    private static final double ROCK_PARTNER_DAMAGE_SCALE = 1.5;
    private static final double WATER_PARTNER_DAMAGE_SCALE = 0.3;
    private static final double WALK_SPEED = 0.3;
    private static final double MIN_ROCK_ANGLE = 35;
    private static final double MAX_ROCK_ANGLE = 105;

    private final ZaMoves.Move water;
    private double rotation = fight.random.nextDouble() * Math.PI * 2;
    private final List<Integer> standingRocks = new ArrayList<>();
    private Vec3 centre = Vec3.ZERO;

    MuddyWaterAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AROUND_USER);
        ZaMoves.Move muddyWater = ZaMoves.getForBoss("muddywater");
        water = muddyWater == null ? move : muddyWater;
        phase = WALK_TO_MIDDLE;
    }

    private void beginPhaseAtCentre(int newPhase, int ticks) {
        beginPhase(newPhase, centre, directionFromAngle(rotation), fight.wallRadius, ticks, 0, 0);
    }

    private Vec3 getRockPos(int index) {
        double angle = FieldShape.rockAngle(index, rotation);
        double distance = FieldShape.rockDistance(index, fight.wallRadius);
        return centre.add(Math.cos(angle) * distance, 0, Math.sin(angle) * distance);
    }

    @Override
    boolean step() {
        switch (phase) {
            case WALK_TO_MIDDLE -> {
                if (!walkToOrGiveUp(getArenaCentre(), WALK_SPEED, MAX_WALK_TICKS)) return false;
                centre = getArenaCentre();
                if (positionOf(pickTarget()) instanceof Vec3 targetPos) {
                    rotation = Math.atan2(targetPos.z - centre.z, targetPos.x - centre.x)
                            + Math.toRadians(MIN_ROCK_ANGLE + (MAX_ROCK_ANGLE
                            - MIN_ROCK_ANGLE) * fight.random.nextDouble()) * (fight.random.nextBoolean() ? 1 : -1);
                }
                startBigMove();
                logMove(move);
                playChargeSound(move);
                playPose("rockslide", MegaActs.THROWN, 0, ROCK_WARNING_TICKS - ROCK_FALL_TICKS);
                beginPhaseAtCentre(DROP_ROCKS, ROCK_WARNING_TICKS);
            }
            case DROP_ROCKS -> {
                faceNearestTrainer();
                if (phaseTicks == ROCK_WARNING_TICKS - ROCK_FALL_TICKS) {
                    playReleaseSound(move, centre);
                    playStrikePose("rockslide", MegaFightAnims.RELEASE_PHYSICAL);
                }
                if (phaseTicks < ROCK_WARNING_TICKS) return false;
                for (int i = 0; i < FieldShape.ROCK_COUNT; i++) {
                    addHit(createAction(move, ROCK_PARTNER_DAMAGE_SCALE), getRockPos(i), FieldShape.ROCK_RADIUS + 0.4, 2,
                            ROCK_TRAINER_DAMAGE);
                    standingRocks.add(fight.solids.add(getRockPos(i), FieldShape.ROCK_RADIUS, FieldShape.ROCK_HEIGHT));
                    if (i % 3 == 0) playSound(getRockPos(i), MegaFightSounds.getImpactSound(move, true), 0.8, 0.8);
                }
                logMove(water);
                playChargeSound(water);
                playPose("muddywater", MegaActs.CLOSE, 0, GATHER_TICKS);
                beginPhaseAtCentre(GATHER_WATER, GATHER_TICKS);
            }
            case GATHER_WATER -> {
                standFacing(null);
                if (phaseTicks < GATHER_TICKS) return false;
                playReleaseSound(water, centre);
                playSound(centre, MegaFightSounds.BOSS_BIG_RELEASE, 0.8, 0.9);
                playStrikePose("muddywater", MegaFightAnims.RELEASE_PHYSICAL);
                beginPhaseAtCentre(FLOOD, FLOOD_TICKS);
                addLastingHit(createAction(water, WATER_PARTNER_DAMAGE_SCALE), centre, fight.wallRadius + 3, FLOOD_TICKS,
                        WATER_TRAINER_DAMAGE, HIT_EVERY_TICKS).hitTest = this::isInWater;
            }
            case FLOOD -> {
                standFacing(null);
                if (phaseTicks == 10) playPose("muddyhold", -1, 0, 0);
                if (phaseTicks % 30 == 0) playSound(centre, MegaFightSounds.getReleaseSound(water, true), 0.6, 0.85);
                if (phaseTicks < FLOOD_TICKS) return false;
                stopHits();
                beginPhaseAtCentre(DRAIN, DRAIN_TICKS);
            }
            default -> standFacing(null);
        }
        return phase == DRAIN && phaseTicks >= DRAIN_TICKS && finish();
    }

    private boolean isInWater(AABB box) {
        Vec3 offset = bottomCentre(box).subtract(centre);
        return box.minY < centre.y + WATER_HEIGHT
                && Math.hypot(offset.x, offset.z) < Math.min(FieldShape.floodRadius(phaseTicks), fight.wallRadius + 3)
                && !FieldShape.isDry(offset.x, offset.z, fight.wallRadius, rotation, DRY_MARGIN);
    }

    @Override
    void cleanUp() {
        if (!standingRocks.isEmpty()) playSound(getArenaCentre().add(0, 1, 0), SoundEvents.DRIPSTONE_BLOCK_BREAK, 1.4, 0.6);
        fight.solids.remove(standingRocks);
        standingRocks.clear();
        super.cleanUp();
    }
}
