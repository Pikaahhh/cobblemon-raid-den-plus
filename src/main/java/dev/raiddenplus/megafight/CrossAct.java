package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.PoseType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Mega Skarmory's Brave Bird, and the acts that work like it. */
final class CrossAct extends LeapAct {
    static final int OUT = 1;
    static final int AIM = 2;
    static final int CROSS = 3;
    static final int BACK = 4;

    record Style(int passes, int first, int again, int fixed, double fast, double wide, double trainer, double partner, double beyond,
            double high, double low, double arc, double circles, double recoil, boolean second, PoseType pose) {
    }

    static final Style BRAVE_BIRD = new Style(3, 50, 40, 20, 1.7, 1.8, 45, 1.1, 7, 4.5, 0.6, 2, 0, 0, false, PoseType.FLY);
    static final Style AQUA_JET = new Style(3, 36, 32, 0, 4.0, 1.7, 38, 0.95, 6, 1.4, 0.15, 5, 0, 0, true, PoseType.WALK);
    static final Style TAKE_DOWN = new Style(3, 58, 52, 20, 1.9, 1.8, 52, 1.2, 6, 1.0, 0.3, 3, 1.3, 0.015, true, PoseType.WALK);
    static final Style DRILL_RUN = new Style(4, 48, 32, 20, 1.45, 1.6, 36, 0.8, 5, 0, 0, 5, 0, 0, true, PoseType.WALK);

    private static final int EASE = 4;
    private static final int FILLS = 20;
    private static final double CRUISE = 0.85;
    private static final int LEAST = 26;
    private static final double DRAWN = 1.2;

    private final Style style;
    private final Vec3 middle = fight.wallCentre;
    private final double floor = fight.floor(middle);
    private Vec3 way = Vec3.ZERO;
    private Vec3 enters = Vec3.ZERO;
    private double across, gone, whole, round;
    private int passes;
    private int ticks;
    private int side = 1;

    CrossAct(MegaFight fight, ZaMoves.Move move, Style style) {
        super(fight, move, style.partner);
        this.style = style;
        begin(OUT);
    }

    @Override
    boolean away() {
        return phase != OFF && flat(boss.entity.position(), middle) > fight.wallRadius - 1;
    }

    @Override
    void begun() {
        switch (phase) {
            case OUT -> {
                boss.stopSlide();
                fight.bossRoars();
                pose("out", -1, 0, true);
                Vec3 at = where();
                Vec3 off = at == null ? Vec3.ZERO : new Vec3(from.x - at.x, 0, from.z - at.z);
                Vec3 out = off.lengthSqr() < 0.25 ? boss.forward().scale(-1) : off.normalize();
                to = edge(onFloor(from), out).add(out.scale(style.beyond));
                to = new Vec3(to.x, floor + style.high, to.z);
                ticks = time();
                tell(OUT, to, Vec3.ZERO, 0, ticks, 0, 0);
            }
            case AIM -> {
                ticks = passes == 0 ? style.first : style.again;
                target = fight.pickFocus();
                Vec3 off = from.subtract(middle);
                round = Mth.atan2(off.z, off.x);
                across = 0;
                side = fight.random.nextBoolean() ? 1 : -1;
                aim();
                pose(style == BRAVE_BIRD && passes > 0 ? "again" : "ready", -1, 0, true);
                looks(style.second, -1, onFloor(middle), style.wide, ticks);
                charges();
                tell(AIM, from, way, style.wide, ticks, 0, 0);
            }
            case CROSS -> {
                if (passes++ == 0) says();
                whole = flat(from, enters) + across + style.beyond;
                gone = 0;
                boss.faceYaw(yaw(way));
                int takes = (int) Math.ceil(whole / style.fast) + EASE;
                pose("dash", style.pose == PoseType.FLY ? -1 : MegaActs.packed(MegaActs.RUSH, takes), 2, true);
                shows(MegaFightNet.FX_DASH, style.second, -1, from.add(way.scale(whole)), style.wide, takes);
                releases(boss.centre());
                sweep(style.wide, style.trainer, 4 * takes);
                tell(CROSS, from, way, style.wide, takes, STILL, 0);
            }
            case BACK -> {
                stopShot();
                pose("back", -1, 0, false);
                Vec3 off = new Vec3(from.x - middle.x, 0, from.z - middle.z).normalize();
                to = middle.add(off.scale(fight.wallRadius * 0.4));
                to = new Vec3(to.x, floor, to.z);
                ticks = time();
                tell(BACK, to, Vec3.ZERO, 0, ticks, 0, 0);
            }
            default -> {
            }
        }
    }

