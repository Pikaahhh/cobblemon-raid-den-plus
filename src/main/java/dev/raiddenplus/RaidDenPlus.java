package dev.raiddenplus;

import dev.raiddenplus.battleanim.BattleTrainers;
import dev.raiddenplus.battleheal.BattleHeal;
import dev.raiddenplus.compat.BattleTera;
import dev.raiddenplus.compat.MaxRaids;
import dev.raiddenplus.compat.RaidGimmicks;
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
import dev.raiddenplus.solo.SoloEntities;
import dev.raiddenplus.solo.TrackingHold;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Cobblemon: Raid Den Plus adds Tera (Scarlet/Violet) and Max (Sword/Shield) raids to Cobblemon Raid Dens. The main entrypoint: the
 * config, the helpers' entity and the raid dialogue first, then each system in turn. Test commands register only in a dev build
 * (DevBuild). The client half starts from RaidDenPlusClient once this is done.
 */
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
        if (DevBuild.on()) TeraShow.register();
        SvDenShapes.register(modBus);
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
    }

    /** The mod's event bus, where registration events are posted. */
    public static IEventBus modBus() {
        return modBus;
    }
}
