package dev.raiddenplus.arena;

import com.cobblemon.mod.common.api.pokeball.PokeBalls;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battleanim.BattleAnims;
import dev.raiddenplus.battleanim.BattleBall;
import dev.raiddenplus.battleanim.GiantBall;
import dev.raiddenplus.compat.AfterPack;
import dev.raiddenplus.compat.MaxCatchClient;
import dev.raiddenplus.compat.RaidRender;
import dev.raiddenplus.mega.DynamaxPalette;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import static dev.raiddenplus.battleanim.Motion.smooth;

/** The small effects added before Mega Showdown's own transformation effect, drawn on each client while an ArenaShow sequence plays. */
public final class ArenaFx {
    public static final double STREAK_FLIGHT = TransformStreaks.FLIGHT;

    private static final ResourceLocation ATLAS = RaidDenPlus.id("arena/transform_fx");
    private static final int GLOW = TransformStreaks.GLOW;
    private static final int CORE = TransformStreaks.CORE;
    private static final int FULL_BRIGHT = 0xF000F0;

    private static final ResourceLocation FLUSH = RaidDenPlus.id("flush");
    private static final ResourceLocation GIANT_BALL = RaidDenPlus.id("giant_ball");

    private static boolean made, failed, drawn;

    private ArenaFx() {
    }

    static void registerFlush() {
        WorldRenderEvents.AFTER_ENTITIES.addPhaseOrdering(Event.DEFAULT_PHASE, FLUSH);
        WorldRenderEvents.AFTER_ENTITIES.addPhaseOrdering(FLUSH, GIANT_BALL);
        WorldRenderEvents.AFTER_ENTITIES.register(FLUSH, context -> {
            if (!drawn) return;
            drawn = false;
            Minecraft.getInstance().renderBuffers().bufferSource().endBatch();
        });
        WorldRenderEvents.AFTER_ENTITIES.register(GIANT_BALL, context -> {
            GiantBall.drawQueued();
            RaidRender.coverRest();
        });
    }

    public static void drew() {
        drawn = true;
    }

    record Stage(Vec3 base, Vec3 monAt, double h, double w, double span, Vec3 fwd, Vec3 right, Vec3 face, Vec3 faceRight) {
        Vec3 mid() {
            return monAt.add(0, h * 0.55, 0);
        }
    }

    static @Nullable Stage stage(ArenaShow.Show s) {
        return stage(s.trainer, s.pokemon);
    }

