package dev.raiddenplus.compat;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.Util;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import java.util.Random;
import java.util.function.Consumer;

/** Draws the parts of a Max den that aren't blocks, laid out after Sword's Max Raid battlefield with one metre to a block and the boss's
 * spot at the centre. */
public final class MaxDenRenderer {
    private static final float END_R = 200;
    private static final float FLOOR_R = 116;
    private static final float[][] MISTS = {{0.35f, 0.5f}, {0.9f, 0.42f}, {1.6f, 0.34f}, {2.4f, 0.26f}};
    private static final int SIDES = 64;
    private static final int MOTES = 40;
    private static final float[] SIN = new float[SIDES + 1];
    private static final float[] COS = new float[SIDES + 1];
    private static final float[] ANG = new float[SIDES + 1];
    private static final double[] TURN_SIN = new double[SIDES + 1];
    private static final double[] TURN_COS = new double[SIDES + 1];
    private static final BakedMesh SKY_MESH = new BakedMesh(true);
    private static final BakedMesh GROUND_MESH = new BakedMesh(true);
    private static final BakedMesh FLOOR_MESH = new BakedMesh(true);
    private static final BakedMesh MIST_MESH = new BakedMesh(true);
    private static int bakedPower = -1;
    private static final float[] SEEDS = new float[MOTES * 4];
    private static double turned;
    private static long last;

    static {
        for (int i = 0; i <= SIDES; i++) {
            SIN[i] = (float) Math.sin(2 * Math.PI * i / SIDES);
            COS[i] = (float) Math.cos(2 * Math.PI * i / SIDES);
            ANG[i] = (float) (2 * Math.PI * i / SIDES);
        }
        Random random = new Random(20261211L);
        for (int i = 0; i < SEEDS.length; i++) {
            SEEDS[i] = random.nextFloat();
        }
    }

    private MaxDenRenderer() {
    }

    private static final int GROUND = 1;
    private static final int SKY = 2;
    private static final int MIST = 3;
    private static final int STORM = 5;
    private static final int STORM_CLOUD = 6;
    private static final int FLOOR = 7;

    private interface Draw {
        void go(int order, String name, boolean blend, String texture, Consumer<VertexConsumer> with);
    }

    static RenderType caveType(String name, boolean fog, String texture) {
        return RaidRender.maxDen(name, svDen(texture), fog ? RaidRender.Blend.TRANSLUCENT : RaidRender.Blend.NONE, !fog);
    }

    static RenderType fxType(String name, boolean blend, String texture) {
        return RaidRender.texColor(name, svDen(texture), blend ? RaidRender.Blend.TRANSLUCENT : RaidRender.Blend.ADDITIVE, false);
    }

    private static ResourceLocation svDen(String texture) {
        return RaidDenPlus.id("textures/sv_den/" + texture + ".png");
    }

