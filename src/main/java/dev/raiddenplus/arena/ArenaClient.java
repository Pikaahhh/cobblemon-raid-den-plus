package dev.raiddenplus.arena;

import dev.raiddenplus.RaidDenPlus;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;

/**
 * Client side of the transformation sequences. When the server announces a transformation (ArenaNet.Transform) this client plays its
 * sequence (ArenaShow: the trainer's gesture, the effects and the raid camera's shots), receives the agreed timing
 * (ArenaNet.TransformPlan), and draws the effects in the world each frame (ArenaFx). Registered from battleanim.BattleAnims.
 */
public final class ArenaClient {
    private ArenaClient() {
    }

    public static void register() {
        ArenaCamera.register();
        DynamaxShrinkClient.register();
        ClientPlayNetworking.registerGlobalReceiver(ArenaNet.Transform.TYPE, (payload, context) -> context.client().execute(() -> transform(payload)));
        ClientPlayNetworking.registerGlobalReceiver(ArenaNet.TransformPlan.TYPE, (payload, context) -> context.client().execute(() -> ArenaShow.plan(payload)));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(ArenaShow::clear));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> ArenaShow.update());
        // a transformation's effects in the world while its sequence plays
        WorldRenderEvents.AFTER_ENTITIES.register(ArenaFx::submit);
        ArenaFx.registerFlush();
    }

    private static void transform(ArenaNet.Transform t) {
        RaidDenPlus.LOGGER.debug("Transformation sequence: {} (trainer {}, Pokemon {}, {})", ArenaTransform.name(t.kind()), t.trainer(), t.pokemon(), t.held() ? "held" : "unheld");
        ArenaShow.start(t);
    }
}
