package dev.raiddenplus.megafight;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** The acts that leap up and come down on a marked spot. */
final class PounceAct extends LeapAct {
    static final int READY = 1;
    static final int UP = 2;
    static final int OVER = 3;
    static final int FALL = 4;
    static final int LANDED = 5;
    static final int REST = 6;

    record Style(int times, int readies, int up, int over, int again, int falls, int drops, int lands, int after, int rests, double high,
            double slant, double wide, double trainer, double partner, boolean hides, int blades) {
    }

    static final Style METEOR_MASH = new Style(2, 36, 14, 26, 18, 20, 7, 16, 18, 46, 18, 13, 3.1, 60, 1.5, false, 0);
    static final Style PSYCHO_CUT = new Style(3, 24, 6, 14, 9, 17, 9, 13, 10, 38, 12, 0, 2.3, 30, 0.8, true, 4);
    static final Style BULLET_PUNCH = new Style(5, 16, 5, 4, 4, 14, 5, 10, 3, 30, 5.5, 0, 1.75, 17, 0.5, false, 0);

    static final int LONGEST = 70;
    static final double FAR = 0.95;
    static final double FAST = 0.34;
    static final double NEAR = 0.6;
    static final int HITS = 2;
    private static final double REACHED = 9;
    static final double RUNS = 9.6;
    static final double BLADE = 0.8;
    static final double BLADE_WIDE = 0.7;
    static final double BLADE_TRAINER = 18;
    private static final double DROP = 1.7;

    private final Style style;
    private Vec3 spot;
    private Vec3 side = Vec3.ZERO;
    private final List<Vec3> ways = new ArrayList<>();
    private int done;

    PounceAct(MegaFight fight, ZaMoves.Move move, Style style) {
        super(fight, move, style.partner);
        this.style = style;
        spot = onFloor(boss.entity.position());
        begin(READY);
    }

    @Override
    boolean away() {
        return style.high >= REACHED && (phase == UP && age > style.up / 3 || phase == OVER || phase == FALL && age < style.lands);
    }

    private int looksAt() {
        return style.high >= REACHED ? GROUND : 0;
    }

    @Override
    void begun() {
        switch (phase) {
            case READY -> {
                boss.stopSlide();
                fight.bossRoars();
                looks(true, targetId(), spot, style.wide, style.readies);
                charges();
                pose("ready", -1, 0, true);
                tell(READY, spot, Vec3.ZERO, style.wide, style.readies, 0, 0);
            }
            case UP -> {
                spot = onFloor(from);
                target = fight.pickFocus();
                ServerPlayer p = target == null ? null : fight.player(target);
                Vec3 mid = new Vec3(fight.wallCentre.x - spot.x, 0, fight.wallCentre.z - spot.z);
                double turn = mid.lengthSqr() < 1 ? fight.random.nextDouble() * Math.PI * 2 : Mth.atan2(mid.z, mid.x);
                turn += (fight.random.nextDouble() - 0.5) * 0.9;
                side = new Vec3(Math.cos(turn), 0, Math.sin(turn)).scale(style.slant);
                if (p != null && style.slant > 0) {
                    Vec3 seen = Vec3.directionFromRotation(0, p.getYRot() + (fight.random.nextFloat() - 0.5f) * 50).scale(style.slant);
                    if (flat(p.position().add(seen), fight.wallCentre) < fight.wallRadius) side = seen;
                }
                puff(spot);
                releases(boss.centre());
                pose("leap", -1, 0, true);
                tell(UP, spot, Vec3.ZERO, style.wide, style.up, looksAt(), 0);
            }
            case OVER -> {
                if (style.hides) hide(true);
                tell(OVER, spot, Vec3.ZERO, style.wide, LONGEST, looksAt(), 0);
            }
            case FALL -> {
                ways.clear();
                double turn = fight.random.nextDouble() * Math.PI;
                for (int i = 0; i < style.blades; i++) {
                    double at = turn + Math.PI * 2 * i / style.blades;
                    ways.add(new Vec3(Math.cos(at), 0, Math.sin(at)));
                }
                looks(true, -1, spot, style.wide, style.drops);
                charges();
                pose("strike", MegaActs.packed(MegaActs.CLOSE, 0), style.falls, false);
                tell(FALL, spot, Vec3.ZERO, style.wide, style.falls, looksAt(), 0);
            }
            case LANDED -> {
                land(spot);
                if (done++ == 0) says();
                strike(spot, style.wide, style.trainer, 0, HITS, 0);
                shows(MegaFightNet.FX_SHOT, true, 0, spot.add(0, 0.5, 0), style.wide, 6);
                releases(spot);
                if (style.slant > 0) sound(spot, MegaFightSounds.BOSS_BIG_RELEASE);
                for (Vec3 w : ways) {
                    thrown(spot.add(w.scale(style.wide - BLADE)).add(0, 1, 0), w.scale(BLADE), BLADE_WIDE, BLADE_TRAINER,
                            (int) Math.ceil((RUNS - style.wide) / BLADE) + 1);
                }
                tell(LANDED, spot, Vec3.ZERO, style.wide, style.after, 0, 0);
            }
            case REST -> {
                pose("rest", -1, 0, true);
                tell(REST, from, Vec3.ZERO, style.wide, style.rests, 0, 0);
            }
            default -> {
            }
        }
    }

