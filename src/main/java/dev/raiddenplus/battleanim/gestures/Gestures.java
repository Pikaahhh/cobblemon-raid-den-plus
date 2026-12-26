package dev.raiddenplus.battleanim.gestures;

import dev.raiddenplus.battleanim.BattleMotions;

import java.util.List;

import static dev.raiddenplus.battleanim.Motion.smooth;

/** All trainer gestures, looked up by kind. */
public final class Gestures {
    public static final int MEGA = 0;
    public static final int TERA = 1;
    public static final int DYNAMAX = 2;
    public static final int FORM = 3;
    public static final int CHEER = 4;
    public static final int READY = 5;
    public static final int SIGNAL = 6;
    public static final int CATCH = 7;
    public static final int RING = 8;
    private static final List<Gesture> ALL = List.of(new RaiseGesture(MEGA, "mega"), new RaiseGesture(TERA, "tera"), new DynamaxGesture(),
            new RaiseGesture(FORM, "form"), new CheerGesture(), new ReadyGesture(), new SignalGesture(), new TeraCatchGesture(),
            new MegaRingGesture());

    public static final Gesture DYNAMAX_BEHIND = new DynamaxGesture(true);

    private Gestures() {
    }

    public static Gesture of(int kind) {
        for (Gesture g : ALL) {
            if (g.kind() == kind) return g;
        }
        return ALL.get(FORM);
    }

    public static Gesture held(Gesture g, double hold) {
        return hold <= 0 || g instanceof DynamaxGesture ? g : new Held(g, hold);
    }

    static double build(double q, double hold) {
        double in = smooth(q / IN);
        double out = smooth((hold - q) / OUT);
        return in * out * (0.45 + 0.55 * smooth(q / hold));
    }

    static final double IN = 0.4;
    static final double OUT = 0.35;

    public static boolean retime(Gesture g, double hold, double u) {
        if (g instanceof Mirrored m) g = m.g;
        if (!(g instanceof Held h) || u >= h.g.holdAt() + h.hold) return false;
        h.hold = Math.max(Math.max(0, u - h.g.holdAt()), hold);
        return true;
    }

    public static Gesture mirrored(Gesture g) {
        if (g instanceof DynamaxGesture) return g;
        return g instanceof Mirrored m ? m.g : new Mirrored(g);
    }

    static void mirror(BattleMotions.Body b) {
        b.hipX = -b.hipX;
        b.twist = -b.twist;
        b.side = -b.side;
        b.headY = -b.headY;
        b.headZ = -b.headZ;
        b.yaw = -b.yaw;
        double up = b.raUp;
        b.raUp = b.laUp;
        b.laUp = up;
        for (int i = 0; i < 3; i++) {
            double r = b.ra[i];
            double l = b.la[i];
            b.ra[i] = i == 0 ? l : -l;
            b.la[i] = i == 0 ? r : -r;
        }
        double rfX = b.rfX;
        double rfZ = b.rfZ;
        b.rfX = -b.lfX;
        b.rfZ = b.lfZ;
        b.lfX = -rfX;
        b.lfZ = rfZ;
    }

    private record Mirrored(Gesture g) implements Gesture {
        @Override
        public int kind() {
            return g.kind();
        }

        @Override
        public String id() {
            return g.id() + "_left";
        }

        @Override
        public double release() {
            return g.release();
        }

        @Override
        public double length() {
            return g.length();
        }

        @Override
        public double holdAt() {
            return g.holdAt();
        }

        @Override
        public double itemUntil() {
            return g.itemUntil();
        }

        @Override
        public void apply(BattleMotions.Body b, double u, double aim) {
            mirror(b);
            g.apply(b, u, -aim);
            mirror(b);
        }
    }

    private static final class Held implements Gesture {
        final Gesture g;
        volatile double hold;

        Held(Gesture g, double hold) {
            this.g = g;
            this.hold = hold;
        }

        @Override
        public int kind() {
            return g.kind();
        }

        @Override
        public String id() {
            return g.id();
        }

        @Override
        public double release() {
            return g.release() + hold;
        }

        @Override
        public double length() {
            return g.length() + hold;
        }

        @Override
        public double holdAt() {
            return g.holdAt();
        }

        @Override
        public double itemUntil() {
            return g.itemUntil() + hold;
        }

        @Override
        public void apply(BattleMotions.Body b, double u, double aim) {
            double h0 = g.holdAt();
            if (u < h0) {
                g.apply(b, u, aim);
                return;
            }
            if (u >= h0 + hold) {
                g.apply(b, u - hold, aim);
                return;
            }
            double q = u - h0;
            double k = build(q, hold);
            g.apply(b, h0, aim);
            g.charge(b, k, q);
            double amp = k * (0.4 + 1.1 * q / hold);
            b.ra[0] += amp * Math.sin(2 * Math.PI * 7 * q);
        }
    }
}
