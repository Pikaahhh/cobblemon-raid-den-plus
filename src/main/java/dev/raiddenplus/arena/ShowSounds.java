package dev.raiddenplus.arena;

import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battleanim.gestures.DynamaxGesture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

import java.util.*;

public final class ShowSounds {
    private enum Anchor { RELEASE, GESTURE, BURST }

    private record Beat(String sound, Anchor anchor, double offset) {
        double getTime(TransformTiming.Show show) {
            return offset + switch (anchor) {
                case RELEASE -> show.getReleaseTime();
                case GESTURE -> show.gestureStart;
                case BURST -> show.getBurstTime();
            };
        }
    }

    private static final String STREAMS_SOUND = "arena.mega.streams";
    private static final Beat[] MEGA_SOUNDS = {new Beat("arena.mega.shine", Anchor.RELEASE, -0.83),
            new Beat(STREAMS_SOUND, Anchor.RELEASE, 0)};
    private static final Beat[] DYNAMAX_SOUNDS = {
            new Beat("max_raid.dyn_signal", Anchor.GESTURE, 0),
            new Beat("max_raid.dyn_ball1", Anchor.GESTURE, DynamaxGesture.GROW_START),
            new Beat("max_raid.dyn_ball2", Anchor.GESTURE, DynamaxGesture.GROW_START + 20 / 60.0),
            new Beat("max_raid.dyn_ball3", Anchor.GESTURE, DynamaxGesture.GROW_START + 72 / 60.0),
            new Beat("max_raid.dyn_ball4", Anchor.GESTURE, DynamaxGesture.RELEASE - 0.1),
            new Beat("max_raid.dyn_ball5", Anchor.BURST, -DynamaxFx.SIT_SECONDS),
            new Beat("max_raid.dyn_ball6", Anchor.BURST, 0),
            new Beat("max_raid.dyn_ball7", Anchor.BURST, 80 / 60.0),
            new Beat("max_raid.dyn_ball9", Anchor.BURST, DynamaxFx.EMERGE_SECONDS + DynamaxFx.SETTLED_AT)};
    private static final double MAX_SECONDS_LATE = 0.3;

    private static final List<Playing> PLAYING = new ArrayList<>();
    private static int currentToken = Integer.MIN_VALUE;
    private static int playedMask;

    public static List<Map.Entry<String, double[]>> getDynamaxGestureSounds() {
        return Arrays.stream(DYNAMAX_SOUNDS).filter(beat -> beat.anchor == Anchor.GESTURE)
                .map(beat -> Map.entry(beat.sound, new double[]{beat.offset, 1})).toList();
    }

    static void update(TransformTiming.Show show, double now) {
        if (!show.isTimed() || show.info.isQuick()) return;
        Beat[] beats;
        if (show.isDynamax()) beats = DYNAMAX_SOUNDS;
        else if (show.info.kind() == TransformPackets.MEGA) beats = MEGA_SOUNDS;
        else beats = new Beat[0];
        if (currentToken != show.info.token()) {
            currentToken = show.info.token();
            playedMask = 0;
        }
        for (int i = 0; i < beats.length; i++) {
            double secondsLate = now - beats[i].getTime(show);
            if ((playedMask & 1 << i) != 0 || secondsLate < 0) continue;
            playedMask |= 1 << i;
            if (secondsLate <= MAX_SECONDS_LATE && Minecraft.getInstance().level != null) play(new Playing(show, beats[i]));
        }
    }

    private static void play(Playing sound) {
        SoundManager sounds = Minecraft.getInstance().getSoundManager();
        PLAYING.removeIf(playing -> playing.isStopped() || !sounds.isActive(playing));
        PLAYING.add(sound);
        sounds.play(sound);
    }

    static void clear() {
        for (Playing playing : PLAYING) if (!playing.isStopped()) Minecraft.getInstance().getSoundManager().stop(playing);
        PLAYING.clear();
        currentToken = Integer.MIN_VALUE;
    }

    private static final class Playing extends AbstractTickableSoundInstance {
        private final TransformTiming.Show show;
        private final boolean fadesOut;

        Playing(TransformTiming.Show show, Beat beat) {
            super(SoundEvent.createVariableRangeEvent(RaidDenPlus.id(beat.sound)), SoundSource.PLAYERS,
                    SoundInstance.createUnseededRandom());
            this.show = show;
            fadesOut = beat.sound.equals(STREAMS_SOUND);
            relative = true;
            attenuation = Attenuation.NONE;
        }

        @Override
        public void tick() {
            if (!fadesOut) return;
            double fadeProgress = (TransformTiming.now() - (show.effectStart + 0.6)) / 0.7;
            if (fadeProgress >= 1) stop();
            else volume = (float) Math.pow(10, -2 * Math.max(0, fadeProgress));
        }
    }
}
