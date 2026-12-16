package dev.raiddenplus.compat;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.arena.ArenaFx;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The rocks that push up out of the ground round the Max raid capture's ball as it lands, as in Sword, where cut 4's landing at frame
 * 705 (MaxCatchClient.LAND) throws rock up round the ball.
 * <p>Nine tilted deepslate plates ring the ball with five small chunks behind them (design). The camera's side (angle 0, the ground
 * shots' camera, MaxCatchClient.groundCam) has gaps between the plates so the low ground shot keeps the ball in view. Sizes are for a
 * ball of radius LAID_R and scale with the grown ball. The rocks are only drawn, never placed: vanilla deepslate textures through
 * entitySolid, lit by the world light at the ball, with the floor hiding the parts still under it.
 * <p>At LAND each rock rises over RISE with a small overshoot and a shake, with break particles, dust and a deepslate break sound. They
 * stay until the den is left (another level, a disconnect, or more than LEAVE blocks away) or a new capture starts. Their clock starts
 * at the landing, so they outlive MaxCatchClient's run.
 */
public final class MaxCatchRocks {
    /** Sword's frames (60 a second) for the rise. */
    private static final double RISE = 18;
    /** Blocks from the rocks that count as the den left (the raid's end teleports everyone out). */
    private static final double LEAVE = 48;
    /** The ball radius in blocks that every size and distance below is for. */
    private static final double LAID_R = 5.0 / 16 * 0.9375;
    /** Dust: deepslate's grey with a little of the Max den floor's pink. */
    private static final Vector3f DUST = new Vector3f(0x4A / 255f, 0x40 / 255f, 0x4C / 255f);
    private static final ResourceLocation DEEPSLATE = ResourceLocation.withDefaultNamespace("block/deepslate"),
            DEEPSLATE_TOP = ResourceLocation.withDefaultNamespace("block/deepslate_top"), COBBLED = ResourceLocation.withDefaultNamespace("block/cobbled_deepslate");

    /** One rock: a box (px, in its own frame: x across the ring, y up, z out from the ball) at angle ang (degrees round the ball from
     *  the camera's side) and dist blocks out, turned yaw and tilted (degrees; negative leans its top in, raising the near edge). */
    private record Rock(double ang, double dist, double yaw, double tilt, double[] lo, double[] hi, double delay, boolean plate) {
    }

    private static final Rock[] ROCKS = laid();

    /** The plates and the single-box chunks behind every other one. */
    private static Rock[] laid() {
        double[] angs = {48, 86, 122, 158, 194, 230, 266, 302, 336};
        int[] w = {5, 6, 5, 7, 6, 5, 6, 7, 5}, l = {6, 7, 6, 6, 7, 6, 7, 6, 6};
        List<Rock> out = new ArrayList<>();
        for (int i = 0; i < angs.length; i++) {
            out.add(new Rock(angs[i], 0.50 + 0.03 * (i % 3), (i * 23) % 30 - 15, -(38 + (i * 7) % 14),
                    new double[] {-w[i] / 2.0, -1, -l[i] / 2.0}, new double[] {w[i] / 2.0, 1.5, l[i] / 2.0}, 0.6 * (i % 5), true));
            if (i % 2 == 0) out.add(new Rock(angs[i] + 14, 0.82, (i * 31) % 90, 10, new double[] {-1.5, -2, -1.5}, new double[] {1.5, 2, 1.5}, 3.6, false));
        }
        return out.toArray(new Rock[0]);
    }

    /** One capture's rocks: the ball's rest (its centre), the floor under it, the camera's side (flat, unit) and the size. */
    private static final class Burst {
        final Vec3 ball;
        final double floor, scale;
        final double cx, cz;
        /** Sword frames since the landing when they started (up to a tick late); the wall clock runs on from there. */
        final double lag;
        final long start = System.nanoTime();
        final ClientLevel level;
        /** Per rock: its frame (3 x 3, columns x y z), its foot on the floor, and its highest corner over the foot once risen. */
        final double[][] m = new double[ROCKS.length][];
        final Vec3[] foot = new Vec3[ROCKS.length];
        final double[] top = new double[ROCKS.length];

