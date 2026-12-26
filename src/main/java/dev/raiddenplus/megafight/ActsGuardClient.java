package dev.raiddenplus.megafight;

import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.RaidRender;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Client side of the acts that are shields and walls. */
final class ActsGuardClient {
    private static final int ORDER_SOLID = 32;
    private static final int ORDER_GROUND = 33;
    private static final int ORDER_BLEND = 34;
    private static final int ORDER_ADD = 35;
    private static final List<Shown> ALL = new ArrayList<>();
    static float partial;

    private ActsGuardClient() {
    }

    static void add() {
        view("aurasphere", new Counter());
        view("protect", new Protect());
        view("earthquake", new Quake());
        view("rocktomb", new Tomb());
        view("leechseed", new Seeds());
        view("overheat", new Fire());
        view("icywind", new Wind());
        RaidRender.collect(false, ActsGuardClient::submit);
    }

    static void view(String move, Shown view) {
        ALL.add(view);
        BossActsClient.add(move, view);
    }

    abstract static class Shown implements BossActsClient.View {
        int step;
        int user = -1;
        double since, lasts;
        Vec3 at = Vec3.ZERO;
        Vec3 way = Vec3.ZERO;

        @Override
        public final void handle(MegaFightNet.Fx fx) {
            user = fx.user();
            said(fx, fx.target(), new Vec3(fx.x(), fx.y(), fx.z()), new Vec3(fx.dx(), fx.dy(), fx.dz()), HandFxClient.now());
        }

        abstract void said(MegaFightNet.Fx fx, int step, Vec3 at, Vec3 way, double t);

        final boolean goes(int next, MegaFightNet.Fx fx, Vec3 at, Vec3 way, double t) {
            this.at = at;
            this.way = way;
            if (step == next) return false;
            step = next;
            since = t;
            lasts = Math.max(1, fx.ticks()) / 20.0;
            return true;
        }

        final double k(double t) {
            return Mth.clamp((t - since) / lasts, 0, 1);
        }

        abstract void draw(GuardPen p, double t);

        @Override
        public void clear() {
            step = GuardAct.OFF;
        }
    }

    static final class Eased {
        private final double over;
        private double from, to, at;

        Eased(double over) {
            this.over = over;
        }

        void set(double v, double t, boolean fresh) {
            from = fresh ? v : get(t);
            to = v;
            at = t;
        }

        double get(double t) {
            return Mth.lerp(Mth.clamp((t - at) / over, 0, 1), from, to);
        }
    }

    static @Nullable Entity entity(int id) {
        Minecraft mc = Minecraft.getInstance();
        return id < 0 || mc.level == null ? null : mc.level.getEntity(id);
    }

    private static final class Counter extends Shown {
        private final Eased wide = new Eased(0.25);
        private final Eased full = new Eased(0.25);
        private double had, hitAt;

        @Override
        void said(MegaFightNet.Fx fx, int next, Vec3 at, Vec3 way, double t) {
            boolean fresh = goes(next, fx, at, way, t);
            if (next == GuardAct.OFF) return;
            boolean first = fresh && next == CounterAct.TAKES;
            if (first) {
                hitAt = 0;
            } else if (fx.grow() > had + 1.0E-4) {
                hitAt = t;
            }
            had = fx.grow();
            wide.set(fx.radius(), t, first);
            full.set(fx.grow(), t, first);
        }

        @Override
        void draw(GuardPen p, double t) {
            Entity e = entity(user);
            double w = e == null ? 1.5 : e.getBbWidth();
            double h = Math.max(MegaFight.BOSS_TALL * MegaFight.METRE, e == null ? 0 : e.getBbHeight());
            double r = wide.get(t);
            double f = full.get(t);
            switch (step) {
                case CounterAct.TAKES -> GuardFx.taking(p, at.x, at.y, at.z, w, h, r, f, t - hitAt, t, t - since);
                case CounterAct.SET -> GuardFx.set(p, at.x, at.y, at.z, w, h, r, f, k(t), t);
                case CounterAct.BLAST -> GuardFx.blast(p, at.x, at.y, at.z, r, f, t - since, t);
                default -> {
                }
            }
        }
    }

    private static final class Protect extends Shown {
        private record Back(int kind, Vec3 at, Vec3 way, double radius, int type, double since, double lasts, int id) {
        }

        private final List<Back> backs = new ArrayList<>();
        private boolean physical, changes, broken;
        private double wide;
        private double done;
        private double floor;
        private double colourAt;
        private double colourFor;
        private double goneAt = -1;
        private Vec3 gone = Vec3.ZERO;

