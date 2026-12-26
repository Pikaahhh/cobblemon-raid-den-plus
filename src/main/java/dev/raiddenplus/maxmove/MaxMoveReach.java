package dev.raiddenplus.maxmove;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Measures how far a Max Move's user and targets reach out in the direction they face, from their models as drawn. */
public final class MaxMoveReach {
    static final int BANDS = 8;
    static final double SETTLE = 0.25;
    static final int FINE = 160;
    static final double RANGE = 10;

    private static final class Reach {
        final double dx, dz, h, half;
        final String name;
        final double[] fine = new double[FINE];
        double top = Double.NEGATIVE_INFINITY;
        double left = Double.POSITIVE_INFINITY;
        double right = Double.NEGATIVE_INFINITY;
        long first = -1;
        boolean held;

        Reach(double dx, double dz, double h, double half, String name) {
            this.dx = dx;
            this.dz = dz;
            this.h = h;
            this.half = half;
            this.name = name;
            Arrays.fill(fine, Double.NaN);
        }

        double[] bands(double tall) {
            double[] out = new double[BANDS];
            Arrays.fill(out, Double.NaN);
            if (!(tall > 0)) return out;
            for (int i = 0; i < FINE; i++) {
                if (Double.isNaN(fine[i])) continue;
                double y = (i + 0.5) / FINE * h * RANGE;
                int b = Math.max(0, Math.min(BANDS - 1, (int) Math.floor(y / tall * BANDS)));
                if (Double.isNaN(out[b]) || fine[i] > out[b]) out[b] = fine[i];
            }
            return out;
        }
    }

    private static final Map<Integer, Reach> REACH = new HashMap<>();

    static void watch(Entity e, double dx, double dz, double h, double half) {
        double n = Math.sqrt(dx * dx + dz * dz);
        if (n < 1e-6) return;
        REACH.put(e.getId(), new Reach(dx / n, dz / n, Math.max(0.3, h), half, e.getName().getString()));
    }

    static void forget(int entity) {
        REACH.remove(entity);
    }

    static void clear() {
        REACH.clear();
    }

    static @Nullable double[] of(int entity, double tall) {
        Reach r = REACH.get(entity);
        return r == null || r.first < 0 ? null : r.bands(tall);
    }

    static double top(int entity) {
        Reach r = REACH.get(entity);
        return r == null || r.first < 0 || !(r.top > 0) ? Double.NaN : r.top;
    }

    static double[] middle(int entity, double x, double z) {
        Reach r = REACH.get(entity);
        if (r == null || r.first < 0 || r.right < r.left) return new double[]{x, z};
        double across = (r.left + r.right) / 2;
        return new double[]{x - r.dz * across, z + r.dx * across};
    }

    public static VertexConsumer wrap(Entity entity, PoseStack pose, VertexConsumer base) {
        if (REACH.isEmpty()) return base;
        Reach r = REACH.get(entity.getId());
        if (r == null || r.held) return base;
        long now = System.nanoTime();
        if (r.first < 0) {
            r.first = now;
        } else if ((now - r.first) / 1e9 > SETTLE) {
            r.held = true;
            RaidDenPlus.LOGGER.debug(
                    "Measured front of {} by height band: {} (box half width {}); drawn {} tall (box {}), middle {} across", r.name,
                    Arrays.stream(r.bands(r.top)).mapToObj(b -> Double.isNaN(b) ? "-" : String.format(Locale.ROOT, "%.2f", b)).toList(),
                    String.format(Locale.ROOT, "%.2f", r.half), String.format(Locale.ROOT, "%.2f", r.top),
                    String.format(Locale.ROOT, "%.2f", r.h), String.format(Locale.ROOT, "%.2f", (r.left + r.right) / 2));
            return base;
        }
        Minecraft mc = Minecraft.getInstance();
        Vec3 feet = entity.getPosition(mc.getTimer().getGameTimeDeltaPartialTick(false))
                .subtract(mc.gameRenderer.getMainCamera().getPosition());
        Vector3f o = pose.last().pose().getTranslation(new Vector3f());
        boolean cameraRoot = o.distanceSquared((float) feet.x, (float) feet.y, (float) feet.z) < o.lengthSquared();
        return new Measure(base, r, cameraRoot ? (float) -feet.x : 0, cameraRoot ? (float) -feet.y : 0, cameraRoot ? (float) -feet.z : 0);
    }

    private static final class Measure implements VertexConsumer {
        private final VertexConsumer base;
        private final Reach r;
        private final float ox, oy, oz;

        Measure(VertexConsumer base, Reach r, float ox, float oy, float oz) {
            this.base = base;
            this.r = r;
            this.ox = ox;
            this.oy = oy;
            this.oz = oz;
        }

        private void see(float x, float y, float z) {
            double px = x + ox;
            double py = y + oy;
            double pz = z + oz;
            int step = (int) Math.floor(py / (r.h * RANGE) * FINE);
            step = Math.max(0, Math.min(FINE - 1, step));
            double d = px * r.dx + pz * r.dz;
            double across = -px * r.dz + pz * r.dx;
            if (Double.isNaN(r.fine[step]) || d > r.fine[step]) r.fine[step] = d;
            if (py > r.top) r.top = py;
            if (across < r.left) r.left = across;
            if (across > r.right) r.right = across;
        }

        @Override
        public void addVertex(float x, float y, float z, int color, float u, float v, int overlay, int light, float nx, float ny,
                float nz) {
            see(x, y, z);
            base.addVertex(x, y, z, color, u, v, overlay, light, nx, ny, nz);
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            see(x, y, z);
            base.addVertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            base.setColor(red, green, blue, alpha);
            return this;
        }

        @Override
        public VertexConsumer setColor(int argb) {
            base.setColor(argb);
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            base.setUv(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            base.setUv1(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            base.setUv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer setNormal(float nx, float ny, float nz) {
            base.setNormal(nx, ny, nz);
            return this;
        }
    }

    private MaxMoveReach() {
    }
}
