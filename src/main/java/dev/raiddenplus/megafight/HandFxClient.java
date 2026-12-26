package dev.raiddenplus.megafight;

import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.bodyacts.Cudgel;
import dev.raiddenplus.compat.RaidRender;
import dev.raiddenplus.maxmove.MaxMoveFx;
import dev.raiddenplus.maxmove.MaxMoveFx.Body;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/** Plays the hand-made and scripted move effects on the client. */
final class HandFxClient {
    private static final double STAGE_LONGEST = 40;
    static final int ORDER_BLEND = 34;
    static final int ORDER_ADD = 35;
    static final int MAX_USES = 48;
    static final double AREA_RADIUS = MegaFight.AREA_RADIUS;
    static final double BIG_GROW = MegaFight.BIG_SPREAD_TICKS / 20.0;

    private static final double LUNGE_EARLY = 0.3;

    private static final HandFx.Effect READY = new HandFx.Effect() {
        @Override
        void draw(HandFx.Use u, double t, MaxMoveFx.Painter p) {
            HandFx.ready(u, t, p);
        }
    };

    private static final HandFx.Effect NOTHING = new HandFx.Effect() {
        @Override
        void draw(HandFx.Use u, double t, MaxMoveFx.Painter p) {
        }
    };

    private record Live(HandFx.Use use, int user, int target, FxClock clock) {
        double at(double now) {
            return clock.at(now);
        }
    }

    private static final Map<Integer, Double> PACES = new HashMap<>();

    private static FxClock clock(int user, double start, double charge) {
        Double real = PACES.remove(user);
        return real == null ? new FxClock(start) : new FxClock(start, real, charge);
    }

    static boolean awaits(int user) {
        return PACES.containsKey(user);
    }

    static boolean paced(int user) {
        return awaits(user) || winds(user) > 0 && clock(user).paced();
    }

    static FxClock clock(int user) {
        Live live = LATEST.get(user);
        return live == null ? new FxClock(now()) : live.clock;
    }

    static void staged(BattleStage stage, HandFx.Effect effect, Entity user, @Nullable Entity target) {
        HandFx.Use u = grounded(stage.use(effect, seeds++ * 7919L));
        Live old = LATEST.get(user.getId());
        if (old != null && old.use.release < 0) LIVE.remove(old);
        Live live = new Live(u, user.getId(), target == null || target == user ? -1 : target.getId(),
                clock(user.getId(), now() - stage.lead, u.charge));
        if (LIVE.size() >= MAX_USES) LIVE.removeFirst();
        LIVE.add(live);
        LATEST.put(user.getId(), live);
        FxShots.used(stage.move.id(), stage.move.num(), false);
    }

    private static HandFx.Use grounded(HandFx.Use u) {
        u.shots.replaceAll(s -> {
            boolean down = s.vel[1] < 0 && Math.abs(s.vel[0]) + Math.abs(s.vel[2]) < 1e-3;
            return s.grounded(floor(down ? new double[]{s.from[0], s.from[1] + s.vel[1] * s.life + 1, s.from[2]} : s.from,
                    s.flies() && !down ? 6 : 32));
        });
        return u;
    }

    static void again(HandFx.Use u, BattleStage stage) {
        HandFx.Use now = grounded(stage.use(u.fx, u.seed));
        u.spot = now.spot;
        u.radius = now.radius;
        u.shots.clear();
        u.shots.addAll(now.shots);
        if (u.hits.isEmpty()) return;
        u.hits.clear();
        u.hits.addAll(now.hits);
    }

    static void part(int user, int part, double gathers, double lead, boolean apart) {
        Live live = LATEST.get(user);
        if (live == null) return;
        HandFx.Use u = live.use;
        u.part = part;
        u.lead = lead;
        u.apart = apart;
        if (gathers > 0) u.settles(gathers);
        if (lead <= 0) return;
        u.charge += lead;
        Live earlier = new Live(u, live.user, live.target, new FxClock(live.clock.start() - lead));
        LIVE.replaceAll(l -> l == live ? earlier : l);
        LATEST.put(user, earlier);
    }

    static void settle(int user) {
        Live live = LATEST.get(user);
        if (live != null && live.use.settles) live.use.dropped = Math.min(live.use.dropped, live.at(now()));
    }

