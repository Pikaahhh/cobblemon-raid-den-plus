package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.blocks.entity.RaidCrystalBlockEntity;
import dev.raiddenplus.compat.StandardDens;
import dev.raiddenplus.compat.SvRaidTypes;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Rolls a random Tera type for a crystal when it is given a boss. */
@Mixin(value = RaidCrystalBlockEntity.class, remap = false)
public abstract class RaidCrystalTypeMixin {
    @Inject(method = "setRaidBoss", at = @At("TAIL"))
    private void raid_den_plus$rollType(ResourceLocation boss, long gameTime, CallbackInfo info) {
        SvRaidTypes.rolled((RaidCrystalBlockEntity) (Object) this);
        StandardDens.bossSet((RaidCrystalBlockEntity) (Object) this);
    }
}
