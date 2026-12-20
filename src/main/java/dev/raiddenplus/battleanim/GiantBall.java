package dev.raiddenplus.battleanim;

import dev.raiddenplus.mega.DynamaxPalette;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.RaidRender;
import dev.raiddenplus.compat.SvRaidFxRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * The Dynamax ball's look, used wherever the ball is the Dynamax ball, at every size: in the hands from the moment it stops being the
 * player's own ball (BattleAnims' Frame.dynamaxBall, BattleBall), in the arena Dynamax's flight (arena.DynamaxShow) and through the Max
 * raid capture until it has shrunk back (compat.MaxCatchClient).
 * <ul>
 * <li>The ball: Cobblemon's own Premier Ball model (poke_ball.geo.json) drawn with TEXTURE, a Premier Ball texture in the same 64 x 32
 *     layout with the white shell painted pink-red (light at the poles to deep red by the band) and black insides; the band, button and
 *     ring are kept.</li>
 * <li>Three layers of energy on its two halves, each a box just outside the ball's outer layer, turned with the lid and bottom bones
 *     so they open with the ball: the lid's from y 5 up and the bottom's up to y 3 (geo px), leaving the band (y 3 to 5) and button as
 *     the plain ball. The colour layer (pink core to deep red rim, veins and a faint grid) is blended over the ball, unlit; the glow
 *     and two halo shells 0.8 and 1.8 px further out are added as light. No depth written, and faces turned away from the camera are
 *     left out.</li>
 * <li>Four frames at FRAMES_A_SECOND: the colour and glow textures change each frame (the glow's pulse is baked into them) and the
 *     halos' brightness follows HALO_PULSE as their vertex colour.</li>
 * </ul>
 * The layers are placed each frame from the drawn model's own cubes and bone poses ({@link #capture}), so they scale, turn and open
 * with it exactly. They are drawn after the entities and the main buffers' batch ({@link #drawQueued}), so they lie over the ball.
 */
public final class GiantBall {
    /** The Dynamax ball's own texture. */
    public static final ResourceLocation TEXTURE = RaidDenPlus.id("textures/dynamax/giant_ball.png");
    private static final ResourceLocation[] COLOUR = new ResourceLocation[4], GLOW = new ResourceLocation[4];
    private static final ResourceLocation[] HALO = {RaidDenPlus.id("textures/dynamax/halo_0.png"), RaidDenPlus.id("textures/dynamax/halo_1.png")};

    static {
        for (int f = 0; f < 4; f++) {
            COLOUR[f] = RaidDenPlus.id("textures/dynamax/energy_colour_f" + f + ".png");
            GLOW[f] = RaidDenPlus.id("textures/dynamax/energy_glow_f" + f + ".png");
        }
    }

    /** The frames' pace and the halos' brightness per frame. */
    static final double FRAMES_A_SECOND = 6;
    static final double[] HALO_PULSE = {1, 0.82, 0.66, 0.82};
    /** The textures' sizes in texels: the colour and glow textures (2 texels a model px), then the two halo shells' (1 a px). */
    private static final float[][] ATLAS = {{180, 17}, {110, 10}, {130, 12}};
    /** Each bone's middle in geo px (lid 0, bottom 1); outward from it is the outside of a face. */
    private static final float[][] MIDDLE = {{0, 6, 0}, {0, 2, 0}};

    /*
     * The faces: the bone (0 the lid, 1 the bottom), the 4 corners in poke_ball.geo.json px (corner k at uv (0,0) (1,0) (1,1) (0,1) of
     * its rect), and its rect in its texture (x, y, width, height in texels). The colour and glow textures share ENERGY (lid box x and z
     * +-4.35, y 5 to 8.35, top and 4 sides; bottom box +-4.35, y -0.35 to 3, underside and 4 sides); the halo shells are the same boxes
     * 0.8 and 1.8 px further out, with the band side's cut unchanged.
     */
    private static final float[][] ENERGY = {
            {0, 4.35f, 8.35f, 4.35f, -4.35f, 8.35f, 4.35f, -4.35f, 8.35f, -4.35f, 4.35f, 8.35f, -4.35f, 0f, 0f, 17f, 17f},   // lid top
            {0, 4.35f, 8.35f, 4.35f, 4.35f, 8.35f, -4.35f, 4.35f, 5f, -4.35f, 4.35f, 5f, 4.35f, 18f, 0f, 17f, 7f},   // lid east
            {0, 4.35f, 8.35f, -4.35f, -4.35f, 8.35f, -4.35f, -4.35f, 5f, -4.35f, 4.35f, 5f, -4.35f, 36f, 0f, 17f, 7f},   // lid north
            {0, -4.35f, 8.35f, -4.35f, -4.35f, 8.35f, 4.35f, -4.35f, 5f, 4.35f, -4.35f, 5f, -4.35f, 54f, 0f, 17f, 7f},   // lid west
            {0, -4.35f, 8.35f, 4.35f, 4.35f, 8.35f, 4.35f, 4.35f, 5f, 4.35f, -4.35f, 5f, 4.35f, 72f, 0f, 17f, 7f},   // lid south
            {1, 4.35f, -0.35f, -4.35f, -4.35f, -0.35f, -4.35f, -4.35f, -0.35f, 4.35f, 4.35f, -0.35f, 4.35f, 90f, 0f, 17f, 17f},   // bottom bottom
            {1, 4.35f, 3f, 4.35f, 4.35f, 3f, -4.35f, 4.35f, -0.35f, -4.35f, 4.35f, -0.35f, 4.35f, 108f, 0f, 17f, 7f},   // bottom east
            {1, 4.35f, 3f, -4.35f, -4.35f, 3f, -4.35f, -4.35f, -0.35f, -4.35f, 4.35f, -0.35f, -4.35f, 126f, 0f, 17f, 7f},   // bottom north
            {1, -4.35f, 3f, -4.35f, -4.35f, 3f, 4.35f, -4.35f, -0.35f, 4.35f, -4.35f, -0.35f, -4.35f, 144f, 0f, 17f, 7f},   // bottom west
            {1, -4.35f, 3f, 4.35f, 4.35f, 3f, 4.35f, 4.35f, -0.35f, 4.35f, -4.35f, -0.35f, 4.35f, 162f, 0f, 17f, 7f},   // bottom south
    };
    private static final float[][] HALO_0 = {
            {0, 5.15f, 9.15f, 5.15f, -5.15f, 9.15f, 5.15f, -5.15f, 9.15f, -5.15f, 5.15f, 9.15f, -5.15f, 0f, 0f, 10f, 10f},   // lid top
            {0, 5.15f, 9.15f, 5.15f, 5.15f, 9.15f, -5.15f, 5.15f, 5f, -5.15f, 5.15f, 5f, 5.15f, 11f, 0f, 10f, 4f},   // lid east
            {0, 5.15f, 9.15f, -5.15f, -5.15f, 9.15f, -5.15f, -5.15f, 5f, -5.15f, 5.15f, 5f, -5.15f, 22f, 0f, 10f, 4f},   // lid north
            {0, -5.15f, 9.15f, -5.15f, -5.15f, 9.15f, 5.15f, -5.15f, 5f, 5.15f, -5.15f, 5f, -5.15f, 33f, 0f, 10f, 4f},   // lid west
            {0, -5.15f, 9.15f, 5.15f, 5.15f, 9.15f, 5.15f, 5.15f, 5f, 5.15f, -5.15f, 5f, 5.15f, 44f, 0f, 10f, 4f},   // lid south
            {1, 5.15f, -1.15f, -5.15f, -5.15f, -1.15f, -5.15f, -5.15f, -1.15f, 5.15f, 5.15f, -1.15f, 5.15f, 55f, 0f, 10f, 10f},   // bottom bottom
            {1, 5.15f, 3f, 5.15f, 5.15f, 3f, -5.15f, 5.15f, -1.15f, -5.15f, 5.15f, -1.15f, 5.15f, 66f, 0f, 10f, 4f},   // bottom east
            {1, 5.15f, 3f, -5.15f, -5.15f, 3f, -5.15f, -5.15f, -1.15f, -5.15f, 5.15f, -1.15f, -5.15f, 77f, 0f, 10f, 4f},   // bottom north
            {1, -5.15f, 3f, -5.15f, -5.15f, 3f, 5.15f, -5.15f, -1.15f, 5.15f, -5.15f, -1.15f, -5.15f, 88f, 0f, 10f, 4f},   // bottom west
            {1, -5.15f, 3f, 5.15f, 5.15f, 3f, 5.15f, 5.15f, -1.15f, 5.15f, -5.15f, -1.15f, 5.15f, 99f, 0f, 10f, 4f},   // bottom south
    };
    private static final float[][] HALO_1 = {
            {0, 6.15f, 10.15f, 6.15f, -6.15f, 10.15f, 6.15f, -6.15f, 10.15f, -6.15f, 6.15f, 10.15f, -6.15f, 0f, 0f, 12f, 12f},   // lid top
            {0, 6.15f, 10.15f, 6.15f, 6.15f, 10.15f, -6.15f, 6.15f, 5f, -6.15f, 6.15f, 5f, 6.15f, 13f, 0f, 12f, 5f},   // lid east
            {0, 6.15f, 10.15f, -6.15f, -6.15f, 10.15f, -6.15f, -6.15f, 5f, -6.15f, 6.15f, 5f, -6.15f, 26f, 0f, 12f, 5f},   // lid north
            {0, -6.15f, 10.15f, -6.15f, -6.15f, 10.15f, 6.15f, -6.15f, 5f, 6.15f, -6.15f, 5f, -6.15f, 39f, 0f, 12f, 5f},   // lid west
            {0, -6.15f, 10.15f, 6.15f, 6.15f, 10.15f, 6.15f, 6.15f, 5f, 6.15f, -6.15f, 5f, 6.15f, 52f, 0f, 12f, 5f},   // lid south
            {1, 6.15f, -2.15f, -6.15f, -6.15f, -2.15f, -6.15f, -6.15f, -2.15f, 6.15f, 6.15f, -2.15f, 6.15f, 65f, 0f, 12f, 12f},   // bottom bottom
            {1, 6.15f, 3f, 6.15f, 6.15f, 3f, -6.15f, 6.15f, -2.15f, -6.15f, 6.15f, -2.15f, 6.15f, 78f, 0f, 12f, 5f},   // bottom east
            {1, 6.15f, 3f, -6.15f, -6.15f, 3f, -6.15f, -6.15f, -2.15f, -6.15f, 6.15f, -2.15f, -6.15f, 91f, 0f, 12f, 5f},   // bottom north
            {1, -6.15f, 3f, -6.15f, -6.15f, 3f, 6.15f, -6.15f, -2.15f, 6.15f, -6.15f, -2.15f, -6.15f, 104f, 0f, 12f, 5f},   // bottom west
            {1, -6.15f, 3f, 6.15f, 6.15f, 3f, 6.15f, 6.15f, -2.15f, 6.15f, -6.15f, -2.15f, 6.15f, 117f, 0f, 12f, 5f},   // bottom south
    };

    private static final float[][][] SHELLS = {ENERGY, HALO_0, HALO_1};

    /** The layers captured this frame, drawn after the entities ({@link #drawQueued}). */
    private static final List<Layers> QUEUED = new ArrayList<>();

    private static boolean warned;

    private GiantBall() {
    }

    /** One frame's layers as camera-relative quads (blocks from the eye, the view's rotation not applied). */
    public static final class Layers {
        /** Per layer (colour, glow, halo 0, halo 1) its quads: 4 corners x, y, z, u, v, then the ARGB colour's bits and the distance
         *  squared from the eye. */
        @SuppressWarnings("unchecked")
        private final List<float[]>[] quads = new List[] {new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>()};
        private final int frame;
        /** The Dynamax colours in use when the ball was posed. */
        private final DynamaxPalette palette = DynamaxPalette.current();

        private Layers(int frame) {
            this.frame = frame;
        }

        /** Queues these layers to be drawn over the ball this frame. */
        public void submit() {
            QUEUED.add(this);
        }
    }

    /**
     * Draws the queued layers after the main buffers' batch has been ended, so the ball is already drawn under them: every colour layer
     * blended (far quads first), then the glows and halos added on top. arena.ArenaFx runs this in its own phase after the entities.
     */
    public static void drawQueued() {
        if (QUEUED.isEmpty()) return;
        List<Layers> all = new ArrayList<>(QUEUED);
        QUEUED.clear();
        Minecraft.getInstance().renderBuffers().bufferSource().endBatch();
        for (int l = 0; l < 4; l++)
            for (Layers layers : all) {
                List<float[]> list = layers.quads[l];
                if (list.isEmpty()) continue;
                if (l == 0) list.sort((a, b) -> Float.compare(b[21], a[21]));
                DynamaxPalette p = layers.palette;
                RenderType type = l == 0 ? RaidRender.texColor("giant_ball_colour" + (p.red() ? "" : "_" + p.name), p.texture(COLOUR[layers.frame]),
                        RaidRender.Blend.TRANSLUCENT, false)
                        : SvRaidFxRenderer.glowType(p.texture(l == 1 ? GLOW[layers.frame] : HALO[l - 2]));
                RaidRender.draw(type, out -> {
                    for (float[] q : list) {
                        int argb = Float.floatToRawIntBits(q[20]);
                        for (int k = 0; k < 4; k++) out.addVertex(q[k * 5], q[k * 5 + 1], q[k * 5 + 2]).setUv(q[k * 5 + 3], q[k * 5 + 4]).setColor(argb);
                    }
                });
            }
    }

    /** Which of the 4 frames shows at t seconds on a steady clock. */
    static int frame(double t) {
        return (int) Math.floor(t * FRAMES_A_SECOND) & 3;
    }

    /**
     * The layers round the ball model just posed (its lid and bottom bones' turns still on, an open ball's included), drawn through
     * poseStack, at t seconds on a steady clock. Null when the model isn't Cobblemon's poke_ball.geo shape (logged once).
     * <p>Each bone's own cubes say where its geo px are in the drawn frame. ModelPart.visit gives every cube with its part's full pose
     * (the same chain ModelPart.render uses); the lid's 8 x 4 x 8 cube (geo -4..4, 4..8, -4..4) and the bottom's (y 0..4) fix where the
     * halves' middles are, and the lid's button (geo z -4.255, y 3 to 5) shows which way the part's y and z run against the geo's
     * (Cobblemon turns y down). Which way x runs doesn't matter: the boxes are even about x = 0, and faces are kept or dropped by their
     * outward side, so neither winding matters either.
     */
    public static @Nullable Layers capture(PosableModel poser, PoseStack poseStack, double t) {
        Object top = poser.getRootPart();
        if (!(top instanceof ModelPart root)) {
            warn("its model's root isn't a ModelPart");
            return null;
        }
        ModelPart.Cube[] main = new ModelPart.Cube[2];
        ModelPart.Cube[] button = new ModelPart.Cube[1];
        Matrix4f[] pose = new Matrix4f[2];
        root.visit(poseStack, (p, path, index, cube) -> {
            String name = path.substring(path.lastIndexOf('/') + 1);
            int b = name.equals("lid") ? 0 : name.equals("bottom") ? 1 : -1;
            if (b < 0) return;
            float dx = cube.maxX - cube.minX, dy = cube.maxY - cube.minY, dz = cube.maxZ - cube.minZ;
            if (main[b] == null && near(dx, 8) && near(dy, 4) && near(dz, 8)) {
                main[b] = cube;
                pose[b] = new Matrix4f(p.pose());
            } else if (b == 0 && near(dx, 2) && near(dy, 2) && Math.abs(dz) < 0.01f) button[0] = cube;
        });
        if (main[0] == null || main[1] == null) {
            warn("its lid or bottom 8 x 4 x 8 cube wasn't found (not poke_ball.geo.json's shape)");
            return null;
        }
        // which way the parts' y and z run against the geo's (by default Cobblemon's y down, z as the geo's)
        float sy = -1, sz = 1;
        if (button[0] != null) {
            sy = mid(button[0].minY, button[0].maxY) < mid(main[0].minY, main[0].maxY) ? 1 : -1;
            sz = button[0].minZ < mid(main[0].minZ, main[0].maxZ) ? 1 : -1;
        }
        // geo px to the part's own px per bone: part = s * geo + o, with o from its cube's middle
        float[][] o = new float[2][];
        for (int b = 0; b < 2; b++)
            o[b] = new float[] {mid(main[b].minX, main[b].maxX) - MIDDLE[b][0], mid(main[b].minY, main[b].maxY) - sy * MIDDLE[b][1],
                    mid(main[b].minZ, main[b].maxZ) - sz * MIDDLE[b][2]};
        int frame = frame(t);
        Layers layers = new Layers(frame);
        int g = (int) Math.round(255 * HALO_PULSE[frame]), halo = 0xFF000000 | g << 16 | g << 8 | g;
        Vector3f[] middle = new Vector3f[2];
        for (int b = 0; b < 2; b++) middle[b] = place(pose[b], o[b], sy, sz, MIDDLE[b][0], MIDDLE[b][1], MIDDLE[b][2]);
        for (int s = 0; s < 3; s++) {
            float[] atlas = ATLAS[s];
            for (float[] f : SHELLS[s]) {
                int b = (int) f[0];
                float[] q = quad(f, pose[b], o[b], sy, sz, middle[b], atlas[0], atlas[1]);
                if (q == null) continue;
                if (s == 0) {
                    float[] glow = q.clone();
                    q[20] = Float.intBitsToFloat(0xFFFFFFFF);
                    glow[20] = Float.intBitsToFloat(0xFFFFFFFF);
                    layers.quads[0].add(q);
                    layers.quads[1].add(glow);
                } else {
                    q[20] = Float.intBitsToFloat(halo);
                    layers.quads[1 + s].add(q);
                }
            }
        }
        return layers;
    }

    /** A face in the drawn frame, or null when its outside faces away from the eye (at the origin): its corners and UVs (a fiftieth of a
     *  texel in from its rect's edges, so every texel shows whole and none of the next face's), and its distance from the eye. */
    private static float @Nullable [] quad(float[] f, Matrix4f pose, float[] o, float sy, float sz, Vector3f middle, float aw, float ah) {
        Vector3f[] p = new Vector3f[4];
        for (int k = 0; k < 4; k++) p[k] = place(pose, o, sy, sz, f[1 + k * 3], f[2 + k * 3], f[3 + k * 3]);
        Vector3f mid = new Vector3f(p[0]).add(p[1]).add(p[2]).add(p[3]).mul(0.25f);
        Vector3f n = new Vector3f(p[1]).sub(p[0]).cross(new Vector3f(p[3]).sub(p[0]));
        if (n.dot(new Vector3f(mid).sub(middle)) < 0) n.negate();
        if (n.dot(mid) >= 0) return null;
        float rx = f[13], ry = f[14], rw = f[15], rh = f[16], e = 0.02f;
        float u0 = (rx + e) / aw, u1 = (rx + rw - e) / aw, v0 = (ry + e) / ah, v1 = (ry + rh - e) / ah;
        float[] uv = {u0, v0, u1, v0, u1, v1, u0, v1};
        float[] q = new float[22];
        for (int k = 0; k < 4; k++) {
            q[k * 5] = p[k].x;
            q[k * 5 + 1] = p[k].y;
            q[k * 5 + 2] = p[k].z;
            q[k * 5 + 3] = uv[k * 2];
            q[k * 5 + 4] = uv[k * 2 + 1];
        }
        q[21] = mid.lengthSquared();
        return q;
    }

    /** A bone's geo px point in the drawn frame. */
    private static Vector3f place(Matrix4f pose, float[] o, float sy, float sz, float x, float y, float z) {
        return pose.transformPosition(new Vector3f((x + o[0]) / 16f, (sy * y + o[1]) / 16f, (sz * z + o[2]) / 16f));
    }

    private static float mid(float a, float b) {
        return (a + b) / 2;
    }

    private static boolean near(float a, float b) {
        return Math.abs(Math.abs(a) - b) < 0.05f;
    }

    private static void warn(String why) {
        if (warned) return;
        warned = true;
        RaidDenPlus.LOGGER.warn("The Dynamax ball's energy layers can't be placed ({}), so the ball is drawn without them", why);
    }
}
