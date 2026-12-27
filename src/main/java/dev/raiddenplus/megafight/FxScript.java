package dev.raiddenplus.megafight;

import dev.raiddenplus.maxmove.MaxMoveFx;
import dev.raiddenplus.maxmove.MaxMoveFx.Body;
import dev.raiddenplus.maxmove.MaxMoveFx.Painter;

import java.util.Map;

import static dev.raiddenplus.maxmove.MaxMoveFx.clamp01;
import static dev.raiddenplus.maxmove.MaxMoveFx.hash;
import static dev.raiddenplus.maxmove.MaxMoveFx.quarter;
import static dev.raiddenplus.maxmove.MaxMoveFx.smooth;
import static dev.raiddenplus.megafight.FxScripts.*;

/** Plays a scripted move's effect. */
final class FxScript extends HandFx.Effect {
    static MaxMoveFx.Sink sink;
    static int atlas;
    static boolean firm;
    static boolean thin;

    interface Models {
        void draw(Object key, String model, double x, double y, double z, double fx, double fz, double w, double h, double age);

        default void bomb(double x, double y, double z, double size, double t, double age, double falls) {
        }
    }

    static final String BOMB = "raid_den_plus:flower_bomb";
    private static final double HANGS = 3;
    private static final double SINKS = 0.18;
    private static final double DROPS = 0.1;

    private record Standing(HandFx.Use use, Layer layer, int i) {
    }

    static Models models;

    static final double LINGER = MegaFight.LINE_LINGER / 20.0;
    static final double RAY = 0.12;
    static final double PASS_FADE = 3.5;
    static final double GLOW_MOST = 0.25;
    private static final int PANELS = 6;
    private static final int ROWS = 6;
    private static final double[][] BEND = {{-10, -7, -2, 4, 10, 16}, {-28, -15, 2, 34, 86, 146}, {-6, 20, 54, 90, 124, 155}};
    private static final double[] ROW = {0, 0.18, 0.35, 0.52, 0.67, 0.80, 1};
    private static final double[] NET_UP = new double[7];
    private static final double[] NET_ON = new double[7];
    private static final double FOOT_AHEAD = 0.08;
    private static final double ROOTED = 0.35;
    private static final double BOW = 0.6;
    private static final double BOW_AHEAD = 0.3;
    private static final double CREST_FADE = 1.6;
    static final double FIT_MOST = 0.75;
    static final double CLEAR = 0.45;
    static final double CLEAR_FROM = 7.5;
    static final double CLEAR_OVER = 2.5;
    private static final double END_ON = 0.25;
    static final double USER_LEAST = 0.75;
    static final double USER_MOST = 2.4;
    private static final double[] TIER_W = {1, 0.74, 0.48, 0.24};
    private static final double[] TIER_H = {0.36, 0.28, 0.21, 0.15};
    private static final double[] ARM = {Math.PI / 2, Math.toRadians(172), Math.toRadians(8), Math.toRadians(236), Math.toRadians(304)};
    private static final double[] ARM_LEN = {0.85, 1, 1, 1.15, 1.15};
    private static final double[] COS4 = {1, 0, -1, 0};
    static final double TEXEL = 0.0625;
    static final double BIG = 1.7;
    private static final double STEP = Math.PI / 8;
    private static final double FACING = 0.55;

    final Script script;
    private final boolean parents, flung;

    private static final double[] P = new double[12];
    private static final float[] UV = new float[8];
    private static HandFx.Use use;
    static Layer drawing;
    private static Painter eye;
    private static double now;
    private static double girth = 1;
    private static double soft = 1;
    private static double closing = 1;
    private static double ax, ay, az, rx, ry, rz, ux, uy, uz, fx, fy, fz, scale, full, floorY;
    private static double x, y, z, mx, my, mz;
    private static Layer placed;
    private static int placedAs;
    private static double placedBorn, placedAge;
    private static HandFx.Shot placedOn;
    private static double[] placedBy;
    private static int across = 1;
    private static int turned = 1;

    FxScript(Script script) {
        this.script = script;
        boolean any = false;
        boolean flies = false;
        for (Layer l : script.layers) {
            any |= l.parent >= 0;
            flies |= l.ev == SHOT && l.on == HEAD;
        }
        parents = any;
        flung = flies;
    }

    private static final double FINISH = 0.5;
    private static final double CLOSES = 0.3;

    @Override
    double length(HandFx.Use u) {
        if (u.boss) return u.spentBy() + Math.max(script.tail, script.last());
        double end = u.spentBy() + script.tail;
        double last = last(u);
        return last > end && last <= end + FINISH ? last : end;
    }

    private double last(HandFx.Use u) {
        if (u.user == null || u.release < 0 && u.dropped < 0) return 0;
        HandFx.Use was = use;
        double then = now;
        use = u;
        now = NEVER;
        last = 0;
        measures = true;
        events(u, NEVER);
        measures = false;
        use = was;
        now = then;
        return last;
    }

    private static boolean measures;
    private static double last;

    @Override
    void draw(HandFx.Use u, double t, Painter p) {
        if (!script.bare) HandFx.ready(u, t, p);
        if (u.user == null || sink == null) return;
        double end = u.boss ? NEVER : length(u);
        closing = end < NEVER && last(u) > end + 1e-6 ? clamp01((end - t) / CLOSES) : 1;
        use = u;
        eye = p;
        now = t;
        u.turn(t);
        if (u.staged) u.ride();
        events(u, t);
        use = null;
        eye = null;
    }

    private void events(HandFx.Use u, double t) {
        for (int i = 0; i < script.layers.length; i++) {
            Layer l = script.layers[i];
            if (l.parent >= 0 || !on(l, u)) continue;
            switch (l.ev) {
                case CHARGE -> {
                    if (u.back && (l.on == FEET || l.on == BODY)) continue;
                    double stop = u.release >= 0 ? u.release
                            : u.boss || !u.staged
                                    ? Math.max(u.charge, Math.min(t, u.charge + (u.num >= HandFx.BOSS_NUM ? LATE_STAGED : LATE)))
                                    : u.charge;
                    if (u.dropped >= 0) stop = Math.min(stop, u.dropped);
                    if (l.hold && l.over > 0) stop -= early(l);
                    boolean its = own(l);
                    if (u.lead > 0 && !its) soft = clamp01((t - u.lead + 0.03) / BattleParts.SOON);
                    run(i, l, its ? u.lead
                            : u.boss && LEAVES.containsKey(u.num) ? u.charge + LEAVES.get(u.num) : swings(l, u) ? u.charge - SWING : 0,
                            stop, null, null);
                    soft = 1;
                }
                case RELEASE -> {
                    if (u.release >= 0) {
                        run(i, l, u.release, u.release + Math.max(0.1, u.loop), u.shots.isEmpty() ? null : u.shots.getFirst(), null);
                    }
                }
                case FALL -> {
                    double land = rides(l) ? u.dashAt + u.dashFor : lands(u);
                    if (u.dropped < 0 && land < NEVER && !(u.shots.isEmpty() && blows(l, u))) run(i, l, land, land, null, null);
                }
                case DASH -> {
                    if (u.dashAt >= 0) run(i, l, u.dashAt, u.dashAt + u.dashFor, null, null);
                }
                case HIT -> {
                    for (int k = 0; k < u.hits.size(); k++) {
                        if (nth(l, k, u.hits.size())) run(i, l, u.hits.get(k)[0], 1e9, null, u.hits.get(k));
                    }
                }
                default -> {
                    double early = l.ev == SHOT && l.over > 0 ? early(l) : 0;
                    double due = u.release >= 0 ? u.release : u.charge;
                    if (early > 0 && u.shots.isEmpty() && u.dropped < 0 && t < due + 0.15) run(i, l, due - early, 1e9, null, null);
                    HandFx.Shot drawn = null;
                    for (int k = 0; k < u.shots.size(); k++) {
                        HandFx.Shot s = u.shots.get(k);
                        if (drawn != null && (!u.boss || s.at - drawn.at < 0.2 && sameWay(s, drawn))) continue;
                        if (l.of == 1 && !s.flies() || l.of == 2 && s.flies() || s.radius < l.least || s.radius > l.upto
                                || !nth(l, k, u.shots.size()))
                            continue;
                        double end = s.ray ? l.ev == SPENT ? s.at + out() : s.end() : script.line ? s.at + grown(s) : s.end();
                        if (l.ev == SPENT) {
                            if (t >= end) run(i, l, end, 1e9, s, null);
                        } else {
                            run(i, l, s.at - early,
                                    script.line && !s.ray && l.on != AREA ? end + (l.draw == BEAM || l.on == FRONT ? LINGER : 0) : end, s,
                                    null);
                        }
                        if (script.line && l.nth == 0 && !s.ray) drawn = s;
                    }
                }
            }
        }
    }

    private static boolean rides(Layer l) {
        return l.rides && use.staged && use.dashAt >= 0 && use.dashFrom != null && use.dashTo != null
                && use.dashFrom[1] > use.dashTo[1] + 1;
    }

    private static boolean nth(Layer l, int k, int n) {
        return l.nth == 0 || k == (l.nth > 0 ? l.nth - 1 : n + l.nth);
    }

    private static boolean sameWay(HandFx.Shot a, HandFx.Shot b) {
        double la = MaxMoveFx.len(a.vel);
        double lb = MaxMoveFx.len(b.vel);
        return la < 1e-6 || lb < 1e-6 || (a.vel[0] * b.vel[0] + a.vel[1] * b.vel[1] + a.vel[2] * b.vel[2]) / (la * lb) > 0.985;
    }

    private static double lands(HandFx.Use u) {
        if (u.boss && u.num == BOSS_FLY) return NEVER;
        if (u.boss && u.num < HandFx.BOSS_NUM && u.dashAt >= 0) return u.dashAt + u.dashFor;
        if (!u.shots.isEmpty()) return u.shots.getFirst().at;
        if (u.boss && u.num == BOSS_BOUNCE) return u.charge + 47 / 30.0;
        if (u.dashAt >= 0) return u.dashAt + u.dashFor;
        if (u.release >= 0) return u.release;
        ZaMoves.Move m = u.target == null || u.boss ? null : ZaMoves.byNum(u.num);
        if (m == null || m.origin() != 2 || u.battle) return u.charge;
        double gap = Math.hypot(u.target.x() - u.user.x(), u.target.z() - u.user.z()) - (u.user.w() + u.target.w()) * 0.5
                - MegaFight.LUNGE_SHORT;
        return u.charge + (gap < 0.5 ? 0 : Math.max(2, Math.min(MegaFight.LUNGE_MAX_TICKS, Math.ceil(gap / MegaFight.LUNGE_SPEED))) * 0.05);
    }

    private static final int BOSS_FLY = HandFx.BOSS_NUM + 19;
    private static final int BOSS_BOUNCE = HandFx.BOSS_NUM + 340;
    private static final Map<Integer, Double> LEAVES = Map.of(BOSS_FLY, 49 / 30.0, BOSS_BOUNCE, 18 / 30.0);
    private static final double NEVER = 1e8;

    private static final double SWING = 0.5;

    private static boolean swings(Layer l, HandFx.Use u) {
        return u.boss && u.num < HandFx.BOSS_NUM && l.pose != null && l.draw == HELD && l.st < 0.1 && u.charge > SWING;
    }

    private double reach(HandFx.Shot s) {
        double full = MaxMoveFx.len(s.vel) * s.life;
        Body b = use.target;
        if (b == null || script.layers.length == 0 || full < 1e-3) return full;
        double dx = b.x() - s.from[0];
        double dy = b.y() + b.h() * 0.5 - s.from[1];
        double dz = b.z() - s.from[2];
        double n = full / s.life;
        double along = (dx * s.vel[0] + (s.vel[1] == 0 ? 0 : dy * s.vel[1]) + dz * s.vel[2]) / n;
        return along > 0.5 && along < full ? Math.max(0.5, script.inside ? along : along - b.w() * 0.4) : full;
    }

    private double out() {
        return use.boss && use.num >= HandFx.BOSS_NUM ? script.out / 2 : script.out;
    }

    private static double swells(HandFx.Shot s) {
        return use.boss && s.grow > 0 && s.flies() ? 0.22 + 0.78 * clamp01((now - s.at) / s.grow) : 1;
    }

    private double grown(HandFx.Shot s) {
        double full = MaxMoveFx.len(s.vel) * s.life;
        double g = Math.max(0.05, s.life - LINGER);
        return full < 1e-3 ? g : g * reach(s) / full;
    }

    private void along(HandFx.Shot s, double age) {
        double k;
        if (s.ray) {
            double full = use.staged && !script.through ? MaxMoveFx.len(s.vel) * s.life : 0;
            k = clamp01(age / out()) * s.life * (full < 1e-3 ? 1 : reach(s) / full);
        } else if (script.line) {
            double full = MaxMoveFx.len(s.vel) * s.life;
            double g = Math.max(0.05, s.life - LINGER);
            k = full < 1e-3 ? 0 : Math.min(reach(s) / full, Math.max(0, age) / g) * s.life;
        } else {
            k = Math.max(0, Math.min(age, s.spent >= 0 ? s.spent - s.at : s.life));
            if (use.boss && use.beam && !script.roll && s.life > LINGER)
                k = Math.min(s.life, age * s.life / Math.max(0.05, s.life - LINGER));
            if (script.roll) k = Math.min(s.life, RollingWave.on(k) / Math.max(1e-6, MaxMoveFx.len(s.vel)));
        }
        ax = s.from[0] + s.vel[0] * k;
        ay = s.from[1] + s.vel[1] * k + s.above(k);
        az = s.from[2] + s.vel[2] * k;
        if (s.ray && script.inside && use.staged && use.target != null) toMiddle(s, k);
    }

    private void toMiddle(HandFx.Shot s, double k) {
        Body b = use.target;
        double end = s.life * reach(s) / Math.max(1e-3, MaxMoveFx.len(s.vel) * s.life);
        double dx = b.x() - s.from[0] - s.vel[0] * end;
        double dz = b.z() - s.from[2] - s.vel[2] * end;
        if (Math.hypot(dx, dz) > b.w() * 0.5) return;
        ax += dx * k / end;
        ay += (b.y() + b.h() * 0.5 - s.from[1] - s.vel[1] * end) * k / end;
        az += dz * k / end;
    }

    private static final double FLUNG = 1.35;

    private static double[] flung(Layer l, HandFx.Shot s, double age) {
        double all = Math.max(0.05, s.spent >= 0 ? s.spent - s.at : s.life);
        double q = 1 - Math.pow(1 - clamp01(age / all), FLUNG);
        double a = Math.toRadians(l.fling[0]);
        double c = Math.cos(a) * l.fling[1];
        double n = Math.sin(a) * l.fling[1];
        double gx = (s.vel[0] * c - s.vel[2] * n) * all;
        double gz = (s.vel[0] * n + s.vel[2] * c) * all;
        double high = l.fling[2] * Math.hypot(gx, gz);
        double gy = l.fling[0] == 0 ? s.vel[1] * all : floorY + 0.1 - s.from[1];
        ax = s.from[0] + gx * q;
        ay = s.from[1] + gy * q + high * 4 * q * (1 - q);
        az = s.from[2] + gz * q;
        return new double[]{gx, gy + high * 4 * (1 - 2 * q), gz};
    }

    private void run(int index, Layer l, double start, double stop, HandFx.Shot s, double[] hit) {
        double t0 = start + l.st;
        if (now < t0) return;
        if (l.needs > 0 && use.target != null && use.target.h() < l.needs) return;
        if (l.hold) {
            double out = l.fade > 0 && (s == null || s.spent < 0) ? l.fade : l.dur > 0 ? l.dur : 0.1;
            if (use.settles) out = Math.max(out, BattleParts.SETTLE);
            if (measures) {
                if (t0 < stop) last = Math.max(last, Math.min(NEVER, stop + out));
                return;
            }
            if (t0 >= stop || now > stop + out) return;
            for (int i = 0; i < l.n; i++) {
                if (!place(l, i, now < stop ? now : stop, now - t0, s, hit)) continue;
                double a = now > stop ? 1 - (now - stop) / out : 1;
                piece(l, i, now - t0, Math.min(1, (now - t0) / Math.max(1e-3, l.life)), l.life, a, s);
            }
            return;
        }
        double more = l.over > 0 ? 1 + lift(l)
                / (l.drop * Math.max(0.1, (s != null ? s.radius : use.radius > 0 ? use.radius : 1) / (l.base > 0 ? l.base : script.radius)))
                : 1;
        double longest = l.life * more + l.fade;
        if (parents) {
            for (Layer c : script.layers) {
                if (c.parent == index && c.childAt == 1) longest = Math.max(longest, l.life * more + c.st + c.dur + c.life);
            }
        }
        int from = 0;
        int to;
        double every = l.every * (use.boss && l.ev == CHARGE && l.draw == RING ? 2.5 : 1);
        if (l.on == FIELD) every /= crowd(s);
        if (measures) {
            if (every <= 0) {
                last = Math.max(last, t0 + l.dur * (l.n - 1) / Math.max(1, l.n) + longest);
            } else if (stop > t0) {
                last = Math.max(last, Math.min(NEVER, stop + longest));
            }
            return;
        }
        if (every > 0) {
            if (stop <= t0) return;
            to = (int) Math.floor((Math.min(now, stop - 1e-6) - t0) / every);
            from = Math.max(0, (int) Math.ceil((now - longest - t0) / every));
        } else {
            to = l.n - 1;
        }
        for (int i = from; i <= to; i++) {
            double born = t0 + (every > 0 ? i * every : l.dur * i / Math.max(1, l.n));
            if (born > now) break;
            if (l.ev == CHARGE && use.dashAt >= 0 && born > use.dashAt) break;
            for (int j = 0; j < l.per; j++) {
                int id = i * l.per + j;
                double odd = use.boss && l.draw == UP && l.ev == SPENT ? Math.max(0.5, l.lifeRand) : l.lifeRand;
                double life = l.life * more * (1 - odd * rnd(l, id, 0));
                double age = now - born;
                double all = l.ev == CHARGE && kept(l, born + life, stop) ? stop - born + 1e-6 : life + l.fade;
                if (age < all && place(l, id, born, age, s, hit)) piece(l, id, age, Math.min(1, age / life), life, 1, s);
                if (parents && age < longest) children(index, l, id, born, age, life, s, hit);
            }
        }
    }

    private boolean kept(Layer l, double ends, double stop) {
        double due = use.due >= 0 ? use.due : use.staged ? NEVER : use.charge;
        return flung && !use.boss && l.on == FRONT && l.n == 1 && l.every <= 0 && l.fade <= 0 && ends > due - KEEPS
                && (ends < stop || ends < due + KEEPS);
    }

