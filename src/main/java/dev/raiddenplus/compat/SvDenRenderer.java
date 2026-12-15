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

/**
 * Draws the Scarlet/Violet Tera Raid den's effects. The geometry and colours come from assets/raid_den_plus/sv_den/gamelook.bin and
 * the textures from textures/sv_den/, both made from the game's den meshes and effect textures, with brightness matched to gameplay
 * footage. The den frame is in blocks, with its origin at the boss's centre on the floor top; 1 game metre is 1.16 blocks.
 * <ul>
 * <li>Walls: three layers drawn as geometry, sorted far to near (alpha blended, depth tested, no depth written, so overlapping facets
 *     never flicker): the outer dome shell as a backdrop (45 m), the faceted crystal dome (38-44 m, a third see-through, so what is
 *     behind shows with parallax) and hanging shards (copies of the big facets pulled 10-26 % towards the arena). Each facet is
 *     darkened with its distance from the camera (HAZE_*).</li>
 * <li>Floor (black concrete): a glossy glaze, a faint reflection of the walls and plinth tops (stronger at grazing angles), drifting
 *     caustic streaks round the boss, and floor flakes that glint now and then.</li>
 * <li>Plinths: a glowing edge along the top rims.</li>
 * <li>Light: the god ray (a pulsing star high behind the boss with a fan of shafts onto the arena), twinkling glints round the arena
 *     and plinths, and slow dust motes.</li>
 * </ul>
 * All of it is drawn in the world, depth tested; nothing tints the screen. SvRaidDensClient says which den the player is in.
 * <p>The walls and the rim glow are kept in BakedMeshes in the den frame, moved to the camera at each draw, and only rewritten when
 * the wall order or a facet's stepped shade changes. The rest moves with the camera or with time and is written every frame.
 */
public final class SvDenRenderer {

    // RaidRender.texColor types (depth tested, no depth written, two-sided), alpha blended or additive
    private static final Blend BLEND = Blend.TRANSLUCENT, GLOW = Blend.ADDITIVE;
    private static final Map<String, RenderType> TYPES = new HashMap<>(), WALL_TYPES = new HashMap<>(), REFLECT_TYPES = new HashMap<>();
    private static final BakedMesh WALLS = new BakedMesh(false), RIM = new BakedMesh(false);

    /** Distance haze on the walls: a point HAZE_END blocks from the camera keeps 1 - HAZE_DARK of its light. */
    private static final float HAZE_START = 20, HAZE_END = 90, HAZE_DARK = 0.35f;
    /** The den's fog on the blocks (mixin.SvDenFogMixin), linear from FOG_START to FOG_END blocks, towards FOG_SHADE of the walls' hue. */
    public static final float FOG_START = 24, FOG_END = 170;
    /** Dev builds: /denfog off leaves the terrain fog as Minecraft sets it, to compare. */
    public static boolean fogOff;

    static void registerDev() {
        dev.raiddenplus.dev.DevClientCommands.register((dispatcher, context) -> dispatcher.register(
                net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal("denfog")
                        .then(net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal("on").executes(c -> { fogOff = false; return 1; }))
                        .then(net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal("off").executes(c -> { fogOff = true; return 1; }))));
    }
    private static final float FOG_SHADE = 0.09f;
    private static final float REFLECT_BASE = 0.01f, REFLECT_GRAZE = 0.12f, FLOOR_Y = 0.015f;
    /** The floor's glossy black: a near-black sheet over the concrete, GLAZE_R blocks round the boss (the game's floor reads 0-2 of 255). */
    private static final float GLAZE_ALPHA = 0.85f, GLAZE_R = 56f;
    /** The caustic streaks: CAUSTICS streaks lying on the floor, running roughly along x, most of them close round the boss's plinth
     *  (radius CAUSTIC_IN to CAUSTIC_OUT, weighted inwards), each fading in and out on its own slow cycle. */
    private static final float CAUSTIC_IN = 3.5f, CAUSTIC_OUT = 22f, CAUSTIC_GAIN = 0.55f;
    private static final int CAUSTICS = 110;
    private static final float FLAKE_GAIN = 0.9f;
    /** The plinths' lit top edges: an additive glow of the top colour on every rim top (skin kind 2). */
    private static final float RIM_GLOW = 0.35f;
    /** The god ray's star in the den frame (3.5, 26, -26 game metres) and the length of its cycle: dark, swelling, held, fading. */
    private static final float GOD_X = 4.06f, GOD_Y = 30.16f, GOD_Z = -30.16f, GOD_PERIOD = 9f;
    private static final int GLINTS = 90, MOTES = 140;

