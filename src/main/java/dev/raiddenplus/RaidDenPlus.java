package dev.raiddenplus;

import dev.raiddenplus.battleanim.BattleTrainers;
import dev.raiddenplus.battleheal.BattleHeal;
import dev.raiddenplus.block.MegaArenaBlocks;
import dev.raiddenplus.bodyacts.BodyActsDev;
import dev.raiddenplus.compat.BattleTera;
import dev.raiddenplus.compat.MaxRaids;
import dev.raiddenplus.compat.OtherDens;
import dev.raiddenplus.compat.RaidGimmicks;
import dev.raiddenplus.compat.StandardDens;
import dev.raiddenplus.compat.SvDenShapes;
import dev.raiddenplus.compat.SvRaidHelpers;
import dev.raiddenplus.compat.SvRaidHud;
import dev.raiddenplus.compat.SvRaidIntro;
import dev.raiddenplus.compat.SvRaidLobby;
import dev.raiddenplus.compat.SvRaidNoItems;
import dev.raiddenplus.compat.SvRaidShield;
import dev.raiddenplus.compat.SvRaidTypes;
import dev.raiddenplus.compat.SvRaidWin;
import dev.raiddenplus.compat.TeraDenLoop;
import dev.raiddenplus.config.RaidRules;
import dev.raiddenplus.config.RaidsConfig;
import dev.raiddenplus.dev.DevBuild;
import dev.raiddenplus.dialogue.Dialogue;
import dev.raiddenplus.helper.HelperNpc;
import dev.raiddenplus.maps.MapDens;
import dev.raiddenplus.maxmove.MaxMoves;
import dev.raiddenplus.mega.TeraShow;
import dev.raiddenplus.megaden.MegaDens;
import dev.raiddenplus.megafight.MegaFights;
import dev.raiddenplus.solo.SoloEntities;
import dev.raiddenplus.solo.TrackingHold;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** The mod's entrypoint. */
@Mod(RaidDenPlus.NAMESPACE)
public final class RaidDenPlus {
    public static final String NAMESPACE = "raid_den_plus";
    public static final Logger LOGGER = LoggerFactory.getLogger("Raid Den Plus");

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(NAMESPACE, path);
    }

    private static IEventBus modBus;

    public RaidDenPlus(IEventBus modBus) {
        RaidDenPlus.modBus = modBus;
        modBus.addListener(Packets::register);
        LOGGER.info("Cobblemon: Raid Den Plus loading");
        RaidsConfig.load();
        RaidRules.register(modBus);
        HelperNpc.register(modBus);
        Dialogue.register();
        SoloEntities.register();
        TrackingHold.register();
        MapDens.register();
        StandardDens.register();
        OtherDens.register();
        if (DevBuild.on()) TeraShow.register();
        SvDenShapes.register(modBus);
        MegaArenaBlocks.register(modBus);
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
        if (DevBuild.on()) BodyActsDev.register();
        MegaDens.register();
    }

    public static IEventBus modBus() {
        return modBus;
    }
}
