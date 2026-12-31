package dev.raiddenplus.megafight;

import com.bedrockk.molang.runtime.value.DoubleValue;
import com.cobblemon.mod.common.client.net.effect.SpawnSnowstormEntityParticleHandler;
import com.cobblemon.mod.common.client.particle.ParticleStorm;
import com.cobblemon.mod.common.client.render.SnowstormParticle;
import com.cobblemon.mod.common.net.messages.client.effect.SpawnSnowstormEntityParticlePacket;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleSupplier;

public final class MegaShowdownEffect {
    private static final ResourceLocation EFFECT = ResourceLocation.fromNamespaceAndPath("cobblemon", "mega_evolution");
    private static final int MAX_TICKS_BEHIND = 3;
    private static final int MAX_CATCH_UP_TICKS = 200;
    private static final List<MegaShowdownEffect> PLAYING = new ArrayList<>();

    private final int entityId;
    private final DoubleSupplier size;
    private final List<ParticleStorm> storms = new ArrayList<>();
    private int ticks;

    private MegaShowdownEffect(int entityId, DoubleSupplier size) {
        this.entityId = entityId;
        this.size = size;
    }

    static @Nullable MegaShowdownEffect start(Entity entity, DoubleSupplier size) {
        MegaShowdownEffect effect = new MegaShowdownEffect(entity.getId(), size);
        PLAYING.add(effect);
        SpawnSnowstormEntityParticleHandler.INSTANCE.handle(new SpawnSnowstormEntityParticlePacket(EFFECT, entity.getId(), List.of("root"),
                null, null), Minecraft.getInstance());
        if (!effect.storms.isEmpty()) return effect;
        PLAYING.remove(effect);
        return null;
    }

    // The effect starts more effects by itself and those need the size too
    public static void onStormStarted(ParticleStorm storm) {
        Entity entity = storm.getEntity();
        if (entity == null) return;
        for (MegaShowdownEffect effect : PLAYING) {
            if (effect.entityId != entity.getId()) continue;
            effect.storms.add(storm);
            var query = storm.getRuntime().getEnvironment().query;
            query.addFunction("entity_size", params -> new DoubleValue(effect.size.getAsDouble()));
            query.addFunction("entity_radius", params -> new DoubleValue(effect.size.getAsDouble() / 2));
        }
    }

    // Particles only move in game ticks so this catches them up when the scene is ahead
    void tick(double sceneSeconds) {
        ticks++;
        int ticksBehind = (int) (sceneSeconds * 20) - ticks;
        if (ticksBehind <= MAX_TICKS_BEHIND) return;
        for (int i = 0; i < Math.min(MAX_CATCH_UP_TICKS, ticksBehind); i++) Minecraft.getInstance().particleEngine.tick();
        ticks += ticksBehind;
    }

    void removeNear(Vec3 pos, double radius) {
        for (ParticleStorm storm : storms) {
            for (SnowstormParticle particle : List.copyOf(storm.getParticles())) {
                if (pos.distanceToSqr(particle.getX(), particle.getY(), particle.getZ()) < radius * radius) particle.remove();
            }
        }
    }

    void stop(boolean atOnce) {
        PLAYING.remove(this);
        for (ParticleStorm storm : storms) {
            if (atOnce) StormShow.endStorm(storm);
            else storm.setStopped(true);
        }
        storms.clear();
    }
}