        @Override
        void said(MegaFightNet.Fx fx, int next, Vec3 at, Vec3 way, double t) {
            switch (next) {
                case ProtectAct.GLINT -> backs.add(new Back(next, at, way, fx.radius(), (int) fx.grow(), t, fx.ticks() / 20.0, -1));
                case ProtectAct.BALL, ProtectAct.WAVE ->
                    backs.add(new Back(next, at, way, fx.radius(), fx.flags(), t, fx.ticks() / 20.0, (int) fx.grow()));
                case ProtectAct.SPENT -> backs.removeIf(b -> b.id == (int) fx.grow());
                case GuardAct.OFF -> {
                    if (step == ProtectAct.SHIELD || step == ProtectAct.PLACE) ends(step == ProtectAct.SHIELD, t);
                    if (step == ProtectAct.SHIELD) backs.clear();
                    step = next;
                }
                case ProtectAct.FADE -> {
                    ends(false, t);
                    step = next;
                }
                default -> {
                    boolean fresh = goes(next, fx, at, way, t);
                    boolean is = (fx.flags() & 1) != 0;
                    if (fresh && next == ProtectAct.PLACE) {
                        goneAt = -1;
                        backs.clear();
                    }
                    if (fresh || is != physical) colourAt = t;
                    physical = is;
                    changes = (fx.flags() & 2) != 0;
                    colourFor = t + fx.ticks() / 20.0;
                    wide = fx.radius();
                    done = fx.grow();
                    Entity e = entity(user);
                    floor = e == null ? at.y - 1.5 : e.getY();
                }
            }
        }

        private void ends(boolean broke, double t) {
            broken = broke;
            gone = at;
            goneAt = t;
        }

        @Override
        void draw(GuardPen p, double t) {
            if (goneAt >= 0) GuardFx.shatter(p, gone.x, gone.y, gone.z, floor, wide, physical, broken, t - goneAt);
            if (step == ProtectAct.PLACE || step == ProtectAct.SHIELD) {
                double left = colourFor - t;
                double down = 0.6;
                double age = t - since;
                double up = step == ProtectAct.SHIELD ? 1 : Mth.clamp((age - 0.9) / down, 0, 1);
                double changing = step == ProtectAct.SHIELD && changes && left < ProtectAct.FLICKERS / 20.0 ? Math.max(0, left) : -1;
                double[] f = {way.x, way.z};
                double n = Math.max(1.0E-6, Math.hypot(f[0], f[1]));
                if (step == ProtectAct.PLACE) {
                    GuardFx.gemDown(p, at.x + f[0] / n * wide * 0.45, floor, at.z + f[1] / n * wide * 0.45, GuardFx.gem(physical, true),
                            age - 0.9);
                }
                if (up > 0) {
                    GuardFx.shield(p, at.x, at.y, at.z, floor, wide, f[0] / n, f[1] / n, physical, up, done, changing,
                            step == ProtectAct.SHIELD ? t - colourAt : 1, t);
                }
            }
            backs.removeIf(b -> t - b.since > b.lasts);
            for (Back b : backs) {
                double age = t - b.since;
                Vec3 v = b.way.scale(20);
                Vec3 now = b.at.add(v.scale(age));
                switch (b.kind) {
                    case ProtectAct.GLINT -> GuardFx.glint(p, b.at.x, b.at.y, b.at.z, b.type, age / b.lasts);
                    case ProtectAct.BALL -> GuardFx.sentBack(p, now.x, now.y, now.z, v.x, v.y, v.z, b.radius, b.type, t);
                    default -> GuardFx.wave(p, b.at.x, b.at.y, b.at.z, b.way.x, b.way.z, b.radius + age * 20 * ProtectAct.WAVE_SPEED,
                            b.lasts - age, b.type, t);
                }
            }
        }

        @Override
        public void clear() {
            super.clear();
            backs.clear();
            goneAt = -1;
        }
    }

    private static final class Quake extends Shown {
        private double wide;

        @Override
        void said(MegaFightNet.Fx fx, int next, Vec3 at, Vec3 way, double t) {
            if (next == GuardAct.OFF && step == QuakeAct.QUAKE) return;
            if (step == QuakeAct.WARN && next == QuakeAct.WARN) step = GuardAct.OFF;
            goes(next, fx, at, way, t);
            wide = fx.radius();
            if (next != QuakeAct.QUAKE) return;
            for (int i = 0; i < 5; i++) {
                double turn = Math.toRadians(-64 + 32 * i);
                double out = wide * (i % 2 == 0 ? 0.68 : 0.42);
                double c = Math.cos(turn) * out;
                double s = Math.sin(turn) * out;
                AreaFx.play("earthquake", fx.num(), user, at.add(way.x * c - way.z * s, 0.05, way.z * c + way.x * s), wide * 0.3, 0.45, 0);
            }
        }

