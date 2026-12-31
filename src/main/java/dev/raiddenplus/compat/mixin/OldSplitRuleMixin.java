package dev.raiddenplus.compat.mixin;

import com.mojang.serialization.DynamicLike;
import dev.raiddenplus.config.RaidRules;
import net.minecraft.world.level.GameRules;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRules.class)
public abstract class OldSplitRuleMixin {
    @Inject(method = "loadFromTag", at = @At("TAIL"))
    private void raid_den_plus$readOldSplitRule(DynamicLike<?> saved, CallbackInfo info) {
        RaidRules.readOldSplitRule((GameRules) (Object) this, saved);
    }
}
