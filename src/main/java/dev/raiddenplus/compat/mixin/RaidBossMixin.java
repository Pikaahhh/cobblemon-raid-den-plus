package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.necro.raid.dens.common.data.raid.*;
import dev.raiddenplus.compat.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = RaidBoss.class, remap = false)
public abstract class RaidBossMixin {
    @Shadow private PokemonProperties reward;
    @Shadow private PokemonProperties boss;
    @Shadow private RaidTier raidTier;
    @Shadow private transient ResourceLocation id;

    @Unique
    private boolean raid_den_plus$usesOurDen() {
        return SvRaidDens.getDefaultDen((RaidBoss) (Object) this) != null;
    }

    @Inject(method = "getRandomDen", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$pickDen(RandomSource random, CallbackInfoReturnable<ResourceLocation> info) {
        ResourceLocation den = SvRaidDens.pickDen((RaidBoss) (Object) this, random);
        if (den != null) info.setReturnValue(den);
    }

    @Inject(method = "getType", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$rolledType(CallbackInfoReturnable<RaidType> info) {
        RaidType type = SvRaidTypes.getTera();
        if (type != null) info.setReturnValue(type);
    }

    // Everyone fights the shared boss on their own
    @Inject(method = "getBattleFormat", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$forceSingles(CallbackInfoReturnable<RaidBattleFormat> info) {
        if (raid_den_plus$usesOurDen()) info.setReturnValue(RaidBattleFormat.SINGLES);
    }

    @ModifyArg(method = "getBossEntity", at = @At(value = "INVOKE", target = "Lcom/cobblemon/mod/common/api/pokemon/feature/IntSpeciesFeature;<init>(Ljava/lang/String;I)V"), index = 1)
    private int raid_den_plus$limitAttacks(int attacks) {
        return raid_den_plus$usesOurDen() ? 1 : attacks;
    }

    // This has to happen before Raid Dens fills in the rest from the stars
    @Inject(method = "applyDefaults", at = @At("HEAD"))
    private void raid_den_plus$starsByLevel(CallbackInfo info) {
        if (id == null || raidTier == null) return;
        Integer level = boss == null ? null : boss.getLevel();
        if (level == null && reward != null) level = reward.getLevel();
        if (level != null) raidTier = SvRaidTiers.getTierForLevel(id, raidTier, level);
    }

    @ModifyExpressionValue(method = "getBossEntity", at = @At(value = "FIELD", target = "Lcom/necro/raid/dens/common/data/raid/RaidBoss;raidFeature:Ljava/lang/String;"))
    private String raid_den_plus$denDecides(String feature) {
        if (raid_den_plus$usesOurDen()) return SvRaidDens.getFeature(feature);
        return feature;
    }

    @ModifyExpressionValue(method = "getBossEntity", at = @At(value = "INVOKE", target = "Lcom/necro/raid/dens/common/config/TierConfig;bossLevel()I"))
    private int raid_den_plus$adjustLevel(int level) {
        if (raid_den_plus$usesOurDen()) return SvRaidTiers.adjustBossLevel(((RaidBoss) (Object) this).getTier(), level);
        return level;
    }
}
