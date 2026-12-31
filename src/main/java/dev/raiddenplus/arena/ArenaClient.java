package dev.raiddenplus.arena;

import dev.raiddenplus.LeftWorld;
import dev.raiddenplus.Packets;
import dev.raiddenplus.PacketsClient;
import dev.raiddenplus.RenderStages;
import dev.raiddenplus.battleanim.BattleAnims;
import dev.raiddenplus.config.RaidsConfig;
import dev.raiddenplus.megafight.MegaEvolveFx;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

public final class ArenaClient {
    private static boolean toldOldStyle;

    public static void register() {
        ArenaCamera.register();
        DynamaxShrinkClient.register();
        Packets.setClientHandler(TransformPackets.Transform.TYPE,
                payload -> Minecraft.getInstance().execute(() -> TransformTiming.start(payload)));
        Packets.setClientHandler(TransformPackets.TransformPlan.TYPE,
                payload -> Minecraft.getInstance().execute(() -> TransformTiming.followPlan(payload)));
        Packets.setClientHandler(TransformPackets.MegaSeen.TYPE, payload -> Minecraft.getInstance().execute(() -> playMega(payload)));
        LeftWorld.onLeave(() -> {
            TransformTiming.clear();
            toldOldStyle = false;
        });

        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> {
            TransformTiming.update();
            if (Minecraft.getInstance().getConnection() != null) sendMegaStyle();
        });
        RenderStages.onAfterEntities(ArenaFx::submit);
        ArenaFx.registerFlush();
    }

    private static void sendMegaStyle() {
        boolean usesOld = RaidsConfig.useOldMegaAnimations();
        if (usesOld == toldOldStyle || !PacketsClient.canSend(TransformPackets.MegaStyle.TYPE)) return;
        PacketDistributor.sendToServer(new TransformPackets.MegaStyle(usesOld));
        toldOldStyle = usesOld;
    }

    private static void playMega(TransformPackets.MegaSeen mega) {
        if (mega.trainer() >= 0 && BattleAnims.startMegaRing(mega.trainer(), mega.pokemon(), mega.wrist(), mega.drawsBracelet())) {
            MegaEvolveFx.addRing(mega.trainer(), mega.pokemon(), mega.wrist(), 0);
        }
        MegaEvolveFx.play(mega.pokemon());
    }
}
