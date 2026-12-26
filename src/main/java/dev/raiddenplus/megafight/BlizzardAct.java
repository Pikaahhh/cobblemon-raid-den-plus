package dev.raiddenplus.megafight;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Mega Abomasnow's Blizzard, which covers most of the arena. */
final class BlizzardAct extends GuardAct {
    static final int WARN = 1;
    static final int BLOWS = 2;
    static final int ENDS = 3;
    static final int SEEK = 4;
    private static final double ROOM = 6;
    private static final double WALKS = 0.36;
    private static final int WALK = 70;
    static final int WARNS = 76;
    static final int STAYS = 100;
    static final int AHEAD = 66;
    static final int TIMES = 4;
    static final int DOWN = 20;
    static final double HURTS = 4;
    private static final double PARTNER = 0.45;
    static final int EVERY = 16;
    static final double LEAST = 9;
    static final double MOST = 12.5;
    static final double LENIENT = 0.4;
    static final double PACE = 0.75;
    private static final int LASTS = 14;
    private static final int ROLL_WAIT = 8;

    private int time;
    private Vec3 free, next, from;

    BlizzardAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AROUND_USER);
        phase = SEEK;
        from = middle();
        Vec3 near = nearest();
        if (near != null && near.subtract(from).horizontalDistance() < front() + ROOM)
            from = fight.inside(near.add(away(near).scale(front() + ROOM)), boss.halfWidth());
    }

    private Vec3 away(Vec3 who) {
        Vec3 off = middle().subtract(who).multiply(1, 0, 1);
        if (off.lengthSqr() < 1) off = boss.entity.position().subtract(who).multiply(1, 0, 1);
        return off.lengthSqr() < 0.01 ? boss.forward().scale(-1) : off.normalize();
    }

    private void begins() {
        age = 0;
        Vec3 all = Vec3.ZERO;
        int n = 0;
        for (Fighter f : fight.fighters.values()) {
            if (fight.standing(f) instanceof Vec3 p) {
                all = all.add(p);
                n++;
            }
        }
        double turn = fight.random.nextDouble() * Math.PI * 2;
        free = kept((n == 0 ? middle() : all.scale(1.0 / n)).add(Math.cos(turn) * 6, 0, Math.sin(turn) * 6));
        next = after(free);
        phase = WARN;
        fight.bigStarted();
        fight.bossRoars();
        says(move);
        charges(move);
        poses("blizzard", MegaActs.CLOSE, 0, WARNS);
        tell(WARN, free, Vec3.ZERO, FieldShape.free(fight.wallRadius), WARNS, 0, 0);
    }

    private Vec3 kept(Vec3 at) {
        return fight.inside(at, FieldShape.free(fight.wallRadius) - 0.5);
    }

    private Vec3 after(Vec3 from) {
        Vec3 best = from;
        for (int i = 0; i < 40; i++) {
            double turn = fight.random.nextDouble() * Math.PI * 2;
            double far = LEAST + (MOST - LEAST) * fight.random.nextDouble();
            Vec3 to = kept(from.add(Math.cos(turn) * far, 0, Math.sin(turn) * far));
            double went = to.subtract(from).horizontalDistance();
            if (went > best.subtract(from).horizontalDistance()) best = to;
            if (went >= LEAST) return to;
        }
        return best;
    }

    private void shows() {
        tell(BLOWS, free, time + 1 < TIMES ? next.subtract(free) : Vec3.ZERO, FieldShape.free(fight.wallRadius), STAYS, time, 0);
    }

    @Override
    boolean step() {
        age++;
        if (phase != SEEK) faces();
        switch (phase) {
            case SEEK -> {
                if (walked(from, WALKS, WALK)) begins();
            }
            case WARN -> {
                if (age < WARNS) return false;
                phase = BLOWS;
                age = 0;
                releases(move, boss.centre());
                sound(boss.centre(), MegaFightSounds.BOSS_BIG_RELEASE, 0.7, 1);
                struck("blizzard", MegaFightAnims.RELEASE_SPECIAL);
                Shot s = hit(use(move, PARTNER), middle().add(0, 0.5, 0), Vec3.ZERO, fight.wallRadius + 3, TIMES * STAYS, HURTS);
                s.repeatEvery = EVERY;
                s.soft = true;
                s.where = this::blown;
                shows();
            }
            case BLOWS -> {
                chills();
                if (age == 12 && time == 0) poses("blizzardhold", -1, 0, 0);
                if (age % 34 == 0) sound(fight.wallCentre.add(0, 2, 0), MegaFightSounds.release(move, true), 0.5, 0.8);
                if (age < STAYS) return false;
                age = 0;
                if (++time < TIMES) {
                    free = next;
                    next = after(free);
                    shows();
                } else {
                    stopHits();
                    phase = ENDS;
                    tell(ENDS, free, Vec3.ZERO, FieldShape.free(fight.wallRadius), DOWN, 0, 0);
                }
            }
            default -> {
                if (age < DOWN) return false;
                drop();
                return true;
            }
        }
        return false;
    }

    private boolean blown(AABB box) {
        return out((box.minX + box.maxX) / 2, (box.minZ + box.maxZ) / 2);
    }

    private boolean out(double x, double z) {
        return Math.hypot(x - free.x, z - free.z) > FieldShape.free(fight.wallRadius) + LENIENT;
    }

    private void chills() {
        if (age % 5 != 0) return;
        for (Fighter f : fight.fighters.values()) {
            if (fight.standing(f) instanceof Vec3 p && out(p.x, p.z)) fight.chill(f, PACE, LASTS, ROLL_WAIT);
        }
    }
}
