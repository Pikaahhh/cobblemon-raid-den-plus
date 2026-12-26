package dev.raiddenplus.megafight;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Mega Pinsir's Close Combat. */
final class CloseCombatAct extends LeapAct {
    static final int WARN = 1;
    static final int FLIGHT = 2;
    static final int FLURRY = 3;
    static final int REST = 4;
    static final int TURN = 5;
    private static final double ROOM = 2.5;
    private static final int TURNS = 24;
    private static final int COVERED = 6;
    static final int WARNS = 34;
    static final int FIXED = 14;
    static final int RESTS = 30;
    static final double FAST = 1.8;
    static final double OVER = 0.5;
    private static final int EASE = 2;
    static final double LANE = 1.4;
    static final double WIDE = 2.6;
    static final double FLOWN = 20;
    static final double BLOW = 18;
    private static final double PARTNER = 0.45;
    static final int FIRST = 3;
    static final int EVERY = 7;
    static final int LASTS = 22;
    private static final int STRIKES = 21;
    private static final double TRAINERS = 0.6;

    private final boolean trainer;
    private Vec3 way = Vec3.ZERO;
    private Vec3 spot = Vec3.ZERO;
    private double whole, gone;

    CloseCombatAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, PARTNER);
        trainer = target == null || target.active() == null || fight.random.nextDouble() < TRAINERS;
        phase = TURN;
    }

    private @Nullable Vec3 goal() {
        Vec3 at = where();
        Combatant c = trainer || target == null ? null : target.active();
        return c == null ? at : c.entity.position();
    }

    @Override
    void begun() {
        switch (phase) {
            case WARN -> {
                boss.stopSlide();
                boss.entity.cry();
                fight.pose(boss, "closecombat_wind", -1);
                aim();
                looks(true, -1, spot, WIDE, WARNS);
                charges();
                tell(WARN, from, way, WIDE, WARNS, 0, 0);
            }
            case FLIGHT -> {
                says();
                fight.pose(boss, "closecombat_dash", -1);
                int takes = (int) Math.ceil(whole / FAST) + EASE;
                boss.faceYaw((float) (Mth.atan2(way.z, way.x) * Mth.RAD_TO_DEG) - 90f);
                shows(MegaFightNet.FX_DASH, true, -1, spot, WIDE, takes);
                releases(boss.centre());
                sweep(LANE, FLOWN, 4 * takes);
                tell(FLIGHT, from, way, WIDE, takes, 0, 0);
            }
            case FLURRY -> {
                fight.pose(boss, "closecombat", -1);
                strike(spot, WIDE, BLOW, FIRST, LASTS - FIRST, EVERY);
                shows(MegaFightNet.FX_SHOT, true, 0, spot.add(0, 0.5, 0), WIDE, LASTS);
                tell(FLURRY, spot, way, WIDE, LASTS, 0, 0);
            }
            default -> tell(phase, from, Vec3.ZERO, WIDE, RESTS, 0, 0);
        }
    }

    @Override
    boolean tick() {
        age++;
        switch (phase) {
            case TURN -> {
                if (ready(goal(), ROOM, TURNS)) begin(WARN);
            }
            case WARN -> {
                if (age < WARNS - FIXED) aim();
                double up = eased(age / 12.0);
                Vec3 on = new Vec3(from.x, fight.floor(from) + OVER * up, from.z)
                        .add(way.scale(-0.8 * eased((age - WARNS + FIXED) / (double) FIXED)));
                if (age > COVERED) {
                    fly(on);
                } else {
                    fight.stepTo(boss, on);
                    boss.aloft = true;
                }
                boss.turnTo(spot, 3);
                if (age == Math.max(1, WARNS + (int) (whole / FAST) + FIRST - STRIKES))
                    fight.pose(boss, "closecombat", MegaFightAnims.RELEASE_PHYSICAL, -1);
                if (age >= WARNS) begin(FLIGHT);
            }
            case FLIGHT -> {
                gone = Math.min(whole, gone + FAST * Math.min(1, age / (double) EASE));
                Vec3 on = from.add(way.scale(gone));
                fly(new Vec3(on.x, fight.floor(on) + OVER, on.z));
                swept();
                if (gone >= whole) begin(FLURRY);
            }
            case FLURRY -> {
                if (age > 1 && (age - FIRST) % EVERY == 0) sound(spot.add(0, 1, 0), MegaFightSounds.impact(move, true));
                if (age >= LASTS) {
                    stopShot();
                    begin(REST);
                }
            }
            default -> {
                double down = eased(age / 8.0);
                if (down < 1) {
                    fly(new Vec3(from.x, fight.floor(from) + OVER * (1 - down), from.z));
                } else {
                    if (age == 8) land(from);
                    stand(where());
                }
                if (age >= RESTS) {
                    drop();
                    return true;
                }
            }
        }
        return false;
    }

    private void aim() {
        Vec3 here = from;
        Vec3 at = goal();
        spot = onFloor(at == null ? here.add(boss.forward().scale(6)) : at);
        Vec3 off = new Vec3(spot.x - here.x, 0, spot.z - here.z);
        double far = off.length();
        way = far < 0.1 ? boss.forward() : off.scale(1 / far);
        whole = Math.max(0, far - boss.halfWidth() - 0.9);
    }

    @Override
    List<MegaFightNet.Mark> marks() {
        int left = WARNS - age;
        int over = phase == WARN && left > FIXED ? 0 : FIXED;
        int on = phase == WARN ? FIXED - left : FIXED;
        return switch (phase) {
            case WARN, FLIGHT -> List.of(lane(from, way, whole, LANE, on, over), ring(spot, WIDE, on, over));
            case FLURRY -> List.of(ring(spot, WIDE, 1, 1));
            default -> List.of();
        };
    }
}
