package dev.raiddenplus;

import dev.raiddenplus.compat.ShaderPacks;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/** The points in a level frame where the mod draws. */
public final class RenderStages {
    private static final List<Consumer<RenderLevelStageEvent>> LAST = new CopyOnWriteArrayList<>();

    private RenderStages() {
    }

    public static void start(Consumer<RenderLevelStageEvent> draw) {
        at(RenderLevelStageEvent.Stage.AFTER_SKY, EventPriority.NORMAL, draw);
    }

    public static void beforeEntities(Consumer<RenderLevelStageEvent> draw) {
        at(RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS, EventPriority.NORMAL, draw);
    }

    public static void afterEntities(Consumer<RenderLevelStageEvent> draw) {
        afterEntities(EventPriority.NORMAL, draw);
    }

    public static void afterEntities(EventPriority priority, Consumer<RenderLevelStageEvent> draw) {
        at(RenderLevelStageEvent.Stage.AFTER_ENTITIES, priority, draw);
    }

    public static void last(Consumer<RenderLevelStageEvent> draw) {
        LAST.add(draw);
    }

    public static void drawLast(RenderLevelStageEvent event) {
        for (Consumer<RenderLevelStageEvent> draw : LAST) {
            draw.accept(event);
        }
    }

    public static void end(Consumer<RenderLevelStageEvent> draw) {
        at(RenderLevelStageEvent.Stage.AFTER_LEVEL, EventPriority.NORMAL, draw);
    }

    private static void at(RenderLevelStageEvent.Stage stage, EventPriority priority, Consumer<RenderLevelStageEvent> draw) {
        NeoForge.EVENT_BUS.addListener(priority, false, RenderLevelStageEvent.class, event -> {
            if (event.getStage() == stage && !ShaderPacks.shadowPass()) draw.accept(event);
        });
    }
}
