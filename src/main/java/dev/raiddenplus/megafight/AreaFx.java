package dev.raiddenplus.megafight;

import com.bedrockk.molang.runtime.value.DoubleValue;
import com.cobblemon.mod.common.api.snowstorm.BedrockParticleOptions;
import com.cobblemon.mod.common.client.particle.BedrockParticleOptionsRepository;
import com.cobblemon.mod.common.client.particle.ParticleStorm;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The ground part of an area move that keeps its existing animation. */
final class AreaFx {
    private static final double SPREAD = 0.62;
    private static final double LONGEST = 8;
    private static final double NOBODY = 2.5;
    private static final double WIDEST = 14;

    private record Due(double at, String effect, Vec3 pos, double radius, double life, int user, boolean early) {
    }

    private static final List<Due> DUE = new ArrayList<>();
    private static final Map<Integer, List<ParticleStorm>> EARLY = new HashMap<>();
    private static boolean warned;

    private AreaFx() {
    }

    private static double now() {
        return MegaFightClock.millis() / 1000.0;
    }

    static void play(String move, int num, int user, Vec3 pos, double radius, double life, double grow) {
        EARLY.remove(user);
        if (radius > WIDEST) {
            double each = WIDEST * 0.6;
            for (double out = 0; out < radius; out += each * 1.5) {
                int round = out == 0 ? 1 : (int) Math.ceil(2 * Math.PI * out / (each * 1.7));
                double late = grow * out / radius;
                for (int i = 0; i < round; i++) {
                    double a = 2 * Math.PI * i / round + out;
                    Vec3 at = pos.add(Math.cos(a) * out, 0, Math.sin(a) * out);
                    for (double from = late; from < life; from += LONGEST) {
                        play(move, num, user, at, each, life, now() + from, Math.min(LONGEST, life - from));
                    }
                }
            }
            tick();
            return;
        }
        for (double from = 0; from < Math.max(1e-6, life); from += LONGEST) {
            play(move, num, user, pos, radius, life, now() + from, Math.min(LONGEST, life - from));
        }
        tick();
    }

    static void charge(String move, int num, int user, Vec3 pos, double radius, double life, double charge) {
        stop(user);
        for (KeptAnims.Part p : KeptAnims.parts(move, num)) {
            if (p.before() > 0) {
                DUE.add(new Due(now() + Math.max(0, charge - p.before()), p.effect(), pos, radius, Math.min(LONGEST, life), user, true));
            }
        }
    }

    static void later(int user, double by) {
        for (int i = 0; i < DUE.size(); i++) {
            Due d = DUE.get(i);
            if (d.early && d.user == user) DUE.set(i, new Due(d.at + by, d.effect, d.pos, d.radius, d.life, d.user, true));
        }
    }

    static void stop(int user) {
        DUE.removeIf(d -> d.early && d.user == user);
        List<ParticleStorm> on = EARLY.remove(user);
        if (on != null) on.forEach(ParticleStorm::remove);
    }

    private static void play(String move, int num, int user, Vec3 pos, double radius, double life, double now, double lasts) {
        for (KeptAnims.Part p : KeptAnims.parts(move, num)) {
            if (p.before() > 0 || life <= p.least() && p.least() > 0) continue;
            for (double t = 0; t < (p.every() > 0 ? lasts : 1e-6); t += Math.max(0.05, p.every())) {
                DUE.add(new Due(now + t, p.effect(), pos, radius, lasts, user, false));
                double turn = t * 2.4;
                for (int i = 0; i < p.spread(); i++) {
                    double a = turn + 2 * Math.PI * i / p.spread();
                    DUE.add(new Due(now + t, p.effect(), pos.add(Math.cos(a) * radius * SPREAD, 0, Math.sin(a) * radius * SPREAD), radius,
                            lasts, user, false));
                }
            }
        }
    }

    static void clear() {
        DUE.clear();
        EARLY.clear();
    }

    private static double top(Minecraft mc, Due d) {
        double top = 0;
        for (LivingEntity e : mc.level.getEntitiesOfClass(LivingEntity.class, new AABB(d.pos, d.pos).inflate(d.radius, 3, d.radius))) {
            AABB b = e.getBoundingBox();
            double dx = Mth.clamp(d.pos.x, b.minX, b.maxX) - d.pos.x;
            double dz = Mth.clamp(d.pos.z, b.minZ, b.maxZ) - d.pos.z;
            if (e.getId() != d.user && e.isAlive() && !e.isSpectator() && dx * dx + dz * dz <= d.radius * d.radius)
                top = Math.max(top, b.maxY - d.pos.y);
        }
        return top > 0 ? top : NOBODY;
    }

    static void cobblemon(String effect, Vec3 at) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        try {
            BedrockParticleOptions made = BedrockParticleOptionsRepository.INSTANCE
                    .getEffect(ResourceLocation.fromNamespaceAndPath("cobblemon", effect));
            if (made != null) ParticleStorm.Companion.createAtPosition(mc.level, made, at).spawn();
        } catch (RuntimeException | LinkageError e) {
            if (!warned) {
                RaidDenPlus.LOGGER.warn("Mega fight: Cobblemon's particle effect {} couldn't play", effect, e);
            }
            warned = true;
        }
    }

    static void tick() {
        if (DUE.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            DUE.clear();
            return;
        }
        double now = now();
        DUE.removeIf(d -> {
            if (d.at > now) return false;
            spawn(mc, d);
            return true;
        });
    }

    private static final String JAWS = "area_crunch";
    private static final String JAWS_EDGE = "area_crunch_edge";

    private static void spawn(Minecraft mc, Due d) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("raid_den_plus", d.effect);
        try {
            BedrockParticleOptions effect = BedrockParticleOptionsRepository.INSTANCE.getEffect(id);
            if (effect == null) {
                if (!warned) RaidDenPlus.LOGGER.warn("Mega fight: the particle effect {} isn't loaded", id);
                warned = true;
                return;
            }
            Vec3 at = d.pos;
            if (d.effect.equals(JAWS) || d.effect.equals(JAWS_EDGE)) {
                Vec3 to = mc.gameRenderer.getMainCamera().getPosition().subtract(at).multiply(1, 0, 1);
                if (to.length() > 3) at = at.add(to.normalize().scale(d.effect.equals(JAWS) ? 0.9 : 0.8));
            }
            ParticleStorm storm = ParticleStorm.Companion.createAtPosition(mc.level, effect, at);
            storm.getRuntime().getEnvironment().setSimpleVariable("area_radius", new DoubleValue(d.radius));
            storm.getRuntime().getEnvironment().setSimpleVariable("area_life", new DoubleValue(d.life));
            storm.getRuntime().getEnvironment().setSimpleVariable("area_top", new DoubleValue(top(mc, d)));
            storm.spawn();
            if (d.early) EARLY.computeIfAbsent(d.user, k -> new ArrayList<>()).add(storm);
        } catch (RuntimeException | LinkageError e) {
            if (!warned) RaidDenPlus.LOGGER.warn("Mega fight: the particle effect {} couldn't play", id, e);
            warned = true;
        }
    }
}