    static void submit(RenderLevelStageEvent context, double x, double y, double z) {
        Vec3 camera = context.getCamera().getPosition();
        final float ox = (float) (x - camera.x);
        final float oy = (float) (y - camera.y);
        final float oz = (float) (z - camera.z);
        final float time = (Util.getMillis() % 3_600_000L) / 1000f;
        final float storm = SvRaidHudClient.storm();
        long at = System.nanoTime();
        double dt = last == 0 ? 0 : Math.min(0.25, (at - last) / 1e9);
        last = at;
        turned += dt * (1 + 2.2 * storm);
        int power = Math.round(storm * 255);
        Draw cave = (order, name, blend, texture, with) -> RaidRender.submit(order, caveType(name, blend, texture), with);
        boolean restorm = power != bakedPower;
        bakedPower = power;
        if (restorm || SKY_MESH.empty()) {
            SKY_MESH.rebuild(out -> {
                int c = part(255, SKY, power);
                for (int i = 0; i < SIDES; i++) {
                    wall(out, i, END_R, -20, 190, 0, 0, 0, 0, 0, c);
                    v(out, SIN[i] * END_R, 190, COS[i] * END_R, 0, 0, c);
                    v(out, SIN[i + 1] * END_R, 190, COS[i + 1] * END_R, 0, 0, c);
                    v(out, 0, 200, 0, 0, 0, c);
                    v(out, 0, 200, 0, 0, 0, c);
                }
            });
        }
        RaidRender.submit(-4, caveType("max_den_sky", false, "white"), SKY_MESH, ox, oy, oz);
        if (restorm || GROUND_MESH.empty()) {
            GROUND_MESH.rebuild(out -> {
                int c = part(255, GROUND, power);
                for (int i = 0; i < SIDES; i++) {
                    ring(out, i, FLOOR_R - 1, END_R - 2, 0.004f, 0, 0, c);
                }
            });
        }
        RaidRender.submit(-4, caveType("max_den_ground", false, "max_floor"), GROUND_MESH, ox, oy, oz);
        cave.go(-4, "max_den_storm", false, "white", out -> bolts(out, time, storm, ox, oy, oz));
        cave.go(-3, "max_den_storm_cloud", true, "max_storm_cloud", out -> {
            for (int k = 0; k < LAYERS.length; k++) {
                float[] l = LAYERS[k];
                double a = turned * l[3] / 60 * 2 * Math.PI + k * 2.1;
                cloud(out, l[0], l[1], l[2], (float) a, l[4], k, ox, oy, oz, power);
            }
        });
        if (restorm || FLOOR_MESH.empty()) {
            FLOOR_MESH.rebuild(out -> {
                for (int i = 0; i < SIDES; i++) {
                    ring(out, i, 0, FLOOR_R - 0.5f, 0.008f, 0, 0, part(255, FLOOR, power));
                }
            });
        }
        RaidRender.submit(-3, caveType("max_den_floor", true, "white"), FLOOR_MESH, ox, oy, oz);
        if (restorm || MIST_MESH.empty()) {
            MIST_MESH.rebuild(out -> {
                for (float[] m : MISTS) {
                    for (int i = 0; i < SIDES; i++) {
                        ring(out, i, 10, 118, m[0], 0, 0, part(Math.round(m[1] * 255), MIST, power));
                    }
                }
            });
        }
        RaidRender.submit(-2, caveType("max_den_mist", true, "white"), MIST_MESH, ox, oy, oz);
        Camera cam = context.getCamera();
        Vector3f up = new Vector3f(cam.getUpVector());
        Vector3f right = new Vector3f(cam.getLookVector()).cross(up).normalize();
        RaidRender.submit(6, fxType("max_den_sparks", false, "white"), out -> {
            for (int i = 0; i < MOTES; i++) {
                float s0 = SEEDS[i * 4];
                float s1 = SEEDS[i * 4 + 1];
                float s2 = SEEDS[i * 4 + 2];
                float s3 = SEEDS[i * 4 + 3];
                float high = 14;
                float rise = (time * (0.5f + 1.1f * s2) + s3 * high) % high;
                double a = s0 * 2 * Math.PI + time * 0.1;
                float r = 2 + (float) Math.sqrt(s1) * 14;
                float fade = Math.min(1, rise / 1.5f) * Math.min(1, (high - rise) / 5);
                float mx = (float) Math.cos(a) * r + ox;
                float my = rise + oy;
                float mz = (float) Math.sin(a) * r + oz;
                if (mx * mx + my * my + mz * mz < 90) continue;
                billboard(out, mx, my, mz, right, up, s3 > 0.7f ? 0.09f : 0.05f, glow(i % 4 == 0 ? 0xFFA0D0 : 0xFF2E6E, 0.8f * fade));
            }
        });
    }

    public static float[] fogColour(Camera camera) {
        Minecraft mc = Minecraft.getInstance();
        Vector3fc f = camera.getLookVector();
        double t = mc.level == null ? 0
                : (mc.level.getGameTime() % 24000 + mc.getTimer().getGameTimeDeltaPartialTick(false)) / 24000 * 2 * Math.PI;
        double a = Math.atan2(f.x(), f.z());
        double one = 0.5 + 0.5 * Math.sin(a + t * 9 + 0.6);
        double two = 0.5 + 0.5 * Math.sin(2 * a - t * 14 + 2.1);
        double three = 0.5 + 0.5 * Math.sin(3 * a + t * 6);
        float storm = SvRaidHudClient.storm() * 0.4f;
        float[] out = new float[3];
        for (int i = 0; i < 3; i++) {
            double c = mix(mix(FOGS[0][i], FOGS[1][i], one), mix(FOGS[2][i], FOGS[3][i], three), two * 0.75);
            out[i] = (float) mix(c, STORMY[i], storm);
        }
        return out;
    }

