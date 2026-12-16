package dev.raiddenplus.battle;

import com.cobblemon.mod.common.api.battles.model.actor.ActorType;
import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.battle.ClientBattle;
import com.cobblemon.mod.common.client.battle.ClientBattleActor;
import com.cobblemon.mod.common.client.battle.ClientBattleSide;
import com.cobblemon.mod.common.client.gui.battle.BattleGUI;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.SvRaidFxClient;
import dev.raiddenplus.compat.SvRaidIntroClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;

import java.util.function.BooleanSupplier;

/**
 * The fade to and from black around battles. Battles open their BattleGUI at once, as Cobblemon does, except a raid battle that starts
 * part way through the raid intro: its screen is held until the intro ends (battleScreen, called from BattleStartMixin in place of
 * Cobblemon's setScreen; SvRaidIntroClient.holdsBattleScreen).
 *
 * <p>When a battle ends, one that opened at once ends with no fade unless an NPC was in it. In our dens the raid's own scenes follow
 * and battleEnded skips the fade altogether. Otherwise the BattleGUI is kept while the screen fades to black
 * over EXIT_OUT (BattleGuiCloseMixin), closes at black, and the world comes back over EXIT_IN. The fade is drawn after the HUD and any
 * screen, under the toasts (GuiTransitionMixin), and timed by the wall clock. Nothing stays black: every wait has a limit, and a
 * disconnect or a new level clears it.
 */
public final class BattleTransition {
    private static final double EXIT_OUT = 0.22, EXIT_IN = 0.45, EXIT_HOLD = 0.08, SPARE = 2.0;
    /** The longest a battle's end holds black. */
    private static final double BLACK_WAIT = 2;
    private static final int BLACK = 0xFF000000;

    private enum Phase { IN, BLACK, REVEAL }

    private static final class Run {
        final String what;
        final double wipe, hold, wait, reveal;
        final Runnable atBlack;
        final BooleanSupplier ready;
        final long started = System.nanoTime();
        Phase phase = Phase.IN;
        long phaseStarted = started;

        Run(String what, double wipe, double hold, double wait, double reveal, Runnable atBlack, BooleanSupplier ready) {
            this.what = what;
            this.wipe = wipe;
            this.hold = hold;
            this.wait = wait;
            this.reveal = reveal;
            this.atBlack = atBlack;
            this.ready = ready;
        }

        double inPhase() {
            return (System.nanoTime() - phaseStarted) / 1e9;
        }

        long ms() {
            return (System.nanoTime() - started) / 1_000_000;
        }

        double limit() {
            return wipe + hold + wait + reveal + SPARE;
        }
    }

    @Nullable private static Run run;
    @Nullable private static ClientLevel lastLevel;
    /** The current battle opened with no transition, so it ends with none unless an NPC is in it. */
    private static boolean plainWild;

    private BattleTransition() {
    }

