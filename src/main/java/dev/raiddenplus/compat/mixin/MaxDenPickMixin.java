package dev.raiddenplus.compat.mixin;

import dev.raiddenplus.compat.MaxDenSpot;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Lets the crosshair hit a Max den's whole 2 x 2 shape (compat.MaxDenSpot.pick). Vanilla only tests a block's shape in the blocks
 *  the look ray crosses, so the parts outside the crystal's own block would be missed. */
@Mixin(GameRenderer.class)
public abstract class MaxDenPickMixin {
    @Inject(method = "pick(Lnet/minecraft/world/entity/Entity;DDF)Lnet/minecraft/world/phys/HitResult;", at = @At("RETURN"), cancellable = true)
    private void raid_den_plus$maxDenPick(Entity camera, double blockRange, double entityRange, float partial, CallbackInfoReturnable<HitResult> info) {
        HitResult hit = MaxDenSpot.pick(camera, partial, blockRange, info.getReturnValue());
        if (hit != info.getReturnValue()) info.setReturnValue(hit);
    }
}
