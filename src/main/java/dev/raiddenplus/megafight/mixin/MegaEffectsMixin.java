package dev.raiddenplus.megafight.mixin;

import dev.raiddenplus.megafight.MegaArena;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ClientLevel.class)
public abstract class MegaEffectsMixin {
    // Even shading and no sky
    @Unique private static final DimensionSpecialEffects RAID_DEN_PLUS$ARENA = new DimensionSpecialEffects.NetherEffects();

    @Inject(method = "effects", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$useArenaEffects(CallbackInfoReturnable<DimensionSpecialEffects> info) {
        if (MegaArena.isInArena((Level) (Object) this)) info.setReturnValue(RAID_DEN_PLUS$ARENA);
    }
}
