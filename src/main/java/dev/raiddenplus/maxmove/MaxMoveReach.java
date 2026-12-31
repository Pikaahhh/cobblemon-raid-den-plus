package dev.raiddenplus.maxmove;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.*;

// Hitboxes are nowhere near the size of the real models so this measures what's drawn
public final class MaxMoveReach {
    // Measures how far a model sticks out at each height. Goes off the hitbox first and gets split up by the model's real height after
    private static final int OUTPUT_LAYERS = 8;
    private static final int FINE_LAYERS = 160;
    private static final double HEIGHTS_MEASURED = 10;
    private static final Map<Integer, Reach> REACH_BY_ENTITY = new HashMap<>();

    private static final class Reach {
        final double dirX, dirZ;
        final double hitboxHeight;
        final double[] fineLayers = new double[FINE_LAYERS];
        double top = Double.NEGATIVE_INFINITY;
        double left = Double.POSITIVE_INFINITY, right = Double.NEGATIVE_INFINITY;
        long firstDrawnAt = -1;
        boolean isFinished;

        Reach(double dirX, double dirZ, double hitboxHeight) {
            this.dirX = dirX;
            this.dirZ = dirZ;
            this.hitboxHeight = hitboxHeight;
            Arrays.fill(fineLayers, Double.NaN);
        }

        void measure(double x, double y, double z) {
            int layer = Math.clamp((int) Math.floor(y / (hitboxHeight * HEIGHTS_MEASURED) * FINE_LAYERS), 0, FINE_LAYERS - 1);
            double sideways = -x * dirZ + z * dirX;
            fineLayers[layer] = getFurthest(fineLayers[layer], x * dirX + z * dirZ);
            top = getFurthest(top, y);
            right = getFurthest(right, sideways);
            if (sideways < left) left = sideways;
        }

        double[] getLayers(double modelHeight) {
            double[] layers = new double[OUTPUT_LAYERS];
            Arrays.fill(layers, Double.NaN);
            if (modelHeight > 0) {
                for (int i = 0; i < FINE_LAYERS; i++) {
                    double height = (i + 0.5) / FINE_LAYERS * hitboxHeight * HEIGHTS_MEASURED;
                    int layer = Math.clamp((int) Math.floor(height / modelHeight * OUTPUT_LAYERS), 0, OUTPUT_LAYERS - 1);
                    layers[layer] = getFurthest(layers[layer], fineLayers[i]);
                }
            }
            return layers;
        }

        private static double getFurthest(double a, double b) {
            if (Double.isNaN(a) || b > a) return b;
            return a;
        }
    }

    private MaxMoveReach() {}

    public static void startMeasuring(Entity entity, double dx, double dz, double hitboxHeight) {
        double length = Math.sqrt(dx * dx + dz * dz);
        if (length >= 1e-6) REACH_BY_ENTITY.put(entity.getId(), new Reach(dx / length, dz / length, Math.max(0.3, hitboxHeight)));
    }

    static void forget(int entityId) { REACH_BY_ENTITY.remove(entityId); }
    static void clear() { REACH_BY_ENTITY.clear(); }

    private static @Nullable Reach getMeasured(int entityId) {
        Reach reach = REACH_BY_ENTITY.get(entityId);
        if (reach == null || reach.firstDrawnAt < 0) return null;
        return reach;
    }

    static @Nullable double[] getReach(int entityId, double modelHeight) {
        Reach reach = getMeasured(entityId);
        if (reach == null) return null;
        return reach.getLayers(modelHeight);
    }

    public static double getTop(int entityId) {
        Reach reach = getMeasured(entityId);
        if (reach == null) return 0;
        return reach.top;
    }

    static double[] getMiddle(int entityId, double x, double z) {
        Reach reach = getMeasured(entityId);
        double across;
        if (reach == null || reach.right < reach.left) across = 0;
        else across = (reach.left + reach.right) / 2;
        if (across == 0) return new double[]{x, z};
        return new double[]{x - reach.dirZ * across, z + reach.dirX * across};
    }

    public static VertexConsumer wrap(Entity entity, PoseStack pose, VertexConsumer original) {
        Reach reach = REACH_BY_ENTITY.get(entity.getId());
        if (reach == null || reach.isFinished) return original;
        long now = System.nanoTime();
        if (reach.firstDrawnAt < 0) reach.firstDrawnAt = now;
        reach.isFinished = (now - reach.firstDrawnAt) / 1e9 > 0.25;
        if (reach.isFinished) return original;
        Minecraft mc = Minecraft.getInstance();
        Vec3 feet = entity.getPosition(mc.getTimer().getGameTimeDeltaPartialTick(false))
                .subtract(mc.gameRenderer.getMainCamera().getPosition());
        Vector3f modelPos = pose.last().pose().getTranslation(new Vector3f());
        // Some models get drawn from the camera and others from their own feet. We need to know which to measure it right
        boolean fromCamera = modelPos.distanceSquared((float) feet.x, (float) feet.y, (float) feet.z) < modelPos.lengthSquared();
        return new MeasuringConsumer(original, reach, fromCamera ? feet.reverse().toVector3f() : new Vector3f());
    }

    private record MeasuringConsumer(VertexConsumer original, Reach reach, Vector3f offset) implements VertexConsumer {
        private void measure(float x, float y, float z) {
            reach.measure(x + offset.x, y + offset.y, z + offset.z);
        }

        @Override
        public void addVertex(float x, float y, float z, int color, float u, float v, int overlay, int light, float nx, float ny,
                float nz) {
            measure(x, y, z);
            original.addVertex(x, y, z, color, u, v, overlay, light, nx, ny, nz);
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            measure(x, y, z);
            return keepMeasuring(original.addVertex(x, y, z));
        }

        // Every call has to return this and not the original or the measuring would stop
        private VertexConsumer keepMeasuring(VertexConsumer ignored) { return this; }

        @Override public VertexConsumer setColor(int r, int g, int b, int a) {
            return keepMeasuring(original.setColor(r, g, b, a));
        }

        @Override public VertexConsumer setColor(int argb) { return keepMeasuring(original.setColor(argb)); }
        @Override public VertexConsumer setUv(float u, float v) {
            return keepMeasuring(original.setUv(u, v));
        }

        @Override public VertexConsumer setUv1(int u, int v) { return keepMeasuring(original.setUv1(u, v)); }
        @Override public VertexConsumer setUv2(int u, int v) { return keepMeasuring(original.setUv2(u, v)); }
        @Override public VertexConsumer setNormal(float x, float y, float z) {
            return keepMeasuring(original.setNormal(x, y, z));
        }
    }
}