        @Override
        void draw(GuardPen p, double t) {
            if (step == QuakeAct.WARN) {
                GuardFx.half(p, at.x, at.y, at.z, way.x, way.z, wide, k(t), t);
            } else if (step == QuakeAct.QUAKE) {
                GuardFx.quake(p, at.x, at.y, at.z, way.x, way.z, wide, t - since, t);
            }
        }
    }

    private static final class Tomb extends Shown {
        private double downAt = -1;
        private double goneAt = -1;
        private boolean stand;

        @Override
        void said(MegaFightNet.Fx fx, int next, Vec3 at, Vec3 way, double t) {
            if (next == GuardAct.OFF) {
                if (stand) goneAt = t;
                stand = false;
                step = next;
                return;
            }
            if (next == TombAct.WARN) {
                downAt = goneAt = -1;
            } else if (step == TombAct.WARN) {
                downAt = t;
            }
            stand = next != TombAct.WARN;
            goes(next, fx, at, way, t);
        }

        @Override
        void draw(GuardPen p, double t) {
            if (step == TombAct.WARN) {
                GuardFx.tomb(p, at.x, at.y, at.z, k(t), t);
                GuardFx.tombRocks(p, at.x, at.y, at.z, 1 - (lasts - (t - since)) * 20 / TombAct.FALLS);
            } else if (stand) {
                GuardFx.tombRocks(p, at.x, at.y, at.z, 1);
            }
            if (step == TombAct.SHUT) GuardFx.stormGem(p, at.x + 2.5 * way.x, at.y, at.z + 2.5 * way.z, k(t), t);
            if (downAt >= 0) GuardFx.tombDown(p, at.x, at.y, at.z, TombAct.OUT, t - downAt);
            if (goneAt >= 0) GuardFx.tombGone(p, at.x, at.y, at.z, t - goneAt);
        }

        @Override
        public void clear() {
            super.clear();
            downAt = goneAt = -1;
            stand = false;
        }
    }

    private static final class Seeds extends Shown {
        private record Patch(int step, Vec3 at, Vec3 from, double since, double lasts) {
        }

        private final Map<Integer, Patch> patches = new HashMap<>();
        private final Map<Integer, Double> feeding = new HashMap<>();
        private double wide;

        @Override
        void said(MegaFightNet.Fx fx, int next, Vec3 at, Vec3 way, double t) {
            step = next;
            if (next == GuardAct.OFF) {
                patches.clear();
                feeding.clear();
            } else if (next == SeedAct.FEEDS) {
                feeding.put((int) fx.grow(), t);
            } else {
                wide = fx.radius();
                patches.put(fx.flags(), new Patch(next, at, way, t, fx.ticks() / 20.0));
            }
        }

        @Override
        void draw(GuardPen p, double t) {
            feeding.values().removeIf(when -> t - when > 0.9);
            Entity to = entity(user);
            for (Map.Entry<Integer, Patch> each : patches.entrySet()) {
                Patch q = each.getValue();
                double age = t - q.since;
                double k = Mth.clamp(age / q.lasts, 0, 1);
                if (q.step == SeedAct.THROW) {
                    GuardFx.seed(p, q.from.x, q.from.y, q.from.z, q.at.x, q.at.y, q.at.z, wide, k, t);
                } else {
                    GuardFx.vines(p, q.at.x, q.at.y, q.at.z, wide, q.step == SeedAct.GROW ? Mth.clamp(age / 0.7, 0, 1) : 1,
                            q.step == SeedAct.WITHER ? k : 0, fed(q.at), each.getKey(), t);
                }
            }
            if (to == null) return;
            Vec3 heart = to.getPosition(partial).add(0, to.getBbHeight() * 0.55, 0);
            feeding.forEach((id, when) -> {
                Entity e = entity(id);
                if (e == null) return;
                Vec3 from = e.getPosition(partial).add(0, e.getBbHeight() * 0.5, 0);
                GuardFx.feeds(p, from.x, from.y, from.z, heart.x, heart.y, heart.z, t - when < 0.6 ? 1 : 0.5, t);
            });
        }

        private boolean fed(Vec3 at) {
            for (int id : feeding.keySet()) {
                Entity e = entity(id);
                if (e != null && GuardShape.seeded(Math.hypot(e.getX() - at.x, e.getZ() - at.z), e.getBbWidth() / 2)) return true;
            }
            return false;
        }

