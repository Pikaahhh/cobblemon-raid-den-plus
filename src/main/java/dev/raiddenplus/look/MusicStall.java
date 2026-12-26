package dev.raiddenplus.look;

/** The rules that keep a LoopStream playing through a client stall, applied by LoopStreamChannelMixin. */
public final class MusicStall {
    public static final int DEPTH = 12;
    public static final int AL_PLAYING = 0x1012;
    public static final int AL_PAUSED = 0x1013;
    public static final int AL_STOPPED = 0x1014;

    private MusicStall() {
    }

    public static boolean reprime(int state, int queued, boolean stopAsked) {
        return state == AL_STOPPED && queued > 0 && !stopAsked;
    }

    public static int topUp(int state, int queued, boolean stopAsked) {
        return !stopAsked && (state == AL_PLAYING || state == AL_PAUSED) && queued < DEPTH ? 1 : 0;
    }

    public static long frameAt(long played, long loopStart, long loopEnd) {
        long frame = Math.max(0, played);
        return loopEnd > loopStart && frame >= loopEnd ? loopStart + (frame - loopStart) % (loopEnd - loopStart) : frame;
    }
}
