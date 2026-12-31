package dev.raiddenplus.compat;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.RaidRender.Blend;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.Util;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import java.util.Random;
import java.util.function.Consumer;

import static dev.raiddenplus.compat.SvDenRenderer.drawBillboard;
import static dev.raiddenplus.compat.SvDenRenderer.addVertex;

public final class MaxDenRenderer {
    // The max_den shader uses the green in the colour to tell which part of the den it is
    private static final int GROUND = 1;
    private static final int SKY = 2;
    private static final int MIST = 3;
    private static final int STORM = 5;
    private static final int STORM_CLOUD = 6;
    private static final int FLOOR = 7;
    private static final int CIRCLE_SIDES = 64;
    private static final int CLOUD_BANDS = 8;
    private static final float EDGE_RADIUS = 200;
    private static final float FLOOR_RADIUS = 116;
    private static final float[][] MIST_LAYERS = {{0.35f, 0.5f}, {0.9f, 0.42f}, {1.6f, 0.34f}, {2.4f, 0.26f}};

    private record Cloud(float height, float radius, float droop, float turnsPerMinute, float shade) {}

    private static final Cloud[] CLOUDS = {new Cloud(52, 110, 10, 0.25f, 0.55f), new Cloud(45, 92, 9, -0.4f, 0.7f),
            new Cloud(39, 74, 8, 0.6f, 0.85f), new Cloud(34, 56, 6, -0.9f, 1f)};
    private static final int[][] CUBE_FACES = {{0, 4, 5, 1}, {2, 6, 7, 3}, {0, 1, 3, 2}, {4, 5, 7, 6}, {0, 4, 6, 2}, {1, 5, 7, 3}};
    private static final int[] CUBE_FACE_SHADES = {150, 255, 205, 205, 180, 180};
    private static final double[][] FOG_COLOURS = {{0.45, 0.30, 0.60}, {0.80, 0.40, 0.64}, {0.28, 0.24, 0.56}, {0.80, 0.34, 0.40}};
    private static final double[] STORM_FOG_COLOUR = {0.66, 0.16, 0.30};
    private static final float[] SIN = new float[CIRCLE_SIDES + 1];
    private static final float[] COS = new float[CIRCLE_SIDES + 1];
    private static final float[] SPARK_SEEDS = new float[160];
    private static final double[] CLOUD_SIN = new double[CIRCLE_SIDES + 1];
    private static final double[] CLOUD_COS = new double[CIRCLE_SIDES + 1];
    private static final BakedMesh SKY_MESH = new BakedMesh(true);
    private static final BakedMesh GROUND_MESH = new BakedMesh(true);
    private static final BakedMesh FLOOR_MESH = new BakedMesh(true);
    private static final BakedMesh MIST_MESH = new BakedMesh(true);

    private static int bakedStorm = -1;
    private static double cloudTurn;
    private static long lastFrameTime;

    static {
        for (int i = 0; i <= CIRCLE_SIDES; i++) {
            SIN[i] = (float) Math.sin(2 * Math.PI * i / CIRCLE_SIDES);
            COS[i] = (float) Math.cos(2 * Math.PI * i / CIRCLE_SIDES);
        }
        Random random = new Random(20261211L);
        for (int i = 0; i < SPARK_SEEDS.length; i++) SPARK_SEEDS[i] = random.nextFloat();
    }

    private static RenderType createDenType(String name, boolean isBlended, String texture) {
        return RaidRender.getMaxDenType(name, denTexture(texture), isBlended ? Blend.TRANSLUCENT : Blend.NONE, !isBlended);
    }

    static RenderType createEffectType(String name, boolean isBlended, String texture) {
        return RaidRender.getTexColorType(name, denTexture(texture), isBlended ? Blend.TRANSLUCENT : Blend.ADDITIVE, false);
    }

    private static ResourceLocation denTexture(String texture) {
        return RaidDenPlus.id("textures/sv_den/" + texture + ".png");
    }