    private static final double KEEPS = 0.05;

    private void children(int index, Layer l, int id, double born, double age, double life, HandFx.Shot s, double[] hit) {
        for (Layer c : script.layers) {
            if (c.parent != index) continue;
            if (c.childAt == 0) {
                if (age >= life || !place(l, id, born, age, s, hit)) continue;
                x += c.ox * scale;
                y += c.oy * scale;
                z += c.oz * scale;
                piece(c, id, age, age / life, life, 1, s);
                continue;
            }
            double since = age - life - c.st;
            if (since < 0 || since > c.dur + c.life) continue;
            for (int i = 0; i < c.n; i++) {
                int cid = id * 64 + i;
                double a = since - c.dur * i / c.n;
                double lf = c.life * (1 - c.lifeRand * rnd(c, cid, 0));
                if (a < 0 || a >= lf || !place(l, id, born, life, s, hit)) continue;
                ax = x;
                ay = y;
                az = z;
                move(c, cid, a);
                piece(c, cid, a, a / lf, lf, 1, s);
            }
        }
    }

    private static double lift(Layer l) {
        return use.target == null ? 0 : Math.max(0, use.target.h() - l.over);
    }

    private double early(Layer l) {
        double k = (use.radius > 0 ? use.radius : 1) / (l.base > 0 ? l.base : script.radius);
        return Math.min(use.charge, Math.min(lift(l), Math.max(0, l.drop * k - l.over)) / Math.max(1, l.fall * k));
    }

    private static double rnd(Layer l, int i, int k) {
        return hash(use.seed + l.salt, i * 16L + k);
    }

    private static final double SMALL = 1.1;

    private double lifted(int ev) {
        return Math.min(0.5, script.ball(ev) * scale * 0.47);
    }

    private static final double BACK = 0.75;
    private static final double WIDE = 2.6;
    private static final double WIDEST = 1.8;
    private static final double RING_OUT = 1.05;
    private static final double CLEAR_OF = 0.3;
    private static final double GIRTH_MOST = 4;

    private static final double FIELD_OUT = 9;
    private static final double FIELD_MORE = 1.15;
    private static final double FIELD_LARGER = 1.5;

    private double[] field(HandFx.Shot s) {
        return use.field != null || s == null ? use.field : new double[]{s.from[0], s.floor, s.from[2], Math.max(FIELD_OUT, s.radius)};
    }

    private double crowd(HandFx.Shot s) {
        double[] f = field(s);
        return f == null ? 1 : Math.min(FIELD_MORE, f[3] * f[3] / (FIELD_OUT * FIELD_OUT));
    }

    private static double part(double t) {
        return t - Math.floor(t);
    }

    private double chest(Body b) {
        return use.mouth != null ? use.mouth[1] : b.y() + b.h() * use.level;
    }

    private boolean place(Layer l, int i, double born, double age, HandFx.Shot s, double[] hit) {
        Body b = use.own != null && (l.ev == CHARGE || l.on == FEET || l.on == BODY || l.on == TOP) ? use.own : use.user;
        placed = l;
        placedAs = i;
        placedBorn = born;
        placedAge = age;
        placedOn = s;
        placedBy = hit;
        double base = l.base > 0 ? l.base : script.radius;
        full = 0;
        floorY = s != null ? s.floor + 0.03 : b.y() + 0.03;
        stretch = 1;
        Body joined = l.joins && use.own != null && use.target != null && b != use.own ? use.target : null;
        if (joined != null) b = use.own;
        double[] from = s != null && s.flies() ? s.way(l.on == FRONT ? 0 : (l.on == TRAIL ? born : now) - s.at) : null;
        double userScale = l.fits > 0 ? b.h() / l.fits : Math.max(l.small, Math.min(USER_MOST, b.h() / script.height));
        girth = l.round || l.grows || l.beside != null
                ? Math.max(1, Math.min(GIRTH_MOST, (b.w() * 0.625 + CLEAR_OF * userScale) / (RING_OUT * userScale)))
                : 1;
        boolean pitched = false;
        switch (l.on) {
            case FEET, BODY -> {
                if (l.on == FEET && use.stays && use.stand != null) b = use.stand;
                ax = b.x();
                ay = l.on == FEET ? b.y() + 0.03 : use.from.equals("chest") ? chest(b) : b.y() + b.h() * 0.5;
                az = b.z();
                scale = userScale;
                if (l.on == BODY && l.wears != null) {
                    ay = b.y() + b.h() * l.wears[0];
                    double dx = eye.eye[0] - ax;
                    double dy = eye.eye[1] - ay;
                    double dz = eye.eye[2] - az;
                    double far = Math.max(1e-3, Math.sqrt(dx * dx + dy * dy + dz * dz));
                    double out = Math.min(l.wears[1] * b.w() * 0.5, far * 0.4) / far;
                    ax += dx * out;
                    ay += dy * out;
                    az += dz * out;
                }
            }
            case FRONT -> {
                scale = userScale;
                pitched = true;
                double[] mouth = l.ev == CHARGE && l.nth > 0 && use.mouths != null ? use.mouths[(l.nth - 1) % use.mouths.length]
                        : use.mouth;
                if (from != null && (script.line || Math.abs(from[1]) < MaxMoveFx.len(from) * 0.8)) {
                    ax = s.from[0];
                    ay = s.from[1];
                    az = s.from[2];
                    if (now < s.at && use.mouth != null) {
                        ax = use.mouth[0];
                        ay = use.mouth[1];
                        az = use.mouth[2];
                    }
                } else {
                    boolean dives = l.ev == DASH && dive();
                    if (!dives) aim(null);
                    double out = b.front(0.5, 0.25) + 0.1 * Math.max(1, b.h());
                    ax = b.x() + fx * out;
                    ay = b.y() + b.h() * use.level + (dives ? fy * out : 0);
                    if (use.battle && !dives && b != use.own && use.target != null)
                        ay = Math.min(ay, use.target.y() + use.target.h() * 0.6);
                    az = b.z() + fz * out;
                    if (mouth != null) {
                        ax = mouth[0] + fx * 0.15;
                        ay = mouth[1];
                        az = mouth[2] + fz * 0.15;
                    }
                    if (use.boss && from == null && l.ev == CHARGE) {
                        double off = before(scale);
                        ax += fx * off;
                        az += fz * off;
                    }
                    if (from == null && (use.shoots && !use.from.isEmpty() || use.from.equals("bow")) && use.target != null) {
                        from = new double[]{use.target.x() - ax, use.target.y() + use.target.h() * 0.5 - ay, use.target.z() - az};
                    }
                }
            }
            case SPOT -> {
                if (use.spot == null) return false;
                ax = use.spot[0];
                ay = use.spot[1] + 0.03;
                az = use.spot[2];
                if (use.target != null) ay = use.target.y() + 0.03;
                if (l.lands && s != null) {
                    if (s.radius < l.least || s.radius >= l.upto) return false;
                    ax = s.from[0];
                    az = s.from[2];
                }
                if (use.target != null && (l.mark && !(use.boss && l.over > 0) || l.ev == FALL && !use.boss)) {
                    ax = use.target.x();
                    az = use.target.z();
                }
                floorY = ay;
                scale = use.radius > 0 ? use.radius / base : 1;
                if (rides(l)) {
                    if (now < use.dashAt) return false;
                    ax = b.x();
                    ay = b.y() - b.h() * 0.15;
                    az = b.z();
                    scale *= Math.max(1, Math.min(WIDEST, b.w() / WIDE));
                } else if (l.onto && use.target != null && !use.boss) {
                    ay += use.target.h() * BACK;
                    scale *= Math.max(1, Math.min(WIDEST, use.target.w() / WIDE));
                } else if (l.wears != null && use.target != null) {
                    Body w = use.target;
                    if (l.lands && s != null && Math.hypot(s.from[0] - w.x(), s.from[2] - w.z()) > w.w() * 0.5 + 0.4) return false;
                    double dx = eye.eye[0] - w.x();
                    double dz = eye.eye[2] - w.z();
                    double out = l.wears[1] * w.w() * 0.5 / Math.max(1e-3, Math.hypot(dx, dz));
                    double[] past = blows(l, use) ? past(w) : new double[2];
                    ay += blows(l, use) ? Math.min(w.h() * l.wears[0], use.user.h() * 0.85) : w.h() * l.wears[0];
                    if (l.limb != null && blows(l, use)) out = 0;
                    ax = w.x() + dx * out + past[0];
                    az = w.z() + dz * out + past[1];
                    scale = Math.max(l.small, Math.min(BIG, w.h() / 1.6));
                    if (l.limb != null && blows(l, use)) before(l, w);
                    if (l.draw == TUBE) {
                        girth = l.round ? Math.max(1, Math.min(GIRTH_MOST, (w.w() * 0.625 + CLEAR_OF * scale) / (RING_OUT * scale))) : 1;
                    }
                }
            }
            case AREA -> {
                if (s == null) return false;
                ax = s.from[0];
                ay = floorY + (use.follows ? use.raised : 0);
                az = s.from[2];
                full = s.radius / base;
                scale = s.grow > 0 ? s.reach(now - s.at) / base : full;
                if (l.home) {
                    Body o = use.own != null ? use.own : b;
                    boolean at = use.ordinary() && use.target != null;
                    double out = at ? Math.hypot(use.target.x() - o.x(), use.target.z() - o.z()) + use.target.w() * 0.5 + 0.4
                            : Math.hypot(ax - o.x(), az - o.z()) + s.radius;
                    ax = o.x();
                    az = o.z();
                    scale *= out / s.radius;
                    full *= out / s.radius;
                }
            }
            case DOOR -> {
                if (use.door == null) return false;
                ax = use.door[0];
                ay = floorY = use.door[1] + 0.03;
                az = use.door[2];
                scale = userScale;
            }
            case FIELD -> {
                double[] f = field(s);
                if (f == null) return false;
                double turn = 2 * Math.PI * part(i * 0.5698403 + rnd(l, 0, 1));
                double out = f[3] * Math.sqrt(part(i * 0.7548777 + rnd(l, 0, 3)));
                ax = f[0] + Math.cos(turn) * out;
                az = f[2] + Math.sin(turn) * out;
                double floor = use.floor == null ? f[1] : use.floor.applyAsDouble(ax, az);
                if (Double.isNaN(floor)) return false;
                ay = floorY = floor + 0.03;
                scale = Math.max(1, Math.min(FIELD_LARGER, f[3] / FIELD_OUT / Math.sqrt(crowd(s))));
            }
            case STRUCK -> {
                boolean known = hit != null && hit.length > 8;
                if (hit == null || !known && (use.staged || use.target == null)) return false;
                ax = known ? hit[4] : use.target.x();
                ay = floorY = known ? hit[5] : use.target.y();
                az = known ? hit[6] : use.target.z();
                scale = ((known ? hit[8] : use.target.w()) * 1.5 + 1) / 3;
                if (l.wears != null) {
                    double tall = known ? hit[7] : use.target.h();
                    double wide = known ? hit[8] : use.target.w();
                    double dx = eye.eye[0] - ax;
                    double dz = eye.eye[2] - az;
                    double out = l.wears[1] * (wide * 0.5 + ARMS) / Math.max(1e-3, Math.hypot(dx, dz));
                    ax += dx * out;
                    ay += tall * l.wears[0];
                    az += dz * out;
                    scale = Math.max(l.small, Math.min(BIG, tall / 1.6));
                }
            }
            case UNDER -> {
                if (s == null) return false;
                along(s, (l.every > 0 ? born : now) - s.at);
                ay = floorY;
                scale = s.radius / base * swells(s);
            }
            case TOP -> {
                ax = b.x();
                ay = b.y() + b.h() * 1.1;
                if (use.from.equals("chest")) ay += chest(b) - (b.y() + b.h() * use.level);
                az = b.z();
                scale = userScale;
            }
            default -> {
                if (l.ev == DASH) {
                    double end = use.dashAt + use.dashFor;
                    double q = use.dashFrom == null ? 1 : clamp01((born - use.dashAt) / Math.max(1e-3, Math.min(now, end) - use.dashAt));
                    double[] o = use.dashFrom == null ? b.feet() : use.dashFrom;
                    double[] to = now > end && use.dashFrom != null && use.dashTo != null ? use.dashTo : b.feet();
                    ax = o[0] + (to[0] - o[0]) * q;
                    floorY = o[1] + (to[1] - o[1]) * q + 0.03;
                    ay = floorY - 0.03 + b.h() * 0.5;
                    az = o[2] + (to[2] - o[2]) * q;
                    if (use.dashVia != null) corners(b, clamp01((born - use.dashAt) / Math.max(1e-3, use.dashFor)));
                    scale = full = userScale;
                    if (!dive()) aim(null);
                    move(l, i, age);
                    return true;
                }
                if (hit != null) {
                    ax = hit[1];
                    ay = hit[2] + use.raised;
                    az = hit[3];
                    floorY = -1e9;
                    scale = userScale;
                } else {
                    if (s == null) return false;
                    along(s, (l.on == TRAIL ? born : now) - s.at);
                    scale = s.radius / base * swells(s);
                    pitched = true;
                    if (l.fling != null) {
                        from = flung(l, s, (l.on == TRAIL ? born : now) - s.at);
                    } else if (use.boss && !s.ray) {
                        clears(l, s);
                    } else if (!s.ray && s.flies() && use.user != null && use.user.h() < SMALL) {
                        ay = Math.max(ay, floorY + lifted(SHOT));
                    }
                }
            }
        }
        if (l.on == FRONT && l.ev == CHARGE && b.h() < SMALL) ay = Math.max(ay, b.y() + 0.03 + lifted(CHARGE));
        if (l.before && use.target != null) {
            Body g = use.target;
            double ox = b.x() - g.x();
            double oz = b.z() - g.z();
            double n = Math.hypot(ox, oz);
            double half = g.w() * 0.5;
            if (n > half && Math.hypot(ax - g.x(), az - g.z()) < half) {
                ax = g.x() + ox / n * half;
                az = g.z() + oz / n * half;
            }
        }
        if (full == 0) full = scale;
        if (l.over > 0 && l.oy > 1) ay += lift(l);
        if (l.hangs) {
            ay = !use.shots.isEmpty() ? use.shots.getFirst().from[1] : ay + (use.target == null ? 0 : use.target.h()) + HANGS;
        }
        if (l.limit > 0) {
            scale = Math.min(scale, l.limit);
            full = Math.min(full, l.limit);
        }
        if (joined != null) stretch = out(b, joined) / (JOINS * scale);
        if (l.square) {
            ax = Math.round(ax);
            az = Math.round(az);
            fx = fy = 0;
            fz = 1;
            sides();
        } else if (l.on == DOOR) {
            aim(new double[]{use.door[3], 0, use.door[4]});
        } else if (l.ev != DASH || !dive()) {
            aim(pitched && !l.steady && !l.stands ? from : null);
        }
        if (l.beside != null) {
            double k = userScale * girth;
            ax += (rx * l.beside[0] + fx * l.beside[1]) * k;
            az += (rz * l.beside[0] + fz * l.beside[1]) * k;
            girth = 1;
        }
        move(l, i, age);
        return l.homes == null || homes(l, clamp01(age / (l.life * (1 - l.lifeRand * rnd(l, i, 0)))));
    }

    private static final double[] TO = new double[3];

    private boolean homes(Layer l, double u) {
        double[] h = l.homes;
        Body b = use.target;
        if (l.nth > 1 && use.shots.size() < l.nth) return false;
        HandFx.Shot s = use.shots.isEmpty() ? null : use.shots.get(Math.max(0, l.nth - 1));
        if (b == null) return true;
        boolean wide = s != null && (l.nth > 1 || Math.hypot(s.from[0] - b.x(), s.from[2] - b.z()) > b.w() * 0.5);
        double tx = wide ? s.from[0] : b.x();
        double ty = b.y() + b.h() * 0.5;
        double tz = wide ? s.from[2] : b.z();
        if (h.length > 4) {
            double k = s != null ? Math.min(BIG, s.radius / script.radius) : 1;
            tx += (rx * h[4] + fx * h[6]) * k;
            ty = (wide ? s.floor : b.y()) + h[5] * k;
            tz += (rz * h[4] + fz * h[6]) * k;
        }
        double right = l.pose == null ? 0 : key(l.pose, u, 1) * scale;
        double up = l.pose == null ? 0 : key(l.pose, u, 2) * scale;
        double on = l.pose == null ? 0 : key(l.pose, u, 3) * scale;
        double dx = tx - x - rx * right - ux * up - fx * on;
        double dy = ty - y - ry * right - uy * up - fy * on;
        double dz = tz - z - rz * right - uz * up - fz * on;
        double far = Math.max(1e-3, Math.sqrt(dx * dx + dy * dy + dz * dz));
        TO[0] = dx / far;
        TO[1] = dy / far;
        TO[2] = dz / far;
        double q = Math.pow(clamp01((u - h[0]) / Math.max(1e-3, h[1] - h[0])), h[2]) * Math.max(0, far - h[3] * scale);
        x += TO[0] * q;
        y += TO[1] * q;
        z += TO[2] * q;
        if (l.pose != null && l.draw == WAKE) {
            x += rx * right + ux * up + fx * on;
            y += ry * right + uy * up + fy * on;
            z += rz * right + uz * up + fz * on;
        }
        if (l.pose == null) {
            mx = TO[0];
            my = TO[1];
            mz = TO[2];
        }
        return true;
    }

    private static void aims(double k) {
        double ax = E[4] * TO[2] - E[5] * TO[1];
        double ay = E[5] * TO[0] - E[3] * TO[2];
        double az = E[3] * TO[1] - E[4] * TO[0];
        double n = Math.sqrt(ax * ax + ay * ay + az * az);
        if (n > 1e-4) {
            about(ax / n, ay / n, az / n, k * Math.atan2(n, E[3] * TO[0] + E[4] * TO[1] + E[5] * TO[2]));
        }
    }

    private static void toEye() {
        double vx = eye.eye[0] - x;
        double vy = eye.eye[1] - y;
        double vz = eye.eye[2] - z;
        double sx = E[4] * vz - E[5] * vy;
        double sy = E[5] * vx - E[3] * vz;
        double sz = E[3] * vy - E[4] * vx;
        double n = Math.sqrt(sx * sx + sy * sy + sz * sz);
        if (n < 1e-3) return;
        E[0] = sx / n;
        E[1] = sy / n;
        E[2] = sz / n;
    }