    /** The client's init. */
    public static void register() {
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> BattleTransition.tick(Minecraft.getInstance()));
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> clear("disconnect"));
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingIn.class, event -> clear("join"));
    }

    /** Whether a transition is on the screen or coming. */
    public static boolean covering() {
        return run != null;
    }

    /** Cobblemon's battle start wants its BattleGUI up (BattleStartMixin). A raid battle during its intro waits for the intro; every
     *  other one opens at once. */
    public static void battleScreen(Minecraft minecraft, Screen battle) {
        plainWild = false;
        // as in Scarlet and Violet, a raid battle starts part way through the intro, and its screen opens when the intro ends
        if (SvRaidIntroClient.holdsBattleScreen(battle)) return;
        RaidDenPlus.LOGGER.debug("No transition for this battle, opening its screen at once");
        plainWild = true;
        minecraft.setScreen(battle);
    }

    /** Whether this client's battle has an NPC actor on any side. No battle on the client counts as one, so it still fades. */
    private static boolean againstNpc() {
        ClientBattle battle = CobblemonClient.INSTANCE.getBattle();
        if (battle == null) return true;
        for (ClientBattleSide side : battle.getSides())
            for (ClientBattleActor actor : side.getActors())
                if (actor.getType() == ActorType.NPC) return true;
        return false;
    }

    /** A battle ended on the client (BattleEndMixin). With its screen up it fades through black back to the world, unless it opened
     *  with no transition and had no NPC. Never in our dens. */
    public static void battleEnded() {
        // in a den the raid's own scenes follow straight on (the boss beaten, the re-send, the time-out), so the screen just closes
        if (SvRaidFxClient.inDen()) {
            RaidDenPlus.LOGGER.debug("Battle ended in a den, skipping the fade");
            SvRaidFxClient.denBattleEnded();
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || !(minecraft.screen instanceof BattleGUI)) return;
        boolean plain = plainWild;
        plainWild = false;
        if (plain && !againstNpc()) {
            RaidDenPlus.LOGGER.debug("Battle without an NPC ended, no fade");
            return;
        }
        if (run != null && run.phase == Phase.IN) return;   // ended during the fade in: that run reveals the world instead
        start(new Run("battle end", EXIT_OUT, EXIT_HOLD, BLACK_WAIT, EXIT_IN, () -> {
            if (Minecraft.getInstance().screen instanceof BattleGUI && Minecraft.getInstance().level != null) Minecraft.getInstance().setScreen(null);
        }, () -> true));
    }

    /** The ended battle's screen stays while it fades out (BattleGuiCloseMixin) and closes at black. */
    public static boolean keepsBattleScreen() {
        return run != null && run.what.equals("battle end") && run.phase == Phase.IN && CobblemonClient.INSTANCE.getBattle() == null;
    }

    private static void start(Run next) {
        if (run != null) RaidDenPlus.LOGGER.debug("Transition {} replaced at {} ms ({})", run.what, run.ms(), run.phase);
        run = next;
        RaidDenPlus.LOGGER.debug("Transition {} started, {} s to black", next.what, next.wipe);
    }

    private static void tick(Minecraft minecraft) {
        if (minecraft.level != lastLevel) {
            lastLevel = minecraft.level;
            if (run != null) abort("level changed");
        }
        Run now = run;
        if (now == null) return;
        if (minecraft.level == null) {
            abort("no level");
            return;
        }
        if ((System.nanoTime() - now.started) / 1e9 > now.limit()) {
            abort("too long");
            return;
        }
        double t = now.inPhase();
        switch (now.phase) {
            case IN -> {
                if (t < now.wipe) return;
                now.phase = Phase.BLACK;
                now.phaseStarted = System.nanoTime();
                RaidDenPlus.LOGGER.debug("Transition {} black at {} ms", now.what, now.ms());
                try {
                    now.atBlack.run();
                } catch (RuntimeException e) {
                    RaidDenPlus.LOGGER.error("Transition {} failed at black", now.what, e);
                }
            }
            case BLACK -> {
                boolean ready = t >= now.hold && now.ready.getAsBoolean();
                if (!ready && t < now.hold + now.wait) return;
                if (!ready) RaidDenPlus.LOGGER.debug("Transition {} timed out at black after {} ms", now.what, now.ms());
                now.phase = Phase.REVEAL;
                now.phaseStarted = System.nanoTime();
            }
            case REVEAL -> {
                if (t < now.reveal) return;
                RaidDenPlus.LOGGER.debug("Transition {} done at {} ms", now.what, now.ms());
                run = null;
            }
        }
    }

    private static void abort(String why) {
        Run now = run;
        run = null;
        if (now != null) RaidDenPlus.LOGGER.debug("Transition {} cleared at {} ms: {}", now.what, now.ms(), why);
    }

    private static void clear(String why) {
        if (run != null) RaidDenPlus.LOGGER.debug("Transition {} cleared: {}", run.what, why);
        run = null;
        plainWild = false;
    }

    /** Drawn after the HUD and any screen (GuiTransitionMixin). */
    public static void draw(GuiGraphics graphics) {
        Run now = run;
        if (now == null) return;
        int w = graphics.guiWidth(), h = graphics.guiHeight();
        double t = now.inPhase();
        switch (now.phase) {
            case IN -> graphics.fill(0, 0, w, h, (int) Math.round(255 * Math.max(0, Math.min(1, t / now.wipe))) << 24);
            case BLACK -> graphics.fill(0, 0, w, h, BLACK);
            case REVEAL -> {
                double x = Math.max(0, Math.min(1, t / now.reveal)), cover = 1 - x * x * (3 - 2 * x);
                int alpha = (int) Math.round(255 * cover);
                if (alpha > 0) graphics.fill(0, 0, w, h, alpha << 24);
            }
        }
    }
}
