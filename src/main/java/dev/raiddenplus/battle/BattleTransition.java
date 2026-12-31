package dev.raiddenplus.battle;

import com.cobblemon.mod.common.api.battles.model.actor.ActorType;
import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.battle.ClientBattle;
import com.cobblemon.mod.common.client.battle.ClientBattleSide;
import com.cobblemon.mod.common.client.gui.battle.BattleGUI;
import dev.raiddenplus.LeftWorld;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.SvRaidFxClient;
import dev.raiddenplus.compat.SvRaidIntroClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;

import static dev.raiddenplus.battleanim.ModelParts.smooth;

public final class BattleTransition {
    private static final double FADE_OUT_SECONDS = 0.22;
    private static final double BLACK_SECONDS = 0.08;
    private static final double FADE_IN_SECONDS = 0.45;
    private static final double MAX_SECONDS = 4.75;

    private enum Phase { OUT, BLACK, BACK }

    private static final class Fade {
        final long startedAt = System.nanoTime();
        Phase phase = Phase.OUT;
        long phaseStartedAt = startedAt;

        double getPhaseSeconds() { return (System.nanoTime() - phaseStartedAt) / 1e9; }

        void startPhase(Phase phase) {
            this.phase = phase;
            phaseStartedAt = System.nanoTime();
        }
    }

    private static @Nullable Fade currentFade;
    private static @Nullable ClientLevel lastLevel;
    private static boolean isPlainWild;

    public static void register() {
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> tick(Minecraft.getInstance()));
        LeftWorld.onLeave(BattleTransition::clear);
    }

    private static void clear() {
        currentFade = null;
        isPlainWild = false;
    }

    public static boolean isCovering() { return currentFade != null; }

    public static void openBattleScreen(Minecraft minecraft, Screen battle) {
        isPlainWild = !SvRaidIntroClient.holdBattleScreen(battle);
        if (isPlainWild) minecraft.setScreen(battle);
    }

    private static boolean isAgainstNpc() {
        ClientBattle battle = CobblemonClient.INSTANCE.getBattle();
        if (battle == null) return true;
        for (ClientBattleSide side : battle.getSides()) {
            if (side.getActors().stream().anyMatch(actor -> actor.getType() == ActorType.NPC)) return true;
        }
        return false;
    }

    public static void onBattleEnded() {
        if (SvRaidFxClient.isInDen()) {
            SvRaidFxClient.onDenBattleEnded();
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || !(minecraft.screen instanceof BattleGUI)) return;
        boolean wasPlainWild = isPlainWild;
        isPlainWild = false;
        Fade fade = currentFade;
        if (wasPlainWild && !isAgainstNpc() || fade != null && fade.phase == Phase.OUT) return;
        currentFade = new Fade();
    }

    public static boolean shouldKeepBattleScreen() {
        return currentFade != null && currentFade.phase == Phase.OUT && CobblemonClient.INSTANCE.getBattle() == null;
    }

    private static void tick(Minecraft minecraft) {
        if (minecraft.level != lastLevel) currentFade = null;
        lastLevel = minecraft.level;
        Fade fade = currentFade;
        if (fade == null) return;

        double seconds = fade.getPhaseSeconds();
        if ((System.nanoTime() - fade.startedAt) / 1e9 > MAX_SECONDS) {
            currentFade = null;
        } else if (fade.phase == Phase.OUT && seconds >= FADE_OUT_SECONDS) {
            fade.startPhase(Phase.BLACK);
            try {
                if (minecraft.screen instanceof BattleGUI) minecraft.setScreen(null);
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.error("Couldn't close the battle screen", e);
            }
        } else if (fade.phase == Phase.BLACK && seconds >= BLACK_SECONDS) fade.startPhase(Phase.BACK);
        else if (fade.phase == Phase.BACK && seconds >= FADE_IN_SECONDS) currentFade = null;
    }

    public static void draw(GuiGraphics graphics) {
        Fade fade = currentFade;
        if (fade == null) return;
        double seconds = fade.getPhaseSeconds();
        double opacity = switch (fade.phase) {
            case OUT -> Math.min(1, seconds / FADE_OUT_SECONDS);
            case BLACK -> 1;
            case BACK -> 1 - smooth(seconds / FADE_IN_SECONDS);
        };
        int alpha = (int) Math.round(255 * opacity);
        if (alpha > 0) graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), alpha << 24);
    }
}
