package dev.raiddenplus.megafight;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Mega Steelix's Dig: it sinks into the floor and goes after a trainer under it, the ground breaking up over it all the way. */
final class DigAct extends LeapAct {
    static final int DOWN = 1;
    static final int FOLLOW = 2;
    static final int STOP = 3;
    static final int UP = 4;
    static final int STAND = 5;
    static final int TIMES = 3;
    static final int SINKS = 18;
    static final int LEAST = 26;
    static final int MOST = 90;
    static final int WAITS = 18;
    static final int RISES = 14;
    static final int STANDS = 26;
    private static final int UNDER = 9;
    static final double FAR = 0.5;
    static final double FAST = 0.36;
    static final double NEAR = 0.5;
    private static final int EASE = 8;
    static final double WIDE = 6;
    static final double TRAINER = 40;
    private static final double HOLE = 3;
    private static final double PARTNER = 1.1;
    static final int HITS_IN = 2;
    static final int HITS = 4;
    private static final double JUMPS = 1.8;
    private static final int UP_BY = 6;
    private static final double CLEARS = 4;
    private static final double ARC = 1.6;
    private static final int TRAIL = 3;

    private final double deep;
    private Vec3 spot;
    private @Nullable Vec3 lands;
    private int times;

    DigAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, PARTNER);
        double[] size = ZaBosses.size(ZaBosses.sizeKey(boss.pokemon));
        deep = 1.2 + (size == null ? MegaFight.BOSS_DRAWN * boss.entity.getBbHeight()
                : Math.max(MegaFight.BOSS_TALL, size[1]) * MegaFight.METRE);
        spot = onFloor(boss.entity.position());
        begin(DOWN);
    }

    @Override
    boolean away() {
        return phase == FOLLOW || phase == STOP || phase == DOWN && age >= UNDER;
    }

    @Override
    void begun() {
        switch (phase) {
            case DOWN -> {
                spot = onFloor(from);
                boss.stopSlide();
                boss.entity.noPhysics = true;
                if (times == 0) says();
                fight.pose(boss, "dig", MegaFightAnims.RELEASE_PHYSICAL);
                looks(true, -1, spot, HOLE, 1);
                shows(MegaFightNet.FX_SHOT, true, 0, spot.add(0, 0.5, 0), HOLE, SINKS);
                charges();
                tell(DOWN, spot, Vec3.ZERO, HOLE, SINKS, STILL, 0);
            }
            case FOLLOW -> {
                target = fight.pickFocus();
                tell(FOLLOW, spot, Vec3.ZERO, WIDE, MOST, STILL, 0);
            }
            case STOP -> {
                looks(false, -1, spot, WIDE, WAITS);
                charges();
                tell(STOP, spot, Vec3.ZERO, WIDE, WAITS, STILL, 0);
            }
            case UP -> {
                lands = null;
                strike(spot, WIDE, TRAINER, HITS_IN, HITS, 0);
                fight.pose(boss, "dig_up", MegaActs.CLOSE, HITS_IN + 2);
                shows(MegaFightNet.FX_SHOT, false, 0, spot.add(0, 0.5, 0), WIDE, 8);
                releases(spot);
                tell(UP, spot, Vec3.ZERO, WIDE, RISES, STILL, 0);
            }
            case STAND -> {
                times++;
                boss.entity.noPhysics = false;
                if (lands != null) spot = lands;
                land(spot);
                tell(STAND, spot, Vec3.ZERO, WIDE, STANDS, 0, 0);
            }
            default -> {
            }
        }
    }

    @Override
    boolean tick() {
        age++;
        switch (phase) {
            case DOWN -> {
                double k = age / (double) SINKS;
                sink(deep * Math.pow(k, 1.5));
                if (age >= SINKS) begin(FOLLOW);
            }
            case FOLLOW -> {
                Vec3 at = under();
                if (at != null) {
                    spot = towards(spot, at, (flat(spot, at) > 4 ? FAR : FAST) * Math.min(1, age / (double) EASE));
                }
                sink(deep);
                boss.turnTo(at == null ? spot : at, 4);
                if (age % TRAIL == 1) puff(spot);
                if (age % 12 == 6) releases(spot);
                if (at == null || age >= MOST || age >= LEAST && flat(spot, at) < NEAR) begin(STOP);
            }
            case STOP -> {
                sink(deep);
                if (age >= WAITS) begin(UP);
            }
            case UP -> {
                double up = 1 - Mth.clamp(age / (double) UP_BY, 0, 1);
                double down = Mth.clamp((age - UP_BY) / (double) (RISES - UP_BY), 0, 1);
                if (age <= UP_BY) {
                    sink((deep + JUMPS) * up * up - JUMPS);
                } else {
                    if (lands == null) {
                        Vec3 who = where();
                        lands = who == null ? spot : roomFrom(who, front() + CLEARS);
                    }
                    Vec3 on = spot.lerp(lands, down);
                    fight.stepTo(boss, new Vec3(on.x, on.y + JUMPS * (1 - down * down) + ARC * 4 * down * (1 - down), on.z));
                    if (where() instanceof Vec3 who) boss.turnTo(who, 4);
                }
                if (age >= RISES) begin(STAND);
            }
            case STAND -> {
                stand(where());
                if (age >= STANDS) {
                    if (times < TIMES && where() != null) {
                        begin(DOWN);
                    } else {
                        drop();
                        return true;
                    }
                }
            }
            default -> {
            }
        }
        return false;
    }

    private void sink(double by) {
        fight.stepTo(boss, spot.add(0, -by, 0));
    }

    @Override
    List<MegaFightNet.Mark> marks() {
        return switch (phase) {
            case FOLLOW -> List.of(ring(spot, WIDE, 0, 0));
            case STOP -> List.of(ring(spot, WIDE, age, WAITS + HITS_IN));
            default -> List.of();
        };
    }
}
