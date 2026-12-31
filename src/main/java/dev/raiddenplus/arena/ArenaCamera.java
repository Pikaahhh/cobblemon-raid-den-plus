package dev.raiddenplus.arena;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.entity.npc.NPCEntity;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.LeftWorld;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battleanim.BattleAnims;
import dev.raiddenplus.battleanim.gestures.DynamaxGesture;
import dev.raiddenplus.compat.RaidCamClient;
import dev.raiddenplus.look.CutsceneFov;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jetbrains.annotations.Nullable;

import java.util.*;

import static dev.raiddenplus.battleanim.ModelParts.smooth;

public final class ArenaCamera {
    public record View(Vec3 position, float yaw, float pitch, double fov) {}

    static final double CLEARANCE = 0.25;
    static final double CLOSE_FOV = 54;
    static final double CLOSE_FOV_END = 50;
    static final double LOOK_AHEAD = 6.5;
    static final double LOOK_AHEAD_HEIGHT = 1.9;

    private static @Nullable View lastView;
    private static @Nullable ArenaShots.Shot currentShot;
    private static boolean raidCameraOn;
    private static int failedToken = -1;
    private static int filmedId = -1;
    private static @Nullable Vec3 directionToCamera;

    static void register() {
        CutsceneFov.register("arena camera", CutsceneFov.BASE_ORDER - 4,
                game -> Optional.ofNullable(lastView).map(View::fov).orElse(CutsceneFov.OFF));
        LeftWorld.onLeave(ArenaCamera::clear);
    }

    private static void clear() {
        lastView = null;
        currentShot = null;
        raidCameraOn = false;
        directionToCamera = null;
    }

    public static @Nullable View getRaidView(@Nullable PokemonEntity boss) {
        TransformTiming.Show show = TransformTiming.getCurrent();
        PokemonEntity pokemon;
        if (show == null || boss == null || boss.isRemoved()) pokemon = null;
        else pokemon = getFilmedPokemon(show);
        View view = null;
        if (pokemon != null) {
            try {
                view = createView(show, pokemon, boss);
            } catch (RuntimeException e) {
                if (failedToken < 0) RaidDenPlus.LOGGER.error("The transformation camera failed and is off for this sequence", e);
                failedToken = show.info.token();
            }
        }

        if (view == null || currentShot == null) {
            if (raidCameraOn) clear();
            return null;
        }
        raidCameraOn = true;
        filmedId = pokemon.getId();
        Vec3 toBoss = getHorizontalDirection(currentShot.pokemonPos(), boss.position(), 1e-4, Vec3.ZERO);
        Vec3 toCamera = getHorizontalDirection(currentShot.pokemonPos(), currentShot.wideView().position, 1e-4, Vec3.ZERO);
        directionToCamera = toBoss.dot(toCamera) > Math.cos(Math.toRadians(62)) ? toCamera : null;
        lastView = view;
        return view;
    }

