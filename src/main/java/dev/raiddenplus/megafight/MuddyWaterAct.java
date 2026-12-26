package dev.raiddenplus.megafight;

import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Mega Swampert's Rock Slide and Muddy Water. */
final class MuddyWaterAct extends GuardAct {
    static final int SEEK = 1;
    static final int ROCKS = 2;
    static final int DRAWS = 3;
    static final int FLOODS = 4;
    static final int EBBS = 5;
    static final int WALK = 80;
    static final int WARNS = 46;
    static final int FALLS = 14;
    static final int GATHERS = 96;
    static final int RUNS = 124;
    static final int DRAINS = 24;
    static final double FLOWS = 0.6;
    private static final double ROCK_HURTS = 25;
    private static final double HURTS = 13;
    private static final double ROCK_PARTNER = 1.5;
    private static final double PARTNER = 0.3;
    static final int EVERY = 20;
    static final double LENIENT = 0.3;
    static final double HIGH = 1.6;
    private static final double WALKS = 0.3;

    private final ZaMoves.Move water;
    private double turn = fight.random.nextDouble() * Math.PI * 2;
    private static final double LEAST = 35;
    private static final double MOST = 105;
    private final List<Integer> stand = new ArrayList<>();
    private Vec3 at = Vec3.ZERO;

    MuddyWaterAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AROUND_USER);
        ZaMoves.Move own = ZaMoves.forBoss("muddywater");
        water = own != null ? own : move;
        phase = SEEK;
    }

    private void begins(int next, int ticks) {
        phase = next;
        age = 0;
        tell(next, at, new Vec3(Math.cos(turn), 0, Math.sin(turn)), fight.wallRadius, ticks, 0, 0);
    }

    private Vec3 rock(int i) {
        double a = FieldShape.rockTurn(i, turn);
        double out = FieldShape.rockOut(i, fight.wallRadius);
        return at.add(Math.cos(a) * out, 0, Math.sin(a) * out);
    }

    @Override
    boolean step() {
        age++;
        switch (phase) {
            case SEEK -> {
                if (!walked(middle(), WALKS, WALK)) return false;
                at = middle();
                Fighter near = target();
                Vec3 who = near == null ? null : fight.standing(near);
                if (who != null) {
                    turn = Math.atan2(who.z - at.z, who.x - at.x)
                            + Math.toRadians(LEAST + (MOST - LEAST) * fight.random.nextDouble()) * (fight.random.nextBoolean() ? 1 : -1);
                }
                fight.bigStarted();
                fight.bossRoars();
                says(move);
                charges(move);
                poses("rockslide", MegaActs.THROWN, 0, WARNS - FALLS);
                begins(ROCKS, WARNS);
            }
            case ROCKS -> {
                faces();
                if (age == WARNS - FALLS) {
                    releases(move, at);
                    struck("rockslide", MegaFightAnims.RELEASE_PHYSICAL);
                }
                if (age < WARNS) return false;
                for (int i = 0; i < FieldShape.ROCKS; i++) {
                    hit(use(move, ROCK_PARTNER), rock(i).add(0, 0.5, 0), Vec3.ZERO, FieldShape.ROCK + 0.4, 2, ROCK_HURTS);
                    stand.add(fight.solids.add(rock(i), FieldShape.ROCK, FieldShape.ROCK_HIGH));
                    if (i % 3 == 0) sound(rock(i), MegaFightSounds.impact(move, true), 0.8, 0.8);
                }
                says(water);
                charges(water);
                poses("muddywater", MegaActs.CLOSE, 0, GATHERS);
                begins(DRAWS, GATHERS);
            }
            case DRAWS -> {
                boss.stand(null, 0.05, fight.tick);
                if (age < GATHERS) return false;
                releases(water, at);
                sound(at, MegaFightSounds.BOSS_BIG_RELEASE, 0.8, 0.9);
                struck("muddywater", MegaFightAnims.RELEASE_PHYSICAL);
                begins(FLOODS, RUNS);
                Shot s = hit(use(water, PARTNER), at.add(0, 0.5, 0), Vec3.ZERO, fight.wallRadius + 3, RUNS, HURTS);
                s.repeatEvery = EVERY;
                s.soft = true;
                s.where = this::wet;
            }
            case FLOODS -> {
                boss.stand(null, 0.05, fight.tick);
                if (age == 10) poses("muddyhold", -1, 0, 0);
                if (age % 30 == 0) sound(at, MegaFightSounds.release(water, true), 0.6, 0.85);
                if (age >= RUNS) {
                    stopHits();
                    begins(EBBS, DRAINS);
                }
            }
            default -> {
                boss.stand(null, 0.05, fight.tick);
                if (age < DRAINS) return false;
                drop();
                return true;
            }
        }
        return false;
    }

    private boolean wet(AABB box) {
        double x = (box.minX + box.maxX) / 2 - at.x;
        double z = (box.minZ + box.maxZ) / 2 - at.z;
        return box.minY < at.y + HIGH && Math.hypot(x, z) < Math.min(FieldShape.water(age), fight.wallRadius + 3)
                && !FieldShape.dry(x, z, fight.wallRadius, turn, LENIENT);
    }

    @Override
    void drop() {
        if (!stand.isEmpty()) sound(middle().add(0, 1, 0), SoundEvents.DRIPSTONE_BLOCK_BREAK, 1.4, 0.6);
        fight.solids.remove(stand);
        stand.clear();
        super.drop();
    }
}
