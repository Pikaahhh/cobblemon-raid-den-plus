package dev.raiddenplus.compat.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.necro.raid.dens.common.data.raid.RaidBoss;
import dev.raiddenplus.compat.SvRaidDens;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Leaves whether the boss is Terastallized or Dynamaxed to the den in our dens. */
@Mixin(value = RaidBoss.class, remap = false)
public abstract class RaidBossFeatureMixin {
    @ModifyExpressionValue(method = "getBossEntity", at = @At(value = "FIELD", target = "Lcom/necro/raid/dens/common/data/raid/RaidBoss;raidFeature:Ljava/lang/String;"))
    private String raid_den_plus$denDecides(String feature) {
        RaidBoss boss = (RaidBoss) (Object) this;
        return SvRaidDens.denFor(boss) != null ? SvRaidDens.feature(feature) : feature;
    }
}