    static void submit(WorldRenderContext context, double x, double y, double z) {
        Camera camera = context.camera();
        float offsetX = (float) (x - camera.getPosition().x);
        float offsetY = (float) (y - camera.getPosition().y);
        float offsetZ = (float) (z - camera.getPosition().z);
        float time = (Util.getMillis() % 3_600_000L) / 1000f;
        float storm = SvRaidHudClient.getStormStrength();
        long now = System.nanoTime();
        cloudTurn += (lastFrameTime == 0 ? 0 : Math.min(0.25, (now - lastFrameTime) / 1e9)) * (1 + 2.2 * storm);
        lastFrameTime = now;
        int stormLevel = Math.round(storm * 255);
        boolean stormChanged = stormLevel != bakedStorm;
        bakedStorm = stormLevel;
        rebuildIfNeeded(SKY_MESH, stormChanged, consumer -> drawSky(consumer, packColour(255, SKY, stormLevel)));
        RaidRender.submit(-4, createDenType("max_den_sky", false, "white"), SKY_MESH, offsetX, offsetY, offsetZ);
        rebuildIfNeeded(GROUND_MESH, stormChanged,
                consumer -> drawRing(consumer, FLOOR_RADIUS - 1, EDGE_RADIUS - 2, 0.004f, packColour(255, GROUND, stormLevel)));
        RaidRender.submit(-4, createDenType("max_den_ground", false, "max_floor"), GROUND_MESH, offsetX, offsetY, offsetZ);
        RaidRender.submit(-4, createDenType("max_den_storm", false, "white"),
                consumer -> drawBolts(consumer, time, storm, offsetX, offsetY, offsetZ));
        RaidRender.submit(-3, createDenType("max_den_storm_cloud", true, "max_storm_cloud"), consumer -> {
            for (int cloudIndex = 0; cloudIndex < CLOUDS.length; cloudIndex++) {
                drawCloud(consumer, cloudIndex, offsetX, offsetY, offsetZ, stormLevel);
            }
        });

        rebuildIfNeeded(FLOOR_MESH, stormChanged,
                consumer -> drawRing(consumer, 0, FLOOR_RADIUS - 0.5f, 0.008f, packColour(255, FLOOR, stormLevel)));
        RaidRender.submit(-3, createDenType("max_den_floor", true, "white"), FLOOR_MESH, offsetX, offsetY, offsetZ);
        rebuildIfNeeded(MIST_MESH, stormChanged, consumer -> {
            for (float[] mist : MIST_LAYERS) drawRing(consumer, 10, 118, mist[0], packColour(Math.round(mist[1] * 255), MIST, stormLevel));
        });
        RaidRender.submit(-2, createDenType("max_den_mist", true, "white"), MIST_MESH, offsetX, offsetY, offsetZ);
        Vector3f up = new Vector3f(camera.getUpVector());
        Vector3f right = new Vector3f(camera.getLookVector()).cross(up).normalize();
        RaidRender.submit(6, createEffectType("max_den_sparks", false, "white"),
                consumer -> drawSparks(consumer, time, right, up, offsetX, offsetY, offsetZ));
    }

    private static void rebuildIfNeeded(BakedMesh mesh, boolean stormChanged, Consumer<VertexConsumer> geometry) {
        if (stormChanged || mesh.isEmpty()) mesh.rebuild(geometry);
    }

    private static int packColour(int shade, int denPart, int storm) {
        return 0xFF000000 | Math.max(0, Math.min(255, shade)) << 16 | denPart << 8 | storm;
    }

    private static void drawSky(VertexConsumer consumer, int colour) {
        for (int i = 0; i < CIRCLE_SIDES; i++) {
            float x0 = SIN[i] * EDGE_RADIUS, z0 = COS[i] * EDGE_RADIUS;
            float x1 = SIN[i + 1] * EDGE_RADIUS, z1 = COS[i + 1] * EDGE_RADIUS;
            addVertex(consumer, x0, -20, z0, 0, 0, colour);
            addVertex(consumer, x1, -20, z1, 0, 0, colour);
            addVertex(consumer, x1, 190, z1, 0, 0, colour);
            addVertex(consumer, x0, 190, z0, 0, 0, colour);
            addVertex(consumer, x0, 190, z0, 0, 0, colour);
            addVertex(consumer, x1, 190, z1, 0, 0, colour);
            addVertex(consumer, 0, 200, 0, 0, 0, colour);
            addVertex(consumer, 0, 200, 0, 0, 0, colour);
        }
    }

