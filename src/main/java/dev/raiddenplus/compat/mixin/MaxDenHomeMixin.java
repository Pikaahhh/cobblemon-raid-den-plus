package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.client.block.RaidHomeRenderer;
import dev.raiddenplus.compat.SvRaidDensClient;
import dev.raiddenplus.megafight.MegaArena;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import software.bernie.geckolib.renderer.GeoBlockRenderer;

@Mixin(value = GeoBlockRenderer.class, remap = false)
public abstract class MaxDenHomeMixin {
    @Inject(method = {"render", "method_3569"}, at = @At("HEAD"), cancellable = true, remap = false)
    private void raid_den_plus$bareDen(CallbackInfo info) {
        if ((Object) this instanceof RaidHomeRenderer && (SvRaidDensClient.isMax() || MegaArena.isInArena(Minecraft.getInstance().level))) {
            info.cancel();
        }
    }
}
