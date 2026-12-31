package dev.raiddenplus.arena;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

public final class DynamaxBehind {
    private static final double MIN_DISTANCE = 6;
    private static final double MAX_DISTANCE = 22;
    private static final int SETTLE_TICKS = 15;
    private static final List<MovedPokemon> WAITING = new ArrayList<>();
    private static final Map<UUID, MovedPokemon> MOVED = new ConcurrentHashMap<>();

    private static final class MovedPokemon {
        final PokemonEntity entity;
        final Vec3 spot;
        final LongSupplier endTime;
        final float originalScale;
        final float dynamaxScale;
        Vec3 originalPos;
        boolean hasGrown;
        int shrunkTick = -1;

        MovedPokemon(PokemonEntity entity, Vec3 spot, LongSupplier endTime, float originalScale, float dynamaxScale) {
            this.entity = entity;
            this.spot = spot;
            this.endTime = endTime;
            this.originalScale = originalScale;
            this.dynamaxScale = dynamaxScale;
        }
    }

    static void register() { NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> tick()); }

    static @Nullable Vec3 findSpot(@Nullable LivingEntity trainer, @Nullable PokemonEntity entity, float dynamaxScale) {
        if (trainer == null || entity == null || trainer.level() != entity.level()) return null;

        Vec3 trainerPos = trainer.position();
        Vec3 direction = trainerPos.subtract(entity.position()).multiply(1, 0, 1);
        if (direction.lengthSqr() < 0.25) direction = Vec3.directionFromRotation(0, trainer.getYRot()).multiply(-1, 0, -1);
        direction = direction.normalize();
        float currentScale = entity.getPokemon().getScaleModifier();
        double growth = 1;
        if (currentScale > 1e-4) growth = dynamaxScale / currentScale;
        double width = entity.getBbWidth() * growth, height = entity.getBbHeight() * growth;
        double halfWidth = Math.clamp(width * 0.35, 0.6, 2);
        double clearHeight = Math.clamp(height * 0.8, 2, 10);
        double wantedDistance = Math.clamp(2.5 + 0.5 * width + 0.5 * height, MIN_DISTANCE, MAX_DISTANCE);
        for (double distance = wantedDistance; distance >= Math.max(MIN_DISTANCE, wantedDistance * 0.6) - 1e-6; distance -= 0.5) {
            Vec3 pos = trainerPos.add(direction.scale(distance));
            BlockHitResult floor = castRay(entity, pos.add(0, 1.5, 0), pos.add(0, -1.6, 0));
            if (floor.getType() != HitResult.Type.BLOCK) continue;
            pos = new Vec3(pos.x, floor.getLocation().y, pos.z);
            AABB space = new AABB(pos.x - halfWidth, pos.y + 0.6, pos.z - halfWidth, pos.x + halfWidth, pos.y + clearHeight,
                    pos.z + halfWidth);
            if (entity.level().noCollision(null, space)
                    && castRay(entity, trainerPos.add(0, 1.6, 0), pos.add(0, 1.6, 0)).getType() == HitResult.Type.MISS) {
                return pos;
            }
        }
        return null;
    }

    private static BlockHitResult castRay(PokemonEntity entity, Vec3 from, Vec3 to) {
        return entity.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, entity));
    }

    // Moves a Pokemon to this spot until endTime, which can still change after this
    static void queueMove(PokemonEntity entity, Vec3 spot, LongSupplier endTime, float originalScale, float dynamaxScale) {
        WAITING.removeIf(queued -> queued.entity == entity);
        WAITING.add(new MovedPokemon(entity, spot, endTime, originalScale, dynamaxScale));
    }

    static void clear() {
        WAITING.clear();
        MOVED.clear();
    }

    public static @Nullable Vec3 getSpot(PokemonEntity entity) {
        MovedPokemon moved = MOVED.get(entity.getUUID());
        if (moved == null || moved.entity != entity) return null;
        return moved.spot;
    }

    private static void tick() {
        long now = System.nanoTime();
        for (Iterator<MovedPokemon> iterator = WAITING.iterator(); iterator.hasNext();) {
            MovedPokemon queued = iterator.next();
            boolean isGone = queued.entity.isRemoved();
            long moveTime = queued.endTime.getAsLong() - (long) ((DynamaxFx.SECONDS_AFTER + 1.8) * 1e9);
            if (!isGone && now < moveTime) continue;
            iterator.remove();
            if (isGone) continue;
            queued.originalPos = queued.entity.position();
            MOVED.put(queued.entity.getUUID(), queued);
            teleport(queued.entity, queued.spot);
        }

        for (Iterator<MovedPokemon> iterator = MOVED.values().iterator(); iterator.hasNext();) {
            MovedPokemon moved = iterator.next();
            if (moved.entity.isRemoved() || moved.entity.getPokemon().getCurrentHealth() <= 0) {
                iterator.remove();
                continue;
            }
            float scale = moved.entity.getPokemon().getScaleModifier();
            if (scale >= moved.originalScale + (moved.dynamaxScale - moved.originalScale) * 0.9f) moved.hasGrown = true;
            if (moved.hasGrown && scale <= moved.originalScale + (moved.dynamaxScale - moved.originalScale) * 0.05f) {
                if (moved.shrunkTick < 0) moved.shrunkTick = moved.entity.tickCount;
                if (moved.entity.tickCount - moved.shrunkTick < SETTLE_TICKS) continue;
                iterator.remove();
                teleport(moved.entity, moved.originalPos);
            } else if (moved.entity.position().distanceToSqr(moved.spot.x, moved.entity.getY(), moved.spot.z) > 0.04) {
                teleport(moved.entity, moved.spot);
            }
        }
    }

    private static void teleport(PokemonEntity entity, Vec3 pos) {
        entity.getNavigation().stop();
        entity.setDeltaMovement(Vec3.ZERO);
        entity.teleportTo(pos.x, pos.y, pos.z);
    }
}
