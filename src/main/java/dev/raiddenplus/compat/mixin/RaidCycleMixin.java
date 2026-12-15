package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.blocks.entity.RaidCrystalBlockEntity;
import dev.raiddenplus.compat.SvRaidCycle;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Makes a crystal take the next boss the maps already show for it instead of rolling a new one (SvRaidCycle). Raid Dens' Wishing
 * Piece sets a boss through generateRaidBoss directly, skipping this, and so rerolls the den as it is meant to.
 */
@Mixin(value = RaidCrystalBlockEntity.class, remap = false)
public abstract class RaidCycleMixin {
    @Inject(method = "generateRaid", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$shown(Level level, BlockPos pos, BlockState state, CallbackInfo info) {
        if (SvRaidCycle.take(level, pos, (RaidCrystalBlockEntity) (Object) this, state)) info.cancel();
    }
}
