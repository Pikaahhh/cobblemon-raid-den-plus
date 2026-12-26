package dev.raiddenplus.megafight;

/** The time in a move's effect, stretched to fit how long it charges. */
record FxClock(double start, double real, double look) {
    FxClock(double start) {
        this(start, 0, 0);
    }

    boolean paced() {
        return real > 0 && look > 0 && real != look;
    }

    double at(double now) {
        double s = now - start;
        return !paced() ? s : s < real ? s * look / real : s - real + look;
    }

    double when(double t) {
        return !paced() ? t : t < look ? t * real / look : t - look + real;
    }

    double gains(double from, double to) {
        return at(to) - at(from) - (to - from);
    }
}
