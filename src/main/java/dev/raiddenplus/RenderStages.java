package dev.raiddenplus;

import dev.raiddenplus.compat.ShaderPacks;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.function.Consumer;

/**
 * The points in a level frame where the mod draws.
 * <ul>
 * <li>start: just after the sky, before terrain and entities.</li>
 * <li>beforeEntities: after the solid and cutout terrain. The camera's rotation is only in the event's model-view matrix here,
 *     not on RenderSystem's model-view stack.</li>
 * <li>afterEntities: right after the entities, with the camera's rotation on the model-view stack.</li>
 * <li>end: after the whole level, before the hand.</li>
 * </ul>
 * Shader packs also send their shadow map's terrain through these stages. Nothing is drawn for those.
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

    /** The afterEntities point with a priority, to draw before or after the normal draws there. */
    public static void afterEntities(EventPriority priority, Consumer<RenderLevelStageEvent> draw) {
        at(RenderLevelStageEvent.Stage.AFTER_ENTITIES, priority, draw);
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
