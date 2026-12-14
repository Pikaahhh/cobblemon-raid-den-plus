package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.blocks.entity.RaidCrystalBlockEntity;
import com.necro.raid.dens.common.blocks.model.RaidCrystalBlockModel;
import dev.raiddenplus.compat.SvRaidHudClient;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A crystal this player has beaten gets Raid Dens' own inactive texture (SvRaidHudClient.grey). getTextureResource is overloaded
 * by GeckoLib's bridge method and the mixin isn't remapped, so both the dev and the production (class_2960) descriptor are listed.
 */
@Mixin(value = RaidCrystalBlockModel.class, remap = false)
public abstract class RaidCrystalGreyTextureMixin {
    @Inject(method = {"getTextureResource(Lcom/necro/raid/dens/common/blocks/entity/RaidCrystalBlockEntity;)Lnet/minecraft/resources/ResourceLocation;",
            "getTextureResource(Lcom/necro/raid/dens/common/blocks/entity/RaidCrystalBlockEntity;)Lnet/minecraft/class_2960;"},
            at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$svGreyTexture(RaidCrystalBlockEntity crystal, CallbackInfoReturnable<ResourceLocation> cir) {
        if (SvRaidHudClient.grey(crystal)) cir.setReturnValue(SvRaidHudClient.INACTIVE_CRYSTAL);
    }
}
