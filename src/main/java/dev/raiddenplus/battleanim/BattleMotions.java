package dev.raiddenplus.battleanim;

import dev.raiddenplus.battleanim.gestures.Gesture;
import dev.raiddenplus.battleanim.styles.SendStyle;
import dev.raiddenplus.battleanim.styles.SendStyles;

import static dev.raiddenplus.battleanim.Motion.curve;
import static dev.raiddenplus.battleanim.Motion.smooth;

/** Trainer battle animations, in plain Java with no Minecraft types so they can be sampled outside the game. */
public final class BattleMotions {
    public static final double LEG = 12;
    private static final double HIP = 1.9;
    public static final int HEAD = Motion.HEAD;
    public static final int BODY = Motion.BODY;
    public static final int RIGHT_ARM = Motion.RIGHT_ARM;
    public static final int LEFT_ARM = Motion.LEFT_ARM;
    public static final int RIGHT_LEG = Motion.RIGHT_LEG;
    public static final int LEFT_LEG = Motion.LEFT_LEG;
    static final int X = Motion.X;
    static final int Y = Motion.Y;
    static final int Z = Motion.Z;
    static final int XR = Motion.XR;
    static final int YR = Motion.YR;
    static final int ZR = Motion.ZR;
    public static final int NONE = 0;
    public static final int THROW = 1;
    public static final int RECALL = 2;
    public static final int TRANSFORM = 3;

    public static final class Timing {
        public static final double STANCE_FADE = 0.25;
        public static final double BREATH = 4.4;
        public static final double SHIFT_A = 8.7;
        public static final double SHIFT_B = 13.1;
        public static final double FLIGHT = 0.5;
        public static final double CATCH = 0.6;
        public static final double HOLD_END = 0.9;
        public static final double BALL_AWAY = 1.2;
        public static final double RECALL_LENGTH = 1.45;
        public static final double CUT = 0.25;
        public static final double EDGE = 0.12;

        private Timing() {
        }
    }

    private BattleMotions() {
    }

    public static final class Body {
        public double hipX, hipZ, upY, lean, twist, side, headX, headY, headZ;
        public final double[] ra = new double[3];
        public final double[] la = new double[3];
        public double rfX, rfZ, lfX, lfZ;
        public double yaw;
        public double air;
        public double hold;
        public double bigR, bigX, bigY, bigZ, bigOn;
        public double laUp;
        public double raUp;
        public double rfUp, lfUp, rfTurn, lfTurn;
        public double planted;
        public double hipTurn;

        double[] fields() {
            return new double[]{hipX, hipZ, upY, lean, twist, side, headX, headY, headZ, ra[0], ra[1], ra[2], la[0], la[1], la[2], rfX, rfZ,
                    lfX, lfZ, yaw, air, hold, bigR, bigX, bigY, bigZ, bigOn, laUp, rfUp, lfUp, rfTurn, lfTurn, planted, hipTurn, raUp};
        }

        void set(double[] f) {
            hipX = f[0];
            hipZ = f[1];
            upY = f[2];
            lean = f[3];
            twist = f[4];
            side = f[5];
            headX = f[6];
            headY = f[7];
            headZ = f[8];
            for (int i = 0; i < 3; i++) {
                ra[i] = f[9 + i];
                la[i] = f[12 + i];
            }
            rfX = f[15];
            rfZ = f[16];
            lfX = f[17];
            lfZ = f[18];
            yaw = f[19];
            air = f[20];
            hold = f[21];
            bigR = f[22];
            bigX = f[23];
            bigY = f[24];
            bigZ = f[25];
            bigOn = f[26];
            laUp = f[27];
            rfUp = f[28];
            lfUp = f[29];
            rfTurn = f[30];
            lfTurn = f[31];
            planted = f[32];
            hipTurn = f[33];
            raUp = f[34];
        }

        public Body copy() {
            Body b = new Body();
            b.set(fields());
            return b;
        }

        public static Body mix(Body a, Body b, double w) {
            if (w <= 0) return a;
            if (w >= 1) return b;
            double[] x = a.fields();
            double[] y = b.fields();
            for (int i = 0; i < x.length; i++) {
                double d = y[i] - x[i];
                if (i >= 3 && i <= 14 || i == 19) d = Math.IEEEremainder(d, 360);
                x[i] += d * w;
            }
            Body m = new Body();
            m.set(x);
            return m;
        }
    }

