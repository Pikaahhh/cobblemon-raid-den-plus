package dev.raiddenplus.compat;

import dev.raiddenplus.mega.DynamaxPalette;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.RaidRender.Blend;
import net.minecraft.Util;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Draws the Tera raid scenes' effects (SvRaidFxClient) in world space, so they have depth and parallax: shards that tumble as flat
 * pieces round the boss, rings lying in their own planes, sparks and glints at their own distances (camera-facing only where the
 * game's particle is a billboard), and the beam as a ribbon from the boss's mouth to the player. The textures are small pixel-art
 * sprites from the game's effects, about 16 texels a block, nearest filtered and drawn additively.
 * <p>
 * Each effect follows its emitter in the game's effect timeline (ej_raid_win01, ej_raid_no_hokaku01, ej_raid_gameover,
 * ej_raid_lose01): its frame, its attachment point on the Pokémon and its scale. Particle counts and speeds are matched to gameplay
 * footage.
 */
public final class SvRaidFxRenderer {
    /** Additive, depth tested, writing no depth (compat.RaidRender). */
    private static final Blend ADD = Blend.ADDITIVE;
    private static final Map<String, RenderType> TYPES = new HashMap<>();

    private SvRaidFxRenderer() {
    }

    private static RenderType type(String texture, Blend pipeline) {
        return TYPES.computeIfAbsent("add " + texture, k -> RaidRender.texColor("sv_raid_fx_" + texture,
                RaidDenPlus.id("textures/sv_fx/" + texture + ".png"), pipeline, false));
    }

    /** A Pokémon's glow in the scenes (svwin.RaidFxGlowMixin): its light texture added, full-bright, no depth written. */
    public static RenderType glowType(ResourceLocation texture) {
        return TYPES.computeIfAbsent("glow " + texture, k -> RaidRender.texColor("sv_raid_fx_glow", texture, ADD, false));
    }

    /** What one frame draws with: the camera and its axes. */
    private record Cam(Vec3 pos, Vector3f right, Vector3f up, Vector3f fwd) {
    }

    private static int order;

    private static void draw(RenderLevelStageEvent ctx, String texture, Blend pipeline, Consumer<VertexConsumer> body) {
        RaidRender.submit(10 + order++, type(texture, pipeline), body);
    }

