package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.blocks.block.RaidCrystalBlock;
import com.necro.raid.dens.common.blocks.entity.RaidCrystalBlockEntity;
import com.necro.raid.dens.common.raids.RaidSession;
import com.necro.raid.dens.common.raids.helpers.RaidHelper;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.LevelCap;
import dev.raiddenplus.compat.StandardDens;
import dev.raiddenplus.compat.SvRaidAccess;
import dev.raiddenplus.megafight.MegaRaids;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Stops players joining one of our raids part-way through. */
@Mixin(value = RaidCrystalBlock.class, remap = false)
public abstract class RaidNoLateJoinMixin {
    @Inject(method = "requestJoinRaid", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$noLateJoin(Player player, RaidCrystalBlockEntity crystal, ItemStack key,
            CallbackInfoReturnable<Boolean> info) {
        RaidSession raid = RaidHelper.ACTIVE_RAIDS.get(crystal.getUuid());
        if (StandardDens.is(crystal) || raid != null && !SvRaidAccess.ours(raid) && !MegaRaids.is(raid)) {
            if (player instanceof ServerPlayer raider && LevelCap.keepsOut(raider)) info.setReturnValue(false);
            return;
        }
        player.displayClientMessage(Component.translatable("raid_den_plus.raid.in_progress"), true);
        RaidDenPlus.LOGGER.debug("{} clicked a den whose raid is under way: no joining part-way", player.getName().getString());
        info.setReturnValue(false);
    }
}