    public static void stance(Body b, double age) {
        double breath = Math.sin(age * 2 * Math.PI / Timing.BREATH);
        double shift = 0.65 * Math.sin(age * 2 * Math.PI / Timing.SHIFT_A) + 0.35 * Math.sin(age * 2 * Math.PI / Timing.SHIFT_B + 1.3);
        b.lean = 6 - 0.8 * breath;
        b.upY = -0.25 * breath;
        b.twist = 12 + 1.2 * Math.sin(age * 2 * Math.PI / 6.3 + 0.7);
        b.hipZ = -0.5;
        b.hipX = 0.7 * shift;
        b.side = -1.4 * shift;
        b.rfX = -1.9;
        b.lfX = 1.9;
        b.rfZ = 1.5;
        b.lfZ = -2.5;
        b.ra[0] = -17 + 1.5 * breath;
        b.ra[2] = 12 + 1.2 * breath;
        b.la[0] = -30 + 1.0 * breath;
        b.la[2] = -12 - 1.2 * breath;
        b.headX = 1 + 0.9 * Math.sin(age * 2 * Math.PI / 5.3 + 1);
        b.headY = 1.4 * Math.sin(age * 2 * Math.PI / 6.1) + 0.5 * Math.sin(age * 2 * Math.PI / 2.7 + 2);
        b.headZ = 0.8 * shift;
    }

    public static void recall(Body b, double u, double aim) {
        double c = Timing.CATCH;
        double h = Timing.HOLD_END;
        double end = Timing.RECALL_LENGTH;
        if (u <= 0 || u >= end) return;
        b.ra[0] += curve(u, 0, 0, 0.08, 9, 0.30, -76, 0.42, -66, c, -63, c + 0.09, -80, c + 0.22, -69, h, -68, 1.12, -16, 1.28, 6, end, 0);
        b.ra[2] += curve(u, 0, 0, 0.08, 2, 0.30, -6, 0.42, -5, h, -5, 1.12, -1, 1.28, 2, end, 0);
        b.la[0] += curve(u, 0, 0, 0.30, 24, 0.42, 20, h, 20, 1.2, -4, end, 0);
        b.la[2] += curve(u, 0, 0, 0.30, -12, 0.42, -10, h, -10, 1.2, 1, end, 0);
        b.twist += curve(u, 0, 0, 0.08, 3, 0.30, -12, 0.42, -9, h, -9, 1.12, 2, 1.28, 1, end, 0);
        b.lean += curve(u, 0, 0, 0.30, 4, 0.42, 3, c, 4.5, c + 0.08, 2, c + 0.2, 4, h, 4, 1.12, -0.5, end, 0);
        b.upY += curve(u, 0, 0, 0.08, 0.25, 0.30, -0.15, 0.42, 0.05, c, 0, c + 0.08, -0.35, c + 0.2, 0, end, 0);
        b.hipZ += curve(u, 0, 0, 0.30, -0.8, h, -0.8, 1.3, 0.1, end, 0);
        b.headX += curve(u, 0, 0, 0.30, 5, c, 3, c + 0.08, 1, h, 3, 1.2, -1, end, 0);
        double towards = aim * curve(u, 0, 0, 0.30, 1, h, 1, 1.25, 0, end, 0);
        b.twist += 0.4 * towards;
        b.ra[1] += 0.6 * towards;
        b.headY += 0.7 * towards;
    }

    public static Motion.Pose pose(Body b) {
        Motion.Pose q = new Motion.Pose();
        q.hipX = b.hipX;
        q.hipZ = b.hipZ;
        q.upY = b.upY;
        q.lean = b.lean;
        q.twist = b.twist;
        q.side = b.side;
        q.headX = b.headX;
        q.headY = b.headY;
        q.headZ = b.headZ;
        System.arraycopy(b.ra, 0, q.ra, 0, 3);
        System.arraycopy(b.la, 0, q.la, 0, 3);
        double t = Math.toRadians(b.hipTurn);
        double in = HIP * (1 - Math.cos(t));
        double along = HIP * Math.sin(t);
        double right = leg(q.rl, b.rfX - b.hipX - in, b.rfZ - b.hipZ - along);
        double left = leg(q.ll, b.lfX - b.hipX + in, b.lfZ - b.hipZ + along);
        double low = Math.max(right, left);
        q.hipY = LEG - (low + (Math.min(right, left) - low) * b.planted) - b.air;
        return q;
    }

