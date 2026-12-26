package dev.raiddenplus.megafight;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Mega Sceptile's Leaf Blade. */
final class LeafBladeAct extends LeapAct {
    static final int CUE = 1;
    static final int GONE = 2;
    static final int WIND = 3;
    static final int CUT = 4;
    static final int REST = 5;
    static final int CUTS = 3;
    static final int CUES = 18;
    static final int HIDDEN = 9;
    static final int WINDS = 15;
    static final int AFTER = 6;
    static final int RESTS = 30;
    static final int FIXED = 5;
    static final double WIDE = 2.3;
    static final double TRAINER = 30;
    static final int HITS = 2;
    private static final double PARTNER = 0.7;
    private static final double BESIDE = 3.2;
    private static final double CLOSES = 1.2;
    private static final float[] TURNS = {38, -38, 80, -80, 125, -125, 180};

    private Vec3 spot = Vec3.ZERO;
    private int cuts;
    private int side = 1;

    LeafBladeAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, PARTNER);
        begin(CUE);
    }

    @Override
    void begun() {
        switch (phase) {
            case CUE -> {
                boss.stopSlide();
                fight.bossRoars();
                fight.pose(boss, "leafblade_ready", -1);
                looks(false, targetId(), from, WIDE, CUES);
                charges();
                says();
                tell(CUE, from, Vec3.ZERO, WIDE, CUES, 0, 0);
            }
            case GONE -> {
                side = fight.random.nextBoolean() ? 1 : -1;
                fight.pose(boss, cuts == 0 ? "leafblade" : "leafblade" + (cuts + 1), MegaFightAnims.RELEASE_PHYSICAL);
                looks(true, -1, from, WIDE, 1);
                puff(from);
                hide(true);
                tell(GONE, from, Vec3.ZERO, WIDE, HIDDEN, STILL, 0);
            }
            case WIND -> {
                hide(false);
                looks(true, targetId(), from, WIDE, WINDS);
                puff(from);
                charges();
                follow();
                tell(WIND, from, Vec3.ZERO, WIDE, WINDS, 0, 0);
            }
            case CUT -> {
                cuts++;
                strike(spot, WIDE, TRAINER, 0, HITS, 0);
                shows(MegaFightNet.FX_SHOT, true, 0, spot.add(0, 0.5, 0), WIDE, 4);
                releases(spot);
                tell(CUT, spot, Vec3.ZERO, WIDE, AFTER, 0, 0);
            }
            default -> tell(phase, from, Vec3.ZERO, WIDE, RESTS, 0, 0);
        }
    }

    @Override
    boolean tick() {
        age++;
        Vec3 at = where();
        switch (phase) {
            case CUE -> {
                stand(at);
                if (age >= CUES) begin(at == null ? REST : GONE);
            }
            case GONE -> {
                if (at != null && age >= 2) {
                    land(beside(at));
                    boss.face(at);
                }
                if (age >= HIDDEN) begin(WIND);
            }
            case WIND -> {
                if (age <= WINDS - FIXED) {
                    follow();
                } else if (flat(boss.entity.position(), spot) > BESIDE) {
                    land(towards(boss.entity.position(), spot, Math.min(CLOSES, flat(boss.entity.position(), spot) - BESIDE)));
                }
                boss.turnTo(spot, 4);
                if (age >= WINDS) begin(CUT);
            }
            case CUT -> {
                if (age >= AFTER) begin(cuts < CUTS && at != null ? GONE : REST);
            }
            default -> {
                stand(at);
                if (age >= RESTS) {
                    drop();
                    return true;
                }
            }
        }
        return false;
    }

    private void follow() {
        Vec3 at = where();
        spot = onFloor(at == null ? boss.entity.position().add(boss.forward().scale(BESIDE)) : at);
    }

    private Vec3 beside(Vec3 at) {
        ServerPlayer p = target == null ? null : fight.player(target);
        float yaw = p == null ? boss.entity.getYRot() + 180 : p.getYRot();
        Vec3 best = at;
        for (float turn : TURNS) {
            Vec3 there = fight.inside(at.add(Vec3.directionFromRotation(0, yaw + side * turn).scale(BESIDE)), boss.halfWidth());
            if (flat(there, at) > BESIDE - 0.3) return there;
            if (flat(there, at) > flat(best, at)) best = there;
        }
        return best;
    }

    @Override
    List<MegaFightNet.Mark> marks() {
        return phase == WIND ? List.of(ring(spot, WIDE, age, WINDS)) : List.of();
    }
}