    private static @Nullable Stage stage(int trainer, int pokemon) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return null;
        Entity who = trainer < 0 ? null : mc.level.getEntity(trainer);
        Entity mon = pokemon < 0 ? null : mc.level.getEntity(pokemon);
        if (who == null || mon == null) return null;
        Vec3 base = who.position();
        Vec3 monAt = mon.position();
        Vec3 fwd = new Vec3(monAt.x - base.x, 0, monAt.z - base.z);
        fwd = fwd.lengthSqr() < 0.25 ? Vec3.directionFromRotation(0, who.getYRot()).multiply(1, 0, 1).normalize() : fwd.normalize();
        Vec3 right = new Vec3(-fwd.z, 0, fwd.x);
        Vec3 face = fwd;
        Vec3 look = Vec3.directionFromRotation(0, mon.getYRot());
        if (look.lengthSqr() > 1e-6 && look.dot(fwd) > 0.5) face = new Vec3(look.x, 0, look.z).normalize();
        Vec3 faceRight = new Vec3(-face.z, 0, face.x);
        double h = Math.max(0.4, mon.getBbHeight());
        double w = Math.max(0.4, mon.getBbWidth());
        return new Stage(base, monAt, h, w, Math.max(h, w), fwd, right, face, faceRight);
    }

    static Vec3 hand(ArenaShow.Show s, Stage st) {
        return hand(s.trainer, s.wrist, st);
    }

    public static @Nullable Vec3 wrist(int trainer, int pokemon, int wrist) {
        Stage st = stage(trainer, pokemon);
        return st == null ? null : hand(trainer, wrist, st);
    }

    private static Vec3 hand(int trainer, int wrist, Stage st) {
        Minecraft mc = Minecraft.getInstance();
        Vec3 origin = BattleAnims.itemOrigin(trainer, mc.getTimer().getGameTimeDeltaPartialTick(false));
        if (origin != null && origin.distanceToSqr(st.base) < 9) return origin;
        Vec3 seen = BattleAnims.handAt(trainer, 0.25);
        if (seen != null && seen.distanceToSqr(st.base) < 9) return seen;
        double side = wrist == ArenaNet.LEFT_WRIST ? -1 : 1;
        return st.base.add(st.right.scale(0.38 * side)).add(st.fwd.scale(0.05)).add(0, 2.45, 0);
    }

    private record Loose(int trainer, int pokemon, int wrist, long token, double release) {
    }

    private static final List<Loose> LOOSE = new ArrayList<>();
    private static long looseTokens = 1;

    public static void megaStreaks(int trainer, int pokemon, int wrist, double inSeconds) {
        LOOSE.removeIf(l -> l.trainer == trainer);
        LOOSE.add(new Loose(trainer, pokemon, wrist, looseTokens++, ArenaShow.now() + inSeconds));
    }

    private static void loose(WorldRenderContext context) {
        if (LOOSE.isEmpty() || failed) return;
        double t = ArenaShow.now();
        try {
            if (!make()) return;
            Draw d = new Draw(context.camera().getPosition(), context.camera().rotation());
            for (Iterator<Loose> it = LOOSE.iterator(); it.hasNext();) {
                Loose l = it.next();
                double since = t - l.release;
                Stage st = stage(l.trainer, l.pokemon);
                if (st == null || since > TransformStreaks.length(ArenaNet.MEGA)) {
                    it.remove();
                    continue;
                }
                if (since < 0) continue;
                Vec3 from = hand(l.trainer, l.wrist, st);
                TransformStreaks.Scene scene = new TransformStreaks.Scene(ArenaNet.MEGA, l.token, 0, xyz(from), xyz(st.mid()), st.h,
                        st.span, xyz(st.right), xyz(st.face), xyz(st.faceRight), xyz(d.cam), xyz(d.plane(1, 0)), xyz(d.plane(0, 1)));
                TransformStreaks.draw(scene, since, d::raw);
            }
            d.submit(context);
        } catch (RuntimeException e) {
            failed = true;
            RaidDenPlus.LOGGER.warn("Couldn't draw the Mega Evolution streaks, so they are turned off", e);
        }
    }

    static void submit(WorldRenderContext context) {
        if (!failed) dynamax(context);
        loose(context);
        ArenaShow.Show s = ArenaShow.current();
        if (s == null || failed || s.kind == ArenaNet.DYNAMAX || s.quick) return;
        Stage st = stage(s);
        if (st == null) return;
        try {
            if (!make()) return;
            double t = ArenaShow.now();
            Draw d = new Draw(context.camera().getPosition(), context.camera().rotation());
            Vec3 item = hand(s, st);
            double rel = s.released();
            if (s.kind != ArenaNet.MEGA) light(d, s, item, t, rel);
            streaks(d, s, st, item, t, rel);
            d.submit(context);
        } catch (RuntimeException e) {
            failed = true;
            RaidDenPlus.LOGGER.warn("Couldn't draw the transformation streaks, so they are turned off", e);
        }
    }

    private static void dynamax(WorldRenderContext context) {
        DynamaxShow.frame();
        DynamaxShrinkClient.frame();
        boolean grow = DynamaxShow.active();
        boolean shrink = DynamaxShrinkClient.active();
        if (!grow && !shrink) return;
        try {
            if (!make()) return;
            Draw d = new Draw(context.camera().getPosition(), context.camera().rotation());
            float partial = context.tickCounter().getGameTimeDeltaPartialTick(false);
            MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
            if (grow) {
                DynamaxShow.draw(d::raw, d.cam, d.plane(1, 0), d.plane(0, 1), (at, roll, yaw, size) -> BattleBall.world(buffers, d.cam,
                        PokeBalls.INSTANCE.getPREMIER_BALL(), new double[]{at.x, at.y, at.z, roll, yaw}, size, partial, true));
            }
            if (shrink) DynamaxShrinkClient.draw(d::raw, d.cam, d.plane(1, 0), d.plane(0, 1));
            d.submit(context);
        } catch (RuntimeException e) {
            failed = true;
            RaidDenPlus.LOGGER.warn("Couldn't draw the Dynamax effects, so they are turned off", e);
        }
    }

    private static boolean maxFailed;

    public static void submitMaxCatch(WorldRenderContext context) {
        if (maxFailed || !MaxCatchClient.drawing()) return;
        try {
            if (!make()) return;
            Draw d = new Draw(context.camera().getPosition(), context.camera().rotation());
            float partial = context.tickCounter().getGameTimeDeltaPartialTick(false);
            MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
            MaxCatchClient.draw(d::raw, d.cam, d.plane(1, 0), d.plane(0, 1), (ball, giant, at, yaw, pitch, roll, scale, open) -> BattleBall
                    .world(buffers, d.cam, ball, at.x, at.y, at.z, yaw, pitch, roll, scale, partial, open, giant));
            d.submit(context);
        } catch (RuntimeException e) {
            maxFailed = true;
            RaidDenPlus.LOGGER.warn("Couldn't draw the Max raid capture effects, so they are turned off", e);
        }
    }

    private static void light(Draw d, ArenaShow.Show s, Vec3 at, double t, double rel) {
        double up = s.raised();
        double k = smooth((t - up + 0.2) / 0.4) * (1 - smooth((t - rel - 0.15) / 0.3));
        if (k <= 0.01) return;
        int colour = itemColour(s, t);
        double pulse = 0.85 + 0.15 * Math.sin(t * 8);
        d.sprite(GLOW, at, (0.28 + 0.1 * smooth((t - up) / 1.2)) * pulse, argb(0.75 * k, colour));
        d.sprite(CORE, at, 0.09, argb(0.95 * k, 0xFFFFFF));
        double pop = (t - rel) / 0.25;
        if (pop > 0 && pop < 1) d.sprite(GLOW, at, 0.3 + 0.5 * pop, argb(0.8 * (1 - pop), 0xFFFFFF));
    }

    private static void streaks(Draw d, ArenaShow.Show s, Stage st, Vec3 from, double t, double rel) {
        double since = t - rel;
        if (since < 0 || since > TransformStreaks.length(s.kind)) return;
        Vec3 eyeRight = d.plane(1, 0);
        Vec3 eyeUp = d.plane(0, 1);
        TransformStreaks.Scene scene = new TransformStreaks.Scene(s.kind, s.token, typeColour(s.type, t), xyz(from), xyz(st.mid()), st.h,
                st.span, xyz(st.right), xyz(st.face), xyz(st.faceRight), xyz(d.cam), xyz(eyeRight), xyz(eyeUp));
        TransformStreaks.draw(scene, since, d::raw);
    }

    private static double[] xyz(Vec3 v) {
        return new double[]{v.x, v.y, v.z};
    }

    private static int itemColour(ArenaShow.Show s, double t) {
        return switch (s.kind) {
            case ArenaNet.TERA -> mixRgb(0xBFF4FF, typeColour(s.type, t), 0.3);
            case ArenaNet.DYNAMAX -> 0xFF4A6A;
            default -> 0xFFF0C0;
        };
    }

    private static final class Quad {
        final float[] v = new float[20];
        final int[] colour = new int[4];
        float dist;
    }

    private static final class Draw {
        final Vec3 cam;
        final Quaternionf facing;
        final List<Quad> quads = new ArrayList<>();

        Draw(Vec3 cam, Quaternionf facing) {
            this.cam = cam;
            this.facing = facing;
        }

        Vec3 plane(double dx, double dy) {
            Vector3f v = facing.transform(new Vector3f((float) dx, (float) dy, 0));
            return new Vec3(v.x, v.y, v.z);
        }

        void raw(double[] p, float[] uv, int colour) {
            colour = DynamaxPalette.tint(colour);
            quad(new Vec3(p[0], p[1], p[2]), new Vec3(p[3], p[4], p[5]), new Vec3(p[6], p[7], p[8]), new Vec3(p[9], p[10], p[11]), uv,
                    new int[]{colour, colour, colour, colour});
        }

        void quad(Vec3 a, Vec3 b, Vec3 c, Vec3 e, float[] uv, int[] colours) {
            if (((colours[0] | colours[1] | colours[2] | colours[3]) >>> 24) < 4) return;
            Quad q = new Quad();
            Vec3[] p = {a, b, c, e};
            float mx = 0;
            float my = 0;
            float mz = 0;
            for (int k = 0; k < 4; k++) {
                float x = (float) (p[k].x - cam.x);
                float y = (float) (p[k].y - cam.y);
                float z = (float) (p[k].z - cam.z);
                q.v[k * 5] = x;
                q.v[k * 5 + 1] = y;
                q.v[k * 5 + 2] = z;
                q.v[k * 5 + 3] = uv[k * 2];
                q.v[k * 5 + 4] = uv[k * 2 + 1];
                q.colour[k] = colours[k];
                mx += x;
                my += y;
                mz += z;
            }
            q.dist = mx * mx + my * my + mz * mz;
            quads.add(q);
        }

        void sprite(int cell, Vec3 at, double half, int colour) {
            Vec3 x = plane(half, 0);
            Vec3 y = plane(0, half);
            float[] c = TransformStreaks.cellUv(cell);
            quad(at.subtract(x).subtract(y), at.add(x).subtract(y), at.add(x).add(y), at.subtract(x).add(y),
                    new float[]{c[0], c[3], c[2], c[3], c[2], c[1], c[0], c[1]}, new int[]{colour, colour, colour, colour});
        }

        void submit(WorldRenderContext context) {
            MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
            if (!quads.isEmpty()) {
                quads.sort((a, b) -> Float.compare(b.dist, a.dist));
                VertexConsumer consumer = buffers.getBuffer(AfterPack.overlay(RenderType.entityTranslucentEmissive(ATLAS), true));
                for (Quad q : quads) {
                    for (int pass = 0; pass < 2; pass++) {
                        for (int k = 0; k < 4; k++) {
                            int c = pass == 0 ? k : 3 - k;
                            int o = c * 5;
                            consumer.addVertex(q.v[o], q.v[o + 1], q.v[o + 2], q.colour[c], q.v[o + 3], q.v[o + 4],
                                    OverlayTexture.NO_OVERLAY, FULL_BRIGHT, 0f, 1f, 0f);
                        }
                    }
                }
                RaidRender.cover(ATLAS, RaidRender.Blend.TRANSLUCENT, out -> {
                    for (Quad q : quads) {
                        for (int k = 0; k < 4; k++) {
                            out.addVertex(q.v[k * 5], q.v[k * 5 + 1], q.v[k * 5 + 2])
                                    .setUv(q.v[k * 5 + 3], q.v[k * 5 + 4])
                                    .setColor(q.colour[k]);
                        }
                    }
                });
            }
            drew();
        }
    }

    private static boolean make() {
        if (made) return true;
        made = true;
        int w = TransformStreaks.CELL * TransformStreaks.CELLS;
        int h = TransformStreaks.CELL;
        int[] px = TransformStreaks.atlas();
        NativeImage img = new NativeImage(w, h, true);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int c = px[y * w + x];
                img.setPixelRGBA(x, y, c & 0xFF00FF00 | (c >> 16) & 0xFF | (c & 0xFF) << 16);
            }
        }
        Minecraft.getInstance().getTextureManager().register(ATLAS, new DynamicTexture(img));
        return true;
    }

    static int typeColour(String type, double t) {
        return switch (type) {
            case "normal" -> 0xC6C6A7;
            case "fire" -> 0xFF8A3C;
            case "water" -> 0x6390F0;
            case "electric" -> 0xF7D02C;
            case "grass" -> 0x7AC74C;
            case "ice" -> 0x96D9D6;
            case "fighting" -> 0xD8433C;
            case "poison" -> 0xB34EB1;
            case "ground" -> 0xE2BF65;
            case "flying" -> 0xA98FF3;
            case "psychic" -> 0xF95587;
            case "bug" -> 0xA6B91A;
            case "rock" -> 0xC6B15A;
            case "ghost" -> 0x8A6BB8;
            case "dragon" -> 0x7F4BFF;
            case "dark" -> 0x8A6E5C;
            case "steel" -> 0xB7B7CE;
            case "fairy" -> 0xF09AD0;
            case "stellar" -> hsv(t * 0.35, 0.45, 1);
            default -> 0x9FE8FF;
        };
    }

    static int argb(double a, int rgb) {
        return (int) Math.round(255 * Math.max(0, Math.min(1, a))) << 24 | (rgb & 0xFFFFFF);
    }

    static int mixRgb(int a, int b, double k) {
        k = Math.max(0, Math.min(1, k));
        int r = (int) Math.round(((a >> 16) & 255) * (1 - k) + ((b >> 16) & 255) * k);
        int g = (int) Math.round(((a >> 8) & 255) * (1 - k) + ((b >> 8) & 255) * k);
        int bl = (int) Math.round((a & 255) * (1 - k) + (b & 255) * k);
        return r << 16 | g << 8 | bl;
    }

    static int hsv(double h, double s, double v) {
        double x = (h - Math.floor(h)) * 6;
        double c = v * s;
        double m = v - c;
        double y = c * (1 - Math.abs(x % 2 - 1));
        double r, g, b;
        switch ((int) x) {
            case 0 -> {
                r = c;
                g = y;
                b = 0;
            }
            case 1 -> {
                r = y;
                g = c;
                b = 0;
            }
            case 2 -> {
                r = 0;
                g = c;
                b = y;
            }
            case 3 -> {
                r = 0;
                g = y;
                b = c;
            }
            case 4 -> {
                r = y;
                g = 0;
                b = c;
            }
            default -> {
                r = c;
                g = 0;
                b = y;
            }
        }
        return (int) Math.round((r + m) * 255) << 16 | (int) Math.round((g + m) * 255) << 8 | (int) Math.round((b + m) * 255);
    }
}
