package dev.raiddenplus.compat;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.RaidRender.Blend;
import dev.raiddenplus.dev.DevClientCommands;
import dev.raiddenplus.mega.TeraCrystal;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.Util;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Random;

/** Draws the Scarlet/Violet Tera Raid den's effects. */
public final class SvDenRenderer {
    private static final Blend BLEND = Blend.TRANSLUCENT;
    private static final Blend GLOW = Blend.ADDITIVE;
    private static final Map<String, RenderType> TYPES = new HashMap<>();
    private static final Map<String, RenderType> WALL_TYPES = new HashMap<>();
    private static final Map<String, RenderType> REFLECT_TYPES = new HashMap<>();
    private static final BakedMesh WALLS = new BakedMesh(false);
    private static final BakedMesh RIM = new BakedMesh(false);

    private static final float HAZE_START = 20;
    private static final float HAZE_END = 90;
    private static final float HAZE_DARK = 0.35f;
    public static final float FOG_START = 24;
    public static final float FOG_END = 170;
    public static boolean fogOff;

    static void registerDev() {
        DevClientCommands.register((dispatcher, context) -> dispatcher
                .register(ClientCommandManager.literal("denfog").then(ClientCommandManager.literal("on").executes(c -> {
                    fogOff = false;
                    return 1;
                })).then(ClientCommandManager.literal("off").executes(c -> {
                    fogOff = true;
                    return 1;
                }))));
        TeraCrystal.registerDev();
    }

    private static final float FOG_SHADE = 0.09f;
    private static final float REFLECT_BASE = 0.01f;
    private static final float REFLECT_GRAZE = 0.12f;
    private static final float FLOOR_Y = 0.015f;
    private static final float GLAZE_ALPHA = 0.85f;
    private static final float GLAZE_R = 56f;
    private static final float CAUSTIC_IN = 3.5f;
    private static final float CAUSTIC_OUT = 22f;
    private static final float CAUSTIC_GAIN = 0.55f;
    private static final int CAUSTICS = 110;
    private static final float FLAKE_GAIN = 0.9f;
    private static final float RIM_GLOW = 0.35f;
    private static final float GOD_X = 4.06f;
    private static final float GOD_Y = 30.16f;
    private static final float GOD_Z = -30.16f;
    private static final float GOD_PERIOD = 9f;
    private static final int GLINTS = 90;
    private static final int MOTES = 140;

    private static float[] walls;
    private static int backTris;
    private static float[] wallMid;
    private static int[] wallOrder, bakedOrder;
    private static int[] wallColour;
    private static float sortX = Float.NaN;
    private static float sortY;
    private static float sortZ;
    private static float[] reflect;
    private static float[] tops;
    private static float[] skin;
    private static byte[] skinKind;
    private static int[] skinColour;
    private static float[] flakes;
    private static float[] anchors;
    private static float[] glints, motes;
    private static float[] caustics;
    private static final Map<String, int[]> COLOURS = new HashMap<>();
    private static final Map<String, Integer> GLOW_COLOUR = new HashMap<>();
    private static final Map<String, Integer> FOG_COLOUR = new HashMap<>();
    private static boolean loaded, failed;

    private SvDenRenderer() {
    }

    private static RenderType type(String name, Blend pipeline, String texture) {
        return TYPES.computeIfAbsent(name,
                k -> RaidRender.texColor(k, RaidDenPlus.id("textures/sv_den/" + texture + ".png"), pipeline, false));
    }

    static final int MAX_FOG = 0x8A6B8F;
    public static final float MAX_FOG_START = 22;
    public static final float MAX_FOG_END = 112;

