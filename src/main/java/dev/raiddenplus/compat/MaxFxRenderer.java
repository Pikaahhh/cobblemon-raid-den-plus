package dev.raiddenplus.compat;

import dev.raiddenplus.mega.DynamaxPalette;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Max raid effects, used in Max dens in place of the Tera raid ones and modelled on Sword's:
 * <ul>
 * <li>{@link #barrier}: the barrier, a cell net flowing over a see-through magenta bubble that is bright at the rim, with a ripple on
 *     each hit and its break (Sword's eg_cmn_G_Wall and eg_cmn_G_Wall_break). Called by SvRaidShieldRenderer.</li>
 * <li>{@link #beaten}: the boss bursting in cel-shaded puffs, a flash and rings, then a swirl drawn in as it shrinks (eg_down_wild),
 *     timed to SvRaidFxRenderer's win scene.</li>
 * <li>{@link #storm}: the storm that blows the raiders out (eg_coop_storm04): cloud rolling round and closing in, bolts and flying
 *     rock, for both the out-of-time scene and the blast after it, which ends on the HUD's white.</li>
 * </ul>
 * Textures are sv_den/max_*.png, pixel art. Everything is drawn in the world, depth tested, a few hundred quads at most, queued on
 * RaidRender after the entities with MaxDenRenderer.fxType's render types.
 */
final class MaxFxRenderer {
    private static final int PINK = 0xFF4FA8, HOT = 0xFF2E8C, RED = 0xFF2A5E, PALE = 0xFFC8E6;
    /** The bubble is a cube mapped onto a sphere: N squares along each face's side. TILE is the net texture's size in blocks. */
    private static final int N = 8;
    private static final double TILE = 8;
    private static final double RAISE = 1.1, BURST = 0.8, RIPPLE = 0.7;
    /** The bubble's corners as unit directions: faces 0 to 3 round the sides, 4 the top, 5 the bottom. */
    private static final Vec3[][][] DIRS = new Vec3[6][N + 1][N + 1];
    private static final int SIDES = 28;

    static {
        for (int i = 0; i <= N; i++) {
            for (int j = 0; j <= N; j++) {
                double a = Math.tan((2.0 * i / N - 1) * Math.PI / 4), b = Math.tan((2.0 * j / N - 1) * Math.PI / 4);
                for (int f = 0; f < 4; f++) {
                    double c = Math.cos(f * Math.PI / 2), s = Math.sin(f * Math.PI / 2);
                    DIRS[f][i][j] = new Vec3(c - s * a, b, s + c * a).normalize();
                }
                DIRS[4][i][j] = new Vec3(a, 1, b).normalize();
                DIRS[5][i][j] = new Vec3(a, -1, b).normalize();
            }
        }
    }

    private static long hitSeen;
    private static Vec3 hitFrom = new Vec3(0, 0, 1);
    private static int order;

    private record Cam(Vec3 pos, Vec3 right, Vec3 up) {
    }

    /** One explosion puff: position, half size, how far through its life (0 to 1) and a seed. */
    private record Puff(Vec3 at, double half, double age, int seed) {
    }

    private MaxFxRenderer() {
    }

    private static void draw(RenderLevelStageEvent ctx, String texture, boolean blend, Consumer<VertexConsumer> body) {
        // The boss's Dynamax colours. They are read now because light() maps colours later, while the body runs. The barrier
        // (max_wall_*) always stays red.
        DynamaxPalette palette = texture.startsWith("max_wall") ? DynamaxPalette.RED : DynamaxPalette.current();
        if (!palette.red()) texture = palette.texture(texture);
        Consumer<VertexConsumer> drawn = palette.red() ? body : out -> {
            DynamaxPalette before = DynamaxPalette.use(palette);
            try {
                body.accept(out);
            } finally {
                DynamaxPalette.use(before);
            }
        };
        RaidRender.submit(order++, MaxDenRenderer.fxType("max_fx_" + (blend ? "blend_" : "add_") + texture, blend, texture), drawn);
    }

    private static Cam cam() {
        Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        Vector3f up = new Vector3f(camera.getUpVector()), right = new Vector3f(camera.getLookVector()).cross(up).normalize();
        return new Cam(camera.getPosition(), new Vec3(right.x(), right.y(), right.z()), new Vec3(up.x(), up.y(), up.z()));
    }

    private static double now() {
        return (System.nanoTime() / 1_000_000L % 600_000L) / 1000.0;
    }

    private static double rnd(int i, int salt) {
        return SvRaidFxRenderer.rnd(i, salt);
    }

    private static double ease(double x) {
        return SvRaidFxRenderer.ease(x);
    }

    private static Vec3 fib(int i, int n) {
        return SvRaidFxRenderer.fib(i, n);
    }

    /** The point this far from c towards the camera (away from it when negative). */
    private static Vec3 towards(Cam cam, Vec3 c, double far) {
        return c.add(cam.pos.subtract(c).normalize().scale(far));
    }

    /** The barrier round the boss: standing, going up (kind FX_RAISE) or breaking (FX_BREAK), t seconds in. */
    static void barrier(RenderLevelStageEvent ctx, Entity boss, int kind, double t) {
        Cam cam = cam();
        order = 40;
        double time = now(), r = SvRaidShieldSize.radius(boss);
        Vec3 c = SvRaidShieldSize.middle(boss);
        if (kind == SvRaidShield.FX_BREAK) {
            broken(ctx, cam, boss, c, r, t, time);
            return;
        }
        double up = kind == SvRaidShield.FX_RAISE ? t / RAISE : 9;
        if (up < 1.4) {
            // the glow it rises out of, and a ring spreading once it is up
            double k = up < 0.5 ? up * 2 : Math.max(0, 1 - (up - 0.5) / 0.9);
            Vec3 near = towards(cam, c, r * 0.7);
            draw(ctx, "max_orb", false, out -> bill(out, cam, near, r * (0.25 + 0.6 * ease(up)), 0xFFFFFF, k));
            if (up > 0.6) {
                double u = (up - 0.6) / 0.8;
                draw(ctx, "max_ring", false, out -> halo(out, cam, c, r * (1.1 + 0.5 * ease(u)), 0xFFFFFF, 1 - u));
            }
        }
        bubble(ctx, cam, boss, c, r, time, up, "max_wall_net", 1);
        hit(ctx, cam, c, r);
    }

    /** How far through a hit's ripple it is, 0 to 1 (1 means none). When a new hit starts, the ripple's origin is set towards the
     *  player's own Pokémon, or the player. */
    private static double ripple(Entity boss, Vec3 c) {
        long at = SvRaidShieldClient.hitTime();
        if (at != hitSeen) {
            hitSeen = at;
            Entity by = SvRaidFxClient.own();
            if (by == null || by == boss) by = Minecraft.getInstance().player;
            if (by != null) {
                Vec3 to = by.position().add(0, by.getBbHeight() * 0.7, 0).subtract(c).normalize();
                int n = (int) (at >>> 20 & 1023);
                to = to.add((rnd(n, 1) - 0.5) * 0.5, (rnd(n, 2) - 0.2) * 0.5, (rnd(n, 3) - 0.5) * 0.5);
                hitFrom = new Vec3(to.x, Math.max(-0.1, to.y), to.z).normalize();
            }
        }
        return at == 0 ? 1 : Math.min(1, (System.nanoTime() - at) / 1e9 / RIPPLE);
    }

    /** Where a hit lands: a flash and sparks off the skin. */
    private static void hit(RenderLevelStageEvent ctx, Cam cam, Vec3 c, double r) {
        long at = SvRaidShieldClient.hitTime();
        double u = at == 0 ? 1 : (System.nanoTime() - at) / 1e9 / RIPPLE;
        if (u >= 1 || u < 0) return;
        Vec3 from = hitFrom, p = c.add(from.scale(r * 1.02));
        if (u < 0.45) draw(ctx, "max_flash", false, out -> bill(out, cam, p, 1.2 + 1.6 * u / 0.45, 0xFFFFFF, 1 - u / 0.45));
        draw(ctx, "white", false, out -> {
            for (int i = 0; i < 18; i++) {
                Vec3 d = from.add(fib(i, 18).scale(0.9)).normalize();
                Vec3 q = p.add(d.scale((1.2 + 2.2 * rnd(i, 5)) * ease(u * 0.7 + 0.1))).add(0, -1.6 * u * u, 0);
                bill(out, cam, q, 0.06 + 0.07 * rnd(i, 6), i % 3 == 0 ? PALE : PINK, 1 - u);
            }
        });
    }

    /** The bubble: its see-through skin, then its glowing net. up is how far it has risen (1 or more when fully up), k its brightness.
     *  With a null boss only the net is drawn, with no ripple. */
    private static void bubble(RenderLevelStageEvent ctx, Cam cam, @Nullable Entity boss, Vec3 c, double r, double time, double up, String net, double k) {
        double u = boss == null ? 1 : ripple(boss, c), flash = Math.max(0, 1 - u * 2.5) * 0.35;
        Vec3 from = hitFrom;
        double ringAt = 2.6 * ease(u * 0.9);
        double spin = time * 0.06, cs = Math.cos(spin), sn = Math.sin(spin);
        // it rises from the bottom: everything below edge (a height from -1 to 1) is shown, and the edge itself is bright
        double edge = up >= 1 ? 9 : -1.1 + 2.3 * ease(up), pulse = 0.92 + 0.08 * Math.sin(time * 2.2);
        Vec3[][][] at = new Vec3[6][N + 1][N + 1];
        float[][][] rim = new float[6][N + 1][N + 1], lit = new float[6][N + 1][N + 1];
        for (int f = 0; f < 6; f++) {
            for (int i = 0; i <= N; i++) {
                for (int j = 0; j <= N; j++) {
                    Vec3 d0 = DIRS[f][i][j], d = new Vec3(d0.x * cs - d0.z * sn, d0.y, d0.x * sn + d0.z * cs);
                    Vec3 p = c.add(d.scale(r));
                    double facing = d.dot(cam.pos.subtract(p).normalize()), side = 1 - Math.abs(facing);
                    double there = Math.max(0, Math.min(1, (edge - d.y) * 5));
                    // the far half is dimmer, seen through the near half
                    double back = facing < 0 ? 0.45 : 1, e = side * side;
                    double wave = u >= 1 ? 0 : Math.max(0, 1 - Math.abs(Math.acos(Math.max(-1, Math.min(1, d.dot(from)))) - ringAt) / 0.34) * (1 - u * 0.8);
                    rim[f][i][j] = (float) (there * (back * (0.14 + 0.5 * e) + flash * 0.5 + 0.3 * wave));
                    double top = up >= 1 ? 0 : Math.max(0, 1 - Math.abs(edge - d.y) * 4);
                    lit[f][i][j] = (float) Math.min(1, k * there * (back * pulse * (0.2 + 0.75 * e) + flash + 1.8 * wave + top));
                    at[f][i][j] = p.subtract(cam.pos);
                }
            }
        }
        double tiles = Math.max(0.5, Math.round(4 * r * Math.PI / 2 / TILE) / 4.0);
        if (boss != null) draw(ctx, "max_wall_skin", true, out -> faces(out, at, rim, tiles, -time * 0.015, time * 0.02, true));
        draw(ctx, net, false, out -> faces(out, at, lit, tiles, time * 0.012, time * 0.045, false));
    }

    private static void faces(VertexConsumer out, Vec3[][][] at, float[][][] k, double tiles, double du, double dv, boolean blend) {
        float ou = (float) (du % 1), ov = (float) (dv % 1);
        for (int f = 0; f < 6; f++) {
            double u0 = f < 4 ? f * tiles : 0;
            for (int i = 0; i < N; i++) {
                for (int j = 0; j < N; j++) {
                    if (k[f][i][j] + k[f][i + 1][j] + k[f][i + 1][j + 1] + k[f][i][j + 1] < 0.02f) continue;
                    for (int q = 0; q < 4; q++) {
                        int a = i + (q == 1 || q == 2 ? 1 : 0), b = j + (q >= 2 ? 1 : 0);
                        Vec3 p = at[f][a][b];
                        int g = Math.round(Math.max(0, Math.min(1, k[f][a][b])) * 255), col = blend ? g << 24 | 0xFFFFFF : 0xFF000000 | g << 16 | g << 8 | g;
                        v(out, p.x, p.y, p.z, (float) (u0 + tiles * a / N) + ou, (float) (tiles * b / N) + ov, col);
                    }
                }
            }
        }
    }

    private static void broken(RenderLevelStageEvent ctx, Cam cam, Entity boss, Vec3 c, double r, double t, double time) {
        if (t < BURST) {
            // cracks spread over it, flickering brighter up to the burst
            double k = t < 0.25 ? 1.2 : 1.6 + 1.6 * (t - 0.25) / (BURST - 0.25) + (((int) (t * 20) & 1) == 0 ? 0.7 : 0);
            bubble(ctx, cam, boss, c, r, time, 9, "max_wall_net", 1);
            bubble(ctx, cam, null, c, r * 1.005, time, 9, "max_wall_crack", k);
            return;
        }
        double b = t - BURST;
        if (b < 0.45) {
            double u = b / 0.45;
            Vec3 near = towards(cam, c, r * 0.8);
            draw(ctx, "max_orb", false, out -> bill(out, cam, near, r * (0.8 + 0.5 * u), 0xFFFFFF, 1 - u));
            draw(ctx, "max_flash", false, out -> bill(out, cam, near, r * (1 + 0.5 * u), 0xFFFFFF, 1 - u));
        }
        if (b < 0.9) {
            double u = b / 0.9;
            draw(ctx, "max_ring", false, out -> {
                halo(out, cam, c, r * (1 + 1.2 * ease(u)), 0xFFFFFF, 1 - u);
                floor(out, cam, new Vec3(c.x, boss.getY() + 0.1, c.z), r * (0.9 + 1.5 * ease(u)), 0xFFFFFF, 0.8 * (1 - u));
            });
        }
        // pieces of the net thrown out, tumbling and falling, with sparks
        double fade = Math.max(0, 1 - b / 1.5);
        if (fade <= 0) return;
        draw(ctx, "max_wall_net", false, out -> {
            for (int i = 0; i < 120; i++) {
                Vec3 d = fib(i, 120);
                if (d.y < -0.6) continue;
                Vec3[] ax = SvRaidFxRenderer.tumble(i, b * (3 + 5 * rnd(i, 7)));
                double half = (0.35 + 0.35 * rnd(i, 8)) * Math.max(0.15, 1 - 0.6 * b);
                float s = (float) (half * 2 / TILE);   // same texel density as the bubble's net
                quad(out, flung(c, d, r, b, i).subtract(cam.pos), ax[0].scale(half), ax[1].scale(half), (float) rnd(i, 9), (float) rnd(i, 10), s, s,
                        light(0xFFFFFF, fade));
            }
        });
        draw(ctx, "white", false, out -> {
            for (int i = 0; i < 90; i++) {
                Vec3 p = flung(c, fib(i, 90), r, b * 1.2, i + 40);
                double tw = 0.6 + 0.4 * Math.sin(b * 16 + i * 1.9);
                bill(out, cam, p, 0.06 + 0.11 * rnd(i, 12), i % 4 == 0 ? 0xFFFFFF : i % 4 == 1 ? PALE : PINK, fade * tw);
            }
        });
    }

    /** Where a piece of the broken bubble is b seconds after the burst: flung out fast, slowing, and falling. */
    private static Vec3 flung(Vec3 c, Vec3 n, double r, double b, int i) {
        double far = r + (2.5 + 4.5 * rnd(i, 17)) * (1 - Math.exp(-3 * b));
        return c.add(n.scale(far)).add(0, -2.6 * b * b, 0);
    }

    /** The boss beaten: explosions over its body as it whitens (frames 0 to 80), the great explosion (from 78; the giant is swapped for
     *  its normal-size copy at 85), then the light drawn in as it shrinks (96 to 152). Frames are SvRaidFxClient's BEATEN scene. */
    static void beaten(RenderLevelStageEvent ctx, SvRaidFxClient.Scene s, double f, Vec3 feet, @Nullable Entity boss) {
        Cam cam = cam();
        order = 10;
        double h = Math.max(1, s.height), w = Math.max(0.6, Math.min(s.width, h * 1.2));
        Vec3 c = feet.add(0, h * 0.5, 0);
        float white = SvRaidFxClient.bossLight(s);
        if (white > 0.02f && f < 85) {   // a glow behind it as it whitens, so only its edge shows
            Vec3 behind = towards(cam, c, -w * 0.4);
            draw(ctx, "max_orb", false, out -> bill(out, cam, behind, h * 0.72, HOT, 0.5 * white));
        }
        List<Puff> puffs = new ArrayList<>();
        // one explosion after another over its body, on the side facing the camera
        if (f < 100) {
            for (int i = 0; i < 15; i++) {
                double born = 1 + i * 5.2, age = (f - born) / 24;
                if (age < 0 || age >= 1) continue;
                Vec3 d = fib((i * 7) % 15, 15), p = towards(cam, c.add(d.x * w * 0.42, d.y * h * 0.4, d.z * w * 0.42), w * 0.4);
                for (int j = 0; j < 3; j++) {
                    Vec3 o = fib(i * 3 + j, 45).scale(h * 0.07 * ease(age * 2));
                    puffs.add(new Puff(p.add(o).add(0, h * 0.04 * age, 0), h * (0.05 + 0.035 * rnd(i, j)) * (0.5 + 0.5 * ease(age * 4)), age, i * 3 + j));
                }
                if (age < 0.3) {
                    double a = 1 - age / 0.3;
                    draw(ctx, "max_flash", false, out -> bill(out, cam, p, h * 0.16 * (1.3 - 0.5 * a), 0xFFFFFF, a));
                }
            }
        }
        // bolts of power running off it
        if (f >= 14 && f < 84) {
            int step = (int) (f / 5);
            draw(ctx, "max_bolt", false, out -> {
                for (int j = 0; j < 2; j++) {
                    int seed = step * 2 + j;
                    double a = rnd(seed, 1) * Math.PI * 2, rad = w * (0.3 + 0.3 * rnd(seed, 2));
                    Vec3 foot = feet.add(Math.cos(a) * rad, h * 0.15 * rnd(seed, 3), Math.sin(a) * rad);
                    bolt(out, cam, foot, h * (0.6 + 0.5 * rnd(seed, 4)), h * 0.16, (int) (4 * rnd(seed, 5)), PINK, 0.9);
                }
            });
        }
        if (f >= 45 && f < 70) {
            double u = (f - 45) / 25;
            draw(ctx, "max_ring", false, out -> halo(out, cam, c, h * (0.2 + 0.6 * ease(u)), 0xFFFFFF, 0.8 * (1 - u)));
        }
        if (f >= 78) explosion(ctx, cam, f, feet, c, h, w, puffs);
        // the rest of the power drawn in as it shrinks to its normal size
        if (f >= 96 && f < 152) {
            double u = (f - 96) / 56, own = boss == null ? h * 0.3 : Math.min(h, SvRaidIntroClient.drawnHeight(boss));
            Vec3 in = feet.add(0, own * 0.5, 0);
            double k = Math.min(1, Math.min(u * 5, (1 - u) * 3)) * 0.8;
            draw(ctx, "max_swirl", false, out -> {
                for (int i = 0; i < 2; i++) {
                    double half = (h * 0.95 * (1 - ease(u)) + own * 0.35) * (1 - 0.3 * i);
                    spun(out, cam, in, half, -f * 0.16 - i * 1.7, 0xFFFFFF, k * (1 - 0.35 * i));
                }
            });
        }
        if (f >= 153 && f < 220) {
            double u = (f - 153) / 67;
            draw(ctx, "max_ring", false, out -> floor(out, cam, feet.add(0, 0.1, 0), 1.5 + 5 * ease(u), PINK, 0.8 * (1 - u)));
        }
        if (!puffs.isEmpty()) {
            order = 40;
            puffs(ctx, cam, puffs);
        }
    }

    /** The great explosion, from frame 78; adds its puffs to the list. */
    private static void explosion(RenderLevelStageEvent ctx, Cam cam, double f, Vec3 feet, Vec3 c, double h, double w, List<Puff> puffs) {
        double t = (f - 78) / 60;
        for (int i = 0; i < 12; i++) {   // its heart, over the boss
            double age = (f - 78 - i % 3) / (34 + 14 * rnd(i, 1));
            if (age < 0 || age >= 1) continue;
            Vec3 d = fib(i, 12), p = towards(cam, c.add(d.x * w * 0.45, d.y * h * 0.4, d.z * w * 0.45).add(d.scale(h * 0.12 * t)), w * 0.35);
            puffs.add(new Puff(p, h * (0.22 + 0.09 * rnd(i, 2)) * (0.55 + 0.45 * ease(t / 0.15)), age, 100 + i));
        }
        for (int i = 0; i < 44; i++) {   // thrown out all round
            double age = (f - 80 - 4 * rnd(i, 3)) / (40 + 34 * rnd(i, 4));
            if (age < 0 || age >= 1) continue;
            Vec3 d = fib(i, 44);
            d = new Vec3(d.x, d.y * 0.75 + 0.25, d.z).normalize();
            double far = h * (0.2 + (0.35 + 0.55 * rnd(i, 5)) * (1 - Math.exp(-t / 0.22)));
            puffs.add(new Puff(c.add(d.scale(far)).add(0, h * 0.1 * t, 0), h * (0.07 + 0.08 * rnd(i, 6)) * (0.5 + 0.5 * ease(t / 0.2)), age, 200 + i));
        }
        for (int i = 0; i < 20; i++) {   // and along the floor
            double age = (f - 84) / (44 + 24 * rnd(i, 7));
            if (age < 0 || age >= 1) continue;
            double a = i * Math.PI * 2 / 20 + rnd(i, 8) * 0.25, far = w * 0.3 + h * 1.1 * (1 - Math.exp(-t / 0.4)), half = h * (0.06 + 0.05 * rnd(i, 9));
            puffs.add(new Puff(feet.add(Math.cos(a) * far, half * 0.7, Math.sin(a) * far), half, 0.15 + 0.85 * age, 300 + i));
        }
        int was = order;
        if (f < 104) {   // its flash, in front of the puffs
            double u = (f - 78) / 26;
            Vec3 near = towards(cam, c, w * 0.6);
            order = 50;
            draw(ctx, "max_flash", false, out -> bill(out, cam, near, h * (0.9 + 0.5 * u), 0xFFFFFF, 1 - u * 1.3));
            draw(ctx, "max_orb", false, out -> bill(out, cam, near, h * (0.5 + 0.6 * ease(u)), HOT, 0.8 - u));
            order = was;
        }
        if (f >= 80 && f < 140) {
            double u = (f - 80) / 60;
            draw(ctx, "max_ring", false, out -> {
                halo(out, cam, c, h * (0.35 + ease(u)), 0xFFFFFF, 1 - u);
                floor(out, cam, feet.add(0, 0.12, 0), h * (0.4 + 1.4 * ease(u)), PALE, 1 - u);
            });
        }
        if (f >= 82 && f < 200) {
            draw(ctx, "white", false, out -> {
                for (int i = 0; i < 110; i++) {
                    double life = 0.8 + 1.1 * rnd(i, 10), tt = (f - 82) / 60, u = tt / life;
                    if (u >= 1) continue;
                    Vec3 p = c.add(fib(i, 110).scale(h * (0.25 + (0.4 + 0.9 * rnd(i, 11)) * (1 - Math.exp(-tt / 0.35))))).add(0, -0.9 * tt * tt, 0);
                    if (p.y < feet.y + 0.1) continue;
                    bill(out, cam, p, 0.07 + 0.12 * rnd(i, 13), i % 5 == 0 ? 0xFFFFFF : i % 3 == 0 ? RED : PINK, (1 - u) * (0.7 + 0.3 * Math.sin(tt * 18 + i)));
                }
            });
        }
    }

    /** Draws the puffs far to near, since they hide one another. */
    private static void puffs(RenderLevelStageEvent ctx, Cam cam, List<Puff> all) {
        all.sort((a, b) -> Double.compare(b.at.distanceToSqr(cam.pos), a.at.distanceToSqr(cam.pos)));
        draw(ctx, "max_puff", true, out -> {
            for (Puff p : all) {
                int stage = p.age < 0.1 ? 0 : p.age < 0.5 ? 1 : p.age < 0.78 ? 2 : 3, turn = p.seed * 7 & 3;
                // only quarter turns and flips, so the pixel art stays square
                Vec3 r = turn == 0 ? cam.right : turn == 1 ? cam.up : turn == 2 ? cam.right.scale(-1) : cam.up.scale(-1);
                Vec3 u = turn == 0 ? cam.up : turn == 1 ? cam.right.scale(-1) : turn == 2 ? cam.up.scale(-1) : cam.right;
                if ((p.seed * 5 & 4) != 0) r = r.scale(-1);
                quad(out, p.at.subtract(cam.pos), r.scale(p.half), u.scale(p.half), stage * 0.25f, 0, 0.25f, 1, 0xFFFFFFFF);
            }
        });
    }

    /** The storm over the den at the raid's end, f frames into the scene. blast is the final blast (SvRaidFx.LOSE), which the HUD's
     *  white takes over at frame 260. */
    static void storm(RenderLevelStageEvent ctx, SvRaidFxClient.Scene s, double f, Vec3 feet, boolean blast) {
        Cam cam = cam();
        order = 10;
        double g = blast ? 1 : ease(f / 100), go = blast ? ease((f - 130) / 125) : 0, time = now();
        double turn = f / 60 * (1 + go);
        // the cloud lights up with each bolt
        int step = (int) (f / 7);
        double since = f / 7 - step;
        boolean struck = rnd(step, 31) < 0.35 + 0.45 * go;
        double flash = struck ? Math.max(0, 1 - since * 1.6) : 0;
        // the cloud turning overhead and coming down
        double top = 26 - 9 * g - 3 * go, wide = 34, a = turn * 1.1;
        Vec3 over = feet.add(0, top, 0).subtract(cam.pos);
        Vec3 ax = new Vec3(Math.cos(a) * wide, 0, Math.sin(a) * wide), az = new Vec3(-Math.sin(a) * wide, 0, Math.cos(a) * wide);
        int lit = (int) (190 + 65 * flash);
        draw(ctx, "max_storm", true, out -> quad(out, over, ax, az, 0, 0, 1, 1, (int) (235 * g) << 24 | lit << 16 | lit << 8 | lit));
        // bands of cloud closing in round the arena, the inner ones turning faster
        draw(ctx, "max_squall", true, out -> {
            band(out, cam, feet, 34 - 8 * g - 6 * go, -1, 24, turn * 0.22, 10, 0.95 * g, flash);
            band(out, cam, feet, 27 - 9 * g - 5 * go, -1, 19, turn * 0.42, 7, 0.85 * g, flash);
            band(out, cam, feet, 18 - 8.5 * g, -0.5, 13, turn * 0.8, 4, 0.7 * g, flash);
        });
        // rock and sparks caught up in the storm
        draw(ctx, "max_chip", true, out -> {
            for (int i = 0; i < 46; i++) {
                double up = (f / 60 * (0.16 + 0.16 * rnd(i, 1)) + rnd(i, 2)) % 1, r = (6 + 14 * rnd(i, 3)) * (1.1 - 0.25 * up);
                double an = i * 2.39996 + turn * (1.6 + 1.2 * rnd(i, 4));
                Vec3 p = feet.add(Math.cos(an) * r, up * 13, Math.sin(an) * r);
                if (p.distanceToSqr(cam.pos) < 9) continue;
                double half = (0.22 + 0.3 * rnd(i, 5)) * Math.min(1, up * 8) * Math.min(1, (1 - up) * 4) * g;
                int cell = i & 3;
                quad(out, p.subtract(cam.pos), cam.right.scale(half), cam.up.scale(half), (cell & 1) * 0.5f, (cell >> 1) * 0.5f, 0.5f, 0.5f, 0xFFFFFFFF);
            }
        });
        draw(ctx, "white", false, out -> {
            for (int i = 0; i < 70; i++) {
                double up = (f / 60 * (0.3 + 0.4 * rnd(i, 6)) + rnd(i, 7)) % 1, r = 3 + 17 * rnd(i, 8);
                double an = i * 2.39996 + turn * 2.2;
                Vec3 p = feet.add(Math.cos(an) * r, up * 15, Math.sin(an) * r);
                if (p.distanceToSqr(cam.pos) < 9) continue;
                bill(out, cam, p, 0.07 + 0.07 * rnd(i, 9), i % 4 == 0 ? PALE : HOT, g * Math.min(1, (1 - up) * 3) * 0.9);
            }
        });
        // up to three bolts at a time, each striking the ground briefly
        if (struck && g > 0.2 && since < 0.75) {
            double k = since < 0.4 ? 1 : 1 - (since - 0.4) / 0.35;
            int many = 1 + (int) (2.99 * rnd(step, 32) * (0.5 + 0.5 * go));
            draw(ctx, "max_bolt", false, out -> {
                for (int j = 0; j < many; j++) bolt(out, cam, strike(feet, step * 3 + j, g), top + 1, 4.4, (int) (4 * rnd(step * 3 + j, 35)), 0xFFFFFF, k);
            });
            draw(ctx, "max_flash", false, out -> {
                for (int j = 0; j < many; j++) bill(out, cam, strike(feet, step * 3 + j, g).add(0, 0.5, 0), 2.2, 0xFFFFFF, k);
            });
            draw(ctx, "max_ring", false, out -> {
                for (int j = 0; j < many; j++) floor(out, cam, strike(feet, step * 3 + j, g).add(0, 0.3, 0), 1 + 3.5 * since, PINK, k);
            });
        }
        if (!blast) return;
        // the blast: the boss's power swells, then a wall of storm sweeps out over everyone into the white
        Vec3 c = feet.add(0, s.height * 0.5, 0);
        if (f >= 60) {
            double swell = ease((f - 60) / 90) * (1 + 0.06 * Math.sin(time * 18));
            Vec3 behind = towards(cam, c, -s.width * 0.4);
            draw(ctx, "max_orb", false, out -> {
                bill(out, cam, behind, s.height * (0.75 * swell + 0.35 * go), 0xFFFFFF, 0.8 * swell);
                if (go > 0) bill(out, cam, behind, s.height * (0.4 + 0.4 * go), 0xFFFFFF, go);
            });
        }
        if (f >= 140) {
            double u = Math.min(1, (f - 140) / 115), r = 4 + 18 * u * u, k = Math.min(1, u * 4);
            draw(ctx, "max_squall", true, out -> {
                band(out, cam, feet, r, -0.5, 18, -turn * 1.3, 6, k, 0.5 + 0.5 * u);
                band(out, cam, feet, r * 0.8, -0.5, 20, turn * 1.6, 5, k, 1);
            });
            draw(ctx, "max_ring", false, out -> {
                for (int i = 0; i < 3; i++) {
                    double v = (f / 34 + i / 3.0) % 1;
                    floor(out, cam, feet.add(0, 0.1, 0), 2 + 20 * v, 0xFFFFFF, (1 - v) * k);
                }
            });
        }
    }

    /** Where a bolt strikes. */
    private static Vec3 strike(Vec3 feet, int seed, double g) {
        double a = rnd(seed, 33) * Math.PI * 2, r = (24 - 9 * g) * (0.4 + 0.6 * rnd(seed, 34));
        return feet.add(Math.cos(a) * r, -0.2, Math.sin(a) * r);
    }

    /** A turning wall of storm cloud round the boss, wider at the top. Seen from outside, the near side fades so the inside stays
     *  visible. tiles is how many times the texture wraps round. */
    private static void band(VertexConsumer out, Cam cam, Vec3 feet, double r, double low, double high, double turn, int tiles, double alpha, double flash) {
        if (alpha <= 0.01 || r <= 0) return;
        double cx = cam.pos.x - feet.x, cy = cam.pos.y - feet.y, cz = cam.pos.z - feet.z, away = Math.hypot(cx, cz);
        double[] rows = {0, 0.12, 0.4, 0.72, 1}, shade = {0, 0.9, 1, 0.75, 0};
        int white = (int) (185 + 70 * Math.min(1, flash));
        for (int i = 0; i < SIDES; i++) {
            for (int j = 0; j < 4; j++) {
                for (int q = 0; q < 4; q++) {
                    int a = i + (q == 1 || q == 2 ? 1 : 0), b = j + (q >= 2 ? 1 : 0);
                    double an = a * Math.PI * 2 / SIDES, wide = r * (1 + 0.22 * rows[b] * rows[b]), x = Math.cos(an) * wide, z = Math.sin(an) * wide, y = low + (high - low) * rows[b];
                    double k = alpha * shade[b];
                    if (away > wide) k *= 1 - 0.85 * Math.max(0, Math.min(1, 2 * (Math.cos(an) * cx + Math.sin(an) * cz) / away));
                    k *= Math.max(0, Math.min(1, (Math.sqrt((x - cx) * (x - cx) + (z - cz) * (z - cz) + (y - cy) * (y - cy)) - 1.5) / 4));   // fade out right in front of the camera
                    v(out, x - cx, y - cy, z - cz, (float) ((double) a / SIDES * tiles + turn % 1), (float) ((high - low) * (1 - rows[b]) / 10),
                            (int) (255 * Math.max(0, Math.min(1, k))) << 24 | white << 16 | white << 8 | white);
                }
            }
        }
    }

    /** A bolt standing on foot, w wide, turned to face the camera about its vertical axis; which picks one of the texture's four. */
    private static void bolt(VertexConsumer out, Cam cam, Vec3 foot, double high, double w, int which, int rgb, double bright) {
        Vec3 flat = new Vec3(cam.right.x, 0, cam.right.z);
        if (flat.lengthSqr() < 1e-6) return;
        quad(out, foot.add(0, high / 2, 0).subtract(cam.pos), flat.normalize().scale(w / 2), new Vec3(0, high / 2, 0), (which & 3) * 0.25f, 0, 0.25f, 1, light(rgb, bright));
    }

    private static void bill(VertexConsumer out, Cam cam, Vec3 c, double half, int rgb, double bright) {
        if (half > 0 && bright > 0.02) quad(out, c.subtract(cam.pos), cam.right.scale(half), cam.up.scale(half), 0, 0, 1, 1, light(rgb, bright));
    }

    private static void spun(VertexConsumer out, Cam cam, Vec3 c, double half, double a, int rgb, double bright) {
        double cs = Math.cos(a) * half, sn = Math.sin(a) * half;
        if (bright > 0.02) quad(out, c.subtract(cam.pos), cam.right.scale(cs).add(cam.up.scale(sn)), cam.up.scale(cs).subtract(cam.right.scale(sn)), 0, 0, 1, 1, light(rgb, bright));
    }

    private static void floor(VertexConsumer out, Cam cam, Vec3 c, double r, int rgb, double bright) {
        ring(out, c.subtract(cam.pos), new Vec3(1, 0, 0), new Vec3(0, 0, 1), r, rgb, bright);
    }

    /** A ring of radius r round c, facing the camera. */
    private static void halo(VertexConsumer out, Cam cam, Vec3 c, double r, int rgb, double bright) {
        ring(out, c.subtract(cam.pos), cam.right, cam.up, r, rgb, bright);
    }

    /** A ring in the plane of a and b: a band of texture a block and a half wide (less for a small ring) bent round, keeping the same
     *  texel size at any radius. */
    private static void ring(VertexConsumer out, Vec3 c, Vec3 a, Vec3 b, double r, int rgb, double bright) {
        if (bright <= 0.02 || r <= 0.1) return;
        double wide = Math.min(1.5, r * 0.5);
        int many = 40, col = light(rgb, bright), tiles = Math.max(1, (int) Math.round(r * Math.PI * 2 / 2));
        for (int i = 0; i < many; i++) {
            for (int q = 0; q < 4; q++) {
                int k = i + (q == 1 || q == 2 ? 1 : 0);
                double an = k * Math.PI * 2 / many, far = q >= 2 ? r : r - wide;
                Vec3 p = c.add(a.scale(Math.cos(an) * far)).add(b.scale(Math.sin(an) * far));
                v(out, p.x, p.y, p.z, (float) k / many * tiles, q >= 2 ? 0.999f : 0.001f, col);
            }
        }
    }

    /** A camera-relative quad centred on p, with half axes a (along u) and b (up, against v), using this part of the texture. */
    private static void quad(VertexConsumer out, Vec3 p, Vec3 a, Vec3 b, float u, float v, float us, float vs, int col) {
        v(out, p.x - a.x + b.x, p.y - a.y + b.y, p.z - a.z + b.z, u, v, col);
        v(out, p.x - a.x - b.x, p.y - a.y - b.y, p.z - a.z - b.z, u, v + vs, col);
        v(out, p.x + a.x - b.x, p.y + a.y - b.y, p.z + a.z - b.z, u + us, v + vs, col);
        v(out, p.x + a.x + b.x, p.y + a.y + b.y, p.z + a.z + b.z, u + us, v, col);
    }

    private static void v(VertexConsumer out, double x, double y, double z, float u, float v, int col) {
        out.addVertex((float) x, (float) y, (float) z).setUv(u, v).setColor(col);
    }

    /** This colour at this brightness, rounded to sixteenths so it stays flat like pixel art. */
    private static int light(int rgb, double bright) {
        rgb = DynamaxPalette.tint(rgb);
        double k = Math.round(Math.max(0, Math.min(1, bright)) * 16) / 16.0;
        return 0xFF000000 | (int) ((rgb >> 16 & 255) * k) << 16 | (int) ((rgb >> 8 & 255) * k) << 8 | (int) ((rgb & 255) * k);
    }
}