    private static @Nullable PokemonEntity getFilmedPokemon(TransformTiming.Show show) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || CobblemonClient.INSTANCE.getBattle() == null || show.info.token() == failedToken) {
            return null;
        }
        if (show.info.trainer() != mc.player.getId() && !RaidCamClient.canFilm(show.info.trainer())) return null;
        if (mc.level.getEntity(show.info.pokemon()) instanceof PokemonEntity pokemon && !pokemon.isRemoved() && !pokemon.isDeadOrDying()) {
            return pokemon;
        }
        return null;
    }

    public static void stopRaidCamera() { if (raidCameraOn) clear(); }
    public static boolean isRaidCameraOn() { return raidCameraOn; }

    public static @Nullable Vec3 getRaidFacing(int id) {
        if (raidCameraOn && id == filmedId) return directionToCamera;
        return null;
    }

    public static boolean isTransforming(int trainer) {
        TransformTiming.Show show = TransformTiming.getCurrent();
        return show != null && show.info.trainer() == trainer;
    }

    private static @Nullable View createView(TransformTiming.Show show, PokemonEntity pokemon, PokemonEntity boss) {
        Player player = Minecraft.getInstance().player;
        AABB searchBox = boss.getBoundingBox().inflate(30, 10, 30);
        TransformTiming.update();
        LivingEntity trainer = player;
        if (show.info.trainer() != player.getId()) trainer = findTrainer(show.info.trainer(), player, searchBox);
        if (TransformTiming.getCurrent() == null || trainer == null) return null;
        if (currentShot == null || currentShot.token() != show.info.token()) {
            List<Entity> nearby = player.level().getEntities(player, searchBox);
            List<PokemonEntity> allPokemon = new ArrayList<>(List.of(pokemon, boss));
            for (Entity entity : nearby) {
                if (entity instanceof PokemonEntity other && entity != pokemon && entity != boss && !entity.isRemoved()) {
                    allPokemon.add(other);
                }
            }
            currentShot = ArenaShots.findShot(new ArenaShots.Scene(player, boss, allPokemon,
                    nearby.stream().filter(ArenaCamera::isPerson).toList()), show, trainer, pokemon);
        }

        double now = TransformTiming.now();
        double cutTime = show.effectStart - 0.3;
        if (show.info.waitsForItem()) {
            cutTime = show.getReleaseTime() + (show.info.isQuick() ? TransformTiming.QUICK_CUT_DELAY
                    : TransformStreaks.FLIGHT_SECONDS * 0.5);
            if (now < cutTime) return createCloseView(currentShot, show, now, show.getRaisedTime());
        } else if (show.isDynamax()) {
            cutTime = show.effectStart - 0.05;
            if (now < show.gestureStart + DynamaxGesture.WINDUP_START - 0.1) {
                return createCloseView(currentShot, show, now, show.gestureStart + DynamaxGesture.GROW_END);
            }
            if (now < cutTime) return createThrowView(currentShot, now - (show.gestureStart + DynamaxGesture.RELEASE));
        }

        double progress = smooth((now - cutTime) / Math.max(1, show.endTime - cutTime));
        return lookAt(currentShot.wideView().position.lerp(currentShot.wideLookAt(), 0.04 * progress), currentShot.wideLookAt(),
                currentShot.wideView().fov);
    }

    private static boolean isPerson(Entity entity) {
        return (entity instanceof Player || entity instanceof NPCEntity) && !entity.isRemoved();
    }

    private static @Nullable LivingEntity findTrainer(int id, Player player, AABB searchBox) {
        if (!(TransformTiming.getEntity(id) instanceof LivingEntity entity)) return null;
        if (isPerson(entity) && !entity.isSpectator() && searchBox.intersects(entity.getBoundingBox())) return entity;
        for (int heldId : BattleAnims.getTrainersInBattle()) if (heldId == id && entity.distanceToSqr(player) < 48 * 48) return entity;
        return null;
    }

    private static View createCloseView(ArenaShots.Shot shot, TransformTiming.Show show, double now, double endTime) {
        double progress = smooth((now - show.getCloseUpStart()) / Math.max(0.5, endTime - show.getCloseUpStart()));
        return lookAt(shot.closeFrom().lerp(shot.closeTo(), progress), shot.closeLookAt(),
                CLOSE_FOV + (CLOSE_FOV_END - CLOSE_FOV) * progress);
    }

    private static View createThrowView(ArenaShots.Shot shot, double sinceThrow) {
        Vec3 forward = getHorizontalDirection(shot.trainerPos(), shot.pokemonPos(), 1e-4, new Vec3(0, 0, 1));
        double progress = sinceThrow / DynamaxFx.FLIGHT_SECONDS;
        Vec3 lookPos = getRelativePos(shot.trainerPos(), forward, LOOK_AHEAD, 0, LOOK_AHEAD_HEIGHT)
                .add(forward.scale(2.5 * smooth(progress)))
                .add(0, DynamaxFx.FLIGHT_HEIGHT * 0.55 * Math.sin(Math.PI * Math.clamp(progress, 0, 1)), 0);
        return lookAt(shot.behindTrainer(), lookPos, 60);
    }

    public static boolean isPortraitClear(LivingEntity trainer, Vec3 cameraPos, Vec3 lookPos, double fov) {
        return hasClearPortrait(trainer, cameraPos, new Lens(lookAt(cameraPos, lookPos, fov)));
    }

    public static boolean isPortraitOpen(LivingEntity trainer, Vec3 cameraPos) {
        return hasClearPortrait(trainer, cameraPos, null);
    }

    private static boolean hasClearPortrait(LivingEntity trainer, Vec3 cameraPos, @Nullable Lens lens) {
        Vec3 head = trainer.position().add(0, 1.6, 0);
        Vec3 chest = trainer.position().add(0, 1.1, 0);
        if (isBlockNear(cameraPos, CLEARANCE) || !hasLineOfSight(cameraPos, head)) return false;
        for (Entity entity : trainer.level().getEntities(trainer, trainer.getBoundingBox().inflate(24, 8, 24),
                entity -> entity instanceof PokemonEntity || entity instanceof Player || entity instanceof NPCEntity)) {
            if (entity.isInvisible() || entity.isRemoved()) continue;
            AABB box = entity.getBoundingBox();
            if (box.inflate(0.4).contains(cameraPos) || isHiddenBy(cameraPos, head, entity) || isHiddenBy(cameraPos, chest, entity)) {
                return false;
            }
            boolean isInFront = cameraPos.distanceTo(box.getCenter()) < cameraPos.distanceTo(chest);
            if (lens != null && lens.getScreenShare(box) > (isInFront ? 0.12 : 0.75)) return false;
        }
        return true;
    }

    static final class Lens {
        private final View view;
        private final Vec3 forward;
        private final Vec3 right, up;
        private final double halfFovTan;
        private final double aspectRatio;

        Lens(View view) {
            this.view = view;
            forward = Vec3.directionFromRotation(view.pitch, view.yaw);
            Vec3 side = forward.cross(new Vec3(0, 1, 0));
            right = side.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : side.normalize();
            up = right.cross(forward);
            halfFovTan = Math.tan(Math.toRadians(view.fov) * 0.5);
            var window = Minecraft.getInstance().getWindow();
            if (window.getScreenHeight() > 0) aspectRatio = (double) window.getScreenWidth() / window.getScreenHeight();
            else aspectRatio = 16.0 / 9.0;
        }

        // If the camera can see this spot. edgeShare is how far out still counts, 1 is the edge of the screen
        boolean canSee(Vec3 point, double edgeShare) {
            Vec3 offset = point.subtract(view.position);
            double depth = offset.dot(forward);
            double halfHeight = halfFovTan * edgeShare;
            return depth > 0.1 && Math.abs(offset.dot(right)) <= depth * (halfHeight * aspectRatio)
                    && Math.abs(offset.dot(up)) <= depth * halfHeight;
        }

        double getScreenShare(AABB box) {
            double x0 = 9e9;
            double x1 = -9e9;
            double y0 = 9e9;
            double y1 = -9e9;
            for (int i = 0; i < 8; i++) {
                double cornerX = (i & 1) == 0 ? box.minX : box.maxX;
                double cornerY = (i & 2) == 0 ? box.minY : box.maxY;
                double cornerZ = (i & 4) == 0 ? box.minZ : box.maxZ;
                Vec3 offset = new Vec3(cornerX, cornerY, cornerZ).subtract(view.position);
                double depth = offset.dot(forward);
                if (depth < 0.05) continue;
                double x = offset.dot(right) / depth / (halfFovTan * aspectRatio);
                double y = offset.dot(up) / depth / halfFovTan;
                x0 = Math.min(x0, x);
                x1 = Math.max(x1, x);
                y0 = Math.min(y0, y);
                y1 = Math.max(y1, y);
            }
            if (x1 < -1 || x0 > 1 || y1 < -1 || y0 > 1) return 0;
            return Math.max(Math.min(1, y1) - Math.max(-1, y0), Math.min(1, x1) - Math.max(-1, x0)) / 2;
        }
    }

    static boolean isBlockNear(Vec3 centre, double radius) {
        var level = Minecraft.getInstance().level;
        if (level == null) return true;
        AABB box = new AABB(centre, centre).inflate(radius);
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.getMinPosition()), BlockPos.containing(box.getMaxPosition()))) {
            var state = level.getBlockState(pos);
            if (state.isAir() || state.getRenderShape() == RenderShape.INVISIBLE) continue;
            for (AABB shapeBox : state.getCollisionShape(level, pos).toAabbs()) if (shapeBox.move(pos).intersects(box)) return true;
        }
        return false;
    }

    static boolean hasLineOfSight(Vec3 from, Vec3 to) {
        double length = from.distanceTo(to);
        for (double distance = 0.25; distance < length - 0.5; distance += 0.25) {
            if (isBlockNear(from.lerp(to, distance / length), 0)) return false;
        }
        return true;
    }

    static boolean isHiddenBy(Vec3 cameraPos, Vec3 point, Entity entity) {
        return isHiddenBy(cameraPos, point, entity.position(), entity.getBbHeight(), entity.getBbWidth());
    }

    static boolean isHiddenBy(Vec3 cameraPos, Vec3 point, Vec3 pos, double height, double width) {
        Vec3 line = point.subtract(cameraPos);
        double lengthSquared = line.x * line.x + line.z * line.z;
        if (lengthSquared < 1e-6) return false;
        double closestShare = ((pos.x - cameraPos.x) * line.x + (pos.z - cameraPos.z) * line.z) / lengthSquared;
        if (closestShare <= 0 || closestShare >= 1) return false;
        Vec3 closestPoint = cameraPos.add(line.scale(closestShare));
        return Math.hypot(closestPoint.x - pos.x, closestPoint.z - pos.z) < width / 2 + 0.3 && closestPoint.y < pos.y + height + 0.2;
    }

    public static Vec3 moveUntilBlocked(Vec3 from, Vec3 to) {
        var level = Minecraft.getInstance().level;
        double length = from.distanceTo(to);
        if (level == null) return from;
        var hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
        if (hit.getType() == HitResult.Type.MISS) return to;
        if (length < 1e-6) return from;
        return from.lerp(to, Math.max(0, from.distanceTo(hit.getLocation()) - 0.35) / length);
    }

    static View lookAt(Vec3 cameraPos, Vec3 lookPos, double fov) {
        Vec3 direction = lookPos.subtract(cameraPos);
        direction = direction.lengthSqr() < 1e-8 ? new Vec3(0, 0, 1) : direction.normalize();
        return new View(cameraPos, (float) Math.toDegrees(Math.atan2(-direction.x, direction.z)),
                (float) -Math.toDegrees(Math.asin(Math.clamp(direction.y, -1, 1))),
                Math.clamp(fov, CutsceneFov.MIN_FOV, CutsceneFov.MAX_FOV));
    }

    static Vec3 getHorizontalDirection(Vec3 from, Vec3 to, double minLengthSquared, Vec3 fallback) {
        Vec3 direction = to.subtract(from).multiply(1, 0, 1);
        return direction.lengthSqr() < minLengthSquared ? fallback : direction.normalize();
    }

    static Vec3 getFacing(Entity entity) {
        return Vec3.directionFromRotation(0, entity.getYRot()).multiply(1, 0, 1).normalize();
    }

    static Vec3 getSideways(Vec3 forward) { return new Vec3(-forward.z, 0, forward.x); }

    static Vec3 getRelativePos(Vec3 from, Vec3 forward, double ahead, double sideways, double up) {
        return from.add(forward.scale(ahead)).add(getSideways(forward).scale(sideways)).add(0, up, 0);
    }
}
