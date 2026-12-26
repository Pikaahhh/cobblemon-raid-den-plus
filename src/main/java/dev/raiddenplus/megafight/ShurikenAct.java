package dev.raiddenplus.megafight;

import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Mega Greninja's Water Shuriken: it throws the great one it rides on. */
final class ShurikenAct extends BossAct {
    static final int SMALL = 8;
    private static final int FEW = 2;
    private static final int MOST = 12;
    private static final int LIVES = 56;
    static final double SMALL_WIDE = 0.9;
    private static final double SMALL_SPEED = 0.8;
    private static final double SMALL_TRAINER = 10;
    private static final double SMALL_PARTNER = 0.8;
    static final int WIND = 1;
    static final int FLY = 2;
    static final int HOME = 3;
    static final int CAUGHT = 4;
    static final int AIM = 30;
    static final int REST = 16;
    static final double SPEED = 1.5;
    static final double HIGH = 0.9;
    private static final int LINES = 11;
    static final double WIDE = 2.6;
    private static final double RIM = 2.2;
    private static final double TRAINER = 35;
    private static final double PARTNER = 5;
    private static final int EVERY = 20;
    private static final int LONGEST = 700;

    record Line(Vec3 from, Vec3 to) {
        double length() {
            return to.subtract(from).horizontalDistance();
        }

        Vec3 way() {
            Vec3 d = new Vec3(to.x - from.x, 0, to.z - from.z);
            return d.lengthSqr() < 1.0E-6 ? new Vec3(0, 0, 1) : d.normalize();
        }
    }

    private Line line, next;
    private double on;
    private int lines, out;
    private @Nullable Shot shot;

    ShurikenAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.LINE);
        action.damageScale = PARTNER;
        phase = WIND;
        Vec3 from = floor(boss.entity.position());
        line = aimed(from);
        next = off(line);
        fight.bigStarted();
        fight.bossRoars();
        fight.pose(boss, "watershuriken_throw", -1);
        MegaFightSounds.play(fight.level, boss.centre(), MegaFightSounds.charge(move, true), SoundSource.HOSTILE,
                MegaFightSounds.BOSS_VOLUME, 1f);
        tell(WIND, boss.entity.position(), line.way(), WIDE, AIM, 0, 0);
    }

    @Override
    boolean tick() {
        age++;
        small.removeIf(Small::over);
        switch (phase) {
            case WIND -> {
                boss.stand(line.to, 0.1, fight.tick);
                if (age >= AIM) release();
            }
            case FLY, HOME -> {
                Fighter near = fight.pickFocus();
                boss.stand(near == null ? null : fight.standing(near), 0.1, fight.tick);
                fly();
            }
            default -> {
                boss.stand(null, 0.1, fight.tick);
                if (age >= REST && small.isEmpty()) {
                    drop();
                    return true;
                }
            }
        }
        return false;
    }

    private void release() {
        phase = FLY;
        age = 0;
        fight.pose(boss, "watershuriken_stand", MegaFightAnims.RELEASE_SPECIAL);
        ZaMoves.Attack attack = move.attacks().getFirst();
        shot = new Shot(action, attack, attack.bullets().getFirst(), line.from.add(0, HIGH, 0), Vec3.ZERO, fight.tick + LONGEST + 100,
                WIDE);
        shot.starts = fight.tick;
        shot.quiet = true;
        shot.repeatEvery = EVERY;
        shot.trainer = TRAINER;
        fight.add(shot);
        fight.log(boss,
                Component.translatable("raid_den_plus.megafight.log.used", boss.pokemon.getDisplayName(false), fight.moveName(move)), move);
        MegaFightSounds.play(fight.level, boss.centre(), MegaFightSounds.release(move, true), SoundSource.HOSTILE,
                MegaFightSounds.BOSS_VOLUME, 1f);
        say();
    }

    private void fly() {
        out++;
        on += SPEED;
        while (on >= line.length()) {
            if (phase == HOME) {
                caught();
                return;
            }
            on -= line.length();
            lines++;
            line = next;
            boolean home = lines >= LINES || out > LONGEST;
            if (home) {
                phase = HOME;
                age = 0;
                line = new Line(line.from, floor(boss.entity.position()));
            } else {
                next = lines == LINES - 1 ? new Line(line.to, floor(boss.entity.position())) : off(line);
            }
            Vec3 at = line.from;
            MegaFightSounds.play(fight.level, at, MegaFightSounds.impact(move, true), SoundSource.HOSTILE, MegaFightSounds.HIT_VOLUME,
                    0.9f);
            splits(at);
            if (shot != null) shot.pos = spot();
            say();
        }
        if (shot != null) shot.pos = spot();
        int met = shot == null ? 0 : shot.hits;
        if (met > struck) splits(spot());
        struck = met;
    }

    private final class Small {
        final int id = ++smalls;
        final Shot shot;
        Line line;
        double on;
        int left = LIVES;

        Small(Line line) {
            this.line = line;
            MoveAction use = new MoveAction(boss, move, -1, null, null, fight.tick, MoveAction.Placement.LINE);
            use.zaFull = true;
            use.damageScale = SMALL_PARTNER;
            ZaMoves.Attack attack = move.attacks().getFirst();
            shot = new Shot(use, attack, attack.bullets().getFirst(), line.from.add(0, HIGH, 0), Vec3.ZERO, fight.tick + LIVES + 5,
                    SMALL_WIDE);
            shot.starts = fight.tick + 4;
            shot.quiet = true;
            shot.repeatEvery = EVERY;
            shot.trainer = SMALL_TRAINER;
            fight.add(shot);
        }

        Vec3 at() {
            return line.from.add(line.way().scale(on)).add(0, HIGH, 0);
        }

        void told() {
            tell(SMALL, at(), line.way().scale(SMALL_SPEED), SMALL_WIDE,
                    (int) Math.max(1, Math.min(left, Math.ceil((line.length() - on) / SMALL_SPEED))), id, 0);
        }

        boolean over() {
            if (--left <= 0) {
                shot.spent = true;
                tell(SMALL, at(), Vec3.ZERO, SMALL_WIDE, 0, id, 0);
                return true;
            }
            on += SMALL_SPEED;
            if (on >= line.length()) {
                on -= line.length();
                line = off(line);
                told();
            }
            shot.pos = at();
            return false;
        }
    }

    private final List<Small> small = new ArrayList<>();
    private int smalls, struck;

    private void splits(Vec3 at) {
        Vec3 from = new Vec3(at.x, line.from.y, at.z);
        Vec3 in = new Vec3(fight.wallCentre.x - at.x, 0, fight.wallCentre.z - at.z);
        in = in.lengthSqr() < 1 ? line.way() : in.normalize();
        for (int i = 0; i < FEW && small.size() < MOST; i++) {
            Small s = new Small(until(from, in.yRot((float) Math.toRadians((i * 2 - 1) * (20 + 45 * fight.random.nextDouble())))));
            small.add(s);
            s.told();
        }
    }

    private Vec3 spot() {
        Vec3 at = line.from.lerp(line.to, Mth.clamp(on / Math.max(1.0E-3, line.length()), 0, 1));
        return new Vec3(at.x, line.from.y + HIGH, at.z);
    }

    private void say() {
        tell(phase, spot(), line.way().scale(SPEED), WIDE, (int) Math.ceil((line.length() - on) / SPEED), lines,
                (line.length() - on) / SPEED);
    }

    private void caught() {
        stop();
        phase = CAUGHT;
        fight.pose(boss, "watershuriken_catch", -1);
        age = 0;
        tell(CAUGHT, boss.entity.position(), Vec3.ZERO, WIDE, REST, 0, 0);
    }

    private Vec3 floor(Vec3 at) {
        return new Vec3(at.x, fight.floor(fight.wallCentre), at.z);
    }

    private Line until(Vec3 from, Vec3 way) {
        return new Line(from,
                from.add(way.scale(reach(from.x - fight.wallCentre.x, from.z - fight.wallCentre.z, way.x, way.z, fight.wallRadius - RIM))));
    }

    static double reach(double x, double z, double dx, double dz, double r) {
        double half = x * dx + z * dz;
        return Math.max(0.5, -half + Math.sqrt(Math.max(0, half * half - x * x - z * z + r * r)));
    }

    private Line off(Line l) {
        Vec3 way = l.way();
        Vec3 in = new Vec3(fight.wallCentre.x - l.to.x, 0, fight.wallCentre.z - l.to.z).normalize();
        return until(l.to, way.subtract(in.scale(2 * way.dot(in))).normalize());
    }

    private Line aimed(Vec3 from) {
        Fighter f = fight.pickFocus();
        Vec3 target = f == null ? null : fight.standing(f);
        if (target == null) target = fight.wallCentre;
        Vec3 to = new Vec3(target.x - from.x, 0, target.z - from.z);
        Vec3 straight = to.lengthSqr() < 0.25 ? boss.forward() : to.normalize();
        record Way(Line line, double worth) {
        }
        List<Way> ways = new ArrayList<>();
        for (int turn = -44; turn <= 44; turn += 2) {
            Line a = until(from, straight.yRot((float) Math.toRadians(turn)));
            Line b = off(a);
            Line c = off(b);
            double past = away(target, a);
            double again = Math.min(away(target, b), away(target, c));
            double middle = away(fight.wallCentre, a);
            ways.add(new Way(a, Math.abs(past - 3) + again + (middle < 1 ? 4 : Math.max(0, middle - 8))));
        }
        ways.sort(Comparator.comparingDouble(Way::worth));
        return ways.get(fight.random.nextInt(4)).line;
    }

    private static double away(Vec3 at, Line l) {
        Vec3 way = l.way();
        double x = at.x - l.from.x;
        double z = at.z - l.from.z;
        double along = Mth.clamp(x * way.x + z * way.z, 0, l.length());
        return Math.hypot(x - way.x * along, z - way.z * along);
    }

    @Override
    List<MegaFightNet.Mark> marks() {
        if (phase == WIND) return List.of(mark(line, 0, 0, age, AIM));
        if (phase == HOME) return List.of(mark(line, lines, on, 0, 0));
        if (phase != FLY) return List.of();
        int whole = (int) Math.ceil(line.length() / SPEED);
        return List.of(mark(line, lines, on, 0, 0), mark(next, lines + 1, 0, (int) (on / SPEED), whole));
    }

    private MegaFightNet.Mark mark(Line l, int which, double from, int gone, int of) {
        Vec3 way = l.way();
        Vec3 at = l.from.add(way.scale(from));
        return new MegaFightNet.Mark(-(action.id * 64 + which), MegaFightNet.MARK_LINE, (float) at.x, (float) at.y, (float) at.z,
                (float) WIDE, (float) way.x, (float) way.z, (float) Math.max(0.1, l.length() - from), gone, of);
    }

    private void stop() {
        if (shot != null) shot.spent = true;
        shot = null;
    }

    @Override
    void drop() {
        stop();
        for (Small s : small) {
            s.shot.spent = true;
            tell(SMALL, s.at(), Vec3.ZERO, SMALL_WIDE, 0, s.id, 0);
        }
        small.clear();
        if (phase == FLY || phase == HOME) fight.pose(boss, "", -1);
        phase = 0;
        age = 0;
        tell(0, boss.entity.position(), Vec3.ZERO, 0, 0, 0, 0);
    }
}
