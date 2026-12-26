package dev.raiddenplus.megafight;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** A boss's own special attack, run step by step. */
abstract class BossAct {
    final MegaFight fight;
    final Combatant boss;
    final ZaMoves.Move move;
    final MoveAction action;
    BossActs.Entry entry;
    MoveFile file = MoveFile.NOTHING;
    int phase, age;

    BossAct(MegaFight fight, ZaMoves.Move move, MoveAction.Placement placement) {
        this.fight = fight;
        this.boss = fight.boss;
        this.move = move;
        this.action = new MoveAction(boss, move, -1, null, null, fight.tick, placement);
        action.zaFull = true;
    }

    abstract boolean tick();

    abstract void drop();

    boolean away() {
        return false;
    }

    boolean outlasts() {
        return false;
    }

    double taken(Shot hit, Combatant by, double damage) {
        return damage;
    }

    boolean evades(Shot hit) {
        return false;
    }

    boolean unmoved() {
        return false;
    }

    boolean hides() {
        return false;
    }

    final void looks(Vec3 at, float most) {
        float to = boss.yawTo(at);
        float now = boss.entity.getYRot();
        if (!Float.isNaN(to)) {
            boss.faceYaw(now + Mth.clamp(Mth.wrapDegrees(to - now), -most, most));
        }
    }

    private static final double LONGEST_FRONT = 6;

    final double front() {
        return Mth.clamp(PartnerPlace.size(boss.entity).front(), boss.halfWidth(), LONGEST_FRONT);
    }

    final Vec3 roomFrom(Vec3 who, double far) {
        Vec3 here = boss.entity.position();
        Vec3 off = here.subtract(who).multiply(1, 0, 1);
        Vec3 best = here;
        double most = off.length();
        if (most >= far) return here;
        if (most < 0.1) off = fight.wallCentre.subtract(who).multiply(1, 0, 1);
        double way = Math.atan2(off.z, off.x);
        for (int i = 0; i < 24; i++) {
            double a = way + (i % 2 == 0 ? 1 : -1) * Math.PI / 12 * ((i + 1) / 2);
            Vec3 at = fight.inside(who.add(Math.cos(a) * far, 0, Math.sin(a) * far), boss.halfWidth());
            double out = at.subtract(who).horizontalDistance();
            if (out >= far - 0.3) return at;
            if (out > most) {
                most = out;
                best = at;
            }
        }
        return best;
    }

    final boolean stepsTo(Vec3 at, Vec3 face, double speed) {
        Vec3 way = at.subtract(boss.entity.position()).multiply(1, 0, 1);
        double far = way.length();
        if (far < 0.4) return true;
        boss.steer(way.scale(Math.min(speed, far * 0.4) / far), 0.08, face, fight.tick);
        return false;
    }

    final float offBy(Vec3 at) {
        float to = boss.yawTo(at);
        return Float.isNaN(to) ? 0 : Math.abs(Mth.wrapDegrees(to - boss.entity.getYRot()));
    }

    List<MegaFightNet.Mark> marks() {
        return List.of();
    }

    final void tell(int step, Vec3 at, Vec3 way, double radius, int ticks, int flags, double more) {
        fight.fx(MegaFightNet.FX_ACT, action, step, at, way, radius, ticks, flags, more);
    }
}