    /** Each frame, after the entities (RaidRender.collect). */
    static void submit(RenderLevelStageEvent ctx) {
        SvRaidFxClient.Scene s = SvRaidFxClient.scene();
        if (s == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Camera camera = mc.gameRenderer.getMainCamera();
        Vector3f fwd = new Vector3f(camera.getLookVector()), up = new Vector3f(camera.getUpVector());
        Vector3f right = new Vector3f(fwd).cross(up).normalize();
        Cam cam = new Cam(camera.getPosition(), right, up, fwd);
        float time = (Util.getMillis() % 600_000L) / 1000f;
        order = 0;
        double f = s.frame();
        Entity boss = SvRaidFxClient.boss(s);
        Vec3 feet = boss != null ? boss.position() : s.bossFeet;
        double kb = Math.max(0.8, Math.min(5, s.height / SvRaidFxClient.SIZE));
        int tera = SvDenRenderer.teraColour(s.tera);
        if (SvRaidDensClient.max()) {   // a Max den uses Sword's effects in the boss's Dynamax colours
            DynamaxPalette before = DynamaxPalette.use(DynamaxPalette.of(boss));
            try {
                if (s.kind.equals(SvRaidFx.BEATEN)) {
                    MaxFxRenderer.beaten(ctx, s, f, feet, boss);
                    return;
                }
                boolean blast = s.kind.equals(SvRaidFx.LOSE);
                if (blast || s.kind.equals(SvRaidFx.GAME_OVER)) {
                    MaxFxRenderer.storm(ctx, s, f, feet, blast);
                    return;
                }
            } finally {
                DynamaxPalette.use(before);
            }
        }
        switch (s.kind) {
            case SvRaidFx.BEATEN -> beaten(ctx, cam, s, f, feet, kb, tera, time);
            case SvRaidFx.NO_CATCH -> noCatch(ctx, cam, s, f, feet, kb);
            case SvRaidFx.TERA -> tera(ctx, cam, s, f, tera, time);
            case SvRaidFx.GAME_OVER -> gameOver(ctx, cam, s, f, feet, kb, time);
            case SvRaidFx.LOSE -> lose(ctx, cam, s, f, feet, kb, tera, time);
            default -> {
            }
        }
    }

    /** ej_raid_win01: the debris of the Tera crystal (18 emitters at eff_center01 + 0.2, scale 5, frames 0 to 63), the crown going
     *  (ATK_CROWN_DOWN 34 to 83), the first flash at the middle (45), the white rays round it (always_cam, scale 30 to 32, 88 to 151), the
     *  sparks and the jewel glints (spark_poke and bg_jewel_cam, 83 to 182), the win's floor ring (raid_win_field at the feet, 153) and
     *  the last glint at the head (raid_win_last, 243). */
    private static void beaten(RenderLevelStageEvent ctx, Cam cam, SvRaidFxClient.Scene s, double f, Vec3 feet, double kb, int tera, float time) {
        Vec3 centre = feet.add(0, s.height * 0.5 + 0.2 * kb, 0), head = feet.add(0, s.height * 0.85, 0), crown = feet.add(0, s.height * 1.05, 0);
        int shardRgb = mix(tera, 0xFFFFFF, 0.45f);
        // the soft light round the white silhouette: two smooth halos at its middle, which its body hides so they show round its
        // edge, as strong as it is white or rimmed
        float white = SvRaidFxClient.bossLight(s);
        if (white > 0.02f) {
            Vec3 mid = feet.add(0, s.height * 0.5, 0);
            draw(ctx, "glow", ADD, out -> {
                // kept modest so the den stays visible round the boss; bigger halos turn it into a white blob
                bill(out, cam, mid, s.height * 0.62, 0, 0xFFFFFF, 0.3f * white);
                bill(out, cam, mid, s.height * 0.95, 0, mix(tera, 0xFFFFFF, 0.6f), 0.1f * white);
            });
        }
        // the crystal shell bursting off: flat shards tumbling outwards, slowing, falling a little
        if (f < 63) {
            draw(ctx, "shards", ADD, out -> {
                double t = f / 60;
                for (int i = 0; i < 18; i++) {
                    Vec3 dir = fib(i, 18).add(0, 0.25, 0).normalize();
                    double v = (2.4 + 1.6 * rnd(i, 1)) * kb, tau = 0.32;
                    double d = v * tau * (1 - Math.exp(-t / tau));
                    Vec3 p = centre.add(dir.scale(d + 0.25 * s.height)).add(0, -1.6 * t * t, 0);
                    float b = (float) Math.min(1, (63 - f) / 18);
                    double size = (0.07 + 0.07 * rnd(i, 2)) * kb;   // small, or they read as big squares close up
                    Vec3[] ax = tumble(i, t * (5 + 4 * rnd(i, 3)));
                    quad(out, cam, p, ax[0].scale(size), ax[1].scale(size), shardRgb, b, (i & 1) * 0.5f, (i >> 1 & 1) * 0.5f, 0.5f);
                }
            });
        }
        // the crown going: its pieces flung up from the head, a glint where it was
        if (f >= 34 && f < 83) {
            double t = (f - 34) / 60;
            draw(ctx, "shards", ADD, out -> {
                for (int i = 0; i < 10; i++) {
                    double a = i * 2.39996;
                    Vec3 dir = new Vec3(Math.cos(a) * 0.6, 1, Math.sin(a) * 0.6).normalize();
                    Vec3 p = crown.add(dir.scale(1.8 * kb * t)).add(0, -2.2 * t * t, 0);
                    Vec3[] ax = tumble(i + 40, t * 9);
                    double size = 0.06 * kb;
                    quad(out, cam, p, ax[0].scale(size), ax[1].scale(size), tera, (float) (1 - (f - 34) / 49), (i & 1) * 0.5f, (i >> 1 & 1) * 0.5f, 0.5f);
                }
            });
            draw(ctx, "star6", ADD, out -> bill(out, cam, crown, 0.9 * kb * (1 - (f - 34) / 49), time * 0.5, 0xFFFFFF, (float) (1 - (f - 34) / 49)));
            // rainbow light fanning up from behind the crown as it goes
            float fan = (float) Math.min(1, Math.min((f - 34) / 10, (83 - f) / 15));
            draw(ctx, "rays", ADD, out -> {
                bill(out, cam, crown, 1.8 * kb, 0.2 + time * 0.05, 0xFFFFFF, 0.3f * fan);
                bill(out, cam, crown, 2.0 * kb, -0.3 - time * 0.04, 0xFF9ADF, 0.16f * fan);
                bill(out, cam, crown, 1.7 * kb, 0.9, 0x8AE8FF, 0.16f * fan);
            });
        }
        // the first flash: a white light at the middle and a ring going out in the boss's front plane
        if (f >= 45 && f < 70) {
            double u = (f - 45) / 25;
            draw(ctx, "glow", ADD, out -> bill(out, cam, centre, (0.2 + 0.7 * u) * kb, 0, 0xFFFFFF, (float) (0.6 * (1 - u))));
            draw(ctx, "ring_soft", ADD, out -> ring(out, cam, centre, s.fwd, (0.5 + 2.2 * u) * kb, 0xFFFFFF, (float) (0.7 * (1 - u))));
        }
        // the great white rays round it, rainbow edged
        if (f >= 88 && f < 151) {
            float b = (float) Math.min(1, Math.min((f - 88) / 7, (151 - f) / 20));
            // about the boss's own size and faint, so its white shape reads in front of them instead of being hidden by their middle
            double r = (2.4 + 0.2 * (f - 88) / 63) * kb;
            draw(ctx, "rays", ADD, out -> {
                bill(out, cam, centre, r, time * 0.15, 0xFFFFFF, 0.32f * b);
                bill(out, cam, centre, r * 1.08, -time * 0.1 + 0.3, 0xFF9ADF, 0.16f * b);
                bill(out, cam, centre, r * 0.94, time * 0.12 + 0.7, 0x8AE8FF, 0.16f * b);
            });
        }
        // sparks out from the body in every direction, and jewel glints round it
        if (f >= 83 && f < 182) {
            double t = (f - 83) / 60;
            draw(ctx, "trail", ADD, out -> {
                for (int i = 0; i < 180; i++) {
                    Vec3 dir = fib(i, 180);
                    double v = (3 + 7 * rnd(i, 5)) * kb, tau = 0.5;
                    double d0 = v * tau * (1 - Math.exp(-Math.max(0, t - 0.05) / tau)), d1 = v * tau * (1 - Math.exp(-t / tau));
                    Vec3 a = centre.add(dir.scale(0.3 * s.height + d0)), b = centre.add(dir.scale(0.3 * s.height + d1 + 0.05 * kb));
                    beam(out, cam, a, b, 0.07 * kb, RAINBOW[i % RAINBOW.length], (float) Math.max(0, 1 - t / 1.65));
                }
            });
            draw(ctx, "star4", ADD, out -> {
                for (int i = 0; i < 24; i++) {
                    Vec3 p = head.add(0, -0.4 * kb, 0).add(fib(i, 24).multiply(1.6, 1.1, 1.6).scale(1.4 * kb * (0.6 + 0.4 * rnd(i, 7))));
                    double tw = Math.max(0, Math.sin((f - 83) * 0.18 + i * 1.7));
                    bill(out, cam, p, 0.22 * kb * tw, 0, i % 3 == 0 ? tera : 0xFFFFFF, (float) (tw * Math.min(1, (182 - f) / 30)));
                }
            });
        }
        // the floor ring of the win at the feet
        if (f >= 153 && f < 233) {
            double u = (f - 153) / 80;
            draw(ctx, "ring_soft", ADD, out -> ring(out, cam, feet.add(0, 0.05, 0), new Vec3(0, 1, 0), (0.6 + 2.4 * ease(u)) * kb, 0xBFE8FF, (float) (1 - u)));
        }
        // the last glint at the head (the stun's sparkle)
        if (f >= 243 && f < 290) {
            double u = (f - 243) / 47;
            draw(ctx, "star6", ADD, out -> bill(out, cam, head, 0.7 * kb * Math.sin(Math.PI * u), time, 0xFFFFFF, (float) (1 - u)));
        }
    }

    /** ej_raid_no_hokaku01: blue white motes rising off the boss as it glows (c1, frames 19 to 76, scale 1.7), and as it goes the burst
     *  where it stood (c2, 102 to 155). */
    private static void noCatch(RenderLevelStageEvent ctx, Cam cam, SvRaidFxClient.Scene s, double f, Vec3 feet, double kb) {
        Vec3 centre = feet.add(0, s.height * 0.5, 0);
        if (f >= 19 && f < 100) {
            draw(ctx, "star4", ADD, out -> {
                for (int i = 0; i < 30; i++) {
                    double life = 40, born = 19 + (i * 7) % 50, u = (f - born) / life;
                    if (u < 0 || u > 1) continue;
                    double a = i * 2.39996, r = s.width * (0.35 + 0.3 * rnd(i, 3));
                    Vec3 p = feet.add(Math.cos(a) * r, s.height * (0.1 + 0.8 * rnd(i, 4)) + 1.2 * kb * u, Math.sin(a) * r);
                    bill(out, cam, p, 0.16 * kb, 0, 0xA8D4FF, (float) Math.sin(Math.PI * u));
                }
            });
        }
        if (f >= 98 && f < 155) {
            double u = (f - 98) / 57;
            draw(ctx, "orb", ADD, out -> bill(out, cam, centre, s.height * (0.6 + 0.5 * u), 0, 0xCFE6FF, (float) Math.max(0, 1 - u * 2.2)));
            draw(ctx, "star4", ADD, out -> {
                for (int i = 0; i < 36; i++) {
                    Vec3 p = centre.add(fib(i, 36).scale(s.height * (0.2 + 1.1 * ease(u)) * (0.7 + 0.3 * rnd(i, 8))));
                    bill(out, cam, p, 0.18 * kb, 0, i % 2 == 0 ? 0xFFFFFF : 0x9FD0FF, (float) (1 - u));
                }
            });
        }
    }

    /** ej_transform01_2p: the Tera Orb charging in the trainer's right hand (c01_charge, 17; its full charge, c01_charge_max and
     *  c02_item, 139), thrown up (the trainer's throw, 251), its flash over the Pokémon (c03_item_flash, 306), the crystal rising round
     *  the white Pokémon from a ring on the ground (c03_crystal_ground, 323, scale 1.5; c03_crystal02 / max, 358), its flash
     *  (c03_crystal_flash, 376), the crystal bursting in eighteen flashes and glitter (c04_flash01_00..17, c04_bg_kira, 444), and the
     *  crown's last shock (c07_last_shock, 784). */
    private static void tera(RenderLevelStageEvent ctx, Cam cam, SvRaidFxClient.Scene s, double f, int tera, float time) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        Vec3 front = s.fwd.scale(-1), x = s.side.scale(-1);
        Vec3 hand = mc.player.position().add(0, 1.05, 0).add(x.scale(-0.38)).add(front.scale(0.3));
        Entity mine = mc.level.getEntity(s.entity);
        Vec3 feet = mine != null ? mine.position() : mc.player.position().add(front.scale(3.5));
        double h = s.height, w = s.width, k = Math.max(0.6, Math.min(4, h / 1.2));
        Vec3 centre = feet.add(0, h * 0.5, 0), top = feet.add(0, h * 1.02, 0);
        int light = mix(tera, 0xFFFFFF, 0.55f);
        // the orb in the hand, charging, then thrown up and away
        if (f >= 17 && f < 300) {
            double charge = ease((f - 17) / 122);
            Vec3 orb = f < 251 ? hand : hand.add(0, 6 * Math.pow((f - 251) / 49, 2), 0).add(front.scale(1.5 * (f - 251) / 49));
            float b = (float) Math.min(1, (300 - f) / 15);
            draw(ctx, "orb", ADD, out -> {
                bill(out, cam, orb, 0.07 + 0.08 * charge, 0, 0xFFFFFF, b);
                bill(out, cam, orb, 0.16 + 0.22 * charge, 0, tera, 0.7f * b);
            });
            draw(ctx, "rays", ADD, out -> bill(out, cam, orb, 0.3 + 0.5 * charge, time * 0.8, light, (float) (0.4 + 0.4 * charge) * b));
            if (f < 139) draw(ctx, "star4", ADD, out -> {
                for (int i = 0; i < 26; i++) {
                    double u = ((f - 17) / 26.0 + rnd(i, 1)) % 1;
                    Vec3 p = orb.add(fib(i, 26).scale(0.9 * (1 - ease(u)) + 0.08));
                    bill(out, cam, p, 0.04, 0, i % 2 == 0 ? light : 0xFFFFFF, (float) Math.sin(Math.PI * u));
                }
            });
            if (f >= 139 && f < 165) {
                double u = (f - 139) / 26;
                draw(ctx, "orb", ADD, out -> bill(out, cam, orb, 0.2 + 0.7 * u, 0, 0xFFFFFF, (float) (1 - u)));
                draw(ctx, "star4", ADD, out -> {
                    for (int i = 0; i < 20; i++) bill(out, cam, orb.add(fib(i, 20).scale(0.1 + 0.8 * u)), 0.05, 0, light, (float) (1 - u));
                });
            }
        }
        // the orb's flash over the Pokémon
        if (f >= 306 && f < 330) {
            double u = (f - 306) / 24;
            draw(ctx, "orb", ADD, out -> bill(out, cam, top.add(0, 0.3 * k, 0), (0.4 + 1.4 * u) * k, 0, 0xFFFFFF, (float) (1 - u)));
            draw(ctx, "star6", ADD, out -> bill(out, cam, top.add(0, 0.3 * k, 0), 1.4 * k * (1 - u), time, light, (float) (1 - u)));
        }
        // the ring on the ground and the crystal growing round it
        if (f >= 323 && f < 450) {
            double u = ease((f - 323) / 30);
            draw(ctx, "ring_soft", ADD, out -> ring(out, cam, feet.add(0, 0.04, 0), new Vec3(0, 1, 0), (0.4 + 1.1 * u) * Math.max(w, 0.8) * 1.2, tera, 0.9f));
        }
        if (f >= 358 && f < 444) {
            double grow = ease((f - 358) / 60);
            draw(ctx, "crystal", ADD, out -> {
                for (int i = 0; i < 20; i++) {
                    double a = i * 2 * Math.PI / 20 + 0.15 * rnd(i, 1);
                    Vec3 out1 = new Vec3(Math.cos(a), 0, Math.sin(a));
                    double rad = Math.max(w, 0.6) * (0.55 + 0.1 * rnd(i, 2)), tall = h * (0.7 + 0.5 * rnd(i, 3)) * grow;
                    Vec3 base = feet.add(out1.scale(rad));
                    Vec3 tan = new Vec3(-Math.sin(a), 0, Math.cos(a)).scale(rad * 0.38);
                    Vec3 upv = new Vec3(0, tall / 2, 0).add(out1.scale(-0.12 * tall));
                    quad(out, cam, base.add(upv), tan, upv, light, 0.8f, (i & 1) * 0.5f, (i >> 1 & 1) * 0.5f, 0.5f);
                }
            });
        }
        if (f >= 376 && f < 400) {
            double u = (f - 376) / 24;
            draw(ctx, "orb", ADD, out -> bill(out, cam, centre, h * (0.7 + 0.5 * u), 0, 0xFFFFFF, (float) (0.8 * (1 - u))));
        }
        // the crystal bursting
        if (f >= 444 && f < 520) {
            double t = (f - 444) / 60;
            draw(ctx, "crystal", ADD, out -> {
                for (int i = 0; i < 18; i++) {
                    Vec3 dir = fib(i, 18).multiply(1, 0.6, 1).add(0, 0.3, 0).normalize();
                    Vec3 p = centre.add(dir.scale(h * 0.4 + 3.0 * k * (1 - Math.exp(-t / 0.3)))).add(0, -1.5 * t * t, 0);
                    Vec3[] ax = tumble(i + 120, t * 7);
                    quad(out, cam, p, ax[0].scale(0.25 * k), ax[1].scale(0.25 * k), light, (float) (1 - (f - 444) / 76), (i & 1) * 0.5f, (i >> 1 & 1) * 0.5f, 0.5f);
                }
            });
            draw(ctx, "star4", ADD, out -> {
                for (int i = 0; i < 40; i++) {
                    Vec3 p = centre.add(fib(i, 40).scale(h * (0.5 + 1.8 * ease(t)) * (0.6 + 0.4 * rnd(i, 4))));
                    bill(out, cam, p, 0.1 * k, 0, i % 3 == 0 ? tera : 0xFFFFFF, (float) (1 - (f - 444) / 76) * (float) (0.5 + 0.5 * Math.sin(f * 0.3 + i)));
                }
            });
            if (f < 470) draw(ctx, "orb", ADD, out -> bill(out, cam, centre, h * (0.8 + 1.2 * (f - 444) / 26), 0, 0xFFFFFF, (float) (1 - (f - 444) / 26)));
        }
        // the crown's last shock
        if (f >= 784 && f < 840) {
            double u = (f - 784) / 56;
            draw(ctx, "ring_soft", ADD, out -> bill(out, cam, centre, h * (0.5 + 2.2 * ease(u)), 0, light, (float) (1 - u)));
            draw(ctx, "star6", ADD, out -> bill(out, cam, top, 1.1 * k * Math.sin(Math.PI * Math.min(1, u * 1.5)), time, 0xFFFFFF, (float) (1 - u)));
            draw(ctx, "rays", ADD, out -> bill(out, cam, centre, h * 1.6, time * 0.3, tera, (float) (0.6 * (1 - u))));
        }
    }

