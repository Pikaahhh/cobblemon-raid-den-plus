package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.RaidRender;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/** Mega Floette's Light of Ruin on the client. */
public final class RuinBeamClient {
    private static final int ORDER = 33;
    private static final int ORDER_GLOW = 37;
    private static final double TEXEL = 1 / 16.0;
    private static final double TILE = 4;
    private static final int SIDES = 20;
    private static final int DEEP = 0xC8107C;
    private static final int PINK = 0xFF4CB4;
    private static final int PALE = 0xFFB4E4;
    private static final int WHITE = 0xFFFFFF;
    private static final int DARK = 0x5A0830;
    private static final int[] LIGHT = {PINK, PALE, WHITE, PINK, 0xD738FF};
    private static final double STEP = 0.1;
    private static final double FLOW = 22;
    private static final double HOLDS = 9;
    private static final double SPARE = 4;
    private static double eased = 1;
    private static double easedAt;
    private static boolean held;
    private static final double EASES = 0.55;
    private static final double PASSES = 3;

    private record Said(Vec3 flower, Vec3 spot, double radius) {
        Said to(Said o, double k) {
            return new Said(flower.lerp(o.flower, k), spot.lerp(o.spot, k), Mth.lerp(k, radius, o.radius));
        }
    }

    private static int phase;
    private static int user = -1;
    private static double since, lasts, saidAt;
    private static Said last, now;
    private static Vec3 across = new Vec3(1, 0, 0);

    private RuinBeamClient() {
    }

    static void register() {
        RaidRender.collect(false, RuinBeamClient::submit);
    }

    static void handle(MegaFightNet.Fx fx) {
        double t = HandFxClient.now();
        Said said = new Said(new Vec3(fx.x(), fx.y(), fx.z()), new Vec3(fx.x() + fx.dx(), fx.dy(), fx.z() + fx.dz()), fx.radius());
        user = fx.user();
        if (fx.target() != phase) {
            boolean on = phase >= RuinBeam.AWAY && fx.target() > phase;
            phase = fx.target();
            since = t;
            lasts = Math.max(1, fx.ticks()) / 20.0;
            last = on && now != null ? shown(t) : said;
        } else {
            last = now == null ? said : shown(t);
        }
        now = said;
        saidAt = t;
    }

    static void clear() {
        phase = RuinBeam.OFF;
        last = now = null;
    }

    private static Said shown(double t) {
        return last.to(now, Mth.clamp((t - saidAt) / STEP, 0, 1));
    }

    public static float tilt(PokemonEntity e) {
        if (e.getId() != user || phase < RuinBeam.AWAY || now == null) return 0;
        double t = HandFxClient.now();
        double k = Mth.clamp((t - since) / lasts, 0, 1);
        k = k * k * (3 - 2 * k);
        Said s = shown(t);
        Vec3 way = s.spot.subtract(s.flower);
        double down = Math.atan2(-way.y, way.horizontalDistance());
        return (float) (phase == RuinBeam.AWAY ? down * k : phase == RuinBeam.BACK ? down * (1 - k) : down);
    }

    public static double turnsAt(PokemonEntity e) {
        Pokemon p = e.getPokemon();
        return RuinBeam.UP * p.getForm().getBaseScale() * p.getScaleModifier() / 16;
    }

    static @Nullable Vec3 focus() {
        return phase < RuinBeam.AWAY || phase > RuinBeam.FADE || now == null ? null : shown(HandFxClient.now()).spot.add(0, 3, 0);
    }

    private static RenderType type(String name, boolean add) {
        return RaidRender.texColor(name + (add ? "_add" : "_blend"), RaidDenPlus.id("textures/mega_fx/" + name + ".png"),
                add ? RaidRender.Blend.LIGHTNING : RaidRender.Blend.TRANSLUCENT, false);
    }

    private static void submit(RenderLevelStageEvent ctx) {
        if (phase == RuinBeam.OFF || now == null) return;
        if (!MegaFightClient.active()) {
            clear();
            return;
        }
        double t = HandFxClient.now();
        double age = t - since;
        Said s = shown(t);
        Vec3 cam = ctx.getCamera().getPosition();
        Vector3f u = new Vector3f(ctx.getCamera().getUpVector());
        Vector3f l = new Vector3f(ctx.getCamera().getLookVector()).cross(u).normalize();
        Vec3 up = new Vec3(u);
        Vec3 right = new Vec3(l);
        Vec3 way = s.spot.subtract(s.flower);
        way = way.lengthSqr() < 1.0E-6 ? new Vec3(0, -1, 0) : way.normalize();
        Vec3 side = across.subtract(way.scale(across.dot(way)));
        if (side.lengthSqr() < 0.01) {
            side = Math.abs(way.x) < 0.7 ? way.cross(new Vec3(1, 0, 0)) : way.cross(new Vec3(0, 0, 1));
        }
        across = side = side.normalize();
        Vec3 dir = way;
        Vec3 a = side;
        Vec3 b = way.cross(side);
        switch (phase) {
            case RuinBeam.GATHER ->
                RaidRender.submit(ORDER_GLOW, type("ruin_core", false), out -> rising(new Pen(out, cam), s, t, age, right, up));
            case RuinBeam.CHARGE ->
                RaidRender.submit(ORDER_GLOW, type("ruin_core", false), out -> drawnIn(new Pen(out, cam), s, dir, a, b, t, age, right, up));
            case RuinBeam.BEAM, RuinBeam.FADE -> beam(s, dir, a, b, cam, t, age, right, up);
            default -> {
            }
        }
    }

