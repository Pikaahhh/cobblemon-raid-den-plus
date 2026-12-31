package dev.raiddenplus;

import dev.raiddenplus.battle.BattleTransition;
import dev.raiddenplus.battle.RaidMusic;
import dev.raiddenplus.battleanim.BattleAnims;
import dev.raiddenplus.bodyacts.BodyActs;
import dev.raiddenplus.compat.*;
import dev.raiddenplus.helper.HelperNpcRenderer;
import dev.raiddenplus.helper.TrainerSkins;
import dev.raiddenplus.look.CutsceneHud;
import dev.raiddenplus.maps.*;
import dev.raiddenplus.maxmove.MaxMovesClient;
import dev.raiddenplus.megafight.MegaFightClient;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;

public final class RaidDenPlusClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        LeftWorld.register();
        CutsceneHud.register();
        RaidMusic.register();
        BattleTransition.register();
        DenTracking.register();
        HelperNpcRenderer.register();
        TrainerSkins.register();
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
        PlayerAnimationPacks.register();
        MaxMovesClient.register();
        MegaFightClient.register();
        BodyActs.register();
        DenIconTextures.register();
        DenIcons.register();
        DenHudMarker.register();
        if (FabricLoader.getInstance().isModLoaded("journeymap")) ClientTickEvents.END_CLIENT_TICK.register(JourneyMapDens::tick);
    }
}