    private static double mix(double a, double b, double u) {
        return a + (b - a) * u;
    }

    private static final double[][] FOGS = {{0.45, 0.30, 0.60}, {0.80, 0.40, 0.64}, {0.28, 0.24, 0.56}, {0.80, 0.34, 0.40}};
    private static final double[] STORMY = {0.66, 0.16, 0.30};

    private static int part(int shade, int part, int storm) {
        return 0xFF000000 | Math.max(0, Math.min(255, shade)) << 16 | part << 8 | storm;
    }

    private static void bolts(VertexConsumer out, float time, float storm, float ox, float oy, float oz) {
        for (int k = 0; k < 3; k++) {
            float every = 4.6f - 2.6f * storm + k * 1.7f;
            float t = time + k * 3.1f;
            float in = t % every;
            if (in > 0.28f || in > 0.1f && in < 0.16f) continue;
            Random r = new Random((long) (t / every) * 31 + k);
            double a = r.nextDouble() * 2 * Math.PI;
            double d = 13 + r.nextDouble() * 16;
            float x = (float) Math.sin(a) * (float) d;
            float z = (float) Math.cos(a) * (float) d;
            float y = 31;
            for (int n = 0; n < 16 + r.nextInt(7); n++) {
                float h = 0.75f + r.nextInt(3) * 0.5f;
                cube(out, x + ox, y - h + oy, z + oz, 0.2f, h, 11.5f / 12, 0, 1);
                y -= h;
                x += (r.nextInt(3) - 1) * 0.4f;
                z += (r.nextInt(3) - 1) * 0.4f;
            }
        }
    }

    private static void cube(VertexConsumer out, float x, float y, float z, float half, float h, float u, float w, float shade) {
        float x0 = x - half;
        float x1 = x + half;
        float z0 = z - half;
        float z1 = z + half;
        float y1 = y + h;
        int low = part(Math.round(150 * shade), STORM, 0);
        int ew = part(Math.round(205 * shade), STORM, 0);
        int ns = part(Math.round(180 * shade), STORM, 0);
        int top = part(Math.round(255 * shade), STORM, 0);
        face(out, x0, y, z0, x1, y, z0, x1, y, z1, x0, y, z1, u, w, low);
        face(out, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1, u, w, top);
        face(out, x0, y, z0, x0, y, z1, x0, y1, z1, x0, y1, z0, u, w, ew);
        face(out, x1, y, z0, x1, y, z1, x1, y1, z1, x1, y1, z0, u, w, ew);
        face(out, x0, y, z0, x1, y, z0, x1, y1, z0, x0, y1, z0, u, w, ns);
        face(out, x0, y, z1, x1, y, z1, x1, y1, z1, x0, y1, z1, u, w, ns);
    }

    private static void face(VertexConsumer out, float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz,
            float dx, float dy, float dz, float u, float w, int c) {
        v(out, ax, ay, az, u, w, c);
        v(out, bx, by, bz, u, w, c);
        v(out, cx, cy, cz, u, w, c);
        v(out, dx, dy, dz, u, w, c);
    }

    private static void wall(VertexConsumer out, int i, float r, float low, float high, float u, float w, float ox, float oy, float oz,
            int c) {
        v(out, SIN[i] * r + ox, low + oy, COS[i] * r + oz, u, w, c);
        v(out, SIN[i + 1] * r + ox, low + oy, COS[i + 1] * r + oz, u, w, c);
        v(out, SIN[i + 1] * r + ox, high + oy, COS[i + 1] * r + oz, u, w, c);
        v(out, SIN[i] * r + ox, high + oy, COS[i] * r + oz, u, w, c);
    }

    private static final float[][] LAYERS = {{52, 110, 10, 0.25f, 0.55f}, {45, 92, 9, -0.4f, 0.7f}, {39, 74, 8, 0.6f, 0.85f},
            {34, 56, 6, -0.9f, 1f}};
    private static final int CLOUD_BANDS = 8;