        @Override
        public void clear() {
            super.clear();
            patches.clear();
            feeding.clear();
        }
    }

    private static final class Fire extends Shown {
        private final Eased wide = new Eased(0.12);
        private final Eased x = new Eased(0.12);
        private final Eased z = new Eased(0.12);

        @Override
        void said(MegaFightNet.Fx fx, int next, Vec3 at, Vec3 way, double t) {
            if (next == GuardAct.OFF && step == FireAct.FLARE) return;
            boolean first = step < FireAct.BURN || step >= FireAct.FLARE;
            if (next == FireAct.BURN && step != FireAct.BURN) first = true;
            boolean was = step == FireAct.BURN || step == FireAct.FLARES;
            goes(next, fx, at, way, t);
            if (next == GuardAct.OFF) {
                if (was) {
                    step = FireAct.OUT;
                    since = t;
                    this.at = new Vec3(x.to, at.y, z.to);
                }
                return;
            }
            wide.set(fx.radius(), t, first);
            x.set(at.x, t, first);
            z.set(at.z, t, first);
        }

        @Override
        void draw(GuardPen p, double t) {
            double r = wide.get(t);
            double cx = x.get(t);
            double cz = z.get(t);
            switch (step) {
                case FireAct.BURN -> GuardFx.fire(p, cx, at.y, cz, r, -1, t);
                case FireAct.FLARES -> GuardFx.fire(p, cx, at.y, cz, r, k(t), t);
                case FireAct.FLARE -> GuardFx.flare(p, cx, at.y, cz, r, t - since, t);
                case FireAct.OUT -> {
                    double left = 1 - (t - since) / 0.6;
                    if (left > 0) GuardFx.fire(p, cx, at.y, cz, Math.max(0.6, r * left), -1, t);
                }
                default -> {
                }
            }
        }
    }

    private static final class Wind extends Shown {
        private record Chill(double since, double until) {
        }

        private final Map<Integer, Chill> chilled = new HashMap<>();
        private double wide, front;

        @Override
        void said(MegaFightNet.Fx fx, int next, Vec3 at, Vec3 way, double t) {
            if (next == WindAct.FROST) {
                chilled.put((int) fx.grow(), new Chill(t, t + fx.ticks() / 20.0));
                return;
            }
            if (next == GuardAct.OFF) {
                step = next;
                chilled.replaceAll((id, c) -> new Chill(c.since, Math.min(c.until, t + 0.4)));
                return;
            }
            goes(next, fx, at, way, t);
            wide = fx.radius();
            if (next == WindAct.BLOWS) front = fx.grow() * 20;
        }

        @Override
        void draw(GuardPen p, double t) {
            Entity e = entity(user);
            if (step == WindAct.BREATHES && e != null) {
                Vec3 mouth = BodyPoints.muzzle(e);
                if (mouth == null) {
                    mouth = e.getPosition(partial).add(way.scale(e.getBbWidth() / 2)).add(0, e.getBbHeight() * 0.8, 0);
                }
                GuardFx.breath(p, mouth.x, mouth.y, mouth.z, k(t), t);
            } else if (step == WindAct.BLOWS || step == WindAct.DROPS) {
                Minecraft mc = Minecraft.getInstance();
                MegaFightNet.State s = MegaFightClient.state();
                double left = step == WindAct.BLOWS ? 1 : 1 - k(t);
                double reach = step == WindAct.BLOWS ? 1 + (t - since) * front : 1.0E9;
                if (left > 0 && mc.level != null) {
                    GuardFx.wind(p, s.wallX(), at.y, s.wallZ(), wide, at.x, at.z, reach, way.x, way.z, left, t);
                }
            }
            chilled.values().removeIf(c -> t > c.until);
            chilled.forEach((id, c) -> {
                Entity who = entity(id);
                if (who == null || who.isSpectator()) return;
                Vec3 at = who.getPosition(partial);
                GuardFx.frost(p, at.x, at.y, at.z, (t - c.since) / 0.4, Mth.clamp((c.until - t) / 0.8, 0, 1), id, t);
            });
        }

        @Override
        public void clear() {
            super.clear();
            chilled.clear();
        }
    }

    static final class Quads {
        float[] at = new float[20 * 256];
        int[] argb = new int[256];
        long[] key = new long[256];
        int n;

