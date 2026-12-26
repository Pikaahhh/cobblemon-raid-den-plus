package dev.raiddenplus.megafight;

import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Mega Latios's and Mega Latias's Luster Purge. */
final class LusterAct extends BossAct {
    static final int RISE = 1;
    static final int GATHER = 2;
    static final int PURGE = 3;
    static final int BACK = 4;
    static final int RING = 8;
    private static final int RISES = 30;
    private static final int GATHERS = 130;
    private static final int BACKS = 30;
    private static final int BURST = 12;
    static final int SIGN = 24;
    static final double THICK = 1.5;
    static final double PACE = 0.45;
    static final double STARTS = 1.5;
    static final double GAP = 18;
    static final double EACH = 45;
    private static final double TALL = 1.4;
    private static final double TRAINER = 35;
    private static final double PARTNER = 0.45;
    private static final int GRACE = 3;
    private static final double LOW = 1.4;
    private static final double HIGH = 5;
    private static final double EDGE = 1.5;

    private record Ring(long at, double gap, Shot shot) {
    }

    private final int many, apart;
    private final double glides;
    private final int side;
    private final List<Ring> rings = new ArrayList<>();
    private Vec3 from;
    private Vec3 to = Vec3.ZERO;
    private Vec3 spot = Vec3.ZERO;
    private double round;
    private int sent;
    private double lastGap;

    static BossActs.Maker maker(int many, int apart, double glides) {
        return (fight, move) -> new LusterAct(fight, move, many, apart, glides);
    }

    private LusterAct(MegaFight fight, ZaMoves.Move move, int many, int apart, double glides) {
        super(fight, move, MoveAction.Placement.AROUND_USER);
        this.many = many;
        this.apart = apart;
        this.glides = glides;
        action.damageScale = PARTNER;
        side = fight.random.nextBoolean() ? 1 : -1;
        from = boss.entity.position();
        Vec3 off = from.subtract(fight.wallCentre);
        round = off.horizontalDistance() < 0.5 ? fight.random.nextDouble() * 2 * Math.PI : Math.atan2(off.z, off.x);
        to = edge(LOW);
        begin(RISE);
    }

    private double out() {
        return fight.wallRadius - boss.halfWidth() - EDGE;
    }

    private double floor() {
        return fight.floor(fight.wallCentre);
    }

    private Vec3 edge(double high) {
        return new Vec3(fight.wallCentre.x + Math.cos(round) * out(), floor() + high, fight.wallCentre.z + Math.sin(round) * out());
    }

    private void begin(int next) {
        phase = next;
        age = 0;
        switch (next) {
            case GATHER -> {
                fight.bigStarted();
                fight.pose(boss, "lusterpurge_gather", -1);
                fight.check("");
                MegaFightSounds.play(fight.level, boss.centre(), MegaFightSounds.charge(move, true), SoundSource.HOSTILE,
                        MegaFightSounds.BOSS_VOLUME, 1f);
            }
            case PURGE -> {
                fight.checkOver();
                from = boss.entity.position();
                to = edge(HIGH);
                spot = new Vec3(from.x, floor(), from.z);
                fight.pose(boss, "lusterpurge_burst", MegaFightAnims.RELEASE_SPECIAL);
                fight.log(boss, Component.translatable("raid_den_plus.megafight.log.used", boss.pokemon.getDisplayName(false),
                        fight.moveName(move)), move);
                MegaFightSounds.play(fight.level, boss.centre(), MegaFightSounds.BOSS_BIG_RELEASE, SoundSource.HOSTILE,
                        MegaFightSounds.BOSS_VOLUME, 1f);
                MegaFightSounds.play(fight.level, boss.centre(), MegaFightSounds.release(move, true), SoundSource.HOSTILE,
                        MegaFightSounds.BOSS_VOLUME, 1f);
            }
            case BACK -> {
                fight.pose(boss, "", -1);
                from = boss.entity.position();
                to = fight.inside(from, boss.halfWidth());
            }
            default -> {
            }
        }
        tell(next, boss.entity.position(), Vec3.ZERO, boss.halfWidth(), lasts(next), 0, 0);
    }

