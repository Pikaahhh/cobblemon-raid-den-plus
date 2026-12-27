package dev.raiddenplus.megafight;

import dev.raiddenplus.maxmove.MaxMoveFx;
import dev.raiddenplus.maxmove.MaxMoveFx.Body;
import dev.raiddenplus.maxmove.MaxMoveFx.Painter;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleBinaryOperator;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;

/** How the Mega fight's hand-made move effects look. */
final class HandFx {
    static final int STAR_Y = 58;
    static final int DIZZY = 59;
    static final int BLADE = 60;
    static final int TWINKLE = 61;
    static final int RAY = 62;
    static final int SPIRAL = 63;
    static final int CREST = 251;
    static final int GEM = 252;
    static final int FLAKE = 253;
    static final int ARC = 254;
    static final int RIPPLE = 255;
    static final int LAVA = MaxMoveFx.FIST;

    static final int BOSS_NUM = 2000;
    static final int ABSOL_DARK_PULSE = 2399;
    static final int T_NORMAL = 0;
    static final int T_FIGHTING = 1;
    static final int T_FLYING = 2;
    static final int T_POISON = 3;
    static final int T_GROUND = 4;
    static final int T_ROCK = 5;
    static final int T_BUG = 6;
    static final int T_GHOST = 7;
    static final int T_STEEL = 8;
    static final int T_FIRE = 9;
    static final int T_WATER = 10;
    static final int T_GRASS = 11;
    static final int T_ELECTRIC = 12;
    static final int T_PSYCHIC = 13;
    static final int T_ICE = 14;
    static final int T_DRAGON = 15;
    static final int T_DARK = 16;
    static final int T_FAIRY = 17;
    static final double TAIL = 1.2;
    static final double NO_RELEASE = 3;

    static final class Shot {
        final int id;
        final double at;
        final double[] from, vel;
        final double radius, life, grow;
        final double floor;
        final boolean area;
        double spent = -1;
        boolean ray;
        final List<double[]> legs = new ArrayList<>(0);
        private double[] madeFrom, madeVel;

        private double pipedAt = Double.NaN;
        private boolean drawn;

        double piped(boolean along, double now) {
            if (Double.isNaN(pipedAt) && along) pipedAt = drawn && now - at > 0.12 ? now : now - 1;
            drawn = true;
            return Double.isNaN(pipedAt) ? 0 : Math.max(0, Math.min(1, Math.ceil((now - pipedAt) / 0.3 * 4) / 4));
        }

        private double[] boxFrom, boxVel;
        double over;
        boolean left;
        private int rider;
        private double[] off;

        private double bow;
        private double bowed = 1;

        void bows(double high, double time) {
            bow = high;
            bowed = time;
        }

        double above(double s) {
            double k = s / bowed;
            return bow == 0 ? 0 : k <= 1 ? 4 * bow * k * (1 - k) : Math.max(4 * bow * k * (1 - k), floor + 0.1 - from[1] - vel[1] * s);
        }

        double[] way(double s) {
            return bow == 0 ? vel : new double[]{vel[0], vel[1] + 4 * bow * (1 - 2 * Math.max(0, Math.min(1, s / bowed))) / bowed, vel[2]};
        }

        void rides(int who, double x, double y, double z) {
            rider = who;
            off = new double[]{x, y, z};
        }

        void starts(double x, double y, double z) {
            if (boxFrom == null) {
                boxFrom = from.clone();
                boxVel = vel.clone();
            }
            double[] by = {x, y, z};
            for (int i = 0; i < 3; i++) {
                from[i] = boxFrom[i] + by[i];
                vel[i] = boxVel[i] - by[i] / over;
            }
        }

        double[] boxFrom() {
            return boxFrom == null ? from : boxFrom;
        }

        double[] boxVel() {
            return boxVel == null ? vel : boxVel;
        }

        void turned(double by, double x, double z) {
            if (madeFrom == null) {
                madeFrom = from.clone();
                madeVel = vel.clone();
            }
            double c = Math.cos(by);
            double s = Math.sin(by);
            double dx = madeFrom[0] - x;
            double dz = madeFrom[2] - z;
            from[0] = x + dx * c - dz * s;
            from[2] = z + dx * s + dz * c;
            vel[0] = madeVel[0] * c - madeVel[2] * s;
            vel[2] = madeVel[0] * s + madeVel[2] * c;
        }

        void lead(double s) {
            if (madeVel == null) madeVel = vel.clone();
            double[] end = {from[0] + madeVel[0] * life, from[1] + madeVel[1] * life, from[2] + madeVel[2] * life};
            for (double[] l : legs) {
                double k = Math.max(0, Math.min(1, (s - l[0]) / Math.max(1e-3, l[1])));
                for (int i = 0; i < 3; i++) {
                    end[i] += (l[2 + i] - end[i]) * k;
                }
            }
            for (int i = 0; i < 3; i++) {
                vel[i] = (end[i] - from[i]) / life;
            }
        }