    static void submit(WorldRenderContext context, double x, double y, double z, String teraType) {
        if (!load()) return;
        String t = COLOURS.containsKey(teraType) ? teraType : "normal";
        int[] col = COLOURS.get(t);
        Vec3 camera = RaidRender.camera(context);
        final float ox = (float) (x - camera.x);
        final float oy = (float) (y - camera.y);
        final float oz = (float) (z - camera.z);
        final float time = (Util.getMillis() % 3_600_000L) / 1000f;
        sortWalls(-ox, -oy, -oz);
        boolean rewall = WALLS.empty() || wallOrder != bakedOrder;
        for (int f = 0; f < wallColour.length; f++) {
            int a = Math.round(walls[f * 24 + 5] * 255) << 24;
            int h = a | grey3(step(haze(wallMid[f * 3] + ox, wallMid[f * 3 + 1] + oy, wallMid[f * 3 + 2] + oz))) & 0xFFFFFF;
            if (h != wallColour[f]) {
                wallColour[f] = h;
                rewall = true;
            }
        }
        if (rewall) {
            final int[] order = bakedOrder = wallOrder;
            WALLS.rebuild(out -> {
                for (int f : order) {
                    int i = f * 24;
                    int h = wallColour[f];
                    for (int k = 0; k < 4; k++) {
                        int c = i + k * 6;
                        out.addVertex(walls[c], walls[c + 1], walls[c + 2]).setUv(walls[c + 3], walls[c + 4]).setColor(h);
                    }
                }
            });
        }
        RaidRender.submit(-2, WALL_TYPES.computeIfAbsent(t, k -> type("sv_den_walls_" + k, BLEND, "dome_" + k)), WALLS, ox, oy, oz);
        RaidRender.submit(-1, type("sv_den_glaze", BLEND, "white"), out -> {
            int c = Math.round(GLAZE_ALPHA * 255) << 24;
            float h = 0.008f + oy;
            out.addVertex(-GLAZE_R + ox, h, -GLAZE_R + oz).setUv(0.5f, 0.5f).setColor(c);
            out.addVertex(-GLAZE_R + ox, h, GLAZE_R + oz).setUv(0.5f, 0.5f).setColor(c);
            out.addVertex(GLAZE_R + ox, h, GLAZE_R + oz).setUv(0.5f, 0.5f).setColor(c);
            out.addVertex(GLAZE_R + ox, h, -GLAZE_R + oz).setUv(0.5f, 0.5f).setColor(c);
        });
        if (TeraCatchClient.hidesLights(AfterPack.recording())) return;
        if (-oy > 0.05f) {
            float cy = -oy;
            RaidRender.submit(2, REFLECT_TYPES.computeIfAbsent(t, k -> type("sv_den_reflect_" + k, GLOW, "dome_" + k)), out -> {
                for (int i = 0; i < reflect.length; i += 20) {
                    float mx = (reflect[i] + reflect[i + 10]) / 2;
                    float my = (reflect[i + 1] + reflect[i + 11]) / 2;
                    float mz = (reflect[i + 2] + reflect[i + 12]) / 2;
                    int c0 = scaled(0xFFFFFF, step(fresnel(mx + ox, my, mz + oz, cy) * haze(mx + ox, my + oy, mz + oz)));
                    for (int k = 0; k < 4; k++) {
                        int c = i + k * 5;
                        mirrored(out, reflect[c] + ox, reflect[c + 1], reflect[c + 2] + oz, cy, oy, reflect[c + 3], reflect[c + 4], c0);
                    }
                }
            });
            int top = col[1];
            RaidRender.submit(2, type("sv_den_reflect_tops", GLOW, "crystal_top"), out -> {
                for (int i = 0; i < tops.length; i += 20) {
                    int c0 = scaled(top, step(1.6f * fresnel(tops[i] + 0.5f + ox, tops[i + 1], tops[i + 2] + 0.5f + oz, cy)));
                    for (int k = 0; k < 4; k++) {
                        int c = i + k * 5;
                        mirrored(out, tops[c] + ox, tops[c + 1], tops[c + 2] + oz, cy, oy, tops[c + 3], tops[c + 4], c0);
                    }
                }
            });
        }
        RaidRender.submit(2, type("sv_den_caustics", GLOW, "caustics"), out -> {
            for (int i = 0; i < caustics.length; i += 8) {
                float[] c = caustics;
                float life = (float) Math.sin(Math.PI * ((time / c[i + 6] + c[i + 7]) % 1f));
                float d = (float) Math.sqrt((c[i] + ox) * (c[i] + ox) + oy * oy + (c[i + 1] + oz) * (c[i + 1] + oz));
                float k = CAUSTIC_GAIN * c[i + 5] * life * haze(c[i] + ox, oy, c[i + 1] + oz) * smooth(3f, 10f, d);
                if (k < 0.01f) continue;
                float hl = c[i + 2] / 2;
                float hw = c[i + 3] / 2;
                float fy = 0.02f + oy;
                float an = (c[i + 4] - 0.5f) * 1.2f;
                float ca = (float) Math.cos(an);
                float sa = (float) Math.sin(an);
                float lx = ca * hl;
                float lz = sa * hl;
                float wx = -sa * hw;
                float wz = ca * hw;
                float sx = c[i] + ox;
                float sz = c[i + 1] + oz;
                int cc = grey3(step(k));
                out.addVertex(sx - lx - wx, fy, sz - lz - wz).setUv(0, 0).setColor(cc);
                out.addVertex(sx - lx + wx, fy, sz - lz + wz).setUv(0, 1).setColor(cc);
                out.addVertex(sx + lx + wx, fy, sz + lz + wz).setUv(1, 1).setColor(cc);
                out.addVertex(sx + lx - wx, fy, sz + lz - wz).setUv(1, 0).setColor(cc);
            }
        });
        int hue = col[0];
        RaidRender.submit(2, type("sv_den_flakes", GLOW, "white"), out -> {
            for (int i = 0; i < flakes.length; i += 11) {
                double g = Math.max(0, Math.sin(2 * Math.PI * (time * 0.23f + flakes[i + 10])));
                double g2 = g * g;
                double g4 = g2 * g2;
                float glint = (float) (g4 * g4 * g4 * g2) * 2.5f;
                float s = FLAKE_GAIN * flakes[i + 9];
                float h = haze(flakes[i] + ox, flakes[i + 1] + oy, flakes[i + 2] + oz);
                int c = rgb(channel(hue, 16) * s + glint * (0.5f + 0.5f * channel(hue, 16)),
                        channel(hue, 8) * s + glint * (0.5f + 0.5f * channel(hue, 8)),
                        channel(hue, 0) * s + glint * (0.5f + 0.5f * channel(hue, 0)), h);
                for (int k = 0; k < 4; k++) {
                    int p = i + Math.min(k, 2) * 3;
                    out.addVertex(flakes[p] + ox, flakes[p + 1] + oy, flakes[p + 2] + oz).setUv(0.5f, 0.5f).setColor(c);
                }
            }
        });
        skinPass(RIM, "sv_den_skin_rim", "crystal_top", 2, 1f, scaled(col[1], RIM_GLOW), ox, oy, oz);
        Minecraft mc = Minecraft.getInstance();
        Camera cam = mc.gameRenderer.getMainCamera();
        Vector3f up = new Vector3f(cam.getUpVector());
        Vector3f fwd = new Vector3f(cam.getLookVector());
        Vector3f right = new Vector3f(fwd).cross(up).normalize();
        float phase = (time / GOD_PERIOD) % 1f;
        float god = smooth(0.30f, 0.52f, phase) * (1 - smooth(0.78f, 0.98f, phase));
        int godCol = col[3];
        if (god > 0.01f) {
            RaidRender.submit(2, type("sv_den_shaft", GLOW, "shaft"), out -> {
                for (int k = 0; k < 7; k++) {
                    double a = -0.55 + k * 0.18;
                    float ex = (float) (Math.sin(a) * 9 + 1.5);
                    float ey = 0;
                    float ez = (float) (-2.0 + Math.cos(a * 2) * 3.0);
                    float b = god * (0.13f + 0.07f * ((k * 37) % 5) / 5f);
                    shaft(out, GOD_X + ox, GOD_Y + oy, GOD_Z + oz, ex + ox, ey + oy, ez + oz, 0.35f, 1.2f + 0.3f * (k % 3),
                            scaled(godCol, b));
                }
            });
            RaidRender.submit(2, type("sv_den_god_glow", GLOW, "god_glow"),
                    out -> billboard(out, GOD_X + ox, GOD_Y + oy, GOD_Z + oz, right, up, 7, scaled(godCol, god * 0.9f)));
            RaidRender.submit(2, type("sv_den_flare", GLOW, "flare"),
                    out -> billboard(out, GOD_X + ox, GOD_Y + oy, GOD_Z + oz, right, up, 14, grey3(god)));
        }
        RaidRender.submit(2, type("sv_den_glints", GLOW, "glint"), out -> {
            for (int i = 0; i < glints.length; i += 5) {
                double g = Math.max(0, Math.sin(2 * Math.PI * (time * 0.35f + glints[i + 4])));
                double g2 = g * g;
                double g4 = g2 * g2;
                float tw = (float) (g4 * g4 * g2);
                if (tw < 0.02f) continue;
                float gx = glints[i] + ox;
                float gy = glints[i + 1] + oy;
                float gz = glints[i + 2] + oz;
                float h = haze(gx, gy, gz);
                int c = rgb(tw * h * (0.6f + 0.4f * channel(hue, 16)), tw * h * (0.6f + 0.4f * channel(hue, 8)),
                        tw * h * (0.6f + 0.4f * channel(hue, 0)), 1f);
                billboard(out, gx, gy, gz, right, up, glints[i + 3] * (0.6f + 0.4f * tw), c);
            }
        });
        RaidRender.submit(2, type("sv_den_motes", GLOW, "white"), out -> {
            for (int i = 0; i < motes.length; i += 5) {
                float rise = (time * 0.12f + motes[i + 4] * 12f) % 12f;
                float mx = motes[i] + (float) Math.sin(time * 0.2f + motes[i + 4] * 6.3f) * 0.6f + ox;
                float my = motes[i + 1] + rise + oy;
                float mz = motes[i + 2] + oz;
                float fade = smooth(0f, 1.5f, rise) * (1 - smooth(10f, 12f, rise)) * haze(mx, my, mz);
                int c = rgb(0.22f * fade * (0.5f + 0.5f * channel(hue, 16)), 0.22f * fade * (0.5f + 0.5f * channel(hue, 8)),
                        0.22f * fade * (0.5f + 0.5f * channel(hue, 0)), 1f);
                billboard(out, mx, my, mz, right, up, motes[i + 3], c);
            }
        });
    }

