package dev.raiddenplus.look;

/** CutsceneHud's timing in plain Java, so it can be tested without the game. */
final class CutsceneHold {
    static final int LINGER = 12;
    static final int RELEASE_AFTER = 8;
    static final int TOAST_EVERY = 12;
    static final int LINE_EVERY = 5;
    long ticks;
    long lastScene = -1000;
    long nextToast;
    long nextLine;

    void on() {
        lastScene = ticks;
    }

    boolean hidden(boolean scene) {
        return scene || ticks - lastScene <= LINGER;
    }

    boolean holding(boolean scene) {
        return scene || ticks - lastScene <= LINGER + RELEASE_AFTER;
    }

    boolean releaseStarts() {
        boolean first = ticks - lastScene == LINGER + RELEASE_AFTER + 1;
        if (first) nextToast = nextLine = ticks;
        return first;
    }

    boolean toastDue() {
        if (ticks < nextToast) return false;
        nextToast = ticks + TOAST_EVERY;
        return true;
    }

    boolean lineDue() {
        if (ticks < nextLine) return false;
        nextLine = ticks + LINE_EVERY;
        return true;
    }
}