        Burst(ClientLevel level, Vec3 ball, double floor, Vec3 camSide, double scale, double lag) {
            this.level = level;
            this.ball = ball;
            this.floor = floor;
            this.scale = scale;
            this.lag = lag;
            Vec3 c = camSide.multiply(1, 0, 1);
            if (c.lengthSqr() < 1e-6) c = new Vec3(0, 0, 1);
            c = c.normalize();
            cx = c.x;
            cz = c.z;
            for (int i = 0; i < ROCKS.length; i++) {
                Rock r = ROCKS[i];
                double a = Math.toRadians(r.ang), ca = Math.cos(a), sa = Math.sin(a);
                double ox = ca * cx + sa * cz, oz = -sa * cx + ca * cz;      // the camera's side turned ang round y
                double[] base = {oz, 0, ox, 0, 1, 0, -ox, 0, oz};           // rows: world x, y, z; columns: across, up, out
                double[] mm = mul(mul(base, rx(Math.toRadians(r.tilt))), ry(Math.toRadians(r.yaw)));
                m[i] = mm;
                foot[i] = new Vec3(ball.x + ox * r.dist * scale, floor, ball.z + oz * r.dist * scale);
                double hi = -1e9;
                for (int k = 0; k < 8; k++) {
                    double[] p = corner(r, k);
                    hi = Math.max(hi, (mm[3] * p[0] + mm[4] * p[1] + mm[5] * p[2]) / 16 * scale);
                }
                top[i] = hi;
            }
        }

        /** Sword frames since the landing. */
        double since() {
            return lag + (System.nanoTime() - start) / 1e9 * 60;
        }
    }

    private static @Nullable Burst set;

    private MaxCatchRocks() {
    }

    // ------------------------------------------------------------------ the timeline

    /** MaxCatchClient.tick, each client tick while a capture plays: f is its Sword frame and land the ball's touchdown, where the
     *  rocks start. */
    static void update(double f, int land, Vec3 ball, double floor, Vec3 camSide, double ballRadius) {
        Minecraft mc = Minecraft.getInstance();
        if (set != null || f < land || mc.level == null) return;
        set = new Burst(mc.level, ball, floor, camSide, Math.max(0.2, ballRadius) / LAID_R, f - land);
        burst(mc.level, set);
    }

    /** Every client tick (MaxCatchClient.init): clears them once the den is left (another level, or the player far from them). */
    static void tick(Minecraft mc) {
        Burst s = set;
        if (s == null) return;
        if (mc.level != s.level || mc.player == null) clear("another level");
        else if (Math.hypot(mc.player.getX() - s.ball.x, mc.player.getZ() - s.ball.z) > LEAVE) clear("the den left");
    }

    /** Clears them at once; they are only drawn, so nothing in the world needs putting back. */
    static void clear(String why) {
        if (set == null) return;
        set = null;
        RaidDenPlus.LOGGER.debug("Max catch rocks cleared ({})", why);
    }

