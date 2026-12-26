package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.blocks.entity.RaidCrystalBlockEntity;
import dev.raiddenplus.compat.StandardDens;
import dev.raiddenplus.compat.SvRaidCycle;
import dev.raiddenplus.megaden.MegaDens;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Makes a crystal take the next boss the maps already show for it instead of rolling a new one, and decides first whether the next one
 * comes from the standard dens' bosses or ours. */
@Mixin(value = RaidCrystalBlockEntity.class, remap = false)
public abstract class RaidCycleMixin {
    @Shadow
    private ResourceLocation raidBoss;

    @Inject(method = "generateRaid", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$shown(Level level, BlockPos pos, BlockState state, CallbackInfo info) {
        RaidCrystalBlockEntity self = (RaidCrystalBlockEntity) (Object) this;
        if (!StandardDens.is(self) && SvRaidCycle.take(level, pos, self, state)) {
            info.cancel();
        } else {
            if (StandardDens.generating(level, pos, self, state)) raidBoss = null;
            MegaDens.generating(level, pos, self, state);
        }
    }

    @Inject(method = "generateRaid", at = @At("RETURN"))
    private void raid_den_plus$picked(Level level, BlockPos pos, BlockState state, CallbackInfo info) {
        StandardDens.picked();
        MegaDens.picked();
    }
}
