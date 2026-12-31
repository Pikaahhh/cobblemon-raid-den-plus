package dev.raiddenplus.megafight;

// If it really charges for longer or shorter than the effect does then that part gets stretched to fit
record FxClock(double start, double realCharge, double effectCharge) {
    FxClock(double start) { this(start, 0, 0); }
    boolean isStretched() { return realCharge > 0 && effectCharge > 0 && realCharge != effectCharge; }

    double effectTime(double now) {
        double elapsed = now - start;
        if (!isStretched()) return elapsed;
        if (elapsed < realCharge) return elapsed * effectCharge / realCharge;
        return elapsed - realCharge + effectCharge;
    }

    double realTime(double effectTime) {
        if (!isStretched()) return effectTime;
        if (effectTime < effectCharge) return effectTime * realCharge / effectCharge;
        return effectTime - effectCharge + realCharge;
    }

    double extraTime(double from, double to) { return effectTime(to) - effectTime(from) - (to - from); }
}
