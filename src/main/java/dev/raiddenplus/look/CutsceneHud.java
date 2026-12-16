package dev.raiddenplus.look;

import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battle.BattleTransition;
import dev.raiddenplus.compat.SvRaidIntroClient;
import dev.raiddenplus.dialogue.TalkScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;

/**
 * One HUD rule for every raid cutscene, scripted camera and talk box: while any scene is on, the HUD is hidden the way F1 hides it, and
 * toasts and system chat lines are held.
 *
 * <p>hidden stays on for LINGER ticks after the last tick any scene was on, so a hand-over from one scene to the next never shows the
 * HUD. The HUD's only switch is Options.hideGui, which is read all over the frame (the HUD, name tags, the block outline, minimap
 * overlays). CutsceneFrameMixin sets it for each frame (frameStart) and puts back what was there after (frameEnd), so F1 and screens
 * that hide the HUD (TalkScreen) still read and set their own value (rawHidden). Cobblemon's party overlay hides with it
 * (CutscenePartyMixin).
 *
 * <p>Held toasts (CutsceneToastMixin) and system chat lines (CutsceneChatMixin; never the action bar or other players' chat) go back
 * to vanilla once the HUD has been back RELEASE_AFTER ticks: a toast every TOAST_EVERY ticks and a line every LINE_EVERY
 * (CutsceneHold).
 *
 * <p>locksLook stops the player looking around while a scene is on or a scripted camera had the last frame (cameraTaken, set by
 * RaidCameraMixin and compat.svwin.RaidFxCameraMixin). LookLockMixin drops the mouse's turn.
 */
public final class CutsceneHud {
    static final int HOLD_MAX = 64;
    private static final CutsceneHold HOLD = new CutsceneHold();

    record Scene(String name, BooleanSupplier on) {
    }

    /** The scenes the rule covers, in a holder class so their classes load with the first world rather than at start-up. */
    private static final class Scenes {
        static final List<Scene> ALL = List.of(
                new Scene("raid intro", SvRaidIntroClient::active),
                new Scene("battle transition", BattleTransition::covering),
                new Scene("scene screen", CutsceneHud::sceneScreen));
    }

    private static final Deque<Toast> TOASTS = new ArrayDeque<>();
    private static final Deque<Component> LINES = new ArrayDeque<>();
    /** Scenes whose check has thrown, so each is logged once. */
    private static final Set<String> FAILED = ConcurrentHashMap.newKeySet();
    private static boolean releasing;
    private static long cachedAt;
    private static boolean cached;
    private static String which = "";
    private static boolean lookLocked;
    /** The frame's own hideGui (frameStart), and whether a frame is being drawn now. */
    private static boolean rawDuringFrame, inFrame;

    private CutsceneHud() {
    }

