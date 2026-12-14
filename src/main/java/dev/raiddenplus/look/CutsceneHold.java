package dev.raiddenplus.look;

/**
 * CutsceneHud's timing in plain Java, so it can be tested without the game. It counts client ticks, remembers the last tick a scene
 * was on, and decides when a held toast or chat line may go. hidden: a scene is on, or was LINGER ticks ago or less, so a hand-over to
 * the next scene never shows the HUD. holding: hidden plus RELEASE_AFTER ticks. After that held toasts go one every TOAST_EVERY ticks
 * and chat lines one every LINE_EVERY, both starting on the first tick past holding.
 */
final class CutsceneHold {
    static final int LINGER = 12, RELEASE_AFTER = 8, TOAST_EVERY = 12, LINE_EVERY = 5;
    long ticks, lastScene = -1000, nextToast, nextLine;

    /** A scene is on now. */
    void on() {
        lastScene = ticks;
    }

    boolean hidden(boolean scene) {
        return scene || ticks - lastScene <= LINGER;
    }

    boolean holding(boolean scene) {
        return scene || ticks - lastScene <= LINGER + RELEASE_AFTER;
    }

    /** The first tick past holding: both queues start going. */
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
