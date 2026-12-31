package dev.raiddenplus.compat;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.google.gson.Gson;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jetbrains.annotations.Nullable;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.*;

// Sword's own 39 camera moves
final class MaxWaitCams {
    private static final double SCALE = MaxRaidOpening.DISTANCE_SCALE;
    private static final double RISE = MaxRaidOpening.HEIGHT_SCALE;
    private static final double SWORD_BOSS_HEIGHT = 13.3 * RISE;
    private static final double FPS = 60;
    private static final double MIN_CAMERA_HEIGHT = 1.0;
    private static final double OWN_POKEMON_GAP = 1.5;
    private static final double MIN_BOSS_DISTANCE = 1.1;
    private static final double MAX_CAMERA_HEIGHT = 30;
    private static final double GIANT_HEIGHT = 3;
    private static final double CLEAR_BLOCKS_AHEAD = 6;
    private static final double MAX_UP_ANGLE = Math.toRadians(14);
    private static final long CLEAR_CHECK_NANOS = 500_000_000L;

    private record Cams(int step, List<Cam> cameras) {}

    private record Cam(int frames, double[][] rows) {}

    private static @Nullable Cams loadedCameras;
    private static final List<Cam> UPCOMING = new ArrayList<>();
    private static @Nullable Cam currentCamera;
    private static long startedAt;
    private static long clearedAt;
    private static double pickedForHeight;
    private static double bossScale = 1;
    private static double lens = -1;

    private static Cams getCameras() {
        if (loadedCameras != null) return loadedCameras;

        try (BufferedReader reader = Minecraft.getInstance().getResourceManager()
                .openAsReader(RaidDenPlus.id("max_raid/wait_cameras.json"))) {
            loadedCameras = new Gson().fromJson(reader, Cams.class);
            for (Cam camera : loadedCameras.cameras) {
                double lastLens = 50;
                for (double[] row : camera.rows) {
                    // A few rows have no lens of their own and keep the one before
                    if (row[7] < 5) row[7] = lastLens;
                    lastLens = row[7];
                }
            }
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.error("Couldn't read the Max raid battle cameras", e);
            loadedCameras = new Cams(1, List.of());
        }
        return loadedCameras;
    }

    static double getLens() {
        if (currentCamera == null) return -1;
        return lens;
    }

    static void reset() {
        currentCamera = null;
        lens = -1;
    }

    static @Nullable Vec3[] getView(Minecraft mc, Vec3 bossPos, Vec3 forward, @Nullable PokemonEntity bossEntity,
            PokemonEntity ownPokemon) {
        if (getCameras().cameras.isEmpty() || mc.level == null || mc.player == null) return null;

        long now = System.nanoTime();
        boolean cut = currentCamera == null || (now - startedAt) / 1e9 * FPS >= currentCamera.frames - 1
                || Math.abs(ownPokemon.getBbHeight() - pickedForHeight) > 0.2 * Math.max(1, pickedForHeight);
        if (cut) {
            RaidClearView.showEveryone();
            bossScale = bossEntity == null ? 1 : Math.max(1, getBossHeight(bossEntity) / SWORD_BOSS_HEIGHT);
            currentCamera = pickCamera(mc, bossPos, forward, bossEntity, ownPokemon);
            pickedForHeight = ownPokemon.getBbHeight();
            startedAt = now;
        }

        Cam camera = currentCamera;
        if (camera == null) {
            lens = -1;
            return null;
        }
        double frame = Math.min(camera.frames - 1, (now - startedAt) / 1e9 * FPS);
        double[] currentRow = interpolateRow(camera, frame);
        lens = currentRow[7];
        List<RaidClearView.Spot> path = new ArrayList<>();
        if (cut || now - clearedAt > CLEAR_CHECK_NANOS) {
            clearedAt = now;
            for (int i = (int) (frame / loadedCameras.step); i < camera.rows.length; i++) {
                double[] row = camera.rows[i];
                path.add(new RaidClearView.Spot(toWorldPos(bossPos, forward, row), limitUpAngle(toWorldDirection(forward, row)),
                        row[7], false));
            }
        }

        RaidClearView.hideBlockers(mc, path, true, bossPos, getBossHeight(bossEntity), bossEntity, ownPokemon);
        Vec3 eye = toWorldPos(bossPos, forward, currentRow);
        return new Vec3[]{eye, eye.add(limitUpAngle(toWorldDirection(forward, currentRow)).scale(10)), new Vec3(currentRow[6], 0, 0)};
    }

    private static Vec3 limitUpAngle(Vec3 direction) {
        double horizontal = Math.sqrt(direction.x * direction.x + direction.z * direction.z);
        if (horizontal < 1e-6 || direction.y <= horizontal * Math.tan(MAX_UP_ANGLE)) return direction;
        return new Vec3(direction.x, horizontal * Math.tan(MAX_UP_ANGLE), direction.z).normalize();
    }

    private static Vec3 getSideways(Vec3 forward) { return new Vec3(forward.z, 0, -forward.x); }

    private static Vec3 toWorldPos(Vec3 bossPos, Vec3 forward, double[] row) {
        Vec3 cameraPos = bossPos.add(getSideways(forward).scale(row[0] * SCALE * bossScale))
                .add(forward.scale(-row[2] * SCALE * bossScale));
        return new Vec3(cameraPos.x, Math.max(bossPos.y + MIN_CAMERA_HEIGHT, bossPos.y + row[1] * RISE * bossScale), cameraPos.z);
    }

