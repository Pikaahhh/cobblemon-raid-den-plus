package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.PoseType;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Mega Crabominable's Crabhammer: it comes lumbering up, lifts its frozen fist and brings it down between itself and a trainer. */
final class CrabhammerAct extends LeapAct {
    static final int COME = 1;
    static final int LIFT = 2;
    static final int SMASH = 3;
    static final int REST = 4;
    static final int TIMES = 3;
    static final int LINES = 3;
    static final int MORE = 5;
    static final int COMES = 14;
    static final int STEP = 10;
    static final int LONGEST = COMES + 4 * STEP;
    static final int LIFTS = 34;
    static final int FIXED = 22;
    static final int AFTER = 26;
    static final int RESTS = 44;
    static final double WALK = 0.36;
    static final double NEAR = 7;
    static final double REACH = 1.7;
    static final double WIDE = 2.6;
    static final double LARGE = 3.4;
    static final double RUNS = 14;
    static final double FURTHER = 18;
    static final double LINE = 0.9;
    static final double FAST = 0.9;
    static final double APART = 1.05;
    static final double ROUND = Math.PI * 2 / MORE;
    static final double TRAINER = 45;
    static final double LAST = 60;
    static final double ICE = 26;
    private static final double PARTNER = 1.2;
    private static final int HITS = 2;
    private static final double SPIRE = 1.5;
    private static final double EDGE = 1.6;

    private Vec3 spot = Vec3.ZERO;
    private Vec3 way = new Vec3(0, 0, 1);
    private int done;
    private double front, shown;

    CrabhammerAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, PARTNER);
        begin(COME);
    }

    private boolean last() {
        return done == TIMES - 1;
    }

    private double wide() {
        return last() ? LARGE : WIDE;
    }

    private double runs() {
        return last() ? FURTHER : RUNS;
    }

    @Override
    void begun() {
        switch (phase) {
            case COME -> {
                if (done == 0) {
                    boss.stopSlide();
                    fight.bossRoars();
                }
                pose("walk", -1, 0, true);
                tell(COME, from, Vec3.ZERO, WIDE, LONGEST, 0, 0);
            }
            case LIFT -> {
                aim();
                looks(true, -1, spot, wide(), LIFTS);
                charges();
                pose(last() ? "slam" : "smash", MegaActs.packed(MegaActs.CLOSE, 0), LIFTS, false);
                tell(LIFT, spot, way, wide(), LIFTS, 0, 0);
            }
            case SMASH -> {
                if (done == 0) says();
                front = shown = wide();
                strike(spot, wide(), last() ? LAST : TRAINER, 0, HITS, 0);
                shows(MegaFightNet.FX_SHOT, true, 0, spot.add(0, 0.5, 0), wide(), 6);
                releases(spot);
                if (last()) sound(spot, MegaFightSounds.BOSS_BIG_RELEASE);
                tell(SMASH, spot, way, wide(), AFTER, 0, 0);
            }
            default -> {
                pose("rest", -1, 0, true);
                tell(REST, from, Vec3.ZERO, WIDE, RESTS, 0, 0);
            }
        }
    }

    @Override
    boolean tick() {
        age++;
        Vec3 at = under();
        switch (phase) {
            case COME -> {
                if (at == null) {
                    begin(REST);
                } else {
                    Vec3 here = boss.entity.position();
                    double far = flat(here, at);
                    if (far > NEAR) {
                        land(fight.inside(towards(here, at, Math.min(WALK, far - NEAR)), boss.halfWidth()));
                        boss.entity.getEntityData().set(PokemonEntity.getPOSE_TYPE(), PoseType.WALK);
                        boss.entity.getEntityData().set(PokemonEntity.getMOVING(), true);
                        boss.turnTo(at, 2);
                    } else {
                        stand(at);
                    }
                    if (age >= LONGEST || age >= COMES && (age - COMES) % STEP == 0 && far <= NEAR + 0.5) begin(LIFT);
                }
            }
            case LIFT -> {
                stand(spot);
                if (age < LIFTS - FIXED) aim();
                if (age >= LIFTS) begin(SMASH);
            }
            case SMASH -> {
                stand(null);
                if (age > HITS) ice();
                if (age >= AFTER && front >= wide() + runs()) {
                    stopShot();
                    done++;
                    begin(done < TIMES && at != null ? COME : REST);
                }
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

    private void aim() {
        Vec3 here = boss.entity.position();
        Vec3 at = under();
        Vec3 off = at == null ? Vec3.ZERO : new Vec3(at.x - here.x, 0, at.z - here.z);
        way = off.lengthSqr() < 0.25 ? boss.forward() : off.normalize();
        spot = onFloor(here.add(way.scale(boss.halfWidth() + REACH)));
    }

    private List<Vec3> lines() {
        List<Vec3> out = new ArrayList<>();
        int many = last() ? MORE : LINES;
        double turn = Mth.atan2(way.z, way.x);
        double apart = last() ? ROUND : APART;
        for (int i = 0; i < many; i++) {
            double to = turn + apart * (i - many / 2);
            out.add(new Vec3(Math.cos(to), 0, Math.sin(to)));
        }
        return out;
    }

    private void ice() {
        double end = wide() + runs();
        if (front >= end) return;
        List<Vec3> lines = lines();
        if (age == HITS + 1) {
            Set<UUID> had = new HashSet<>(action.trainersHit);
            Set<Combatant> mons = shot == null ? new HashSet<>() : shot.hit;
            strike(spot, LINE, ICE, 0, (int) Math.ceil(runs() / FAST) + 2, 0);
            action.trainersHit.addAll(had);
            shot.hit = mons;
        }
        front = Math.min(end, front + FAST);
        double to = front;
        double back = Math.max(wide(), front - EDGE);
        shot.where = box -> {
            if (box.maxY < spot.y - 1 || box.minY > spot.y + 2.5) return false;
            for (Vec3 l : lines) {
                if (along(spot.add(l.scale(back)), spot.add(l.scale(to)), box) <= LINE) return true;
            }
            return false;
        };
        for (; shown <= front; shown += SPIRE) {
            for (Vec3 l : lines) {
                Vec3 at = spot.add(l.scale(shown));
                if (flat(at, fight.wallCentre) < fight.wallRadius - 0.5) {
                    shows(MegaFightNet.FX_SHOT, true, 0, new Vec3(at.x, fight.floor(at) + 0.5, at.z), LINE, 6);
                }
            }
        }
        if (age % 3 == 0) sound(spot.add(way.scale(front)), MegaFightSounds.impact(move, true));
    }

    @Override
    List<MegaFightNet.Mark> marks() {
        boolean lift = phase == LIFT;
        if (!lift && (phase != SMASH || front >= wide() + runs())) return List.of();
        int left = LIFTS - age;
        int on = lift ? FIXED - left : 1;
        int over = lift ? left > FIXED ? 0 : FIXED : 1;
        List<MegaFightNet.Mark> out = new ArrayList<>();
        if (lift) out.add(ring(spot, wide(), on, over));
        List<Vec3> lines = lines();
        for (int i = 0; i < lines.size(); i++) {
            out.add(lane(i, spot.add(lines.get(i).scale(wide())), lines.get(i),
                    within(spot.add(lines.get(i).scale(wide())), lines.get(i), runs()), LINE, on, over));
        }
        return out;
    }
}
