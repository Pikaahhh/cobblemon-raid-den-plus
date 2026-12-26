package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.data.raid.RaidBucket;
import dev.raiddenplus.compat.StandardDens;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Set;

/** Makes Raid Dens' boss buckets work with the standard dens' copies of their bosses. */
@Mixin(value = RaidBucket.class, remap = false)
public abstract class StandardBucketMixin {
    @Shadow
    private Set<ResourceLocation> includeBosses;
    @Shadow
    private Set<ResourceLocation> excludeBosses;

    @Inject(method = "resolveRaidBosses", at = @At("TAIL"))
    private void raid_den_plus$bothKinds(CallbackInfo info) {
        includeBosses = StandardDens.withTwins(includeBosses);
        excludeBosses = StandardDens.withTwins(excludeBosses);
    }
}
