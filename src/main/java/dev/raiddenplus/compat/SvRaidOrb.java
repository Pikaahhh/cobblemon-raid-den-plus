package dev.raiddenplus.compat;

import com.cobblemon.mod.common.Cobblemon;
import com.github.yajatkaul.mega_showdown.config.MegaShowdownConfig;
import com.github.yajatkaul.mega_showdown.tag.MegaShowdownTags;
import com.github.yajatkaul.mega_showdown.utils.AccessoriesUtils;
import com.necro.raid.dens.common.raids.RaidInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.Set;

public final class SvRaidOrb {
    private static final ResourceLocation TERA_ORB = ResourceLocation.fromNamespaceAndPath("cobblemon", "tera_orb");
    private static final ResourceLocation DYNAMAX_BAND = ResourceLocation.fromNamespaceAndPath("cobblemon", "dynamax_band");

    public static void updateKeyItems(ServerPlayer player) {
        Set<ResourceLocation> keyItems = Cobblemon.INSTANCE.getPlayerDataManager().getGenericData(player).getKeyItems();
        RaidInstance raid = SvRaidAccess.getRaidOf(player);
        if (raid != null && SvRaidAccess.isInOurDen(raid) && !MaxRaids.isMax(raid)) keyItems.remove(DYNAMAX_BAND);
        Boolean canTerastallize = SvRaidShield.canTerastallize(player);
        if (canTerastallize != null) {
            boolean hasOrb = MegaShowdownConfig.terastallization
                    && (!AccessoriesUtils.findFirstItemWithTag(player, MegaShowdownTags.Items.TERA_ORB).isEmpty()
                            || AccessoriesUtils.checkTagInAccessories(player, MegaShowdownTags.Items.OMNI_RING));
            if (canTerastallize && hasOrb) keyItems.add(TERA_ORB);
            else keyItems.remove(TERA_ORB);
        }
        RaidGimmicks.removeUsedKeyItems(player);
    }

    static void repairOrb(ServerPlayer player) {
        ItemStack orb = AccessoriesUtils.findFirstItemWithTag(player, MegaShowdownTags.Items.TERA_ORB);
        if (!orb.isEmpty() && orb.isDamaged()) orb.setDamageValue(Math.max(0, orb.getDamageValue() - 10));
    }
}