    interface Extra {
        boolean on();

        void draw(double now, MaxMoveFx.Painter p);
    }

    static final List<Extra> EXTRAS = new ArrayList<>();

    private static boolean extras() {
        for (Extra e : EXTRAS) {
            if (e.on()) return true;
        }
        return false;
    }

    private static final List<Live> LIVE = new ArrayList<>();
    private static final Map<Integer, Live> LATEST = new HashMap<>();
    private static int boss = -1;
    private static int partner = -1;
    private static double stunAt = -1;
    private static double stunEnd = -1;
    private static HandFx.Use stars;
    private static final double STUN_FADE = 0.4;
    private static long seeds = 1;
    private static float partial;

    private HandFxClient() {
    }

    static void register() {
        RaidRender.init();
        RaidRender.collect(false, HandFxClient::submit);
        LastingFx.register();
    }

    static void clear() {
        LIVE.clear();
        LATEST.clear();
        PACES.clear();
        LastingFx.clear();
        boss = partner = -1;
        stunAt = stunEnd = -1;
        FxModels.clear();
    }

    static double now() {
        return MegaFightClock.millis() / 1000.0;
    }

    static HandFx.@Nullable Use latest(int user) {
        Live live = LATEST.get(user);
        return live == null ? null : live.use;
    }

    static boolean acts(int user) {
        Live live = LATEST.get(user);
        if (live == null || live.use.dropped >= 0) return false;
        HandFx.Use u = live.use;
        double t = live.at(now());
        return u.release < 0 ? t < u.charge + 3
                : t < u.release + Math.max(0.6, u.loop) || !u.shots.isEmpty() && t < u.shots.getLast().at + 0.6;
    }

    static double winds(int user) {
        Live live = LATEST.get(user);
        return live == null || live.use.release >= 0 || live.use.dropped >= 0 ? 0
                : Math.max(0, live.clock.when(live.use.charge) - (now() - live.clock.start()));
    }

