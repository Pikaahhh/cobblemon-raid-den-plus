package dev.raiddenplus;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.raiddenplus.compat.ShaderPacks;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphics;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

public final class RenderStages {
    private static final List<Consumer<RenderLevelStageEvent>> AFTER_WEATHER_DRAWS = new ArrayList<>();

    private RenderStages() {}

    public static void onRenderStart(Consumer<RenderLevelStageEvent> draw) {
        addStageListener(RenderLevelStageEvent.Stage.AFTER_SKY, EventPriority.NORMAL, draw);
    }

    // RenderSystem doesn't have the camera's rotation yet at this point, only the event does
    public static void onBeforeEntities(Consumer<RenderLevelStageEvent> draw) {
        addStageListener(RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS, EventPriority.NORMAL, draw);
    }

    public static void onAfterEntities(Consumer<RenderLevelStageEvent> draw) {
        onAfterEntities(EventPriority.NORMAL, draw);
    }

    public static void onAfterEntities(EventPriority priority, Consumer<RenderLevelStageEvent> draw) {
        addStageListener(RenderLevelStageEvent.Stage.AFTER_ENTITIES, priority, draw);
    }

    // This is after particles, clouds and weather. NeoForge doesn't have a stage we can use for that so LevelLastMixin does it
    public static void onAfterWeather(Consumer<RenderLevelStageEvent> draw) { AFTER_WEATHER_DRAWS.add(draw); }

    public static void drawAfterWeather(RenderLevelStageEvent event) {
        AFTER_WEATHER_DRAWS.forEach(draw -> draw.accept(event));
    }

    public static void onRenderEnd(Consumer<RenderLevelStageEvent> draw) {
        addStageListener(RenderLevelStageEvent.Stage.AFTER_LEVEL, EventPriority.NORMAL, draw);
    }

    private static void addStageListener(RenderLevelStageEvent.Stage stage, EventPriority priority, Consumer<RenderLevelStageEvent> draw) {
        NeoForge.EVENT_BUS.addListener(priority, false, RenderLevelStageEvent.class, event -> {
            // Shader packs use these for their shadow map too
            if (event.getStage() == stage && !ShaderPacks.isShadowPass()) draw.accept(event);
        });
    }

    public static void onHudRender(BiConsumer<GuiGraphics, DeltaTracker> draw) {
        NeoForge.EVENT_BUS.addListener(RenderGuiEvent.Post.class, event -> {
            RenderSystem.disableDepthTest();
            draw.accept(event.getGuiGraphics(), event.getPartialTick());
            RenderSystem.enableDepthTest();
        });
    }
}
