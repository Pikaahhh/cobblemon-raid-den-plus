package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.pokemon.Pokemon;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Mega Floette's big attack, its own Light of Ruin. */
final class RuinBeam extends BossAct {
    static final int OFF = 0;
    static final int SEEK = 1;
    static final int GATHER = 2;
    static final int AWAY = 3;
    static final int CHARGE = 4;
    static final int BEAM = 5;
    static final int FADE = 6;
    static final int BACK = 7;
    private static final int[] TICKS = {0, 30, 160, 40, 80, 200, 16, 40};
    static final int STILL = 50;
    static final int SWELL = 10;
    private static final double WIDE = 4.2;
    private static final double NARROWEST = 1.6;
    private static final double WIDEST = 3.1;
    private static final double SLOW = 0.25;
    private static final double FAST = 0.34;
    private static final int EASE = 10;
    private static final int TURN_WAIT = 24;
    private static final double BENDS = 3;
    private static final double BEHIND = 75;
    private static final double TRAINER = 90;
    private static final double PARTNER = 0.6;
    private static final int EVERY = 30;
    private static final int GRACE = 5;
    private static final double HIGH = 16;
    private static final int SET = 26;
    private static final double FOLLOWS = 0.4;
    private static final float TURNS = 14;
    static final double AHEAD = 35.7;
    static final double UP = 9.75;
    static final double REACH = 25;

    private final double scale, narrow;
    private Vec3 from = Vec3.ZERO;
    private Vec3 to = Vec3.ZERO;
    private @Nullable Fighter target;
    private @Nullable Shot shot;
    private Vec3 spot = Vec3.ZERO;
    private Vec3 heading = Vec3.ZERO;
    private double speed;
    private Vec3 over = Vec3.ZERO;
    private long turnAt;