    private static void foot(float[] leg, double[] aim, double planted, double air, double up, double turn) {
        double deep = LEG * Math.cos(Math.toRadians(aim[0])) * Math.cos(Math.toRadians(aim[2]));
        leg[Y] += (float) ((2 * LEG - deep - air - leg[Y]) * planted - up);
        if (turn == 0) return;
        double[] e = Quat.toEuler(Quat.mul(Quat.euler(leg[XR], leg[YR], leg[ZR]), Quat.euler(0, Math.toRadians(turn), 0)));
        leg[XR] = (float) e[0];
        leg[YR] = (float) e[1];
        leg[ZR] = (float) e[2];
    }

    static double leg(double[] leg, double dx, double dz) {
        double n = Math.sqrt(dx * dx + dz * dz);
        if (n > 0.95 * LEG) {
            dx *= 0.95 * LEG / n;
            dz *= 0.95 * LEG / n;
        }
        double dy = Math.sqrt(LEG * LEG - dx * dx - dz * dz);
        leg[0] = Math.toDegrees(Math.asin(dz / LEG));
        leg[1] = 0;
        leg[2] = Math.toDegrees(Math.atan2(-dx, dy));
        return dy;
    }

    public static void build(Motion.Rig r, Body b) {
        Motion.Pose q = pose(b);
        Motion.build(r, q);
        r.part[LEFT_ARM][Y] -= (float) b.laUp;
        r.part[RIGHT_ARM][Y] -= (float) b.raUp;
        if (b.hipTurn != 0) {
            double t = Math.toRadians(b.hipTurn);
            double in = HIP * (1 - Math.cos(t));
            double along = HIP * Math.sin(t);
            r.part[RIGHT_LEG][X] += (float) in;
            r.part[RIGHT_LEG][Z] += (float) along;
            r.part[LEFT_LEG][X] -= (float) in;
            r.part[LEFT_LEG][Z] -= (float) along;
        }
        foot(r.part[RIGHT_LEG], q.rl, b.planted, b.air, b.rfUp, b.hipTurn + b.rfTurn);
        foot(r.part[LEFT_LEG], q.ll, b.planted, b.air, b.lfUp, b.hipTurn - b.lfTurn);
        if (b.yaw != 0) turn(r, b.yaw);
        clearHead(r, b.hold);
    }

    public static final double HEAD_SPARE = 0.1;
    static final double ARM_GIVE = 45;
    static final double HEAD_GIVE = 30;

    static void clearHead(Motion.Rig r, double hold) {
        for (int arm : new int[]{RIGHT_ARM, LEFT_ARM}) {
            if (headDepth(r, arm) <= 0) continue;
            double share = 1 - Math.max(0, Math.min(1, hold));
            if (share > 0) swingOut(r, arm, share);
            if (headDepth(r, arm) > 0) tipHead(r, arm);
        }
    }

    public static double headDepth(Motion.Rig r, int arm) {
        return headDepth(r, arm, null);
    }

    static double headDepth(Motion.Rig r, int arm, double[] away) {
        float[] a = r.part[arm];
        float[] h = r.part[HEAD];
        double x0 = arm == RIGHT_ARM ? -3 : -1;
        double x1 = arm == RIGHT_ARM ? 1 : 3;
        double pad = HEAD_SPARE;
        return boxOverlap(a, new double[]{x0, 3, -2}, new double[]{x1, 10, 2}, h, new double[]{-4 - pad, -8 - pad, -4 - pad},
                new double[]{4 + pad, pad, 4 + pad}, away);
    }