        void add(double[] p, float[] uv, int colour, Vec3 cam) {
            if (n == argb.length) {
                at = Arrays.copyOf(at, at.length * 2);
                argb = Arrays.copyOf(argb, n * 2);
                key = Arrays.copyOf(key, n * 2);
            }
            int o = n * 20;
            float mx = 0;
            float my = 0;
            float mz = 0;
            for (int k = 0; k < 12; k += 3) {
                mx += at[o + k] = (float) (p[k] - cam.x);
                my += at[o + k + 1] = (float) (p[k + 1] - cam.y);
                mz += at[o + k + 2] = (float) (p[k + 2] - cam.z);
            }
            System.arraycopy(uv, 0, at, o + 12, 8);
            argb[n] = colour;
            key[n] = (long) (Integer.MAX_VALUE - Float.floatToIntBits(mx * mx + my * my + mz * mz)) << 32 | n;
            n++;
        }

        void submit(RenderType type, int order, boolean sorted) {
            if (n == 0) return;
            if (sorted) Arrays.sort(key, 0, n);
            RaidRender.submit(order, type, out -> {
                for (int i = 0; i < n; i++) {
                    int q = sorted ? (int) key[i] : i;
                    int o = q * 20;
                    for (int k = 0; k < 4; k++) {
                        out.addVertex(at[o + k * 3], at[o + k * 3 + 1], at[o + k * 3 + 2])
                                .setUv(at[o + 12 + k * 2], at[o + 13 + k * 2])
                                .setColor(argb[q]);
                    }
                }
            });
        }
    }

    private static final Map<String, Quads[]> SHEETS = new LinkedHashMap<>();
    private static final String WHITE = "ruin_core";
    private static final float WHITE_AT = 0.5f / 64;
    private static final float[] PLAIN = {WHITE_AT, WHITE_AT, WHITE_AT, WHITE_AT, WHITE_AT, WHITE_AT, WHITE_AT, WHITE_AT};

    private static void submit(RenderLevelStageEvent ctx) {
        if (!MegaFightClient.active()) return;
        for (Quads[] q : SHEETS.values()) {
            q[0].n = q[1].n = q[2].n = 0;
        }
        partial = ctx.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 cam = ctx.getCamera().getPosition();
        Vector3f u = new Vector3f(ctx.getCamera().getUpVector());
        Vector3f l = new Vector3f(ctx.getCamera().getLookVector()).cross(u).normalize();
        GuardPen pen = new GuardPen(new GuardPen.Out() {
            @Override
            public void quad(String sheet, double[] p, float[] uv, int argb, boolean add) {
                quads(sheet)[add ? 1 : 0].add(p, sheet.isEmpty() || sheet.equals(GuardPen.GROUND) ? PLAIN : uv, argb, cam);
            }

            @Override
            public void solid(String sheet, double[] p, float[] uv, int argb) {
                quads(sheet)[2].add(p, uv, argb, cam);
            }
        }, new double[]{cam.x, cam.y, cam.z}, new double[]{l.x, l.y, l.z}, new double[]{u.x, u.y, u.z});
        pen.hidden = BossActsClient.hidden();
        double t = HandFxClient.now();
        for (Shown s : ALL) {
            try {
                s.draw(pen, t);
            } catch (RuntimeException e) {
                s.clear();
                RaidDenPlus.LOGGER.error("Mega fight: drawing {} failed and was stopped", s.getClass().getSimpleName(), e);
            }
        }
        SHEETS.forEach((sheet, q) -> {
            boolean ground = sheet.equals(GuardPen.GROUND);
            q[2].submit(type(sheet, false, true), ORDER_SOLID, false);
            q[0].submit(type(sheet, false, false), ground ? ORDER_GROUND : ORDER_BLEND, !ground);
            q[1].submit(type(sheet, true, false), ORDER_ADD, false);
        });
    }

    private static Quads[] quads(String sheet) {
        return SHEETS.computeIfAbsent(sheet, k -> new Quads[]{new Quads(), new Quads(), new Quads()});
    }

    private static RenderType type(String sheet, boolean add, boolean solid) {
        String name = sheet.isEmpty() || sheet.equals(GuardPen.GROUND) ? WHITE : sheet;
        boolean whole = name.indexOf(':') > 0;
        return RaidRender.texColor("mega_" + name.replaceAll("[:/.]", "_") + (add ? "_add" : solid ? "_solid" : "_blend"),
                whole ? ResourceLocation.parse(name) : RaidDenPlus.id("textures/mega_fx/" + name + ".png"),
                add ? RaidRender.Blend.LIGHTNING : RaidRender.Blend.TRANSLUCENT, solid);
    }
}