    private static float[] walls;         // per facet 4 corners of x y z u v a: the backdrop first, then the walls, then the shards
    private static int backTris;
    private static float[] wallMid;       // per facet its middle
    private static int[] wallOrder, bakedOrder;
    private static int[] wallColour;      // per facet its colour in the baked walls
    private static float sortX = Float.NaN, sortY, sortZ;
    private static float[] reflect;       // the walls and shards above the floor (for the reflection), 3 corners of x y z u v
    private static float[] tops;          // the gem blocks' open tops, 4 corners of x y z u v
    private static float[] skin;          // the plinths' skin, 4 corners of x y z u v shade
    private static byte[] skinKind;       // 0 side, 1 top inside, 2 rim glow (additive), 3 top on the rim
    private static int[] skinColour;      // per skin quad its colour in the baked rim
    private static float[] flakes;        // 3 corners x y z, shade, phase
    private static float[] anchors;       // each crystal chunk's top middle x y z and radius
    private static float[] glints, motes; // x y z size phase per glint / mote (seeded, fixed)
    private static float[] caustics;      // x z length width u gain period phase per caustic streak (seeded, fixed)
    private static final Map<String, int[]> COLOURS = new HashMap<>();   // per type: wall hue, top, light, god ray, plinth side (rgb)
    private static final Map<String, Integer> GLOW_COLOUR = new HashMap<>();
    private static final Map<String, Integer> FOG_COLOUR = new HashMap<>();
    private static boolean loaded, failed;

    private SvDenRenderer() {}

    private static RenderType type(String name, Blend pipeline, String texture) {
        return TYPES.computeIfAbsent(name, k -> RaidRender.texColor(k, RaidDenPlus.id("textures/sv_den/" + texture + ".png"), pipeline, false));
    }

    /** The Max den's fog colour (max_den.fsh's HORIZON) and the start and end of the fog on blocks. */
    static final int MAX_FOG = 0x8A6B8F;
    public static final float MAX_FOG_START = 22, MAX_FOG_END = 112;

    /** A Pokémon's glow (RaidGlowConsumer): its light texture added, unlit, writing no depth. Additive rather than vanilla's eyes type,
     *  which blends by alpha and drew the fainter halo shells dark over the body. */
    public static RenderType glowType(ResourceLocation texture) {
        return TYPES.computeIfAbsent("raid_glow " + texture, k -> RaidRender.texColor("raid_glow", texture, GLOW, false));
    }

