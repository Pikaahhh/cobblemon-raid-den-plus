package dev.raiddenplus.megafight;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Mega Emboar's Fire Spin. */
final class FireSpinAct extends GuardAct {
    static final int SEEK = 1;
    static final int RAISES = 2;
    static final int SLAMS = 3;
    static final int SPINS = 4;
    static final int ROLLS = 5;
    static final int DIES = 6;
    static final int HOOP_AT = 7;
    static final int WALK = 80;
    static final int AFTER = 14;
    static final int SPIN = 30;
    static final int ROLL = 230;
    static final int GOES = 12;
    private static final int[] WARNS = FieldShape.SLAM_WARNS;
    private static final double[] WIDE = FieldShape.SLAMS;
    static final int HITS = 3;
    private static final double SLAM_HURTS = 28;
    private static final double SLAM_PARTNER = 4;
    static final int HOOPS = 6;
    static final double HOOP = 1.7;
    static final double THICK = 0.4;
    static final double SPEED = 0.25;
    static final double STARTS = 2.2;
    private static final double HURTS = 16;
    private static final double PARTNER = 2.5;
    static final int AGAIN = 24;
    private static final double TURNS = 1.5;
    private static final double ASIDE = 10;
    private static final int WORD = 3;
    private static final int STILL = 8;
    private static final double WALKS = 0.3;

    private static final class Hoop {
        Vec3 at, way;
        Shot shot;
    }

    private final List<Hoop> hoops = new ArrayList<>();
    private int slam;
    private Vec3 staff = Vec3.ZERO;

    FireSpinAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AROUND_USER);
        phase = SEEK;
    }

    private void raises() {
        phase = RAISES;
        age = 0;
        Vec3 near = nearest();
        Vec3 way = near == null ? boss.forward() : near.subtract(boss.entity.position()).multiply(1, 0, 1);
        if (way.lengthSqr() < 0.01) way = boss.forward();
        staff = onFloor(boss.entity.position().add(way.normalize().scale(boss.halfWidth() + 0.8)));
        charges(move);
        poses(slam == 0 ? "staffslam" : "staffslam2", MegaActs.CLOSE, 0, WARNS[slam]);
        tell(RAISES, staff, Vec3.ZERO, WIDE[slam], WARNS[slam], slam, 0);
    }

    @Override
    boolean step() {
        age++;
        if (phase == RAISES) {
            boss.stand(null, 0.05, fight.tick);
            if (age < WARNS[slam] - STILL) boss.turnTo(staff, 2);
        } else if (phase == SLAMS) {
            boss.stand(null, 0.05, fight.tick);
        } else if (phase != SEEK) {
            faces();
        }
        switch (phase) {
            case SEEK -> {
                if (!walked(middle(), WALKS, WALK)) return false;
                fight.bigStarted();
                fight.bossRoars();
                says(move);
                raises();
            }
            case RAISES -> {
                if (age < WARNS[slam]) return false;
                phase = SLAMS;
                age = 0;
                hit(use(move, SLAM_PARTNER), staff.add(0, 0.5, 0), Vec3.ZERO, WIDE[slam], HITS, SLAM_HURTS);
                struck(slam == 0 ? "staffslam" : "staffslam2", MegaFightAnims.RELEASE_PHYSICAL);
                sound(staff, MegaFightSounds.BOSS_BIG_RELEASE, 0.8, slam == 0 ? 1.1 : 0.95);
                sound(staff, MegaFightSounds.impact(move, true), 1, 0.8);
                tell(SLAMS, staff, Vec3.ZERO, WIDE[slam], AFTER, slam, 0);
            }
            case SLAMS -> {
                if (age < AFTER) return false;
                if (++slam < WARNS.length) {
                    raises();
                } else {
                    phase = SPINS;
                    age = 0;
                    charges(move);
                    poses("firespin", MegaActs.FIRED, 0, SPIN);
                    tell(SPINS, staff, Vec3.ZERO, HOOP, SPIN, 0, 0);
                }
            }
            case SPINS -> {
                if (age < SPIN) return false;
                phase = ROLLS;
                age = 0;
                releases(move, boss.centre());
                struck("firespin", MegaFightAnims.RELEASE_SPECIAL);
                lets();
            }
            case ROLLS -> {
                if (age == 12) poses("firespinhold", -1, 0, 0);
                rolls();
                if (age % 40 == 0) sound(boss.centre(), MegaFightSounds.release(move, true), 0.4, 0.8);
                if (age < ROLL) return false;
                stopHits();
                phase = DIES;
                age = 0;
                tell(DIES, middle(), Vec3.ZERO, HOOP, GOES, 0, 0);
            }
            default -> {
                if (age < GOES) return false;
                drop();
                return true;
            }
        }
        return false;
    }

    private void lets() {
        double turn = fight.random.nextDouble() * Math.PI * 2;
        for (int i = 0; i < HOOPS; i++) {
            Hoop h = new Hoop();
            double a = turn + 2 * Math.PI * i / HOOPS;
            h.way = new Vec3(Math.cos(a), 0, Math.sin(a));
            h.at = onFloor(boss.entity.position().add(h.way.scale(boss.halfWidth() + STARTS)));
            h.shot = hit(use(move, PARTNER), h.at.add(0, 0.5, 0), Vec3.ZERO, HOOP, ROLL, HURTS);
            h.shot.repeatEvery = AGAIN;
            h.shot.where = box -> FieldShape.hoop((box.minX + box.maxX) / 2 - h.at.x, box.minY - h.at.y, (box.minZ + box.maxZ) / 2 - h.at.z,
                    h.way.x, h.way.z, box.getXsize() / 2);
            hoops.add(h);
            shows(i);
        }
    }

    private void shows(int i) {
        Hoop h = hoops.get(i);
        tell(HOOP_AT, h.at, h.way.scale(SPEED), HOOP, ROLL - age, i, 0);
    }

    private void rolls() {
        for (int i = 0; i < hoops.size(); i++) {
            Hoop h = hoops.get(i);
            h.way = after(h, i);
            Vec3 on = h.at.add(h.way.scale(SPEED));
            Vec3 out = new Vec3(on.x - fight.wallCentre.x, 0, on.z - fight.wallCentre.z);
            if (out.length() > fight.wallRadius - HOOP * 0.7 && out.dot(h.way) > 0) {
                turnsBack(h, out.normalize());
                shows(i);
            } else {
                h.at = onFloor(on);
            }
            h.shot.pos = h.at.add(0, 0.5, 0);
            if ((age + i) % WORD == 0) shows(i);
        }
    }

    private Vec3 after(Hoop h, int i) {
        List<Vec3> on = new ArrayList<>();
        for (Fighter f : fight.fighters.values()) {
            if (fight.standing(f) instanceof Vec3 p) on.add(p);
        }
        if (on.isEmpty()) return h.way;
        Vec3 to = on.get(i % on.size()).subtract(h.at);
        if (to.horizontalDistance() < 0.5) return h.way;
        double want = Math.toDegrees(Math.atan2(to.z, to.x)) + ASIDE * (i % 3 - 1);
        double now = Math.toDegrees(Math.atan2(h.way.z, h.way.x));
        double a = Math.toRadians(now + Mth.clamp(Mth.wrapDegrees(want - now), -TURNS, TURNS));
        return new Vec3(Math.cos(a), 0, Math.sin(a));
    }

    private void turnsBack(Hoop h, Vec3 out) {
        Fighter f = target();
        Vec3 p = f == null ? null : fight.standing(f);
        Vec3 to = (p == null ? middle() : p).subtract(h.at);
        double a = Math.atan2(to.z, to.x) + Math.toRadians((fight.random.nextDouble() * 2 - 1) * ASIDE);
        Vec3 way = new Vec3(Math.cos(a), 0, Math.sin(a));
        h.way = way.dot(out) > -0.3 ? way.subtract(out.scale(way.dot(out) + 0.5)).normalize() : way;
    }
}
