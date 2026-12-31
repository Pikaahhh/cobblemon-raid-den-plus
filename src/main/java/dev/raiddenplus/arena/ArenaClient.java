package dev.raiddenplus.arena;

import dev.raiddenplus.LeftWorld;
import dev.raiddenplus.battleanim.BattleAnims;
import dev.raiddenplus.config.RaidsConfig;
import dev.raiddenplus.megafight.MegaEvolveFx;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;

public final class ArenaClient {
    private static boolean toldOldStyle;

    public static void register() {
        ArenaCamera.register();
        DynamaxShrinkClient.register();
        ClientPlayNetworking.registerGlobalReceiver(TransformPackets.Transform.TYPE,
                (payload, context) -> context.client().execute(() -> TransformTiming.start(payload)));
        ClientPlayNetworking.registerGlobalReceiver(TransformPackets.TransformPlan.TYPE,
                (payload, context) -> context.client().execute(() -> TransformTiming.followPlan(payload)));
        ClientPlayNetworking.registerGlobalReceiver(TransformPackets.MegaSeen.TYPE,
                (payload, context) -> context.client().execute(() -> playMega(payload)));
        LeftWorld.onLeave(() -> {
            TransformTiming.clear();
            toldOldStyle = false;
        });

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            TransformTiming.update();
            if (mc.getConnection() != null) sendMegaStyle();
        });
        WorldRenderEvents.AFTER_ENTITIES.register(ArenaFx::submit);
        ArenaFx.registerFlush();
    }

    private static void sendMegaStyle() {
        boolean usesOld = RaidsConfig.useOldMegaAnimations();
        if (usesOld == toldOldStyle || !ClientPlayNetworking.canSend(TransformPackets.MegaStyle.TYPE)) return;
        ClientPlayNetworking.send(new TransformPackets.MegaStyle(usesOld));
        toldOldStyle = usesOld;
    }

    private static void playMega(TransformPackets.MegaSeen mega) {
        if (mega.trainer() >= 0 && BattleAnims.startMegaRing(mega.trainer(), mega.pokemon(), mega.wrist(), mega.drawsBracelet())) {
            MegaEvolveFx.addRing(mega.trainer(), mega.pokemon(), mega.wrist(), 0);
        }
        MegaEvolveFx.play(mega.pokemon());
    }
}
