package dev.raiddenplus.megafight;

import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Mega Scolipede's Pin Missile. */
final class PinsAct extends BeamAct {
    static final int AIM = 1;
    static final int FIRES = 2;
    static final int FLIES = 8;
    static final int STUCK = 9;
    private static final int AIMS = 30;
    private static final int EACH = 5;
    private static final int TIMES = 3;
    private static final int MANY = EACH * TIMES;
    private static final int APART = 64;
    private static final int REST = 16;
    static final double FAST = 0.36;
    static final double TURNS = 12;
    static final int UP = 14;
    static final int LONGEST = 260;
    static final double NEAR = 4.5;
    static final double WIDE = 0.7;
    static final double CHEST = 1;
    private static final double TRAINER = 11;
    private static final double PARTNER = 1.2;
    private static final double FANS = 62;
    private static final int LATER = 3;

    private final class Pin {
        final int id;
        final @Nullable Fighter after;
        final Shot shot;
        Vec3 at, going;
        int age, up;
        boolean lost;

        Pin(int id, @Nullable Fighter after, Vec3 at, Vec3 going) {
            this.id = id;
            this.after = after;
            this.at = at;
            this.going = going;
            MoveAction use = new MoveAction(boss, move, -1, null, null, fight.tick, MoveAction.Placement.FLYING);
            use.zaFull = true;
            use.damageScale = PARTNER;
            shot = covers(use, at, WIDE, TRAINER, LONGEST + 60, 0, null);
            shot.pos = at;
            shot.pushes = 0.3;
        }
    }

    private final List<Pin> pins = new ArrayList<>();
    private int fired, rests;

    PinsAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, PARTNER);
        phase = AIM;
        fight.bigStarted();
        fight.bossRoars();
        fight.pose(boss, "pinmissile_brace", -1);
        charges(move);
        tell(AIM, boss.entity.position(), Vec3.ZERO, WIDE, AIMS, 0, 0);
    }

    @Override
    boolean tick() {
        age++;
        boss.stand(aim(), 0.05, fight.tick);
        if (phase == AIM) {
            if (age >= AIMS) {
                phase = FIRES;
                age = 0;
                says(move);
            }
            return false;
        }
        if (fired < MANY && age == 1 + fired / EACH * APART) {
            for (int i = 0; i < EACH; i++) {
                fire();
            }
        }
        for (Pin p : List.copyOf(pins)) {
            fly(p);
        }
        if (fired < MANY || !pins.isEmpty() || ++rests < REST) return false;
        drop();
        return true;
    }

    private void fire() {
        int id = fired++;
        List<Fighter> on = new ArrayList<>();
        for (Fighter f : fight.fighters.values()) {
            if (fight.standing(f) != null) on.add(f);
        }
        if (on.isEmpty()) return;
        int nth = id % EACH;
        Fighter f = on.get(id % on.size());
        double fan = FANS * (2.0 * nth / (EACH - 1) - 1);
        Vec3 side = turned(boss.forward(), fan < 0 ? 90 : -90);
        Vec3 at = boss.entity.position().add(0, boss.entity.getBbHeight() * 0.9, 0).add(side.scale(boss.halfWidth() * 0.4));
        Pin p = new Pin(id, f, at, side.scale(Math.tan(Math.toRadians(Math.abs(fan)))).add(0, 1, 0).normalize());
        p.up = UP + nth * LATER;
        pins.add(p);
        if (nth == 0) fight.pose(boss, "pinmissile_fire", MegaFightAnims.RELEASE_PHYSICAL);
        if (nth == 0) {
            MegaFightSounds.play(fight.level, at, MegaFightSounds.release(move, true), SoundSource.HOSTILE, MegaFightSounds.BOSS_VOLUME,
                    0.8f);
        }
        say(p);
    }

    private void fly(Pin p) {
        p.age++;
        Vec3 feet = p.after == null ? null : fight.standing(p.after);
        if (!p.lost && (feet == null || p.age > LONGEST)) lose(p, p.at.add(p.going.scale(6)));
        if (!p.lost && p.age > p.up) {
            Vec3 to = feet.add(0, CHEST, 0);
            p.going = towards(p.going, to.subtract(p.at), TURNS);
            if (fight.tick < p.after.invulnerableUntil && p.at.distanceTo(to) <= NEAR) lose(p, feet);
        }
        Vec3 next = p.at.add(p.going.scale(FAST));
        Vec3 stands = fight.solids.isEmpty() ? null : fight.solids.meets(p.at, next);
        p.at = stands != null ? stands : next;
        p.shot.pos = p.at;
        if (!p.lost && (!p.shot.hitTrainers.isEmpty() || !p.shot.action.trainersHit.isEmpty()) || stands != null
                || p.at.y <= floor() + 0.1) {
            pins.remove(p);
            over(p.shot);
            tell(STUCK, p.at, p.going, WIDE, 0, p.id, p.at.y <= floor() + 0.1 ? 1 : 0);
            return;
        }
        say(p);
    }

    private void lose(Pin p, Vec3 to) {
        p.lost = true;
        over(p.shot);
        Vec3 way = new Vec3(to.x, floor() - 0.3, to.z).subtract(p.at);
        p.going = way.lengthSqr() < 0.01 ? new Vec3(0, -1, 0) : way.normalize();
        if (p.going.y > -0.12) p.going = new Vec3(p.going.x, -0.12, p.going.z).normalize();
    }

    static Vec3 towards(Vec3 going, Vec3 want, double most) {
        if (want.lengthSqr() < 1.0E-6) return going;
        want = want.normalize();
        double angle = Math.acos(Math.clamp(going.dot(want), -1, 1));
        double by = Math.toRadians(most);
        if (angle <= by) return want;
        Vec3 out = want.subtract(going.scale(going.dot(want)));
        out = out.lengthSqr() < 1.0E-6 ? new Vec3(-going.z, 0, going.x) : out.normalize();
        return going.scale(Math.cos(by)).add(out.scale(Math.sin(by))).normalize();
    }

    private void say(Pin p) {
        tell(FLIES, p.at, p.going.scale(FAST * 20), WIDE, 20, p.id, 0);
    }

    @Override
    void drop() {
        for (Pin p : pins) {
            over(p.shot);
            tell(STUCK, p.at, p.going, WIDE, 0, p.id, 0);
        }
        pins.clear();
        off();
    }
}