    public static double boxOverlap(float[] pa, double[] alo, double[] ahi, float[] pb, double[] blo, double[] bhi, double[] away) {
        double[] qa = Quat.euler(pa[XR], pa[YR], pa[ZR]);
        double[] qb = Quat.euler(pb[XR], pb[YR], pb[ZR]);
        double[][] ua = {Quat.rotate(qa, new double[]{1, 0, 0}), Quat.rotate(qa, new double[]{0, 1, 0}),
                Quat.rotate(qa, new double[]{0, 0, 1})};
        double[][] ub = {Quat.rotate(qb, new double[]{1, 0, 0}), Quat.rotate(qb, new double[]{0, 1, 0}),
                Quat.rotate(qb, new double[]{0, 0, 1})};
        double[] ha = {(ahi[0] - alo[0]) / 2, (ahi[1] - alo[1]) / 2, (ahi[2] - alo[2]) / 2};
        double[] hb = {(bhi[0] - blo[0]) / 2, (bhi[1] - blo[1]) / 2, (bhi[2] - blo[2]) / 2};
        double[] ca = add(new double[]{pa[X], pa[Y], pa[Z]},
                Quat.rotate(qa, new double[]{(alo[0] + ahi[0]) / 2, (alo[1] + ahi[1]) / 2, (alo[2] + ahi[2]) / 2}));
        double[] cb = add(new double[]{pb[X], pb[Y], pb[Z]},
                Quat.rotate(qb, new double[]{(blo[0] + bhi[0]) / 2, (blo[1] + bhi[1]) / 2, (blo[2] + bhi[2]) / 2}));
        double[] t = sub(cb, ca);
        double least = Double.MAX_VALUE;
        double[][] axes = new double[15][];
        for (int i = 0; i < 3; i++) {
            axes[i] = ua[i];
            axes[3 + i] = ub[i];
            for (int j = 0; j < 3; j++) {
                double[] c = {ua[i][1] * ub[j][2] - ua[i][2] * ub[j][1], ua[i][2] * ub[j][0] - ua[i][0] * ub[j][2],
                        ua[i][0] * ub[j][1] - ua[i][1] * ub[j][0]};
                axes[6 + 3 * i + j] = c;
            }
        }
        for (double[] axis : axes) {
            double n = len(axis);
            if (n < 1e-6) continue;
            double[] l = scale(axis, 1 / n);
            double ra = 0;
            double rb = 0;
            for (int i = 0; i < 3; i++) {
                ra += ha[i] * Math.abs(dot(ua[i], l));
                rb += hb[i] * Math.abs(dot(ub[i], l));
            }
            double o = ra + rb - Math.abs(dot(t, l));
            if (o < least) {
                least = o;
                if (away != null) {
                    double sign = dot(t, l) > 0 ? -1 : 1;
                    away[0] = l[0] * sign;
                    away[1] = l[1] * sign;
                    away[2] = l[2] * sign;
                }
            }
        }
        return least;
    }

    private static void swingOut(Motion.Rig r, int arm, double share) {
        float[] a = r.part[arm];
        float[] body = r.part[BODY];
        float[] h = r.part[HEAD];
        float[] keep = a.clone();
        double[] q = Quat.euler(a[XR], a[YR], a[ZR]);
        double[] along = Quat.rotate(q, new double[]{0, 1, 0});
        double[] mid = add(new double[]{a[X], a[Y], a[Z]}, Quat.rotate(q, new double[]{arm == RIGHT_ARM ? -1 : 1, 6.5, 0}));
        double[] off = sub(mid, add(new double[]{h[X], h[Y], h[Z]}, Quat.rotate(Quat.euler(h[XR], h[YR], h[ZR]), new double[]{0, -4, 0})));
        double[] axis = cross(along, scale(off, 1 / Math.max(1e-9, len(off))));
        if (len(axis) < 0.3) {
            axis = cross(along, Quat.rotate(Quat.euler(body[XR], body[YR], body[ZR]), new double[]{arm == RIGHT_ARM ? -1 : 1, 0, 0}));
        }
        if (len(axis) < 1e-6) return;
        axis = scale(axis, 1 / len(axis));
        double lo = 0;
        double hi = ARM_GIVE;
        if (turnClears(r, arm, keep, q, axis, hi)) {
            for (int i = 0; i < 16; i++) {
                double m = (lo + hi) / 2;
                if (turnClears(r, arm, keep, q, axis, m)) {
                    hi = m;
                } else {
                    lo = m;
                }
            }
        }
        turnPart(a, keep, q, axis, hi * share);
    }

    private static void tipHead(Motion.Rig r, int arm) {
        float[] h = r.part[HEAD];
        float[] a = r.part[arm];
        float[] keep = h.clone();
        double[] q = Quat.euler(h[XR], h[YR], h[ZR]);
        double[] up = Quat.rotate(q, new double[]{0, -1, 0});
        double[] mid = add(new double[]{a[X], a[Y], a[Z]},
                Quat.rotate(Quat.euler(a[XR], a[YR], a[ZR]), new double[]{arm == RIGHT_ARM ? -1 : 1, 6.5, 0}));
        double[] off = sub(mid, new double[]{h[X], h[Y], h[Z]});
        off = sub(off, scale(up, dot(off, up)));
        double[] axis = cross(off, up);
        if (len(axis) < 1e-6) return;
        axis = scale(axis, 1 / len(axis));
        double lo = 0;
        double hi = HEAD_GIVE;
        turnPart(h, keep, q, axis, hi);
        if (headDepth(r, arm) <= 0) {
            for (int i = 0; i < 16; i++) {
                double m = (lo + hi) / 2;
                turnPart(h, keep, q, axis, m);
                if (headDepth(r, arm) <= 0) {
                    hi = m;
                } else {
                    lo = m;
                }
            }
        }
        turnPart(h, keep, q, axis, hi);
    }

