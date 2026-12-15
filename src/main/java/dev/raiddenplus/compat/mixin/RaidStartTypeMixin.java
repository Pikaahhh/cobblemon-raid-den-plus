package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.blocks.block.RaidCrystalBlock;
import com.necro.raid.dens.common.blocks.entity.RaidCrystalBlockEntity;
import dev.raiddenplus.compat.SvRaidTypes;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * While a raid starts at a crystal, the boss's type reads as the crystal's rolled type for the den (SvRaidTypes). It is kept for the
 * boss's Tera type, set when Raid Dens creates the boss once the den is placed (RaidBossNodeMixin).
 */
@Mixin(value = RaidCrystalBlock.class, remap = false)
public abstract class RaidStartTypeMixin {
    @Inject(method = "startRaid", at = @At("HEAD"))
    private void raid_den_plus$typeOn(Player player, RaidCrystalBlockEntity crystal, CallbackInfoReturnable<Boolean> info) {
        SvRaidTypes.fromCrystal(crystal);
    }

    @Inject(method = "startRaid", at = @At("RETURN"))
    private void raid_den_plus$typeOff(Player player, RaidCrystalBlockEntity crystal, CallbackInfoReturnable<Boolean> info) {
        SvRaidTypes.set(null);
    }
}