    static void handle(MegaFightNet.Fx fx) {
        double now = now();
        Live live = LATEST.get(fx.user());
        HandFx.Use u = live == null ? null : live.use;
        double t = live == null ? 0 : live.at(now);
        switch (fx.kind()) {
            case MegaFightNet.FX_PACE -> PACES.put(fx.user(), Math.max(1, fx.ticks()) / 20.0);
            case MegaFightNet.FX_LAST -> LastingFx.handle(fx, u, t);
            case MegaFightNet.FX_CHARGE -> start(fx, now);
            case MegaFightNet.FX_RELEASE -> {
                if (u == null) return;
                u.release = t;
                u.loop = fx.ticks() / 20.0;
            }
            case MegaFightNet.FX_SHOT -> {
                if (u == null) return;
                if (u.release < 0) u.release = t;
                double[] from = {fx.x(), fx.y(), fx.z()};
                double[] vel = {fx.dx() * 20, fx.dy() * 20, fx.dz() * 20};
                boolean flies = Math.abs(vel[0]) + Math.abs(vel[1]) + Math.abs(vel[2]) > 1e-3;
                boolean area = (fx.flags() & MegaFightNet.FX_AREA) != 0 || (!flies && fx.radius() >= AREA_RADIUS) || u.big;
                double life = Math.max(1, fx.ticks()) / 20.0;
                boolean drops = vel[1] < 0 && Math.abs(vel[0]) + Math.abs(vel[2]) < 1e-3;
                double ground = floor(drops ? new double[]{from[0], from[1] + vel[1] * life + 1, from[2]} : from, flies ? 6 : 32);
                if (flies && !drops && vel[1] * life < -2.5) ground = under(from, vel, life);
                HandFx.Shot made = new HandFx.Shot(fx.target(), t, from, vel, fx.radius(), life, u.big ? BIG_GROW : fx.grow(), ground,
                        area);
                made.ray = (fx.flags() & MegaFightNet.FX_RAY) != 0;
                if (flies && u.shoots) {
                    leaves(u, Minecraft.getInstance().level == null ? null : Minecraft.getInstance().level.getEntity(fx.user()), made);
                }
                u.shots.add(made);
                if (u.fx == READY && !flies && kept(u)) {
                    AreaFx.play(u.move, u.boss ? u.num : 0, fx.user(), new Vec3(from[0], ground + 0.03, from[2]), fx.radius(), life,
                            fx.grow());
                }
            }
            case MegaFightNet.FX_SHOT_END -> {
                for (Live l : LIVE) {
                    for (HandFx.Shot s : l.use.shots) {
                        if (s.id == fx.target() && s.spent < 0) s.spent = l.at(now);
                    }
                }
            }
            case MegaFightNet.FX_HIT -> {
                if (u != null && fx.ticks() != MegaFightNet.HIT_SOFT) u.hits.add(new double[]{t, fx.x(), fx.y(), fx.z()});
                if (u != null && u.boss && u.fx == READY && (fx.flags() & MegaFightNet.FX_TRAINER) != 0) {
                    for (String effect : STRIKES.getOrDefault(u.move, List.of())) {
                        AreaFx.cobblemon(effect, new Vec3(fx.x(), fx.y(), fx.z()));
                    }
                }
            }
            case MegaFightNet.FX_DASH -> {
                if (u == null || u.release >= 0 || t < u.charge - LUNGE_EARLY) return;
                u.dashAt = t;
                u.dashFor = fx.ticks() / 20.0;
                u.dashFrom = u.user == null ? null : u.user.feet();
                u.dashTo = new double[]{fx.x(), fx.y(), fx.z()};
                if (u.boss) UserMoves.lunges(fx.user(), u, t + u.dashFor);
                if (u.boss && u.fx == READY) AreaFx.later(fx.user(), u.dashFor);
            }
            case MegaFightNet.FX_STOP -> {
                if (u != null && u.fight && u.dropped < 0 && t < u.release + 0.2) {
                    u.dropped = t;
                    u.release = u.dashAt = -1;
                    u.shots.clear();
                    u.hits.clear();
                    UserMoves.back(fx.user());
                    return;
                }
                if (u != null && u.release < 0) {
                    u.dropped = t;
                    AreaFx.stop(fx.user());
                    UserMoves.stopped(fx.user());
                }
            }
            case MegaFightNet.FX_TURN -> {
                if (u != null) {
                    u.turns.add(new double[]{t, Math.max(1, fx.ticks()) / 20.0, Math.toRadians(fx.dx()), fx.x(), fx.z()});
                }
            }
            case MegaFightNet.FX_LEG -> {
                if (u != null) {
                    for (HandFx.Shot s : u.shots) {
                        if (s.id == fx.target() && s.ray) s.legs.add(new double[]{fx.dx(), fx.dy(), fx.x(), fx.y(), fx.z()});
                    }
                }
            }
            case MegaFightNet.FX_GUST -> MegaFightClient.gust(fx);
            case MegaFightNet.FX_MEGA -> {
                if (fx.ticks() == MegaFightTags.OLD_MEGA_REVEAL_TICKS) {
                    OldMegaEvolveFx.play(fx.user());
                } else {
                    MegaEvolveFx.play(fx.user());
                }
            }
            default -> {
            }
        }
    }

    private static void leaves(HandFx.Use u, @Nullable Entity user, HandFx.Shot made) {
        double[] from = made.from;
        double[] vel = made.vel;
        double life = made.life;
        Vec3 start = new Vec3(from[0], from[1], from[2]);
        Vec3 off = BodyPoints.shift(user, u.from, start, new Vec3(vel[0], vel[1], vel[2]));
        double pace = Math.sqrt(vel[0] * vel[0] + vel[1] * vel[1] + vel[2] * vel[2]);
        double meets = u.target == null ? -1
                : BodyPoints.meets(u.target.x(), u.target.z(), made.radius + u.target.half() + 1, start, new Vec3(vel[0], vel[1], vel[2]));
        made.over = u.beam && !made.ray && meets > 0 && meets < life ? Math.max(0.1, meets)
                : u.beam || made.ray || u.target == null ? life
                        : Math.min(life, Math.max(0.1, Math.hypot(u.target.x() - from[0], u.target.z() - from[2]) / pace));
        if (off != null) made.starts(off.x, off.y, off.z);
    }

