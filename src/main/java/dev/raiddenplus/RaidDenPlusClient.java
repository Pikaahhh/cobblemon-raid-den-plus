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
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

@Mod(value = RaidDenPlus.NAMESPACE, dist = Dist.CLIENT)
public final class RaidDenPlusClient {
    public RaidDenPlusClient() {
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
        if (ModList.get().isLoaded("journeymap")) {
            NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> JourneyMapDens.tick(Minecraft.getInstance()));
        }
    }
}
