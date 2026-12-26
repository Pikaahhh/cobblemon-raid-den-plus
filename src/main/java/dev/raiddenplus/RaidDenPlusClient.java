package dev.raiddenplus;

import dev.raiddenplus.battle.BattleTransition;
import dev.raiddenplus.battle.RaidMusic;
import dev.raiddenplus.battleanim.BattleAnims;
import dev.raiddenplus.bodyacts.BodyActs;
import dev.raiddenplus.compat.BattleTeraClient;
import dev.raiddenplus.compat.SvRaidDensClient;
import dev.raiddenplus.compat.SvRaidFxClient;
import dev.raiddenplus.compat.SvRaidHandoff;
import dev.raiddenplus.compat.SvRaidHudClient;
import dev.raiddenplus.compat.SvRaidIntroClient;
import dev.raiddenplus.compat.SvRaidLobbyClient;
import dev.raiddenplus.compat.SvRaidShieldClient;
import dev.raiddenplus.compat.SvRaidWinClient;
import dev.raiddenplus.compat.TeraDenLoopClient;
import dev.raiddenplus.dialogue.TalkScreen;
import dev.raiddenplus.helper.HelperNpcRenderer;
import dev.raiddenplus.look.CutsceneHud;
import dev.raiddenplus.maps.DenHudMarker;
import dev.raiddenplus.maps.DenIconTextures;
import dev.raiddenplus.maps.DenIcons;
import dev.raiddenplus.maps.DenTracking;
import dev.raiddenplus.maps.JourneyMapDens;
import dev.raiddenplus.maxmove.MaxMovesClient;
import dev.raiddenplus.megafight.MegaFightClient;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** The client entrypoint. */
@Mod(value = RaidDenPlus.NAMESPACE, dist = Dist.CLIENT)
public final class RaidDenPlusClient {
    public RaidDenPlusClient(IEventBus modBus) {
        CutsceneHud.register();
        RaidMusic.register();
        BattleTransition.register();
        TalkScreen.register();
        DenTracking.register();
        HelperNpcRenderer.register(modBus);
        SvRaidDensClient.register();
        TeraDenLoopClient.register();
        SvRaidIntroClient.register();
        SvRaidHandoff.register();
        SvRaidLobbyClient.register();
        SvRaidHudClient.register();
        SvRaidShieldClient.register();
        BattleTeraClient.register();
        SvRaidWinClient.register();
        SvRaidFxClient.register();
        BattleAnims.register(modBus);
        MaxMovesClient.register();
        MegaFightClient.register(modBus);
        BodyActs.register(modBus);
        DenIconTextures.register(modBus);
        DenIcons.register();
        DenHudMarker.register();
        if (ModList.get().isLoaded("journeymap")) {
            NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> JourneyMapDens.tick(Minecraft.getInstance()));
        }
    }
}
