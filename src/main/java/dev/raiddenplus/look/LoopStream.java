package dev.raiddenplus.look;

import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.sounds.*;

import java.io.*;
import java.nio.ByteBuffer;
import javax.sound.sampled.AudioFormat;

public final class LoopStream implements AudioStream {
    // All in samples. Whatever's after the end gets mixed into the start or you'd hear the loop click
    public record Loop(long startFrame, long endFrame, int fadeFrames, int sampleRate) {
        public long getFrameAfter(long playedFrames) {
            long frame = Math.max(0, playedFrames);
            if (endFrame > startFrame && frame >= endFrame) {
                return startFrame + (frame - startFrame) % (endFrame - startFrame);
            }
            return frame;
        }
    }

    private static final int MAX_RESTARTS_PER_READ = 4;
    private static final double FADE_IN_SECONDS = 0.03;
    private final ByteArrayInputStream input;
    private final Loop loop;
    private final int channels;
    private final float[] fadeTail;
    private JOrbisAudioStream decoder;
    private long position;
    private long firstFrame;
    private long firstAskedAt;
    private boolean isRepeating;

    public LoopStream(InputStream file, Loop loop) throws IOException {
        try (file) {
            input = new ByteArrayInputStream(file.readAllBytes());
        }
        decoder = openDecoder();
        channels = decoder.getFormat().getChannels();
        int sampleRate = Math.round(decoder.getFormat().getSampleRate());
        if (sampleRate != loop.sampleRate) {
            RaidDenPlus.LOGGER.warn("Music file is {} Hz but its loop points are for {} Hz, looping the whole file instead", sampleRate,
                    loop.sampleRate);
            loop = new Loop(0, Long.MAX_VALUE / 4, 0, sampleRate);
        }
        this.loop = loop;
        fadeTail = new float[loop.fadeFrames * channels];
    }

    // Closing a decoder closes the file too and we still need that
    private JOrbisAudioStream openDecoder() throws IOException {
        return new JOrbisAudioStream(new FilterInputStream(input) { @Override public void close() {} });
    }

    public void startAt(long frame, long askedAt) {
        if (frame <= 0 || frame >= loop.endFrame) return;
        firstFrame = frame;
        firstAskedAt = askedAt;
    }

    @Override public AudioFormat getFormat() { return decoder.getFormat(); }

    @Override
    public ByteBuffer read(int expectedSize) throws IOException {
        ChunkedSampleByteBuf buffer = new ChunkedSampleByteBuf(expectedSize + 8192);
        int restarts = 0;
        while (buffer.size() < expectedSize) {
            if (decoder.readChunk(sample -> addSample(sample, buffer)) && position < (loop.endFrame + loop.fadeFrames) * channels) continue;
            if (++restarts > MAX_RESTARTS_PER_READ) break;
            decoder.close();
            input.reset();
            decoder = openDecoder();
            position = 0;
            isRepeating = true;
        }
        return buffer.get();
    }

    private void addSample(float sample, ChunkedSampleByteBuf buffer) {
        long sampleIndex = position++;
        long frame = sampleIndex / channels;
        if (frame >= loop.endFrame) {
            if (frame < loop.endFrame + loop.fadeFrames) fadeTail[(int) (sampleIndex - loop.endFrame * channels)] = sample;
        } else if (isRepeating) {
            if (frame < loop.startFrame) return;
            long loopFrame = frame - loop.startFrame;
            if (loopFrame < loop.fadeFrames) {
                float blend = (loopFrame + 0.5f) / loop.fadeFrames;
                sample = fadeTail[(int) (sampleIndex - loop.startFrame * channels)] * (1 - blend) + sample * blend;
            }
            buffer.accept(sample);
        } else if (frame >= firstFrame) {
            if (firstAskedAt != 0) {
                long missedFrames = Math.max(0, Math.round((System.nanoTime() - firstAskedAt) / 1e9 * loop.sampleRate));
                firstAskedAt = 0;
                if (firstFrame + missedFrames < loop.endFrame) firstFrame += missedFrames;
                if (frame < firstFrame) return;
            }
            long playedFrames = frame - firstFrame;
            int fadeInFrames = firstFrame == 0 ? 0 : (int) (FADE_IN_SECONDS * loop.sampleRate);
            buffer.accept(playedFrames < fadeInFrames ? sample * playedFrames / fadeInFrames : sample);
        }
    }

    @Override
    public void close() throws IOException {
        decoder.close();
        input.close();
    }
}
