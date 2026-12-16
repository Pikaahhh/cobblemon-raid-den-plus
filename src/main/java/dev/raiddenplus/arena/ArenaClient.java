package dev.raiddenplus.arena;

import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.RenderStages;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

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
        Packets.onClient(ArenaNet.Transform.TYPE, payload -> Minecraft.getInstance().execute(() -> transform(payload)));
        Packets.onClient(ArenaNet.TransformPlan.TYPE, payload -> Minecraft.getInstance().execute(() -> ArenaShow.plan(payload)));
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> Minecraft.getInstance().execute(ArenaShow::clear));
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> ArenaShow.update());
        // a transformation's effects in the world while its sequence plays
        RenderStages.afterEntities(ArenaFx::submit);
        ArenaFx.registerFlush();
    }

    private static void transform(ArenaNet.Transform t) {
        RaidDenPlus.LOGGER.debug("Transformation sequence: {} (trainer {}, Pokemon {}, {})", ArenaTransform.name(t.kind()), t.trainer(), t.pokemon(), t.held() ? "held" : "unheld");
        ArenaShow.start(t);
    }
}
