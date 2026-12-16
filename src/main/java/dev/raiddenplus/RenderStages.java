package dev.raiddenplus;

import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.function.Consumer;

/**
 * The points of a level frame the mod draws at.
 * <ul>
 * <li>start: before the terrain and entities (just after the sky).</li>
 * <li>beforeEntities: once the solid and cutout terrain is down. The camera's rotation isn't on RenderSystem's model-view stack yet
 *     here; it is the event's model-view matrix.</li>
 * <li>afterEntities: right after the entities, with the camera's rotation on the model-view stack.</li>
 * <li>end: once the whole level is drawn, before the hand.</li>
 * </ul>
 */
public final class RenderStages {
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

    /** afterEntities, before or after the normal draws there. */
    public static void afterEntities(EventPriority priority, Consumer<RenderLevelStageEvent> draw) {
        at(RenderLevelStageEvent.Stage.AFTER_ENTITIES, priority, draw);
    }

    public static void end(Consumer<RenderLevelStageEvent> draw) {
        at(RenderLevelStageEvent.Stage.AFTER_LEVEL, EventPriority.NORMAL, draw);
    }

    private static void at(RenderLevelStageEvent.Stage stage, EventPriority priority, Consumer<RenderLevelStageEvent> draw) {
        NeoForge.EVENT_BUS.addListener(priority, false, RenderLevelStageEvent.class, event -> {
            if (event.getStage() == stage) draw.accept(event);
        });
    }
}
