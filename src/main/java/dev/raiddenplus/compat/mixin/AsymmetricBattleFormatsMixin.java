package dev.raiddenplus.compat.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.necro.asymmetric.battles.common.api.AsymmetricBattleFormats;
import com.necro.asymmetric.battles.common.config.DefaultBattleFormat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Slice;

// A raid needs room for two trainers on each side, and with wild battles set to SINGLES there is only room for one
@Mixin(value = AsymmetricBattleFormats.class, remap = false)
public abstract class AsymmetricBattleFormatsMixin {
    @ModifyExpressionValue(method = "<clinit>", require = 0,
            at = @At(value = "FIELD", target = "Lcom/necro/asymmetric/battles/common/config/AsymmetricConfig;WILD_BATTLE_FORMAT:Lcom/necro/asymmetric/battles/common/config/DefaultBattleFormat;"),
            slice = @Slice(from = @At(value = "CONSTANT", args = "stringValue=raid_singles")))
    private static DefaultBattleFormat raid_den_plus$keepRoomInRaids(DefaultBattleFormat wildBattles) {
        return DefaultBattleFormat.MULTI;
    }
}