    private static void corners(Body b, double q) {
        double k = 0;
        double[] at = use.dashFrom;
        double[] to = use.dashTo;
        for (int i = 0; i <= use.dashVia.length; i++) {
            double[] c = i < use.dashVia.length ? use.dashVia[i] : null;
            double end = c == null ? 1 : c[0];
            double x = c == null ? to[0] : c[1];
            double y = c == null ? to[1] : c[2];
            double z = c == null ? to[2] : c[3];
            if (q <= end || c == null) {
                double s = clamp01((q - k) / Math.max(1e-3, end - k));
                ax = at[0] + (x - at[0]) * s;
                floorY = at[1] + (y - at[1]) * s + 0.03;
                ay = floorY - 0.03 + b.h() * 0.5;
                az = at[2] + (z - at[2]) * s;
                return;
            }
            k = end;
            at = new double[]{x, y, z};
        }
    }

    private static final double LATE = 0.5;
    private static final double LATE_STAGED = 2.6;

    private double before(double scale) {
        double ball = script.ball(CHARGE) * scale;
        return ball < 1.2 ? 0 : ball * 0.5 - 0.3;
    }

    private void clears(Layer l, HandFx.Shot s) {
        double ball = script.ball(SHOT) * scale;
        if (ball < 1.2 || !s.flies()) return;
        double far = MaxMoveFx.len(new double[]{ax - s.from[0], ay - s.from[1], az - s.from[2]});
        double least = before(scale);
        double pace = MaxMoveFx.len(s.vel);
        if (l.on == HEAD && far < least) {
            ax = s.from[0] + s.vel[0] / pace * least;
            ay = s.from[1] + s.vel[1] / pace * least;
            az = s.from[2] + s.vel[2] / pace * least;
        }
        ay = Math.max(ay, floorY + ball * 0.47);
    }

    private static double veils(Layer l, double w, double ex, double ez) {
        if (l.draw != RIBBON || l.ev != SHOT || w < 2 || use.user == null) return 1;
        double bx = use.user.x() - eye.eye[0];
        double bz = use.user.z() - eye.eye[2];
        double far = Math.hypot(bx, bz);
        double near = 0.25 + 0.75 * clamp01((Math.hypot(ex, ez) - w * 0.4 - 1) / 2.5);
        if (far < 1 || Math.hypot(ex, ez) > far) return near;
        return Math.min(near, 0.5 + 0.5 * clamp01((Math.abs(ex * bz - ez * bx) / far - w * 0.4) / 2));
    }

    private static double hides(Layer l, double w, double h, double ex, double ez, double far) {
        if (use.move.startsWith("flamethrower")) return 1;
        boolean up = l.draw == SPIKE || l.draw == UP;
        boolean bursts = l.ev == SPENT || l.ev == HIT;
        if (Math.max(w, h) < 1.5 && l.on != HEAD) return clamp01((far - 2.5) / 1.5);
        double edge = up ? Math.hypot(ex, ez) - w * 0.5 : far - Math.max(w, h) * 0.5;
        if (l.draw == PLANE && w > 1.5) return clamp01((edge - 2) / 1.5);
        if (l.add && !bursts || l.on == HEAD || l.ev != DASH && !bursts && l.life < 0.32 && l.draw != PLANE || Math.max(w, h) < 1.5
                || !(up || l.draw == SPRITE || l.draw == STREAK || l.draw == BOULDER || l.draw == SOLID || l.draw == PLANE || l.draw == CARD
                        || bursts && l.draw == RING))
            return 1;
        double left = l.ev == DASH ? clamp01((edge - 3.5) / 2) : clamp01((edge - 1.5) / 1.5);
        return bursts && l.life < 0.42 && l.draw != BOULDER && l.draw != PLANE && far > 2.5 ? Math.max(0.5, left) : left;
    }

    private static double stretch = 1;
    private static final double JOINS = 1.6;

    private static double out(Body from, Body to) {
        return Math.hypot(to.x() - from.x(), to.z() - from.z()) - from.front(0.5, 0.25);
    }

    private static void aim(double[] v) {
        double n = v == null ? 0 : Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        if (n > 1e-6 && use.from.equals("palm")) {
            down(v, n);
            return;
        }
        if (n > 1e-6 && Math.abs(v[1]) < 0.9 * n) {
            fx = v[0] / n;
            fy = v[1] / n;
            fz = v[2] / n;
        } else {
            Body b = use.stand != null ? use.stand : use.user;
            Body to = use.target;
            boolean runs = use.boss && use.dashFrom != null && use.dashTo != null && now >= use.dashAt
                    && Math.hypot(use.dashTo[0] - use.dashFrom[0], use.dashTo[2] - use.dashFrom[2]) > 1;
            double dx = runs ? use.dashTo[0] - use.dashFrom[0] : (to != null ? to.x() : use.spot == null ? b.x() : use.spot[0]) - b.x();
            double dz = runs ? use.dashTo[2] - use.dashFrom[2] : (to != null ? to.z() : use.spot == null ? b.z() + 1 : use.spot[2]) - b.z();
            double m = Math.hypot(dx, dz);
            if (use.behind && placed != null && placed.ev != CHARGE) m = -m;
            fx = Math.abs(m) < 1e-4 ? 0 : dx / m;
            fy = 0;
            fz = Math.abs(m) < 1e-4 ? 1 : dz / m;
        }
        sides();
    }

    private static boolean blows(Layer l, HandFx.Use u) {
        return l.ev == FALL && l.wears != null && l.wears[1] > 0 && u.staged && u.dashFrom != null && u.dashTo != null;
    }

    private static double[] past(Body target) {
        double x = target.x() - use.dashFrom[0];
        double z = target.z() - use.dashFrom[2];
        double n = Math.max(1e-3, Math.hypot(x, z));
        double side = ((use.dashTo[2] - use.dashFrom[2]) * x - (use.dashTo[0] - use.dashFrom[0]) * z) / n;
        return Math.abs(side) > target.w() / 2 ? new double[]{-z / n * side, x / n * side} : new double[2];
    }

    private void before(Layer l, Body w) {
        Body u = use.user;
        double gx = w.x() - use.dashFrom[0];
        double gz = w.z() - use.dashFrom[2];
        double n = Math.max(1e-3, Math.hypot(gx, gz));
        double on = l.oz * (l.limit > 0 ? Math.min(scale, l.limit) : scale);
        gx /= n;
        gz /= n;
        double px = ax + gx * on;
        double pz = az + gz * on;
        double dx = eye.eye[0] - px;
        double dy = eye.eye[1] - ay;
        double dz = eye.eye[2] - pz;
        double far = Math.max(1e-3, Math.sqrt(dx * dx + dy * dy + dz * dz));
        dx /= far;
        dy /= far;
        dz /= far;
        double out = (Math.abs(dx) + Math.abs(dz)) * w.w() * 0.6 + Math.abs(dy) * w.h() * 0.4 + 0.3;
        double least = 1e9;
        double most = 0;
        for (double[] p : l.limb) {
            double x = u.x() + (-gz * p[0] + gx * p[2]) * u.h() - px;
            double y = u.y() + p[1] * u.h() - ay;
            double z = u.z() + (gx * p[0] + gz * p[2]) * u.h() - pz;
            double near = x * dx + y * dy + z * dz;
            least = Math.min(least, near);
            most = Math.max(most, near);
        }
        out = Math.min(least - 0.12 > out ? least - 0.12 : Math.max(out, most + 0.25), far * 0.5);
        ax += dx * out;
        ay += dy * out;
        az += dz * out;
    }

    private static boolean dive() {
        if (use.dashFrom == null || use.dashTo == null) return false;
        double x = use.dashTo[0] - use.dashFrom[0];
        double y = use.dashTo[1] - use.dashFrom[1];
        double z = use.dashTo[2] - use.dashFrom[2];
        double flat = Math.hypot(x, z);
        if (y > -DIVES || -y < 0.5 * flat) return false;
        aim(null);
        if (flat < 0.05 * -y) {
            x = fx * 0.05 * -y;
            z = fz * 0.05 * -y;
        }
        double n = Math.sqrt(x * x + y * y + z * z);
        fx = x / n;
        fy = y / n;
        fz = z / n;
        sides();
        return true;
    }

    private static final double DIVES = 3;

    private static void down(double[] v, double n) {
        aim(null);
        double x = v[0] / n;
        double y = v[1] / n;
        double z = v[2] / n;
        double on = rx * x + rz * z;
        double a = rx - x * on;
        double b = -y * on;
        double c = rz - z * on;
        double m = Math.max(1e-6, Math.sqrt(a * a + b * b + c * c));
        fx = x;
        fy = y;
        fz = z;
        rx = a / m;
        ry = b / m;
        rz = c / m;
        ux = ry * fz - rz * fy;
        uy = rz * fx - rx * fz;
        uz = rx * fy - ry * fx;
    }

    private static void sides() {
        double h = Math.hypot(fx, fz);
        rx = -fz / h;
        ry = 0;
        rz = fx / h;
        ux = ry * fz - rz * fy;
        uy = rz * fx - rx * fz;
        uz = rx * fy - ry * fx;
    }

    private void move(Layer l, int i, double age) {
        double u1 = rnd(l, i, 1);
        double u2 = rnd(l, i, 2);
        double u3 = rnd(l, i, 3);
        double lx = 0;
        double ly = 0;
        double lz = 0;
        double dx;
        double dy = 0;
        double dz;
        double ang = 2 * Math.PI * u1;
        if (l.vol == 2 && l.n > 1) ang = 2 * Math.PI * ((i % l.n) + 0.35 * u1) / l.n;
        dx = Math.cos(ang);
        dz = Math.sin(ang);
        switch (l.vol) {
            case 1, 2 -> {
                lx = dx * l.rx;
                lz = dz * l.rz;
                ly = (u2 * 2 - 1) * l.ry;
            }
            case 3 -> {
                double q = Math.sqrt(u3);
                lx = dx * l.rx * q;
                lz = dz * l.rz * q;
                ly = (u2 * 2 - 1) * l.ry;
            }
            case 10 -> {
                lx = (u1 * 2 - 1) * l.rx;
                ly = (u2 * 2 - 1) * l.ry;
                lz = (u3 * 2 - 1) * l.rz;
            }
            case 20 -> {
                int arm = i % 5;
                int m = Math.max(1, l.n / 5);
                double q = (i / 5 + 0.6) / m * ARM_LEN[arm];
                dx = Math.cos(ARM[arm]);
                dy = Math.sin(ARM[arm]);
                dz = 0;
                lx = dx * q * l.rx;
                ly = dy * q * l.rx;
            }
            case 22 -> {
                double a = 2 * Math.PI * (i % l.per) / l.per + (i / l.per) * l.helix;
                dx = Math.cos(a);
                dy = Math.sin(a);
                dz = 0;
                lx = dx * l.rx;
                ly = dy * l.rx;
            }
            case 23 -> {
                double a = 2 * Math.PI * (l.phase + (double) (i % l.n) / l.n);
                dx = Math.cos(a);
                dz = Math.sin(a);
                lx = dx * l.rx;
                lz = dz * l.rz;
            }
            case 24 -> {
                double a = 2 * Math.PI * (l.phase + (double) (i % l.n) / l.n);
                dx = Math.cos(a);
                dy = Math.sin(a);
                dz = 0;
                lx = dx * l.rx;
                ly = dy * l.rx;
            }
            case 21 -> {
                dy = dz;
                dz = 0;
                lx = dx * l.rx;
                ly = dy * l.rx;
            }
            default -> {
                double h = u2 * 2 - 1;
                double q = Math.sqrt(1 - h * h);
                dx *= q;
                dz *= q;
                dy = h;
                double c = l.vol == 7 ? Math.cbrt(u3) : 1;
                lx = dx * l.rx * c;
                ly = dy * l.ry * c;
                lz = dz * l.rz * c;
            }
        }
        double v = l.even ? 1 : 1 - 0.3 * rnd(l, i, 4);
        double wx = l.dx;
        double wy = l.dy;
        double wz = l.dz;
        if (l.spread > 0) {
            double len = Math.sqrt(wx * wx + wy * wy + wz * wz);
            wx += (rnd(l, i, 5) - 0.5) * 2 * l.spread * len;
            wy += (rnd(l, i, 6) - 0.5) * 2 * l.spread * len;
            wz += (rnd(l, i, 7) - 0.5) * 2 * l.spread * len;
        }
        double vx = (dx * l.speed + wx) * v;
        double vy = (dy * l.speed + wy) * v;
        double vz = (dz * l.speed + wz) * v;
        double f = age * FPS;
        boolean free = l.air >= 0.9999;
        double decay = free ? 1 : Math.pow(l.air, f);
        double run = free ? f : (1 - decay) / (1 - l.air);
        double fall = l.gravity == 0 ? 0 : l.gravity * (free ? 0.5 * f * f : (f - run) / (1 - l.air));
        double gx = vx * decay;
        double gy = vy * decay;
        double gz = vz * decay;
        lx = lx + vx * run;
        ly = ly + vy * run;
        lz = lz + vz * run;
        if (l.orbit != 0) {
            double a = l.orbit * age;
            double c = Math.cos(a);
            double n = Math.sin(a);
            double w = l.orbit / FPS;
            if (l.vol == 21 || l.vol == 22 || l.vol == 24) {
                double q = lx * c - ly * n;
                ly = lx * n + ly * c;
                lx = q;
                gx = -ly * w;
                gy = lx * w;
            } else {
                double q = lx * c - lz * n;
                lz = lx * n + lz * c;
                lx = q;
                gx = -lz * w;
                gz = lx * w;
            }
        }
        lx *= girth;
        lz *= girth;
        lx += l.ox;
        ly += l.oy * (l.grows ? girth : 1);
        lz = lz * stretch + l.oz + (use.battle && use.dashTo != null ? l.ran : 0);
        x = ax + (rx * lx + ux * ly + fx * lz) * scale;
        y = ay + (ry * lx + uy * ly + fy * lz) * scale - fall * scale;
        z = az + (rz * lx + uz * ly + fz * lz) * scale;
        if (gx * gx + gy * gy + gz * gz < 1e-12) {
            gx = dx;
            gy = dy;
            gz = dz;
        }
        mx = rx * gx + ux * gy + fx * gz;
        my = ry * gx + uy * gy + fy * gz - (l.gravity == 0 ? 0 : l.gravity * (free ? f : run));
        mz = rz * gx + uz * gy + fz * gz;
        double n = Math.sqrt(mx * mx + my * my + mz * mz);
        mx /= n;
        my /= n;
        mz /= n;
        if (l.fallFrom > 0 && !rides(l)) {
            double q = clamp01(age / (l.life * (1 - l.lifeRand * rnd(l, i, 0))));
            y += ((use.target == null ? 2 : use.target.h()) + l.fallFrom * scale) * (1 - Math.pow(q, l.haste));
            mx = mz = 0;
            my = -1;
            if (l.slant > 0) {
                double back = l.slant * ((use.target == null ? 2 : use.target.h()) + l.fallFrom * scale) * (1 - Math.pow(q, l.haste));
                double m = Math.sqrt(1 + l.slant * l.slant);
                x -= fx * back;
                z -= fz * back;
                mx = fx * l.slant / m;
                mz = fz * l.slant / m;
                my = -1 / m;
            }
            if (l.onto && use.target != null && !use.boss) y -= use.target.h() * BACK * (1 - Math.pow(q, l.haste));
        }
        if (l.floor && y < floorY + 0.08 * scale) y = floorY + 0.08 * scale;
    }

    private static double key(double[][] k, double t, int c) {
        if (t <= k[0][0]) return k[0][c];
        for (int i = 1; i < k.length; i++) {
            if (t <= k[i][0]) return k[i - 1][c] + (k[i][c] - k[i - 1][c]) * (t - k[i - 1][0]) / Math.max(1e-6, k[i][0] - k[i - 1][0]);
        }
        return k[k.length - 1][c];
    }

    private static final double ARMS = 0.3;

    private static double texel(Layer l) {
        if (l.piece == null) return TEXEL;
        if (l.draw == TUBE || l.draw == WAKE)
            return full > BIG && !l.fine || !l.thin && l.w * l.wide * full * wider(l) > WIDE_TUBE ? 2 * TEXEL : TEXEL;
        double most = l.most * full * wider(l) * (use.boss ? l.foe : 1) * (l.draw == QUAD ? 0.5 : 1);
        double its = TEXEL / l.cut;
        return full > BIG && !l.fine || l.draw != BEAM && l.draw != BAND && most / its > l.piece.largest * 1.2 ? 2 * its : its;
    }

    private static double wider(Layer l) {
        return l.grows || l.draw == BAND || l.draw == QUAD || l.draw == FLAT || l.draw == TUBE ? girth : 1;
    }

    private static boolean on(Layer l, HandFx.Use u) {
        if (l.fight && u.ordinary() || l.on == FIELD && !u.ordinary()) return false;
        if (l.turn > 0 ? l.turn != u.part : l.turn < 0 && (-l.turn & u.part) != 0) return false;
        return !u.apart || own(l) || l.ev != CHARGE && l.ev != RELEASE;
    }

    private boolean within(double ex, double ez) {
        double ox = x - ax;
        double oz = z - az;
        double on = ox * fx + oz * fz;
        double by = ox * fz - oz * fx;
        return Math.abs(on) > Math.abs(by) ? (ex * fx + ez * fz) * on > 0 : (ex * fz - ez * fx) * by > 0;
    }

    private static boolean own(Layer l) {
        return l.turn == 2 || l.turn == -1;
    }

    private static final double FOLLOWS = 0.12;

    private double inFront(double w) {
        Body b = use.own != null ? use.own : use.user;
        double to = Math.atan2(eye.eye[2] - b.z(), eye.eye[0] - b.x());
        if (use.viewed < 0 || now < use.viewed) {
            use.view = to;
        } else if (now > use.viewed) {
            use.view += Math.IEEEremainder(to - use.view, 2 * Math.PI) * (1 - Math.exp((use.viewed - now) / FOLLOWS));
        }
        use.viewed = now;
        double c = Math.cos(use.view);
        double s = Math.sin(use.view);
        double ox = x - b.x();
        double oz = z - b.z();
        double near = ox * c + oz * s;
        double aside = Math.abs(ox * s - oz * c);
        return eased((near + 0.22 * scale) / (0.3 * scale)) * (1 - eased((aside - b.w() * 0.65 - w * 0.2) / (w * 0.4)));
    }

    private static double eased(double t) {
        t = clamp01(t);
        return t * t * (3 - 2 * t);
    }

    private void bomb(double size, double age) {
        HandFx.Shot s = use.shots.isEmpty() ? null : use.shots.getFirst();
        double q = 0;
        if (use.dropped >= 0) {
            size *= 1 - clamp01((now - use.dropped) / DROPS);
        } else if (s != null) {
            double falls = (s.spent >= 0 ? s.spent - s.at : s.life);
            if (now >= s.at + falls) return;
            q = clamp01((now - s.at + SINKS) / (falls + SINKS));
            x += (s.from[0] + s.vel[0] * falls - x) * q * q;
            y += (s.from[1] + s.vel[1] * falls - y) * q * q;
            z += (s.from[2] + s.vel[2] * falls - z) * q * q;
        }
        if (size > 0.02) models.bomb(x, y, z, size, now, age, eased((q - 0.35) / 0.4));
    }

