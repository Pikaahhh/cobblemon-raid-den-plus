package dev.raiddenplus.megafight;

import com.mojang.blaze3d.platform.NativeImage;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.RaidRender;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/** Draws the Mega fight's effects on the client. */
final class ZaFxClient {
    static final double ZA_HEIGHT = 1.2;
    static final double SCALE_MIN = 0.6;
    static final double SCALE_MAX = 2.2;
    static final int STRONG_POWER = 70;
    static final int BOSS_NUM = 2000;
    static final int MAX_RUNS = 96;
    static final double KEEP_OVERLAP = 0.3;
    static final double MAX_SECONDS = 12;
    static final int ORDER_BLEND = 32;
    static final int ORDER_ADD = 33;
    static final String[] HIT_NAMES = {"normal", "kakutou", "hikou", "doku", "jimen", "iwa", "mushi", "ghost", "hagane", "fire", "water",
            "kusa", "thunder", "esper", "kori", "dragon", "aku", "fairy"};

    static final class Run {
        final ZaFxData.Set set;
        final ZaFxSim.Track track;
        final double start;
        double stop;
        final long seed;
        final double[] rot;
        final int owner;
        final String tag;
        final float fade;

        Run(ZaFxData.Set set, ZaFxSim.Track track, double start, double stop, long seed, double[] rot, int owner, String tag, float fade) {
            this.set = set;
            this.track = track;
            this.start = start;
            this.stop = stop;
            this.seed = seed;
            this.rot = rot;
            this.owner = owner;
            this.tag = tag;
            this.fade = fade;
        }

        double end() {
            double length = ZaFxSim.length(set, stop < 0 ? -1 : stop - start);
            return start + Math.min(MAX_SECONDS, length);
        }
    }

    static final List<Run> RUNS = new ArrayList<>();
    private static long seeds = 1;
    private static float partial;

    private ZaFxClient() {
    }

    static void register() {
        RaidRender.init();
        RaidRender.collect(false, ZaFxClient::submit);
        ZaFxSim.TEXELS = ZaFxClient::readTexels;
        HandFxClient.register();
        RuinBeamClient.register();
        BossActsClient.register();
        StandsClient.register();
    }

    static void clear() {
        RUNS.clear();
        BITS.clear();
        KEPT.clear();
        lastPhase = 0;
        ZaFxSim.clearTexels();
        HandFxClient.clear();
        ArenaSolids.seen(List.of());
        BossActsClient.clear();
        StandsClient.clear();
    }

