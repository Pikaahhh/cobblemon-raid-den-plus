package dev.raiddenplus.compat;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Draws the Tera raid shield and the boss's actions in the world: additive pixel-art quads round the boss, never a full-screen effect. */
public final class SvRaidShieldRenderer {
    private static final Map<String, RenderType> TYPES = new HashMap<>();
    private static final double RAISE = 2.2;
    private static final double BREAK = 2.8;
    private static final double BURST = 0.8;
    private static final double BOSS = 1.9;
    private static final double WAVE = 1.5;
    private static final double PLAIN = 2.2;
    private static final double FINE = 3.0;
    private static final double NEAR = 3.0;
    private static final int ICE = 0xCFF2FF;
    private static final int BLUE = 0x2C48E8;
    private static final int GOLD = 0xFFC878;

    private record Plate(Vec3 n, Vec3 u, Vec3 v, double out, double size) {
    }

    private record Cam(Vec3 pos, Vec3 right, Vec3 up) {
    }

    private static List<Plate> plates;
    private static int order;

    private SvRaidShieldRenderer() {
    }

    private static RenderType type(String texture) {
        return TYPES.computeIfAbsent(texture,
                k -> RaidRender.texColor(k.replace('/', '_'), RaidDenPlus.id("textures/" + k + ".png"), RaidRender.Blend.ADDITIVE, false));
    }

    private static void draw(RenderLevelStageEvent ctx, String texture, Consumer<VertexConsumer> body) {
        RaidRender.submit(40 + order++, type(texture), out -> body.accept(out));
    }

