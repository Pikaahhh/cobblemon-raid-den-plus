package dev.raiddenplus.battleanim.gestures;

import java.util.List;

import static dev.raiddenplus.battleanim.ModelParts.mix;

// Don't change the order, packets send the number
public final class Gestures {
    public static final int MEGA = 0;
    public static final int TERA = 1;
    public static final int DYNAMAX = 2;
    public static final int FORM = 3;
    public static final int CHEER = 4;
    public static final int READY = 5;
    public static final int SIGNAL = 6;
    public static final int TERA_CATCH = 7;
    public static final int MEGA_RING = 8;
    public static final Gesture DYNAMAX_BEHIND = createDynamax(DynamaxGesture::applyBehind);
    private static final List<Gesture> ALL = List.of(createRaise(MEGA), createRaise(TERA), createDynamax(DynamaxGesture::apply),
            createRaise(FORM), new Gesture(CHEER, 0.5, CheerGesture.SECONDS, 0, 0, CheerGesture::apply),
            new Gesture(READY, ReadyGesture.ARM_DOWN, ReadyGesture.END, 0, 0, ReadyGesture::apply),
            new Gesture(SIGNAL, SignalGesture.SECONDS + 5, SignalGesture.SECONDS, SignalGesture.SECONDS + 5, SignalGesture.SECONDS,
            SignalGesture::apply), new Gesture(TERA_CATCH, TeraCatchGesture.RELEASE, TeraCatchGesture.SECONDS, TeraCatchGesture.RELEASE, 0,
            TeraCatchGesture::apply), new Gesture(MEGA_RING, MegaRingGesture.RELEASE, MegaRingGesture.END, MegaRingGesture.PRESS,
            MegaRingGesture.END - 0.2, MegaRingGesture::apply));

    private static Gesture createRaise(int kind) {
        return new Gesture(kind, RaiseGesture.RELEASE, RaiseGesture.END, RaiseGesture.HOLD_AT, RaiseGesture.END - 0.3, RaiseGesture::apply);
    }

    private static Gesture createDynamax(Gesture.Moves moves) {
        return new Gesture(DYNAMAX, DynamaxGesture.RELEASE, DynamaxGesture.END, DynamaxGesture.RELEASE, 0, moves);
    }

    public static Gesture fromKind(int kind) { return ALL.get(kind >= 0 && kind < ALL.size() ? kind : FORM); }

    static void bend(double[] arm, double weight, double... to) {
        for (int i = 0; i < 3; i++) arm[i] = mix(arm[i], to[i], weight);
    }

    // There's 20 keys a second like the animations in the real games
    static double sample(double[] keys, double time) {
        double frame = Math.min(keys.length - 1.0001, time / 0.05);
        int i = (int) Math.floor(frame);
        return mix(keys[i], keys[i + 1], frame - i);
    }
}
