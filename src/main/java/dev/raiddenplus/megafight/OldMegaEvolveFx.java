package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.api.snowstorm.BedrockParticleOptions;
import com.cobblemon.mod.common.client.particle.BedrockParticleOptionsRepository;
import com.cobblemon.mod.common.client.particle.ParticleStorm;
import com.cobblemon.mod.common.client.render.SnowstormParticle;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/** The earlier Mega Evolution of a Mega fight: Mega Showdown's whole effect, paced to the fight. */
final class OldMegaEvolveFx {
    static final double REVEAL = MegaFightTags.OLD_MEGA_REVEAL_TICKS / 20.0;
    private static final int START = 0;
    private static final int STOP = 1;
    private static final int KILL = 2;

    private record Step(double at, int what, String part) {
    }

    private static final List<Step> SCHEDULE = List.of(new Step(0.00, START, "buildup"), new Step(0.30, START, "sphere1"),
            new Step(0.30, START, "trail"), new Step(0.35, START, "inward_godrays"), new Step(0.95, START, "sphere2"),
            new Step(0.95, STOP, "inward_godrays"), new Step(1.00, STOP, "buildup"), new Step(1.00, STOP, "sphere1"),
            new Step(REVEAL - 0.60, START, "sphere3"), new Step(REVEAL - 0.60, START, "outward_godrays"),
            new Step(REVEAL - 0.25, START, "bursttrail"), new Step(REVEAL - 0.25, START, "burst2"), new Step(REVEAL - 0.25, STOP, "trail"),
            new Step(REVEAL - 0.20, STOP, "sphere2"), new Step(REVEAL - 0.15, KILL, "sphere1"), new Step(REVEAL - 0.15, KILL, "trail"),
            new Step(REVEAL - 0.15, KILL, "buildup"), new Step(REVEAL - 0.10, START, "scythe1"), new Step(REVEAL - 0.10, START, "scythe2"),
            new Step(REVEAL - 0.10, START, "scythe3"), new Step(REVEAL - 0.10, START, "sparkleburst"),
            new Step(REVEAL - 0.10, START, "dust"), new Step(REVEAL - 0.10, START, "disc"), new Step(REVEAL - 0.10, START, "disc1"),
            new Step(REVEAL - 0.10, START, "disc2"), new Step(REVEAL - 0.10, START, "disc3"), new Step(REVEAL - 0.10, START, "disc4"),
            new Step(REVEAL - 0.10, START, "endtrail"), new Step(REVEAL, KILL, "sphere2"), new Step(REVEAL + 1.30, START, "icon"));
    private static final double END = REVEAL + 1.30;

    private static final class Play {
        final int pokemon;
        final double start;
        int next;
        final Map<String, List<ParticleStorm>> storms = new HashMap<>();

        Play(int pokemon, double start) {
            this.pokemon = pokemon;
            this.start = start;
        }
    }

    private static final List<Play> PLAYS = new ArrayList<>();
    private static boolean warned;

    private OldMegaEvolveFx() {
    }

    private static double now() {
        return MegaFightClock.millis() / 1000.0;
    }

    static void play(int pokemon) {
        PLAYS.removeIf(p -> p.pokemon == pokemon);
        PLAYS.add(new Play(pokemon, now()));
        tick();
    }

    static void clear() {
        PLAYS.clear();
    }

    static void tick() {
        if (PLAYS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            clear();
            return;
        }
        double now = now();
        for (Iterator<Play> it = PLAYS.iterator(); it.hasNext();) {
            Play p = it.next();
            Entity e = mc.level.getEntity(p.pokemon);
            double t = now - p.start;
            if (!(e instanceof LivingEntity mon) || e.isRemoved() || t > END + 0.5) {
                it.remove();
                continue;
            }
            while (p.next < SCHEDULE.size() && SCHEDULE.get(p.next).at <= t) {
                run(mc, p, mon, SCHEDULE.get(p.next++));
            }
            if (p.next >= SCHEDULE.size()) it.remove();
        }
    }

    private static void run(Minecraft mc, Play p, LivingEntity mon, Step s) {
        try {
            switch (s.what) {
                case START -> {
                    BedrockParticleOptions effect = BedrockParticleOptionsRepository.INSTANCE.getEffect(MegaEvolveFx.id(s.part));
                    if (effect == null) {
                        if (!warned) {
                            RaidDenPlus.LOGGER.warn(
                                    "Mega fight: Mega Showdown's particle effect {} isn't loaded, so Mega Evolution shows less",
                                    MegaEvolveFx.id(s.part));
                        }
                        warned = true;
                        return;
                    }
                    List<ParticleStorm> made = ParticleStorm.Companion.createAtEntity(mc.level, effect, mon, List.of("root"));
                    for (ParticleStorm storm : made) {
                        storm.spawn();
                    }
                    p.storms.computeIfAbsent(s.part, k -> new ArrayList<>()).addAll(made);
                }
                case STOP -> {
                    for (ParticleStorm storm : p.storms.getOrDefault(s.part, List.of())) {
                        storm.setStopped(true);
                    }
                }
                case KILL -> {
                    for (ParticleStorm storm : p.storms.getOrDefault(s.part, List.of())) {
                        storm.setStopped(true);
                        for (SnowstormParticle particle : List.copyOf(storm.getParticles())) {
                            particle.remove();
                        }
                    }
                }
                default -> {
                }
            }
        } catch (RuntimeException | LinkageError e) {
            if (!warned) {
                RaidDenPlus.LOGGER.warn("Mega fight: Mega Showdown's Mega Evolution effect couldn't play ({})", s.part, e);
            }
            warned = true;
        }
    }
}