    private static Vec3 toWorldDirection(Vec3 forward, double[] row) {
        Vec3 direction = getSideways(forward).scale(row[3] * SCALE).add(forward.scale(-row[5] * SCALE)).add(0, row[4] * RISE, 0);
        return direction.lengthSqr() < 1e-8 ? forward : direction.normalize();
    }

    private static double getBossHeight(@Nullable PokemonEntity bossEntity) {
        if (bossEntity == null) return 10;
        return Math.max(2, RaidCamClient.getHeight(bossEntity));
    }

    private static double[] interpolateRow(Cam camera, double frame) {
        double rowIndex = Math.min(camera.rows.length - 1, frame / loadedCameras.step);
        int i = Math.min((int) rowIndex, camera.rows.length - 2);
        double[] blended = new double[8];
        for (int column = 0; column < 8; column++) {
            blended[column] = camera.rows[i][column] + (camera.rows[i + 1][column] - camera.rows[i][column]) * (rowIndex - i);
        }
        return blended;
    }

    private static @Nullable Cam pickCamera(Minecraft mc, Vec3 bossPos, Vec3 forward, @Nullable PokemonEntity bossEntity,
            PokemonEntity ownPokemon) {
        for (int attempt = 0; attempt < loadedCameras.cameras.size(); attempt++) {
            if (UPCOMING.isEmpty()) {
                UPCOMING.addAll(loadedCameras.cameras);
                Collections.shuffle(UPCOMING);
            }
            Cam camera = UPCOMING.removeFirst();
            if (isUsable(mc, camera, bossPos, forward, bossEntity, ownPokemon)) return camera;
        }
        return null;
    }

    private static boolean isBlocked(Minecraft mc, Vec3 from, Vec3 to) {
        return mc.level.clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty()))
                .getType() != HitResult.Type.MISS;
    }

    // Sword's den is a different shape and some of its cameras would end up inside walls or Pokemon
    private static boolean isUsable(Minecraft mc, Cam camera, Vec3 bossPos, Vec3 forward, @Nullable PokemonEntity bossEntity,
            PokemonEntity ownPokemon) {
        double ownHeight = Math.max(ownPokemon.getBbHeight(), RaidCamClient.getHeight(ownPokemon));
        double ownHalfWidth = Math.max(ownPokemon.getBbWidth(), SvRaidIntroClient.getDrawnWidth(ownPokemon)) * 0.5;
        AABB ownBox = new AABB(ownPokemon.getX() - ownHalfWidth, ownPokemon.getY(), ownPokemon.getZ() - ownHalfWidth,
                ownPokemon.getX() + ownHalfWidth, ownPokemon.getY() + ownHeight, ownPokemon.getZ() + ownHalfWidth);
        double bossRadius = 3;
        if (bossEntity != null) {
            bossRadius = Math.max(3, Math.max(bossEntity.getBbWidth(), SvRaidIntroClient.getDrawnWidth(bossEntity)) * 0.6 + 2);
        }
        double bossHeight = getBossHeight(bossEntity);
        Vec3 bossMiddle = bossPos.add(0, bossHeight * 0.5, 0);
        for (double[] row : camera.rows) {
            Vec3 eye = toWorldPos(bossPos, forward, row);
            Vec3 direction = toWorldDirection(forward, row);
            BlockPos block = BlockPos.containing(eye);
            if (ownBox.inflate(OWN_POKEMON_GAP).contains(eye) || eye.y > bossPos.y + MAX_CAMERA_HEIGHT) return false;
            if (eye.distanceTo(bossMiddle) < MIN_BOSS_DISTANCE * bossHeight) return false;
            if (Math.hypot(eye.x - bossPos.x, eye.z - bossPos.z) < bossRadius && eye.y < bossPos.y + bossHeight) return false;
            if (!mc.level.getBlockState(block).getCollisionShape(mc.level, block).isEmpty()) return false;
            if (isBlocked(mc, eye, bossMiddle) || isBlocked(mc, eye, bossPos.add(0, bossHeight * 0.85, 0))) return false;
            if (isBlocked(mc, eye, ownPokemon.position().add(0, ownPokemon.getBbHeight() * 0.5, 0))) return false;
            if (isBlocked(mc, eye, eye.add(direction.scale(CLEAR_BLOCKS_AHEAD)))) return false;
            if (ownHeight >= GIANT_HEIGHT && ownBox.deflate(0.2).clip(eye, bossMiddle).isPresent()) return false;
            Vec3 toPlayer = mc.player.position().add(0, 1, 0).subtract(eye);
            if (toPlayer.length() < 40 && toPlayer.normalize().dot(direction) > Math.cos(Math.toRadians(row[7]) / 2 * 1.9)) return false;
        }

        double[] middleRow = camera.rows[camera.rows.length / 2];
        Vec3 toBoss = bossMiddle.subtract(toWorldPos(bossPos, forward, middleRow)).normalize();
        return toBoss.dot(toWorldDirection(forward, middleRow)) >= Math.cos(Math.toRadians(middleRow[7]) * 0.9);
    }
}
