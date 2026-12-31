package dev.raiddenplus.compat;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.arena.ArenaFx;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.stream.IntStream;

public final class MaxCatchRocks {
    private record Rock(double angle, double distance, double yaw, double tilt, AABB box, double delay, boolean isPlate) {}

    private static final double RISE_FRAMES = 18;
    private static final double MAX_PLAYER_DISTANCE = 48;
    private static final double LAYOUT_BALL_RADIUS = 5.0 / 16 * 0.9375;
    private static final Vector3f DUST_COLOUR = new Vector3f(0x4A / 255f, 0x40 / 255f, 0x4C / 255f);
    private static final int[][] FACE_CORNERS = {{2, 6, 7, 3}, {1, 5, 4, 0}, {1, 3, 7, 5}, {4, 6, 2, 0}, {4, 5, 7, 6}, {0, 2, 3, 1}};
    private static final List<Rock> ROCKS = createRocks();
    private static @Nullable Burst currentBurst;
    private static boolean drawFailed;

    private static List<Rock> createRocks() {
        double[] angles = {48, 86, 122, 158, 194, 230, 266, 302, 336};
        double[] widths = {5, 6, 5, 7, 6, 5, 6, 7, 5};
        double[] lengths = {6, 7, 6, 6, 7, 6, 7, 6, 6};
        List<Rock> rocks = new ArrayList<>();
        for (int i = 0; i < angles.length; i++) {
            AABB plate = new AABB(-widths[i] / 2, -1, -lengths[i] / 2, widths[i] / 2, 1.5, lengths[i] / 2);
            rocks.add(new Rock(angles[i], 0.50 + 0.03 * (i % 3), i * 23 % 30 - 15, -38 - i * 7 % 14, plate, 0.6 * (i % 5), true));
            if (i % 2 == 0) rocks.add(new Rock(angles[i] + 14, 0.82, i * 31 % 90, 10, new AABB(-1.5, -2, -1.5, 1.5, 2, 1.5), 3.6, false));
        }
        return rocks;
    }

    private record Stone(Rock rock, Vec3 foot, Vec3 east, Vec3 up, Vec3 south, List<Vec3> corners, double topHeight) {
        static Stone place(Rock rock, Vec3 ground, Vec3 toCamera, double scale) {
            double angle = Math.toRadians(rock.angle);
            double x = Math.cos(angle) * toCamera.x + Math.sin(angle) * toCamera.z;
            double z = -Math.sin(angle) * toCamera.x + Math.cos(angle) * toCamera.z;
            double tiltCos = Math.cos(Math.toRadians(rock.tilt));
            double tiltSin = Math.sin(Math.toRadians(rock.tilt));
            Vec3 across = new Vec3(z, 0, -x);
            Vec3 along = new Vec3(x * tiltCos, -tiltSin, z * tiltCos);
            double yawCos = Math.cos(Math.toRadians(rock.yaw));
            double yawSin = Math.sin(Math.toRadians(rock.yaw));
            Vec3 east = across.scale(yawCos).add(along.scale(-yawSin));
            Vec3 up = new Vec3(x * tiltSin, tiltCos, z * tiltSin);
            Vec3 south = across.scale(yawSin).add(along.scale(yawCos));
            List<Vec3> corners = IntStream.range(0, 8).mapToObj(k -> getCorner(rock.box, k))
                    .map(pos -> east.scale(pos.x).add(up.scale(pos.y)).add(south.scale(pos.z)).scale(scale / 16)).toList();
            return new Stone(rock, ground.add(x * rock.distance * scale, 0, z * rock.distance * scale), east, up, south, corners,
                    corners.stream().mapToDouble(Vec3::y).max().orElse(0));
        }
    }

    private record Burst(ClientLevel level, Vec3 ball, double floor, double scale, double framesSinceLanding, long startTime,
            List<Stone> stones) {}

