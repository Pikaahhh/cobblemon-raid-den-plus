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
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;

/** The client entrypoint. */
public final class RaidDenPlusClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        CutsceneHud.register();
        RaidMusic.register();
        BattleTransition.register();
        TalkScreen.register();
        DenTracking.register();
        HelperNpcRenderer.register();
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
        BattleAnims.register();
        MaxMovesClient.register();
        MegaFightClient.register();
        BodyActs.register();
        DenIconTextures.register();
        DenIcons.register();
        DenHudMarker.register();
        if (FabricLoader.getInstance().isModLoaded("journeymap")) ClientTickEvents.END_CLIENT_TICK.register(JourneyMapDens::tick);
    }
}
