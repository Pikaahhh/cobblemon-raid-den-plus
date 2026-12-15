package dev.raiddenplus.compat.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.necro.raid.dens.common.data.raid.RaidBoss;
import dev.raiddenplus.compat.SvRaidDens;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * In our dens the den decides whether the boss is Terastallized or Dynamaxed, so a boss file's dynamax or tera raid_feature isn't
 * applied to the boss when it is created (SvRaidDens.feature). Other features, such as mega, are kept.
 */
@Mixin(value = RaidBoss.class, remap = false)
public abstract class RaidBossFeatureMixin {
    @ModifyExpressionValue(method = "getBossEntity", at = @At(value = "FIELD",
            target = "Lcom/necro/raid/dens/common/data/raid/RaidBoss;raidFeature:Ljava/lang/String;"))
    private String raid_den_plus$denDecides(String feature) {
        RaidBoss boss = (RaidBoss) (Object) this;
        return SvRaidDens.denFor(boss) != null ? SvRaidDens.feature(feature) : feature;
    }
}
