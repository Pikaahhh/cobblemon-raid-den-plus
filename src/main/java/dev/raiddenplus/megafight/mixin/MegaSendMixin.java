package dev.raiddenplus.megafight.mixin;

import com.cobblemon.mod.common.client.keybind.keybinds.PartySendBinding;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.raiddenplus.megafight.MegaBody;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = PartySendBinding.class, remap = false)
public abstract class MegaSendMixin {
    @WrapOperation(method = "processEntityTarget", at = @At(value = "INVOKE", remap = true, target = "Lnet/minecraft/world/phys/Vec3;distanceToSqr(Lnet/minecraft/world/phys/Vec3;)D"))
    private double raid_den_plus$measureToBody(Vec3 targetPos, Vec3 playerPos, Operation<Double> original,
            @Local(argsOnly = true) LocalPlayer player, @Local(argsOnly = true) LivingEntity target) {
        double distanceSqr = original.call(targetPos, playerPos);
        if (MegaBody.isHanging(target)) {
            return Math.min(distanceSqr, MegaBody.distanceToSqr((PokemonEntity) target, player.getEyePosition()));
        }
        return distanceSqr;
    }
}