    private static ZaFxSim.@Nullable Texels readTexels(String name) {
        Minecraft mc = Minecraft.getInstance();
        var res = mc.getResourceManager().getResource(RaidDenPlus.id("textures/za_fx/" + name + ".png"));
        if (res.isEmpty()) return null;
        try (InputStream in = res.get().open(); NativeImage img = NativeImage.read(in)) {
            int w = img.getWidth();
            int h = img.getHeight();
            int[] argb = new int[w * h];
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int c = img.getPixelRGBA(x, y);
                    argb[y * w + x] = (c & 0xFF00FF00) | (c & 0xFF) << 16 | (c >> 16 & 0xFF);
                }
            }
            return new ZaFxSim.Texels(w, h, argb);
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Mega fight: couldn't read effect texture {}", name, e);
            return null;
        }
    }

    static final class Bit {
        final int kind, type, owner, shot;
        final double start;
        double life;
        final long seed;
        final double[] from;
        double[] to;
        final double size;
        final boolean big;

        Bit(int kind, int type, int owner, int shot, double start, double life, long seed, double[] from, double[] to, double size,
                boolean big) {
            this.kind = kind;
            this.type = type;
            this.owner = owner;
            this.shot = shot;
            this.start = start;
            this.life = life;
            this.seed = seed;
            this.from = from;
            this.to = to;
            this.size = size;
            this.big = big;
        }
    }

    static final int BIT_BURST = 0;
    static final int BIT_BEAM = 1;
    static final int BIT_BUBBLE = 2;
    static final List<Bit> BITS = new ArrayList<>();
    static final int MAX_BITS = 48;
    static final double BURST_OUT = 0.2;
    static final double BEAM_WIDTH = 0.9;
    static final double BEAM_THIN = 0.5;
    static final double BEAM_THICK = 1.6;
    static final double BEAM_MIN_LENGTH = 3;
    static final double BEAM_MERGE = 0.5;
    static final java.util.Set<Integer> STREAM_MOVES = java.util.Set.of(60, 61, 62, 406, 430);
    static final java.util.Set<Integer> PROTECT_MOVES = java.util.Set.of(182, 197, 588, 596, 661, 792, 852, 908);
    static final double PROTECT_SECONDS = 1.2;
    static final double BUBBLE_SIZE = 0.75;
    static final double BUBBLE_LEAST = 0.9;

    private static void bit(Bit b) {
        if (BITS.size() >= MAX_BITS) BITS.removeFirst();
        BITS.add(b);
    }

    private static ZaMoves.@Nullable Bullet beamBullet(int num) {
        int base = num >= BOSS_NUM ? num - BOSS_NUM : num;
        try {
            for (ZaMoves.Move m : ZaMoves.all().values()) {
                if (m.num() != base) continue;
                for (ZaMoves.Attack a : m.attacks()) {
                    for (ZaMoves.Bullet b : a.bullets()) {
                        if (b.shape() == 1 && b.velocity() > 0) return b;
                    }
                }
            }
        } catch (RuntimeException | LinkageError ignored) {
        }
        return null;
    }

    private static final Map<String, Run> KEPT = new HashMap<>();
    private static int lastPhase;

    static void state(MegaFightNet.State s) {
        HandFxClient.state(s);
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        double t = now();
        Map<String, Supplier<Run>> want = new HashMap<>();
        Entity boss = mc.level.getEntity(s.boss());
        if (boss != null) {
            Vec3 ahead = boss.position().add(boss.getLookAngle());
            if (s.bossPhase() > 0) {
                want.put("aura", () -> kept("bousou_aura_heatup01", onEntity(boss, ahead, "eff_center01", null, 1), s.boss()));
            }
            if (s.bossPhase() > lastPhase) {
                for (String name : new String[]{"heatup01_roar01", "heatup01_transition01"}) {
                    ZaFxData.Set set = ZaFxData.common(name);
                    if (set != null) start(set, onEntity(boss, ahead, "eff_center01", null, 1), t, -1, null, s.boss(), "heat");
                }
            }
        }
        lastPhase = s.bossPhase();
        for (Iterator<Map.Entry<String, Run>> it = KEPT.entrySet().iterator(); it.hasNext();) {
            Map.Entry<String, Run> e = it.next();
            if (want.containsKey(e.getKey())) continue;
            e.getValue().stop = t;
            it.remove();
        }
        for (Map.Entry<String, Supplier<Run>> e : want.entrySet()) {
            Run r = KEPT.get(e.getKey());
            if (r != null && RUNS.contains(r) && t < r.end() - KEEP_OVERLAP) continue;
            Run next = e.getValue().get();
            if (next == null) continue;
            KEPT.put(e.getKey(), next);
        }
    }

    private static @Nullable Run kept(String name, ZaFxSim.Track track, int owner) {
        ZaFxData.Set set = ZaFxData.common(name);
        if (set == null) return null;
        start(set, track, now(), -1, null, owner, "kept");
        return RUNS.getLast();
    }

    private static double now() {
        return MegaFightClock.millis() / 1000.0;
    }

    static void handle(MegaFightNet.Fx fx) {
        if (fx.kind() == MegaFightNet.FX_RUIN) {
            RuinBeamClient.handle(fx);
            return;
        }
        if (fx.kind() == MegaFightNet.FX_ACT) {
            BossActsClient.handle(fx);
            return;
        }
        if (fx.kind() == MegaFightNet.FX_STAND) {
            StandsClient.handle(fx);
            return;
        }
        HandFxClient.handle(fx);
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if ((fx.flags() & MegaFightNet.FX_ALONE) != 0) {
            stop(fx.user(), "dash", now());
            return;
        }
        Entity user = fx.user() >= 0 ? mc.level.getEntity(fx.user()) : null;
        Entity target = fx.target() >= 0 ? mc.level.getEntity(fx.target()) : null;
        int type = Math.floorMod(fx.moveType(), HIT_NAMES.length);
        Vec3 aim = new Vec3(fx.x(), fx.y(), fx.z());
        double t = now();
        switch (fx.kind()) {
            case MegaFightNet.FX_CHARGE, MegaFightNet.FX_STOP -> stop(fx.user(), "dash", t);
            case MegaFightNet.FX_SHOT -> shot(fx, user, type, t);
            case MegaFightNet.FX_HIT -> hit(fx, target, type, t);
            case MegaFightNet.FX_DASH -> {
                if (user == null) return;
                ZaFxData.Set set = ZaFxData.dash(type);
                if (set == null) return;
                stop(fx.user(), "dash", t);
                Vec3 to = fx.target() >= 0 && target != null ? target.position() : aim;
                start(set, onEntity(user, to, "origin", null, 1), t, t + fx.ticks() / 20.0, null, fx.user(), "dash");
            }
            case MegaFightNet.FX_SHOT_END -> {
                if ((fx.flags() & MegaFightNet.FX_AREA) == 0) {
                    for (Bit b : BITS) {
                        if (b.kind == BIT_BEAM && b.shot == fx.target()) clip(b, aim);
                    }
                }
            }
            default -> {
            }
        }
    }

    private static void shot(MegaFightNet.Fx fx, @Nullable Entity user, int type, double t) {
        Vec3 from = new Vec3(fx.x(), fx.y(), fx.z());
        Vec3 vel = new Vec3(fx.dx(), fx.dy(), fx.dz());
        double life = Math.max(1, fx.ticks()) / 20.0;
        double radius = fx.radius();
        int baseNum = fx.num() >= BOSS_NUM ? fx.num() - BOSS_NUM : fx.num();
        if (PROTECT_MOVES.contains(baseNum) && user != null) {
            BITS.removeIf(b -> b.kind == BIT_BUBBLE && b.owner == fx.user());
            double r = Math.max(BUBBLE_LEAST, user.getBbHeight() * BUBBLE_SIZE);
            bit(new Bit(BIT_BUBBLE, type, fx.user(), fx.target(), t, Math.max(PROTECT_SECONDS, life), seeds++, null, null, r, false));
        }
        if (vel.lengthSqr() <= 1.0E-6) return;
        if ((fx.flags() & MegaFightNet.FX_FULL) == 0) return;
        ZaMoves.Move scripted = ZaMoves.byNum(fx.num());
        if (scripted != null && (fx.flags() & MegaFightNet.FX_FULL) != 0
                && FxScripts.script(FxScripts.look(scripted.id(), fx.num()), fx.num()) != null)
            return;
        ZaMoves.Bullet bb = beamBullet(fx.num());
        if (bb == null && !STREAM_MOVES.contains(baseNum)) return;
        double reach = Math.max(vel.length() * fx.ticks(), bb != null && bb.height() >= BEAM_MIN_LENGTH ? bb.height() : 0);
        Vec3 end = from.add(vel.normalize().scale(Math.min(ZaFxBits.BEAM_MOST, reach)));
        if (BodyPoints.shift(user, from, vel) instanceof Vec3 off) {
            Entity target = HandFxClient.target(fx.user());
            double meets = target == null ? -1
                    : BodyPoints.meets(target.getX(), target.getZ(), radius + target.getBbWidth() / 2 + 1, from, vel);
            double far = end.distanceTo(from);
            Vec3 through = meets > 0 && meets * vel.length() < far ? from.add(vel.scale(meets)) : end;
            from = from.add(off);
            if (through != end) end = from.add(through.subtract(from).normalize().scale(far));
        }
        double width = Math.max(BEAM_THIN, Math.min(BEAM_THICK, radius * 2 * BEAM_WIDTH));
        Bit same = null;
        for (Bit b : BITS) {
            if (b.kind == BIT_BEAM && b.owner == fx.user() && t - b.start < BEAM_MERGE + b.life) same = b;
        }
        if (same != null) {
            same.life = Math.max(same.life, t - same.start + life);
        } else {
            bit(new Bit(BIT_BEAM, type, fx.user(), fx.target(), t, life, seeds++, new double[]{from.x, from.y, from.z},
                    new double[]{end.x, end.y, end.z}, width, false));
        }
    }

    private static final double SOFT_BURST = 0.12;

    private static void hit(MegaFightNet.Fx fx, @Nullable Entity victim, int type, double t) {
        Vec3 at = new Vec3(fx.x(), fx.y(), fx.z());
        double k = victim != null ? scaleOf(victim) : 1;
        boolean trainer = (fx.flags() & MegaFightNet.FX_TRAINER) != 0;
        boolean crit = (fx.flags() & MegaFightNet.FX_CRIT) != 0;
        boolean strong = (fx.flags() & MegaFightNet.FX_SUPER) != 0 || fx.radius() >= STRONG_POWER;
        double out = victim != null ? victim.getBbWidth() / 2 + BURST_OUT : BURST_OUT;
        boolean soft = fx.ticks() == MegaFightNet.HIT_SOFT;
        if (soft) {
            trainer = strong = crit = false;
            k = SOFT_BURST;
        }
        bit(new Bit(BIT_BURST, trainer ? 0 : type, fx.target(), -1, t, ZaFxBits.BURST_LIFE, seeds++, new double[]{at.x, at.y, at.z}, null,
                k * (trainer ? 0.8 : 1), strong || crit));
        BITS.getLast().to = new double[]{out, 0, 0};
    }

    private static void start(ZaFxData.Set set, ZaFxSim.Track track, double at, double stop, double @Nullable [] rot, int owner,
            String tag) {
        if (RUNS.size() >= MAX_RUNS) RUNS.removeFirst();
        RUNS.add(new Run(set, track, at, stop, seeds++, rot, owner, tag, 1f));
    }

    private static void stop(int owner, String tag, double t) {
        for (Run r : RUNS) {
            if (r.owner == owner && r.tag.equals(tag) && (r.stop < 0 || r.stop > t)) r.stop = Math.max(r.start, t);
        }
    }

    private static void clip(Bit b, Vec3 at) {
        double[] d = ZaFxSim.sub(b.to, b.from);
        double[] p = {at.x - b.from[0], at.y - b.from[1], at.z - b.from[2]};
        double full = ZaFxSim.len(d);
        if (full < 1e-6) return;
        double along = (p[0] * d[0] + p[1] * d[1] + p[2] * d[2]) / full;
        if (along > 0.5 && along < full) b.to = ZaFxSim.add(b.from, ZaFxSim.mul(d, along / full));
    }

    static double scaleOf(Entity e) {
        return Math.max(SCALE_MIN, Math.min(SCALE_MAX, e.getBbHeight() / ZA_HEIGHT));
    }

    private static double[][] basis(Vec3 fwd) {
        double fx = fwd.x;
        double fz = fwd.z;
        double n = Math.hypot(fx, fz);
        if (n < 1.0E-6) {
            fx = 0;
            fz = 1;
        } else {
            fx /= n;
            fz /= n;
        }
        return new double[][]{{fz, 0, -fx}, {0, 1, 0}, {fx, 0, fz}};
    }

    private static ZaFxSim.Track onEntity(Entity e, Vec3 toward, String node, float @Nullable [] off, float scale) {
        return onEntity(e, toward, node, off, scale, false);
    }

    private static ZaFxSim.Track onEntity(Entity e, Vec3 toward, String node, float @Nullable [] off, float scale, boolean away) {
        Vec3 dir = away ? e.position().subtract(toward) : toward.subtract(e.position());
        double[][] b = basis(dir);
        double k = scale < 0 ? -scale : scaleOf(e) * scale;
        return new ZaFxSim.Track() {
            @Override
            public ZaFxSim.Anchor at(double seconds) {
                double[] o = node(e, node, b[2], away);
                if (off != null) {
                    for (int i = 0; i < 3; i++) {
                        o[i] += k * (b[0][i] * off[0] + b[1][i] * off[1] + b[2][i] * off[2]);
                    }
                }
                return new ZaFxSim.Anchor(o, b[0], b[1], b[2], k);
            }

            @Override
            public boolean follows() {
                return true;
            }
        };
    }

    static double[] node(Entity e, String node, double[] fwd, boolean away) {
        Vec3 p = e.getPosition(partial);
        double h = e.getBbHeight();
        double half = e.getBbWidth() / 2;
        String n = node.toLowerCase();
        double up;
        double out = 0;
        if (n.equals("origin") || n.contains("foot")) {
            up = 0;
        } else if (n.contains("head")) {
            up = 0.85;
        } else if (n.contains("attack") || n.contains("front") || n.contains("mouth") || n.contains("hand")) {
            up = 0.55;
            out = away ? -half : half + 0.1;
        } else {
            up = 0.5;
        }
        return new double[]{p.x + fwd[0] * out, p.y + h * up, p.z + fwd[2] * out};
    }

    private static ZaFxSim.Track moving(Vec3 from, Vec3 vel, Vec3 fwd, double k, double life) {
        double[][] b = basis(fwd);
        return seconds -> {
            double s = Math.min(seconds, life) * 20;
            return new ZaFxSim.Anchor(new double[]{from.x + vel.x * s, from.y + vel.y * s, from.z + vel.z * s}, b[0], b[1], b[2], k);
        };
    }

    private record Quad(float[] p, float[] uv, int argb) {
    }

    private record Key(String tex, boolean add) {
    }

    static void submit(RenderLevelStageEvent ctx) {
        if (RUNS.isEmpty() && BITS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        double t = now();
        for (Iterator<Run> it = RUNS.iterator(); it.hasNext();) {
            if (t > it.next().end()) it.remove();
        }
        if (RUNS.isEmpty() && BITS.isEmpty()) return;
        partial = ctx.getPartialTick().getGameTimeDeltaPartialTick(false);
        Camera camera = ctx.getCamera();
        Vec3 cam = camera.getPosition();
        Vector3f look = new Vector3f(camera.getLookVector());
        Vector3f upv = new Vector3f(camera.getUpVector());
        Vector3f right = new Vector3f(look).cross(upv).normalize();
        ZaFxSim.Eye eye = new ZaFxSim.Eye(new double[]{cam.x, cam.y, cam.z}, new double[]{right.x(), right.y(), right.z()},
                new double[]{upv.x(), upv.y(), upv.z()});
        Map<Key, List<Quad>> groups = new HashMap<>();
        ZaFxSim.Out out = (tex, add, p, uv, argb) -> {
            float[] q = new float[12];
            for (int k = 0; k < 4; k++) {
                q[k * 3] = (float) (p[k * 3] - cam.x);
                q[k * 3 + 1] = (float) (p[k * 3 + 1] - cam.y);
                q[k * 3 + 2] = (float) (p[k * 3 + 2] - cam.z);
            }
            groups.computeIfAbsent(new Key(tex, add), x -> new ArrayList<>()).add(new Quad(q, uv, argb));
        };
        for (Run r : new ArrayList<>(RUNS)) {
            if (t < r.start) continue;
            try {
                ZaFxSim.play(r.set, r.track, t - r.start, r.stop < 0 ? -1 : r.stop - r.start, r.seed, r.rot, r.fade, eye, out);
            } catch (RuntimeException e) {
                RUNS.remove(r);
                RaidDenPlus.LOGGER.error("Mega fight: Z-A effect {} failed and was stopped", r.set.name(), e);
            }
        }
        for (Iterator<Bit> it = BITS.iterator(); it.hasNext();) {
            Bit b = it.next();
            double since = t - b.start;
            if (since > b.life + 1) {
                it.remove();
                continue;
            }
            try {
                switch (b.kind) {
                    case BIT_BURST -> {
                        double[] at = b.from;
                        double[] toEye = ZaFxSim.norm(ZaFxSim.sub(eye.pos(), at));
                        double reach = Math.min(b.to[0], 0.3 * ZaFxSim.len(ZaFxSim.sub(eye.pos(), at)));
                        ZaFxBits.burst(ZaFxSim.add(at, ZaFxSim.mul(toEye, reach)), b.type, b.size, b.big, since, b.seed, eye, out);
                    }
                    case BIT_BEAM -> ZaFxBits.beam(b.from, b.to, b.type, b.size, since, b.life, b.seed, eye, out);
                    case BIT_BUBBLE -> {
                        Entity e = mc.level.getEntity(b.owner);
                        if (e == null) {
                            it.remove();
                            continue;
                        }
                        Vec3 p = e.getPosition(partial);
                        ZaFxBits.bubble(new double[]{p.x, p.y + e.getBbHeight() / 2, p.z}, b.size, since, b.life, eye, out);
                    }
                    default -> {
                    }
                }
            } catch (RuntimeException e) {
                it.remove();
                RaidDenPlus.LOGGER.error("Mega fight: an effect piece failed and was stopped", e);
            }
        }
        for (Map.Entry<Key, List<Quad>> g : groups.entrySet()) {
            Key key = g.getKey();
            List<Quad> quads = g.getValue();
            RenderType type = RaidRender.texColor("za_fx_" + (key.add ? "a_" : "b_") + key.tex,
                    RaidDenPlus.id("textures/za_fx/" + key.tex + ".png"),
                    key.add ? RaidRender.Blend.LIGHTNING : RaidRender.Blend.TRANSLUCENT, false);
            RaidRender.submit(key.add ? ORDER_ADD : ORDER_BLEND, type, vc -> {
                for (Quad q : quads) {
                    for (int k = 0; k < 4; k++) {
                        vc.addVertex(q.p[k * 3], q.p[k * 3 + 1], q.p[k * 3 + 2]).setUv(q.uv[k * 2], q.uv[k * 2 + 1]).setColor(q.argb);
                    }
                }
            });
        }
    }
}
