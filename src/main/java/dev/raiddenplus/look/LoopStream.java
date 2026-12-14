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
 * A looping music stream that plays its file from the start once and then repeats only the part between its loop points, sample-exact.
 * The raid themes in RaidMusic.LOOPS stream through it (LoopStreamMixin); vanilla's looping stream would replay the whole file from the
 * top. At the seam, one pass runs fade frames on past the loop end while the next pass fades in from the loop start, so the slightly
 * different Vorbis coding at the two places never meets as a step. Later passes reopen the file from memory and decode through the
 * intro without playing it. A file whose sample rate doesn't match its loop points is looped whole, with a warning.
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
            out.accept(sample);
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