    private static void start(MegaFightNet.Fx fx, double now) {
        ZaMoves.Move m = fx.num() > 0 ? ZaMoves.byNum(fx.num()) : null;
        boolean full = (fx.flags() & MegaFightNet.FX_FULL) != 0 && m != null;
        boolean big = (fx.flags() & MegaFightNet.FX_BIG) != 0;
        boolean isBoss = fx.num() >= HandFx.BOSS_NUM || fx.user() == boss;
        boolean area = m != null && FxClass.area(m);
        String id = m == null ? "" : m.id();
        HandFx.Effect effect = (fx.flags() & MegaFightNet.FX_ALONE) != 0 ? NOTHING
                : full && !(isBoss && parts(id, fx.num()))
                        ? HandFx.effect(FxScripts.look(id, fx.num()), fx.num(), big, area, (fx.flags() & MegaFightNet.FX_SECOND) != 0)
                        : READY;
        HandFx.Use u = new HandFx.Use(id, fx.num(), Math.floorMod(fx.moveType(), 18), isBoss, big, area, seeds++ * 7919L, effect);
        u.battle = !MegaFightClient.active();
        u.charge = fx.ticks() / 20.0;
        u.spot = new double[]{fx.x(), fx.y(), fx.z()};
        u.radius = fx.radius();
        u.physical = m != null && m.physical();
        if (m != null && !MegaFight.falls(m) && !RollingWave.MOVES.contains(id)) {
            MoveAction.Placement placed = MegaFight.placement(isBoss, m);
            u.beam = placed == MoveAction.Placement.LINE;
            u.shoots = u.beam || placed == MoveAction.Placement.FLYING || ZaBosses.stage(fx.num()) != null;
        }
        Live old = LATEST.get(fx.user());
        if (old != null && old.use.release < 0) LIVE.remove(old);
        Live live = new Live(u, fx.user(), fx.target(), clock(fx.user(), now, u.charge));
        if (LIVE.size() >= MAX_USES) LIVE.removeFirst();
        LIVE.add(live);
        LATEST.put(fx.user(), live);
        FxShots.used(id, fx.num(), isBoss);
        if ((!isBoss || (fx.flags() & MegaFightNet.FX_GOES) != 0 && ZaBosses.stage(fx.num()) == null)
                && (fx.flags() & MegaFightNet.FX_ALONE) == 0 && MegaFightClient.active() && Minecraft.getInstance().level != null
                && Minecraft.getInstance().level.getEntity(fx.user()) instanceof Entity e) {
            UserMoves.fights(e, u, fx.target() < 0 ? null : Minecraft.getInstance().level.getEntity(fx.target()),
                    isBoss ? fx.dx() / 20 : 0);
        }
        if (u.fx == READY && kept(u)) {
            double life = 0;
            for (ZaMoves.Attack a : m.attacks()) {
                for (ZaMoves.Bullet b : a.bullets()) {
                    if (b.velocity() <= 0) life = Math.max(life, b.seconds());
                }
            }
            if (isBoss && parts(id, fx.num())) life = Math.max(life, 0.5);
            ZaBosses.Stage stage = ZaBosses.stage(fx.num());
            double hits = live.clock.when(u.charge)
                    + (stage == null || stage.shots().isEmpty() ? 0 : stage.shots().getFirst().frame() / 30.0);
            if (life > 0) {
                AreaFx.charge(id, isBoss ? fx.num() : 0, fx.user(), new Vec3(u.spot[0], floor(u.spot, 32) + 0.03, u.spot[2]),
                        Math.max(LEAST_BITE, u.radius), life, hits);
            }
        }
    }

    private static boolean kept(HandFx.Use u) {
        return u.area || KeptAnims.of(u.move).timed() || u.boss && parts(u.move, u.num);
    }

    private static final Map<String, List<String>> STRIKES = Map.ofEntries(
            Map.entry("closecombat", List.of("closecombat_targetimpact", "closecombat_targetsparks")),
            Map.entry("bulletpunch", List.of("bulletpunch_target")), Map.entry("dragonclaw", List.of("dragonclaw_target")),
            Map.entry("drainpunch", List.of("drainpunch_target")),
            Map.entry("firefang", List.of("firefang_target", "firefang_targetspark", "firefang_targetburst")),
            Map.entry("icefang", List.of("icefang_target", "icefang_targetspark", "icefang_targetburst")),
            Map.entry("thunderfang", List.of("thunderfang_target", "thunderfang_targetspark", "thunderfang_targetimpact")),
            Map.entry("firepunch", List.of("firepunch_target")), Map.entry("icepunch", List.of("icepunch_target")),
            Map.entry("thunderpunch", List.of("thunderpunch_target")), Map.entry("leechlife", List.of("leechlife_target")),
            Map.entry("shadowclaw", List.of("shadowclaw_target")), Map.entry("bodyslam", List.of("bodyslam_impactfloor")));