    private static void drawRing(VertexConsumer consumer, float inner, float outer, float y, int colour) {
        for (int i = 0; i < CIRCLE_SIDES; i++) {
            addRingVertex(consumer, i, inner, y, colour);
            addRingVertex(consumer, i, outer, y, colour);
            addRingVertex(consumer, i + 1, outer, y, colour);
            addRingVertex(consumer, i + 1, inner, y, colour);
        }
    }

    private static void addRingVertex(VertexConsumer consumer, int i, float radius, float y, int colour) {
        addVertex(consumer, SIN[i] * radius, y, COS[i] * radius, SIN[i] * radius / 4, COS[i] * radius / 4, colour);
    }

    private static void drawBolts(VertexConsumer consumer, float time, float storm, float offsetX, float offsetY, float offsetZ) {
        for (int bolt = 0; bolt < 3; bolt++) {
            float interval = 4.6f - 2.6f * storm + bolt * 1.7f;
            float boltTime = time + bolt * 3.1f;
            float flashTime = boltTime % interval;
            if (flashTime > 0.28f || flashTime > 0.1f && flashTime < 0.16f) continue;
            Random random = new Random((long) (boltTime / interval) * 31 + bolt);
            double angle = random.nextDouble() * 2 * Math.PI;
            double distance = 13 + random.nextDouble() * 16;
            float x = (float) Math.sin(angle) * (float) distance;
            float z = (float) Math.cos(angle) * (float) distance;
            float y = 31;
            for (int segment = 0; segment < 16 + random.nextInt(7); segment++) {
                float segmentHeight = 0.75f + random.nextInt(3) * 0.5f;
                for (int side = 0; side < 6; side++) {
                    for (int corner : CUBE_FACES[side]) {
                        float cornerX = (corner & 4) == 0 ? -0.2f : 0.2f;
                        float cornerY = (corner & 2) == 0 ? 0 : segmentHeight;
                        float cornerZ = (corner & 1) == 0 ? -0.2f : 0.2f;
                        addVertex(consumer, x + offsetX + cornerX, y - segmentHeight + offsetY + cornerY, z + offsetZ + cornerZ, 11.5f / 12,
                                0, packColour(CUBE_FACE_SHADES[side], STORM, 0));
                    }
                }
                y -= segmentHeight;
                x += (random.nextInt(3) - 1) * 0.4f;
                z += (random.nextInt(3) - 1) * 0.4f;
            }
        }
    }

    private static void drawCloud(VertexConsumer consumer, int cloudIndex, float offsetX, float offsetY, float offsetZ, int stormLevel) {
        Cloud cloud = CLOUDS[cloudIndex];
        int colour = packColour(Math.round(cloud.shade * 255), STORM_CLOUD, stormLevel) & 0x00FFFFFF | Math.min(255, 64 * cloudIndex) << 24;
        float turn = (float) (cloudTurn * cloud.turnsPerMinute / 60 * 2 * Math.PI + cloudIndex * 2.1);
        for (int i = 0; i <= CIRCLE_SIDES; i++) {
            double angle = (float) (2 * Math.PI * i / CIRCLE_SIDES) + turn;
            CLOUD_SIN[i] = Math.sin(angle);
            CLOUD_COS[i] = Math.cos(angle);
        }

        for (int band = 0; band < CLOUD_BANDS; band++) {
            float inner = cloud.radius * band / CLOUD_BANDS;
            float outer = cloud.radius * (band + 1) / CLOUD_BANDS;
            for (int i = 0; i < CIRCLE_SIDES; i++) {
                addCloudVertex(consumer, cloudIndex, inner, i, offsetX, offsetY, offsetZ, colour);
                addCloudVertex(consumer, cloudIndex, outer, i, offsetX, offsetY, offsetZ, colour);
                addCloudVertex(consumer, cloudIndex, outer, i + 1, offsetX, offsetY, offsetZ, colour);
                addCloudVertex(consumer, cloudIndex, inner, i + 1, offsetX, offsetY, offsetZ, colour);
            }
        }
    }