    private static void cloud(VertexConsumer out, float high, float r, float droop, float a, float shade, int k, float ox, float oy,
            float oz, int power) {
        int c = part(Math.round(shade * 255), STORM_CLOUD, power) & 0x00FFFFFF | Math.min(255, 64 * k) << 24;
        for (int i = 0; i <= SIDES; i++) {
            double t = ANG[i] + a;
            TURN_SIN[i] = Math.sin(t);
            TURN_COS[i] = Math.cos(t);
        }
        for (int b = 0; b < CLOUD_BANDS; b++) {
            float r0 = r * b / CLOUD_BANDS;
            float r1 = r * (b + 1) / CLOUD_BANDS;
            float y0 = high - droop * (r0 / r) * (r0 / r);
            float y1 = high - droop * (r1 / r) * (r1 / r);
            for (int i = 0; i < SIDES; i++) {
                cloudVertex(out, r0, y0, i, r, k, ox, oy, oz, c);
                cloudVertex(out, r1, y1, i, r, k, ox, oy, oz, c);
                cloudVertex(out, r1, y1, i + 1, r, k, ox, oy, oz, c);
                cloudVertex(out, r0, y0, i + 1, r, k, ox, oy, oz, c);
            }
        }
    }

    private static void cloudVertex(VertexConsumer out, float pr, float py, int i, float r, int k, float ox, float oy, float oz, int c) {
        float ang = ANG[i];
        float u = (float) (ang / (2 * Math.PI) * 3 + pr / r * 0.8 + k * 0.37);
        float w = pr / r * 1.6f + k * 0.21f;
        v(out, (float) (TURN_SIN[i] * pr) + ox, py + oy, (float) (TURN_COS[i] * pr) + oz, u, w, c);
    }

    private static void ring(VertexConsumer out, int i, float in, float outer, float y, float ox, float oz, int c) {
        ringVertex(out, SIN[i] * in, COS[i] * in, y, ox, oz, c);
        ringVertex(out, SIN[i] * outer, COS[i] * outer, y, ox, oz, c);
        ringVertex(out, SIN[i + 1] * outer, COS[i + 1] * outer, y, ox, oz, c);
        ringVertex(out, SIN[i + 1] * in, COS[i + 1] * in, y, ox, oz, c);
    }

    private static void ringVertex(VertexConsumer out, float x, float z, float y, float ox, float oz, int c) {
        v(out, x + ox, y, z + oz, x / 4, z / 4, c);
    }

    private static void billboard(VertexConsumer out, float x, float y, float z, Vector3f right, Vector3f up, float r, int c) {
        float rx = right.x() * r;
        float ry = right.y() * r;
        float rz = right.z() * r;
        float ux = up.x() * r;
        float uy = up.y() * r;
        float uz = up.z() * r;
        v(out, x - rx - ux, y - ry - uy, z - rz - uz, 0, 1, c);
        v(out, x + rx - ux, y + ry - uy, z + rz - uz, 1, 1, c);
        v(out, x + rx + ux, y + ry + uy, z + rz + uz, 1, 0, c);
        v(out, x - rx + ux, y - ry + uy, z - rz + uz, 0, 0, c);
    }

    private static void v(VertexConsumer out, float x, float y, float z, float u, float w, int c) {
        out.addVertex(x, y, z).setUv(u, w).setColor(c);
    }

    private static int glow(int rgb, float b) {
        b = Math.max(0, Math.min(1, Math.round(b * 16) / 16f));
        return 0xFF000000 | Math.round((rgb >> 16 & 255) * b) << 16 | Math.round((rgb >> 8 & 255) * b) << 8 | Math.round((rgb & 255) * b);
    }

    static int tint(int argb) {
        int r = argb >> 16 & 255;
        int g = argb >> 8 & 255;
        int b = argb & 255;
        int max = Math.max(r, Math.max(g, b));
        int min = Math.min(r, Math.min(g, b));
        if (max == 0) return argb;
        float pale = Math.max(0, (min / (float) max - 0.5f) * 2);
        float l = max / 255f;
        return argb & 0xFF000000 | Math.round(255 * l) << 16 | Math.round((50 + 150 * pale) * l) << 8 | Math.round((110 + 110 * pale) * l);
    }
}