    private static void sortWalls(float cx, float cy, float cz) {
        if (!Float.isNaN(sortX) && Math.abs(cx - sortX) + Math.abs(cy - sortY) + Math.abs(cz - sortZ) < 0.5f) return;
        sortX = cx;
        sortY = cy;
        sortZ = cz;
        int n = wallMid.length / 3;
        long[] keys = new long[n];
        for (int f = 0; f < n; f++) {
            float dx = wallMid[f * 3] - cx;
            float dy = wallMid[f * 3 + 1] - cy;
            float dz = wallMid[f * 3 + 2] - cz;
            float d = (float) Math.sqrt(dx * dx + dy * dy + dz * dz) + (f < backTris ? 1000f : 0f);
            keys[f] = (long) Float.floatToIntBits(d) << 32 | f;
        }
        Arrays.sort(keys);
        int[] order = new int[n];
        for (int k = 0; k < n; k++) {
            order[k] = (int) keys[n - 1 - k];
        }
        if (!Arrays.equals(order, wallOrder)) wallOrder = order;
    }

    private static void mirrored(VertexConsumer out, float rx, float y, float rz, float cy, float oy, float u, float v, int colour) {
        float t = cy / (cy + y);
        out.addVertex(rx * t, FLOOR_Y + oy, rz * t).setUv(u, v).setColor(colour);
    }