    private void piece(Layer l, int i, double age, double u, double life, double fade, HandFx.Shot s) {
        if (l.below && eye.eye[1] >= y) return;
        solid = l.solid;
        double ex = x - eye.eye[0];
        double ey = y - eye.eye[1];
        double ez = z - eye.eye[2];
        if (l.inside && !within(ex, ez)) return;
        double far = Math.sqrt(ex * ex + ey * ey + ez * ez);
        double a = fade * soft * closing * (l.alpha == null ? 1 : key(l.alpha, u, 1));
        double left = l.fade > 0 && !l.hold && age > life ? clamp01(1 - (age - life) / l.fade) : 1;
        boolean shrinks = l.draw == BOULDER || l.draw == SPIKE;
        if (!shrinks) a *= left;
        if (l.draw != FLAT && l.draw != BEAM && l.draw != QUAD && l.draw != SHEET && l.draw != RIBBON && l.draw != TUBE && l.draw != WAKE) {
            a *= l.draw == CREST
                    ? clamp01((Math.abs(ex * fx + ez * fz) / Math.max(1e-6, Math.hypot(fx, fz))
                            + Math.max(0, Math.abs(ex * rx + ez * rz) - l.w * scale * 0.5) - MaxMoveFx.NEAR_EYE) / CREST_FADE)
                    : clamp01((far - MaxMoveFx.NEAR_EYE) / MaxMoveFx.NEAR_FADE);
        }
        a = quarter(a - 0.02);
        if (a <= 0) return;
        double grown = l.on == STRUCK && l.wears == null && scale > 1 ? Math.sqrt(scale) : scale;
        double big = grown * (use.boss ? l.foe : 1) * (1 - l.sizeRand * rnd(l, i, 8));
        double w = l.w * big * wider(l);
        double h = l.h * big * (l.grows ? girth : 1);
        double rise = 1;
        double px = texel(l);
        if (l.size != null) {
            w *= key(l.size, u, 1);
            if (l.draw == SPIKE) {
                rise = key(l.size, u, 2);
            } else {
                h *= key(l.size, u, 2);
            }
        }
        if (shrinks && l.draw == SPIKE) {
            rise *= left;
        } else if (shrinks) {
            w *= left;
            h *= left;
        }
        if (l.yields > 0) {
            double k = 1 - inFront(w) * (1 - clamp01((ay + l.yields * scale * script.height - y) / h));
            w *= k;
            h *= k;
            if (h < 1.5 * px) return;
        }
        if (w <= 0.01 || h <= 0.01 || rise <= 0.01) return;
        if (l.draw == MODEL) {
            if (models == null || a < 0.5) return;
            if (l.model.equals(BOMB)) {
                bomb(w, age);
                return;
            }
            Body to = use.target;
            double tx = to == null ? fx : to.x() - x;
            double tz = to == null ? fz : to.z() - z;
            models.draw(new Standing(use, l, i), l.model, x, y, z, tx, tz, w, h, age);
            return;
        }
        int tint = l.col[l.col.length == 1 ? 0 : (int) (rnd(l, i, 10) * l.col.length)];
        if (tint < 0) tint = typed(tint);
        if (l.add && l.draw == SPRITE) {
            double k = Math.min(1, 2 * GLOW_MOST * far / Math.max(w, h));
            w *= k;
            h *= k;
        }
        if (l.fit && Math.max(w, h) > FIT_MOST * far) {
            double k = FIT_MOST * far / Math.max(w, h);
            w *= k;
            h *= k;
        }
        if (l.share > 0 && Math.max(w, h) > l.share * scale * far) {
            double k = l.share * scale * far / Math.max(w, h);
            a = quarter(a * clamp01((k - 0.5) / 0.3) - 0.02);
            if (a <= 0) return;
            w *= k;
            h *= k;
        }
        if (use.boss) {
            a = quarter(a * hides(l, w, h, ex, ez, far) * veils(l, w, ex, ez) - 0.02);
            if (a <= 0) return;
        }
        if (l.clear && use.boss && far < CLEAR_FROM) {
            a = quarter(a * part(l, i, w, h, ex, ey, ez, far) - 0.02);
            if (a <= 0) return;
            ex = x - eye.eye[0];
            ey = y - eye.eye[1];
            ez = z - eye.eye[2];
        }
        if (l.ply) {
            double k = 0.02 * (i % 16) / far;
            x -= ex * k;
            y -= ey * k;
            z -= ez * k;
        }
        drawing = l;
        Piece q = l.piece;
        double r9 = rnd(l, i, 9);
        int frame = q.n <= 1 ? 0
                : q.fps > 0 ? Math.floorMod((int) Math.floor(age * q.fps + r9 * q.n), q.n)
                        : Math.min(q.n - 1, (int) ((l.open > 0 ? age / l.open : u) * q.n));
        int argb = (int) Math.round(255 * a) << 24 | tint & 0xFFFFFF;
        double turn = l.rot * (rnd(l, i, 11) * 2 - 1) + l.spin * age * (!l.same && rnd(l, i, 12) < 0.5 ? -1 : 1);
        switch (l.draw) {
            case SPRITE -> {
                int step = Math.floorMod((int) Math.floor(turn / STEP), 16) + (l.quarter ? 4 * (int) (4 * r9) : 0) + l.tilt;
                if (l.set == OWN) {
                    stands(l, i, 0);
                    System.arraycopy(AR, 0, E, 0, 3);
                    System.arraycopy(AU, 0, E, 3, 3);
                    right = up = null;
                    turned = behind ? -1 : 1;
                    across = l.side && across() > 0 ? -1 : 1;
                    bent(l, q, frame, Math.max(w, h), px, COS16[step & 15], COS16[step + 12 & 15], argb);
                    turned = across = 1;
                    return;
                }
                if (l.set > 0) {
                    for (int k = 0; k < (l.set == CROSSED ? 2 : 1); k++) {
                        stands(l, i, k);
                        card(q, q.pick(Math.max(w, h) / px), frame, step & 15, px, x, y, z, 0, argb, l.add);
                    }
                    right = up = null;
                    return;
                }
                across = l.side && across() > 0 ? -1 : 1;
                card(q, q.pick(Math.max(w, h) / px), frame, step & 15, px, x, y, z, 0, argb, l.add);
                across = 1;
            }
            case STREAK -> {
                if (l.set > 0 || use.boss && l.ev == DASH && l.on == TRAIL) {
                    streaked(q, frame, w, h, px, argb, l.mid, l.add);
                    return;
                }
                double[] r = eye.right;
                double[] v = eye.up;
                double across = mx * r[0] + my * r[1] + mz * r[2];
                double up = mx * v[0] + my * v[1] + mz * v[2];
                double flat = Math.hypot(across, up);
                if (l.mid) {
                    if (use.boss && (l.ev == DASH || l.ev == SHOT && l.on == FRONT) && flat < 0.6 * Math.sqrt(mx * mx + my * my + mz * mz))
                        return;
                    card(q, q.pick(Math.max(w, h) / px), frame,
                            flat < 0.05 ? 0 : Math.floorMod((int) Math.round(Math.atan2(across, up) / STEP), 16), px, x, y, z, 0, argb,
                            l.add);
                    return;
                }
                int step = flat < 0.15 ? 0 : Math.floorMod((int) Math.round(Math.atan2(across, up) / STEP), 16);
                card(q, q.pick(Math.max(Math.min(w, h), h * Math.max(0.35, flat)) / px), frame, step, px, x, y, z, flat < 0.15 ? 0 : 0.5,
                        argb, l.add);
            }
            case UP -> {
                double n = Math.hypot(ex, ez);
                if (n < 1e-6) return;
                int k = q.pick(h / px);
                double hw = q.w[k] * px * 0.5;
                double hh = q.h[k] * px * 0.5;
                uv(q, k, frame, 0, 0, q.w[k], q.h[k]);
                if (l.set > 0) {
                    for (int c = 0; c < 2; c++) {
                        stands(l, i, c);
                        quad(x, y + hh, z, AR[0] * hw, 0, AR[2] * hw, 0, hh, 0, argb, l.add);
                    }
                    right = up = null;
                    return;
                }
                if (l.flip && rnd(l, i, 15) < 0.5) uv(q, k, frame, q.w[k] - 0.02, 0, 0.02, q.h[k]);
                double lean = l.lean * (2 * rnd(l, i, 16) - 1);
                double c = Math.cos(lean);
                double o = Math.sin(lean);
                double sx = -ez / n;
                double sz = ex / n;
                quad(x + sx * o * hh, y + c * hh, z + sz * o * hh, sx * c * hw, -o * hw, sz * c * hw, sx * o * hh, c * hh, sz * o * hh,
                        argb, l.add);
            }
            case FLAT -> {
                int k = q.pick(w / px);
                int step = Math.floorMod((int) Math.floor(turn / (Math.PI / 2)), 4);
                double hw = q.w[k] * px * 0.5;
                double c = COS4[step] * hw;
                double n = COS4[step + 3 & 3] * hw;
                uv(q, k, frame, 0, 0, q.w[k], q.h[k]);
                quad(Math.round(x / px) * px, y + 0.004 * (i % 8) + (use.boss && s != null ? 0.006 * (s.id & 7) : 0),
                        Math.round(z / px) * px, c, 0, n, -n, 0, c, argb, l.add);
            }
            case RING -> ring(l, q, frame, w, px, ex / far, ey / far, ez / far, turn, argb);
            case BAND -> band(l, q, frame, w, h, px, argb);
            case BOULDER -> {
                if (l.set > 0) {
                    great(q, w / BoulderShape.ROCK, s, argb);
                } else {
                    boulder(l, q, i, w * 0.5, px, turn, age, argb);
                }
            }
            case SPIKE -> spike(l, q, i, w * 0.5, h, px, rise, argb);
            case BEAM -> beam(l, q, frame, i, w * 0.5, px, age, argb, s);
            case QUAD -> quarters(q, frame, w * 0.5, px, argb, l.add);
            case CREST -> crest(l, frame, w, px, u, age, argb, s);
            case HELD -> held(l, q, frame, u, h, px, argb);
            case PLANE -> plane(l, q, frame, i, u, Math.max(w, h), px, turn + l.tilt * STEP, argb);
            case CARD -> loose(l, q, frame, i, u, Math.max(w, h), px, turn + l.tilt * STEP, argb);
            case SOLID -> solid(l, q, frame, i, u, Math.max(w, h), px, turn + l.tilt * STEP, argb);
            case WAKE -> wake(l, q, frame, w, h * stretch, px, age, argb);
            case TUBE -> tube(l, q, frame, i, u, w * 0.5, h, px, turn, age, argb, s);
            case RIBBON -> ribbon(l, q, frame, i, u, h, px, age, argb);
            case SHEET -> {
                int k = q.pick(h / px);
                double hw = q.w[k] * px * 0.5;
                double hl = q.h[k] * px * 0.5;
                double n = Math.max(1e-6, Math.hypot(fx, fz));
                double sx = fx / n;
                double sz = fz / n;
                uv(q, k, frame, 0, 0, q.w[k], q.h[k]);
                quad(x, y + 0.01, z, -sz * hw, 0, sx * hw, sx * hl, 0, sz * hl, argb, l.add);
            }
            default -> {
            }
        }
    }

    private static double part(Layer l, int i, double w, double h, double ex, double ey, double ez, double far) {
        double near = clamp01((CLEAR_FROM - far) / CLEAR_OVER);
        double[] r = eye.right;
        double[] v = eye.up;
        double on = ex * r[0] + ey * r[1] + ez * r[2];
        double up = ex * v[0] + ey * v[1] + ez * v[2];
        double off = Math.hypot(on, up);
        double open = CLEAR * Math.sqrt(Math.max(0, far * far - off * off));
        double half = Math.max(w, h) * 0.5;
        if (l.draw == RING) return half - off > open ? 1 : 1 - near;
        if (l.draw == QUAD || l.draw == FLAT) return 1;
        if (off - half * 0.8 >= open) return 1;
        if (l.on == HEAD || l.add) return 1 - near;
        double push = (open + half * 0.8 - off) * near;
        double c;
        double s;
        if (off < 1e-3) {
            c = Math.cos(i * 2.4);
            s = Math.sin(i * 2.4);
        } else {
            c = on / off;
            s = up / off;
        }
        x += (r[0] * c + v[0] * s) * push;
        y += (r[1] * c + v[1] * s) * push;
        z += (r[2] * c + v[2] * s) * push;
        return 1 - 0.5 * near;
    }

    static final int ACROSS = 1;
    static final int CROSSED = 2;
    static final int OWN = 3;
    private static final double OWN_TURN = Math.toRadians(35);
    private static final double[] AR = new double[3];
    private static final double[] AU = new double[3];
    private static double[] right, up;
    private static boolean solid;
    private static boolean behind;
    private static final double[] COS16 = new double[16];

    static {
        for (int i = 0; i < 16; i++) {
            COS16[i] = Math.cos(i * STEP);
        }
    }

    private static void stands(Layer l, int i, int which) {
        double flat = Math.hypot(fx, fz);
        double nx = flat < 0.05 ? 0 : fx / flat;
        double ny = 0;
        double nz = flat < 0.05 ? 1 : fz / flat;
        if (l.set == ACROSS) {
            nx = fx;
            ny = fy;
            nz = fz;
        } else {
            if (l.set == OWN) {
                double[] seen = seen(l, nx, nz);
                nx = seen[0];
                nz = seen[1];
                double away = fx * nz - fz * nx < 0 ? -l.aside : l.aside;
                x += (nx * l.near + nz * away) * scale * wider(l);
                z += (nz * l.near - nx * away) * scale * wider(l);
            }
            double a = l.set == CROSSED ? which * Math.PI / 2 : l.n == 1 && l.every == 0 ? 0 : OWN_TURN * (2 * rnd(l, i, 13) - 1);
            double c = Math.cos(a);
            double s = Math.sin(a);
            double n = nx * c - nz * s;
            nz = nx * s + nz * c;
            nx = n;
        }
        behind = (eye.eye[0] - x) * nx + (eye.eye[1] - y) * ny + (eye.eye[2] - z) * nz < 0;
        if (behind) {
            nx = -nx;
            ny = -ny;
            nz = -nz;
        }
        double vx = -nx * ny;
        double vy = 1 - ny * ny;
        double vz = -nz * ny;
        double m = Math.sqrt(vx * vx + vy * vy + vz * vz);
        if (m < 0.05) {
            vx = m = 1;
            vy = vz = 0;
        }
        AU[0] = vx / m;
        AU[1] = vy / m;
        AU[2] = vz / m;
        AR[0] = AU[1] * nz - AU[2] * ny;
        AR[1] = AU[2] * nx - AU[0] * nz;
        AR[2] = AU[0] * ny - AU[1] * nx;
        right = AR;
        up = AU;
    }

    private static double[] seen(Layer l, double nx, double nz) {
        double[] seen = use.seen[l.on];
        if (seen == null) {
            double sx = eye.eye[0] - x;
            double sz = eye.eye[2] - z;
            double m = Math.hypot(sx, sz);
            use.seen[l.on] = seen = m < 0.1 ? new double[]{nx, nz} : new double[]{sx / m, sz / m};
        }
        return seen;
    }

    private static void show(Layer l) {
        double nx = E[1] * E[5] - E[2] * E[4];
        double nz = E[0] * E[4] - E[1] * E[3];
        if (Math.hypot(nx, nz) < 0.1) return;
        double[] seen = seen(l, nx, nz);
        double a = Math.atan2(nz * seen[0] - nx * seen[1], nx * seen[0] + nz * seen[1]);
        if (Math.abs(a) > Math.PI / 2) a -= Math.signum(a) * Math.PI;
        about(0, 1, 0, Math.max(-l.toward, Math.min(l.toward, a)));
    }

    private static void streaked(Piece q, int frame, double w, double h, double px, int argb, boolean mid, boolean add) {
        double m = Math.sqrt(mx * mx + my * my + mz * mz);
        double ax = m < 1e-4 ? 0 : mx / m;
        double ay = m < 1e-4 ? 1 : my / m;
        double az = m < 1e-4 ? 0 : mz / m;
        double sx = ay * fz - az * fy;
        double sy = az * fx - ax * fz;
        double sz = ax * fy - ay * fx;
        double n = Math.sqrt(sx * sx + sy * sy + sz * sz);
        if (n < 0.1) {
            sx = -az;
            sy = 0;
            sz = ax;
            n = Math.hypot(sx, sz);
            if (n < 1e-4) sx = n = 1;
        }
        sx /= n;
        sy /= n;
        sz /= n;
        int k = q.pick(h / px);
        double hw = q.w[k] * px * 0.5;
        double hh = q.h[k] * px * 0.5;
        double on = mid ? 0 : hh;
        double bx = ay * sz - az * sy;
        double by = az * sx - ax * sz;
        double bz = ax * sy - ay * sx;
        uv(q, k, frame, 0, 0, q.w[k], q.h[k]);
        quad(x + ax * on, y + ay * on, z + az * on, sx * hw, sy * hw, sz * hw, ax * hh, ay * hh, az * hh, argb, add);
        quad(x + ax * on, y + ay * on, z + az * on, bx * hw, by * hw, bz * hw, ax * hh, ay * hh, az * hh, argb, add);
    }

    private static void card(Piece q, int k, int frame, int step, double px, double cx, double cy, double cz, double lift, int argb,
            boolean add) {
        int cut = q.dirs == 4 ? step & 3 : 0;
        int quart = step >> 2 & 3;
        double[] r = right != null ? right : eye.right;
        double[] v = up != null ? up : eye.up;
        double c = COS4[quart];
        double n = COS4[quart + 3 & 3];
        double hw = q.w[k] * px * 0.5;
        double hh = q.h[k] * px * 0.5;
        double rx = r[0] * across;
        double ry = r[1] * across;
        double rz = r[2] * across;
        double ux = v[0] * c + rx * n;
        double uy = v[1] * c + ry * n;
        double uz = v[2] * c + rz * n;
        double sx = rx * c - v[0] * n;
        double sy = ry * c - v[1] * n;
        double sz = rz * c - v[2] * n;
        if (lift != 0) {
            double a = step * STEP;
            double lc = Math.cos(a) * 2 * lift * hh;
            double ls = Math.sin(a) * 2 * lift * hh;
            cx += v[0] * lc + r[0] * ls;
            cy += v[1] * lc + r[1] * ls;
            cz += v[2] * lc + r[2] * ls;
        }
        uv(q, k, cut * q.n + frame, 0, 0, q.w[k], q.h[k]);
        quad(cx, cy, cz, sx * hw, sy * hw, sz * hw, ux * hh, uy * hh, uz * hh, argb, add);
    }

