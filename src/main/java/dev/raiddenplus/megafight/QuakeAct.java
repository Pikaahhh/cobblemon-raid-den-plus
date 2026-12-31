package dev.raiddenplus.megafight;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.Set;

final class QuakeAct extends GuardAct {
    static final int WALK_TO_MIDDLE = 1;
    static final int WARN = 2;
    static final int QUAKE = 3;

    static final int QUAKE_COUNT = 3;
    static final int MAX_WALK_TICKS = 80;
    static final int QUAKE_TICKS = 18;
    static final int HIT_TICKS = 6;
    static final int STOMP_LEAD_TICKS = 14;

    static final double WARNING_SPEED = 0.28;
    static final double SAFE_LINE_GAP = 0.3;
    private static final double TRAINER_DAMAGE = 32;
    private static final double PARTNER_DAMAGE_SCALE = 2.2;
    private static final double WALK_SPEED = 0.3;
    private static final Set<String> FORWARD_STOMPERS = Set.of("garchomp", "swampert", "golurk");

    private final boolean facesHalf;
    private int quakeIndex;
    private Vec3 halfDirection = Vec3.ZERO;

    QuakeAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AROUND_USER);
        facesHalf = FORWARD_STOMPERS.contains(boss.pokemon.getSpecies().showdownId());
        phase = WALK_TO_MIDDLE;
    }

    private int getWarningTicks() { return GuardShape.getQuakeWarningTicks(fight.wallRadius, quakeIndex); }

    private void pickHalf() {
        double angle = fight.random.nextDouble() * Math.PI * 2;
        if (halfDirection != Vec3.ZERO) {
            angle = Math.atan2(halfDirection.z, halfDirection.x) + Math.toRadians(60 + fight.random.nextDouble() * 240);
        }
        halfDirection = directionFromAngle(angle);
        playChargeSound(move);
        playPose("quakewarn", -1, 0, 0);
        beginPhase(WARN, getArenaCentre(), halfDirection, fight.wallRadius, getWarningTicks(), quakeIndex, 0);
    }

    @Override
    boolean step() {
        switch (phase) {
            case WALK_TO_MIDDLE -> {
                if (!walkToOrGiveUp(getArenaCentre(), WALK_SPEED, MAX_WALK_TICKS)) return false;
                startBigMove();
                logMove(move);
                pickHalf();
            }
            case WARN -> {
                if (facesHalf) {
                    standFacing(null);
                    float wantedYaw = boss.yawTo(getArenaCentre().add(halfDirection.scale(fight.wallRadius)));
                    float yaw = boss.entity.getYRot();
                    if (!Float.isNaN(wantedYaw)) boss.faceYaw(yaw + Mth.clamp(Mth.wrapDegrees(wantedYaw - yaw), -9, 9));
                } else {
                    faceNearestTrainer();
                }
                if (phaseTicks == getWarningTicks() - STOMP_LEAD_TICKS) playPose("quake", MegaActs.CLOSE, 0, STOMP_LEAD_TICKS);
                if (phaseTicks >= getWarningTicks()) startQuake();
            }
            default -> {
                standFacing(null);
                if (phaseTicks < QUAKE_TICKS) return false;
                if (++quakeIndex >= QUAKE_COUNT) return finish();
                pickHalf();
            }
        }
        return false;
    }

    private void startQuake() {
        Vec3 pos = getArenaCentre();
        Vec3 direction = halfDirection;
        double radius = fight.wallRadius + 3;
        addHit(createAction(move, PARTNER_DAMAGE_SCALE), pos, radius, HIT_TICKS, TRAINER_DAMAGE).hitTest = box -> {
            Vec3 offset = bottomCentre(box).subtract(pos);
            return offset.x * direction.x + offset.z * direction.z > SAFE_LINE_GAP && Math.hypot(offset.x, offset.z) < radius
                    && box.minY < pos.y + 4;
        };
        playReleaseSound(move, pos.add(direction.scale(radius * 0.4)));
        playStrikePose("quake", MegaFightAnims.RELEASE_PHYSICAL);
        playSound(boss.centre(), MegaFightSounds.BOSS_BIG_RELEASE, 0.8, 0.9);
        beginPhase(QUAKE, pos, direction, fight.wallRadius, QUAKE_TICKS, quakeIndex, 0);
    }
}
