package dev.raiddenplus.look;

/**
 * The rules that keep a LoopStream playing through a client stall, applied by LoopStreamChannelMixin. A streamed sound has four 1 s
 * buffers queued, refilled only on a client tick, and vanilla releases any channel whose source has stopped, so a longer stall
 * would end the theme. A deeper queue (topUp) covers shorter stalls, and a source that ran dry plays on from where it was
 * (reprime).
 */
public final class MusicStall {
    /** How many buffers of 1 s a stream keeps queued once it is playing. */
    public static final int DEPTH = 12;
    /** OpenAL's source states (AL10). */
    public static final int AL_PLAYING = 0x1012, AL_PAUSED = 0x1013, AL_STOPPED = 0x1014;

    private MusicStall() {
    }

    /** Whether a source ran dry and should play again: stopped with buffers queued, and nothing asked it to stop. */
    public static boolean reprime(int state, int queued, boolean stopAsked) {
        return state == AL_STOPPED && queued > 0 && !stopAsked;
    }

    /** How many more buffers to queue after an update: one at a time up to DEPTH, none once the source is stopped. */
    public static int topUp(int state, int queued, boolean stopAsked) {
        return !stopAsked && (state == AL_PLAYING || state == AL_PAUSED) && queued < DEPTH ? 1 : 0;
    }

    /** The file's frame after playing this many frames from the start, going round its loop. */
    public static long frameAt(long played, long loopStart, long loopEnd) {
        long frame = Math.max(0, played);
        return loopEnd > loopStart && frame >= loopEnd ? loopStart + (frame - loopStart) % (loopEnd - loopStart) : frame;
    }
}
