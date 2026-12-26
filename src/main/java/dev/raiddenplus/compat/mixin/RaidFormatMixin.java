package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.data.raid.RaidBattleFormat;
import com.necro.raid.dens.common.data.raid.RaidBoss;
import dev.raiddenplus.compat.SvRaidDens;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keeps raids in our dens one singles battle per raider against the shared boss, whatever battle_format a boss or its tier config asks
 * for. */
@Mixin(value = RaidBoss.class, remap = false)
public abstract class RaidFormatMixin {
    @Inject(method = "getBattleFormat", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$svSingles(CallbackInfoReturnable<RaidBattleFormat> info) {
        if (SvRaidDens.denFor((RaidBoss) (Object) this) != null) info.setReturnValue(RaidBattleFormat.SINGLES);
    }

    @ModifyArg(method = "getBossEntity", at = @At(value = "INVOKE", target = "Lcom/cobblemon/mod/common/api/pokemon/feature/IntSpeciesFeature;<init>(Ljava/lang/String;I)V"), index = 1)
    private int raid_den_plus$svOneAttack(int attacks) {
        return SvRaidDens.denFor((RaidBoss) (Object) this) != null ? 1 : attacks;
    }
}
