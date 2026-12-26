package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Mega Charizard X's Flare Blitz. */
final class FlareBlitzAct extends LeapAct {
    static final int WARN = 1;
    static final int CHARGE = 2;
    static final int REST = 3;
    static final int MOST = 5;
    static final int FEWER = 4;
    static final int FIRST = 46;
    static final int FIXED = 20;
    static final int TURNS = 17;
    static final int RESTS = 50;
    static final double FAST = 1.45;
    static final double OVER = 0.6;
    static final double EDGE = 1.2;
    private static final int EASE = 3;
    static final double WIDE = 1.7;
    static final double TRAINER = 34;
    private static final double PARTNER = 0.8;
    static final double SHORTEST = 9;

    private Vec3 way = Vec3.ZERO;
    private Vec3 nextWay = Vec3.ZERO;
    private double whole, nextWhole, gone;
    private int legs, ticks, fixed;

    FlareBlitzAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, PARTNER);
        begin(WARN);
    }

    private int most() {
        return boss.hp < boss.maxHp / 2 ? MOST : FEWER;
    }

    @Override
    void begun() {
        switch (phase) {
            case WARN -> {
                boolean first = legs == 0;
                ticks = first ? FIRST : TURNS;
                fixed = first ? FIXED : TURNS;
                looks(false, -1, from, WIDE, ticks);
                charges();
                if (first) {
                    boss.stopSlide();
                    fight.bossRoars();
                    aim(from);
                } else {
                    way = nextWay;
                    whole = nextWhole;
                    boss.faceYaw(yaw(way));
                }
                pose(first ? "ready" : "turn", -1, 0, true);
                tell(WARN, from, way, WIDE, ticks, 0, 0);
            }
            case CHARGE -> {
                if (legs++ == 0) says();
                gone = 0;
                boss.faceYaw(yaw(way));
                int takes = (int) Math.ceil(whole / FAST) + EASE;
                pose("dash", -1, 0, true);
                shows(MegaFightNet.FX_DASH, false, -1, to, WIDE, takes);
                releases(boss.centre());
                sweep(WIDE, TRAINER, 4 * takes);
                tell(CHARGE, from, way, WIDE, takes, 0, 0);
            }
            case REST -> {
                pose("land", -1, 0, true);
                tell(REST, from, Vec3.ZERO, WIDE, RESTS, 0, 0);
            }
            default -> {
            }
        }
    }

    @Override
    boolean tick() {
        age++;
        switch (phase) {
            case WARN -> {
                if (legs == 0 && age < ticks - fixed) {
                    aim(from);
                    boss.turnTo(to, 3);
                }
                double up = legs == 0 ? OVER * eased(age / 14.0) : OVER;
                Vec3 at = from.add(way.scale(-0.8 * eased((age - ticks + 9) / 9.0)));
                fly(new Vec3(at.x, fight.floor(at) + up, at.z));
                if (age >= ticks) begin(CHARGE);
            }
            case CHARGE -> {
                gone = Math.min(whole, gone + FAST * Math.min(1, age / (double) EASE));
                Vec3 at = from.add(way.scale(gone));
                fly(new Vec3(at.x, fight.floor(at) + OVER, at.z));
                swept();
                if (ranInto()) shows(MegaFightNet.FX_SHOT, false, 0, at.add(0, 1, 0), WIDE, 6);
                if (another()) next();
                if (gone >= whole) {
                    boolean on = another();
                    stopShot();
                    begin(on ? WARN : REST);
                }
            }
            case REST -> {
                double down = eased(age / 10.0);
                if (down < 1) {
                    fly(new Vec3(from.x, fight.floor(from) + OVER * (1 - down), from.z));
                } else {
                    if (age == 10) land(from);
                    stand(where());
                }
                if (age >= RESTS) {
                    drop();
                    return true;
                }
            }
            default -> {
            }
        }
        return false;
    }

    private boolean another() {
        return legs < most() && where() != null;
    }

    private void aim(Vec3 here) {
        Vec3 at = under();
        Vec3 off = at == null ? Vec3.ZERO : new Vec3(at.x - here.x, 0, at.z - here.z);
        way = off.lengthSqr() < 0.25 ? boss.forward() : off.normalize();
        whole = far(here, way);
        to = here.add(way.scale(whole));
    }

    private void next() {
        Vec3 at = under();
        Vec3 here = from.add(way.scale(whole));
        if (at == null) return;
        Vec3 off = new Vec3(at.x - here.x, 0, at.z - here.z);
        nextWay = off.lengthSqr() < 0.25 ? way.scale(-1) : off.normalize();
        nextWhole = far(here, nextWay);
        if (nextWhole < SHORTEST) {
            Vec3 mid = fight.wallCentre.subtract(here);
            nextWay = nextWay.add(new Vec3(mid.x, 0, mid.z).normalize()).normalize();
            nextWhole = far(here, nextWay);
        }
        to = here.add(nextWay.scale(nextWhole));
    }

    private double far(Vec3 here, Vec3 along) {
        return Math.max(1, flat(here, edge(onFloor(here), along)) - EDGE - boss.halfWidth());
    }

    @Override
    List<MegaFightNet.Mark> marks() {
        int now = legs % 2;
        if (phase == WARN) return List.of(lane(now, from, way, whole, WIDE, age - ticks + fixed, age <= ticks - fixed ? 0 : fixed));
        if (phase != CHARGE) return List.of();
        MegaFightNet.Mark on = lane(1 - now, from, way, whole, WIDE, FIXED, FIXED);
        return nextWhole <= 0 || !another() ? List.of(on)
                : List.of(on, lane(now, from.add(way.scale(whole)), nextWay, nextWhole, WIDE, 0, 0));
    }
}