    private static boolean parts(String move, int num) {
        return !KeptAnims.of(move + "_" + num).parts().isEmpty();
    }

    private static final double LEAST_BITE = 1.4;

    private static double under(double[] from, double[] vel, double life) {
        Minecraft mc = Minecraft.getInstance();
        Vec3 a = new Vec3(from[0], from[1], from[2]);
        Vec3 b = a.add(vel[0] * life, vel[1] * life, vel[2] * life);
        if (mc.level != null && mc.player != null) {
            BlockHitResult hit = mc.level.clip(new ClipContext(a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
            if (hit.getType() != HitResult.Type.MISS) return hit.getLocation().y;
        }
        return floor(new double[]{b.x, b.y + 1, b.z}, 6);
    }

    static boolean floats(Body b) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return false;
        for (int i = 0; i < 4; i++) {
            BlockPos below = BlockPos.containing(b.x(), b.y() + 0.2 - i * 0.4, b.z());
            if (!mc.level.getBlockState(below).getCollisionShape(mc.level, below).isEmpty()) return false;
        }
        return true;
    }

    private static double floor(double[] p, int deep) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return p[1] - 0.5;
        for (int i = 0; i < deep; i++) {
            BlockPos below = BlockPos.containing(p[0], p[1] - i * 0.5 - 0.01, p[2]);
            if (!mc.level.getBlockState(below).getCollisionShape(mc.level, below).isEmpty()) return below.getY() + 1;
        }
        return p[1] - 0.5;
    }

    static void state(MegaFightNet.State s) {
        boss = s.boss();
        partner = s.partner();
        double now = now();
        if (s.bossStunned()) {
            if (stunAt < 0 || stunEnd >= 0) stunAt = now;
            stunEnd = -1;
        } else if (stunAt >= 0 && stunEnd < 0) {
            stunEnd = now;
        }
    }

    static Body body(Entity e) {
        return body(e, partial);
    }

    static Body body(Entity e, float partial) {
        Vec3 p = e.getPosition(partial);
        return new Body(p.x, p.y, p.z, e.getBbHeight(), e.getBbWidth());
    }

    private static void follow(HandFx.Use u, Entity user, double t) {
        if (UserMoves.pose(user) != null) {
            u.mouth = null;
            return;
        }
        if (u.staged) {
            for (HandFx.Shot s : u.shots) {
                if (!s.left && s.flies() && t >= s.at) {
                    s.left = true;
                    leaves(u, user, s);
                }
            }
        }
        Vec3 at = u.physical ? null : BodyPoints.muzzle(user, u.from);
        u.mouth = at == null ? null : new double[]{at.x, at.y, at.z};
        if (!u.turns.isEmpty()) return;
        for (HandFx.Shot s : u.shots) {
            if (!u.beam && !s.ray || s.over <= 0 || !s.legs.isEmpty() || !s.flies() || t > s.end()) continue;
            double[] f = s.boxFrom();
            double[] v = s.boxVel();
            Vec3 off = BodyPoints.shift(user, u.from, new Vec3(f[0], f[1], f[2]), new Vec3(v[0], v[1], v[2]));
            if (off != null) s.starts(off.x, off.y, off.z);
        }
    }

    private static final double ARM = 1;

    private static Body beside(Body user, Body target) {
        double dx = target.x() - user.x();
        double dz = target.z() - user.z();
        double far = Math.hypot(dx, dz);
        double near = user.half() + target.half() + ARM;
        if (far <= near) return user;
        double k = (far - near) / far;
        return new Body(user.x() + dx * k, target.y(), user.z() + dz * k, user.h(), user.w());
    }

    static @Nullable Entity target(int user) {
        Live live = LATEST.get(user);
        Minecraft mc = Minecraft.getInstance();
        return live == null || live.target < 0 || mc.level == null ? null : mc.level.getEntity(live.target);
    }