    static void submit(RenderLevelStageEvent ctx) {
        SvRaidShieldClient.Live live = SvRaidShieldClient.live();
        Entity shielded = SvRaidShieldClient.shielded();
        if (live == null && shielded == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        SvRaidFxClient.Scene scene = SvRaidFxClient.scene();
        if (scene != null && (scene.kind.equals(SvRaidFx.BEATEN) || scene.kind.equals(SvRaidFx.NO_CATCH)
                || scene.kind.equals(SvRaidFx.GAME_OVER) || scene.kind.equals(SvRaidFx.LOSE)))
            return;
        Camera camera = mc.gameRenderer.getMainCamera();
        Vector3f fwd = new Vector3f(camera.getLookVector());
        Vector3f up = new Vector3f(camera.getUpVector());
        Vector3f right = new Vector3f(fwd).cross(up).normalize();
        Cam cam = new Cam(camera.getPosition(), new Vec3(right.x(), right.y(), right.z()), new Vec3(up.x(), up.y(), up.z()));
        double time = (System.nanoTime() / 1_000_000L % 600_000L) / 1000.0;
        order = 0;
        String den = SvRaidDensClient.type();
        int tint = mix(ICE, SvDenRenderer.teraColour(den == null ? "normal" : den), 0.25f);
        Entity on = live == null ? null : SvRaidShieldClient.entity(live.boss());
        double t = live == null ? 0 : live.seconds();
        int kind = on == null ? -1 : live.kind();
        boolean raising = kind == SvRaidShield.FX_RAISE && t < RAISE;
        boolean breaking = kind == SvRaidShield.FX_BREAK && t < BREAK;
        if (SvRaidDensClient.max()) {
            if (raising || breaking) {
                MaxFxRenderer.barrier(ctx, on, kind, t);
            } else if (shielded != null) {
                MaxFxRenderer.barrier(ctx, shielded, -1, 0);
            }
        } else if (raising) {
            raised(ctx, cam, on, t, time, tint);
        } else if (breaking) {
            broken(ctx, cam, on, t, time, tint);
        } else if (shielded != null) {
            glow(ctx, cam, shielded, 1, time);
            shell(ctx, cam, shielded, time, tint, "sv_shield/plate", 1 + 1.6 * SvRaidShieldClient.hit(), 99);
        }
        if (kind == SvRaidShield.FX_BOSS && t < BOSS) bossReset(ctx, cam, on, t);
        if (kind == SvRaidShield.FX_PLAYERS && t < WAVE) wave(ctx, cam, on, t / WAVE, 0xD8C8FF, true);
        if (kind == SvRaidShield.FX_ORB && t < WAVE) wave(ctx, cam, on, t / WAVE, 0x9CFFE0, false);
    }

    private static double radius(Entity boss) {
        return SvRaidShieldSize.radius(boss);
    }

    private static Vec3 middle(Entity boss) {
        return SvRaidShieldSize.middle(boss);
    }

    private static int many(int n, double r) {
        return (int) Math.round(n * Math.max(1, Math.min(2.5, r / PLAIN)));
    }

    private static String texture(String name, double r) {
        return r > FINE ? name + "_fine" : name;
    }

    private static void glow(RenderLevelStageEvent ctx, Cam cam, Entity boss, double k, double time) {
        Vec3 c = middle(boss);
        double r = radius(boss);
        Vec3 away = c.subtract(cam.pos).normalize();
        draw(ctx, "sv_fx/glow", out -> bill(out, cam, c.add(away.scale(r * 0.9)), r * 1.45, BLUE, 0.55 * k));
        draw(ctx, "sv_fx/star4", out -> {
            int n = many(12, r);
            for (int i = 0; i < n; i++) {
                double tw = Math.pow(0.5 + 0.5 * Math.sin(time * (1.4 + SvRaidFxRenderer.rnd(i, 3)) + i * 2.1), 3);
                Vec3 d = turn(SvRaidFxRenderer.fib(i, n), time * 0.1 + i);
                bill(out, cam, c.add(d.scale(r * (1.04 + 0.2 * SvRaidFxRenderer.rnd(i, 5)))), 0.08 + 0.14 * tw, 0xFFFFFF, tw * k);
            }
        });
    }

    private static void shell(RenderLevelStageEvent ctx, Cam cam, Entity boss, double time, int tint, String texture, double k, double in) {
        Vec3 c = middle(boss);
        double r = radius(boss);
        draw(ctx, texture(texture, r), out -> {
            List<Plate> all = plates();
            for (int i = 0; i < all.size(); i++) {
                Plate p = all.get(i);
                double start = 0.3 + (1 - p.n.y) * 0.4;
                double home = Math.min(1, Math.max(0, (in - start) / 0.45));
                if (home <= 0) continue;
                home = SvRaidFxRenderer.ease(home);
                double spin = time * 0.15 + (1 - home) * 1.2;
                Vec3 n = turn(p.n, spin);
                Vec3 at = c.add(n.scale(r * p.out + (1 - home) * 1.3 * Math.min(r, NEAR)));
                double facing = Math.abs(n.dot(cam.pos.subtract(at).normalize()));
                double glint = Math.pow(0.5 + 0.5 * Math.sin(time * 1.6 - p.n.y * 2.5 + i * 0.4), 8);
                double bright = (0.12 + 0.34 * (1 - facing) + 0.26 * glint) * k + (1 - home) * 0.5;
                double half = r * p.size * 0.97;
                plate(out, cam, at, turn(p.u, spin).scale(half), turn(p.v, spin).scale(half), tint, bright);
            }
        });
    }

    private static void raised(RenderLevelStageEvent ctx, Cam cam, Entity boss, double t, double time, int tint) {
        Vec3 c = middle(boss);
        double r = radius(boss);
        double f = Math.min(r, NEAR);
        glow(ctx, cam, boss, SvRaidFxRenderer.ease((t - 0.3) / 1.2), time);
        shell(ctx, cam, boss, time, tint, "sv_shield/plate", 1 + 1.4 * Math.max(0, 1 - Math.abs(t - 1.4) / 0.5), t);
        if (t < 0.6) {
            Vec3 near = c.add(cam.pos.subtract(c).normalize().scale(r * 0.8));
            double bright = t < 0.4 ? 1 : 1 - (t - 0.4) / 0.2;
            draw(ctx, "sv_fx/orb", out -> bill(out, cam, near, f * (0.2 + 1.1 * SvRaidFxRenderer.ease(t / 0.4)), 0xFFFFFF, bright));
        }
        if (t > 0.35) {
            double u = (t - 0.35) / (RAISE - 0.35);
            double bright = Math.min(1, (1 - u) * 1.4);
            draw(ctx, "sv_fx/ring_hard", out -> {
                bill(out, cam, c, r * 1.1 + f * (0.05 + 0.5 * SvRaidFxRenderer.ease(u)), 0xFFFFFF, bright * 0.8);
                bill(out, cam, c, r * 1.1 + f * (0.15 + 0.55 * SvRaidFxRenderer.ease(u)), GOLD, bright * 0.7);
            });
            sparkles(ctx, cam, c, r, t - 0.35, RAISE - 0.35, many(44, r), 0);
        }
    }

    private static void broken(RenderLevelStageEvent ctx, Cam cam, Entity boss, double t, double time, int tint) {
        Vec3 c = middle(boss);
        double r = radius(boss);
        double f = Math.min(r, NEAR);
        if (t < BURST) {
            glow(ctx, cam, boss, 1, time);
            boolean cracked = t > 0.35;
            double k = cracked ? 2 + 2 * (t - 0.35) / (BURST - 0.35) + (((int) (t * 20) & 1) == 0 ? 0.6 : 0) : 1.4;
            shell(ctx, cam, boss, time, tint, cracked ? "sv_shield/plate_crack" : "sv_shield/plate", k, 99);
            return;
        }
        double b = t - BURST;
        if (b < 0.35) {
            Vec3 near = c.add(cam.pos.subtract(c).normalize().scale(r * 0.8));
            draw(ctx, "sv_fx/orb", out -> bill(out, cam, near, f * (0.9 + 0.9 * SvRaidFxRenderer.ease(b / 0.2)), 0xFFFFFF, 1 - b / 0.35));
            draw(ctx, "sv_fx/rays", out -> bill(out, cam, near, f * (1.4 + 2 * b), 0xFFFFFF, 0.9 * (1 - b / 0.35)));
        }
        double fade = Math.max(0, 1 - b / 1.2);
        if (fade > 0) {
            draw(ctx, texture("sv_shield/plate_crack", r), out -> {
                List<Plate> all = plates();
                for (int i = 0; i < all.size(); i++) {
                    Plate p = all.get(i);
                    Vec3[] axes = SvRaidFxRenderer.tumble(i, b * (4 + 4 * SvRaidFxRenderer.rnd(i, 7)));
                    double half = r * p.size * 0.97 * (0.75 - 0.35 * b);
                    if (half > 0) {
                        plate(out, cam, flung(c, p.n, r, b, i), axes[0].scale(half), axes[1].scale(half), tint, fade);
                    }
                }
            });
            draw(ctx, "sv_shield/shard", out -> {
                int n = many(56, r);
                for (int i = 0; i < n; i++) {
                    Vec3[] axes = SvRaidFxRenderer.tumble(i, b * (6 + 8 * SvRaidFxRenderer.rnd(i, 11)));
                    double half = Math.min(r, PLAIN) * (0.06 + 0.16 * SvRaidFxRenderer.rnd(i, 13));
                    plate(out, cam, flung(c, SvRaidFxRenderer.fib(i, n), r, b * 1.25, i + 40), axes[0].scale(half), axes[1].scale(half),
                            0xFFFFFF, fade);
                }
            });
        }
        sparkles(ctx, cam, c, r, b, BREAK - BURST, many(60, r), 1);
    }

    private static Vec3 flung(Vec3 c, Vec3 n, double r, double b, int i) {
        double far = r * 0.95 + Math.min(r, NEAR) * ((1.6 + 1.4 * SvRaidFxRenderer.rnd(i, 17)) * (1 - Math.exp(-3 * b)));
        return c.add(n.scale(far)).add(0, -2.2 * b * b, 0);
    }

    private static void sparkles(RenderLevelStageEvent ctx, Cam cam, Vec3 c, double r, double t, double length, int n, int salt) {
        draw(ctx, "sv_fx/star4", out -> {
            for (int i = 0; i < n; i++) {
                double life = length * (0.55 + 0.45 * SvRaidFxRenderer.rnd(i, 21 + salt));
                double u = t / life;
                if (u >= 1) continue;
                Vec3 at = c
                        .add(SvRaidFxRenderer.fib(i, n)
                                .scale(r + Math.min(r, NEAR) * (0.4 + 1.1 * SvRaidFxRenderer.rnd(i, 23 + salt)) * (1 - Math.exp(-2.5 * t))))
                        .add(0, -0.25 * t * t, 0);
                double twinkle = 0.6 + 0.4 * Math.sin(t * 14 + i * 1.9);
                int rgb = switch (i % 5) {
                    case 0 -> 0xA8FFC8;
                    case 1 -> 0xC8A8FF;
                    case 2 -> 0xFFE088;
                    default -> 0xFFFFFF;
                };
                bill(out, cam, at, 0.1 + 0.2 * SvRaidFxRenderer.rnd(i, 29), rgb, (1 - u) * twinkle);
            }
        });
    }

    private static void bossReset(RenderLevelStageEvent ctx, Cam cam, Entity boss, double t) {
        Vec3 c = middle(boss);
        Vec3 feet = boss.position().add(0, 0.08, 0);
        double r = Math.min(radius(boss), NEAR);
        double go = 0.8;
        if (t < go + 0.3) {
            double u = Math.min(1, t / go);
            double bright = t < go ? u : 1 - (t - go) / 0.3;
            Vec3 near = c.add(cam.pos.subtract(c).normalize().scale(r * 0.7));
            draw(ctx, "sv_fx/glow", out -> bill(out, cam, near, r * (0.7 + 0.5 * u), 0x8CB8FF, bright * 0.7));
            draw(ctx, "sv_fx/star4", out -> {
                for (int i = 0; i < 20; i++) {
                    double in = (t * 1.6 + SvRaidFxRenderer.rnd(i, 31)) % 1;
                    bill(out, cam, c.add(SvRaidFxRenderer.fib(i, 20).scale(r * (1.6 - 1.2 * in))), 0.14, 0xC8E0FF, in * bright);
                }
            });
        }
        if (t < go) return;
        double u = (t - go) / (BOSS - go);
        double bright = 1 - u;
        draw(ctx, "sv_fx/ring_soft", out -> {
            floor(out, cam, feet, r * (0.6 + 3 * SvRaidFxRenderer.ease(u)), 0xBFD8FF, bright);
            floor(out, cam, feet, r * (0.4 + 2 * SvRaidFxRenderer.ease(u)), 0xFFFFFF, bright * 0.8);
        });
        draw(ctx, "sv_fx/beam", out -> {
            for (int i = 0; i < 18; i++) {
                double a = i * Math.PI * 2 / 18 + SvRaidFxRenderer.rnd(i, 37) * 0.3;
                double lean = 0.25 + 0.35 * SvRaidFxRenderer.rnd(i, 41);
                Vec3 side = new Vec3(Math.cos(a), 0, Math.sin(a));
                Vec3 from = feet.add(side.scale(r * (0.9 + 0.6 * u)));
                Vec3 dir = side.scale(lean).add(0, 1, 0).normalize();
                double high = r * (0.8 + 1.4 * SvRaidFxRenderer.rnd(i, 43)) * SvRaidFxRenderer.ease(u * 2.5);
                beam(out, cam, from.add(dir.scale(r * u * 0.9)), from.add(dir.scale(r * u * 0.9 + high)), 0.16, 0xE8F2FF, bright);
            }
        });
        sparkles(ctx, cam, c, r, t - go, BOSS - go, 28, 2);
    }

    private static void wave(RenderLevelStageEvent ctx, Cam cam, Entity boss, double u, int rgb, boolean out) {
        Vec3 c = middle(boss);
        Vec3 feet = boss.position().add(0, 0.1, 0);
        double r = Math.min(radius(boss), NEAR);
        double most = 15;
        double w = SvRaidFxRenderer.ease(u);
        double far = r + (most - r) * (out ? w : 1 - w);
        double bright = Math.min(1, (1 - u) * 1.6);
        draw(ctx, "sv_fx/ring_soft", q -> {
            for (int i = 0; i < 3; i++) {
                floor(q, cam, feet.add(0, i * 0.5, 0), Math.max(0.2, far - i * 0.7), rgb, bright * (0.8 - i * 0.2));
            }
        });
        draw(ctx, "sv_fx/glow", q -> bill(q, cam, c.add(cam.pos.subtract(c).normalize().scale(r * 0.7)), r * 1.1, rgb,
                out ? bright * 0.6 * (1 - w) : 0.6 * w * bright));
        draw(ctx, "sv_fx/star4", q -> {
            for (int i = 0; i < 40; i++) {
                double a = i * 2.399963;
                double off = 0.75 + 0.25 * SvRaidFxRenderer.rnd(i, 47);
                Vec3 at = c.add(Math.cos(a) * far * off, (SvRaidFxRenderer.rnd(i, 53) - 0.4) * 2, Math.sin(a) * far * off);
                bill(q, cam, at, 0.16, i % 3 == 0 ? 0xFFFFFF : rgb, bright);
            }
        });
    }

    private static List<Plate> plates() {
        if (plates != null) return plates;
        double g = (1 + Math.sqrt(5)) / 2;
        List<Vec3> points = new ArrayList<>();
        for (int s = -1; s <= 1; s += 2) {
            for (int z = -1; z <= 1; z += 2) {
                points.add(new Vec3(0, s, z * g).normalize());
                points.add(new Vec3(s, z * g, 0).normalize());
                points.add(new Vec3(z * g, 0, s).normalize());
            }
        }
        List<Plate> out = new ArrayList<>();
        double near = nearest(points) * 1.01;
        for (int i = 0; i < 12; i++) {
            for (int j = i + 1; j < 12; j++) {
                for (int k = j + 1; k < 12; k++) {
                    Vec3 a = points.get(i);
                    Vec3 b = points.get(j);
                    Vec3 c = points.get(k);
                    if (a.distanceTo(b) > near || b.distanceTo(c) > near || a.distanceTo(c) > near) continue;
                    Vec3 n = a.add(b).add(c).normalize();
                    out.add(facing(n, a, 0.915, 0.4036));
                }
            }
        }
        for (Vec3 n : points) {
            out.add(facing(n, Math.abs(n.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0), 0.94, 0.3433));
        }
        plates = out;
        return out;
    }

    private static double nearest(List<Vec3> points) {
        double best = 9;
        for (int i = 1; i < points.size(); i++) {
            best = Math.min(best, points.get(0).distanceTo(points.get(i)));
        }
        return best;
    }

    private static Plate facing(Vec3 n, Vec3 to, double out, double size) {
        Vec3 v = to.subtract(n.scale(to.dot(n))).normalize();
        Vec3 u = v.cross(n).normalize();
        return new Plate(n, u, v, out, size * 16 / 15.5);
    }

    private static Vec3 turn(Vec3 v, double a) {
        double c = Math.cos(a);
        double s = Math.sin(a);
        return new Vec3(v.x * c - v.z * s, v.y, v.x * s + v.z * c);
    }

    private static void bill(VertexConsumer out, Cam cam, Vec3 c, double half, int rgb, double bright) {
        if (half > 0) plate(out, cam, c, cam.right.scale(half), cam.up.scale(half), rgb, bright);
    }

    private static void floor(VertexConsumer out, Cam cam, Vec3 c, double half, int rgb, double bright) {
        plate(out, cam, c, new Vec3(half, 0, 0), new Vec3(0, 0, half), rgb, bright);
    }

    private static void beam(VertexConsumer out, Cam cam, Vec3 a, Vec3 b, double w, int rgb, double bright) {
        Vec3 along = b.subtract(a);
        Vec3 mid = a.add(along.scale(0.5));
        Vec3 side = along.cross(mid.subtract(cam.pos));
        if (along.lengthSqr() < 1e-6 || side.lengthSqr() < 1e-8) return;
        plate(out, cam, mid, side.normalize().scale(w / 2), along.scale(0.5), rgb, bright);
    }

    private static void plate(VertexConsumer out, Cam cam, Vec3 c, Vec3 u, Vec3 v, int rgb, double bright) {
        double k = Math.round(Math.max(0, Math.min(1, bright)) * 16) / 16.0;
        if (k <= 0) return;
        int col = 0xFF000000 | (int) ((rgb >> 16 & 255) * k) << 16 | (int) ((rgb >> 8 & 255) * k) << 8 | (int) ((rgb & 255) * k);
        Vec3 p = c.subtract(cam.pos);
        corner(out, p.subtract(u).add(v), 0, 0, col);
        corner(out, p.subtract(u).subtract(v), 0, 1, col);
        corner(out, p.add(u).subtract(v), 1, 1, col);
        corner(out, p.add(u).add(v), 1, 0, col);
    }

    private static void corner(VertexConsumer out, Vec3 p, float tu, float tv, int col) {
        out.addVertex((float) p.x, (float) p.y, (float) p.z).setUv(tu, tv).setColor(col);
    }

    private static int mix(int a, int b, float t) {
        int r = Math.round((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * t);
        int g = Math.round((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * t);
        int bl = Math.round((a & 255) + ((b & 255) - (a & 255)) * t);
        return r << 16 | g << 8 | bl;
    }
}
