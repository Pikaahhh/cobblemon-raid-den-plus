package dev.raiddenplus.battleanim.gestures;

import dev.raiddenplus.battleanim.BattleMotions;

import java.util.List;

import static dev.raiddenplus.battleanim.Motion.smooth;

/** All trainer gestures, looked up by kind. The first four match arena.ArenaNet's transformation kinds. */
public final class Gestures {
    public static final int MEGA = 0, TERA = 1, DYNAMAX = 2, FORM = 3;
    /** Scarlet and Violet's raid cheer (CheerGesture, compat.SvRaidCheer). */
    public static final int CHEER = 4;
    /** Getting ready for a Max raid (ReadyGesture, compat.MaxRaidOpening). */
    public static final int READY = 5;
    /** Dynamax Energy gathering round the Max raid trainer whose turn it is to Dynamax (SignalGesture, compat.MaxSignalShow). */
    public static final int SIGNAL = 6;
    /** The throw of the Tera raid catch (TeraCatchGesture). */
    public static final int CATCH = 7;
    // every transformation but Dynamax uses the same raise; Dynamax has its own recall, growing ball and heavy throw
    private static final List<Gesture> ALL = List.of(new RaiseGesture(MEGA, "mega"), new RaiseGesture(TERA, "tera"), new DynamaxGesture(),
            new RaiseGesture(FORM, "form"), new CheerGesture(), new ReadyGesture(), new SignalGesture(), new TeraCatchGesture());

    /** The Dynamax thrown behind the trainer, turned round for it (arena.DynamaxBehind). */
    public static final Gesture DYNAMAX_BEHIND = new DynamaxGesture(true);

    private Gestures() {
    }

    /** The gesture for a kind (the form change's for an unknown one). */
    public static Gesture of(int kind) {
        for (Gesture g : ALL) if (g.kind() == kind) return g;
        return ALL.get(FORM);
    }

    /** The gesture with a hold, for the arena's transformation sequence. It starts with the close shot, runs to holdAt (item raised),
     *  holds there for hold seconds while the gathering builds (the gesture's charge plus a growing tremble), then carries on, so its
     *  release lands hold seconds later, on the effect's start. With no hold it returns the gesture itself. */
    public static Gesture held(Gesture g, double hold) {
        return hold <= 0 || g instanceof DynamaxGesture ? g : new Held(g, hold);
    }

    /** The building weight of a hold q seconds in (in over IN, out over OUT, rising through it). */
    static double build(double q, double hold) {
        double in = smooth(q / IN), out = smooth((hold - q) / OUT);
        return in * out * (0.45 + 0.55 * smooth(q / hold));
    }

    static final double IN = 0.4, OUT = 0.35;

    /** Changes a held gesture's hold while it plays, for when the server's timing for the effect arrives after it started. Returns false
     *  when g isn't held or its hold is already over (u seconds in). */
    public static boolean retime(Gesture g, double hold, double u) {
        if (g instanceof Mirrored m) g = m.g;
        if (!(g instanceof Held h) || u >= h.g.holdAt() + h.hold) return false;
        h.hold = Math.max(Math.max(0, u - h.g.holdAt()), hold);
        return true;
    }

    /** The gesture mirrored left to right, so the arm wearing the trainer's Mega Bracelet or Dynamax Band leads it. Turns, sideways
     *  moves and the aim are flipped too. */
    public static Gesture mirrored(Gesture g) {
        if (g instanceof DynamaxGesture) return g;   // the Dynamax ball is always in the right hand, as for every throw
        return g instanceof Mirrored m ? m.g : new Mirrored(g);
    }

    /** A body mirrored left to right (its own inverse). */
    static void mirror(BattleMotions.Body b) {
        b.hipX = -b.hipX;
        b.twist = -b.twist;
        b.side = -b.side;
        b.headY = -b.headY;
        b.headZ = -b.headZ;
        b.yaw = -b.yaw;
        for (int i = 0; i < 3; i++) {
            double r = b.ra[i], l = b.la[i];
            b.ra[i] = i == 0 ? l : -l;
            b.la[i] = i == 0 ? r : -r;
        }
        double rfX = b.rfX, rfZ = b.rfZ;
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
            double q = u - h0, k = build(q, hold);
            g.apply(b, h0, aim);
            g.charge(b, k, q);
            // the gathering's tremble, growing through the hold; raised arm only and kept small, since more reads as a shiver
            double amp = k * (0.4 + 1.1 * q / hold);
            b.ra[0] += amp * Math.sin(2 * Math.PI * 7 * q);
        }
    }
}