    private static void ring(Layer l, Piece q, int frame, double w, double px, double dx, double dy, double dz, double turn, int argb) {
        double nx = fx;
        double ny = fy;
        double nz = fz;
        double d = nx * dx + ny * dy + nz * dz;
        boolean other = d < 0;
        if (other) {
            nx = -nx;
            ny = -ny;
            nz = -nz;
            d = -d;
        }
        if (d < FACING && l.set == 0) {
            double k = FACING - d;
            nx += dx * k * 1.5;
            ny += dy * k * 1.5;
            nz += dz * k * 1.5;
            double m = Math.sqrt(nx * nx + ny * ny + nz * nz);
            nx /= m;
            ny /= m;
            nz /= m;
        }
        double vx = -nx * ny;
        double vy = 1 - ny * ny;
        double vz = -nz * ny;
        double m = Math.sqrt(vx * vx + vy * vy + vz * vz);
        if (m < 0.05) {
            vx = 1;
            vy = vz = 0;
            m = 1;
        }
        vx /= m;
        vy /= m;
        vz /= m;
        int k = q.pick(w / px);
        double half = q.w[k] * px * 0.5;
        uv(q, k, frame, 0, 0, q.w[k], q.h[k]);
        double wx = vy * nz - vz * ny;
        double wy = vz * nx - vx * nz;
        double wz = vx * ny - vy * nx;
        int step = l.set == 0 ? 0 : Math.floorMod((int) Math.floor(turn / STEP) * (other ? -1 : 1), 16);
        double c = COS16[step] * half;
        double n = COS16[step + 12 & 15] * half;
        quad(x, y, z, wx * c - vx * n, wy * c - vy * n, wz * c - vz * n, vx * c + wx * n, vy * c + wy * n, vz * c + wz * n,
                near(argb, x, y, z), l.add);
    }

    private static void band(Layer l, Piece q, int frame, double r, double h, double px, int argb) {
        int n = l.seg;
        int wide = Math.max(1, (int) Math.round(2 * r * Math.tan(Math.PI / n) / px));
        int tall = Math.max(1, Math.min(q.h[0], (int) Math.round(h / px)));
        double half = wide * px * 0.5;
        double rr = half / Math.tan(Math.PI / n);
        double hh = tall * px * 0.5;
        for (int i = 0; i < n; i++) {
            double a = 2 * Math.PI * i / n;
            double c = Math.cos(a);
            double o = Math.sin(a);
            double cx = x + c * rr;
            double cz = z + o * rr;
            int col = near(argb, cx, y, cz);
            if (col >>> 24 == 0) continue;
            for (int at = 0; at < wide; at += q.w[0]) {
                int run = Math.min(q.w[0], wide - at);
                int from = (i * wide + at) % q.w[0];
                double mid = (at + run * 0.5) * px - half;
                uv(q, 0, frame, from, 0, from + run, tall);
                quad(cx - o * mid, y, cz + c * mid, -o * run * px * 0.5, 0, c * run * px * 0.5, 0, hh, 0, col, l.add);
            }
        }
    }

    private static int typed(int which) {
        int t = use.type;
        return switch (which) {
            case TYPE_MAIN -> HandFx.main(t);
            case TYPE_LIGHT -> HandFx.light(t);
            case TYPE_DARK -> HandFx.dark(t);
            default -> MaxMoveFx.mixRgb(HandFx.dark(t), 0, 0.6);
        };
    }

    private void crest(Layer l, int frame, double w, double px, double u, double age, int argb, HandFx.Shot s) {
        double n = Math.max(1e-6, Math.hypot(fx, fz));
        double sx = fx / n;
        double sz = fz / n;
        double shown = l.rise == null ? 1 : key(l.rise, u, 1);
        int k = l.piece.pick(w / px);
        int cols = l.piece.w[k];
        int tall = l.piece.h[k];
        double bend = l.tip == null ? 0 : key(l.tip, u, 1);
        if (script.roll && l.ev == SPENT && s != null) {
            for (Layer o : script.layers) {
                if (o.draw == CREST && o.ev == SHOT) {
                    double had = key(o.tip, Math.min(1, (s.end() - s.at) / o.life), 1);
                    bend = had + (bend - had) * u * (2 - u);
                }
            }
        }
        double q = bend < 1 ? bend : bend - 1;
        double[] from = bend < 1 ? BEND[0] : BEND[1];
        double[] to = bend < 1 ? BEND[1] : BEND[2];
        NET_UP[0] = 0;
        NET_ON[0] = FOOT_AHEAD * Math.min(1, bend);
        for (int r = 0; r < ROWS; r++) {
            double lean = Math.toRadians(from[r] + (to[r] - from[r]) * q);
            double part = ROW[r + 1] - ROW[r];
            NET_UP[r + 1] = NET_UP[r] + Math.cos(lean) * part;
            NET_ON[r + 1] = NET_ON[r] + Math.sin(lean) * part;
        }
        for (int side = -1; side <= 1; side += 2) {
            double across = 0;
            double back = 0;
            for (int i = 0; i < PANELS; i++) {
                int a = cols * i / (2 * PANELS);
                int b = cols * (i + 1) / (2 * PANELS);
                int half = cols / 2;
                double turn = BOW * (i + 0.5) / PANELS;
                double out = across + Math.cos(turn) * (b - a) * px;
                double behind = back + Math.sin(turn) * (b - a) * px;
                double c0 = side > 0 ? across : -out;
                double c1 = side > 0 ? out : -across;
                double b0 = BOW_AHEAD - (side > 0 ? back : behind);
                double b1 = BOW_AHEAD - (side > 0 ? behind : back);
                int t0 = side > 0 ? half + a : half - b;
                int i0 = side > 0 ? PANELS + i : PANELS - 1 - i;
                double h0 = (l.sky == null ? 1 : l.sky[i0]) * tall;
                double h1 = (l.sky == null ? 1 : l.sky[i0 + 1]) * tall;
                for (int r = 0; r < ROWS; r++) {
                    corner(0, c0, b0, h0 * shown * px, r, sx, sz);
                    corner(1, c1, b1, h1 * shown * px, r, sx, sz);
                    corner(2, c1, b1, h1 * shown * px, r + 1, sx, sz);
                    corner(3, c0, b0, h0 * shown * px, r + 1, sx, sz);
                    double gx = P[9] - P[0] + P[6] - P[3];
                    double gy = P[10] - P[1] + P[7] - P[4];
                    double gz = P[11] - P[2] + P[8] - P[5];
                    double hx = P[3] - P[0] + P[6] - P[9];
                    double hy = P[4] - P[1] + P[7] - P[10];
                    double hz = P[5] - P[2] + P[8] - P[11];
                    boolean ahead = (gy * hz - gz * hy) * (eye.eye[0] - (P[0] + P[6]) * 0.5)
                            + (gz * hx - gx * hz) * (eye.eye[1] - (P[1] + P[7]) * 0.5)
                            + (gx * hy - gy * hx) * (eye.eye[2] - (P[2] + P[8]) * 0.5) > 0;
                    Piece p = ahead && l.cap != null ? l.cap : l.piece;
                    uv(p, k, frame, t0, 0, t0 + b - a, tall);
                    double foot = UV[1];
                    double top = UV[5];
                    double low = (1 - shown) * ROOTED + ROW[r] * shown;
                    double high = (1 - shown) * ROOTED + ROW[r + 1] * shown;
                    UV[1] = (float) (foot + (top - foot) * h0 / tall * low);
                    UV[3] = (float) (foot + (top - foot) * h1 / tall * low);
                    UV[5] = (float) (foot + (top - foot) * h1 / tall * high);
                    UV[7] = (float) (foot + (top - foot) * h0 / tall * high);
                    sink.quad(P, UV, argb, l.add);
                }
                if (l.puff != null) {
                    int fold = 0;
                    for (int r = 1; r <= ROWS; r++) {
                        if (NET_UP[r] > NET_UP[fold] + 1e-3) fold = r;
                    }
                    for (int j = 0; j < 2; j++) {
                        int id = i0 * 2 + j;
                        double m = (j + 0.2 + 0.6 * rnd(l, id, 1)) / 2;
                        double h = (h0 + (h1 - h0) * m) * shown * px;
                        double size = l.puff.h[0]
                                + (l.puff.h[l.puff.h.length - 1] - l.puff.h[0]) * rnd(l, id, 2) * Math.min(1, h / (tall * px * 0.8));
                        corner(0, c0 + (c1 - c0) * m, b0 + (b1 - b0) * m, h, fold, sx, sz);
                        double dx = P[0] - eye.eye[0];
                        double dy = P[1] - eye.eye[1];
                        double dz = P[2] - eye.eye[2];
                        double near = 1 - 0.12 / Math.max(0.5, Math.sqrt(dx * dx + dy * dy + dz * dz));
                        card(l.puff, l.puff.pick(size), (int) (age * (script.roll ? 5 : 8) + 8 * rnd(l, id, 3)) % l.puff.n, 0, px,
                                eye.eye[0] + dx * near, eye.eye[1] + dy * near, eye.eye[2] + dz * near, 0, argb, l.add);
                    }
                }
                across = out;
                back = behind;
            }
        }
    }

    private static void corner(int i, double c, double b, double h, int r, double sx, double sz) {
        double on = b + NET_ON[r] * h;
        P[i * 3] = x - sz * c + sx * on;
        P[i * 3 + 1] = y + NET_UP[r] * h;
        P[i * 3 + 2] = z + sx * c + sz * on;
    }

    private static void quarters(Piece q, int frame, double r, double px, int argb, boolean add) {
        int k = q.pick(r / px);
        double h = q.w[k] * px * 0.5;
        double cx = Math.round(x / px) * px;
        double cz = Math.round(z / px) * px;
        uv(q, k, frame, 0, 0, q.w[k], q.h[k]);
        for (int i = 0; i < 4; i++) {
            double c = COS4[i] * h;
            double n = COS4[i + 3 & 3] * h;
            quad(cx + c - n, y, cz + n + c, c, 0, n, n, 0, -c, argb, add);
        }
    }

    private static double whole(double v, double px) {
        return Math.max(1, Math.round(v / px)) * px;
    }

    private static void boulder(Layer l, Piece q, int i, double r, double px, double turn, double age, int argb) {
        double a = 2 * Math.PI * rnd(l, i, 13) + turn;
        double b = 2 * Math.PI * rnd(l, i, 14) + l.spin * 0.7 * age;
        double ca = Math.cos(a);
        double sa = Math.sin(a);
        double cb = Math.cos(b);
        double sb = Math.sin(b);
        double e1x = ca;
        double e1y = 0;
        double e1z = sa;
        double e2x = -sa * sb;
        double e2y = cb;
        double e2z = ca * sb;
        double e3x = -sa * cb;
        double e3y = -sb;
        double e3z = ca * cb;
        boulder(q, r, px, x, y, z, e1x, e1y, e1z, e2x, e2y, e2z, e3x, e3y, e3z, argb, i * 8L + l.salt, 0);
    }

    private static void boulder(Piece q, double r, double px, double cx, double cy, double cz, double e1x, double e1y, double e1z,
            double e2x, double e2y, double e2z, double e3x, double e3y, double e3z, int argb, long g, int rolls) {
        box(q, 0, px, cx, cy, cz, e1x, e1y, e1z, e2x, e2y, e2z, e3x, e3y, e3z, r * 0.8, r * 0.72, r * 0.8, argb, g);
        double k = r * 0.42;
        box(q, 0, px, cx + (e1x - e3x) * k + e2x * k * rolls, cy + (e1y - e3y) * k + e2y * k, cz + (e1z - e3z) * k + e2z * k, e1x, e1y, e1z,
                e2x, e2y, e2z, e3x, e3y, e3z, r * 0.52, r * 0.46, r * 0.5, argb, g + 1);
        box(q, 0, px, cx - e1x * k * 1.2 + e3x * k - e2x * k * 0.6, cy - e1y * k * 1.2 + e3y * k - e2y * k * 0.6,
                cz - e1z * k * 1.2 + e3z * k - e2z * k * 0.6, e1x, e1y, e1z, e2x, e2y, e2z, e3x, e3y, e3z, r * 0.5, r * 0.5, r * 0.46, argb,
                g + 2);
    }

    private static final double ROLLS = 1.25;
    private static final double[][] G = new double[3][3];

    private static void set(double[] g, double a, double b, double c) {
        g[0] = a;
        g[1] = b;
        g[2] = c;
    }

    private void great(Piece q, double big, HandFx.Shot s, int argb) {
        long seed = use.seed;
        double[] turned = BoulderShape.turned(seed);
        double ca = Math.cos(turned[0]);
        double sa = Math.sin(turned[0]);
        double cb = Math.cos(turned[1]);
        double sb = Math.sin(turned[1]);
        set(G[0], ca, 0, sa);
        set(G[1], -sa * sb, cb, ca * sb);
        set(G[2], -sa * cb, -sb, ca * cb);
        if (s != null && s.flies()) {
            double left = 1 - clamp01((now - s.at) / s.life);
            double n = Math.hypot(s.vel[0], s.vel[2]);
            double a = -2 * Math.PI * ROLLS * left;
            double vx = n < 1e-6 ? 1 : s.vel[2] / n;
            double vz = n < 1e-6 ? 0 : -s.vel[0] / n;
            double c = Math.cos(a);
            double m = Math.sin(a);
            for (double[] g : G) {
                double on = (g[0] * vx + g[2] * vz) * (1 - c);
                double gx = g[0];
                double gy = g[1];
                double gz = g[2];
                g[0] = gx * c - vz * gy * m + vx * on;
                g[1] = gy * c + (vz * gx - vx * gz) * m;
                g[2] = gz * c + vx * gy * m + vz * on;
            }
        }
        firm = argb >>> 24 == 255;
        double mid = s != null && s.flies() ? y : y + BoulderShape.MIDDLE * big;
        boulder(q, BoulderShape.ROCK / 2 * big, TEXEL * big, x, mid, z, G[0][0], G[0][1], G[0][2], G[1][0], G[1][1], G[1][2], G[2][0],
                G[2][1], G[2][2], argb, BoulderShape.which(seed) * 8L, 1);
        firm = false;
    }

    private static void spike(Layer l, Piece q, int i, double half, double h, double px, double rise, int argb) {
        double ox = x - ax;
        double oz = z - az;
        double n = Math.hypot(ox, oz);
        if (n < 1e-3) {
            ox = fx;
            oz = fz;
        } else {
            ox /= n;
            oz /= n;
        }
        double lean = l.lean * (0.7 + 0.6 * rnd(l, i, 13));
        double cl = l.down ? -Math.cos(lean) : Math.cos(lean);
        double sl = Math.sin(lean);
        double e2x = ox * sl;
        double e2y = cl;
        double e2z = oz * sl;
        double e1x = -oz;
        double e1z = ox;
        double e3x = ox * cl;
        double e3y = -sl;
        double e3z = oz * cl;
        double tw = 0.6 * (rnd(l, i, 14) - 0.5);
        double ct = Math.cos(tw);
        double st = Math.sin(tw);
        double a1x = e1x * ct + e3x * st;
        double a1y = e3y * st;
        double a1z = e1z * ct + e3z * st;
        double a3x = e3x * ct - e1x * st;
        double a3y = e3y * ct;
        double a3z = e3z * ct - e1z * st;
        double up = -h * (1 - rise);
        for (int j = 0, n4 = l.steps > 0 ? l.steps : 4; j < n4; j++) {
            double hh = whole(l.steps > 0 ? h / n4 : h * TIER_H[j], px) * 0.5;
            double w = half * (l.steps > 0 ? 1 - j / (n4 + 0.35) : TIER_W[j]);
            double sx = half * 0.22 * (rnd(l, i, 15) - 0.5) * j * 4 / n4;
            double mid = up + hh;
            up += 2 * hh;
            if (y + (mid + hh) * e2y < floorY - 0.1) continue;
            box(q, 0, px, x + e2x * mid + a1x * sx, y + e2y * mid + a1y * sx, z + e2z * mid + a1z * sx, a1x, a1y, a1z, e2x, e2y, e2z, a3x,
                    a3y, a3z, w, hh, w * 0.86, argb, i * 8L + j + l.salt);
        }
    }

    private static int across() {
        if (use.across == 0) use.across = fx * eye.right[0] + fy * eye.right[1] + fz * eye.right[2] > 0 ? 1 : -1;
        return use.across;
    }

    private static final double[] E = new double[6];

    private static void pose(Layer l, double u) {
        pose(l, u, 0, 0);
    }

    private static void pose(Layer l, double u, double pitch, double yaw) {
        boolean over = l.side && (l.draw == PLANE || l.draw == HELD && l.set == 1) && across() < 0;
        double roll = 0;
        if (l.pose != null) {
            double a = key(l.pose, u, 1) * scale * (over ? -1 : 1);
            double b = key(l.pose, u, 2) * scale;
            double c = key(l.pose, u, 3) * scale;
            x += rx * a + ux * b + fx * c;
            y += ry * a + uy * b + fy * c;
            z += rz * a + uz * b + fz * c;
            pitch += Math.toRadians(key(l.pose, u, 4));
            yaw += Math.toRadians(key(l.pose, u, 5));
            roll = Math.toRadians(key(l.pose, u, 6));
        }
        double c = Math.cos(yaw);
        double n = Math.sin(yaw);
        double ax = rx * c - fx * n;
        double ay = ry * c - fy * n;
        double az = rz * c - fz * n;
        double cx = fx * c + rx * n;
        double cy = fy * c + ry * n;
        double cz = fz * c + rz * n;
        c = Math.cos(pitch);
        n = Math.sin(pitch);
        double bx = ux * c - cx * n;
        double by = uy * c - cy * n;
        double bz = uz * c - cz * n;
        cx = cx * c + ux * n;
        cy = cy * c + uy * n;
        cz = cz * c + uz * n;
        c = Math.cos(roll);
        n = Math.sin(roll);
        E[0] = ax * c - bx * n;
        E[1] = ay * c - by * n;
        E[2] = az * c - bz * n;
        E[3] = cx;
        E[4] = cy;
        E[5] = cz;
        if (over) {
            for (int i = 0; i < 6; i += 3) {
                double d = 2 * (E[i] * rx + E[i + 1] * ry + E[i + 2] * rz);
                E[i] -= d * rx;
                E[i + 1] -= d * ry;
                E[i + 2] -= d * rz;
            }
        }
    }

    private static final int BENDS = 4;

