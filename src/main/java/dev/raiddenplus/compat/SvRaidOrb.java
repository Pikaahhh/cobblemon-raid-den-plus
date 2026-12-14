package dev.raiddenplus.compat;

import com.cobblemon.mod.common.Cobblemon;
import com.github.yajatkaul.mega_showdown.config.MegaShowdownConfig;
import com.github.yajatkaul.mega_showdown.tag.MegaShowdownTags;
import com.github.yajatkaul.mega_showdown.utils.AccessoriesUtils;
import com.necro.raid.dens.common.raids.RaidInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * Ties Mega Showdown's Tera Orb to the raid's own charge (SvRaidShield). Only loaded when Mega Showdown is present.
 * <p>
 * In 5 star and higher raids, the cobblemon:tera_orb key item (which Mega Showdown's GimmickTurnCheck sets before every battle
 * request, and which gives the move screen its Tera button) follows the raid's charge instead of the orb's, for anyone holding an
 * orb or an Omni Ring. The charge Mega Showdown takes off the orb for Terastallizing is refunded, since in Scarlet and Violet raids
 * charge the orb separately from the overworld.
 */
public final class SvRaidOrb {
    private static final ResourceLocation KEY = ResourceLocation.fromNamespaceAndPath("cobblemon", "tera_orb");
    private static final ResourceLocation DYNAMAX = ResourceLocation.fromNamespaceAndPath("cobblemon", "dynamax_band");
    private static final int COST = 10;

    private SvRaidOrb() {
    }

    /**
     * Called from RaidOrbMixin after Mega Showdown's own check. Removes Dynamax in Tera raids, sets the Tera key item from the raid's
     * charge, and keeps transformations used earlier in the raid switched off (RaidGimmicks.strip).
     */
    public static void check(ServerPlayer player) {
        // No Dynamax in Tera raids. Max raids handle Dynamax themselves (MaxChance).
        RaidInstance raid = SvRaidAccess.raidOf(player);
        if (raid != null && SvRaidAccess.ours(raid) && !MaxRaids.isMax(raid))
            Cobblemon.INSTANCE.getPlayerDataManager().getGenericData(player).getKeyItems().remove(DYNAMAX);
        Boolean may = SvRaidShield.mayTerastallize(player);
        if (may != null) {
            var keys = Cobblemon.INSTANCE.getPlayerDataManager().getGenericData(player).getKeyItems();
            boolean has = MegaShowdownConfig.terastallization && (!AccessoriesUtils.findFirstItemWithTag(player, MegaShowdownTags.Items.TERA_ORB).isEmpty()
                    || AccessoriesUtils.checkTagInAccessories(player, MegaShowdownTags.Items.OMNI_RING));
            if (may && has) keys.add(KEY);
            else keys.remove(KEY);
        }
        // Each transformation once per raid, including in the new battle after a knockout.
        RaidGimmicks.strip(player);
    }

    /** Whether the player has a Tera Orb of their own (or an Omni Ring). */
    static boolean hasOrb(ServerPlayer player) {
        return !AccessoriesUtils.findFirstItemWithTag(player, MegaShowdownTags.Items.TERA_ORB).isEmpty()
                || AccessoriesUtils.checkTagInAccessories(player, MegaShowdownTags.Items.OMNI_RING);
    }

    /** Gives back the durability Mega Showdown took off the player's Tera Orb. */
    static void refund(ServerPlayer player) {
        ItemStack orb = AccessoriesUtils.findFirstItemWithTag(player, MegaShowdownTags.Items.TERA_ORB);
        if (!orb.isEmpty() && orb.isDamaged()) orb.setDamageValue(Math.max(0, orb.getDamageValue() - COST));
    }
}
