package dev.raiddenplus.compat.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.necro.raid.dens.common.data.raid.*;
import com.necro.raid.dens.common.registry.custom.RaidRegistry;
import dev.raiddenplus.compat.StandardDens;
import dev.raiddenplus.compat.SvRaidTiers;
import dev.raiddenplus.megaden.MegaDens;
import dev.raiddenplus.megaden.UnsetMegas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.BitSet;
import java.util.List;

@Mixin(value = RaidRegistry.class, remap = false)
public abstract class RaidRegistryMixin {
    // The LIVE ones are the same methods with the names they have outside of dev
    private static final String PICK_BOSS = "getRandomRaidBoss(Lnet/minecraft/util/RandomSource;Lnet/minecraft/world/level/Level;Ljava/util/List;Ljava/util/List;Ljava/util/List;Ljava/lang/Boolean;)Lnet/minecraft/resources/ResourceLocation;";
    private static final String PICK_BOSS_LIVE = "getRandomRaidBoss(Lnet/minecraft/class_5819;Lnet/minecraft/class_1937;Ljava/util/List;Ljava/util/List;Ljava/util/List;Ljava/lang/Boolean;)Lnet/minecraft/class_2960;";
    private static final String PICK_FROM_MATCHES = "getRandomRaidBoss(Lnet/minecraft/util/RandomSource;Lnet/minecraft/world/level/Level;Ljava/util/BitSet;Ljava/lang/String;)Lnet/minecraft/resources/ResourceLocation;";
    private static final String PICK_FROM_MATCHES_LIVE = "getRandomRaidBoss(Lnet/minecraft/class_5819;Lnet/minecraft/class_1937;Ljava/util/BitSet;Ljava/lang/String;)Lnet/minecraft/class_2960;";

    @ModifyVariable(method = {PICK_FROM_MATCHES, PICK_FROM_MATCHES_LIVE}, at = @At("HEAD"), argsOnly = true)
    private BitSet raid_den_plus$filterBosses(BitSet matches) {
        return MegaDens.filterBosses(StandardDens.filterBosses(matches));
    }

    @ModifyExpressionValue(method = {PICK_BOSS, PICK_BOSS_LIVE}, at = @At(value = "INVOKE", target = "Ljava/util/Map;containsKey(Ljava/lang/Object;)Z"))
    private boolean raid_den_plus$ownWeights(boolean kept) {
        return kept && !StandardDens.isPickingStandard() && !MegaDens.isPicking();
    }

    @ModifyVariable(method = {PICK_FROM_MATCHES, PICK_FROM_MATCHES_LIVE, "getWeights(Ljava/lang/String;)[F", "getIndices(Ljava/lang/String;)[I"}, at = @At("HEAD"), argsOnly = true)
    private String raid_den_plus$ownKey(String key) {
        return MegaDens.getOddsKey(StandardDens.getCacheKey(key));
    }

    @ModifyVariable(method = {PICK_BOSS, PICK_BOSS_LIVE}, at = @At("HEAD"), argsOnly = true, ordinal = 1)
    private List<RaidType> raid_den_plus$anyType(List<RaidType> types) {
        return SvRaidTiers.ignoreCrystalType(types);
    }

    @ModifyVariable(method = {PICK_BOSS, PICK_BOSS_LIVE}, at = @At("HEAD"), argsOnly = true)
    private Boolean raid_den_plus$noAdventure(Boolean adventure) {
        return SvRaidTiers.withoutAdventures(adventure);
    }

    @Inject(method = {PICK_BOSS, PICK_BOSS_LIVE}, at = @At("RETURN"), cancellable = true)
    private void raid_den_plus$fitTier(RandomSource random, Level level, List<RaidTier> tiers, List<RaidType> types, List<String> features,
            Boolean adventure, CallbackInfoReturnable<ResourceLocation> info) {
        ResourceLocation fittingBoss = SvRaidTiers.findSuitedBoss(info.getReturnValue(), random, level, tiers, types, features, adventure);
        if (fittingBoss != info.getReturnValue()) info.setReturnValue(fittingBoss);
    }

    @Inject(method = "register", at = @At("HEAD"))
    private void raid_den_plus$onBossRegistered(RaidBoss boss, CallbackInfo info) {
        SvRaidTiers.onBossIndexed(boss);
        MegaDens.onBossRead(boss);
    }

    @Inject(method = "clear", at = @At("HEAD"))
    private void raid_den_plus$clearBosses(CallbackInfo info) {
        SvRaidTiers.clear();
        StandardDens.clearHeldBosses();
    }

    @Inject(method = "registerAll", at = @At("HEAD"))
    private void raid_den_plus$registerUnsetMegas(CallbackInfo info) {
        UnsetMegas.registerBosses((RaidRegistry) (Object) this);
    }

    @Inject(method = "registerAll", at = @At("TAIL"))
    private void raid_den_plus$onBossesRegistered(CallbackInfo info) {
        StandardDens.findStandardBosses();
        MegaDens.onBossesRegistered();
    }
}