    private void ribbon(Layer l, Piece q, int frame, int i, double u, double h, double px, double age, int argb) {
        double out = key(l.wind, u, 1);
        double high = key(l.wind, u, 2);
        double sl = Math.sin(Math.toRadians(l.coil[3]));
        double way = l.orbit < 0 ? -1 : 1;
        double ease = l.coil[4];
        double tall = l.coil[2] * scale + (l.coil[5] > 0 && use.target != null ? Math.max(0, use.target.h() - l.coil[5]) : 0);
        double r0 = l.coil[0] * scale * out * wider(l);
        double r1 = l.coil[1] * scale * out * wider(l);
        int k = q.pick(h / px);
        int wide = q.w[k];
        int shown = Math.min(wide, (int) Math.round(wide * key(l.wind, u, 3)));
        sl = Math.min(0.9, sl * tall / Math.max(1e-6, l.coil[2] * scale));
        double half = q.h[k] * px * 0.5;
        double at = 2 * Math.PI * (l.every > 0 ? l.phase + i * 0.382 : l.phase + (double) i / Math.max(1, l.n)) + l.orbit * age;
        double up = high * tall;
        double[] a = A;
        double[] b = B;
        for (int from = wide, n = 0;; n++) {
            double v = clamp01(up / tall);
            double r = r0 + (r1 - r0) * Math.pow(v, ease);
            double open = (r1 - r0) * ease * Math.pow(Math.max(0.02, v), ease - 1) / tall;
            double m = Math.sqrt(1 + open * open);
            double c = Math.cos(at);
            double o = Math.sin(at);
            double tx = -o * way;
            double tz = c * way;
            double lie = sl * clamp01((up - half * 0.5) / (3 * half));
            double flat = Math.sqrt(1 - lie * lie);
            double ox = c * open / m;
            double oy = 1 / m;
            double oz = o * open / m;
            double wx = ox * flat - tx * lie;
            double wy = oy * flat;
            double wz = oz * flat - tz * lie;
            double cx = x + c * r;
            double cy = y + Math.max(half * 0.5, up);
            double cz = z + o * r;
            b[0] = cx - wx * half;
            b[1] = cy - wy * half;
            b[2] = cz - wz * half;
            b[3] = cx + wx * half;
            b[4] = cy + wy * half;
            b[5] = cz + wz * half;
            if (n > 0) {
                int to = from;
                from = Math.max(wide - shown, from - BENDS);
                if (to > from) {
                    boolean back = c * (eye.eye[0] - cx) + o * (eye.eye[2] - cz) < 0;
                    int col = near(argb, cx, cy, cz);
                    if (back && !l.light) col = col & 0xFF000000 | MaxMoveFx.mixRgb(col & 0xFFFFFF, 0, 0.2);
                    uv(q, k, frame, from, 0, to, q.h[k]);
                    double s = (to - from) / (double) BENDS;
                    for (int j = 0; j < 3; j++) {
                        P[j] = a[j] + (b[j] - a[j]) * s;
                        P[3 + j] = a[j];
                        P[6 + j] = a[3 + j];
                        P[9 + j] = a[3 + j] + (b[3 + j] - a[3 + j]) * s;
                    }
                    if (col >>> 24 != 0) sink.quad(P, UV, col, l.add);
                }
                if (from <= wide - shown) return;
            }
            double[] t = a;
            a = b;
            b = t;
            double step = BENDS * px;
            at -= way * step * flat / Math.max(0.2, r);
            up -= step * lie / m;
        }
    }

    private static final double[] A = new double[6];
    private static final double[] B = new double[6];

    private static final double HELD_LEAST = 0.8;

    private static void held(Layer l, Piece q, int frame, double u, double h, double px, int argb) {
        if (l.set > 0) {
            pose(l, u);
            if (l.set == OWN) show(l);
            int k = q.pick(h / px);
            double hw = q.w[k] * px * 0.5;
            double hh = q.h[k] * px * 0.5;
            double up = (1 - 2 * l.grip) * hh;
            double nx = E[1] * E[5] - E[2] * E[4];
            double ny = E[2] * E[3] - E[0] * E[5];
            double nz = E[0] * E[4] - E[1] * E[3];
            uv(q, k, frame, 0, 0, q.w[k], q.h[k]);
            quad(x + E[3] * up, y + E[4] * up, z + E[5] * up, E[0] * hw, E[1] * hw, E[2] * hw, E[3] * hh, E[4] * hh, E[5] * hh, argb,
                    l.add);
            if (l.set == CROSSED) {
                quad(x + E[3] * up, y + E[4] * up, z + E[5] * up, nx * hw, ny * hw, nz * hw, E[3] * hh, E[4] * hh, E[5] * hh, argb, l.add);
            }
            return;
        }
        if (l.side) {
            double n = across() / Math.max(1e-6, Math.hypot(eye.right[0], eye.right[2]));
            fx = eye.right[0] * n;
            fz = eye.right[2] * n;
            fy = ux = uz = ry = 0;
            uy = 1;
            rx = -fz;
            rz = fx;
        }
        pose(l, u);
        double vx = eye.eye[0] - x;
        double vy = eye.eye[1] - y;
        double vz = eye.eye[2] - z;
        double far = Math.sqrt(vx * vx + vy * vy + vz * vz);
        if (far < 1e-3) return;
        vx /= far;
        vy /= far;
        vz /= far;
        double c = E[3] * vx + E[4] * vy + E[5] * vz;
        double dx = E[3] - vx * c;
        double dy = E[4] - vy * c;
        double dz = E[5] - vz * c;
        double p = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (p < 1e-3) {
            dx = eye.up[0];
            dy = eye.up[1];
            dz = eye.up[2];
            p = 1;
            c = 1;
        }
        double flat = Math.max(l.grip > 0.3 ? 1 : HELD_LEAST, Math.min(1, p));
        double away = Math.signum(c) * Math.sqrt(1 - flat * flat);
        dx /= p;
        dy /= p;
        dz /= p;
        double sx = dy * vz - dz * vy;
        double sy = dz * vx - dx * vz;
        double sz = dx * vy - dy * vx;
        double side = sx * E[0] + sy * E[1] + sz * E[2] < 0 ? -1 : 1;
        dx = dx * flat + vx * away;
        dy = dy * flat + vy * away;
        dz = dz * flat + vz * away;
        int k = q.pick(h / px);
        double hw = q.w[k] * px * 0.5 * side;
        double hh = q.h[k] * px * 0.5;
        double up = (1 - 2 * l.grip) * hh;
        uv(q, k, frame, 0, 0, q.w[k], q.h[k]);
        quad(x + dx * up, y + dy * up, z + dz * up, sx * hw, sy * hw, sz * hw, dx * hh, dy * hh, dz * hh, argb, l.add);
    }

    private static final int STRIPS = 8;

    private static void plane(Layer l, Piece q, int frame, int i, double u, double size, double px, double turn, int argb) {
        if (l.tumble) {
            pose(l, u, 2 * Math.PI * rnd(l, i, 13), 2 * Math.PI * rnd(l, i, 14));
        } else {
            pose(l, u);
        }
        if (l.homes != null && l.aims != null) aims(smooth(clamp01((u - l.aims[0]) / Math.max(1e-3, l.aims[1] - l.aims[0]))));
        if (l.toEye) toEye();
        double c = Math.cos(turn);
        double n = Math.sin(turn);
        bent(l, q, frame, size, px, c, n, argb);
    }

    private static void bent(Layer l, Piece q, int frame, double size, double px, double c, double n, int argb) {
        double sx = E[0] * c - E[3] * n;
        double sy = E[1] * c - E[4] * n;
        double sz = E[2] * c - E[5] * n;
        double tx = E[3] * c + E[0] * n;
        double ty = E[4] * c + E[1] * n;
        double tz = E[5] * c + E[2] * n;
        double ox = (sy * tz - sz * ty) * turned;
        double oy = (sz * tx - sx * tz) * turned;
        double oz = (sx * ty - sy * tx) * turned;
        if (l.dish != 0) {
            bowl(l, q, frame, size, px, sx, sy, sz, tx, ty, tz, ox, oy, oz, argb);
            return;
        }
        int k = q.pick(size / px);
        int wide = q.w[k];
        int strips = l.curl != 0 ? Math.min(STRIPS, wide) : l.wing != 0 ? 4 : l.fold != 0 ? 2 : 1;
        double hh = q.h[k] * px * 0.5;
        double out = 0;
        double up = 0;
        double mid = 0;
        for (int pass = 0; pass < 2; pass++) {
            double a = pass == 0 ? 0 : -out / 2;
            double b = pass == 0 ? 0 : -mid;
            out = up = 0;
            for (int s = 0; s < strips; s++) {
                int x0 = wide * s / strips;
                int x1 = wide * (s + 1) / strips;
                double at = l.curl != 0 ? l.curl * ((s + 0.5) / strips - 0.5)
                        : strips == 1 ? 0 : (s < strips / 2 ? -1 : 1) * (strips == 4 && (s == 0 || s == 3) ? l.wing : l.fold);
                double half = (x1 - x0) * px * 0.5;
                double dc = Math.cos(at) * half;
                double dn = Math.sin(at) * half;
                if (pass == 1) {
                    double r = a + out + dc;
                    double o = b + up + dn;
                    if (across < 0) {
                        uv(q, k, frame, wide - x0 - 0.02, 0, wide - x1 + 0.02, q.h[k]);
                    } else {
                        uv(q, k, frame, x0, 0, x1, q.h[k]);
                    }
                    quad(x + sx * r + ox * o, y + sy * r + oy * o, z + sz * r + oz * o, sx * dc + ox * dn, sy * dc + oy * dn,
                            sz * dc + oz * dn, tx * hh, ty * hh, tz * hh, argb, l.add);
                }
                out += 2 * dc;
                up += 2 * dn;
                if (s == strips / 2 - 1) mid = up;
            }
        }
    }

    private static final int DISHES = 6;

    private static void bowl(Layer l, Piece q, int frame, double size, double px, double sx, double sy, double sz, double tx, double ty,
            double tz, double ox, double oy, double oz, int argb) {
        int k = q.pick(size / px);
        int wide = q.w[k];
        int high = q.h[k];
        double deep = l.dish * size;
        double half = Math.max(wide, high) * px * 0.5;
        for (int r = 0; r < DISHES; r++) {
            for (int c = 0; c < DISHES; c++) {
                int x0 = wide * c / DISHES;
                int x1 = wide * (c + 1) / DISHES;
                int y0 = high * r / DISHES;
                int y1 = high * (r + 1) / DISHES;
                if (x1 == x0 || y1 == y0) continue;
                for (int i = 0; i < 4; i++) {
                    double a = ((i == 1 || i == 2 ? x1 : x0) - wide * 0.5) * px;
                    double b = (high * 0.5 - (i < 2 ? y1 : y0)) * px;
                    double o = deep * Math.max(0, 1 - (a * a + b * b) / (half * half));
                    P[i * 3] = x + sx * a + tx * b + ox * o;
                    P[i * 3 + 1] = y + sy * a + ty * b + oy * o;
                    P[i * 3 + 2] = z + sz * a + tz * b + oz * o;
                }
                uv(q, k, frame, x0, y0, x1, y1);
                sink.quad(P, UV, argb, l.add);
            }
        }
    }

    private static void about(double kx, double ky, double kz, double angle) {
        double c = Math.cos(angle);
        double n = Math.sin(angle);
        for (int j = 0; j < 6; j += 3) {
            double a = E[j];
            double b = E[j + 1];
            double d = E[j + 2];
            double k = (kx * a + ky * b + kz * d) * (1 - c);
            E[j] = a * c + (ky * d - kz * b) * n + kx * k;
            E[j + 1] = b * c + (kz * a - kx * d) * n + ky * k;
            E[j + 2] = d * c + (kx * b - ky * a) * n + kz * k;
        }
    }

    private static void stand(Layer l, int i, double u) {
        if (!l.along) {
            if (l.tumble) {
                pose(l, u, 2 * Math.PI * rnd(l, i, 13), 2 * Math.PI * rnd(l, i, 14));
            } else {
                pose(l, u);
            }
            return;
        }
        double wx = mx;
        double wy = my;
        double wz = mz;
        double flat = Math.hypot(wx, wz);
        double sx = flat < 0.05 ? rx : -wz / flat;
        double sz = flat < 0.05 ? rz : wx / flat;
        pose(l, u);
        double pitch = l.pose == null ? 0 : Math.toRadians(key(l.pose, u, 4));
        double yaw = l.pose == null ? 0 : Math.toRadians(key(l.pose, u, 5));
        double roll = l.pose == null ? 0 : Math.toRadians(key(l.pose, u, 6));
        E[0] = sx;
        E[1] = 0;
        E[2] = sz;
        E[3] = wx;
        E[4] = wy;
        E[5] = wz;
        if (yaw != 0) {
            about(E[1] * E[5] - E[2] * E[4], E[2] * E[3] - E[0] * E[5], E[0] * E[4] - E[1] * E[3], -yaw);
        }
        if (pitch != 0) about(E[0], E[1], E[2], pitch);
        if (roll != 0) about(E[3], E[4], E[5], roll);
    }

    private static void spun(Layer l, int i, double turn) {
        if (turn == 0) return;
        switch (l.axis) {
            case BY_WIDTH -> about(E[0], E[1], E[2], turn);
            case BY_LENGTH -> about(E[3], E[4], E[5], turn);
            case BY_UP -> about(0, 1, 0, turn);
            case BY_PATH -> about(fx, fy, fz, turn);
            case BY_ANY -> {
                double h = rnd(l, i, 15) * 2 - 1;
                double q = Math.sqrt(1 - h * h);
                double a = 2 * Math.PI * rnd(l, i, 7);
                about(q * Math.cos(a), h, q * Math.sin(a), turn);
            }
            default -> about(E[1] * E[5] - E[2] * E[4], E[2] * E[3] - E[0] * E[5], E[0] * E[4] - E[1] * E[3], -turn);
        }
    }

    private static void loose(Layer l, Piece q, int frame, int i, double u, double size, double px, double turn, int argb) {
        settle(l, i, u, size, turn, 0);
        boolean front = (E[1] * E[5] - E[2] * E[4]) * (eye.eye[0] - x) + (E[2] * E[3] - E[0] * E[5]) * (eye.eye[1] - y)
                + (E[0] * E[4] - E[1] * E[3]) * (eye.eye[2] - z) > 0;
        if (!front) {
            if (l.cap != null) {
                q = l.cap;
                for (int j = 0; j < 3; j++) {
                    E[j] = -E[j];
                }
                turned = -1;
            } else if (!l.add && !l.light) {
                argb = argb & 0xFF000000 | MaxMoveFx.mixRgb(argb & 0xFFFFFF, 0, 0.25);
            }
        }
        if (l.edge != null && edgeOn(l.edge, q, size, px)) {
            q = l.edge;
            turned = 1;
        }
        bent(l, q, q.n <= 1 ? 0 : frame % q.n, size, px, 1, 0, argb);
        turned = 1;
    }

    private static boolean edgeOn(Piece edge, Piece q, double size, double px) {
        double vx = eye.eye[0] - x;
        double vy = eye.eye[1] - y;
        double vz = eye.eye[2] - z;
        double m = Math.max(1e-6, Math.sqrt(vx * vx + vy * vy + vz * vz));
        vx /= m;
        vy /= m;
        vz /= m;
        double nx = E[1] * E[5] - E[2] * E[4];
        double ny = E[2] * E[3] - E[0] * E[5];
        double nz = E[0] * E[4] - E[1] * E[3];
        int k = q.pick(size / px);
        if (Math.abs(nx * vx + ny * vy + nz * vz) * Math.max(q.w[k], q.h[k]) > edge.h[edge.pick(size / px)]) return false;
        double ax = ny * vz - nz * vy;
        double ay = nz * vx - nx * vz;
        double az = nx * vy - ny * vx;
        double n = Math.sqrt(ax * ax + ay * ay + az * az);
        E[0] = ax / n;
        E[1] = ay / n;
        E[2] = az / n;
        E[3] = vy * E[2] - vz * E[1];
        E[4] = vz * E[0] - vx * E[2];
        E[5] = vx * E[1] - vy * E[0];
        return true;
    }

    private static void settle(Layer l, int i, double u, double size, double turn, double half) {
        stand(l, i, u);
        if (l.floor && y <= floorY + 0.081 * scale) {
            double a = 2 * Math.PI * rnd(l, i, 13);
            y = floorY + half + 0.004 * (i % 8);
            E[0] = E[5] = Math.cos(a);
            E[2] = Math.sin(a);
            E[3] = -E[2];
            E[1] = E[4] = 0;
            for (int j = 0; j < 3; j++) {
                E[j] = -E[j];
            }
        } else {
            spun(l, i, turn);
        }
        if (l.grip != 0.5) {
            double up = (0.5 - l.grip) * size;
            x += E[3] * up;
            y += E[4] * up;
            z += E[5] * up;
        }
    }

