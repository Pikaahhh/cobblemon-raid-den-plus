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

/** The rocks pushed up out of the ground where the Max raid's ball lands. */
public final class MaxCatchRocks {
    private static final double RISE = 18;
    private static final double LEAVE = 48;
    private static final double LAID_R = 5.0 / 16 * 0.9375;
    private static final Vector3f DUST = new Vector3f(0x4A / 255f, 0x40 / 255f, 0x4C / 255f);
    private static final ResourceLocation DEEPSLATE = ResourceLocation.withDefaultNamespace("block/deepslate");
    private static final ResourceLocation DEEPSLATE_TOP = ResourceLocation.withDefaultNamespace("block/deepslate_top");
    private static final ResourceLocation COBBLED = ResourceLocation.withDefaultNamespace("block/cobbled_deepslate");

    private record Rock(double ang, double dist, double yaw, double tilt, double[] lo, double[] hi, double delay, boolean plate) {
    }

    private static final Rock[] ROCKS = laid();

    private static Rock[] laid() {
        double[] angs = {48, 86, 122, 158, 194, 230, 266, 302, 336};
        int[] w = {5, 6, 5, 7, 6, 5, 6, 7, 5};
        int[] l = {6, 7, 6, 6, 7, 6, 7, 6, 6};
        List<Rock> out = new ArrayList<>();
        for (int i = 0; i < angs.length; i++) {
            out.add(new Rock(angs[i], 0.50 + 0.03 * (i % 3), (i * 23) % 30 - 15, -(38 + (i * 7) % 14),
                    new double[]{-w[i] / 2.0, -1, -l[i] / 2.0}, new double[]{w[i] / 2.0, 1.5, l[i] / 2.0}, 0.6 * (i % 5), true));
            if (i % 2 == 0) {
                out.add(new Rock(angs[i] + 14, 0.82, (i * 31) % 90, 10, new double[]{-1.5, -2, -1.5}, new double[]{1.5, 2, 1.5}, 3.6,
                        false));
            }
        }
        return out.toArray(new Rock[0]);
    }

    private static final class Burst {
        final Vec3 ball;
        final double floor, scale;
        final double cx, cz;
        final double lag;
        final long start = System.nanoTime();
        final ClientLevel level;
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
                double a = Math.toRadians(r.ang);
                double ca = Math.cos(a);
                double sa = Math.sin(a);
                double ox = ca * cx + sa * cz;
                double oz = -sa * cx + ca * cz;
                double[] base = {oz, 0, ox, 0, 1, 0, -ox, 0, oz};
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

        double since() {
            return lag + (System.nanoTime() - start) / 1e9 * 60;
        }
    }

    private static @Nullable Burst set;

    private MaxCatchRocks() {
    }

    static void update(double f, int land, Vec3 ball, double floor, Vec3 camSide, double ballRadius) {
        Minecraft mc = Minecraft.getInstance();
        if (set != null || f < land || mc.level == null) return;
        set = new Burst(mc.level, ball, floor, camSide, Math.max(0.2, ballRadius) / LAID_R, f - land);
        burst(mc.level, set);
    }

    static void tick(Minecraft mc) {
        Burst s = set;
        if (s == null) return;
        if (mc.level != s.level || mc.player == null) {
            clear("another level");
        } else if (Math.hypot(mc.player.getX() - s.ball.x, mc.player.getZ() - s.ball.z) > LEAVE) {
            clear("the den left");
        }
    }

    static void clear(String why) {
        if (set == null) return;
        set = null;
        RaidDenPlus.LOGGER.debug("Max catch rocks cleared ({})", why);
    }

