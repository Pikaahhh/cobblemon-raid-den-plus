package dev.raiddenplus.megafight;

import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.function.Predicate;

/** What the beams, streams and blasts share: lanes over the arena's floor out to its barrier, and hits that cover them. */
abstract class BeamAct extends BossAct {
    static final int OFF = 0;
    private static final int GRACE = 2;
    private static final double TALL = 2.6;

    BeamAct(MegaFight fight, ZaMoves.Move move, double partner) {
        super(fight, move, MoveAction.Placement.LINE);
        action.damageScale = partner;
    }

    final double floor() {
        return fight.floor(fight.wallCentre);
    }

    final Vec3 onFloor(Vec3 at) {
        Vec3 in = fight.inside(at, 0.5);
        return new Vec3(in.x, floor(), in.z);
    }

    final Vec3 aim() {
        Fighter f = fight.pickFocus();
        Vec3 at = f == null ? null : fight.standing(f);
        return onFloor(at == null ? fight.wallCentre : at);
    }

    final double reach(Vec3 from, Vec3 way) {
        return ShurikenAct.reach(from.x - fight.wallCentre.x, from.z - fight.wallCentre.z, way.x, way.z, fight.wallRadius);
    }

    final Vec3 way(Vec3 from, Vec3 to) {
        Vec3 off = new Vec3(to.x - from.x, 0, to.z - from.z);
        return off.lengthSqr() < 0.25 ? boss.forward() : off.normalize();
    }

    static Vec3 turned(Vec3 way, double degrees) {
        double a = Math.toRadians(degrees);
        double c = Math.cos(a);
        double s = Math.sin(a);
        return new Vec3(way.x * c - way.z * s, 0, way.x * s + way.z * c);
    }

    final Shot covers(MoveAction use, Vec3 at, double wide, double trainer, int ticks, int every, @Nullable Predicate<AABB> where) {
        ZaMoves.Attack attack = use.move.attacks().getFirst();
        Shot s = new Shot(use, attack, attack.bullets().getFirst(), at.add(0, 0.5, 0), Vec3.ZERO, fight.tick + ticks, wide);
        s.starts = fight.tick;
        s.quiet = true;
        s.repeatEvery = every;
        s.trainer = trainer;
        s.grace = GRACE;
        s.where = where;
        fight.add(s);
        return s;
    }

    final boolean in(AABB box, Vec3 from, Vec3 way, double near, double far, double wide) {
        if (far <= near || box.minY > floor() + TALL) return false;
        double x = (box.minX + box.maxX) / 2 - from.x;
        double z = (box.minZ + box.maxZ) / 2 - from.z;
        double half = Math.max(box.getXsize(), box.getZsize()) / 2;
        return off(x, z, way.x, way.z, near, far) <= wide + half;
    }

    static double off(double x, double z, double wx, double wz, double near, double far) {
        double on = Mth.clamp(x * wx + z * wz, near, far);
        return Math.hypot(x - wx * on, z - wz * on);
    }

    final MegaFightNet.Mark lane(int which, Vec3 from, Vec3 way, double length, double wide, int age, int of) {
        return new MegaFightNet.Mark(-(action.id * 64 + which), MegaFightNet.MARK_LINE, (float) from.x, (float) floor(), (float) from.z,
                (float) wide, (float) way.x, (float) way.z, (float) Math.max(0.1, length), Math.max(0, age), of);
    }

    final MegaFightNet.Mark ring(int which, Vec3 at, double radius, int age, int of) {
        return new MegaFightNet.Mark(-(action.id * 64 + which), MegaFightNet.MARK_RING, (float) at.x, (float) floor(), (float) at.z,
                (float) radius, 0, 0, 0, Math.max(0, age), of);
    }

    final void sound(Vec3 at, SoundEvent sound) {
        MegaFightSounds.play(fight.level, at, sound, SoundSource.HOSTILE, MegaFightSounds.BOSS_VOLUME, 1f);
    }

    final void charges(ZaMoves.Move which) {
        sound(boss.centre(), MegaFightSounds.charge(which, true));
    }

    final void releases(ZaMoves.Move which) {
        sound(boss.centre(), MegaFightSounds.release(which, true));
    }

    final void says(ZaMoves.Move which) {
        fight.log(boss,
                Component.translatable("raid_den_plus.megafight.log.used", boss.pokemon.getDisplayName(false), MegaFight.moveName(which)),
                which);
    }

    static void over(@Nullable Shot s) {
        if (s != null) s.spent = true;
    }

    final void off() {
        phase = OFF;
        age = 0;
        tell(OFF, boss.entity.position(), Vec3.ZERO, 0, 0, 0, 0);
    }
}
