package dev.raiddenplus.compat;

import com.cobblemon.mod.common.client.sound.BattleMusicController;
import com.cobblemon.mod.common.client.sound.instances.BattleMusicInstance;
import dev.raiddenplus.battle.RaidMusic;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// Keeps the raid music going, even when the game wants to play its own
public final class RaidMusicHold {
    private static boolean themeStarted;
    static boolean inEnding;
    private static int quietTicks;

    private RaidMusicHold() {}

    private static boolean isRaidTheme(@Nullable BattleMusicInstance music) {
        return music != null && SvRaidIntroClient.getMusic().equals(music.getLocation());
    }

    private static boolean isThemePlaying() {
        var music = BattleMusicController.INSTANCE.getMusic();
        return isRaidTheme(music) && Minecraft.getInstance().getSoundManager().isActive(music);
    }

    static void restartStoppedTheme(Minecraft mc) {
        if (mc.level == null || !SvRaidFxClient.isInDen()) {
            if (themeStarted) RaidMusic.forgetClock();
            themeStarted = false;
            quietTicks = 0;
            return;
        }
        boolean playing = isThemePlaying();
        themeStarted |= playing;
        if (playing || !themeStarted || inEnding || SvRaidHudClient.isGivingUp() || !SvRaidFxClient.isBattling()) quietTicks = 0;
        else quietTicks++;
        if (quietTicks < 20) return;
        quietTicks = 0;
        RaidMusic.resume(SvRaidIntroClient.getMusic());
    }

    private static boolean shouldKeepMusic() {
        return SvRaidFxClient.isInDen() && !inEnding && !SvRaidHudClient.isGivingUp();
    }

    // Cobblemon stops the music after every battle but raids keep it going until the end
    public static boolean isRaidMusicHeld() {
        return shouldKeepMusic() && isRaidTheme(BattleMusicController.INSTANCE.getMusic());
    }

    public static boolean handleMusicPacket(@Nullable ResourceLocation music) {
        if (!shouldKeepMusic()) return false;
        if (isThemePlaying()) return true;
        if (music == null || !music.getNamespace().equals("cobblemonraiddens")) return false;
        RaidMusic.resume(SvRaidIntroClient.getMusic());
        return true;
    }
}