    private int lasts(int which) {
        return switch (which) {
            case RISE -> RISES;
            case GATHER -> GATHERS;
            case PURGE -> BURST + SIGN + (many - 1) * apart + (int) Math.ceil((fight.wallRadius + out() - STARTS) / PACE) + 4;
            default -> BACKS;
        };
    }

    @Override
    boolean tick() {
        age++;
        double k = Mth.clamp(age / (double) lasts(phase), 0, 1);
        double eased = k * k * (3 - 2 * k);
        switch (phase) {
            case RISE -> glideTo(eased);
            case GATHER -> {
                double pace = glides * Mth.clamp(Math.min(age, GATHERS - age) / 15.0, 0, 1);
                round += side * pace / out();
                fight.stepTo(boss, edge(LOW));
                boss.aloft = true;
                face(fight.wallCentre);
            }
            case PURGE -> {
                double up = Mth.clamp(age / 20.0, 0, 1);
                glideTo(up * up * (3 - 2 * up));
                rings();
            }
            default -> glideTo(eased);
        }
        if (age < lasts(phase)) return false;
        if (phase == BACK) {
            drop();
            return true;
        }
        begin(phase + 1);
        return false;
    }

    private void glideTo(double k) {
        fight.stepTo(boss, from.lerp(to, k));
        boss.aloft = true;
        face(phase == RISE && k < 0.7 ? to : fight.wallCentre);
    }

    private void face(Vec3 at) {
        if (at.subtract(boss.entity.position()).horizontalDistance() > 0.5) boss.turnTo(at, 3);
    }

    private void rings() {
        int due = age - BURST - sent * apart;
        if (due == 0 && sent < many) {
            double gap = sent == 0 ? fight.random.nextDouble() * EACH : lastGap + EACH / 2 + (fight.random.nextDouble() - 0.5) * 10;
            lastGap = gap;
            sent++;
            send(gap);
        }
        for (Ring r : rings) {
            r.shot.radius = radius(r);
        }
    }

    private void send(double gap) {
        ZaMoves.Attack attack = move.attacks().getFirst();
        long at = fight.tick + SIGN;
        long lasts = (long) Math.ceil((fight.wallRadius + out() - STARTS) / PACE);
        Shot s = new Shot(action, attack, attack.bullets().getFirst(), spot.add(0, 0.5, 0), Vec3.ZERO, at + lasts, STARTS);
        s.starts = at;
        s.quiet = true;
        s.repeatEvery = 10000;
        s.trainer = TRAINER;
        s.grace = GRACE;
        Ring ring = new Ring(at, gap, s);
        s.where = box -> hits(box, ring);
        rings.add(ring);
        fight.add(s);
        MegaFightSounds.play(fight.level, spot, MegaFightSounds.charge(move, false), SoundSource.HOSTILE, MegaFightSounds.MOVE_VOLUME,
                1.1f);
        tell(RING, spot, new Vec3(side, 0, 0), STARTS, SIGN, sent, gap);
    }

    private double radius(Ring r) {
        return Math.max(STARTS, STARTS + (fight.tick - r.at) * PACE);
    }

    private boolean hits(AABB box, Ring r) {
        if (box.minY > spot.y + TALL) return false;
        double x = (box.minX + box.maxX) / 2 - spot.x;
        double z = (box.minZ + box.maxZ) / 2 - spot.z;
        return touched(Math.hypot(x, z), Math.toDegrees(Math.atan2(z, x)), Math.max(box.getXsize(), box.getZsize()) / 2, radius(r), r.gap);
    }

    static boolean touched(double far, double way, double half, double radius, double gap) {
        return Math.abs(far - radius) <= THICK / 2 + half && !open(way, gap);
    }

    static boolean open(double way, double gap) {
        double off = Mth.positiveModulo(way - gap + EACH / 2, EACH) - EACH / 2;
        return Math.abs(off) <= GAP / 2;
    }

    @Override
    void drop() {
        for (Ring r : rings) {
            r.shot.spent = true;
        }
        rings.clear();
        if (phase == GATHER || phase == PURGE) fight.pose(boss, "", -1);
        phase = 0;
        age = 0;
        ActsShot.down(fight, boss);
        tell(0, boss.entity.position(), Vec3.ZERO, 0, 0, 0, 0);
    }
}