    private static void rising(Pen pen, Said s, double t, double age, Vec3 right, Vec3 up) {
        double full = Math.min(1, age / 3);
        for (int i = 0; i < 24 + 40 * full; i++) {
            double every = 1.4 + 0.7 * hash(i, 1);
            double on = t / every + hash(i, 2);
            double k = on - Math.floor(on);
            long n = (long) Math.floor(on);
            double round = 2 * Math.PI * hash(i * 31L + n, 3);
            double far = 2.5 + 6 * hash(i * 31L + n, 4);
            Vec3 foot = new Vec3(s.flower.x + Math.cos(round) * far, s.spot.y + 0.1, s.flower.z + Math.sin(round) * far);
            mote(pen, foot, s.flower, new Vec3(0, 1, 0), k, i, right, up);
        }
    }

    private static void drawnIn(Pen pen, Said s, Vec3 way, Vec3 side, Vec3 other, double t, double age, Vec3 right, Vec3 up) {
        double full = Mth.clamp(age / lasts, 0, 1);
        for (int i = 0; i < 40 + 90 * full; i++) {
            double every = 1.3 - 0.5 * full + 0.5 * hash(i, 1);
            double on = age / every + hash(i, 2);
            double k = on - Math.floor(on);
            long n = (long) Math.floor(on);
            double round = 2 * Math.PI * hash(i * 31L + n, 3);
            double out = 0.95 * Math.sqrt(hash(i * 31L + n, 4));
            double far = 6 + 8 * hash(i * 31L + n, 5);
            Vec3 dir = way.scale(Math.sqrt(1 - out * out)).add(side.scale(Math.cos(round) * out)).add(other.scale(Math.sin(round) * out));
            mote(pen, s.flower.add(dir.scale(far)), s.flower, way, k, i, right, up);
        }
        double r = (0.2 + 0.55 * full) * s.radius * (1 + 0.06 * Math.sin(t * 25));
        ball(pen, s.flower.add(way.scale(0.3)), r, right, up, 1);
    }

    private static void mote(Pen pen, Vec3 from, Vec3 to, Vec3 axis, double k, int i, Vec3 right, Vec3 up) {
        int rgb = LIGHT[i % LIGHT.length];
        for (int tail = 0; tail < 4; tail++) {
            double at = k - tail * 0.035;
            if (at <= 0) return;
            double in = Math.pow(at, 1.7);
            double turned = 1.6 * in * (i % 2 == 0 ? 1 : -1);
            Vec3 off = from.subtract(to).scale(1 - in);
            off = about(off, axis, turned);
            double half = TEXEL * (tail == 0 ? 2 : tail < 3 ? 1.5 : 1) * (at > 0.85 ? 0.75 : 1);
            int alpha = at < 0.12 ? 90 : at > 0.96 ? 110 : tail == 0 ? 255 : 200 - 45 * tail;
            pen.square(to.add(off), right, up, half, rgb, alpha);
        }
    }

    private static Vec3 about(Vec3 v, Vec3 axis, double by) {
        double c = Math.cos(by);
        double s = Math.sin(by);
        return v.scale(c).add(axis.cross(v).scale(s)).add(axis.scale(axis.dot(v) * (1 - c)));
    }

    private static void ball(Pen pen, Vec3 at, double r, Vec3 right, Vec3 up, double alpha) {
        double px = r > 1 ? TEXEL * 2 : TEXEL;
        round(pen, at, r * 1.3, px, right, up, PINK, (int) (90 * alpha));
        round(pen, at, r, px, right, up, PINK, (int) (255 * alpha));
        round(pen, at, r * 0.8, px, right, up, PALE, (int) (255 * alpha));
        round(pen, at, r * 0.6, px, right, up, WHITE, (int) (255 * alpha));
    }

