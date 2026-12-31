package dev.raiddenplus.look;

import dev.raiddenplus.LeftWorld;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battle.BattleTransition;
import dev.raiddenplus.compat.SvRaidIntroClient;
import dev.raiddenplus.dialogue.DialogueScreen;
import dev.raiddenplus.megafight.MegaDefeatClient;
import dev.raiddenplus.megafight.MegaEntranceClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;

public final class CutsceneHud {
    private record Cutscene(String name, BooleanSupplier isPlaying) {}

    private static final List<Cutscene> CUTSCENES = List.of(new Cutscene("raid intro", SvRaidIntroClient::isActive),
            new Cutscene("mega entrance", MegaEntranceClient::isActive), new Cutscene("mega defeat", MegaDefeatClient::isActive));
    private static final int MAX_HELD = 64;
    private static final int HIDE_LINGER_TICKS = 12;
    private static final int RELEASE_DELAY_TICKS = 20;
    private static final int TICKS_PER_TOAST = 12;
    private static final int TICKS_PER_LINE = 5;
    private static final Deque<Toast> HELD_TOASTS = new ArrayDeque<>();
    private static final Deque<Component> HELD_LINES = new ArrayDeque<>();

    public static volatile boolean cameraTaken;
    private static long ticks;
    private static long lastSceneAt = -1000;
    private static long nextToastAt;
    private static long nextLineAt;
    private static long cachedAt;
    private static boolean cachedInScene;
    private static boolean releasing;
    private static boolean hidGuiBefore;
    private static boolean inFrame;

    public static void register() {
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> tick());
        LeftWorld.onLeave(() -> {
            HELD_TOASTS.clear();
            HELD_LINES.clear();
            lastSceneAt = ticks - 1000;
        });
    }

    // Gets asked a lot every frame so it's only worked out once a millisecond
    private static boolean isInScene() {
        long now = System.nanoTime();
        if (now - cachedAt < 1_000_000L) return cachedInScene;
        Minecraft mc = Minecraft.getInstance();
        cachedInScene = mc.level != null && (getPlayingFilm() != null || BattleTransition.isCovering()
                || mc.screen instanceof DialogueScreen);
        cachedAt = now;
        if (cachedInScene) lastSceneAt = ticks;
        return cachedInScene;
    }

    public static @Nullable String getPlayingFilm() {
        if (Minecraft.getInstance().level == null) return null;
        for (Cutscene cutscene : CUTSCENES) {
            if (cutscene.isPlaying.getAsBoolean()) return cutscene.name;
        }
        return null;
    }

    // You can still look around while someone's talking
    public static boolean shouldLockLook() {
        return Minecraft.getInstance().level != null && (cameraTaken || getPlayingFilm() != null || BattleTransition.isCovering());
    }

    // Stays on a bit longer or things flash up between two scenes
    public static boolean isHidden() { return isInScene() || ticks - lastSceneAt <= HIDE_LINGER_TICKS; }

    public static boolean isHolding() {
        return !releasing && (isInScene() || ticks - lastSceneAt <= RELEASE_DELAY_TICKS);
    }

    public static void onFrameStart() {
        hidGuiBefore = Minecraft.getInstance().options.hideGui;
        inFrame = true;
        if (!hidGuiBefore && isHidden()) Minecraft.getInstance().options.hideGui = true;
    }

    public static void onFrameEnd() {
        if (!inFrame) return;
        inFrame = false;
        Minecraft.getInstance().options.hideGui = hidGuiBefore;
    }

    public static void hold(Toast toast) { if (HELD_TOASTS.size() < MAX_HELD) HELD_TOASTS.addLast(toast); }
    public static void hold(Component line) { if (HELD_LINES.size() < MAX_HELD) HELD_LINES.addLast(line); }

    public static @Nullable Toast findHeldToast(Class<?> type, Object token) {
        for (Toast toast : HELD_TOASTS) if (type.isInstance(toast) && Objects.equals(toast.getToken(), token)) return toast;
        return null;
    }

    private static void tick() {
        ticks++;
        cachedAt = 0;
        if (isHolding()) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        releasing = true;
        try {
            Toast toast = ticks >= nextToastAt ? HELD_TOASTS.pollFirst() : null;
            if (toast != null) {
                nextToastAt = ticks + TICKS_PER_TOAST;
                mc.getToasts().addToast(toast);
            }
            Component line = ticks >= nextLineAt ? HELD_LINES.pollFirst() : null;
            if (line != null) {
                nextLineAt = ticks + TICKS_PER_LINE;
                mc.getChatListener().handleSystemMessage(line, false);
            }
        } finally {
            releasing = false;
        }
    }
}