    RuinBeam(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.LINE);
        action.damageScale = PARTNER;
        Pokemon p = boss.pokemon;
        this.scale = p.getForm().getBaseScale() * p.getScaleModifier() / 16;
        this.narrow = Mth.clamp(REACH * scale, NARROWEST, WIDEST);
        begin(SEEK);
    }

    @Override
    boolean away() {
        return phase >= AWAY;
    }

    private void begin(int next) {
        phase = next;
        age = 0;
        from = boss.entity.position();
        Vec3 middle = fight.wallCentre;
        double floor = fight.floor(middle);
        switch (next) {
            case SEEK -> to = new Vec3(middle.x, floor, middle.z);
            case GATHER -> {
                fight.stepTo(boss, to);
                boss.aloft = false;
                fight.bigStarted();
                fight.bossRoars();
                fight.check("");
            }
            case AWAY -> {
                fight.checkOver();
                target = fight.pickFocus();
                Vec3 at = where();
                spot = onFloor(at == null ? from.add(boss.forward().scale(4)) : at);
                to = new Vec3(from.x, floor + HIGH, from.z);
                fight.bodyAnim(boss, MegaFightAnims.RUIN);
            }
            case CHARGE -> {
                over = to;
                fight.stepTo(boss, to);
                MegaFightSounds.play(fight.level, boss.centre(), MegaFightSounds.charge(action.move, true), SoundSource.HOSTILE,
                        MegaFightSounds.BOSS_VOLUME, 1f);
                MegaFightSounds.play(fight.level, boss.centre(), MegaFightSounds.BOSS_BIG_CHARGE, SoundSource.HOSTILE,
                        MegaFightSounds.BOSS_VOLUME, 1f);
            }
            case BEAM -> fire();
            case FADE -> stopShot();
            case BACK -> to = new Vec3(from.x, floor, from.z);
            default -> {
            }
        }
        RaidDenPlus.LOGGER.debug("Mega fight {}: Light of Ruin, phase {}", fight.tick, next);
        tell();
    }

    @Override
    boolean tick() {
        age++;
        if (target != null && where() == null) target = fight.pickFocus();
        double k = Math.min(1, age / (double) TICKS[phase]);
        switch (phase) {
            case SEEK -> {
                glide(k, 0.6);
                Vec3 at = nearest();
                if (at != null) boss.turnTo(at, 1);
            }
            case GATHER -> {
                Vec3 at = nearest();
                boss.stand(at, 0.05, fight.tick);
            }
            case AWAY -> {
                glide(k, 0);
                Vec3 at = where();
                if (at != null) spot = onFloor(at);
                face();
            }
            case CHARGE -> {
                Vec3 at = where();
                if (at != null && age < TICKS[CHARGE] - SET) {
                    Vec3 go = onFloor(at).subtract(spot);
                    spot = onFloor(spot.add(go.scale(Math.min(1, FOLLOWS / Math.max(1.0E-3, go.horizontalDistance())))));
                }
                hover();
            }
            case BEAM -> sweep();
            case FADE -> hover();
            case BACK -> glide(k, 0);
            default -> {
            }
        }
        if (age >= TICKS[phase]) {
            if (phase == BACK) {
                fight.stepTo(boss, to);
                boss.aloft = false;
                drop();
                return true;
            }
            begin(phase + 1);
        } else if (phase >= AWAY && phase <= FADE && age % 2 == 0) {
            tell();
        }
        return false;
    }

    private void glide(double k, double high) {
        double on = k * k * (3 - 2 * k);
        Vec3 at = from.lerp(to, on);
        fight.stepTo(boss, at.add(0, 4 * high * on * (1 - on), 0));
        boss.aloft = true;
    }

    private void hover() {
        fight.stepTo(boss, over);
        boss.aloft = true;
        face();
    }

    private void face() {
        Vec3 off = spot.subtract(boss.entity.position());
        if (off.horizontalDistance() < 0.5) return;
        boss.faceYaw(boss.entity.getYRot() + Mth.clamp(Mth.wrapDegrees(boss.yawTo(spot) - boss.entity.getYRot()), -TURNS, TURNS));
    }

    private void fire() {
        ZaMoves.Attack attack = action.move.attacks().getFirst();
        shot = new Shot(action, attack, attack.bullets().getFirst(), spot, Vec3.ZERO, fight.tick + 2L * TICKS[BEAM], narrow);
        shot.starts = fight.tick;
        shot.repeatEvery = EVERY;
        shot.trainer = TRAINER;
        shot.grace = GRACE;
        shot.where = this::in;
        aim();
        fight.add(shot);
        fight.log(boss,
                Component.translatable("raid_den_plus.megafight.log.used", boss.pokemon.getDisplayName(false), fight.moveName(action.move)),
                action.move);
        blast();
    }

    private void blast() {
        MegaFightSounds.play(fight.level, flower(), MegaFightSounds.BOSS_BIG_RELEASE, SoundSource.HOSTILE, MegaFightSounds.BOSS_VOLUME, 1f);
        MegaFightSounds.play(fight.level, flower(), MegaFightSounds.release(action.move, true), SoundSource.HOSTILE,
                MegaFightSounds.BOSS_VOLUME, 1f);
    }

    private void sweep() {
        if (age == STILL) {
            blast();
        } else if (age > STILL && (age - STILL) % 40 == 0) {
            MegaFightSounds.play(fight.level, flower(), MegaFightSounds.release(action.move, true), SoundSource.HOSTILE,
                    MegaFightSounds.BOSS_VOLUME * 0.7f, 0.8f);
        }
        Vec3 at = where();
        if (age > STILL + SWELL && at != null) hunt(at);
        hover();
        aim();
    }

    private void hunt(Vec3 at) {
        double top = Mth.lerp(Mth.clamp((age - STILL) / (double) (TICKS[BEAM] - STILL), 0, 1), SLOW, FAST);
        double go = top;
        Vec3 off = new Vec3(at.x - spot.x, 0, at.z - spot.z);
        double far = off.length();
        if (far < 0.2) {
            go = 0;
        } else {
            Vec3 want = off.scale(1 / far);
            if (heading == Vec3.ZERO) heading = want;
            double round = Math.toDegrees(Mth.atan2(heading.x * want.z - heading.z * want.x, heading.dot(want)));
            if (Math.abs(round) > BEHIND) {
                if (turnAt == 0) {
                    turnAt = fight.tick + TURN_WAIT;
                } else if (fight.tick >= turnAt) {
                    heading = want;
                    speed = 0;
                    turnAt = 0;
                }
            } else {
                turnAt = 0;
                double by = Math.toRadians(Mth.clamp(round, -BENDS, BENDS));
                double c = Math.cos(by);
                double s = Math.sin(by);
                heading = new Vec3(heading.x * c - heading.z * s, 0, heading.x * s + heading.z * c).normalize();
                go = Math.min(top, far);
            }
        }
        speed += Mth.clamp(go - speed, -top / EASE, top / EASE);
        spot = onFloor(spot.add(heading.scale(speed)));
    }

    private void aim() {
        if (shot == null) return;
        shot.pos = spot.add(0, 1, 0);
        shot.radius = radius();
    }

    private boolean in(AABB box) {
        Vec3 way = spot.subtract(flower()).normalize();
        double r = radius() + box.getXsize() / 2;
        for (int i = 0; i <= 4; i++) {
            Vec3 off = new Vec3((box.minX + box.maxX) / 2, Mth.lerp(i / 4.0, box.minY, box.maxY), (box.minZ + box.maxZ) / 2).subtract(spot);
            if (off.subtract(way.scale(off.dot(way))).length() <= r) return true;
        }
        return false;
    }

    private Vec3 onFloor(Vec3 at) {
        Vec3 in = fight.inside(at, 0.5);
        return new Vec3(in.x, fight.floor(in), in.z);
    }

    private double radius() {
        return phase < BEAM ? narrow : Mth.lerp(Mth.clamp((age - STILL) / (double) SWELL, 0, 1), narrow, WIDE);
    }

    private Vec3 flower() {
        Vec3 turns = boss.entity.position().add(0, UP * scale, 0);
        return turns.add(spot.subtract(turns).normalize().scale(AHEAD * scale));
    }

    private @Nullable Vec3 where() {
        return target == null ? null : fight.standing(target);
    }

    private @Nullable Vec3 nearest() {
        ServerPlayer p = null;
        for (ServerPlayer each : fight.players()) {
            if (p == null || each.distanceToSqr(boss.entity) < p.distanceToSqr(boss.entity)) p = each;
        }
        return p == null ? null : p.position();
    }

    private void stopShot() {
        if (shot != null) shot.spent = true;
        shot = null;
    }

    @Override
    void drop() {
        stopShot();
        phase = OFF;
        age = 0;
        tell();
    }

    @Override
    List<MegaFightNet.Mark> marks() {
        if (phase != CHARGE) return List.of();
        return List.of(new MegaFightNet.Mark(action.id * 8 + MegaFightNet.MARK_RING, MegaFightNet.MARK_RING, (float) spot.x, (float) spot.y,
                (float) spot.z, (float) narrow, 0, 0, 0, age, TICKS[CHARGE]));
    }

    private void tell() {
        Vec3 f = phase < AWAY ? boss.entity.position().add(0, boss.entity.getBbHeight(), 0) : flower();
        Vec3 at = phase < AWAY ? new Vec3(f.x, fight.floor(f), f.z) : spot;
        fight.fx(MegaFightNet.FX_RUIN, action, phase, f, new Vec3(at.x - f.x, at.y, at.z - f.z), radius(), TICKS[phase], 0, 0);
    }
}