        Shot(int id, double at, double[] from, double[] vel, double radius, double life, double grow, double floor, boolean area) {
            this.id = id;
            this.at = at;
            this.from = from;
            this.vel = vel;
            this.radius = radius;
            this.life = life;
            this.grow = grow;
            this.floor = floor;
            this.area = area;
        }

        Shot grounded(double height) {
            Shot s = new Shot(id, at, from, vel, radius, life, grow, height, area);
            s.spent = spent;
            s.ray = ray;
            s.rider = rider;
            s.off = off;
            s.bows(bow, bowed);
            return s;
        }

        Shot later(double seconds) {
            if (seconds == 0) return this;
            Shot s = new Shot(id, at + seconds, from, vel, radius, life, grow, floor, area);
            s.spent = spent < 0 ? spent : spent + seconds;
            s.ray = ray;
            s.rider = rider;
            s.off = off;
            s.bows(bow, bowed);
            return s;
        }

        double[] ground(double s) {
            double[] q = pos(s);
            return new double[]{q[0], floor + 0.04, q[2]};
        }

        boolean flies() {
            return len(vel) > 1e-3;
        }

        double[] pos(double s) {
            double k = Math.max(0, Math.min(s, spent >= 0 ? spent - at : life));
            double[] at = add(from, mul(vel, k));
            at[1] += above(k);
            return at;
        }

        double reach(double s) {
            return grow <= 0 ? radius : radius * Math.max(0.05, Math.min(1, s / grow));
        }

        double end() {
            return spent >= 0 ? Math.min(spent, at + life) : at + life;
        }
    }

    static double eased(double t) {
        return t <= 0 ? 0 : t >= 1 ? 1 : (1 - Math.cos(Math.PI * t)) / 2;
    }

    static final class Use {
        final String move;
        final int num, type;
        final boolean boss, big, area;
        boolean physical;
        boolean shoots, beam;
        double[] mouth;
        double[][] mouths;
        String from = "";
        double level = 0.5;
        final long seed;
        final Effect fx;
        double charge;
        double release = -1;
        double loop;
        double dropped = -1;
        double due = -1;
        Body user, target;
        double[] spot;
        double radius;
        double[] dashTo, dashFrom;
        double[][] dashVia;
        final double[][] seen = new double[13][];

        double[] field;
        double[] door;
        DoubleBinaryOperator floor;

        boolean ordinary() {
            return battle || staged && !fight;
        }

        double view;
        double viewed = -1;
        double dashAt = -1;
        double dashFor;
        boolean beside;
        boolean behind;
        boolean lifts, follows;
        boolean holds;
        double raised;
        Body own;
        int across;
        final List<Shot> shots = new ArrayList<>();
        final List<double[]> turns = new ArrayList<>(0);

        boolean staged, stays, back;
        boolean battle, fight;
        Body stand;
        int part;
        double lead;
        boolean apart, settles;

        void settles(double gathers) {
            settles = true;
            charge = dropped = gathers + BattleParts.HOLD;
        }

        void ride() {
            for (Shot s : shots) {
                Body b = s.rider == 1 ? user : s.rider == 2 ? target : null;
                if (b == null) continue;
                s.from[0] = b.x() + s.off[0];
                s.from[1] = b.y() + s.off[1];
                s.from[2] = b.z() + s.off[2];
            }
        }

        void turn(double t) {
            for (Shot s : shots) {
                if (!s.legs.isEmpty()) s.lead(t - s.at);
            }
            if (turns.isEmpty()) return;
            for (Shot s : shots) {
                if (s.ray) s.turned(round(t) - round(s.at), turns.getLast()[3], turns.getLast()[4]);
            }
        }

        private double round(double t) {
            double sum = 0;
            for (double[] r : turns) {
                sum += r[2] * eased((t - r[0]) / r[1]);
            }
            return sum;
        }

        final List<double[]> hits = new ArrayList<>();

        Use(String move, int num, int type, boolean boss, boolean big, boolean area, long seed, Effect fx) {
            this.move = move;
            this.num = num;
            this.type = type;
            this.boss = boss;
            this.big = big;
            this.area = area;
            this.seed = seed;
            this.fx = fx;
        }

        Scene scene(boolean landed) {
            Body t = target;
            if (t == null && spot != null) t = new Body(spot[0], spot[1], spot[2], 1, 1);
            return new Scene(move, user, t == null ? new Body[0] : new Body[]{t}, landed, seed, 0);
        }

        double[] aim() {
            double[] to = target != null ? target.feet() : spot;
            if (to == null || user == null) return new double[]{0, 0, 1};
            double dx = to[0] - user.x();
            double dz = to[2] - user.z();
            double n = Math.hypot(dx, dz);
            return n < 1e-4 ? new double[]{0, 0, 1} : new double[]{dx / n, 0, dz / n};
        }

        double ku() {
            return user == null ? 1 : Math.max(1, user.h());
        }

