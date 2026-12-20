package dev.raiddenplus;

import dev.raiddenplus.battleanim.BattleTrainers;
import dev.raiddenplus.battleheal.BattleHeal;
import dev.raiddenplus.compat.BattleTera;
import dev.raiddenplus.compat.MaxRaids;
import dev.raiddenplus.compat.RaidGimmicks;
import dev.raiddenplus.compat.SvDenShapes;
import dev.raiddenplus.compat.SvRaidHelpers;
import dev.raiddenplus.compat.SvRaidHud;
import dev.raiddenplus.compat.TeraDenLoop;
import dev.raiddenplus.compat.SvRaidIntro;
import dev.raiddenplus.compat.SvRaidLobby;
import dev.raiddenplus.compat.SvRaidNoItems;
import dev.raiddenplus.compat.SvRaidShield;
import dev.raiddenplus.compat.SvRaidTypes;
import dev.raiddenplus.compat.SvRaidWin;
import dev.raiddenplus.config.RaidRules;
import dev.raiddenplus.config.RaidsConfig;
import dev.raiddenplus.dev.DevBuild;
import dev.raiddenplus.dialogue.Dialogue;
import dev.raiddenplus.maps.MapDens;
import dev.raiddenplus.maxmove.MaxMoves;
import dev.raiddenplus.mega.TeraShow;
import dev.raiddenplus.solo.SoloEntities;
import dev.raiddenplus.solo.TrackingHold;
import dev.raiddenplus.helper.HelperNpc;
import net.fabricmc.api.ModInitializer;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Cobblemon: Raid Den Plus adds Tera (Scarlet/Violet) and Max (Sword/Shield) raids to Cobblemon Raid Dens. The main entrypoint: the
 * config, the helpers' entity and the raid dialogue first, then each system in turn. Test commands register only in a dev build
 * (DevBuild).
 */
public final class RaidDenPlus implements ModInitializer {
    public static final String NAMESPACE = "raid_den_plus";
    public static final Logger LOGGER = LoggerFactory.getLogger("Raid Den Plus");

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(NAMESPACE, path);
    }

    @Override
    public void onInitialize() {
        LOGGER.info("Cobblemon: Raid Den Plus loading");
        RaidsConfig.load();
        RaidRules.register();
        HelperNpc.register();
        Dialogue.register();
        SoloEntities.register();
        TrackingHold.register();
        MapDens.register();
        if (DevBuild.on()) TeraShow.register();
        SvDenShapes.register();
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
}
