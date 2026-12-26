package dev.raiddenplus.compat;

import com.cobblemon.mod.common.Cobblemon;
import com.github.yajatkaul.mega_showdown.config.MegaShowdownConfig;
import com.github.yajatkaul.mega_showdown.tag.MegaShowdownTags;
import com.github.yajatkaul.mega_showdown.utils.AccessoriesUtils;
import com.necro.raid.dens.common.raids.RaidInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** Ties Mega Showdown's Tera Orb to the raid's own charge. */
public final class SvRaidOrb {
    private static final ResourceLocation KEY = ResourceLocation.fromNamespaceAndPath("cobblemon", "tera_orb");
    private static final ResourceLocation DYNAMAX = ResourceLocation.fromNamespaceAndPath("cobblemon", "dynamax_band");
    private static final int COST = 10;

    private SvRaidOrb() {
    }

    public static void check(ServerPlayer player) {
        RaidInstance raid = SvRaidAccess.raidOf(player);
        if (raid != null && SvRaidAccess.ours(raid) && !MaxRaids.isMax(raid)) {
            Cobblemon.INSTANCE.getPlayerDataManager().getGenericData(player).getKeyItems().remove(DYNAMAX);
        }
        Boolean may = SvRaidShield.mayTerastallize(player);
        if (may != null) {
            var keys = Cobblemon.INSTANCE.getPlayerDataManager().getGenericData(player).getKeyItems();
            boolean has = MegaShowdownConfig.terastallization
                    && (!AccessoriesUtils.findFirstItemWithTag(player, MegaShowdownTags.Items.TERA_ORB).isEmpty()
                            || AccessoriesUtils.checkTagInAccessories(player, MegaShowdownTags.Items.OMNI_RING));
            if (may && has) {
                keys.add(KEY);
            } else {
                keys.remove(KEY);
            }
        }
        RaidGimmicks.strip(player);
    }

    static void refund(ServerPlayer player) {
        ItemStack orb = AccessoriesUtils.findFirstItemWithTag(player, MegaShowdownTags.Items.TERA_ORB);
        if (!orb.isEmpty() && orb.isDamaged()) orb.setDamageValue(Math.max(0, orb.getDamageValue() - COST));
    }
}