    /** Draws the den round origin (x, y, z) for a Tera type ("normal" for Stellar and unknowns). */
    static void submit(WorldRenderContext context, double x, double y, double z, String teraType) {
        if (!load()) return;
        String t = COLOURS.containsKey(teraType) ? teraType : "normal";
        int[] col = COLOURS.get(t);
        Vec3 camera = RaidRender.camera(context);
        // o: the den's origin relative to the camera; a den-frame point p is drawn at p + o
        final float ox = (float) (x - camera.x), oy = (float) (y - camera.y), oz = (float) (z - camera.z);
        final float time = (Util.getMillis() % 3_600_000L) / 1000f;
        sortWalls(-ox, -oy, -oz);
        // the walls and glaze go before the entities (negative order): a Tera Pokémon's halo writes no depth, so walls drawn after it
        // would cover it
        // walls: backdrop, facets and shards, far to near
        boolean rewall = WALLS.empty() || wallOrder != bakedOrder;
        for (int f = 0; f < wallColour.length; f++) {
            int a = Math.round(walls[f * 24 + 5] * 255) << 24;
            // one flat haze shade per facet, to keep the pixel-art look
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
                    int i = f * 24, h = wallColour[f];
                    for (int k = 0; k < 4; k++) {
                        int c = i + k * 6;
                        out.addVertex(walls[c], walls[c + 1], walls[c + 2]).setUv(walls[c + 3], walls[c + 4]).setColor(h);
                    }
                }
            });
        }
        RaidRender.submit(-2, WALL_TYPES.computeIfAbsent(t, k -> type("sv_den_walls_" + k, BLEND, "dome_" + k)), WALLS, ox, oy, oz);
        // floor: the glaze, the reflection (only with the camera above the floor), caustics, flakes
        RaidRender.submit(-1, type("sv_den_glaze", BLEND, "white"), out -> {
            int c = Math.round(GLAZE_ALPHA * 255) << 24;
            float h = 0.008f + oy;
            out.addVertex(-GLAZE_R + ox, h, -GLAZE_R + oz).setUv(0.5f, 0.5f).setColor(c);
            out.addVertex(-GLAZE_R + ox, h, GLAZE_R + oz).setUv(0.5f, 0.5f).setColor(c);
            out.addVertex(GLAZE_R + ox, h, GLAZE_R + oz).setUv(0.5f, 0.5f).setColor(c);
            out.addVertex(GLAZE_R + ox, h, -GLAZE_R + oz).setUv(0.5f, 0.5f).setColor(c);
        });
        if (-oy > 0.05f) {
            float cy = -oy;
            RaidRender.submit(2, REFLECT_TYPES.computeIfAbsent(t, k -> type("sv_den_reflect_" + k, GLOW, "dome_" + k)), out -> {
                for (int i = 0; i < reflect.length; i += 20) {
                    float mx = (reflect[i] + reflect[i + 10]) / 2, my = (reflect[i + 1] + reflect[i + 11]) / 2, mz = (reflect[i + 2] + reflect[i + 12]) / 2;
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
                float k = CAUSTIC_GAIN * c[i + 5] * life * haze(c[i] + ox, oy, c[i + 1] + oz) * smooth(3f, 10f, d);   // faint close to the camera
                if (k < 0.01f) continue;
                float hl = c[i + 2] / 2, hw = c[i + 3] / 2, fy = 0.02f + oy;
                float an = (c[i + 4] - 0.5f) * 1.2f, ca = (float) Math.cos(an), sa = (float) Math.sin(an);   // within 35 degrees of across x
                float lx = ca * hl, lz = sa * hl, wx = -sa * hw, wz = ca * hw, sx = c[i] + ox, sz = c[i + 1] + oz;
                int cc = grey3(step(k));
                // the 64 x 4 streak texture over a 4 x 0.25 block quad: 16 texels a block
                out.addVertex(sx - lx - wx, fy, sz - lz - wz).setUv(0, 0).setColor(cc);
                out.addVertex(sx - lx + wx, fy, sz - lz + wz).setUv(0, 1).setColor(cc);
                out.addVertex(sx + lx + wx, fy, sz + lz + wz).setUv(1, 1).setColor(cc);
                out.addVertex(sx + lx - wx, fy, sz + lz - wz).setUv(1, 0).setColor(cc);
            }
        });
        int hue = col[0];
        RaidRender.submit(2, type("sv_den_flakes", GLOW, "white"), out -> {
            for (int i = 0; i < flakes.length; i += 11) {
                double g = Math.max(0, Math.sin(2 * Math.PI * (time * 0.23f + flakes[i + 10]))), g2 = g * g, g4 = g2 * g2;
                float glint = (float) (g4 * g4 * g4 * g2) * 2.5f;   // to the 14th
                float s = FLAKE_GAIN * flakes[i + 9];
                float h = haze(flakes[i] + ox, flakes[i + 1] + oy, flakes[i + 2] + oz);
                int c = rgb(channel(hue, 16) * s + glint * (0.5f + 0.5f * channel(hue, 16)), channel(hue, 8) * s + glint * (0.5f + 0.5f * channel(hue, 8)),
                        channel(hue, 0) * s + glint * (0.5f + 0.5f * channel(hue, 0)), h);
                for (int k = 0; k < 4; k++) {
                    int p = i + Math.min(k, 2) * 3;
                    out.addVertex(flakes[p] + ox, flakes[p + 1] + oy, flakes[p + 2] + oz).setUv(0.5f, 0.5f).setColor(c);
                }
            }
        });
        // the plinths' rim glow
        skinPass(RIM, "sv_den_skin_rim", "crystal_top", 2, 1f, scaled(col[1], RIM_GLOW), ox, oy, oz);
        // light: the god ray, glints, dust
        Minecraft mc = Minecraft.getInstance();
        Camera cam = mc.gameRenderer.getMainCamera();
        Vector3f up = new Vector3f(cam.getUpVector()), fwd = new Vector3f(cam.getLookVector());
        Vector3f right = new Vector3f(fwd).cross(up).normalize();
        float phase = (time / GOD_PERIOD) % 1f;
        float god = smooth(0.30f, 0.52f, phase) * (1 - smooth(0.78f, 0.98f, phase));
        int godCol = col[3];
        if (god > 0.01f) {
            RaidRender.submit(2, type("sv_den_shaft", GLOW, "shaft"), out -> {
                for (int k = 0; k < 7; k++) {
                    double a = -0.55 + k * 0.18;
                    float ex = (float) (Math.sin(a) * 9 + 1.5), ey = 0, ez = (float) (-2.0 + Math.cos(a * 2) * 3.0);
                    float b = god * (0.13f + 0.07f * ((k * 37) % 5) / 5f);
                    shaft(out, GOD_X + ox, GOD_Y + oy, GOD_Z + oz, ex + ox, ey + oy, ez + oz, 0.35f, 1.2f + 0.3f * (k % 3), scaled(godCol, b));
                }
            });
            RaidRender.submit(2, type("sv_den_god_glow", GLOW, "god_glow"), out ->
                    billboard(out, GOD_X + ox, GOD_Y + oy, GOD_Z + oz, right, up, 7, scaled(godCol, god * 0.9f)));
            RaidRender.submit(2, type("sv_den_flare", GLOW, "flare"), out ->
                    billboard(out, GOD_X + ox, GOD_Y + oy, GOD_Z + oz, right, up, 14, grey3(god)));
        }
        RaidRender.submit(2, type("sv_den_glints", GLOW, "glint"), out -> {
            for (int i = 0; i < glints.length; i += 5) {
                double g = Math.max(0, Math.sin(2 * Math.PI * (time * 0.35f + glints[i + 4]))), g2 = g * g, g4 = g2 * g2;
                float tw = (float) (g4 * g4 * g2);   // to the 10th
                if (tw < 0.02f) continue;
                float gx = glints[i] + ox, gy = glints[i + 1] + oy, gz = glints[i + 2] + oz;
                float h = haze(gx, gy, gz);
                int c = rgb(tw * h * (0.6f + 0.4f * channel(hue, 16)), tw * h * (0.6f + 0.4f * channel(hue, 8)), tw * h * (0.6f + 0.4f * channel(hue, 0)), 1f);
                billboard(out, gx, gy, gz, right, up, glints[i + 3] * (0.6f + 0.4f * tw), c);
            }
        });
        RaidRender.submit(2, type("sv_den_motes", GLOW, "white"), out -> {
            for (int i = 0; i < motes.length; i += 5) {
                float rise = (time * 0.12f + motes[i + 4] * 12f) % 12f;
                float mx = motes[i] + (float) Math.sin(time * 0.2f + motes[i + 4] * 6.3f) * 0.6f + ox;
                float my = motes[i + 1] + rise + oy, mz = motes[i + 2] + oz;
                float fade = smooth(0f, 1.5f, rise) * (1 - smooth(10f, 12f, rise)) * haze(mx, my, mz);
                int c = rgb(0.22f * fade * (0.5f + 0.5f * channel(hue, 16)), 0.22f * fade * (0.5f + 0.5f * channel(hue, 8)), 0.22f * fade * (0.5f + 0.5f * channel(hue, 0)), 1f);
                billboard(out, mx, my, mz, right, up, motes[i + 3], c);
            }
        });
    }

    /** Sorts the wall facets far to near from the camera (den frame), the backdrop always first. Only re-sorts once the camera has
     *  moved half a block. */
    private static void sortWalls(float cx, float cy, float cz) {
        if (!Float.isNaN(sortX) && Math.abs(cx - sortX) + Math.abs(cy - sortY) + Math.abs(cz - sortZ) < 0.5f) return;
        sortX = cx; sortY = cy; sortZ = cz;
        int n = wallMid.length / 3;
        long[] keys = new long[n];
        for (int f = 0; f < n; f++) {
            float dx = wallMid[f * 3] - cx, dy = wallMid[f * 3 + 1] - cy, dz = wallMid[f * 3 + 2] - cz;
            float d = (float) Math.sqrt(dx * dx + dy * dy + dz * dz) + (f < backTris ? 1000f : 0f);
            keys[f] = (long) Float.floatToIntBits(d) << 32 | f;     // d > 0: its bits order as the float does
        }
        Arrays.sort(keys);
        int[] order = new int[n];
        for (int k = 0; k < n; k++) order[k] = (int) keys[n - 1 - k];
        if (!Arrays.equals(order, wallOrder)) wallOrder = order;   // a new array only when the order changed: the walls' mesh keys on it
    }

    /** A den-frame point mirrored in the floor, drawn on the floor plane where the camera would see the reflection. x and z are
     *  relative to the camera, y is in the den frame, cy is the camera's height above the floor and oy the den origin's height
     *  relative to the camera. */
    private static void mirrored(VertexConsumer out, float rx, float y, float rz, float cy, float oy, float u, float v, int colour) {
        float t = cy / (cy + y);                  // along the ray from the camera to the mirrored point, where it crosses the floor
        out.addVertex(rx * t, FLOOR_Y + oy, rz * t).setUv(u, v).setColor(colour);
    }

    /** How strongly a mirrored point shows: more at grazing angles. */
    private static float fresnel(float rx, float y, float rz, float cy) {
        float my = -y - cy;
        float len = (float) Math.sqrt(rx * rx + my * my + rz * rz);
        float slope = Math.abs(my) / Math.max(len, 1e-3f);
        double s = 1 - slope, s2 = s * s;
        return REFLECT_BASE + REFLECT_GRAZE * (float) (s2 * s2);
    }

    /** Light rounded to 16 steps, for flat pixel-art shading. */
    private static float step(float v) {
        return Math.round(v * 16f) / 16f;
    }

    /** One kind of skin quad, baked in the den frame in mesh and only rewritten when a quad's stepped shade changes. */
    private static void skinPass(BakedMesh mesh, String name, String texture, int kind, float alpha, int rgb, float ox, float oy, float oz) {
        boolean changed = mesh.empty();
        int a = Math.round(alpha * 255) << 24;
        for (int q = 0; q < skinKind.length; q++) {
            if (skinKind[q] != kind) continue;
            int b = q * 24;
            float qx = (skin[b] + skin[b + 12]) / 2 + ox, qy = (skin[b + 1] + skin[b + 13]) / 2 + oy, qz = (skin[b + 2] + skin[b + 14]) / 2 + oz;
            float f = 1 - smooth(FOG_START, FOG_END, (float) Math.sqrt(qx * qx + qy * qy + qz * qz));
            int cq = a | scaled(rgb, step(skin[b + 5] * f)) & 0xFFFFFF;          // one flat shade per face, from the baked data
            if (cq != skinColour[q]) {
                skinColour[q] = cq;
                changed = true;
            }
        }
        if (changed) mesh.rebuild(out -> {
            for (int q = 0; q < skinKind.length; q++) {
                if (skinKind[q] != kind) continue;
                int b = q * 24, cq = skinColour[q];
                for (int k = 0; k < 4; k++) {
                    int c = b + k * 6;
                    out.addVertex(skin[c], skin[c + 1], skin[c + 2]).setUv(skin[c + 3], skin[c + 4]).setColor(cq);
                }
            }
        });
        RaidRender.submit(2, type(name, kind == 2 ? GLOW : BLEND, texture), mesh, ox, oy, oz);
    }

    /** A ribbon from the source (narrow, bright end of the texture) to the end (wide), turned to face the camera (at the origin). */
    private static void shaft(VertexConsumer out, float sx, float sy, float sz, float ex, float ey, float ez, float w0, float w1, int c) {
        float ax = ex - sx, ay = ey - sy, az = ez - sz;
        float vx = (sx + ex) / 2, vy = (sy + ey) / 2, vz = (sz + ez) / 2;
        float px = ay * vz - az * vy, py = az * vx - ax * vz, pz = ax * vy - ay * vx;
        float pl = (float) Math.sqrt(px * px + py * py + pz * pz);
        if (pl < 1e-4f) return;
        px /= pl; py /= pl; pz /= pl;
        out.addVertex(sx - px * w0, sy - py * w0, sz - pz * w0).setUv(0, 0).setColor(c);
        out.addVertex(sx + px * w0, sy + py * w0, sz + pz * w0).setUv(1, 0).setColor(c);
        out.addVertex(ex + px * w1, ey + py * w1, ez + pz * w1).setUv(1, 1).setColor(c);
        out.addVertex(ex - px * w1, ey - py * w1, ez - pz * w1).setUv(0, 1).setColor(c);
    }

    private static void billboard(VertexConsumer out, float x, float y, float z, Vector3f right, Vector3f up, float r, int c) {
        float rx = right.x() * r, ry = right.y() * r, rz = right.z() * r, ux = up.x() * r, uy = up.y() * r, uz = up.z() * r;
        out.addVertex(x - rx - ux, y - ry - uy, z - rz - uz).setUv(0, 1).setColor(c);
        out.addVertex(x + rx - ux, y + ry - uy, z + rz - uz).setUv(1, 1).setColor(c);
        out.addVertex(x + rx + ux, y + ry + uy, z + rz + uz).setUv(1, 0).setColor(c);
        out.addVertex(x - rx + ux, y - ry + uy, z - rz + uz).setUv(0, 0).setColor(c);
    }

    /** How much light a point (relative to the camera) keeps through the den's haze. */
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

    /** A Tera type's light colour (its den's plinth light; Normal's for Stellar and unknown types, white before the den data loads),
     *  also used for the raid scenes' and SvRaidIntroClient's crown and glow. */
    static int teraColour(String type) {
        if (!load()) return 0xFFFFFF;
        return GLOW_COLOUR.getOrDefault(type, GLOW_COLOUR.getOrDefault("normal", 0xFFFFFF));
    }

    /** The den's fog colour for its type (FOG_SHADE of its walls' hue; "stellar" is the Max den's), or -1 when not loaded. */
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
        for (int i = 0; i < n; i++) a[i] = in.readFloat();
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
                // each facet a quad (its cell): the texture's alpha cuts the triangle out with pixel-stepped edges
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
                for (int f = 0; f < n; f++) wallOrder[f] = f;
                wallColour = new int[n];
                // the reflection: the walls and shards wholly over the floor (x y z u v per corner)
                float[] r = new float[(nw + ns) * 20];
                int m = 0;
                for (int f = nb; f < n; f++) {
                    int i = f * 24;
                    if (Math.min(Math.min(walls[i + 1], walls[i + 7]), Math.min(walls[i + 13], walls[i + 19])) <= 0.3f) continue;
                    for (int k = 0; k < 4; k++) System.arraycopy(walls, i + k * 6, r, m + k * 5, 5);
                    m += 20;
                }
                reflect = Arrays.copyOf(r, m);
                tops = floats(in, in.readInt() * 20);
                int nk = in.readInt();
                skin = new float[nk * 24];
                skinKind = new byte[nk];
                skinColour = new int[nk];
                for (int q = 0; q < nk; q++) {
                    for (int i = 0; i < 24; i++) skin[q * 24 + i] = in.readFloat();
                    skinKind[q] = in.readByte();
                }
                flakes = floats(in, in.readInt() * 11);
                anchors = floats(in, in.readInt() * 4);
                int types = in.readInt();
                for (int i = 0; i < types; i++) {
                    String name = in.readUTF();
                    int[] c = new int[5];
                    for (int k = 0; k < 5; k++) c[k] = in.readUnsignedByte() << 16 | in.readUnsignedByte() << 8 | in.readUnsignedByte();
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

    /** Places the glints (60 % over the plinth tops, the rest low over the arena floor), caustics and dust motes, each with its own
     *  phase, from a fixed seed. */
    private static void seed() {
        Random random = new Random(20261210L);
        glints = new float[GLINTS * 5];
        for (int i = 0; i < GLINTS; i++) {
            float x, y, z;
            if (i % 5 < 3 && anchors.length > 0) {
                int a = random.nextInt(anchors.length / 4) * 4;
                double ang = random.nextDouble() * Math.PI * 2, rr = Math.sqrt(random.nextDouble()) * anchors[a + 3];
                x = anchors[a] + (float) (Math.cos(ang) * rr);
                y = anchors[a + 1] + 0.1f + random.nextFloat() * 1.4f;
                z = anchors[a + 2] + (float) (Math.sin(ang) * rr);
            } else {
                double ang = random.nextDouble() * Math.PI * 2, rr = 4 + random.nextDouble() * 24;
                x = (float) (Math.cos(ang) * rr);
                y = 0.1f + random.nextFloat() * 2.5f;
                z = (float) (Math.sin(ang) * rr);
            }
            glints[i * 5] = x; glints[i * 5 + 1] = y; glints[i * 5 + 2] = z;
            glints[i * 5 + 3] = 0.25f + random.nextFloat() * 0.35f;
            glints[i * 5 + 4] = random.nextFloat();
        }
        caustics = new float[CAUSTICS * 8];
        for (int i = 0; i < CAUSTICS; i++) {
            double ang = random.nextDouble() * Math.PI * 2, rr = CAUSTIC_IN + Math.pow(random.nextDouble(), 2.5) * (CAUSTIC_OUT - CAUSTIC_IN);
            float[] c = {(float) (Math.cos(ang) * rr), (float) (Math.sin(ang) * rr), 4f, 0.25f,
                    random.nextFloat(), 0.4f + random.nextFloat() * 0.6f, 6f + random.nextFloat() * 6f, random.nextFloat() * 0.85f};
            System.arraycopy(c, 0, caustics, i * 8, 8);
        }
        motes = new float[MOTES * 5];
        for (int i = 0; i < MOTES; i++) {
            double ang = random.nextDouble() * Math.PI * 2, rr = Math.sqrt(random.nextDouble()) * 30;
            motes[i * 5] = (float) (Math.cos(ang) * rr);
            motes[i * 5 + 1] = 0.2f + random.nextFloat() * 1.5f;
            motes[i * 5 + 2] = (float) (Math.sin(ang) * rr);
            motes[i * 5 + 3] = 0.05f + random.nextFloat() * 0.07f;
            motes[i * 5 + 4] = random.nextFloat();
        }
    }
}