    /** ej_raid_gameover: energy gathering into the boss (charge and start at eff_center01, scale 3, frame 12), a ring on the ground
     *  (ground, 12), its burst (last, 104) and the gathered energy pulsing on (raid_gameover_loop, scale 3, from 129). */
    private static void gameOver(RenderLevelStageEvent ctx, Cam cam, SvRaidFxClient.Scene s, double f, Vec3 feet, double kb, float time) {
        Vec3 centre = feet.add(0, s.height * 0.5, 0);
        int light = 0xDCE8FF;
        if (f >= 12 && f < 160) {
            draw(ctx, "trail", ADD, out -> {
                for (int i = 0; i < 44; i++) {
                    double u = ((f - 12) / 34.0 + rnd(i, 1)) % 1;
                    Vec3 dir = fib(i, 44);
                    double r = 3.2 * kb * (1 - ease(u)) + 0.2 * s.height;
                    Vec3 a = centre.add(dir.scale(r + 0.5 * kb)), b = centre.add(dir.scale(r));
                    beam(out, cam, a, b, 0.06 * kb, i % 3 == 0 ? 0xFFC8F0 : light, (float) (Math.sin(Math.PI * u) * Math.min(1, (160 - f) / 30)));
                }
            });
            double ru = ((f - 12) % 40) / 40;
            draw(ctx, "ring_soft", ADD, out -> ring(out, cam, feet.add(0, 0.05, 0), new Vec3(0, 1, 0), (3.2 - 2.4 * ru) * kb, light, (float) Math.sin(Math.PI * ru)));
        }
        // soft layered light (a small hot core, a wider glow, a faint wide one) that leaves the boss readable in front of it
        double grow = f < 12 ? 0 : f < 104 ? ease((f - 12) / 92) : 1;
        double pulse = 1 + 0.08 * Math.sin(time * 9);
        if (grow > 0) draw(ctx, "glow", ADD, out -> {
            bill(out, cam, centre, s.height * (0.1 + 0.25 * grow) * pulse, 0, 0xFFFFFF, (float) (0.35 + 0.35 * grow));
            bill(out, cam, centre, s.height * (0.3 + 0.5 * grow) * pulse, 0, light, (float) (0.2 + 0.25 * grow));
            bill(out, cam, centre, s.height * (0.6 + 0.8 * grow), 0, 0xC8A8FF, (float) (0.12 * grow));
        });
        if (f >= 104 && f < 130) {
            double u = (f - 104) / 26;
            draw(ctx, "glow", ADD, out -> bill(out, cam, centre, s.height * (0.6 + 1.4 * u), 0, 0xFFFFFF, (float) (0.8 * (1 - u))));
            draw(ctx, "ring_soft", ADD, out -> ring(out, cam, centre, s.fwd, s.height * (0.3 + 1.4 * ease(u)), 0xFFFFFF, (float) (1 - u)));
        }
        if (f >= 129) {
            float b = (float) Math.min(1, (f - 129) / 20);
            draw(ctx, "rays", ADD, out -> {
                bill(out, cam, centre, 2.0 * kb * pulse, time * 0.35, light, 0.4f * b);
                bill(out, cam, centre, 1.7 * kb * pulse, -time * 0.25, 0xFFB8EC, 0.22f * b);
            });
        }
    }