    private static void burst(ClientLevel level, Burst s) {
        RandomSource rnd = level.getRandom();
        BlockState deep = Blocks.DEEPSLATE.defaultBlockState(), cobbled = Blocks.COBBLED_DEEPSLATE.defaultBlockState();
        for (int i = 0; i < ROCKS.length; i++) {
            Vec3 at = s.foot[i];
            double ox = at.x - s.ball.x, oz = at.z - s.ball.z, len = Math.max(1e-3, Math.hypot(ox, oz));
            ox /= len;
            oz /= len;
            for (int k = 0; k < (ROCKS[i].plate ? 4 : 2); k++) {
                double sp = 0.06 + rnd.nextDouble() * 0.08;
                level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, k % 2 == 0 ? deep : cobbled), at.x + (rnd.nextDouble() - 0.5) * 0.2 * s.scale,
                        s.floor + 0.08, at.z + (rnd.nextDouble() - 0.5) * 0.2 * s.scale, ox * sp, 0.12 + rnd.nextDouble() * 0.1, oz * sp);
            }
            for (int k = 0; k < 2; k++)
                level.addParticle(new DustParticleOptions(DUST, 1.6f + rnd.nextFloat() * 1.2f), at.x + ox * 0.15 * k, s.floor + 0.1, at.z + oz * 0.15 * k,
                        ox * 0.03, 0.01, oz * 0.03);
        }
        sound(SoundEvents.DEEPSLATE_BREAK, 0.6f, 1f);
        sound(SoundEvents.DEEPSLATE_PLACE, 0.7f, 0.8f);
        RaidDenPlus.LOGGER.debug("Max catch ball landed: {} deepslate rocks push up round it (scale {})", ROCKS.length,
                String.format(Locale.ROOT, "%.2f", s.scale));
    }

    private static void sound(SoundEvent event, float pitch, float volume) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(event, pitch, volume));
    }

    // ------------------------------------------------------------------ drawing (its own hook after the entities, MaxCatchClient.init)

    /** How far each rock is up g Sword frames after the landing (0 under the floor, 1 risen, a little over in the overshoot) and its
     *  sideways shake in blocks; null when it hasn't started rising. */
    private static double @Nullable [] pose(Burst s, int i, double g) {
        double u = (g - ROCKS[i].delay) / RISE;
        if (u <= 0) return null;
        if (u >= 1) return new double[] {1, 0};
        double b = u - 1, k = 1.4;
        return new double[] {1 + b * b * ((k + 1) * b + k), 0.025 * (1 - u) * Math.sin(g / 60 * 95 + i * 1.7) * s.scale};
    }

    private static boolean failed;

    /** This frame's rocks, after the entities (registered by MaxCatchClient.init on their own, as they outlive the capture). */
    static void submit(RenderLevelStageEvent context) {
        if (failed || set == null) return;
        try {
            draw(context);
        } catch (RuntimeException e) {
            failed = true;
            RaidDenPlus.LOGGER.warn("Couldn't draw the Max catch rocks, so they are turned off", e);
        }
    }

    private static void draw(RenderLevelStageEvent context) {
        Burst s = set;
        Minecraft mc = Minecraft.getInstance();
        if (s == null || mc.level != s.level) return;
        double f = s.since();
        double[][] poses = new double[ROCKS.length][];
        boolean any = false;
        for (int i = 0; i < ROCKS.length; i++) {
            poses[i] = pose(s, i, f);
            any |= poses[i] != null;
        }
        if (!any) return;
        var atlas = mc.getTextureAtlas(TextureAtlas.LOCATION_BLOCKS);
        TextureAtlasSprite side = atlas.apply(DEEPSLATE), top = atlas.apply(DEEPSLATE_TOP), chunk = atlas.apply(COBBLED);
        BlockPos at = BlockPos.containing(s.ball);
        int a = LevelRenderer.getLightColor(mc.level, at), b = LevelRenderer.getLightColor(mc.level, at.above());
        int light = LightTexture.pack(Math.max(LightTexture.block(a), LightTexture.block(b)), Math.max(LightTexture.sky(a), LightTexture.sky(b)));
        Vec3 cam = context.getCamera().getPosition();
        VertexConsumer out = mc.renderBuffers().bufferSource().getBuffer(RenderType.entitySolid(TextureAtlas.LOCATION_BLOCKS));
        for (int i = 0; i < ROCKS.length; i++) {
            if (poses[i] == null) continue;
            double[] m = s.m[i];
            double sink = (1 - poses[i][0]) * (s.top[i] + 0.06 * s.scale);
            // the shake runs across the ring (the frame's x column)
            double ox = s.foot[i].x + m[0] * poses[i][1] - cam.x, oy = s.floor - sink - cam.y, oz = s.foot[i].z + m[6] * poses[i][1] - cam.z;
            Rock r = ROCKS[i];
            box(out, r, m, ox, oy, oz, s.scale, light, r.plate ? side : chunk, r.plate ? top : chunk, i);
        }
        ArenaFx.drew();
    }

    /** Face corners (indices into corner(): bit 0 x, bit 1 y, bit 2 z), each wound anticlockwise seen from outside, with its outward
     *  normal in the rock's own frame. */
    private static final int[][] FACES = {
            {2, 6, 7, 3}, {1, 5, 4, 0},      // +y (top), -y
            {1, 3, 7, 5}, {4, 6, 2, 0},      // +x, -x
            {4, 5, 7, 6}, {0, 2, 3, 1}};     // +z, -z
    private static final double[][] NORMALS = {{0, 1, 0}, {0, -1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}};

    private static double[] corner(Rock r, int k) {
        return new double[] {(k & 1) == 0 ? r.lo[0] : r.hi[0], (k & 2) == 0 ? r.lo[1] : r.hi[1], (k & 4) == 0 ? r.lo[2] : r.hi[2]};
    }

    /** One solid box with every face, 16 texels a block on its sprite. */
    private static void box(VertexConsumer out, Rock r, double[] m, double ox, double oy, double oz, double scale, int light,
                            TextureAtlasSprite sides, TextureAtlasSprite caps, int seed) {
        for (int fi = 0; fi < 6; fi++) {
            int[] c = FACES[fi];
            double[] n = NORMALS[fi];
            float nx = (float) (m[0] * n[0] + m[1] * n[1] + m[2] * n[2]), ny = (float) (m[3] * n[0] + m[4] * n[1] + m[5] * n[2]),
                    nz = (float) (m[6] * n[0] + m[7] * n[1] + m[8] * n[2]);
            TextureAtlasSprite sp = fi < 2 ? caps : sides;
            // the face's two edges (c0 to c1, c0 to c3) in px: the texture runs along them from an offset that keeps it inside the sprite
            double[] p0 = corner(r, c[0]), p1 = corner(r, c[1]), p3 = corner(r, c[3]);
            double eu = dist(p0, p1), ev = dist(p0, p3);
            double u0 = Math.floorMod(seed * 5 + fi * 3, (int) Math.max(1, 16 - Math.ceil(eu))), v0 = Math.floorMod(seed * 7 + fi, (int) Math.max(1, 16 - Math.ceil(ev)));
            double[][] uv = {{u0, v0}, {u0 + eu, v0}, {u0 + eu, v0 + ev}, {u0, v0 + ev}};
            for (int k = 0; k < 4; k++) {
                double[] p = corner(r, c[k]);
                double x = (m[0] * p[0] + m[1] * p[1] + m[2] * p[2]) / 16 * scale, y = (m[3] * p[0] + m[4] * p[1] + m[5] * p[2]) / 16 * scale,
                        z = (m[6] * p[0] + m[7] * p[1] + m[8] * p[2]) / 16 * scale;
                out.addVertex((float) (ox + x), (float) (oy + y), (float) (oz + z), 0xFFFFFFFF, sp.getU((float) (Math.min(16, uv[k][0]) / 16)),
                        sp.getV((float) (Math.min(16, uv[k][1]) / 16)), OverlayTexture.NO_OVERLAY, light, nx, ny, nz);
            }
        }
    }

    private static double dist(double[] a, double[] b) {
        return Math.sqrt((a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1]) + (a[2] - b[2]) * (a[2] - b[2]));
    }

    // ------------------------------------------------------------------ 3 x 3 matrices (row major)

    private static double[] mul(double[] a, double[] b) {
        double[] o = new double[9];
        for (int i = 0; i < 3; i++)
            for (int j = 0; j < 3; j++) o[i * 3 + j] = a[i * 3] * b[j] + a[i * 3 + 1] * b[3 + j] + a[i * 3 + 2] * b[6 + j];
        return o;
    }

    private static double[] rx(double a) {
        double c = Math.cos(a), s = Math.sin(a);
        return new double[] {1, 0, 0, 0, c, -s, 0, s, c};
    }

    private static double[] ry(double a) {
        double c = Math.cos(a), s = Math.sin(a);
        return new double[] {c, 0, s, 0, 1, 0, -s, 0, c};
    }
}
