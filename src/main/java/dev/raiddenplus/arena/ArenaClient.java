package dev.raiddenplus.arena;

import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battleanim.BattleAnims;
import dev.raiddenplus.config.RaidsConfig;
import dev.raiddenplus.megafight.MegaEvolveFx;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;

/** Client side of the transformation sequences. */
public final class ArenaClient {
    private ArenaClient() {
    }

    public static void register() {
        ArenaCamera.register();
        DynamaxShrinkClient.register();
        ClientPlayNetworking.registerGlobalReceiver(ArenaNet.Transform.TYPE,
                (payload, context) -> context.client().execute(() -> transform(payload)));
        ClientPlayNetworking.registerGlobalReceiver(ArenaNet.TransformPlan.TYPE,
                (payload, context) -> context.client().execute(() -> ArenaShow.plan(payload)));
        ClientPlayNetworking.registerGlobalReceiver(ArenaNet.MegaSeen.TYPE,
                (payload, context) -> context.client().execute(() -> seen(payload)));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(() -> {
            ArenaShow.clear();
            told = false;
        }));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            ArenaShow.update();
            if (mc.getConnection() != null) style();
        });
        WorldRenderEvents.AFTER_ENTITIES.register(ArenaFx::submit);
        ArenaFx.registerFlush();
    }

    private static boolean told;

    private static void style() {
        boolean old = RaidsConfig.useOldMegaAnimations();
        if (old == told || !ClientPlayNetworking.canSend(ArenaNet.MegaStyle.TYPE)) return;
        ClientPlayNetworking.send(new ArenaNet.MegaStyle(old));
        told = old;
    }

    private static void seen(ArenaNet.MegaSeen m) {
        if (m.trainer() >= 0 && BattleAnims.megaRing(m.trainer(), m.pokemon(), m.wrist(), m.drawn()))
            MegaEvolveFx.ring(m.trainer(), m.pokemon(), m.wrist(), 0);
        MegaEvolveFx.play(m.pokemon());
    }

    private static void transform(ArenaNet.Transform t) {
        RaidDenPlus.LOGGER.debug("Transformation sequence: {} (trainer {}, Pokemon {}, {})", ArenaTransform.name(t.kind()), t.trainer(),
                t.pokemon(), t.held() ? "held" : "unheld");
        ArenaShow.start(t);
    }
}
