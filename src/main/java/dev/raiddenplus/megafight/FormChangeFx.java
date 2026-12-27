package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.api.snowstorm.BedrockParticleOptions;
import com.cobblemon.mod.common.client.particle.BedrockParticleOptionsRepository;
import com.cobblemon.mod.common.client.particle.ParticleStorm;
import com.cobblemon.mod.common.client.render.SnowstormParticle;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/** Plays Cobblemon's evolution effect for a quick change of form in battle. */
public final class FormChangeFx {
    private static final double LIT = 0.25;
    private static final double BURST = 1;
    private static final double WHOLE = 1.35;
    private static final double LASTS = 4;

    private record Part(double at, double ends, String name) {
    }

    private static final List<Part> PARTS = List.of(new Part(0, BURST + 0.05, "obscuring"), new Part(BURST - 0.4, LASTS, "implode"),
            new Part(BURST, LASTS, "smokeburst"), new Part(BURST, LASTS, "sparkleburst"));

    private static final class Play {
        final int pokemon;
        final double start = now();
        final List<ParticleStorm> storms = new ArrayList<>();
        final List<Double> ends = new ArrayList<>();
        int next;

        Play(PokemonEntity mon) {
            pokemon = mon.getId();
        }

        double age() {
            return now() - start;
        }
    }

    private static final List<Play> PLAYS = new ArrayList<>();
    private static boolean warned;

    private FormChangeFx() {
    }

    private static double now() {
        return MegaFightClock.millis() / 1000.0;
    }

    static void play(PokemonEntity mon) {
        PLAYS.removeIf(p -> {
            if (p.pokemon != mon.getId()) return false;
            p.storms.forEach(FormChangeFx::end);
            return true;
        });
        PLAYS.add(new Play(mon));
    }

    static void clear() {
        for (Play p : PLAYS) {
            p.storms.forEach(FormChangeFx::end);
        }
        PLAYS.clear();
    }

    private static void end(ParticleStorm storm) {
        storm.setStopped(true);
        for (SnowstormParticle particle : List.copyOf(storm.getParticles())) {
            particle.remove();
        }
    }

    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        for (Iterator<Play> it = PLAYS.iterator(); it.hasNext();) {
            Play p = it.next();
            PokemonEntity mon = entity(p);
            if (mon == null) {
                p.storms.forEach(FormChangeFx::end);
                it.remove();
                continue;
            }
            double age = p.age();
            while (p.next < PARTS.size() && PARTS.get(p.next).at <= age) {
                spawn(mc, p, mon, PARTS.get(p.next++));
            }
            for (int i = p.storms.size() - 1; i >= 0; i--) {
                if (age < p.ends.get(i)) continue;
                end(p.storms.remove(i));
                p.ends.remove(i);
            }
            if (age > LASTS) it.remove();
        }
    }

    private static @Nullable PokemonEntity entity(Play p) {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null && mc.level.getEntity(p.pokemon) instanceof PokemonEntity mon && !mon.isRemoved() && mon.getHealth() > 0
                ? mon
                : null;
    }

    private static void spawn(Minecraft mc, Play p, PokemonEntity mon, Part part) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("cobblemon", "evo_" + part.name);
        try {
            BedrockParticleOptions effect = BedrockParticleOptionsRepository.INSTANCE.getEffect(id);
            if (effect == null) throw new IllegalStateException("it isn't loaded");
            for (ParticleStorm storm : ParticleStorm.Companion.createAtEntity(mc.level, effect, mon, List.of("middle"))) {
                storm.spawn();
                p.storms.add(storm);
                p.ends.add(part.ends);
            }
        } catch (RuntimeException | LinkageError e) {
            if (!warned) RaidDenPlus.LOGGER.warn("Couldn't play {}, so a change of form shows less", id, e);
            warned = true;
        }
    }

    private static @Nullable Play playing(@Nullable Entity e) {
        if (e != null) {
            for (Play p : PLAYS) {
                if (p.pokemon == e.getId()) return entity(p) == null ? null : p;
            }
        }
        return null;
    }

    public static float light(Entity e) {
        Play p = playing(e);
        if (p == null) return 0;
        double age = p.age();
        return (float) (age < BURST ? Math.min(1, age / LIT) : Math.max(0, 1 - (age - BURST) / (WHOLE - BURST)));
    }
}
