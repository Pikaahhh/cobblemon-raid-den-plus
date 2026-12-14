package dev.raiddenplus.battleanim.mixin;

import com.cobblemon.mod.common.pokemon.Pokemon;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.raiddenplus.battleanim.BattleTrainers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.UUID;

/**
 * Drops the arm swing Cobblemon's Pokemon.sendOutWithAnimation sends for a battle send-out in a raid den, since BattleAnims plays the
 * trainer's throw there. Send-outs outside a battle (battleId null) or outside a raid den keep the swing.
 * <p>The target is a Kotlin lambda, so its name changes whenever Cobblemon adds or reorders a lambda in sendOutWithAnimation: check it
 * on every Cobblemon update (a wrong name fails at start-up). It is targeted by name only, since its descriptor's Minecraft types are
 * intermediary at runtime; the swing call is a Minecraft method and is remapped.
 */
@Mixin(value = Pokemon.class, remap = false)
public abstract class SendOutSwingMixin {
    @WrapOperation(method = "sendOutWithAnimation$lambda$1$0", remap = false, at = @At(value = "INVOKE", remap = true,
            target = "Lnet/minecraft/world/entity/LivingEntity;swing(Lnet/minecraft/world/InteractionHand;Z)V"))
    private static void raid_den_plus$noSendOutSwing(LivingEntity owner, InteractionHand hand, boolean self, Operation<Void> original,
                                                     @Local(argsOnly = true) UUID battleId) {
        if (battleId != null && BattleTrainers.inRaidDen(owner)) return;
        original.call(owner, hand, self);
    }
}