    private static float fresnel(float rx, float y, float rz, float cy) {
        float my = -y - cy;
        float len = (float) Math.sqrt(rx * rx + my * my + rz * rz);
        float slope = Math.abs(my) / Math.max(len, 1e-3f);
        double s = 1 - slope;
        double s2 = s * s;
        return REFLECT_BASE + REFLECT_GRAZE * (float) (s2 * s2);
    }

    private static float step(float v) {
        return Math.round(v * 16f) / 16f;
    }

    private static void skinPass(BakedMesh mesh, String name, String texture, int kind, float alpha, int rgb, float ox, float oy,
            float oz) {
        boolean changed = mesh.empty();
        int a = Math.round(alpha * 255) << 24;
        for (int q = 0; q < skinKind.length; q++) {
            if (skinKind[q] != kind) continue;
            int b = q * 24;
            float qx = (skin[b] + skin[b + 12]) / 2 + ox;
            float qy = (skin[b + 1] + skin[b + 13]) / 2 + oy;
            float qz = (skin[b + 2] + skin[b + 14]) / 2 + oz;
            float f = 1 - smooth(FOG_START, FOG_END, (float) Math.sqrt(qx * qx + qy * qy + qz * qz));
            int cq = a | scaled(rgb, step(skin[b + 5] * f)) & 0xFFFFFF;
            if (cq != skinColour[q]) {
                skinColour[q] = cq;
                changed = true;
            }
        }
        if (changed) {
            mesh.rebuild(out -> {
                for (int q = 0; q < skinKind.length; q++) {
                    if (skinKind[q] != kind) continue;
                    int b = q * 24;
                    int cq = skinColour[q];
                    for (int k = 0; k < 4; k++) {
                        int c = b + k * 6;
                        out.addVertex(skin[c], skin[c + 1], skin[c + 2]).setUv(skin[c + 3], skin[c + 4]).setColor(cq);
                    }
                }
            });
        }
        RaidRender.submit(2, type(name, kind == 2 ? GLOW : BLEND, texture), mesh, ox, oy, oz);
    }

