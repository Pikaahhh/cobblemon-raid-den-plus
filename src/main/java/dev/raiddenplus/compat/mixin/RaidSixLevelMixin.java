package dev.raiddenplus.compat.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.necro.raid.dens.common.data.raid.RaidBoss;
import dev.raiddenplus.compat.SvRaidDens;
import dev.raiddenplus.compat.SvRaidTiers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Raises a 6 star raid boss in our dens to Lv. 90 as in Scarlet and Violet (SvRaidTiers.bossLevel), where Raid Dens defaults to 75.
 * Only the default is changed, so a config set to anything else is kept, and bosses fought in other dens keep Raid Dens' level.
 * The caught Pokémon stays Lv. 75, as in the games.
 */
@Mixin(value = RaidBoss.class, remap = false)
public abstract class RaidSixLevelMixin {
    @ModifyExpressionValue(method = "getBossEntity", at = @At(value = "INVOKE", target = "Lcom/necro/raid/dens/common/config/TierConfig;bossLevel()I"))
    private int raid_den_plus$svLevel(int level) {
        RaidBoss boss = (RaidBoss) (Object) this;
        return SvRaidDens.denFor(boss) != null ? SvRaidTiers.bossLevel(boss.getTier(), level) : level;
    }
}
