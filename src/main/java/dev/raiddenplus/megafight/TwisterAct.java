package dev.raiddenplus.megafight;

import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Mega Pidgeot's Twister. */
final class TwisterAct extends BossAct {
    static final int SIGN = 1;
    static final int STANDS = 2;
    static final int GONE = 3;
    static final int WARN = 40;
    private static final int LASTS = 400;
    private static final int MANY = 9;
    static final double WIDE = 1.6;
    static final double PACE = 0.16;
    private static final double TURN = 5;
    private static final double APART = 6;
    private static final double OFF_BOSS = 2.4;
    private static final int OUTWARD = 50;
    private static final double TRAINER = 30;
    private static final double PARTNER = 0.7;
    private static final int EVERY = 30;
    private static final int WORD = 4;

    private static final class Wind {
        Vec3 at;
        double way, want;
        long turns;
        @Nullable
        Shot shot;

        Wind(Vec3 at, double way) {
            this.at = at;
            this.way = want = way;
        }
    }

    private final List<Wind> winds = new ArrayList<>();

    TwisterAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AT_TARGET);
        action.damageScale = PARTNER;
        phase = SIGN;
        int many = MANY + (fight.players().size() > 1 ? 1 : 0);
        double start = fight.random.nextDouble() * 360;
        for (int i = 0; i < many; i++) {
            double way = start + 360.0 * i / many;
            double a = Math.toRadians(way);
            Vec3 at = fight.inside(boss.entity.position().add(new Vec3(Math.cos(a), 0, Math.sin(a)).scale(boss.halfWidth() + OFF_BOSS)),
                    WIDE);
            winds.add(new Wind(new Vec3(at.x, fight.floor(fight.wallCentre), at.z), way));
        }
        if (boss.action == null) {
            fight.bossRoars();
            fight.pose(boss, "twister", -1);
        } else {
            boss.entity.cry();
        }
        fight.log(boss,
                Component.translatable("raid_den_plus.megafight.log.used", boss.pokemon.getDisplayName(false), fight.moveName(move)), move);
        for (int i = 0; i < winds.size(); i++) {
            tell(SIGN, winds.get(i).at, Vec3.ZERO, WIDE, WARN, i, 0);
            MegaFightSounds.play(fight.level, winds.get(i).at, MegaFightSounds.charge(move, true), SoundSource.HOSTILE,
                    MegaFightSounds.MOVE_VOLUME, 0.9f);
        }
    }

    private static double flat(Vec3 a, Vec3 b) {
        return Math.hypot(a.x - b.x, a.z - b.z);
    }

    @Override
    boolean tick() {
        age++;
        if (phase == SIGN) {
            if (age < WARN) return winds.isEmpty();
            phase = STANDS;
            age = 0;
            for (Wind w : winds) {
                rise(w);
            }
        }
        for (int i = 0; i < winds.size(); i++) {
            Wind w = winds.get(i);
            wander(w);
            if (w.shot != null) w.shot.pos = w.at.add(0, 1, 0);
            if (age % WORD == 0) tell(STANDS, w.at.add(going(w).scale(WORD)), going(w), WIDE, LASTS - age, i, 0);
        }
        if (age < LASTS) return false;
        drop();
        return true;
    }

    private void rise(Wind w) {
        ZaMoves.Attack attack = move.attacks().getFirst();
        Shot s = new Shot(action, attack, attack.bullets().getFirst(), w.at.add(0, 1, 0), Vec3.ZERO, fight.tick + LASTS + 20, WIDE);
        s.starts = fight.tick;
        s.quiet = true;
        s.repeatEvery = EVERY;
        s.trainer = TRAINER;
        w.shot = s;
        fight.add(s);
        MegaFightSounds.play(fight.level, w.at, MegaFightSounds.release(move, true), SoundSource.HOSTILE, MegaFightSounds.MOVE_VOLUME, 1f);
    }

    private static Vec3 going(Wind w) {
        double a = Math.toRadians(w.way);
        return new Vec3(Math.cos(a) * PACE, 0, Math.sin(a) * PACE);
    }

    private void wander(Wind w) {
        if (w.turns == 0) w.turns = fight.tick + OUTWARD;
        if (fight.tick >= w.turns) {
            w.turns = fight.tick + 50 + fight.random.nextInt(50);
            w.want = w.way + (fight.random.nextDouble() - 0.5) * 200;
        }
        double x = 0;
        double z = 0;
        Vec3 out = w.at.subtract(fight.wallCentre);
        double far = out.horizontalDistance();
        double most = fight.wallRadius - WIDE - 1;
        if (far > most - 3) {
            x -= out.x / far * (far - most + 3);
            z -= out.z / far * (far - most + 3);
        }
        for (Wind o : winds) {
            double gap = o == w || age < OUTWARD ? APART : flat(o.at, w.at);
            if (gap >= APART) continue;
            x += (w.at.x - o.at.x) / Math.max(0.1, gap) * (APART - gap) * 0.5;
            z += (w.at.z - o.at.z) / Math.max(0.1, gap) * (APART - gap) * 0.5;
        }
        if (x != 0 || z != 0) w.want = Math.toDegrees(Math.atan2(z, x));
        double left = Mth.wrapDegrees(w.want - w.way);
        w.way += Mth.clamp(left, -TURN, TURN);
        Vec3 to = w.at.add(going(w));
        Vec3 off = to.subtract(fight.wallCentre);
        if (off.horizontalDistance() > most) to = fight.wallCentre.add(new Vec3(off.x, 0, off.z).normalize().scale(most));
        w.at = new Vec3(to.x, fight.floor(fight.wallCentre), to.z);
    }

    @Override
    List<MegaFightNet.Mark> marks() {
        if (phase != SIGN) return List.of();
        List<MegaFightNet.Mark> out = new ArrayList<>();
        for (int i = 0; i < winds.size(); i++) {
            Vec3 at = winds.get(i).at;
            out.add(new MegaFightNet.Mark(-(action.id * 64 + i), MegaFightNet.MARK_RING, (float) at.x, (float) at.y, (float) at.z,
                    (float) WIDE, 0, 0, 0, age, WARN));
        }
        return out;
    }

    @Override
    void drop() {
        for (int i = 0; i < winds.size(); i++) {
            Wind w = winds.get(i);
            if (w.shot != null) w.shot.spent = true;
            tell(GONE, w.at, Vec3.ZERO, WIDE, 0, i, 0);
        }
        winds.clear();
        phase = 0;
    }
}