    private static void round(Pen pen, Vec3 at, double r, double px, Vec3 right, Vec3 up, int rgb, int alpha) {
        int n = (int) Math.round(r / px);
        for (int y = -n; y < n; y++) {
            double h = (y + 0.5) / n;
            double w = Math.round(Math.sqrt(Math.max(0, 1 - h * h)) * n) * px;
            if (w > 0) pen.quad(at.add(up.scale((y + 0.5) * px)), right.scale(w), up.scale(px / 2), rgb, alpha);
        }
    }

    private static void beam(Said s, Vec3 way, Vec3 side, Vec3 other, Vec3 cam, double t, double age, Vec3 right, Vec3 up) {
        boolean fading = phase == RuinBeam.FADE;
        double left = fading ? 1 - Mth.clamp(age / lasts, 0, 1) : 1;
        double r = s.radius * left * (fading ? 1 : 1 + 0.3 * Math.max(0, 1 - age / 0.25)) * (1 + 0.02 * Math.sin(t * 31));
        double whole = s.spot.distanceTo(s.flower);
        double length = fading ? whole : whole * Math.min(1, age / 0.2);
        if (r < TEXEL) return;
        double flat = Math.round(r / TEXEL) * TEXEL;
        Vec3 to = cam.subtract(s.flower);
        Vec3 aside = to.subtract(way.scale(to.dot(way)));
        boolean down = length >= whole - 0.01;
        double deep = down ? length + flat * way.horizontalDistance() / Math.max(0.3, -way.y) + 0.3 : length;
        double thins = to.dot(way) > -0.5 && to.dot(way) < deep + PASSES
                ? Math.ceil(Mth.clamp((aside.length() - flat * 1.15) / PASSES, 0, 1) * 4) / 4
                : 1;
        LocalPlayer me = Minecraft.getInstance().player;
        boolean in = false;
        if (me != null) {
            Vec3 at = me.position().add(0, 1, 0).subtract(s.flower);
            Vec3 off = at.subtract(way.scale(at.dot(way)));
            in = at.dot(way) > 0 && at.dot(way) < deep + 1 && off.length() < flat * 1.2 + (held ? 1.5 : 0.5)
                    && to.distanceTo(at) < HOLDS + (held ? 2 : 0);
        }
        held = in;
        eased += Mth.clamp((in ? Math.min(0.5, thins) : thins) - eased, -(t - easedAt) / EASES, (t - easedAt) / EASES);
        easedAt = t;
        double clear = Math.ceil(eased * 8) / 8;
        double bright = Mth.clamp((clear - 0.5) * 2, 0, 1);
        boolean inside = bright <= 0;
        if (down) {
            RaidRender.submit(ORDER, type("ruin_core", false), out -> floor(new Pen(out, cam), s, flat, left, t));
        }
        if (!inside) {
            RaidRender.submit(ORDER, type("ruin_core", false),
                    out -> tube(out, cam, s.flower, way, side, other, flat * 0.62, deep, t * FLOW * 1.3, WHITE, (int) (255 * bright)));
        }
        RaidRender.submit(ORDER, type("ruin_beam", false), out -> tube(out, cam, s.flower, way, side, other, flat, deep, t * FLOW, WHITE,
                (int) (Mth.lerp(bright, 70 * Math.min(1, clear * 2 + 0.25), 255))));
        if (!inside) {
            RaidRender.submit(ORDER_GLOW, type("ruin_beam", true),
                    out -> tube(out, cam, s.flower, way, side, other, flat * 1.16, deep, t * FLOW * 0.7, DEEP, (int) (120 * bright)));
        }
        RaidRender.submit(ORDER_GLOW, type("ruin_core", false), out -> {
            Pen pen = new Pen(out, cam);
            if (!inside) ball(pen, s.flower.add(way.scale(0.2)), flat * 0.8, right, up, bright);
            if (!down) {
                ball(pen, s.flower.add(way.scale(length)), flat * 1.1, right, up, 0.9);
            } else {
                splash(pen, s, flat, left, t, right, up);
            }
            for (int i = 0; i < 110; i++) {
                double every = length / (12 + 10 * hash(i, 1));
                double on = t / every + hash(i, 2);
                double k = on - Math.floor(on);
                double round = 2 * Math.PI * hash(i, 3) + k * 5;
                double off = flat * (1.02 + 0.35 * hash(i, 4));
                Vec3 at = s.flower.add(way.scale(k * length))
                        .add(side.scale(Math.cos(round) * off))
                        .add(other.scale(Math.sin(round) * off));
                if (at.y < s.spot.y || at.distanceToSqr(cam) < SPARE * SPARE) continue;
                pen.square(at, right, up, TEXEL * (i % 3 == 0 ? 2.5 : 1.5), i % 4 == 0 ? DARK : LIGHT[i % LIGHT.length],
                        (int) (240 * left));
            }
        });
    }