    private static boolean turnClears(Motion.Rig r, int part, float[] keep, double[] q, double[] axis, double deg) {
        turnPart(r.part[part], keep, q, axis, deg);
        return part == HEAD || headDepth(r, part) <= 0;
    }

    private static void turnPart(float[] p, float[] keep, double[] q, double[] axis, double deg) {
        double half = Math.toRadians(deg) / 2;
        double s = Math.sin(half);
        double[] e = Quat.toEuler(Quat.mul(new double[]{axis[0] * s, axis[1] * s, axis[2] * s, Math.cos(half)}, q));
        System.arraycopy(keep, 0, p, 0, 6);
        p[XR] = (float) e[0];
        p[YR] = (float) e[1];
        p[ZR] = (float) e[2];
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    static void turn(Motion.Rig r, double yaw) {
        double a = Math.toRadians(yaw);
        double c = Math.cos(a);
        double s = Math.sin(a);
        double[] q = Quat.euler(0, a, 0);
        for (int i = 0; i < 6; i++) {
            float[] p = r.part[i];
            double x = p[X];
            double z = p[Z];
            p[X] = (float) (x * c + z * s);
            p[Z] = (float) (-x * s + z * c);
            double[] e = Quat.toEuler(Quat.mul(q, Quat.euler(p[XR], p[YR], p[ZR])));
            p[XR] = (float) e[0];
            p[YR] = (float) e[1];
            p[ZR] = (float) e[2];
        }
    }

    public static void blend(Motion.Rig r, Body b, double w) {
        blend(r, b, new double[]{w, w, w, w, w, w});
    }

    public static void blend(Motion.Rig r, Body b, double[] weights) {
        double most = 0;
        for (double w : weights) {
            most = Math.max(most, w);
        }
        if (most <= 0) return;
        Motion.Rig battle = new Motion.Rig();
        for (int i = 0; i < 6; i++) {
            System.arraycopy(r.part[i], 0, battle.part[i], 0, 6);
        }
        build(battle, b);
        lay(r, battle, weights);
    }

    private static void lay(Motion.Rig r, Motion.Rig battle, double[] weights) {
        for (int i = 0; i < 6; i++) {
            float[] a = r.part[i];
            float[] t = battle.part[i];
            double w = weights[i];
            if (w <= 0) continue;
            if (w >= 1) {
                System.arraycopy(t, 0, a, 0, 6);
                continue;
            }
            for (int k = X; k <= Z; k++) {
                a[k] = (float) (a[k] + (t[k] - a[k]) * w);
            }
            double[] e = Quat.toEuler(Quat.slerp(Quat.euler(a[XR], a[YR], a[ZR]), Quat.euler(t[XR], t[YR], t[ZR]), w));
            a[XR] = (float) e[0];
            a[YR] = (float) e[1];
            a[ZR] = (float) e[2];
        }
    }

    public static void act(Motion.Rig r, Body b, double w) {
        float[] head = r.part[HEAD];
        float[] look = head.clone();
        head[XR] = head[YR] = head[ZR] = 0;
        Motion.Rig built = new Motion.Rig();
        for (int i = 0; i < 6; i++) {
            System.arraycopy(r.part[i], 0, built.part[i], 0, 6);
        }
        build(built, b);
        System.arraycopy(look, 0, head, 0, 6);
        lay(r, built, new double[]{w, w, w, w, w, w});
    }

    static final double BALL_ALONG = 10.5;
    static final double BALL_X_WIDE = -1;
    static final double BALL_X_SLIM = -0.5;
    static final double BALL_FORWARD = -0.6;

    public static double[] ball(float[] arm, boolean slim) {
        return along(arm, slim ? BALL_X_SLIM : BALL_X_WIDE, BALL_ALONG, BALL_FORWARD);
    }

    public static final double HOLD_ALONG = 8.5;

    private static double[] holdTo(double[] face, double[] ideal, double[] rq, double gap) {
        double reach = Math.sqrt(1 + HOLD_ALONG * HOLD_ALONG);
        double d = len(face);
        double[] axis = scale(face, 1 / d);
        if (d >= reach + gap || d <= Math.abs(reach - gap)) return scale(axis, reach);
        double along = (d * d + reach * reach - gap * gap) / (2 * d);
        double h = Math.sqrt(Math.max(0, reach * reach - along * along));
        double[] centre = scale(axis, along);
        double[] off = sub(ideal, centre);
        off = sub(off, scale(axis, dot(off, axis)));
        double n = len(off);
        if (n < 1e-9) off = Quat.rotate(rq, new double[]{0, 0, 1});
        return add(centre, scale(off, h / Math.max(1e-9, len(off))));
    }

    public static final double BIG_PRESS = 0.3;

    public static void gripBig(Body b, double w, double under) {
        if (w <= 0 || b.bigR <= 0) return;
        b.hold = Math.max(b.hold, Math.min(1, w));
        double lean = Math.toRadians(b.lean);
        double twist = Math.toRadians(b.twist);
        double side = Math.toRadians(b.side);
        double[] body = Quat.euler(lean, twist, side);
        double[] centre = Quat.rotate(body, new double[]{b.bigX, b.bigY - 12, b.bigZ});
        double gap = b.bigR + BIG_PRESS;
        for (int k = 0; k < 2; k++) {
            boolean right = k == 0;
            double[] arm = right ? b.ra : b.la;
            double[] shoulder = Quat.rotate(body, new double[]{right ? -5 : 5, -10, 0});
            double[] q = Quat.euler(Math.toRadians(arm[0]) + lean, Math.toRadians(arm[1]) + twist, Math.toRadians(arm[2]) + side);
            double[] face = sub(centre, shoulder);
            double[] side0 = Quat.rotate(body, new double[]{right ? -1 : 1, under, -0.15});
            double[] ideal = add(face, scale(side0, gap / len(side0)));
            double[] to = holdTo(face, ideal, q, gap);
            double[] now = Quat.rotate(q, new double[]{right ? 1 : -1, HOLD_ALONG, 0});
            double[] u = scale(now, 1 / len(now));
            double[] v = scale(to, 1 / len(to));
            double[] arc = {u[1] * v[2] - u[2] * v[1], u[2] * v[0] - u[0] * v[2], u[0] * v[1] - u[1] * v[0], 1 + dot(u, v)};
            double m = Math.sqrt(arc[0] * arc[0] + arc[1] * arc[1] + arc[2] * arc[2] + arc[3] * arc[3]);
            if (m < 1e-9) continue;
            for (int i = 0; i < 4; i++) {
                arc[i] /= m;
            }
            double[] e = Quat.toEuler(Quat.mul(arc, q));
            double[] held = {Math.toDegrees(e[0] - lean), Math.toDegrees(e[1] - twist), Math.toDegrees(e[2] - side)};
            for (int i = 0; i < 3; i++) {
                arm[i] += Math.IEEEremainder(held[i] - arm[i], 360) * Math.min(1, w);
            }
        }
    }

    public static double[] bigAt(float[] body, float[] rightArm, boolean slim, Body b) {
        double[] big = along(body, b.bigX, b.bigY, b.bigZ);
        if (b.bigOn >= 1) return big;
        double[] palm = ball(rightArm, slim);
        double w = Math.max(0, b.bigOn);
        return new double[]{palm[0] + (big[0] - palm[0]) * w, palm[1] + (big[1] - palm[1]) * w, palm[2] + (big[2] - palm[2]) * w};
    }

    public static double[] bigAt(float[] body, double x, double y, double z) {
        return along(body, x, y, z);
    }

    public static final double STONE_OUT = 3.75;
    public static final double STONE_DOWN = 8;
    public static final double SLIM_HAND = 0.5;

    public static double[] stone(float[] arm, boolean left, boolean slim) {
        double[] p = along(arm, (left ? 1 : -1) * STONE_OUT, STONE_DOWN, 0);
        if (slim) p[0] += left ? -SLIM_HAND : SLIM_HAND;
        return p;
    }

    public static final double ORB_SCALE = 1.2;
    public static final double ORB_EMBLEM = 5 * 0.5 * ORB_SCALE;

    public static final double ARM_END = 10;
    public static final double ORB_RADIUS = 5 * 0.5 * ORB_SCALE;
    public static final double ORB_SINK = 2;

    public static double[] orb(float[] rightArm, boolean slim) {
        return along(rightArm, slim ? BALL_X_SLIM : BALL_X_WIDE, ARM_END + ORB_RADIUS - ORB_SINK, 0);
    }

    public static double[] orbEmblem(float[] rightArm, boolean slim) {
        double[] c = orb(rightArm, slim);
        return new double[]{c[0], c[1], c[2] - ORB_EMBLEM};
    }

    private static double[] add(double[] a, double[] b) {
        return new double[]{a[0] + b[0], a[1] + b[1], a[2] + b[2]};
    }

    private static double[] sub(double[] a, double[] b) {
        return new double[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }

    private static double[] scale(double[] a, double k) {
        return new double[]{a[0] * k, a[1] * k, a[2] * k};
    }

    private static double dot(double[] a, double[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    private static double len(double[] a) {
        return Math.sqrt(dot(a, a));
    }

    private static double[] along(float[] arm, double x, double y, double z) {
        double[] p = Quat.rotate(Quat.euler(arm[XR], arm[YR], arm[ZR]), new double[]{x, y, z});
        return new double[]{arm[X] + p[0], arm[Y] + p[1], arm[Z] + p[2]};
    }

    public static double[] world(double[] px, double bodyYawDegrees, double scale) {
        double vx = -px[0] / 16 * scale;
        double vy = (1.501 - px[1] / 16) * scale;
        double vz = px[2] / 16 * scale;
        double yaw = Math.toRadians(bodyYawDegrees);
        double c = -Math.cos(yaw);
        double s = Math.sin(yaw);
        return new double[]{vx * c + vz * s, vy, -vx * s + vz * c};
    }

    public static final class Track {
        double on = Double.NaN;
        double off = Double.NaN;
        final double phase;
        Act act, prev;

        record Act(int kind, double start, double aim, SendStyle style, Gesture gesture) {
            double length() {
                return kind == THROW ? style.length() : kind == TRANSFORM ? gesture.length() : Timing.RECALL_LENGTH;
            }
        }

        public Track(double phase) {
            this.phase = phase;
        }

        public boolean inBattle() {
            return !Double.isNaN(on) && Double.isNaN(off);
        }

        public double sinceOff(double now) {
            return Double.isNaN(off) ? Double.NaN : now - off;
        }

        public void battle(boolean in, double now) {
            if (in == inBattle()) return;
            if (in) {
                double shown = stanceWeight(now);
                on = now - Timing.STANCE_FADE * inverseSmooth(shown);
                off = Double.NaN;
            } else {
                off = now;
            }
        }

        public void start(int kind, double now, double aim) {
            start(kind, now, aim, SendStyles.get(SendStyles.OVERHAND));
        }

        public void start(int kind, double now, double aim, SendStyle style) {
            prev = acting(now) != NONE ? act : null;
            act = new Act(kind, now, Math.max(-45, Math.min(45, aim)), style == null ? SendStyles.get(SendStyles.OVERHAND) : style, null);
        }

        public void gesture(double now, double aim, Gesture gesture) {
            prev = acting(now) != NONE ? act : null;
            SendStyle style = act == null ? SendStyles.get(SendStyles.OVERHAND) : act.style;
            act = new Act(TRANSFORM, now, Math.max(-45, Math.min(45, aim)), style, gesture);
        }

        public void skip(double seconds) {
            if (act == null) return;
            act = new Act(act.kind, act.start - seconds, act.aim, act.style, act.gesture);
            prev = null;
        }

        public SendStyle style() {
            return act == null ? SendStyles.get(SendStyles.OVERHAND) : act.style;
        }

        public int acting(double now) {
            return act != null && now - act.start < act.length() ? act.kind : NONE;
        }

        public double actTime(double now) {
            return act == null ? Double.NaN : now - act.start;
        }

        double stanceWeight(double now) {
            if (Double.isNaN(on)) return 0;
            double in = smooth((now - on) / Timing.STANCE_FADE);
            return Double.isNaN(off) ? in : Math.min(in, 1 - smooth((now - off) / Timing.STANCE_FADE));
        }

        double actWeight(double now) {
            if (acting(now) == NONE) return 0;
            double u = now - act.start;
            double len = act.length();
            return Math.min(smooth(u / Timing.EDGE), 1 - smooth((u - (len - Timing.EDGE)) / Timing.EDGE));
        }

        public double weight(double now) {
            return Math.max(stanceWeight(now), actWeight(now));
        }

        public boolean done(double now) {
            return !inBattle() && stanceWeight(now) <= 0 && acting(now) == NONE;
        }

        public Body body(double now) {
            Body b = new Body();
            stance(b, now + phase);
            if (prev != null && act != null) {
                double cut = now - act.start;
                if (cut < Timing.CUT) {
                    Body p = b.copy();
                    apply(p, prev, now);
                    b = Body.mix(p, b, smooth(cut / Timing.CUT));
                } else {
                    prev = null;
                }
            }
            if (act != null) apply(b, act, now);
            return b;
        }

        private static void apply(Body b, Act a, double now) {
            double u = now - a.start;
            if (a.kind == THROW) {
                a.style.toss(b, u, a.aim);
            } else if (a.kind == RECALL) {
                recall(b, u, a.aim);
            } else if (a.kind == TRANSFORM) {
                b.hold = 0;
                a.gesture.apply(b, u, a.aim);
            }
        }

        private static double inverseSmooth(double y) {
            if (y <= 0) return 0;
            if (y >= 1) return 1;
            double lo = 0;
            double hi = 1;
            for (int i = 0; i < 30; i++) {
                double mid = (lo + hi) / 2;
                if (smooth(mid) < y) {
                    lo = mid;
                } else {
                    hi = mid;
                }
            }
            return (lo + hi) / 2;
        }
    }

    public static final class Quat {
        private Quat() {
        }

        public static double[] euler(double x, double y, double z) {
            double[] qx = {Math.sin(x / 2), 0, 0, Math.cos(x / 2)};
            double[] qy = {0, Math.sin(y / 2), 0, Math.cos(y / 2)};
            double[] qz = {0, 0, Math.sin(z / 2), Math.cos(z / 2)};
            return mul(mul(qz, qy), qx);
        }

        public static double[] mul(double[] a, double[] b) {
            return new double[]{a[3] * b[0] + a[0] * b[3] + a[1] * b[2] - a[2] * b[1],
                    a[3] * b[1] - a[0] * b[2] + a[1] * b[3] + a[2] * b[0], a[3] * b[2] + a[0] * b[1] - a[1] * b[0] + a[2] * b[3],
                    a[3] * b[3] - a[0] * b[0] - a[1] * b[1] - a[2] * b[2]};
        }

        public static double[] slerp(double[] a, double[] b, double t) {
            if (t <= 0) return a;
            if (t >= 1) return b;
            double dot = a[0] * b[0] + a[1] * b[1] + a[2] * b[2] + a[3] * b[3];
            double sign = 1;
            if (dot < 0) {
                dot = -dot;
                sign = -1;
            }
            double wa, wb;
            if (dot > 0.9995) {
                wa = 1 - t;
                wb = t;
            } else {
                double th = Math.acos(dot);
                double s = Math.sin(th);
                wa = Math.sin((1 - t) * th) / s;
                wb = Math.sin(t * th) / s;
            }
            wb *= sign;
            double[] q = {a[0] * wa + b[0] * wb, a[1] * wa + b[1] * wb, a[2] * wa + b[2] * wb, a[3] * wa + b[3] * wb};
            double n = Math.sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[3] * q[3]);
            for (int i = 0; i < 4; i++) {
                q[i] /= n;
            }
            return q;
        }

        public static double[] rotate(double[] q, double[] v) {
            double x = q[0];
            double y = q[1];
            double z = q[2];
            double w = q[3];
            double tx = 2 * (y * v[2] - z * v[1]);
            double ty = 2 * (z * v[0] - x * v[2]);
            double tz = 2 * (x * v[1] - y * v[0]);
            return new double[]{v[0] + w * tx + (y * tz - z * ty), v[1] + w * ty + (z * tx - x * tz), v[2] + w * tz + (x * ty - y * tx)};
        }

        public static double[] toEuler(double[] q) {
            double x = q[0];
            double y = q[1];
            double z = q[2];
            double w = q[3];
            double m00 = 1 - 2 * (y * y + z * z);
            double m10 = 2 * (x * y + z * w);
            double m20 = 2 * (x * z - y * w);
            double m21 = 2 * (y * z + x * w);
            double m22 = 1 - 2 * (x * x + y * y);
            double m11 = 1 - 2 * (x * x + z * z);
            double m12 = 2 * (y * z - x * w);
            double sy = -m20;
            if (sy >= 0.99999 || sy <= -0.99999) {
                return new double[]{Math.atan2(-m12, m11), Math.copySign(Math.PI / 2, sy), 0};
            }
            return new double[]{Math.atan2(m21, m22), Math.asin(sy), Math.atan2(m10, m00)};
        }
    }
}
