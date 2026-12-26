package dev.raiddenplus.look;

import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.ChunkedSampleByteBuf;
import net.minecraft.client.sounds.JOrbisAudioStream;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import javax.sound.sampled.AudioFormat;

/** A looping music stream that plays its file from the start once and then repeats only the part between its loop points, sample-exact. */
public final class LoopStream implements AudioStream {
    public record Loop(long start, long end, int fade, int rate) {
    }

    private static final int MAX_RESTARTS_PER_READ = 4;
    private final ByteArrayInputStream input;
    private final Loop loop;
    private final int channels;
    private final float[] tail;
    private JOrbisAudioStream decoder;
    private long position;
    private boolean repeating;
    private @Nullable ChunkedSampleByteBuf out;
    private long first;
    private long firstAsked;
    private static final double SOFT_SECONDS = 0.03;

    public LoopStream(InputStream in, Loop loop) throws IOException {
        try (in) {
            this.input = new ByteArrayInputStream(in.readAllBytes());
        }
        this.decoder = new JOrbisAudioStream(unclosed());
        this.channels = decoder.getFormat().getChannels();
        int rate = Math.round(decoder.getFormat().getSampleRate());
        if (rate != loop.rate()) {
            RaidDenPlus.LOGGER.warn("Music file is {} Hz but its loop points are for {} Hz, looping the whole file instead", rate,
                    loop.rate());
            loop = new Loop(0, Long.MAX_VALUE / 4, 0, rate);
        }
        this.loop = loop;
        this.tail = new float[loop.fade() * channels];
    }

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
