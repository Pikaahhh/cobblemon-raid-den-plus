package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.blocks.block.RaidCrystalBlock;
import com.necro.raid.dens.common.blocks.entity.RaidCrystalBlockEntity;
import com.necro.raid.dens.common.raids.RaidInstance;
import com.necro.raid.dens.common.raids.helpers.RaidHelper;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.SvRaidAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * No joining one of our raids part-way by clicking its crystal: it upsets the raid. Raid Dens' RaidCrystalBlock.startOrJoinRaid
 * sends a click on a den whose raid is in progress to requestJoinRaid (the join request to the host, then the queue); that is
 * refused here with a line on the action bar. Players already in the raid going back in, starting a raid (the lobby,
 * compat.SvRaidLobby) and joining through the lobby (clicking its crystal before the start, the Invite screen, /crd join) never
 * reach requestJoinRaid and are untouched. A raid outside our dens keeps Raid Dens' own join.
 */
@Mixin(value = RaidCrystalBlock.class, remap = false)
public abstract class RaidNoLateJoinMixin {
    @Inject(method = "requestJoinRaid", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$noLateJoin(Player player, RaidCrystalBlockEntity crystal, ItemStack key, CallbackInfoReturnable<Boolean> info) {
        RaidInstance raid = RaidHelper.ACTIVE_RAIDS.get(crystal.getUuid());
        if (raid != null && !SvRaidAccess.ours(raid)) return;
        player.displayClientMessage(Component.translatable("raid_den_plus.raid.in_progress"), true);
        RaidDenPlus.LOGGER.debug("{} clicked a den whose raid is under way: no joining part-way", player.getName().getString());
        info.setReturnValue(false);
    }
}