    /** The client's init. */
    public static void register() {
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> tick());
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> {
            TOASTS.clear();
            LINES.clear();
            HOLD.lastScene = HOLD.ticks - 1000;
        });
    }

    /** A screen that is a scene of its own: the talk box. */
    private static boolean sceneScreen() {
        Screen s = Minecraft.getInstance().screen;
        return s instanceof TalkScreen;
    }

    /** Whether any scene is on right now (worked out at most once a millisecond). */
    public static boolean scene() {
        long now = System.nanoTime();
        if (now - cachedAt < 1_000_000L) return cached;
        boolean on = false;
        String name = "";
        if (Minecraft.getInstance().level != null) {
            for (Scene s : Scenes.ALL) {
                if (on(s)) {
                    on = true;
                    name = s.name;
                    break;
                }
            }
        }
        cached = on;
        cachedAt = now;
        if (on) {
            HOLD.on();
            which = name;
        }
        return on;
    }

    /** Whether this scene is on. A scene whose check throws counts as off. */
    private static boolean on(Scene s) {
        try {
            return s.on.getAsBoolean();
        } catch (RuntimeException e) {
            if (FAILED.add(s.name)) RaidDenPlus.LOGGER.warn("Couldn't tell whether scene {} is on, counting it as off", s.name, e);
            return false;
        }
    }

    /** Scenes that aren't films of their own: screens, fades and transitions. */
    private static final Set<String> NOT_FILMS = Set.of("scene screen", "battle transition");

    /** The first film (cutscene or scripted camera) on now, not counting talk boxes, fades or battle transitions, or null. */
    public static String film() {
        if (Minecraft.getInstance().level == null) return null;
        for (Scene s : Scenes.ALL) {
            if (!NOT_FILMS.contains(s.name) && on(s)) return s.name;
        }
        return null;
    }

    /** One of the scripted cameras had the last frame (RaidCameraMixin, compat.svwin.RaidFxCameraMixin). */
    public static volatile boolean cameraTaken;
    /** Scenes the player walks about in: their look stays theirs. */
    private static final Set<String> LOOK_FREE = Set.of("scene screen");

    /** Whether looking around is locked: a scene the player isn't free to look around in is on, or a scripted camera has the view. */
    public static boolean locksLook() {
        if (Minecraft.getInstance().level == null) return false;
        if (cameraTaken) return true;
        for (Scene s : Scenes.ALL) {
            if (!LOOK_FREE.contains(s.name) && on(s)) return true;
        }
        return false;
    }

    /** Whether the HUD is hidden: a scene is on, or one was on LINGER ticks ago or less. */
    public static boolean hidden() {
        return HOLD.hidden(scene());
    }

    /** Whether toasts and system lines are held: while hidden, and RELEASE_AFTER ticks more. */
    public static boolean holding() {
        return !releasing && HOLD.holding(scene());
    }

    /** The HUD flag as F1 and the screens left it. During a frame that is what frameStart found. */
    public static boolean rawHidden() {
        return inFrame ? rawDuringFrame : Minecraft.getInstance().options.hideGui;
    }

    /** Sets the HUD flag as F1 would, during a frame too. For screens that hide the HUD while they're up, such as TalkScreen. */
    public static void rawHidden(boolean hidden) {
        if (inFrame) rawDuringFrame = hidden;
        Minecraft.getInstance().options.hideGui = hidden || inFrame && hidden();
    }

    /** A frame starts (CutsceneFrameMixin, at the head of GameRenderer.render): hideGui is also set while a cutscene hides the HUD. */
    public static void frameStart() {
        Minecraft mc = Minecraft.getInstance();
        rawDuringFrame = mc.options.hideGui;
        inFrame = true;
        if (!rawDuringFrame && hidden()) mc.options.hideGui = true;
    }

    /** The frame is drawn: hideGui goes back to what F1 and the screens left it. */
    public static void frameEnd() {
        if (!inFrame) return;
        inFrame = false;
        Minecraft.getInstance().options.hideGui = rawDuringFrame;
    }

    /** Keeps a toast for later (CutsceneToastMixin). */
    public static void hold(Toast toast) {
        if (TOASTS.size() < HOLD_MAX) TOASTS.addLast(toast);
    }

    /** A held toast of this class and token, or null (CutsceneToastMixin's getToast). */
    public static Toast held(Class<?> type, Object token) {
        for (Toast t : TOASTS) {
            if (type.isInstance(t) && Objects.equals(t.getToken(), token)) return t;
        }
        return null;
    }

    /** Keeps a system chat line for later (CutsceneChatMixin). */
    public static void hold(Component line) {
        if (LINES.size() < HOLD_MAX) LINES.addLast(line);
    }

    private static void tick() {
        HOLD.ticks++;
        cachedAt = 0;
        if (locksLook() != lookLocked) {
            lookLocked = !lookLocked;
            RaidDenPlus.LOGGER.debug("Mouse look {}", lookLocked ? "locked" : "free");
        }
        if (holding()) return;
        boolean first = HOLD.releaseStarts();
        Minecraft mc = Minecraft.getInstance();
        if (TOASTS.isEmpty() && LINES.isEmpty() || mc.player == null) return;
        if (first) RaidDenPlus.LOGGER.debug("HUD back after {}, releasing {} toasts and {} chat lines", which, TOASTS.size(), LINES.size());
        releasing = true;
        try {
            if (!TOASTS.isEmpty() && HOLD.toastDue()) mc.getToasts().addToast(TOASTS.pollFirst());
            if (!LINES.isEmpty() && HOLD.lineDue()) mc.getChatListener().handleSystemMessage(LINES.pollFirst(), false);
        } finally {
            releasing = false;
        }
    }
}