    private static void shaft(VertexConsumer out, float sx, float sy, float sz, float ex, float ey, float ez, float w0, float w1, int c) {
        float ax = ex - sx;
        float ay = ey - sy;
        float az = ez - sz;
        float vx = (sx + ex) / 2;
        float vy = (sy + ey) / 2;
        float vz = (sz + ez) / 2;
        float px = ay * vz - az * vy;
        float py = az * vx - ax * vz;
        float pz = ax * vy - ay * vx;
        float pl = (float) Math.sqrt(px * px + py * py + pz * pz);
        if (pl < 1e-4f) return;
        px /= pl;
        py /= pl;
        pz /= pl;
        out.addVertex(sx - px * w0, sy - py * w0, sz - pz * w0).setUv(0, 0).setColor(c);
        out.addVertex(sx + px * w0, sy + py * w0, sz + pz * w0).setUv(1, 0).setColor(c);
        out.addVertex(ex + px * w1, ey + py * w1, ez + pz * w1).setUv(1, 1).setColor(c);
        out.addVertex(ex - px * w1, ey - py * w1, ez - pz * w1).setUv(0, 1).setColor(c);
    }

    private static void billboard(VertexConsumer out, float x, float y, float z, Vector3f right, Vector3f up, float r, int c) {
        float rx = right.x() * r;
        float ry = right.y() * r;
        float rz = right.z() * r;
        float ux = up.x() * r;
        float uy = up.y() * r;
        float uz = up.z() * r;
        out.addVertex(x - rx - ux, y - ry - uy, z - rz - uz).setUv(0, 1).setColor(c);
        out.addVertex(x + rx - ux, y + ry - uy, z + rz - uz).setUv(1, 1).setColor(c);
        out.addVertex(x + rx + ux, y + ry + uy, z + rz + uz).setUv(1, 0).setColor(c);
        out.addVertex(x - rx + ux, y - ry + uy, z - rz + uz).setUv(0, 0).setColor(c);
    }

    private static float haze(float x, float y, float z) {
        return 1 - HAZE_DARK * smooth(HAZE_START, HAZE_END, (float) Math.sqrt(x * x + y * y + z * z));
    }