    private static void solid(Layer l, Piece q, int frame, int i, double u, double size, double px, double turn, int argb) {
        int deep = Math.max(1, (int) Math.round(l.thick * size / Math.max(l.w, l.h) / px));
        int k = q.pick(size / px);
        double half = deep * px * 0.5;
        settle(l, i, u, size, turn, half);
        double ax = E[0];
        double ay = E[1];
        double az = E[2];
        double bx = E[3];
        double by = E[4];
        double bz = E[5];
        double nx = ay * bz - az * by;
        double ny = az * bx - ax * bz;
        double nz = ax * by - ay * bx;
        double ex = eye.eye[0] - x;
        double ey = eye.eye[1] - y;
        double ez = eye.eye[2] - z;
        double on = ex * nx + ey * ny + ez * nz;
        double across = ex * ax + ey * ay + ez * az;
        double up = ex * bx + ey * by + ez * bz;
        double hw = q.w[k] * px * 0.5;
        double hh = q.h[k] * px * 0.5;
        firm = !l.add && argb >>> 24 == 255;
        if (Math.abs(on) > half) {
            double s = on > 0 ? 1 : -1;
            uv(q, k, frame, 0, 0, q.w[k], q.h[k]);
            quad(x + nx * half * s, y + ny * half * s, z + nz * half * s, ax * hw, ay * hw, az * hw, bx * hh, by * hh, bz * hh,
                    lit(argb, nx * s, ny * s, nz * s, 1), l.add);
        }
        int[] runs = q.edges == null ? NONE : q.edges[k][frame % q.edges[k].length];
        double u0 = q.x[k] + frame % q.cols[k] * q.stride[k];
        double v0 = q.y[k] + frame / q.cols[k] * q.h[k];
        for (int r = 0; r < runs.length; r += 5) {
            int side = runs[r];
            int line = runs[r + 1];
            int from = runs[r + 2];
            int to = runs[r + 3];
            int in = runs[r + 4];
            boolean tall = side < 2;
            double s = side == 1 || side == 2 ? 1 : -1;
            double at = tall ? line * px - hw : hh - line * px;
            if (((tall ? across : up) - at) * s <= 0) continue;
            int col = tall ? lit(argb, ax * s, ay * s, az * s, 0.9) : lit(argb, bx * s, by * s, bz * s, 0.9);
            double reach = deep == 1 ? 1 : Math.min(in, deep * 0.5);
            double inwards = side == 0 || side == 2 ? 1 : -1;
            for (int part = 0; part < 3; part++) {
                double d = part == 0 ? 0 : part == 1 ? reach : Math.max(reach, deep - reach);
                double e = part == 0 ? reach : part == 1 ? deep - reach : deep;
                if (e - d < 1e-6) continue;
                double i0 = part == 0 ? 0 : part == 1 ? Math.max(reach - 0.5, 0.25) : reach;
                double i1 = part == 0 ? reach : part == 1 ? i0 : 0;
                double z0 = half - d * px;
                double z1 = half - e * px;
                double nudge = Math.signum(i1 - i0) * 0.01;
                for (int c = 0; c < 4; c++) {
                    double along = c == 0 || c == 1 ? to : from;
                    double out = c == 0 || c == 3 ? z0 : z1;
                    double a = tall ? at : along * px - hw;
                    double b = tall ? hh - along * px : at;
                    P[c * 3] = x + ax * a + bx * b + nx * out;
                    P[c * 3 + 1] = y + ay * a + by * b + ny * out;
                    P[c * 3 + 2] = z + az * a + bz * b + nz * out;
                    double deepAt = c == 0 || c == 3 ? i0 + nudge : i1 - nudge;
                    double own = line + inwards * deepAt;
                    double its = along + (c < 2 ? -0.01 : 0.01);
                    UV[c * 2] = (float) (u0 + (tall ? own : its)) * q.iw;
                    UV[c * 2 + 1] = (float) (v0 + (tall ? its : own)) * q.ih;
                }
                atlas = q.atlas;
                held = part == 1;
                sink.quad(P, UV, col, l.add);
            }
        }
        firm = held = false;
    }

    static boolean held;
    private static final int[] NONE = {};

    private static int lit(int argb, double nx, double ny, double nz, double k) {
        k *= ny > 0.5 ? 1 : ny < -0.5 ? 0.7 : Math.abs(nx) > Math.abs(nz) ? 0.85 : 0.94;
        return argb & 0xFF000000 | (int) ((argb >> 16 & 255) * k) << 16 | (int) ((argb >> 8 & 255) * k) << 8 | (int) ((argb & 255) * k);
    }

    private static final int MOMENTS = 24;
    private static final int LINK = 4;
    private static final int ROUNDS = 8;
    private static final double EASY = 1.5;
    private static final double[] WAY = new double[(MOMENTS + 1) * 3];
    private static final double[] ROUND = new double[(MOMENTS + 1) * 3];

    private void wake(Layer l, Piece q, int frame, double wide, double longest, double px, double age, int argb) {
        Layer by = placed;
        int as = placedAs;
        double born = placedBorn;
        double was = placedAge;
        double moment = now;
        double span = Math.min(l.span, was);
        double sx0 = x;
        double sy0 = y;
        double sz0 = z;
        HandFx.Shot s = placedOn;
        double[] hit = placedBy;
        if (span < 1e-3) return;
        int n = 1;
        WAY[0] = x;
        WAY[1] = y;
        WAY[2] = z;
        ROUND[0] = ax;
        ROUND[1] = ay;
        ROUND[2] = az;
        for (int m = 1; m <= MOMENTS; m++) {
            double back = span * m / MOMENTS;
            now = moment - back;
            if (!place(by, as, by.hold ? born - back : born, was - back, s, hit)) break;
            WAY[n * 3] = x;
            WAY[n * 3 + 1] = y;
            ROUND[n * 3] = ax;
            ROUND[n * 3 + 1] = ay;
            ROUND[n * 3 + 2] = az;
            WAY[n++ * 3 + 2] = z;
        }
        now = moment;
        x = sx0;
        y = sy0;
        z = sz0;
        double all = 0;
        for (int m = 1; m < n; m++) {
            all += gone(m);
        }
        all = Math.min(all, longest);
        int tall = q.h[0];
        int rows = (int) (all / px);
        int run = (int) Math.floor(l.flow * age / px);
        int most = q.w[0];
        int leg = 1;
        if (rows < 1) return;
        double past = 0;
        double step = gone(1);
        double[] a = A;
        double[] b = B;
        double lastX = 0;
        double lastY = 0;
        double lastZ = 0;
        int before = 0;
        for (int row = 0, k = 0;; k++) {
            double on = row * px;
            while (leg < n - 1 && (past + step < on || (l.homes != null || l.hold && l.fade > 0) && step < 1e-9)) {
                past += step;
                step = gone(++leg);
            }
            double f = step < 1e-9 ? 0 : clamp01((on - past) / step);
            int o = leg * 3;
            double tx = WAY[o - 3] - WAY[o];
            double ty = WAY[o - 2] - WAY[o + 1];
            double tz = WAY[o - 1] - WAY[o + 2];
            double m = Math.sqrt(tx * tx + ty * ty + tz * tz);
            double cx = WAY[o - 3] - tx * f;
            double cy = WAY[o - 2] - ty * f;
            double cz = WAY[o - 1] - tz * f;
            if (m < 1e-9) return;
            tx /= m;
            ty /= m;
            tz /= m;
            double vx, vy, vz;
            if (l.lies >= 2) {
                boolean out = l.lies == 3;
                double gx = (out ? ROUND[o] : eye.eye[0]) - cx;
                double gy = (out ? ROUND[o + 1] : eye.eye[1]) - cy;
                double gz = (out ? ROUND[o + 2] : eye.eye[2]) - cz;
                vx = gy * tz - gz * ty;
                vy = gz * tx - gx * tz;
                vz = gx * ty - gy * tx;
            } else if (l.lies == 1) {
                vx = -tz;
                vy = 0;
                vz = tx;
            } else {
                vx = -tx * ty;
                vy = 1 - ty * ty;
                vz = -tz * ty;
            }
            m = Math.sqrt(vx * vx + vy * vy + vz * vz);
            if (m < 0.05) {
                vx = k == 0 ? rx : lastX;
                vy = k == 0 ? ry : lastY;
                vz = k == 0 ? rz : lastZ;
                m = 1;
            }
            vx /= m;
            vy /= m;
            vz /= m;
            boolean over = k > 0 && l.joins && l.lies == 2 && vx * lastX + vy * lastY + vz * lastZ < 0;
            double nx = vx;
            double ny = vy;
            double nz = vz;
            if (k > 0) {
                if (vx * lastX + vy * lastY + vz * lastZ < 0) {
                    vx = -vx;
                    vy = -vy;
                    vz = -vz;
                }
                vx += lastX * EASY;
                vy += lastY * EASY;
                vz += lastZ * EASY;
                m = Math.max(1e-6, Math.sqrt(vx * vx + vy * vy + vz * vz));
                vx /= m;
                vy /= m;
                vz /= m;
            }
            lastX = vx;
            lastY = vy;
            lastZ = vz;
            int across = (int) Math.max(1, Math.min(most, Math.round(wide * key(l.shape, 1 - (double) row / rows, 1) / px)));
            double half = across * px * 0.5;
            b[0] = cx - vx * half;
            b[1] = cy - vy * half;
            b[2] = cz - vz * half;
            b[3] = cx + vx * half;
            b[4] = cy + vy * half;
            b[5] = cz + vz * half;
            if (k > 0) {
                int from = before;
                double mid = 1 - (from + row) * 0.5 / rows;
                int col = l.ends == null ? argb
                        : (int) ((argb >>> 24) * quarter(l.ends[0] + (l.ends[1] - l.ends[0]) * mid - 0.02)) << 24 | argb & 0xFFFFFF;
                col = near(col, cx, cy, cz, l.joins ? MaxMoveFx.NEAR_FADE : PASS_FADE);
                if (col >>> 24 != 0) {
                    int v = Math.floorMod(from + run, tall);
                    double w0 = Math.sqrt(sq(b[3] - b[0]) + sq(b[4] - b[1]) + sq(b[5] - b[2])) / px * 0.5;
                    double w1 = Math.sqrt(sq(a[3] - a[0]) + sq(a[4] - a[1]) + sq(a[5] - a[2])) / px * 0.5;
                    double c = most * 0.5;
                    System.arraycopy(b, 0, P, 0, 6);
                    System.arraycopy(a, 3, P, 6, 3);
                    System.arraycopy(a, 0, P, 9, 3);
                    atlas = q.atlas;
                    double u0 = q.x[0] + frame % q.cols[0] * q.stride[0] + c;
                    double v0 = q.y[0] + (double) (frame / q.cols[0]) * tall;
                    UV[0] = (float) (u0 - w0 + 0.01) * q.iw;
                    UV[2] = (float) (u0 + w0 - 0.01) * q.iw;
                    UV[4] = (float) (u0 + w1 - 0.01) * q.iw;
                    UV[6] = (float) (u0 - w1 + 0.01) * q.iw;
                    UV[1] = UV[3] = (float) (v0 + v + row - from - 0.01) * q.ih;
                    UV[5] = UV[7] = (float) (v0 + v + 0.01) * q.ih;
                    sink.quad(P, UV, col, l.add);
                }
            }
            if (over && row < rows) {
                double gx = eye.eye[0] - cx;
                double gy = eye.eye[1] - cy;
                double gz = eye.eye[2] - cz;
                double g = Math.sqrt(gx * gx + gy * gy + gz * gz);
                gx /= g;
                gy /= g;
                gz /= g;
                double hx = ny * gz - nz * gy;
                double hy = nz * gx - nx * gz;
                double hz = nx * gy - ny * gx;
                double start = Math.atan2(vx * hx + vy * hy + vz * hz, -(vx * nx + vy * ny + vz * nz));
                int col = near(argb, cx, cy, cz, l.joins ? MaxMoveFx.NEAR_FADE : PASS_FADE);
                int v = Math.floorMod(row + run, tall);
                if (col >>> 24 != 0) {
                    for (int j = 0; j < ROUNDS; j++) {
                        double g0 = start + (Math.PI - start) * j / ROUNDS;
                        double g1 = start + (Math.PI - start) * (j + 1) / ROUNDS;
                        double c0 = -Math.cos(g0) * half;
                        double s0 = Math.sin(g0) * half;
                        double c1 = -Math.cos(g1) * half;
                        double s1 = Math.sin(g1) * half;
                        P[0] = cx + nx * c0 + hx * s0;
                        P[1] = cy + ny * c0 + hy * s0;
                        P[2] = cz + nz * c0 + hz * s0;
                        P[3] = cx + nx * c1 + hx * s1;
                        P[4] = cy + ny * c1 + hy * s1;
                        P[5] = cz + nz * c1 + hz * s1;
                        P[6] = P[9] = cx;
                        P[7] = P[10] = cy;
                        P[8] = P[11] = cz;
                        double u0 = q.x[0] + frame % q.cols[0] * q.stride[0] + most * 0.5;
                        double v0 = q.y[0] + (double) (frame / q.cols[0]) * tall + v + 0.5;
                        UV[0] = UV[2] = (float) (u0 + across * 0.5 - 0.01) * q.iw;
                        UV[4] = UV[6] = (float) u0 * q.iw;
                        UV[1] = UV[3] = UV[5] = UV[7] = (float) v0 * q.ih;
                        atlas = q.atlas;
                        sink.quad(P, UV, col, l.add);
                    }
                }
                b[0] = cx - nx * half;
                b[1] = cy - ny * half;
                b[2] = cz - nz * half;
                b[3] = cx + nx * half;
                b[4] = cy + ny * half;
                b[5] = cz + nz * half;
                lastX = nx;
                lastY = ny;
                lastZ = nz;
            }
            if (row >= rows) return;
            before = row;
            row = Math.min(rows, row + Math.min(LINK, tall - Math.floorMod(row + run, tall)));
            double[] t = a;
            a = b;
            b = t;
        }
    }

    private static double sq(double v) {
        return v * v;
    }

    private static double gone(int m) {
        return Math.sqrt(sq(WAY[m * 3] - WAY[m * 3 - 3]) + sq(WAY[m * 3 + 1] - WAY[m * 3 - 2]) + sq(WAY[m * 3 + 2] - WAY[m * 3 - 1]));
    }

    private static final double WIDE_TUBE = 6;

    private static final double AHEAD_OF_IT = 0.25;

    private void tube(Layer l, Piece q, int frame, int i, double u, double half, double h, double px, double turn, double age, int argb,
            HandFx.Shot s) {
        stand(l, i, u);
        if (l.reach) {
            double tx, ty, tz;
            if (s != null && script.line) {
                double kx = x;
                double ky = y;
                double kz = z;
                along(s, now - s.at);
                tx = ax;
                ty = ay;
                tz = az;
                x = kx;
                y = ky;
                z = kz;
            } else if (use.target != null) {
                tx = use.target.x();
                ty = use.target.y() + use.target.h() * 0.5;
                tz = use.target.z();
            } else {
                return;
            }
            double dx = tx - x;
            double dy = ty - y;
            double dz = tz - z;
            double flat = Math.hypot(dx, dz);
            h = Math.sqrt(dx * dx + dy * dy + dz * dz) * (l.size == null ? 1 : key(l.size, u, 2));
            if (h < px || flat < 1e-6) return;
            double n = Math.sqrt(dx * dx + dy * dy + dz * dz);
            E[3] = dx / n;
            E[4] = dy / n;
            E[5] = dz / n;
            E[0] = -dz / flat;
            E[1] = 0;
            E[2] = dx / flat;
        }
        if (l.clears && l.grip > 0 && (use.mouth != null || s != null)) {
            double[] begins = use.mouth != null ? use.mouth : s.from;
            double back = (x - begins[0]) * E[3] + (y - begins[1]) * E[4] + (z - begins[2]) * E[5] - AHEAD_OF_IT;
            h = Math.min(h, back / l.grip);
            if (h < px) return;
        }
        double wx = E[3];
        double wy = E[4];
        double wz = E[5];
        double sx = E[0];
        double sy = E[1];
        double sz = E[2];
        double ox = sy * wz - sz * wy;
        double oy = sz * wx - sx * wz;
        double oz = sx * wy - sy * wx;
        int n = l.seg > 0 ? l.seg : 2 * (int) Math.max(4, Math.min(8, Math.round(Math.PI * l.w * l.wide * full * wider(l) / (10 * px))));
        double tan = Math.tan(Math.PI / n);
        double most = 0;
        for (double[] k : l.shape) {
            most = Math.max(most, k[1]);
        }
        if (l.fade > 0 && u > 0.5 && most > 0) half = Math.max(half, px / (4 * most * tan) * 1.001);
        int widest = Math.max(1, (int) Math.round(2 * half * most * tan / px));
        int round = Math.max(1, Math.round((float) n * widest / q.w[0]));
        int tall = q.h[0];
        int roll = (int) Math.floor(turn * half / px);
        int run = (int) Math.floor(l.flow * age / px);
        int parts = l.ends == null ? 1 : Math.max(1, 4 / (l.shape.length - 1));
        double at = -l.grip * h;
        double end = 0;
        int along = 0;
        for (int k = 0; k + 1 < l.shape.length; k++) {
            double[] a = l.shape[k];
            double[] b = l.shape[k + 1];
            int w0 = (int) Math.round(2 * half * a[1] * tan / px);
            int w1 = (int) Math.round(2 * half * b[1] * tan / px);
            double r0 = w0 * px * 0.5 / tan;
            double r1 = w1 * px * 0.5 / tan;
            double slope = r1 - r0;
            int rows = Math.max((int) Math.ceil(Math.abs(slope) / px), (int) Math.round(Math.hypot((b[0] - a[0]) * h, slope) / px));
            if (rows < 1) continue;
            double on = b[0] == a[0] ? 0 : Math.sqrt(Math.max(0, rows * px * rows * px - slope * slope));
            if (k == 0 && l.cap != null && (l.shut & 2) != 0) lid(l, r0, at, px, argb, -1);
            for (int from = 0; from < rows;) {
                int v = Math.floorMod(along + from - run, tall);
                int to = Math.min(rows, from + tall - v);
                for (int p = 1; p < parts; p++) {
                    if (rows * p / parts > from) {
                        to = Math.min(to, rows * p / parts);
                        break;
                    }
                }
                double f0 = (double) from / rows;
                double f1 = (double) to / rows;
                double ra = r0 + slope * f0;
                double rb = r0 + slope * f1;
                double ha = ra * tan;
                double hb = rb * tan;
                double up0 = at + on * f0;
                double up1 = at + on * f1;
                int col = argb;
                if (l.ends != null) {
                    double e = a[0] + (b[0] - a[0]) * (f0 + f1) * 0.5;
                    col = (int) ((argb >>> 24) * quarter(l.ends[0] + (l.ends[1] - l.ends[0]) * e - 0.02)) << 24 | argb & 0xFFFFFF;
                }
                for (int j = 0; j < n; j++) {
                    double g = 2 * Math.PI * j / n;
                    double c = Math.cos(g);
                    double o = Math.sin(g);
                    double nx = sx * c + ox * o;
                    double ny = sy * c + oy * o;
                    double nz = sz * c + oz * o;
                    double tx = ox * c - sx * o;
                    double ty = oy * c - sy * o;
                    double tz = oz * c - sz * o;
                    double cx = x + wx * up0 + nx * ra;
                    double cy = y + wy * up0 + ny * ra;
                    double cz = z + wz * up0 + nz * ra;
                    double dx = x + wx * up1 + nx * rb;
                    double dy = y + wy * up1 + ny * rb;
                    double dz = z + wz * up1 + nz * rb;
                    int its = near(col, (cx + dx) * 0.5, (cy + dy) * 0.5, (cz + dz) * 0.5);
                    if (its >>> 24 == 0) continue;
                    double lx = nx * on - wx * slope;
                    double ly = ny * on - wy * slope;
                    double lz = nz * on - wz * slope;
                    if (l.backs && lx * (eye.eye[0] - cx) + ly * (eye.eye[1] - cy) + lz * (eye.eye[2] - cz) > 0) continue;
                    if (!l.add && !l.light && lx * (eye.eye[0] - cx) + ly * (eye.eye[1] - cy) + lz * (eye.eye[2] - cz) < 0)
                        its = its & 0xFF000000 | MaxMoveFx.mixRgb(its & 0xFFFFFF, 0, 0.25);
                    if (l.rim) {
                        double vx = eye.eye[0] - (cx + dx) * 0.5;
                        double vy = eye.eye[1] - (cy + dy) * 0.5;
                        double vz = eye.eye[2] - (cz + dz) * 0.5;
                        double faces = Math.abs(lx * vx + ly * vy + lz * vz)
                                / Math.max(1e-6, Math.sqrt((lx * lx + ly * ly + lz * lz) * (vx * vx + vy * vy + vz * vz)));
                        its = (int) ((its >>> 24) * (faces < 0.3 ? 1 : faces < 0.55 ? 0.65 : 0.4)) << 24 | its & 0xFFFFFF;
                    }
                    double mid = Math.floorMod(q.w[0] * round * j / n - roll, q.w[0]) + widest * 0.5;
                    for (double left = -widest * 0.5; left < widest * 0.5; left += q.w[0]) {
                        double right = Math.min(left + q.w[0], widest * 0.5);
                        double a0 = Math.max(left * px, -ha);
                        double a1 = Math.min(right * px, ha);
                        double b0 = Math.max(left * px, -hb);
                        double b1 = Math.min(right * px, hb);
                        if (a1 <= a0 && b1 <= b0) continue;
                        a1 = Math.max(a0, a1);
                        b1 = Math.max(b0, b1);
                        atlas = q.atlas;
                        double u0 = q.x[0] + frame % q.cols[0] * q.stride[0] + mid;
                        double v0 = q.y[0] + (double) (frame / q.cols[0]) * tall + tall - v;
                        double wrap = left > -widest * 0.5 + 1e-9 ? -left - widest * 0.5 : 0;
                        P[0] = cx + tx * a0;
                        P[1] = cy + ty * a0;
                        P[2] = cz + tz * a0;
                        P[3] = cx + tx * a1;
                        P[4] = cy + ty * a1;
                        P[5] = cz + tz * a1;
                        P[6] = dx + tx * b1;
                        P[7] = dy + ty * b1;
                        P[8] = dz + tz * b1;
                        P[9] = dx + tx * b0;
                        P[10] = dy + ty * b0;
                        P[11] = dz + tz * b0;
                        UV[0] = (float) (u0 + wrap + a0 / px + 0.01) * q.iw;
                        UV[2] = (float) (u0 + wrap + a1 / px - 0.01) * q.iw;
                        UV[4] = (float) (u0 + wrap + b1 / px - 0.01) * q.iw;
                        UV[6] = (float) (u0 + wrap + b0 / px + 0.01) * q.iw;
                        UV[1] = UV[3] = (float) (v0 - 0.01) * q.ih;
                        UV[5] = UV[7] = (float) (v0 - (to - from) + 0.01) * q.ih;
                        sink.quad(P, UV, its, l.add);
                    }
                }
                from = to;
            }
            along += rows;
            at += on;
            end = r1;
        }
        if (l.cap != null && (l.shut & 1) != 0) lid(l, end, at, px, argb, 1);
    }