    static void runs(int user, UserPath path) {
        Live live = LATEST.get(user);
        if (live == null) return;
        HandFx.Use u = live.use;
        u.dashAt = path.dashAt + u.lead;
        u.dashFor = path.dashFor;
        u.dashFrom = path.dashFrom;
        u.dashTo = path.dashTo;
    }

    static void besideTarget(int user) {
        Live live = LATEST.get(user);
        if (live != null) live.use.beside = true;
    }

    private static final class Quads {
        float[] at = new float[20 * 512];
        int[] argb = new int[512];
        long[] key = new long[512];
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

        Quads nearest() {
            for (int i = 0; i < n; i++) {
                key[i] = (Integer.MAX_VALUE - (key[i] >> 32)) << 32 | i;
            }
            return this;
        }

        void submit(RenderType type, int order, boolean sorted) {
            if (n == 0) return;
            if (sorted) Arrays.sort(key, 0, n);
            RaidRender.submit(order, type, out -> {
                for (int i = 0; i < n; i++) {
                    int q = (int) key[i];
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

    private static final Quads BLEND = new Quads();
    private static final Quads ADD = new Quads();
    private static final Quads CELLS_BLEND = new Quads();
    private static final Quads CELLS_ADD = new Quads();
    private static final List<Quads[]> MOVES = new ArrayList<>();

    private static Quads moves(int atlas, boolean glow) {
        while (MOVES.size() <= atlas) {
            MOVES.add(new Quads[]{new Quads(), new Quads(), new Quads(), new Quads()});
        }
        return MOVES.get(atlas)[glow ? 1 : 0];
    }

    static void submit(RenderLevelStageEvent ctx) {
        if (LIVE.isEmpty() && stunAt < 0 && !extras()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        partial = ctx.getPartialTick().getGameTimeDeltaPartialTick(false);
        double now = now();
        Camera camera = ctx.getCamera();
        Vec3 cam = camera.getPosition();
        Vector3f look = new Vector3f(camera.getLookVector());
        Vector3f upv = new Vector3f(camera.getUpVector());
        Vector3f right = new Vector3f(look).cross(upv).normalize();
        BLEND.n = ADD.n = CELLS_BLEND.n = CELLS_ADD.n = 0;
        for (Quads[] q : MOVES) {
            q[0].n = q[1].n = q[2].n = q[3].n = 0;
        }
        MaxMoveFx.Sink sink = (p, uv, argb, glow) -> (glow ? ADD : BLEND).add(p, uv, argb, cam);
        FxScript.sink = (p, uv, argb, glow) -> {
            Quads glows = moves(FxScript.atlas, glow);
            (FxScript.thin ? MOVES.get(FxScript.atlas)[3] : FxScript.firm && argb >>> 24 == 255 ? MOVES.get(FxScript.atlas)[2] : glows)
                    .add(p, uv, argb, cam);
        };
        MaxMoveFx.Painter painter = new PixelPainter(sink, (p, uv, argb, glow) -> (glow ? CELLS_ADD : CELLS_BLEND).add(p, uv, argb, cam),
                new double[]{cam.x, cam.y, cam.z}, new double[]{right.x(), right.y(), right.z()}, new double[]{upv.x(), upv.y(), upv.z()});
        FxScript.models = FxModels.frame(cam);
        for (Iterator<Live> it = LIVE.iterator(); it.hasNext();) {
            Live l = it.next();
            HandFx.Use u = l.use;
            double t = l.at(now);
            Entity user = mc.level.getEntity(l.user);
            boolean waits = u.boss && LATEST.get(l.user) == l && t < STAGE_LONGEST && ZaBosses.stage(u.num) != null;
            if (user == null || t > u.fx.length(u) && !waits) {
                it.remove();
                if (LATEST.get(l.user) == l) LATEST.remove(l.user);
                continue;
            }
            Body real = body(user);
            u.user = UserMoves.drawn(user, real, false);
            u.stand = UserMoves.going(user) || u.stays ? real : null;
            Entity target = l.target >= 0 ? mc.level.getEntity(l.target) : null;
            u.target = target == null || target == user ? null : u.holds ? body(target) : UserMoves.drawn(target, body(target), true);
            u.raised = u.lifts && u.target != null ? u.target.y() - target.getPosition(partial).y : 0;
            u.own = u.user;
            if (u.beside && u.target != null && u.release >= 0 && t >= u.release) u.user = beside(u.user, u.target);
            if ((u.battle || u.staged) && u.dashTo != null && u.dashAt >= 0 && t >= u.dashAt + u.dashFor)
                u.user = new Body(u.dashTo[0], u.dashTo[1], u.dashTo[2], u.user.h(), u.user.w());
            if (u.staged && Cudgel.gone(user, partial) instanceof float[] far) {
                u.user = new Body(u.user.x() + far[0], u.user.y() + far[1], u.user.z() + far[2], u.user.h(), u.user.w());
            }
            if (u.shoots || !u.from.isEmpty()) follow(u, user, t);
            painter.clock = t;
            painter.phase = 0;
            try {
                u.fx.draw(u, t, painter);
            } catch (RuntimeException e) {
                it.remove();
                RaidDenPlus.LOGGER.error("Mega fight: the effect for {} failed and was stopped", u.move, e);
            }
        }
        for (Extra e : EXTRAS) {
            if (e.on()) {
                try {
                    e.draw(now, painter);
                } catch (RuntimeException x) {
                    RaidDenPlus.LOGGER.error("Mega fight: the look of a boss's own act failed and was stopped", x);
                    BossActsClient.clear();
                }
            }
        }
        Entity b = boss >= 0 ? mc.level.getEntity(boss) : null;
        if (stunAt >= 0) {
            if (b == null || stunEnd >= 0 && now - stunEnd > STUN_FADE) {
                stunAt = stunEnd = -1;
            } else {
                if (stars == null) {
                    stars = new HandFx.Use(HandFx.STUN, 0, 0, true, false, false, 1, HandFx.effect(HandFx.STUN, 0, false, false));
                }
                stars.user = body(b);
                stars.release = 0;
                stars.loop = stunEnd < 0 ? 1e6 : stunEnd - stunAt;
                painter.clock = now - stunAt;
                stars.fx.draw(stars, now - stunAt, painter);
            }
        }
        FxModels.flush();
        for (int i = 0; i < MOVES.size(); i++) {
            if (MOVES.get(i)[2].n > 0) MOVES.get(i)[2].submit(firm(FxScripts.atlas(i)), ORDER_BLEND, false);
        }
        BLEND.submit(type("atlas", false), ORDER_BLEND, true);
        CELLS_BLEND.submit(type("cells", false), ORDER_BLEND, true);
        for (int i = 0; i < MOVES.size(); i++) {
            if (MOVES.get(i)[0].n > 0) MOVES.get(i)[0].submit(type(FxScripts.atlas(i), false), ORDER_BLEND, true);
        }
        ADD.submit(type("atlas", true), ORDER_ADD, false);
        CELLS_ADD.submit(type("cells", true), ORDER_ADD, false);
        for (int i = 0; i < MOVES.size(); i++) {
            if (MOVES.get(i)[1].n > 0) MOVES.get(i)[1].submit(type(FxScripts.atlas(i), true), ORDER_ADD, false);
        }
        for (int i = 0; i < MOVES.size(); i++) {
            if (MOVES.get(i)[3].n > 0) MOVES.get(i)[3].nearest().submit(thin(FxScripts.atlas(i)), ORDER_ADD, true);
        }
    }

    private static RenderType firm(String atlas) {
        return RaidRender.texColor("mega_" + atlas + "_firm", at(atlas), RaidRender.Blend.NONE, true);
    }

    private static RenderType thin(String atlas) {
        return RaidRender.texColor("mega_" + atlas + "_thin", at(atlas), RaidRender.Blend.TRANSLUCENT, true);
    }

    private static ResourceLocation at(String atlas) {
        return atlas.indexOf(':') < 0 ? RaidDenPlus.id("textures/mega_fx/" + atlas + ".png")
                : ResourceLocation.parse(atlas).withPath(p -> "textures/" + p + ".png");
    }

    private static RenderType type(String atlas, boolean add) {
        return RaidRender.texColor("mega_" + atlas + (add ? "_add" : "_blend"), at(atlas),
                add ? RaidRender.Blend.LIGHTNING : RaidRender.Blend.TRANSLUCENT, false);
    }
}
