package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.necro.raid.dens.common.raids.RaidInstance;
import com.necro.raid.dens.common.raids.RaidSession;
import dev.raiddenplus.compat.SvRaidHelpers;
import dev.raiddenplus.compat.SvRaidShield;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Changes what a hit does to a raid's shared HP. */
@Mixin(value = RaidInstance.class, remap = false)
public abstract class RaidShieldMixin {
    @ModifyVariable(method = "syncHealth", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private float raid_den_plus$svShield(float damage, @Local(argsOnly = true) PokemonBattle battle) {
        RaidInstance raid = (RaidInstance) (Object) this;
        return SvRaidShield.damage(raid, SvRaidHelpers.damage(raid, battle, damage));
    }

    @WrapOperation(method = "syncHealth", at = @At(value = "INVOKE", target = "Lcom/necro/raid/dens/common/raids/RaidSession$DamageRecord;addDamage(F)V"))
    private void raid_den_plus$noCredit(RaidSession.DamageRecord record, float damage, Operation<Void> original,
            @Local(argsOnly = true) PokemonBattle battle) {
        if (!SvRaidHelpers.helps(battle)) original.call(record, damage);
    }
}
