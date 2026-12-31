package dev.raiddenplus.megafight;

import com.bedrockk.molang.runtime.MoLangEnvironment;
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
import org.jetbrains.annotations.Nullable;

import java.util.*;

final class AreaFx {
    private static final double SPREAD_SHARE = 0.62;
    private static final double MAX_DURATION = 8;
    private static final double DEFAULT_TOP = 2.5;
    private static final double MAX_RADIUS = 14;

    // Area effects waiting to start. whileCharging ones get dropped if the move's interrupted before it goes off
    private record QueuedEffect(double startsAt, String effect, Vec3 pos, double radius, double duration, int userId,
            boolean whileCharging) {}

    private static final List<QueuedEffect> QUEUED = new ArrayList<>();
    private static final Map<Integer, List<ParticleStorm>> CHARGING_STORMS = new HashMap<>();
    private static boolean warned;

    private AreaFx() {}

    private static double now() { return MegaFightClock.getMillis() / 1000.0; }

    static void play(String move, int moveNumber, int userId, Vec3 pos, double radius, double duration, double growSeconds) {
        CHARGING_STORMS.remove(userId);
        double smallRadius = MAX_RADIUS * 0.6;
        if (radius > MAX_RADIUS) {
            for (double distance = 0; distance < radius; distance += smallRadius * 1.5) {
                int count = 1;
                if (distance != 0) count = (int) Math.ceil(2 * Math.PI * distance / (smallRadius * 1.7));
                for (int i = 0; i < count; i++) {
                    double angle = 2 * Math.PI * i / count + distance;
                    queue(move, moveNumber, userId, pos.add(Math.cos(angle) * distance, 0, Math.sin(angle) * distance), smallRadius,
                            duration, growSeconds * distance / radius, duration);
                }
            }
        } else {
            queue(move, moveNumber, userId, pos, radius, duration, 0, Math.max(1e-6, duration));
        }
        tick();
    }

    private static void queue(String move, int moveNumber, int userId, Vec3 pos, double radius, double duration, double startDelay,
            double endDelay) {
        double now = now();
        for (double delay = startDelay; delay < endDelay; delay += MAX_DURATION) {
            double partDuration = Math.min(MAX_DURATION, duration - delay);
            for (KeptAnims.Part part : KeptAnims.getParts(move, moveNumber)) {
                if (part.secondsBeforeHit() > 0 || duration <= part.minDuration() && part.minDuration() > 0) continue;
                double repeatUntil = part.repeatSeconds() > 0 ? partDuration : 1e-6;
                double interval = Math.max(0.05, part.repeatSeconds());
                for (double offset = 0; offset < repeatUntil; offset += interval) {
                    double startsAt = now + delay + offset;
                    QUEUED.add(new QueuedEffect(startsAt, part.effect(), pos, radius, partDuration, userId, false));
                    for (int i = 0; i < part.extraCopies(); i++) {
                        double angle = offset * 2.4 + 2 * Math.PI * i / part.extraCopies();
                        double distance = radius * SPREAD_SHARE;
                        QUEUED.add(new QueuedEffect(startsAt, part.effect(),
                                pos.add(Math.cos(angle) * distance, 0, Math.sin(angle) * distance), radius, partDuration, userId, false));
                    }
                }
            }
        }
    }

    static void playCharge(String move, int moveNumber, int userId, Vec3 pos, double radius, double duration, double chargeSeconds) {
        stopCharge(userId);
        for (KeptAnims.Part part : KeptAnims.getParts(move, moveNumber)) {
            if (part.secondsBeforeHit() > 0) {
                QUEUED.add(new QueuedEffect(now() + Math.max(0, chargeSeconds - part.secondsBeforeHit()), part.effect(), pos, radius,
                        Math.min(MAX_DURATION, duration), userId, true));
            }
        }
    }

    static void delayCharge(int userId, double seconds) {
        QUEUED.replaceAll(due -> due.whileCharging && due.userId == userId
                ? new QueuedEffect(due.startsAt + seconds, due.effect, due.pos, due.radius, due.duration, userId, true) : due);
    }

    static void stopCharge(int userId) {
        QUEUED.removeIf(due -> due.whileCharging && due.userId == userId);
        List<ParticleStorm> storms = CHARGING_STORMS.remove(userId);
        if (storms != null) storms.forEach(ParticleStorm::remove);
    }

    static void clear() {
        QUEUED.clear();
        CHARGING_STORMS.clear();
    }

    static void tick() {
        if (Minecraft.getInstance().level == null) QUEUED.clear();
        double now = now();
        QUEUED.removeIf(due -> {
            if (due.startsAt > now) return false;
            Vec3 pos = due.pos;
            boolean isJaws = due.effect.equals("area_crunch");
            // Closer to the camera or whoever's getting bitten would cover the jaws
            if (isJaws || due.effect.equals("area_crunch_edge")) {
                Vec3 toCamera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().subtract(pos).multiply(1, 0, 1);
                if (toCamera.length() > 3) pos = pos.add(toCamera.normalize().scale(isJaws ? 0.9 : 0.8));
            }
            spawn(RaidDenPlus.id(due.effect), pos, due);
            return true;
        });
    }

    static void playCobblemon(String effect, Vec3 pos) {
        if (Minecraft.getInstance().level != null) spawn(ResourceLocation.fromNamespaceAndPath("cobblemon", effect), pos, null);
    }

    private static void spawn(ResourceLocation id, Vec3 pos, @Nullable QueuedEffect due) {
        try {
            BedrockParticleOptions effect = BedrockParticleOptionsRepository.INSTANCE.getEffect(id);
            if (effect == null) {
                if (due != null) warn("Mega fight: the particle effect {} isn't loaded", id, null);
                return;
            }
            ParticleStorm storm = ParticleStorm.Companion.createAtPosition(Minecraft.getInstance().level, effect, pos);
            if (due != null) {
                MoLangEnvironment environment = storm.getRuntime().getEnvironment();
                environment.setSimpleVariable("area_radius", new DoubleValue(due.radius));
                environment.setSimpleVariable("area_life", new DoubleValue(due.duration));
                environment.setSimpleVariable("area_top", new DoubleValue(getTop(due)));
            }
            storm.spawn();
            if (due != null && due.whileCharging) CHARGING_STORMS.computeIfAbsent(due.userId, key -> new ArrayList<>()).add(storm);
        } catch (RuntimeException | LinkageError e) {
            warn("Mega fight: the particle effect {} couldn't play", id, e);
        }
    }

    private static void warn(String message, ResourceLocation id, @Nullable Throwable e) {
        if (!warned) RaidDenPlus.LOGGER.warn(message, id, e);
        warned = true;
    }

    private static double getTop(QueuedEffect due) {
        double top = 0;
        AABB area = new AABB(due.pos, due.pos).inflate(due.radius, 3, due.radius);
        for (LivingEntity entity : Minecraft.getInstance().level.getEntitiesOfClass(LivingEntity.class, area)) {
            AABB box = entity.getBoundingBox();
            double dx = Mth.clamp(due.pos.x, box.minX, box.maxX) - due.pos.x;
            double dz = Mth.clamp(due.pos.z, box.minZ, box.maxZ) - due.pos.z;
            boolean canCount = entity.getId() != due.userId && entity.isAlive() && !entity.isSpectator();
            if (canCount && dx * dx + dz * dz <= due.radius * due.radius) top = Math.max(top, box.maxY - due.pos.y);
        }
        return top > 0 ? top : DEFAULT_TOP;
    }
}
