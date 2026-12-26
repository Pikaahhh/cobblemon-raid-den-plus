package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.client.sound.BattleMusicController;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battle.RaidMusic;
import dev.raiddenplus.battle.mixin.SoundEngineAccessor;
import dev.raiddenplus.battle.mixin.SoundManagerAccessor;
import dev.raiddenplus.look.LoopStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;

import java.util.Locale;

/** The Mega fight's music on this client, as Legends Z-A plays it for a Rogue Mega, through the raids' own music. */
final class MegaFightMusic {
    static final ResourceLocation THEME = RaidDenPlus.id("battle.mega_raid");
    static final ResourceLocation WIN = RaidDenPlus.id("battle.mega_raid_win");
    static final ResourceLocation STONE = RaidDenPlus.id("battle.mega_stone");
    static final ResourceLocation FORMS = RaidDenPlus.id("battle.mega_stone_forms");
    static final double BEAT = 60 / 190.0;
    static final double WIN_FADE = 0.5;
    static final double END_FADE = 2;
    private static final int QUIET = 20;
    static final double STONE_TUNE = 5.1;
    private static final double NEAR = 0.025;
    private static final double INTRO, LOOP, TUNE;

    static {
        LoopStream.Loop theme = RaidMusic.loop(RaidDenPlus.id("sounds/battle/mega_raid.ogg"));
        LoopStream.Loop win = RaidMusic.loop(RaidDenPlus.id("sounds/battle/mega_raid_win.ogg"));
        INTRO = theme.start() / (double) theme.rate();
        LOOP = (theme.end() - theme.start()) / (double) theme.rate();
        TUNE = win.start() / (double) win.rate();
    }

    private enum Phase {
        OFF, FIGHT, WIN_NEXT, WIN
    }

    private static Phase phase = Phase.OFF;
    private static int quiet;
    private static int stopIn;
    private static final int STOP_WAIT = 10;
    private static double due, lead;
    private static long paused, last;

    private MegaFightMusic() {
    }

    static void start() {
        stopIn = 0;
        if (phase == Phase.FIGHT) return;
        play();
        phase = Phase.FIGHT;
    }

    private static void play() {
        paused = 0;
        quiet = 0;
        RaidMusic.playFight(THEME);
    }

    static void won() {
        if (phase != Phase.FIGHT) return;
        phase = Phase.WIN_NEXT;
        double at = clock();
        due = nextBeat(at);
        lead = RaidMusic.startDelay();
        if (due - lead < at - NEAR) due = nextBeat(due + NEAR);
        RaidDenPlus.LOGGER.debug("Mega fight won {} s into the theme, the win tune on the beat at {} s",
                String.format(Locale.ROOT, "%.3f", at), String.format(Locale.ROOT, "%.3f", due));
    }

    static double nextBeat(double at) {
        at = Math.max(0, at);
        double from = at < INTRO ? 0 : INTRO + Math.floor((at - INTRO) / LOOP) * LOOP;
        double length = at < INTRO ? INTRO : LOOP;
        return from + Math.min(length, Math.ceil((at - from) / BEAT - 1.0E-6) * BEAT);
    }

    static void stone() {
        once(STONE);
    }

    static void stoneForms() {
        once(FORMS);
    }

    private static void once(ResourceLocation tune) {
        SoundInstance battle = BattleMusicController.INSTANCE.getMusic();
        boolean held = Minecraft.getInstance().getSoundManager().isActive(battle);
        phase = Phase.OFF;
        RaidMusic.end(WIN_FADE);
        SoundInstance music = new SimpleSoundInstance(tune, SoundSource.MUSIC, 1f, 1f, SoundInstance.createUnseededRandom(), false, 0,
                SoundInstance.Attenuation.NONE, 0, 0, 0, true);
        SoundEngine engine = ((SoundManagerAccessor) Minecraft.getInstance().getSoundManager()).raid_den_plus$soundEngine();
        engine.play(music);
        RaidDenPlus.LOGGER.debug("{} {}, {}", tune,
                ((SoundEngineAccessor) engine).raid_den_plus$channels().containsKey(music) ? "plays" : "was refused by the sound engine",
                held ? "with " + battle.getLocation() + " still on" : "nothing else on");
    }

    static void stop() {
        if (phase == Phase.FIGHT) stopIn = STOP_WAIT;
    }

    static void left() {
        if (phase != Phase.OFF) fadeOut();
    }

    private static void fadeOut() {
        phase = Phase.OFF;
        RaidMusic.end(END_FADE);
    }

    private static double clock() {
        return RaidMusic.at() - paused / 1e9;
    }

    static void tick(Minecraft mc) {
        long now = System.nanoTime();
        if (mc.isPaused()) paused += now - last;
        last = now;
        if (phase == Phase.OFF || mc.isPaused()) return;
        switch (phase) {
            case FIGHT -> {
                if (stopIn > 0 && --stopIn == 0 && !MegaDefeatClient.active()) {
                    fadeOut();
                    return;
                }
                if (RaidMusic.fightPlays(THEME) || !audible(mc)) {
                    quiet = 0;
                } else if (++quiet >= QUIET) {
                    RaidDenPlus.LOGGER.debug("The Mega fight's theme stopped, starting it again");
                    play();
                }
            }
            case WIN_NEXT -> {
                if (RaidMusic.fightPlays(THEME) && clock() + NEAR < due - lead) return;
                phase = Phase.WIN;
                paused = 0;
                RaidMusic.next(WIN, WIN_FADE);
            }
            case WIN -> {
                if (RaidMusic.fightPlays(WIN) && clock() < TUNE) return;
                phase = Phase.OFF;
                RaidMusic.end(0.1);
            }
            default -> {
            }
        }
    }

    private static boolean audible(Minecraft mc) {
        return mc.options.getSoundSourceVolume(SoundSource.MASTER) > 0 && mc.options.getSoundSourceVolume(SoundSource.MUSIC) > 0;
    }
}