    private static void burst(ClientLevel level, Burst s) {
        RandomSource rnd = level.getRandom();
        BlockState deep = Blocks.DEEPSLATE.defaultBlockState();
        BlockState cobbled = Blocks.COBBLED_DEEPSLATE.defaultBlockState();
        for (int i = 0; i < ROCKS.length; i++) {
            Vec3 at = s.foot[i];
            double ox = at.x - s.ball.x;
            double oz = at.z - s.ball.z;
            double len = Math.max(1e-3, Math.hypot(ox, oz));
            ox /= len;
            oz /= len;
            for (int k = 0; k < (ROCKS[i].plate ? 4 : 2); k++) {
                double sp = 0.06 + rnd.nextDouble() * 0.08;
                level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, k % 2 == 0 ? deep : cobbled),
                        at.x + (rnd.nextDouble() - 0.5) * 0.2 * s.scale, s.floor + 0.08, at.z + (rnd.nextDouble() - 0.5) * 0.2 * s.scale,
                        ox * sp, 0.12 + rnd.nextDouble() * 0.1, oz * sp);
            }
            for (int k = 0; k < 2; k++) {
                level.addParticle(new DustParticleOptions(DUST, 1.6f + rnd.nextFloat() * 1.2f), at.x + ox * 0.15 * k, s.floor + 0.1,
                        at.z + oz * 0.15 * k, ox * 0.03, 0.01, oz * 0.03);
            }
        }
        sound(SoundEvents.DEEPSLATE_BREAK, 0.6f, 1f);
        sound(SoundEvents.DEEPSLATE_PLACE, 0.7f, 0.8f);
        RaidDenPlus.LOGGER.debug("Max catch ball landed: {} deepslate rocks push up round it (scale {})", ROCKS.length,
                String.format(Locale.ROOT, "%.2f", s.scale));
    }

    private static void sound(SoundEvent event, float pitch, float volume) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(event, pitch, volume));
    }

    private static double @Nullable [] pose(Burst s, int i, double g) {
        double u = (g - ROCKS[i].delay) / RISE;
        if (u <= 0) return null;
        if (u >= 1) return new double[]{1, 0};
        double b = u - 1;
        double k = 1.4;
        return new double[]{1 + b * b * ((k + 1) * b + k), 0.025 * (1 - u) * Math.sin(g / 60 * 95 + i * 1.7) * s.scale};
    }

    private static boolean failed;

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
        TextureAtlasSprite side = atlas.apply(DEEPSLATE);
        TextureAtlasSprite top = atlas.apply(DEEPSLATE_TOP);
        TextureAtlasSprite chunk = atlas.apply(COBBLED);
        BlockPos at = BlockPos.containing(s.ball);
        int a = LevelRenderer.getLightColor(mc.level, at);
        int b = LevelRenderer.getLightColor(mc.level, at.above());
        int light = LightTexture.pack(Math.max(LightTexture.block(a), LightTexture.block(b)),
                Math.max(LightTexture.sky(a), LightTexture.sky(b)));
        Vec3 cam = context.getCamera().getPosition();
        VertexConsumer out = mc.renderBuffers().bufferSource().getBuffer(RenderType.entitySolid(TextureAtlas.LOCATION_BLOCKS));
        for (int i = 0; i < ROCKS.length; i++) {
            if (poses[i] == null) continue;
            double[] m = s.m[i];
            double sink = (1 - poses[i][0]) * (s.top[i] + 0.06 * s.scale);
            double ox = s.foot[i].x + m[0] * poses[i][1] - cam.x;
            double oy = s.floor - sink - cam.y;
            double oz = s.foot[i].z + m[6] * poses[i][1] - cam.z;
            Rock r = ROCKS[i];
            box(out, r, m, ox, oy, oz, s.scale, light, r.plate ? side : chunk, r.plate ? top : chunk, i);
        }
        ArenaFx.drew();
    }

    private static final int[][] FACES = {{2, 6, 7, 3}, {1, 5, 4, 0}, {1, 3, 7, 5}, {4, 6, 2, 0}, {4, 5, 7, 6}, {0, 2, 3, 1}};
    private static final double[][] NORMALS = {{0, 1, 0}, {0, -1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}};

    private static double[] corner(Rock r, int k) {
        return new double[]{(k & 1) == 0 ? r.lo[0] : r.hi[0], (k & 2) == 0 ? r.lo[1] : r.hi[1], (k & 4) == 0 ? r.lo[2] : r.hi[2]};
    }

    private static void box(VertexConsumer out, Rock r, double[] m, double ox, double oy, double oz, double scale, int light,
            TextureAtlasSprite sides, TextureAtlasSprite caps, int seed) {
        for (int fi = 0; fi < 6; fi++) {
            int[] c = FACES[fi];
            double[] n = NORMALS[fi];
            float nx = (float) (m[0] * n[0] + m[1] * n[1] + m[2] * n[2]);
            float ny = (float) (m[3] * n[0] + m[4] * n[1] + m[5] * n[2]);
            float nz = (float) (m[6] * n[0] + m[7] * n[1] + m[8] * n[2]);
            TextureAtlasSprite sp = fi < 2 ? caps : sides;
            double[] p0 = corner(r, c[0]);
            double[] p1 = corner(r, c[1]);
            double[] p3 = corner(r, c[3]);
            double eu = dist(p0, p1);
            double ev = dist(p0, p3);
            double u0 = Math.floorMod(seed * 5 + fi * 3, (int) Math.max(1, 16 - Math.ceil(eu)));
            double v0 = Math.floorMod(seed * 7 + fi, (int) Math.max(1, 16 - Math.ceil(ev)));
            double[][] uv = {{u0, v0}, {u0 + eu, v0}, {u0 + eu, v0 + ev}, {u0, v0 + ev}};
            for (int k = 0; k < 4; k++) {
                double[] p = corner(r, c[k]);
                double x = (m[0] * p[0] + m[1] * p[1] + m[2] * p[2]) / 16 * scale;
                double y = (m[3] * p[0] + m[4] * p[1] + m[5] * p[2]) / 16 * scale;
                double z = (m[6] * p[0] + m[7] * p[1] + m[8] * p[2]) / 16 * scale;
                out.addVertex((float) (ox + x), (float) (oy + y), (float) (oz + z), 0xFFFFFFFF,
                        sp.getU((float) (Math.min(16, uv[k][0]) / 16)), sp.getV((float) (Math.min(16, uv[k][1]) / 16)),
                        OverlayTexture.NO_OVERLAY, light, nx, ny, nz);
            }
        }
    }

    private static double dist(double[] a, double[] b) {
        return Math.sqrt((a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1]) + (a[2] - b[2]) * (a[2] - b[2]));
    }

    private static double[] mul(double[] a, double[] b) {
        double[] o = new double[9];
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                o[i * 3 + j] = a[i * 3] * b[j] + a[i * 3 + 1] * b[3 + j] + a[i * 3 + 2] * b[6 + j];
            }
        }
        return o;
    }

    private static double[] rx(double a) {
        double c = Math.cos(a);
        double s = Math.sin(a);
        return new double[]{1, 0, 0, 0, c, -s, 0, s, c};
    }

    private static double[] ry(double a) {
        double c = Math.cos(a);
        double s = Math.sin(a);
        return new double[]{c, 0, s, 0, 1, 0, -s, 0, c};
    }
}
