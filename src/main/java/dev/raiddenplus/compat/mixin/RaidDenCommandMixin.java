package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.commands.RaidDenCommands;
import com.necro.raid.dens.common.data.raid.RaidCycleMode;
import dev.raiddenplus.compat.DenCommand;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = RaidDenCommands.class, remap = false)
public abstract class RaidDenCommandMixin {
    @Inject(method = "setCrystal", at = @At("HEAD"))
    private static void raid_den_plus$onDenPlaced(Level level, BlockPos pos, BlockState state, boolean canReset, RaidCycleMode cycleMode,
            ResourceLocation boss, ResourceLocation bucket, CallbackInfo info) {
        if (level instanceof ServerLevel serverLevel) DenCommand.onDenPlaced(serverLevel, pos, cycleMode, boss);
    }
}