    private static float smooth(float a, float b, float x) {
        float t = Math.max(0, Math.min(1, (x - a) / (b - a)));
        return t * t * (3 - 2 * t);
    }

    private static float channel(int rgb, int shift) {
        return (rgb >> shift & 255) / 255f;
    }

    private static int rgb(float r, float g, float b, float s) {
        return 0xFF000000 | scale(255, r * s) << 16 | scale(255, g * s) << 8 | scale(255, b * s);
    }

    private static int scaled(int rgb, float s) {
        return 0xFF000000 | scale(rgb >> 16 & 255, s) << 16 | scale(rgb >> 8 & 255, s) << 8 | scale(rgb & 255, s);
    }

    private static int grey3(float s) {
        int v = scale(255, s);
        return 0xFF000000 | v << 16 | v << 8 | v;
    }

    static int teraColour(String type) {
        if (!load()) return 0xFFFFFF;
        return GLOW_COLOUR.getOrDefault(type, GLOW_COLOUR.getOrDefault("normal", 0xFFFFFF));
    }

    public static int fogColour(String teraType) {
        if (MaxRaids.STELLAR.equals(teraType)) return MAX_FOG;
        if (!load()) return -1;
        return FOG_COLOUR.getOrDefault(FOG_COLOUR.containsKey(teraType) ? teraType : "normal", -1);
    }

    private static int scale(int c, float s) {
        return Math.max(0, Math.min(255, Math.round(c * s)));
    }

    private static float[] floats(DataInputStream in, int n) throws IOException {
        float[] a = new float[n];
        for (int i = 0; i < n; i++) {
            a[i] = in.readFloat();
        }
        return a;
    }

    private static boolean load() {
        if (loaded) return true;
        if (failed) return false;
        try {
            Optional<Resource> res = Minecraft.getInstance().getResourceManager().getResource(RaidDenPlus.id("sv_den/gamelook.bin"));
            if (res.isEmpty()) throw new IllegalStateException("sv_den/gamelook.bin missing");
            try (InputStream raw = res.get().open(); DataInputStream in = new DataInputStream(new BufferedInputStream(raw))) {
                byte[] magic = new byte[4];
                in.readFully(magic);
                if (!new String(magic).equals("SVD9")) throw new IllegalStateException("not an SVD9 file");
                in.readInt();
                int nw = in.readInt();
                float[] w = floats(in, nw * 24);
                int ns = in.readInt();
                float[] s = floats(in, ns * 24);
                int nb = in.readInt();
                float[] b = floats(in, nb * 24);
                walls = new float[(nb + nw + ns) * 24];
                System.arraycopy(b, 0, walls, 0, b.length);
                System.arraycopy(w, 0, walls, b.length, w.length);
                System.arraycopy(s, 0, walls, b.length + w.length, s.length);
                backTris = nb;
                int n = nb + nw + ns;
                wallMid = new float[n * 3];
                for (int f = 0; f < n; f++) {
                    for (int k = 0; k < 3; k++) {
                        wallMid[f * 3 + k] = (walls[f * 24 + k] + walls[f * 24 + 12 + k]) / 2;
                    }
                }
                wallOrder = new int[n];
                for (int f = 0; f < n; f++) {
                    wallOrder[f] = f;
                }
                wallColour = new int[n];
                float[] r = new float[(nw + ns) * 20];
                int m = 0;
                for (int f = nb; f < n; f++) {
                    int i = f * 24;
                    if (Math.min(Math.min(walls[i + 1], walls[i + 7]), Math.min(walls[i + 13], walls[i + 19])) <= 0.3f) continue;
                    for (int k = 0; k < 4; k++) {
                        System.arraycopy(walls, i + k * 6, r, m + k * 5, 5);
                    }
                    m += 20;
                }
                reflect = Arrays.copyOf(r, m);
                tops = floats(in, in.readInt() * 20);
                int nk = in.readInt();
                skin = new float[nk * 24];
                skinKind = new byte[nk];
                skinColour = new int[nk];
                for (int q = 0; q < nk; q++) {
                    for (int i = 0; i < 24; i++) {
                        skin[q * 24 + i] = in.readFloat();
                    }
                    skinKind[q] = in.readByte();
                }
                flakes = floats(in, in.readInt() * 11);
                anchors = floats(in, in.readInt() * 4);
                int types = in.readInt();
                for (int i = 0; i < types; i++) {
                    String name = in.readUTF();
                    int[] c = new int[5];
                    for (int k = 0; k < 5; k++) {
                        c[k] = in.readUnsignedByte() << 16 | in.readUnsignedByte() << 8 | in.readUnsignedByte();
                    }
                    COLOURS.put(name, c);
                    GLOW_COLOUR.put(name, c[2]);
                    FOG_COLOUR.put(name, scaled(c[0], FOG_SHADE) & 0xFFFFFF);
                }
            }
            seed();
            loaded = true;
            RaidDenPlus.LOGGER.debug("Loaded the Tera den: {} wall facets ({} backdrop), {} skin quads, {} flakes, {} types",
                    wallMid.length / 3, backTris, skinKind.length, flakes.length / 11, COLOURS.size());
            return true;
        } catch (IOException | RuntimeException e) {
            failed = true;
            RaidDenPlus.LOGGER.warn("Couldn't read sv_den/gamelook.bin, the Tera den won't be drawn", e);
            return false;
        }
    }

