package dev.raiddenplus.arena;

import dev.raiddenplus.Packets;
import dev.raiddenplus.PacketsClient;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.RenderStages;
import dev.raiddenplus.battleanim.BattleAnims;
import dev.raiddenplus.config.RaidsConfig;
import dev.raiddenplus.megafight.MegaEvolveFx;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

/** Client side of the transformation sequences. */
public final class ArenaClient {
    private ArenaClient() {
    }

    public static void register() {
        ArenaCamera.register();
        DynamaxShrinkClient.register();
        Packets.onClient(ArenaNet.Transform.TYPE, payload -> Minecraft.getInstance().execute(() -> transform(payload)));
        Packets.onClient(ArenaNet.TransformPlan.TYPE, payload -> Minecraft.getInstance().execute(() -> ArenaShow.plan(payload)));
        Packets.onClient(ArenaNet.MegaSeen.TYPE, payload -> Minecraft.getInstance().execute(() -> seen(payload)));
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> Minecraft.getInstance().execute(() -> {
            ArenaShow.clear();
            told = false;
        }));
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> {
            ArenaShow.update();
            if (Minecraft.getInstance().getConnection() != null) style();
        });
        RenderStages.afterEntities(ArenaFx::submit);
        ArenaFx.registerFlush();
    }

    private static boolean told;

    private static void style() {
        boolean old = RaidsConfig.useOldMegaAnimations();
        if (old == told || !PacketsClient.canSend(ArenaNet.MegaStyle.TYPE)) return;
        PacketDistributor.sendToServer(new ArenaNet.MegaStyle(old));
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
