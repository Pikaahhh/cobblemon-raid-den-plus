package dev.raiddenplus.megafight;

import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** What the acts of ActsGuard share: getting to where they start, saying and sounding a move, who's about, hits of their own. */
abstract class GuardAct extends BossAct {
    static final int OFF = 0;
    private static final double ACCEL = 0.05;
    private static final double THERE = 0.6;
    private static final ZaMoves.Bullet BULLET = new ZaMoves.Bullet(0, 0.3, 0, 0, 0, 1, 0, false);
    private static final ZaMoves.Attack ATTACK = new ZaMoves.Attack(10, false, List.of(BULLET), false, 0, 0);
    private final List<Shot> shots = new ArrayList<>();

    GuardAct(MegaFight fight, ZaMoves.Move move, MoveAction.Placement placement) {
        super(fight, move, placement);
    }

    private long at = fight.tick;

    abstract boolean step();

    @Override
    final boolean tick() {
        long missed = fight.tick - at;
        at = fight.tick;
        for (long i = 0; i < missed; i++) {
            if (step()) return true;
        }
        return false;
    }

    final boolean walked(Vec3 to, double speed, int most) {
        Vec3 way = new Vec3(to.x - boss.entity.getX(), 0, to.z - boss.entity.getZ());
        double far = way.length();
        if (far <= THERE || age >= most) {
            boss.stand(null, ACCEL * 3, fight.tick);
            return true;
        }
        boss.steer(way.scale(Math.min(speed, far * 0.4) / far), ACCEL, to, fight.tick);
        return false;
    }

    final Vec3 middle() {
        return onFloor(fight.wallCentre);
    }

    final Vec3 onFloor(Vec3 at) {
        return new Vec3(at.x, fight.floor(at), at.z);
    }

    final @Nullable Vec3 nearest() {
        Vec3 at = null;
        for (Fighter f : fight.fighters.values()) {
            Vec3 p = fight.standing(f);
            if (p != null && (at == null || p.distanceToSqr(boss.entity.position()) < at.distanceToSqr(boss.entity.position()))) at = p;
        }
        return at;
    }

    final void faces() {
        boss.stand(nearest(), ACCEL, fight.tick);
    }

    final boolean faced() {
        Vec3 at = nearest();
        boss.stand(null, ACCEL * 3, fight.tick);
        if (at == null) return true;
        boss.turnTo(at, 2);
        return offBy(at) < 20;
    }

    final void says(ZaMoves.Move used) {
        fight.log(boss,
                Component.translatable("raid_den_plus.megafight.log.used", boss.pokemon.getDisplayName(false), MegaFight.moveName(used)),
                used);
    }

    final void sound(Vec3 at, SoundEvent sound, double loud, double pitch) {
        MegaFightSounds.play(fight.level, at, sound, SoundSource.HOSTILE, (float) (MegaFightSounds.BOSS_VOLUME * loud), (float) pitch);
    }

    final void charges(ZaMoves.Move used) {
        sound(boss.centre(), MegaFightSounds.charge(used, true), 1, 1);
    }

    final void releases(ZaMoves.Move used, Vec3 at) {
        sound(at, MegaFightSounds.release(used, true), 1, 1);
    }

    final void poses(String clip, int instead, int loop, int ticks) {
        fight.pose(boss, clip, loop > 0 ? MegaActs.packed(instead, loop) : instead, ticks);
    }

    final void struck(String clip, int instead) {
        fight.pose(boss, clip, instead, -1);
    }

    final double in() {
        int in = 0;
        for (Fighter f : fight.fighters.values()) {
            if (!f.out) in++;
        }
        return Mth.clamp(in / (double) Math.max(1, fight.fighters.size()), 0.5, 1);
    }

    final MoveAction use(ZaMoves.Move used, double partner) {
        MoveAction a = new MoveAction(boss, used, -1, null, null, fight.tick, MoveAction.Placement.AROUND_USER);
        a.zaFull = true;
        a.damageScale = partner;
        return a;
    }

    final Shot hit(MoveAction a, Vec3 at, Vec3 velocity, double radius, int ticks, double trainer) {
        ZaMoves.Attack attack = a.move.attacks().isEmpty() ? ATTACK : a.move.attacks().getFirst();
        Shot s = new Shot(a, attack, attack.bullets().isEmpty() ? BULLET : attack.bullets().getFirst(), at, velocity, fight.tick + ticks,
                radius);
        s.starts = Math.max(1, fight.tick - 1);
        s.trainer = trainer;
        shots.removeIf(o -> o.spent || fight.tick > o.until);
        shots.add(s);
        fight.add(s);
        return s;
    }

    final void stopHits() {
        for (Shot s : shots) {
            s.spent = true;
        }
        shots.clear();
    }

    final @Nullable Fighter target() {
        return fight.pickFocus();
    }

    @Override
    void drop() {
        stopHits();
        phase = OFF;
        age = 0;
        tell(OFF, boss.entity.position(), Vec3.ZERO, 0, 0, 0, 0);
    }
}