    private static void seed() {
        Random random = new Random(20261210L);
        glints = new float[GLINTS * 5];
        for (int i = 0; i < GLINTS; i++) {
            float x, y, z;
            if (i % 5 < 3 && anchors.length > 0) {
                int a = random.nextInt(anchors.length / 4) * 4;
                double ang = random.nextDouble() * Math.PI * 2;
                double rr = Math.sqrt(random.nextDouble()) * anchors[a + 3];
                x = anchors[a] + (float) (Math.cos(ang) * rr);
                y = anchors[a + 1] + 0.1f + random.nextFloat() * 1.4f;
                z = anchors[a + 2] + (float) (Math.sin(ang) * rr);
            } else {
                double ang = random.nextDouble() * Math.PI * 2;
                double rr = 4 + random.nextDouble() * 24;
                x = (float) (Math.cos(ang) * rr);
                y = 0.1f + random.nextFloat() * 2.5f;
                z = (float) (Math.sin(ang) * rr);
            }
            glints[i * 5] = x;
            glints[i * 5 + 1] = y;
            glints[i * 5 + 2] = z;
            glints[i * 5 + 3] = 0.25f + random.nextFloat() * 0.35f;
            glints[i * 5 + 4] = random.nextFloat();
        }
        caustics = new float[CAUSTICS * 8];
        for (int i = 0; i < CAUSTICS; i++) {
            double ang = random.nextDouble() * Math.PI * 2;
            double rr = CAUSTIC_IN + Math.pow(random.nextDouble(), 2.5) * (CAUSTIC_OUT - CAUSTIC_IN);
            float[] c = {(float) (Math.cos(ang) * rr), (float) (Math.sin(ang) * rr), 4f, 0.25f, random.nextFloat(),
                    0.4f + random.nextFloat() * 0.6f, 6f + random.nextFloat() * 6f, random.nextFloat() * 0.85f};
            System.arraycopy(c, 0, caustics, i * 8, 8);
        }
        motes = new float[MOTES * 5];
        for (int i = 0; i < MOTES; i++) {
            double ang = random.nextDouble() * Math.PI * 2;
            double rr = Math.sqrt(random.nextDouble()) * 30;
            motes[i * 5] = (float) (Math.cos(ang) * rr);
            motes[i * 5 + 1] = 0.2f + random.nextFloat() * 1.5f;
            motes[i * 5 + 2] = (float) (Math.sin(ang) * rr);
            motes[i * 5 + 3] = 0.05f + random.nextFloat() * 0.07f;
            motes[i * 5 + 4] = random.nextFloat();
        }
    }
}
