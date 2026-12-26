package dev.raiddenplus.look;

import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battle.BattleTransition;
import dev.raiddenplus.compat.SvRaidIntroClient;
import dev.raiddenplus.dialogue.TalkScreen;
import dev.raiddenplus.megafight.MegaDefeatClient;
import dev.raiddenplus.megafight.MegaEntranceClient;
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

/** One HUD rule for every raid cutscene, scripted camera and talk box. */
public final class CutsceneHud {
    static final int HOLD_MAX = 64;
    private static final CutsceneHold HOLD = new CutsceneHold();

    record Scene(String name, BooleanSupplier on) {
    }

    private static final class Scenes {
        static final List<Scene> ALL = List.of(new Scene("raid intro", SvRaidIntroClient::active),
                new Scene("mega entrance", MegaEntranceClient::active), new Scene("mega defeat", MegaDefeatClient::active),
                new Scene("battle transition", BattleTransition::covering), new Scene("scene screen", CutsceneHud::sceneScreen));
    }

    private static final Deque<Toast> TOASTS = new ArrayDeque<>();
    private static final Deque<Component> LINES = new ArrayDeque<>();
    private static final Set<String> FAILED = ConcurrentHashMap.newKeySet();
    private static boolean releasing;
    private static long cachedAt;
    private static boolean cached;
    private static String which = "";
    private static boolean lookLocked;
    private static boolean rawDuringFrame, inFrame;

    private CutsceneHud() {
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> tick());
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> {
            TOASTS.clear();
            LINES.clear();
            HOLD.lastScene = HOLD.ticks - 1000;
        });
    }

    private static boolean sceneScreen() {
        Screen s = Minecraft.getInstance().screen;
        return s instanceof TalkScreen;
    }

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

    private static boolean on(Scene s) {
        try {
            return s.on.getAsBoolean();
        } catch (RuntimeException e) {
            if (FAILED.add(s.name)) {
                RaidDenPlus.LOGGER.warn("Couldn't tell whether scene {} is on, counting it as off", s.name, e);
            }
            return false;
        }
    }

    private static final Set<String> NOT_FILMS = Set.of("scene screen", "battle transition");

    public static String film() {
        if (Minecraft.getInstance().level == null) return null;
        for (Scene s : Scenes.ALL) {
            if (!NOT_FILMS.contains(s.name) && on(s)) return s.name;
        }
        return null;
    }

    public static volatile boolean cameraTaken;
    private static final Set<String> LOOK_FREE = Set.of("scene screen");

    public static boolean locksLook() {
        if (Minecraft.getInstance().level == null) return false;
        if (cameraTaken) return true;
        for (Scene s : Scenes.ALL) {
            if (!LOOK_FREE.contains(s.name) && on(s)) return true;
        }
        return false;
    }

    public static boolean hidden() {
        return HOLD.hidden(scene());
    }

    public static boolean holding() {
        return !releasing && HOLD.holding(scene());
    }

    public static boolean rawHidden() {
        return inFrame ? rawDuringFrame : Minecraft.getInstance().options.hideGui;
    }

    public static void rawHidden(boolean hidden) {
        if (inFrame) rawDuringFrame = hidden;
        Minecraft.getInstance().options.hideGui = hidden || inFrame && hidden();
    }

    public static void frameStart() {
        Minecraft mc = Minecraft.getInstance();
        rawDuringFrame = mc.options.hideGui;
        inFrame = true;
        if (!rawDuringFrame && hidden()) mc.options.hideGui = true;
    }

    public static void frameEnd() {
        if (!inFrame) return;
        inFrame = false;
        Minecraft.getInstance().options.hideGui = rawDuringFrame;
    }

    public static void hold(Toast toast) {
        if (TOASTS.size() < HOLD_MAX) TOASTS.addLast(toast);
    }

    public static Toast held(Class<?> type, Object token) {
        for (Toast t : TOASTS) {
            if (type.isInstance(t) && Objects.equals(t.getToken(), token)) return t;
        }
        return null;
    }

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
        if (first) {
            RaidDenPlus.LOGGER.debug("HUD back after {}, releasing {} toasts and {} chat lines", which, TOASTS.size(), LINES.size());
        }
        releasing = true;
        try {
            if (!TOASTS.isEmpty() && HOLD.toastDue()) mc.getToasts().addToast(TOASTS.pollFirst());
            if (!LINES.isEmpty() && HOLD.lineDue()) mc.getChatListener().handleSystemMessage(LINES.pollFirst(), false);
        } finally {
            releasing = false;
        }
    }
}
