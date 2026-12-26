package dev.raiddenplus.compat.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.necro.raid.dens.common.registry.custom.RaidRegistry;
import dev.raiddenplus.compat.StandardDens;
import dev.raiddenplus.megaden.MegaDens;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.BitSet;

/** Keeps the standard dens' bosses and ours apart in Raid Dens' random picks. */
@Mixin(value = RaidRegistry.class, remap = false)
public abstract class StandardPickMixin {
    @ModifyVariable(method = {
            "getRandomRaidBoss(Lnet/minecraft/util/RandomSource;Lnet/minecraft/world/level/Level;Ljava/util/BitSet;Ljava/lang/String;)Lnet/minecraft/resources/ResourceLocation;",
            "getRandomRaidBoss(Lnet/minecraft/class_5819;Lnet/minecraft/class_1937;Ljava/util/BitSet;Ljava/lang/String;)Lnet/minecraft/class_2960;"}, at = @At("HEAD"), argsOnly = true)
    private BitSet raid_den_plus$onePool(BitSet matches) {
        return MegaDens.filter(StandardDens.filter(matches));
    }

    @ModifyExpressionValue(method = {
            "getRandomRaidBoss(Lnet/minecraft/util/RandomSource;Lnet/minecraft/world/level/Level;Ljava/util/List;Ljava/util/List;Ljava/util/List;Ljava/lang/Boolean;)Lnet/minecraft/resources/ResourceLocation;",
            "getRandomRaidBoss(Lnet/minecraft/class_5819;Lnet/minecraft/class_1937;Ljava/util/List;Ljava/util/List;Ljava/util/List;Ljava/lang/Boolean;)Lnet/minecraft/class_2960;"}, at = @At(value = "INVOKE", target = "Ljava/util/Map;containsKey(Ljava/lang/Object;)Z"))
    private boolean raid_den_plus$ownWeights(boolean kept) {
        return kept && !StandardDens.picking() && !MegaDens.picking();
    }

    @ModifyVariable(method = {
            "getRandomRaidBoss(Lnet/minecraft/util/RandomSource;Lnet/minecraft/world/level/Level;Ljava/util/BitSet;Ljava/lang/String;)Lnet/minecraft/resources/ResourceLocation;",
            "getRandomRaidBoss(Lnet/minecraft/class_5819;Lnet/minecraft/class_1937;Ljava/util/BitSet;Ljava/lang/String;)Lnet/minecraft/class_2960;",
            "getWeights(Ljava/lang/String;)[F", "getIndices(Ljava/lang/String;)[I"}, at = @At("HEAD"), argsOnly = true)
    private String raid_den_plus$ownKey(String key) {
        return MegaDens.key(StandardDens.key(key));
    }
}