    private static void addCloudVertex(VertexConsumer consumer, int cloudIndex, float radius, int i, float offsetX, float offsetY,
            float offsetZ, int colour) {
        Cloud cloud = CLOUDS[cloudIndex];
        float radiusPart = radius / cloud.radius;
        float u = (float) (3.0 * i / CIRCLE_SIDES + radiusPart * 0.8 + cloudIndex * 0.37);
        addVertex(consumer, (float) (CLOUD_SIN[i] * radius) + offsetX, cloud.height - cloud.droop * radiusPart * radiusPart + offsetY,
                (float) (CLOUD_COS[i] * radius) + offsetZ, u, radiusPart * 1.6f + cloudIndex * 0.21f, colour);
    }

    private static void drawSparks(VertexConsumer consumer, float time, Vector3f right, Vector3f up, float offsetX, float offsetY,
            float offsetZ) {
        for (int i = 0; i < SPARK_SEEDS.length; i += 4) {
            float height = (time * (0.5f + 1.1f * SPARK_SEEDS[i + 2]) + SPARK_SEEDS[i + 3] * 14) % 14;
            double angle = SPARK_SEEDS[i] * 2 * Math.PI + time * 0.1;
            float distance = 2 + (float) Math.sqrt(SPARK_SEEDS[i + 1]) * 14;
            float fade = Math.min(1, height / 1.5f) * Math.min(1, (14 - height) / 5);
            float x = (float) Math.cos(angle) * distance + offsetX;
            float y = height + offsetY;
            float z = (float) Math.sin(angle) * distance + offsetZ;
            if (x * x + y * y + z * z < 90) continue;
            float radius = SPARK_SEEDS[i + 3] > 0.7f ? 0.09f : 0.05f;
            int rgb = i % 16 == 0 ? 0xFFA0D0 : 0xFF2E6E;
            drawBillboard(consumer, x, y, z, right, up, radius, glowColour(rgb, 0.8f * fade));
        }
    }

    private static int glowColour(int rgb, float brightness) {
        float steppedBrightness = Math.max(0, Math.min(1, Math.round(brightness * 16) / 16f));
        return 0xFF000000
                | Math.round((rgb >> 16 & 255) * steppedBrightness) << 16
                | Math.round((rgb >> 8 & 255) * steppedBrightness) << 8
                | Math.round((rgb & 255) * steppedBrightness);
    }

    public static float[] getFogColour(Camera camera) {
        Minecraft mc = Minecraft.getInstance();
        Vector3fc direction = camera.getLookVector();
        double dayAngle = 0;
        if (mc.level != null) {
            dayAngle = (mc.level.getGameTime() % 24000 + mc.getTimer().getGameTimeDeltaPartialTick(false)) / 24000 * 2 * Math.PI;
        }
        double angle = Math.atan2(direction.x(), direction.z());
        double firstWave = 0.5 + 0.5 * Math.sin(angle + dayAngle * 9 + 0.6);
        double secondWave = 0.5 + 0.5 * Math.sin(2 * angle - dayAngle * 14 + 2.1);
        double thirdWave = 0.5 + 0.5 * Math.sin(3 * angle + dayAngle * 6);
        float storm = SvRaidHudClient.getStormStrength() * 0.4f;
        float[] colour = new float[3];
        for (int i = 0; i < 3; i++) {
            double calm = mix(mix(FOG_COLOURS[0][i], FOG_COLOURS[1][i], firstWave), mix(FOG_COLOURS[2][i], FOG_COLOURS[3][i], thirdWave),
                    secondWave * 0.75);
            colour[i] = (float) mix(calm, STORM_FOG_COLOUR[i], storm);
        }
        return colour;
    }

    private static double mix(double a, double b, double amount) { return a + (b - a) * amount; }

    static int tintPink(int argb) {
        int r = argb >> 16 & 255, g = argb >> 8 & 255, b = argb & 255;
        int brightest = Math.max(r, Math.max(g, b));
        if (brightest == 0) return argb;
        float paleness = Math.max(0, (Math.min(r, Math.min(g, b)) / (float) brightest - 0.5f) * 2);
        float brightness = brightest / 255f;
        return argb & 0xFF000000 | Math.round(255 * brightness) << 16 | Math.round((50 + 150 * paleness) * brightness) << 8
                | Math.round((110 + 110 * paleness) * brightness);
    }
}
