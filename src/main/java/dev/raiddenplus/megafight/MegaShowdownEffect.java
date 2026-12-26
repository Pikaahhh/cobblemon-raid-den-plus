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

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleSupplier;

/** Plays Mega Showdown's whole Mega Evolution effect for one client. */
public final class MegaShowdownEffect {
    private static final ResourceLocation EFFECT = ResourceLocation.fromNamespaceAndPath("cobblemon", "mega_evolution");
    private static final int BEHIND = 3;
    private static final int MOST = 200;
    private static final List<MegaShowdownEffect> PLAYING = new ArrayList<>();

    private final int on;
    private final DoubleSupplier size;
    private final List<ParticleStorm> storms = new ArrayList<>();
    private int ticks;

    private MegaShowdownEffect(int on, DoubleSupplier size) {
        this.on = on;
        this.size = size;
    }

    public static MegaShowdownEffect start(Entity on, DoubleSupplier size) {
        MegaShowdownEffect e = new MegaShowdownEffect(on.getId(), size);
        PLAYING.add(e);
        SpawnSnowstormEntityParticleHandler.INSTANCE
                .handle(new SpawnSnowstormEntityParticlePacket(EFFECT, on.getId(), List.of("root"), null, null), Minecraft.getInstance());
        if (e.storms.isEmpty()) {
            PLAYING.remove(e);
            return null;
        }
        return e;
    }

    public static void started(ParticleStorm storm) {
        Entity on = storm.getEntity();
        if (on == null || PLAYING.isEmpty()) return;
        for (MegaShowdownEffect e : PLAYING) {
            if (e.on == on.getId()) {
                e.storms.add(storm);
                var query = storm.getRuntime().getEnvironment().query;
                query.addFunction("entity_size", p -> new DoubleValue(e.size.getAsDouble()));
                query.addFunction("entity_radius", p -> new DoubleValue(e.size.getAsDouble() / 2));
            }
        }
    }

    public void tick(double seconds) {
        ticks++;
        int due = (int) (seconds * 20) - ticks;
        if (due <= BEHIND) return;
        for (int i = 0; i < Math.min(MOST, due); i++) {
            Minecraft.getInstance().particleEngine.tick();
        }
        ticks += due;
    }

    public void clear(Vec3 at, double near) {
        List<SnowstormParticle> out = new ArrayList<>();
        for (ParticleStorm s : storms) {
            for (SnowstormParticle p : s.getParticles()) {
                double x = p.getX() - at.x;
                double y = p.getY() - at.y;
                double z = p.getZ() - at.z;
                if (x * x + y * y + z * z < near * near) out.add(p);
            }
        }
        out.forEach(SnowstormParticle::remove);
    }

    public void stop(boolean atOnce) {
        PLAYING.remove(this);
        for (ParticleStorm s : storms) {
            s.setStopped(true);
            if (atOnce) {
                for (SnowstormParticle p : List.copyOf(s.getParticles())) {
                    p.remove();
                }
            }
        }
        storms.clear();
    }
}