    @Override
    boolean tick() {
        age++;
        switch (phase) {
            case READY -> {
                stand(where());
                if (age >= style.readies) begin(where() == null ? REST : UP);
            }
            case UP -> {
                double on = age / (double) style.up;
                fly(from.add(side.scale(on)).add(0, style.high * Math.sin(on * Math.PI / 2), 0));
                if (age >= style.up) begin(OVER);
            }
            case OVER -> {
                Vec3 at = under();
                if (at != null) {
                    spot = towards(spot, at, flat(spot, at) > 3 ? FAR : FAST);
                    boss.turnTo(at, 4);
                }
                fly(spot.add(side).add(0, style.high, 0));
                if (at == null || age >= LONGEST || age >= (done == 0 ? style.over : style.again) && flat(spot, at) < NEAR) begin(FALL);
            }
            case FALL -> {
                double k = Math.pow(Mth.clamp((age - style.drops) / (double) (style.lands - style.drops), 0, 1), DROP);
                if (age == style.drops) {
                    if (style.hides) hide(false);
                    shows(MegaFightNet.FX_DASH, true, -1, spot, style.wide, style.lands - style.drops + SEEN);
                }
                if (k < 1) {
                    fly(spot.add(side.scale(1 - k)).add(0, style.high * (1 - k), 0));
                } else {
                    land(spot);
                }
                if (age >= style.falls) begin(LANDED);
            }
            case LANDED -> {
                stand(null);
                if (age >= style.after) begin(done < style.times && where() != null ? UP : REST);
            }
            case REST -> {
                stand(age > style.rests / 2 ? where() : null);
                if (age >= style.rests) {
                    drop();
                    return true;
                }
            }
            default -> {
            }
        }
        return false;
    }

    @Override
    List<MegaFightNet.Mark> marks() {
        List<MegaFightNet.Mark> out = new ArrayList<>();
        if (phase == OVER) out.add(ring(spot, style.wide, 0, 0));
        if (phase == FALL) out.add(ring(spot, style.wide, age, style.falls));
        boolean run = phase == FALL || phase == LANDED && age <= (RUNS - style.wide) / BLADE;
        for (int i = 0; run && i < ways.size(); i++) {
            Vec3 w = ways.get(i);
            Vec3 at = spot.add(w.scale(style.wide));
            out.add(lane(i, at, w, within(at, w, RUNS - style.wide), BLADE_WIDE, phase == FALL ? age : 1, phase == FALL ? style.falls : 1));
        }
        return out;
    }
}
