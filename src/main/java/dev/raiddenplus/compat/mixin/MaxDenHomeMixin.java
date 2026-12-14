package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.client.block.RaidHomeRenderer;
import dev.raiddenplus.compat.SvRaidDensClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import software.bernie.geckolib.renderer.GeoBlockRenderer;

/** Skips Raid Dens' way-home crystal heap (RaidHomeRenderer, which keeps GeckoLib's render) in a Max den, where Sword's battlefield
 *  is bare. GeoBlockRenderer.render overrides BlockEntityRenderer's, so it is "method_3569" in production, where GeckoLib ships
 *  intermediary names; both names are listed. */
@Mixin(value = GeoBlockRenderer.class, remap = false)
public abstract class MaxDenHomeMixin {
    @Inject(method = {"render", "method_3569"}, at = @At("HEAD"), cancellable = true, remap = false)
    private void raid_den_plus$bareDen(CallbackInfo info) {
        if ((Object) this instanceof RaidHomeRenderer && SvRaidDensClient.max()) info.cancel();
    }
}