        double spentBy() {
            double end = release >= 0 ? release + loop : charge + NO_RELEASE;
            for (Shot s : shots) {
                end = Math.max(end, s.end());
            }
            for (double[] h : hits) {
                end = Math.max(end, h[0]);
            }
            if (dashAt >= 0) end = Math.max(end, dashAt + dashFor);
            if (dropped >= 0) end = Math.min(end, dropped);
            return end;
        }
    }

    abstract static class Effect {
        abstract void draw(Use u, double t, Painter p);

        double length(Use u) {
            return u.spentBy() + TAIL;
        }
    }

    private static final Effect TYPE_AREA = new FxTypeArea();
    private static final Effect TYPE_SHOT = new FxTypeShot();
    static final String BIG_FIELD = "bigfield";
    static final String STUN = "stun";
    static final String SECOND = "@second";

    private HandFx() {
    }

    static Effect effect(String move, int num, boolean big, boolean area) {
        FxScripts.Script script = big && num != ABSOL_DARK_PULSE ? FxScripts.script(BIG_FIELD, 0) : FxScripts.script(move, num);
        if (script != null) return new FxScript(script);
        return area ? TYPE_AREA : TYPE_SHOT;
    }

    static Effect effect(String move, int num, boolean big, boolean area, boolean second) {
        return effect(second && !big && FxScripts.script(move + SECOND, num) != null ? move + SECOND : move, num, big, area);
    }

    static final int[] DARK_RGB = {0x9A9280, 0xA0461A, 0x4A84C0, 0x5C1C80, 0x6E4E24, 0x5E5034, 0x4E7010, 0x3A2470, 0x5A6678, 0xB02A08,
            0x1846A8, 0x22700E, 0xB08A00, 0xA0245C, 0x3A90C0, 0x2E22A0, 0x4A0820, 0xC04A90};

    static int main(int type) {
        return ZaFxBits.typeRgb(type, false);
    }

    static int light(int type) {
        return ZaFxBits.typeRgb(type, true);
    }

    static int dark(int type) {
        return DARK_RGB[Math.floorMod(type, DARK_RGB.length)];
    }

    static void ready(Use u, double t, Painter p) {
        double shown = t - u.lead;
        if (u.ordinary() || u.apart || shown < 0) return;
        if (u.user == null || u.back || u.stays && u.stand != null
                && Math.abs(u.user.x() - u.stand.x()) + Math.abs(u.user.y() - u.stand.y()) + Math.abs(u.user.z() - u.stand.z()) > 0.5
                || t < 0 || t > u.charge || (u.release >= 0 && t > u.release) || (u.dropped >= 0 && t > u.dropped))
            return;
        Body b = u.stays && u.stand != null ? u.stand : u.user;
        if (u.boss && HandFxClient.floats(b)) return;
        int c = u.boss ? 0xFFFFFF : main(u.type);
        int l = u.boss ? 0xFFFFFF : light(u.type);
        double k = u.charge <= 0 ? 1 : t / u.charge;
        double r = Math.max(0.6, b.half() + 0.25);
        double in = quarter(Math.min(1, shown / 0.12));
        double[] feet = {b.x(), b.y() + 0.04, b.z()};
        p.flat(RING, feet, r, t * 0.8, argb(c, 0.9 * in), true);
        p.flat(SHOCK, feet, r * (1.7 - 0.7 * smooth(k)), -t * 0.5, argb(l, 0.7 * in * quarter(0.4 + 0.6 * k)), true);
        for (int i = 0; i < 6; i++) {
            double cyc = t / 0.5 + hash(u.seed + 31, i);
            double age = cyc - Math.floor(cyc);
            double az = 2 * Math.PI * (i + hash(u.seed + 32, (long) cyc * 7 + i)) / 6;
            double[] at = {b.x() + Math.cos(az) * r * 0.9, b.y() + b.h() * 0.6 * age, b.z() + Math.sin(az) * r * 0.9};
            p.sprite(SPARK, at, 0.12 * (3 - Math.floor(age * 3)) / 3 * Math.max(1, b.h() * 0.4), argb(i % 2 == 0 ? l : c, 0.9 * in), true);
        }
    }

    static void edge(Painter p, double[] centre, double r, int rgb, int inner, double a, double turn) {
        double[] at = {centre[0], centre[1] + 0.05, centre[2]};
        p.flat(RING, at, r, turn, argb(rgb, a), true);
        p.flat(RING, at, r * 0.94, -turn, argb(inner, 0.7 * a), true);
    }

    static void star(Painter p, double[] at, double half, double ang, int rgb, double a) {
        p.spin(STAR_Y | STILL, at, half, ang, argb(rgb, a), false);
    }

    static double[] ground(Body b) {
        return new double[]{b.x(), b.y() + 0.04, b.z()};
    }

    static double[] ground(double[] at, double floor) {
        return new double[]{at[0], floor + 0.04, at[2]};
    }

    static double[] turn(double[] d, double a) {
        double c = Math.cos(a);
        double s = Math.sin(a);
        return new double[]{d[0] * c - d[2] * s, 0, d[0] * s + d[2] * c};
    }

    static double ramp(double t, double from, double span) {
        return clamp01((t - from) / Math.max(1e-6, span));
    }
}