    /** ej_raid_lose01: the charge at the mouth (eff_rangeattack02, 10 to 80), its flash, muzzle ring and the beam's swell (pika,
     *  muzzlering, beampow, beam_c1, 80 to 86), the beam to the players (140) and the explosion on them (140 to 330). */
    private static void lose(RenderLevelStageEvent ctx, Cam cam, SvRaidFxClient.Scene s, double f, Vec3 feet, double kb, int tera, float time) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        Vec3 head = feet.add(0, s.height * 0.85, 0), mouth = head.add(s.fwd.scale(s.width * 0.35));
        Vec3 target = mc.player.position().add(0, 1.0, 0);
        int light = 0xE4F0FF;
        if (f >= 10 && f < 140) {
            double grow = ease((f - 10) / 70) * (f >= 68 ? 1.15 : 1);
            // soft layered light at the mouth
            draw(ctx, "glow", ADD, out -> {
                bill(out, cam, mouth, (0.08 + 0.22 * grow) * kb * (1 + 0.1 * Math.sin(time * 20)), 0, 0xFFFFFF, 0.9f);
                bill(out, cam, mouth, (0.15 + 0.45 * grow) * kb, 0, light, 0.45f);
                bill(out, cam, mouth, (0.3 + 0.8 * grow) * kb, 0, tera, 0.3f);
            });
            if (f < 80) draw(ctx, "trail", ADD, out -> {
                for (int i = 0; i < 24; i++) {
                    double u = ((f - 10) / 20.0 + rnd(i, 2)) % 1;
                    Vec3 dir = fib(i, 24);
                    double r = 1.6 * kb * (1 - ease(u)) + 0.1;
                    beam(out, cam, mouth.add(dir.scale(r + 0.3 * kb)), mouth.add(dir.scale(r)), 0.05 * kb, light, (float) Math.sin(Math.PI * u));
                }
            });
        }
        if (f >= 80 && f < 100) {
            double u = (f - 80) / 20;
            draw(ctx, "glow", ADD, out -> bill(out, cam, mouth, (0.4 + 1.0 * u) * kb, 0, 0xFFFFFF, (float) (0.9 * (1 - u))));
            draw(ctx, "ring_soft", ADD, out -> ring(out, cam, mouth, s.fwd, (0.3 + 1.6 * u) * kb, light, (float) (1 - u)));
            draw(ctx, "star6", ADD, out -> bill(out, cam, mouth, 1.2 * kb * (1 - u), time, 0xFFFFFF, (float) (1 - u)));
        }
        if (f >= 140 && f < 260) {
            double w = 0.55 * kb * (1 + 0.12 * Math.sin(time * 30));
            float b = (float) Math.min(1, (260 - f) / 20);
            // a smooth beam in three layers: the Tera coloured outer glow, the light, the core
            draw(ctx, "beam", ADD, out -> {
                beam(out, cam, mouth, target, w * 2.4, tera, 0.45f * b);
                beam(out, cam, mouth, target, w * 1.2, light, 0.7f * b);
                beam(out, cam, mouth, target, w * 0.45, 0xFFFFFF, b);
            });
        }
        if (f >= 140 && f < 330) {
            // the blast on the players: soft layered light, the rays faint over it, grey smoke rolling round; it swells to the white
            double scale = f < 180 ? 1.0 + 0.4 * ease((f - 141) / 39) : f < 260 ? 1.4 - 0.4 * ease((f - 180) / 80) : 1.0 + 1.3 * ease((f - 260) / 70);
            draw(ctx, "glow", ADD, out -> {
                bill(out, cam, target, 0.35 * scale, 0, 0xFFFFFF, 0.9f);
                bill(out, cam, target, 0.8 * scale, 0, light, 0.5f);
                bill(out, cam, target, 1.5 * scale, 0, tera, 0.25f);
            });
            draw(ctx, "rays", ADD, out -> bill(out, cam, target, 1.4 * scale, time * 0.6, light, 0.35f));
            draw(ctx, "smoke", ADD, out -> {
                for (int i = 0; i < 10; i++) {
                    double a = i * 2.39996 + time * 0.4;
                    Vec3 p = target.add(Math.cos(a) * 0.9 * scale, (rnd(i, 4) - 0.3) * scale, Math.sin(a) * 0.9 * scale);
                    bill(out, cam, p, 0.7 * scale, a, 0x8890A8, 0.3f);
                }
            });
        }
    }

    // shapes, with camera-relative vertices

    /** A camera-facing square of half size h at c, turned rot in the screen's plane. */
    private static void bill(VertexConsumer out, Cam cam, Vec3 c, double h, double rot, int rgb, float bright) {
        if (bright <= 0.01f || h <= 0) return;
        double cs = Math.cos(rot) * h, sn = Math.sin(rot) * h;
        Vec3 r = new Vec3(cam.right().x(), cam.right().y(), cam.right().z()), u = new Vec3(cam.up().x(), cam.up().y(), cam.up().z());
        quad(out, cam, c, r.scale(cs).add(u.scale(sn)), u.scale(cs).subtract(r.scale(sn)), rgb, bright, 0, 0, 1);
    }

    /** A flat ring lying in the plane with normal n (the ring texture on a square there). */
    private static void ring(VertexConsumer out, Cam cam, Vec3 c, Vec3 n, double r, int rgb, float bright) {
        if (bright <= 0.01f || r <= 0) return;
        Vec3 a = Math.abs(n.y) > 0.9 ? new Vec3(1, 0, 0).cross(n).normalize() : new Vec3(0, 1, 0).cross(n).normalize();
        Vec3 b = n.cross(a).normalize();
        quad(out, cam, c, a.scale(r), b.scale(r), rgb, bright, 0, 0, 1);
    }

    /** A ribbon from p to q of width w, turned to face the camera round its own length (sparks, streaks, the beams). */
    private static void beam(VertexConsumer out, Cam cam, Vec3 p, Vec3 q, double w, int rgb, float bright) {
        if (bright <= 0.01f) return;
        Vec3 axis = q.subtract(p);
        if (axis.lengthSqr() < 1e-8) return;
        Vec3 mid = p.add(axis.scale(0.5)), view = mid.subtract(cam.pos());
        Vec3 side = axis.cross(view);
        if (side.lengthSqr() < 1e-8) return;
        side = side.normalize().scale(w / 2);
        quad(out, cam, mid, side, axis.scale(0.5), rgb, bright, 0, 0, 1);
    }

    /** A quad at c with half axes a (u) and b (v), the texture's square (u0, v0, size s), light rgb x bright. */
    private static void quad(VertexConsumer out, Cam cam, Vec3 c, Vec3 a, Vec3 b, int rgb, float bright, float u0, float v0, float s) {
        if (bright <= 0.01f) return;
        int col = 0xFF000000 | scale(rgb >> 16 & 255, bright) << 16 | scale(rgb >> 8 & 255, bright) << 8 | scale(rgb & 255, bright);
        if (SvRaidDensClient.max()) col = MaxDenRenderer.tint(col);
        float x = (float) (c.x - cam.pos().x), y = (float) (c.y - cam.pos().y), z = (float) (c.z - cam.pos().z);
        float ax = (float) a.x, ay = (float) a.y, az = (float) a.z, bx = (float) b.x, by = (float) b.y, bz = (float) b.z;
        out.addVertex(x - ax - bx, y - ay - by, z - az - bz).setUv(u0, v0).setColor(col);
        out.addVertex(x - ax + bx, y - ay + by, z - az + bz).setUv(u0, v0 + s).setColor(col);
        out.addVertex(x + ax + bx, y + ay + by, z + az + bz).setUv(u0 + s, v0 + s).setColor(col);
        out.addVertex(x + ax - bx, y + ay - by, z + az - bz).setUv(u0 + s, v0).setColor(col);
    }

    /** The sparkle colours: white, pink, gold, cyan, violet, mint. */
    private static final int[] RAINBOW = {0xFFFFFF, 0xFFA8D8, 0xFFE088, 0x88F0FF, 0xC8A8FF, 0xA8FFC8};

    /** Even directions round a sphere (i of n). */
    static Vec3 fib(int i, int n) {
        double y = 1 - 2 * (i + 0.5) / n, r = Math.sqrt(Math.max(0, 1 - y * y)), th = i * 2.399963;
        return new Vec3(Math.cos(th) * r, y, Math.sin(th) * r);
    }

    /** A flat piece's two half axes after tumbling angle a about its own axis (piece i). */
    static Vec3[] tumble(int i, double a) {
        Vec3 axis = fib((i * 7) % 18, 18);
        Vec3 u = Math.abs(axis.y) > 0.9 ? new Vec3(1, 0, 0).cross(axis).normalize() : new Vec3(0, 1, 0).cross(axis).normalize();
        Vec3 v = axis.cross(u).normalize();
        double c = Math.cos(a), s = Math.sin(a);
        Vec3 ru = u.scale(c).add(axis.scale(s * 0.7)).normalize(), rv = v.scale(c).add(u.scale(-s)).normalize();
        return new Vec3[]{ru, rv};
    }

    static double rnd(int i, int salt) {
        double x = Math.sin(i * 12.9898 + salt * 78.233) * 43758.5453;
        return x - Math.floor(x);
    }

    static double ease(double x) {
        x = Math.max(0, Math.min(1, x));
        return x * x * (3 - 2 * x);
    }

    private static int mix(int a, int b, float t) {
        int r = Math.round((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * t);
        int g = Math.round((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * t);
        int bl = Math.round((a & 255) + ((b & 255) - (a & 255)) * t);
        return r << 16 | g << 8 | bl;
    }

    private static int scale(int c, float s) {
        return Math.max(0, Math.min(255, Math.round(c * s)));
    }
}
