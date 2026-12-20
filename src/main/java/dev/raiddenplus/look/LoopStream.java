package dev.raiddenplus.look;

import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.ChunkedSampleByteBuf;
import net.minecraft.client.sounds.JOrbisAudioStream;
import org.jetbrains.annotations.Nullable;

import javax.sound.sampled.AudioFormat;
import java.io.BufferedInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;

/**
 * A looping music stream that plays its file from the start once and then repeats only the part between its loop points,
 * sample-exact. Vanilla's looping stream would replay the whole file. The raid themes in RaidMusic.LOOPS use it (LoopStreamMixin).
 * <p>At the seam, one pass runs fade frames past the loop end while the next fades in from the loop start, so the slightly
 * different Vorbis coding at the two places never clicks. Later passes reopen the file from memory and decode through the intro
 * without playing it. A file whose sample rate doesn't match its loop points is looped whole, with a warning.
 */
public final class LoopStream implements AudioStream {
    public record Loop(long start, long end, int fade, int rate) {}

    private static final int MAX_RESTARTS_PER_READ = 4;
    private final BufferedInputStream input;
    private final Loop loop;
    private final int channels;
    private final float[] tail;
    private JOrbisAudioStream decoder;
    private long position;
    private boolean repeating;
    private @Nullable ChunkedSampleByteBuf out;
    /**
     * The first frame heard of the first pass, and the nanoTime it was worked out at while it still has to catch up (0 otherwise).
     */
    private long first;
    private long firstAsked;
    /** The fade in of a stream that opens partway in, so it doesn't start with a click. */
    private static final double SOFT_SECONDS = 0.03;

    public LoopStream(InputStream in, Loop loop) throws IOException {
        this.input = new BufferedInputStream(in);
        this.input.mark(Integer.MAX_VALUE);
        this.decoder = new JOrbisAudioStream(unclosed());
        this.channels = decoder.getFormat().getChannels();
        int rate = Math.round(decoder.getFormat().getSampleRate());
        if (rate != loop.rate()) {
            RaidDenPlus.LOGGER.warn("Music file is {} Hz but its loop points are for {} Hz, looping the whole file instead", rate, loop.rate());
            loop = new Loop(0, Long.MAX_VALUE / 4, 0, rate);
        }
        this.loop = loop;
        this.tail = new float[loop.fade() * channels];
    }

    /**
     * Opens partway in, at the frame a clock had reached at nanoTime asked. Call it before the first read. Decoding up to the frame
     * takes a moment, which catchUp makes up for.
     */
    public void startAt(long frame, long asked) {
        if (frame <= 0 || frame >= loop.end()) return;
        first = frame;
        firstAsked = asked;
    }

    @Override
    public AudioFormat getFormat() {
        return decoder.getFormat();
    }

    @Override
    public ByteBuffer read(int expectedSize) throws IOException {
        ChunkedSampleByteBuf buffer = new ChunkedSampleByteBuf(expectedSize + 8192);
        out = buffer;
        int restarts = 0;
        try {
            while (buffer.size() < expectedSize) {
                boolean more = decoder.readChunk(this::route);
                if (!more || position >= (loop.end() + loop.fade()) * channels) {
                    if (++restarts > MAX_RESTARTS_PER_READ) break;
                    restart();
                }
            }
        } finally {
            out = null;
        }
        return buffer.get();
    }

    private void route(float sample) {
        long p = position++;
        long frame = p / channels;
        if (frame >= loop.end()) {
            if (frame < loop.end() + loop.fade()) tail[(int) (p - loop.end() * channels)] = sample;
            return;
        }
        if (!repeating) {
            if (frame < first) return;
            if (firstAsked != 0) {
                catchUp();
                if (frame < first) return;
            }
            long in = frame - first;
            int soft = first == 0 ? 0 : (int) (SOFT_SECONDS * loop.rate());
            out.accept(in < soft ? sample * in / soft : sample);
            return;
        }
        if (frame < loop.start()) return;
        long into = frame - loop.start();
        if (into < loop.fade()) {
            float w = (into + 0.5f) / loop.fade();
            out.accept(tail[(int) (p - loop.start() * channels)] * (1 - w) + sample * w);
        } else {
            out.accept(sample);
        }
    }

    /** Moves the first frame on by the time since it was worked out, unless that runs past the loop's end. */
    private void catchUp() {
        long late = Math.max(0, Math.round((System.nanoTime() - firstAsked) / 1e9 * loop.rate()));
        firstAsked = 0;
        if (first + late < loop.end()) first += late;
    }

    private void restart() throws IOException {
        decoder.close();
        input.reset();
        decoder = new JOrbisAudioStream(unclosed());
        position = 0;
        repeating = true;
    }

    private InputStream unclosed() {
        return new FilterInputStream(input) {
            @Override
            public void close() {
            }
        };
    }

    @Override
    public void close() throws IOException {
        decoder.close();
        input.close();
    }
}