    private static void lid(Layer l, double r, double at, double px, int argb, int side) {
        if (r < px) return;
        Piece q = l.cap;
        int k = q.pick(2 * r / px);
        double wide = q.w[k] * px * 0.5;
        double tall = q.h[k] * px * 0.5;
        double cx = x + E[3] * at;
        double cy = y + E[4] * at;
        double cz = z + E[5] * at;
        double ox = E[1] * E[5] - E[2] * E[4];
        double oy = E[2] * E[3] - E[0] * E[5];
        double oz = E[0] * E[4] - E[1] * E[3];
        uv(q, k, 0, 0, 0, q.w[k], q.h[k]);
        quad(cx, cy, cz, E[0] * wide * side, E[1] * wide * side, E[2] * wide * side, -ox * tall, -oy * tall, -oz * tall,
                near(argb, cx, cy, cz), l.add);
    }

    private static final int BEAM_RUN = 3;

    private void beam(Layer l, Piece q, int frame, int i, double half, double px, double age, int argb, HandFx.Shot s) {
        if (s == null) return;
        double sx = s.from[0];
        double sy = s.from[1];
        double sz = s.from[2];
        along(s, now - s.at);
        if (l.apart != 0) {
            double side = l.apart * scale * (i - (l.n - 1) * 0.5);
            double up = l.apart * scale * 0.5 * (i % 2 - 0.5);
            sx += rx * side;
            sy += up;
            sz += rz * side;
            ax += rx * side;
            ay += up;
            az += rz * side;
        }
        double dx = ax - sx;
        double dy = ay - sy;
        double dz = az - sz;
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < px) return;
        dx /= len;
        dy /= len;
        dz /= len;
        int wide = Math.max(1, Math.min(q.w[0], (int) Math.round(2 * half / px)));
        int total = (int) (len / px);
        int tall = q.h[0];
        double mx = eye.eye[0] - (sx + ax) / 2;
        double my = eye.eye[1] - (sy + ay) / 2;
        double mz = eye.eye[2] - (sz + az) / 2;
        double cx = dy * mz - dz * my;
        double cy = dz * mx - dx * mz;
        double cz = dx * my - dy * mx;
        double n = Math.sqrt(cx * cx + cy * cy + cz * cz);
        if (n < 1e-6) return;
        if (use.boss) {
            double piped = s.piped(n < Math.max(PIPE_NEAR, BOSS_END_ON * Math.sqrt(mx * mx + my * my + mz * mz)), now);
            if (piped > 0) pipe(l, q, frame, wide, total, px, age, faint(argb, piped), sx, sy, sz, dx, dy, dz);
            if (piped >= 1) return;
            argb = faint(argb, 1 - piped);
        }
        if (l.cap != null && n < END_ON * Math.sqrt(mx * mx + my * my + mz * mz)) {
            Piece ball = l.cap;
            int gap = Math.max(1, wide / 4);
            int f = ball.n <= 1 ? 0 : Math.floorMod((int) Math.floor(age * ball.fps), ball.n);
            boolean from = mx * dx + my * dy + mz * dz < 0;
            for (int at = l.add ? total - 1 : 0; at < total; at += gap) {
                double far = total <= 1 ? 1 : (from ? at : total - 1 - at) / (double) (total - 1);
                int k = ball.pick(Math.max(3, (int) Math.round(wide * (0.3 + 0.3 * far))));
                double x = sx + dx * at * px;
                double y = sy + dy * at * px;
                double z = sz + dz * at * px;
                int col = near(argb, x, y, z);
                if (col == argb) card(ball, k, (f + at / gap) % ball.n, 0, px, x, y, z, 0, col, l.add);
            }
            return;
        }
        cx /= n;
        cy /= n;
        cz /= n;
        double out = wide * px * 0.12;
        double ox = (cy * dz - cz * dy) * out;
        double oy = (cz * dx - cx * dz) * out;
        double oz = (cx * dy - cy * dx) * out;
        int roll = l.middle ? (q.w[0] - wide) / 2 : l.plain ? 0 : Math.floorMod((int) Math.floor(l.spin * age * wide * 0.5), q.w[0]);
        int flow = (int) Math.floor(age * 20);
        for (int at = 0; at < total; at += BEAM_RUN) {
            int run = Math.min(BEAM_RUN, total - at);
            int end = Math.min(at, total - at - run) / BEAM_RUN;
            int v = tall - at % tall;
            run = Math.min(run, v);
            double mid = (at + run * 0.5) * px;
            double hl = run * px * 0.5;
            double x = sx + dx * mid + ox;
            double y = sy + dy * mid + oy;
            double z = sz + dz * mid + oz;
            int col = near(argb, x, y, z);
            if (col >>> 24 != 0) {
                int in = (int) Math.round(wide * (end == 0 ? 0.3 : end == 1 ? 0.15 : end == 2 ? 0.05 : 0));
                int left = in;
                int right = in;
                if (wide > 6 && !l.plain) {
                    left += (int) (hash(l.salt, (at / BEAM_RUN - flow) * 2L) * 3);
                    right += (int) (hash(l.salt, (at / BEAM_RUN - flow) * 2L + 1) * 3);
                }
                if (left + right >= wide) left = right = (wide - 1) / 2;
                double w = (wide - left - right) * px * 0.5;
                double off = (left - right) * px * 0.5;
                uv(q, 0, frame, roll + left, v - run, roll + wide - right, v);
                quad(x + cx * off, y + cy * off, z + cz * off, cx * w, cy * w, cz * w, dx * hl, dy * hl, dz * hl, col, l.add);
            }
            at += run - BEAM_RUN;
        }
    }

    private static int faint(int argb, double k) {
        return (int) ((argb >>> 24) * k) << 24 | argb & 0xFFFFFF;
    }

    private void pipe(Layer l, Piece q, int frame, int wide, int total, double px, double age, int argb, double sx, double sy, double sz,
            double dx, double dy, double dz) {
        double flat = Math.hypot(dx, dz);
        double ex = flat < 1e-6 ? 1 : -dz / flat;
        double ez = flat < 1e-6 ? 0 : dx / flat;
        double ox = -ez * dy;
        double oy = ez * dx - ex * dz;
        double oz = ex * dy;
        double out = wide * px * 0.5;
        double length = total * px;
        int tall = q.h[0];
        int lanes = (int) Math.max(24, Math.min(l.add ? 44 : 96, 2 * Math.PI * out / 0.09));
        for (int j = 0; j < lanes; j++) {
            double g = 2 * Math.PI * (j + 0.8 * hash(l.salt, j)) / lanes;
            double c = Math.cos(g);
            double o = Math.sin(g);
            double nx = ex * c + ox * o;
            double ny = oy * o;
            double nz = ez * c + oz * o;
            double tx = ox * c - ex * o;
            double ty = oy * c;
            double tz = oz * c - ez * o;
            double r = out * (0.12 + 0.88 * Math.pow(hash(l.salt, j + 100), 1.3));
            double gone = age * PIPE_SPEED * (0.85 + 0.3 * hash(l.salt, j + 200)) + PIPE_RUN * hash(l.salt, j + 300);
            for (int k = (int) Math.floor(-gone / PIPE_RUN); k * PIPE_RUN + gone < length; k++) {
                long id = j * 1009L + k * 7L;
                double from = k * PIPE_RUN + gone;
                double run = PIPE_RUN * (0.5 + 0.5 * hash(l.salt, id));
                double to = Math.min(length, from + run);
                from = Math.max(0, from);
                if (to - from < px) continue;
                double mid = (from + to) * 0.5;
                double x = sx + dx * mid + nx * r;
                double y = sy + dy * mid + ny * r;
                double z = sz + dz * mid + nz * r;
                double off = Math.sqrt(
                        (x - eye.eye[0]) * (x - eye.eye[0]) + (y - eye.eye[1]) * (y - eye.eye[1]) + (z - eye.eye[2]) * (z - eye.eye[2]));
                if (off < PIPE_SHORT - 1 || hash(l.salt, id + 3) > 0.2 + 0.7 * clamp01((off - 2.5) / 6)) continue;
                if (off < PIPE_SHORT + 1 && to - from > 1) {
                    to = Math.min(to, mid + 0.5);
                    from = Math.max(from, mid - 0.5);
                }
                int col = near(argb, x, y, z);
                if (col >>> 24 == 0) continue;
                boolean close = off < PIPE_FLECKS;
                if (l.cap != null && !l.add && (close || hash(l.salt, id + 4) < 0.16)) {
                    card(l.cap, l.cap.pick(close ? 3 + (int) (hash(l.salt, id + 5) * 4) : 2 + (int) (hash(l.salt, id + 5) * 3)), 0,
                            (int) (hash(l.salt, id + 10) * 16), px * 0.75, x, y, z, 0, col, false);
                    continue;
                }
                if (close && l.add) continue;
                int broad = Math.min(q.w[0], 3 + (int) (hash(l.salt, id + 6) * 3));
                int span = q.w[0] - broad;
                double pick = hash(l.salt, id + 7);
                int left = (int) (l.middle && hash(l.salt, id + 9) > 0.16 ? span * (0.25 + 0.5 * pick) : pick * (span + 1));
                int all = Math.max(1, Math.min(tall, (int) Math.round((to - from) / px)));
                int tip = off > 14 ? 0 : Math.min(2, all / 3);
                int v = (int) (hash(l.salt, id + 8) * (tall - all + 1));
                for (int part = 0; part < 5; part++) {
                    int in = part == 2 ? 0 : part == 1 || part == 3 ? 1 : 2;
                    int w = broad - in;
                    int rows = part == 2 ? all - 4 * tip : tip;
                    int down = part < 3 ? part * tip : all - (5 - part) * tip;
                    if (rows <= 0 || w <= 0) continue;
                    int cut = left + (in + part % 2) / 2;
                    double at = from + (down + rows * 0.5) * px;
                    double hw = w * px * 0.5;
                    double hl = rows * px * 0.5;
                    uv(q, 0, frame, cut, v + down, cut + w, v + down + rows);
                    quad(sx + dx * at + nx * r, sy + dy * at + ny * r, sz + dz * at + nz * r, tx * hw, ty * hw, tz * hw, dx * hl, dy * hl,
                            dz * hl, col, l.add);
                }
            }
        }
        double x = sx + dx * length;
        double y = sy + dy * length;
        double z = sz + dz * length;
        if (l.cap == null || (eye.eye[0] - x) * dx + (eye.eye[1] - y) * dy + (eye.eye[2] - z) * dz < 0) return;
        int col = near(argb, x, y, z);
        if (col >>> 24 != 0) {
            card(l.cap, l.cap.pick(wide), l.cap.n <= 1 ? 0 : Math.floorMod((int) Math.floor(age * l.cap.fps), l.cap.n), 0, px, x, y, z, 0,
                    col, l.add);
        }
    }

    private static final double BOSS_END_ON = 0.5;
    private static final double PIPE_NEAR = 6;
    private static final double PIPE_RUN = 2.6;
    private static final double PIPE_SPEED = 30;
    private static final double PIPE_SHORT = 4;
    private static final double PIPE_FLECKS = 5.5;

    private static int near(int argb, double px, double py, double pz) {
        return near(argb, px, py, pz, PASS_FADE);
    }

    private static int near(int argb, double px, double py, double pz, double over) {
        double dx = px - eye.eye[0];
        double dy = py - eye.eye[1];
        double dz = pz - eye.eye[2];
        double far = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double k = solid ? (far - 0.8) / 0.8 : (far - MaxMoveFx.NEAR_EYE) / over;
        return k >= 1 ? argb : k <= 0 ? argb & 0xFFFFFF : (int) ((argb >>> 24) * Math.ceil(k * 4) / 4) << 24 | argb & 0xFFFFFF;
    }

    private static void box(Piece q, int frame, double px, double cx, double cy, double cz, double e1x, double e1y, double e1z, double e2x,
            double e2y, double e2z, double e3x, double e3y, double e3z, double h1, double h2, double h3, int argb, long g) {
        int most = q.w[0];
        int n1 = Math.max(1, Math.min(most, (int) Math.round(2 * h1 / px)));
        int n2 = Math.max(1, Math.min(q.h[0], (int) Math.round(2 * h2 / px)));
        int n3 = Math.max(1, Math.min(most, (int) Math.round(2 * h3 / px)));
        h1 = n1 * px * 0.5;
        h2 = n2 * px * 0.5;
        h3 = n3 * px * 0.5;
        for (int f = 0; f < 6; f++) {
            int k = f >> 1;
            double s = (f & 1) == 0 ? 1 : -1;
            double nx = k == 0 ? e1x : k == 1 ? e2x : e3x;
            double ny = k == 0 ? e1y : k == 1 ? e2y : e3y;
            double nz = k == 0 ? e1z : k == 1 ? e2z : e3z;
            double hn = k == 0 ? h1 : k == 1 ? h2 : h3;
            nx *= s;
            ny *= s;
            nz *= s;
            double fxc = cx + nx * hn;
            double fyc = cy + ny * hn;
            double fzc = cz + nz * hn;
            if (nx * (eye.eye[0] - fxc) + ny * (eye.eye[1] - fyc) + nz * (eye.eye[2] - fzc) <= 0) continue;
            double wx, wy, wz, hx, hy, hz, hw, hh;
            int tw, th;
            if (k == 1) {
                wx = e1x;
                wy = e1y;
                wz = e1z;
                hw = h1;
                tw = n1;
                hx = e3x;
                hy = e3y;
                hz = e3z;
                hh = h3;
                th = n3;
            } else {
                wx = k == 0 ? e3x : e1x;
                wy = k == 0 ? e3y : e1y;
                wz = k == 0 ? e3z : e1z;
                hw = k == 0 ? h3 : h1;
                tw = k == 0 ? n3 : n1;
                hx = e2x;
                hy = e2y;
                hz = e2z;
                hh = h2;
                th = n2;
            }
            int u0 = (int) (hash(g, f * 2L) * (q.w[0] - tw + 1));
            int v0 = (int) (hash(g, f * 2L + 1) * (q.h[0] - th + 1));
            uv(q, 0, frame, u0, v0, u0 + tw, v0 + th);
            double light = ny > 0.5 ? 1 : ny < -0.5 ? 0.5 : Math.abs(nx) > Math.abs(nz) ? 0.65 : 0.82;
            int c = argb & 0xFF000000 | (int) ((argb >> 16 & 255) * light) << 16 | (int) ((argb >> 8 & 255) * light) << 8
                    | (int) ((argb & 255) * light);
            quad(fxc, fyc, fzc, wx * hw, wy * hw, wz * hw, hx * hh, hy * hh, hz * hh, c, false);
        }
    }

    private static void uv(Piece q, int k, int frame, double x0, double y0, double x1, double y1) {
        atlas = q.atlas;
        float e = 0.01f;
        float u = q.x[k] + frame % q.cols[k] * q.stride[k];
        float v = q.y[k] + frame / q.cols[k] * q.h[k];
        UV[0] = UV[6] = (float) (u + x0 + e) * q.iw;
        UV[2] = UV[4] = (float) (u + x1 - e) * q.iw;
        UV[1] = UV[3] = (float) (v + y1 - e) * q.ih;
        UV[5] = UV[7] = (float) (v + y0 + e) * q.ih;
    }

    private static void quad(double cx, double cy, double cz, double a, double b, double c, double d, double e, double f, int argb,
            boolean add) {
        P[0] = cx - a - d;
        P[1] = cy - b - e;
        P[2] = cz - c - f;
        P[3] = cx + a - d;
        P[4] = cy + b - e;
        P[5] = cz + c - f;
        P[6] = cx + a + d;
        P[7] = cy + b + e;
        P[8] = cz + c + f;
        P[9] = cx - a + d;
        P[10] = cy - b + e;
        P[11] = cz - c + f;
        sink.quad(P, UV, argb, add);
    }
}
