package dev.raiddenplus.megafight;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Set;

/** Mega Aggron's Earthquake. */
final class QuakeAct extends GuardAct {
    static final int SEEK = 1;
    static final int WARN = 2;
    static final int QUAKE = 3;
    static final int TIMES = 3;
    static final int WALK = 80;
    static final int QUAKES = 18;
    static final int HITS = 6;
    static final double RUNS = 0.28;
    private static final double HURTS = 32;
    private static final double PARTNER = 2.2;
    static final double LINE = 0.3;
    private static final double WALKS = 0.3;
    static final int LEADS = 14;

    private static final Set<String> FORWARDS = Set.of("garchomp", "swampert", "golurk");

    private final boolean turns;
    private int time;
    private Vec3 half = Vec3.ZERO;

    QuakeAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AROUND_USER);
        turns = FORWARDS.contains(boss.pokemon.getSpecies().showdownId());
        phase = SEEK;
    }

    private void picks() {
        double turn = fight.random.nextDouble() * Math.PI * 2;
        if (half != Vec3.ZERO) turn = Math.atan2(half.z, half.x) + Math.toRadians(60 + fight.random.nextDouble() * 240);
        half = new Vec3(Math.cos(turn), 0, Math.sin(turn));
        phase = WARN;
        age = 0;
        int ticks = GuardShape.quakeWarns(fight.wallRadius, time);
        charges(move);
        poses("quakewarn", -1, 0, 0);
        tell(WARN, middle(), half, fight.wallRadius, ticks, time, 0);
    }

    @Override
    boolean step() {
        age++;
        switch (phase) {
            case SEEK -> {
                if (!walked(middle(), WALKS, WALK)) return false;
                fight.bigStarted();
                fight.bossRoars();
                says(move);
                picks();
            }
            case WARN -> {
                if (turns) {
                    boss.stand(null, 0.05, fight.tick);
                    looks(middle().add(half.scale(fight.wallRadius)), 9);
                } else {
                    faces();
                }
                if (age == GuardShape.quakeWarns(fight.wallRadius, time) - LEADS) poses("quake", MegaActs.CLOSE, 0, LEADS);
                if (age < GuardShape.quakeWarns(fight.wallRadius, time)) return false;
                phase = QUAKE;
                age = 0;
                Vec3 at = middle();
                Vec3 way = half;
                double r = fight.wallRadius + 3;
                Shot s = hit(use(move, PARTNER), at.add(0, 0.5, 0), Vec3.ZERO, r, HITS, HURTS);
                s.where = box -> in(box, at, way, r);
                releases(move, at.add(way.scale(r * 0.4)));
                struck("quake", MegaFightAnims.RELEASE_PHYSICAL);
                sound(boss.centre(), MegaFightSounds.BOSS_BIG_RELEASE, 0.8, 0.9);
                tell(QUAKE, at, way, fight.wallRadius, QUAKES, time, 0);
            }
            default -> {
                boss.stand(null, 0.05, fight.tick);
                if (age < QUAKES) return false;
                if (++time < TIMES) {
                    picks();
                } else {
                    drop();
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean in(AABB box, Vec3 at, Vec3 way, double r) {
        double x = (box.minX + box.maxX) / 2 - at.x;
        double z = (box.minZ + box.maxZ) / 2 - at.z;
        return x * way.x + z * way.z > LINE && Math.hypot(x, z) < r && box.minY < at.y + 4;
    }
}
