package dev.raiddenplus;

import dev.raiddenplus.battleanim.BattleTrainers;
import dev.raiddenplus.battleheal.BattleHeal;
import dev.raiddenplus.block.MegaArenaBlocks;
import dev.raiddenplus.bodyacts.BodyActsDev;
import dev.raiddenplus.compat.*;
import dev.raiddenplus.config.RaidRules;
import dev.raiddenplus.config.RaidsConfig;
import dev.raiddenplus.dev.DevBuild;
import dev.raiddenplus.helper.HelperNpc;
import dev.raiddenplus.maps.MapDens;
import dev.raiddenplus.maxmove.MaxMoves;
import dev.raiddenplus.mega.TeraDisplayCommands;
import dev.raiddenplus.megaden.MegaDens;
import dev.raiddenplus.megafight.MegaFights;
import dev.raiddenplus.solo.SoloEntities;
import dev.raiddenplus.solo.DelayedPokemonRemoval;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mod(RaidDenPlus.NAMESPACE)
public final class RaidDenPlus {
    public static final String NAMESPACE = "raid_den_plus";
    public static final Logger LOGGER = LoggerFactory.getLogger("Raid Den Plus");

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(NAMESPACE, path);
    }

    public static IEventBus modBus;

    public RaidDenPlus(IEventBus modBus) {
        RaidDenPlus.modBus = modBus;
        modBus.addListener(Packets::register);
        LOGGER.info("Cobblemon: Raid Den Plus loading");
        RaidsConfig.load();
        RaidRules.register();
        HelperNpc.register();
        SoloEntities.register();
        DelayedPokemonRemoval.register();
        MapDens.register();
        StandardDens.register();
        OtherDens.register();
        if (DevBuild.isDevBuild()) TeraDisplayCommands.register();
        SvDenShapes.register();
        MegaArenaBlocks.register();
        SvRaidIntro.register();
        SvRaidTypes.register();
        MaxRaids.register();
        SvRaidHelpers.register();
        SvRaidLobby.register();
        SvRaidHud.register();
        TeraDenLoop.register();
        BattleHeal.register();
        SvRaidShield.register();
        RaidGimmicks.register();
        BattleTera.register();
        SvRaidWin.register();
        SvRaidNoItems.register();
        MaxMoves.register();
        BattleTrainers.register();
        MegaFights.register();
        if (DevBuild.isDevBuild()) BodyActsDev.register();
        MegaDens.register();
    }
}
