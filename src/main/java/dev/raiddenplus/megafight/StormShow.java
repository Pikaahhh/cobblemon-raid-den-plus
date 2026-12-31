package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.api.snowstorm.BedrockParticleOptions;
import com.cobblemon.mod.common.client.particle.BedrockParticleOptionsRepository;
import com.cobblemon.mod.common.client.particle.ParticleStorm;
import com.cobblemon.mod.common.client.render.SnowstormParticle;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

final class StormShow {
    record Part(double startsAt, double endsAt, String name) {}

    interface Starter {
        void start(PokemonEntity entity, String part, Consumer<ParticleStorm> onStarted);
    }

    private record ActiveStorm(ParticleStorm storm, double endsAt) {}

    final class Play {
        final int entityId;
        private final double startedAt = getSeconds();
        private final List<ActiveStorm> storms = new ArrayList<>();
        private int nextPart;
        double[] normalShell;
        double[] megaShell;

        private Play(int entityId) { this.entityId = entityId; }
        double getAge() { return (getSeconds() - startedAt) * timeScale; }
        void endStorms() { storms.forEach(going -> StormShow.endStorm(going.storm)); }

        @Nullable PokemonEntity getPokemon() {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level != null && mc.level.getEntity(entityId) instanceof PokemonEntity entity && !entity.isRemoved()
                    && entity.getHealth() > 0) {
                return entity;
            }
            return null;
        }

        private boolean update() {
            double age = getAge();
            PokemonEntity entity = getPokemon();
            if (entity == null) {
                endStorms();
                return true;
            }
            while (nextPart < parts.size() && parts.get(nextPart).startsAt <= age) {
                Part part = parts.get(nextPart++);
                starter.start(entity, part.name, storm -> storms.add(new ActiveStorm(storm, part.endsAt)));
            }
            storms.removeIf(going -> {
                if (age >= going.endsAt) StormShow.endStorm(going.storm);
                return age >= going.endsAt;
            });
            return age >= duration;
        }
    }

    final List<Play> plays = new ArrayList<>();
    private final List<Part> parts;
    private final double duration;
    private final double timeScale;
    private final Starter starter;

    // Plays a set of particle effects in order, keep the parts sorted. timeScale is how many of their units go by in a second
    StormShow(List<Part> parts, double duration, double timeScale, Starter starter) {
        this.parts = parts;
        this.duration = duration;
        this.timeScale = timeScale;
        this.starter = starter;
    }

    static double getSeconds() { return MegaFightClock.getMillis() / 1000.0; }

    void play(int entityId) {
        for (Play old : plays) if (old.entityId == entityId) old.endStorms();
        plays.removeIf(play -> play.entityId == entityId);
        plays.add(new Play(entityId));
    }

    void clear() {
        plays.forEach(Play::endStorms);
        plays.clear();
    }

    void tick() { plays.removeIf(Play::update); }

    @Nullable Play getPlay(@Nullable Entity entity) {
        for (Play play : plays) {
            if (entity != null && play.entityId == entity.getId()) {
                if (play.getPokemon() == null) return null;
                return play;
            }
        }
        return null;
    }

    static void endStorm(ParticleStorm storm) {
        storm.setStopped(true);
        List.copyOf(storm.getParticles()).forEach(SnowstormParticle::remove);
    }

    // Starts a particle effect and hands over each bit as it goes, or a broken one would lose the ones already playing
    static boolean startEffect(LivingEntity entity, ResourceLocation id, String locator, Consumer<ParticleStorm> onStarted) {
        BedrockParticleOptions effect = BedrockParticleOptionsRepository.INSTANCE.getEffect(id);
        if (effect == null) return false;
        for (ParticleStorm storm : ParticleStorm.Companion.createAtEntity(Minecraft.getInstance().level, effect, entity,
                List.of(locator))) {
            storm.spawn();
            onStarted.accept(storm);
        }
        return true;
    }
}