    @Override
    boolean tick() {
        age++;
        switch (phase) {
            case OUT, BACK -> {
                double on = eased(age / (double) ticks);
                go(from.lerp(to, on).add(0, 4 * style.arc * on * (1 - on) * (phase == BACK && style.pose == PoseType.FLY ? 0 : 1), 0),
                        style.pose);
                boss.turnTo(age < ticks - 8 ? to : middle, 3);
                if (age < ticks) return false;
                if (phase == OUT) {
                    begin(AIM);
                } else {
                    land(to);
                    drop();
                    return true;
                }
            }
            case AIM -> {
                int free = ticks - style.fixed;
                if (age < free) {
                    if (style.circles > 0) {
                        double turn = round + side * style.circles * eased(age / (double) free);
                        double r = fight.wallRadius + style.beyond;
                        from = middle.add(Math.cos(turn) * r, from.y - middle.y, Math.sin(turn) * r);
                        boss.turnTo(from.add(-side * Math.sin(turn) * 10, 0, side * Math.cos(turn) * 10), 3);
                    }
                    aim();
                }
                go(from.add(way.scale(-DRAWN * eased((age - ticks + 12) / 12.0))), style.pose);
                if (style.circles == 0 || age >= free) boss.turnTo(from.add(way.scale(10)), 4);
                if (age >= ticks) begin(CROSS);
            }
            case CROSS -> {
                gone += Math.min(style.fast * Math.min(1, age / (double) EASE), Math.max(0.5, (whole - gone) * 0.35));
                Vec3 at = from.add(way.scale(Math.min(gone, whole)));
                double out = Mth.clamp((flat(at, middle) - fight.wallRadius + 1) / style.beyond, 0, 1);
                go(new Vec3(at.x, floor + Mth.lerp(eased(out), style.low, style.high), at.z), style.pose);
                swept();
                if (ranInto()) shows(MegaFightNet.FX_SHOT, style.second, 0, at.add(0, 1, 0), style.wide, 6);
                if (gone >= whole) {
                    recoils();
                    stopShot();
                    begin(passes < style.passes && where() != null ? AIM : BACK);
                }
            }
            default -> {
            }
        }
        return false;
    }

    private void recoils() {
        if (style.recoil <= 0 || action.trainersHit.isEmpty() && (shot == null || shot.hit.isEmpty())) return;
        fight.bossPays(style.recoil);
        fight.bodyAnim(boss, MegaFightAnims.FLINCH);
        sound(boss.centre(), MegaFightSounds.impact(move, true));
    }

    private int time() {
        return Math.max(LEAST, (int) Math.ceil(from.distanceTo(to) / CRUISE));
    }

    private void aim() {
        Vec3 at = where();
        at = at == null ? middle : onFloor(at);
        Vec3 off = new Vec3(at.x - from.x, 0, at.z - from.z);
        way = off.normalize();
        Vec3 leaves = edge(at, way);
        enters = edge(at, way.scale(-1));
        across = flat(enters, leaves);
    }

    @Override
    List<MegaFightNet.Mark> marks() {
        int left = ticks - age;
        int fills = FILLS;
        if (phase == AIM) return List.of(lane(enters, way, across, style.wide, fills - left, left > fills ? 0 : fills));
        return phase == CROSS ? List.of(lane(enters, way, across, style.wide, fills, fills)) : List.of();
    }
}