    private static void floor(Pen pen, Said s, double r, double left, double t) {
        Vec3 at = s.spot.add(0, 0.05, 0);
        Vec3 x = new Vec3(1, 0, 0);
        Vec3 z = new Vec3(0, 0, 1);
        double px = TEXEL * 2;
        round(pen, at, r + 0.9 + 0.15 * Math.sin(t * 14), px, x, z, PINK, (int) (90 * left));
        round(pen, at.add(0, 0.01, 0), r, px, x, z, WHITE, (int) (255 * left));
        round(pen, at.add(0, 0.02, 0), r - 3 * TEXEL, px, x, z, PINK, (int) (255 * left));
        round(pen, at.add(0, 0.03, 0), r * 0.75, px, x, z, PALE, (int) (255 * left));
    }

    private static void splash(Pen pen, Said s, double r, double left, double t, Vec3 right, Vec3 up) {
        for (int i = 0; i < 90; i++) {
            double every = 0.35 + 0.35 * hash(i, 21);
            double on = t / every + hash(i, 22);
            double k = on - Math.floor(on);
            long n = (long) Math.floor(on);
            double round = 2 * Math.PI * hash(i * 31L + n, 23);
            double far = r + k * (0.8 + 2.2 * hash(i * 31L + n, 24));
            double high = 4 * k * (1 - k) * (0.4 + 1.8 * hash(i * 31L + n, 25));
            Vec3 at = s.spot.add(Math.cos(round) * far, 0.1 + high, Math.sin(round) * far);
            if (at.distanceToSqr(pen.cam) < SPARE * SPARE) continue;
            pen.square(at, right, up, TEXEL * (i % 3 == 0 ? 2.5 : 1.5) * (k > 0.7 ? 0.6 : 1), LIGHT[i % LIGHT.length], (int) (240 * left));
        }
    }

    private static void tube(VertexConsumer out, Vec3 cam, Vec3 from, Vec3 way, Vec3 side, Vec3 other, double r, double length, double run,
            int rgb, int alpha) {
        double tiles = Math.max(1, Math.round(2 * Math.PI * r / TILE));
        double start = -Math.floor(run % TILE / TEXEL) * TEXEL / TILE;
        double end = start + length / TILE;
        int argb = alpha << 24 | rgb;
        Vec3 a = from.subtract(cam);
        Vec3 b = a.add(way.scale(length));
        for (int i = 0; i < SIDES; i++) {
            double p = 2 * Math.PI * i / SIDES;
            double q = 2 * Math.PI * (i + 1) / SIDES;
            Vec3 e = side.scale(Math.cos(p) * r).add(other.scale(Math.sin(p) * r));
            Vec3 g = side.scale(Math.cos(q) * r).add(other.scale(Math.sin(q) * r));
            double px = e.x;
            double py = e.y;
            double pz = e.z;
            double qx = g.x;
            double qy = g.y;
            double qz = g.z;
            float u0 = (float) (tiles * i / SIDES);
            float u1 = (float) (tiles * (i + 1) / SIDES);
            out.addVertex((float) (a.x + px), (float) (a.y + py), (float) (a.z + pz)).setUv(u0, (float) start).setColor(argb);
            out.addVertex((float) (b.x + px), (float) (b.y + py), (float) (b.z + pz)).setUv(u0, (float) end).setColor(argb);
            out.addVertex((float) (b.x + qx), (float) (b.y + qy), (float) (b.z + qz)).setUv(u1, (float) end).setColor(argb);
            out.addVertex((float) (a.x + qx), (float) (a.y + qy), (float) (a.z + qz)).setUv(u1, (float) start).setColor(argb);
        }
    }

    private record Pen(VertexConsumer out, Vec3 cam) {
        private static final float UV = 0.5f / 64;

        void square(Vec3 at, Vec3 right, Vec3 up, double half, int rgb, int alpha) {
            quad(at, right.scale(half), up.scale(half), rgb, alpha);
        }

        void quad(Vec3 at, Vec3 a, Vec3 b, int rgb, int alpha) {
            if (alpha < 4) return;
            Vec3 c = at.subtract(cam);
            int argb = Math.min(255, alpha) << 24 | rgb;
            put(c.subtract(a).subtract(b), argb);
            put(c.subtract(a).add(b), argb);
            put(c.add(a).add(b), argb);
            put(c.add(a).subtract(b), argb);
        }

        private void put(Vec3 p, int argb) {
            out.addVertex((float) p.x, (float) p.y, (float) p.z).setUv(UV, UV).setColor(argb);
        }
    }

    private static double hash(long i, long j) {
        return EntranceScene.hash(i, j);
    }
}