    static void update(double frame, int landFrame, Vec3 ball, double floor, Vec3 camera, double ballRadius) {
        Minecraft mc = Minecraft.getInstance();
        if (currentBurst != null || frame < landFrame || mc.level == null) return;
        double scale = Math.max(0.2, ballRadius) / LAYOUT_BALL_RADIUS;
        Vec3 flat = camera.multiply(1, 0, 1);
        Vec3 toCamera = flat.lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : flat.normalize();
        Vec3 ground = new Vec3(ball.x, floor, ball.z);
        playEffects(currentBurst = new Burst(mc.level, ball, floor, scale, frame - landFrame, System.nanoTime(),
                ROCKS.stream().map(rock -> Stone.place(rock, ground, toCamera, scale)).toList()));
    }

    static void tick(Minecraft mc) {
        Burst burst = currentBurst;
        if (burst == null) return;
        if (mc.level != burst.level || mc.player == null
                || Math.hypot(mc.player.getX() - burst.ball.x, mc.player.getZ() - burst.ball.z) > MAX_PLAYER_DISTANCE) {
            clear();
        }
    }

    static void clear() {
        currentBurst = null;
        drawFailed = false;
    }

    private static void playEffects(Burst burst) {
        RandomSource random = burst.level.getRandom();
        BlockState deepslate = Blocks.DEEPSLATE.defaultBlockState();
        BlockState cobbled = Blocks.COBBLED_DEEPSLATE.defaultBlockState();
        for (Stone stone : burst.stones) {
            Vec3 pos = stone.foot;
            double x = pos.x - burst.ball.x, z = pos.z - burst.ball.z;
            double distance = Math.max(1e-3, Math.hypot(x, z));
            x /= distance;
            z /= distance;
            for (int k = 0; k < (stone.rock.isPlate ? 4 : 2); k++) {
                double speed = 0.06 + random.nextDouble() * 0.08;
                burst.level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, k % 2 == 0 ? deepslate : cobbled),
                        pos.x + (random.nextDouble() - 0.5) * 0.2 * burst.scale, burst.floor + 0.08,
                        pos.z + (random.nextDouble() - 0.5) * 0.2 * burst.scale, x * speed, 0.12 + random.nextDouble() * 0.1, z * speed);
            }
            for (int k = 0; k < 2; k++) {
                burst.level.addParticle(new DustParticleOptions(DUST_COLOUR, 1.6f + random.nextFloat() * 1.2f), pos.x + x * 0.15 * k,
                        burst.floor + 0.1, pos.z + z * 0.15 * k, x * 0.03, 0.01, z * 0.03);
            }
        }
        playSound(SoundEvents.DEEPSLATE_BREAK, 0.6f, 1f);
        playSound(SoundEvents.DEEPSLATE_PLACE, 0.7f, 0.8f);
    }

    private static void playSound(SoundEvent event, float pitch, float volume) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(event, pitch, volume));
    }

    static void submit(WorldRenderContext context) {
        Burst burst = currentBurst;
        if (drawFailed || burst == null) return;
        try {
            draw(burst, context.camera().getPosition());
        } catch (RuntimeException e) {
            drawFailed = true;
            RaidDenPlus.LOGGER.warn("Couldn't draw the Max catch rocks, so they're off until the next catch", e);
        }
    }

    private static void draw(Burst burst, Vec3 camera) {
        Minecraft mc = Minecraft.getInstance();
        double time = burst.framesSinceLanding + (System.nanoTime() - burst.startTime) / 1e9 * 60;
        if (mc.level != burst.level || time <= 0) return;

        Function<ResourceLocation, TextureAtlasSprite> atlas = mc.getTextureAtlas(TextureAtlas.LOCATION_BLOCKS);
        TextureAtlasSprite side = atlas.apply(ResourceLocation.withDefaultNamespace("block/deepslate"));
        TextureAtlasSprite top = atlas.apply(ResourceLocation.withDefaultNamespace("block/deepslate_top"));
        TextureAtlasSprite cobbled = atlas.apply(ResourceLocation.withDefaultNamespace("block/cobbled_deepslate"));
        BlockPos pos = BlockPos.containing(burst.ball);
        int lightHere = LevelRenderer.getLightColor(mc.level, pos);
        int lightAbove = LevelRenderer.getLightColor(mc.level, pos.above());
        int light = LightTexture.pack(Math.max(LightTexture.block(lightHere), LightTexture.block(lightAbove)),
                Math.max(LightTexture.sky(lightHere), LightTexture.sky(lightAbove)));
        VertexConsumer consumer = mc.renderBuffers().bufferSource().getBuffer(RenderType.entitySolid(TextureAtlas.LOCATION_BLOCKS));
        for (int i = 0; i < burst.stones.size(); i++) {
            Stone stone = burst.stones.get(i);
            double progress = (time - stone.rock.delay) / RISE_FRAMES;
            if (progress <= 0) continue;
            double remaining = Math.min(1, progress) - 1;
            double height = 1 + remaining * remaining * (2.4 * remaining + 1.4);
            double shake = 0.025 * -remaining * Math.sin(time / 60 * 95 + i * 1.7) * burst.scale;
            double sunkBy = (1 - height) * (stone.topHeight + 0.06 * burst.scale);
            Vec3 footPos = stone.foot.add(stone.east.x * shake, -sunkBy, stone.east.z * shake).subtract(camera);
            TextureAtlasSprite sideSprite = cobbled;
            TextureAtlasSprite topSprite = cobbled;
            if (stone.rock.isPlate) {
                sideSprite = side;
                topSprite = top;
            }
            drawBox(consumer, stone, footPos, light, sideSprite, topSprite, i);
        }
        ArenaFx.markDrawn();
    }

    private static Vec3 getCorner(AABB box, int k) {
        double cornerX = (k & 1) == 0 ? box.minX : box.maxX;
        double cornerY = (k & 2) == 0 ? box.minY : box.maxY;
        double cornerZ = (k & 4) == 0 ? box.minZ : box.maxZ;
        return new Vec3(cornerX, cornerY, cornerZ);
    }

    private static void drawBox(VertexConsumer consumer, Stone stone, Vec3 footPos, int light, TextureAtlasSprite sideSprite,
            TextureAtlasSprite topSprite, int seed) {
        Vec3[] axes = {stone.up, stone.east, stone.south};
        for (int face = 0; face < 6; face++) {
            int[] corners = FACE_CORNERS[face];
            Vec3 normal = axes[face / 2].scale(face % 2 == 0 ? 1 : -1);
            TextureAtlasSprite sprite = face < 2 ? topSprite : sideSprite;
            Vec3 firstCorner = getCorner(stone.rock.box, corners[0]);
            double width = firstCorner.distanceTo(getCorner(stone.rock.box, corners[1]));
            double height = firstCorner.distanceTo(getCorner(stone.rock.box, corners[3]));
            double u0 = Math.floorMod(seed * 5 + face * 3, (int) Math.max(1, 16 - Math.ceil(width)));
            double v0 = Math.floorMod(seed * 7 + face, (int) Math.max(1, 16 - Math.ceil(height)));
            for (int k = 0; k < 4; k++) {
                Vec3 pos = footPos.add(stone.corners.get(corners[k]));
                double u = k == 1 || k == 2 ? u0 + width : u0;
                double v = k >= 2 ? v0 + height : v0;
                consumer.addVertex((float) pos.x, (float) pos.y, (float) pos.z, 0xFFFFFFFF, sprite.getU((float) (Math.min(16, u) / 16)),
                        sprite.getV((float) (Math.min(16, v) / 16)), OverlayTexture.NO_OVERLAY, light, (float) normal.x, (float) normal.y,
                        (float) normal.z);
            }
        }
    }
}
