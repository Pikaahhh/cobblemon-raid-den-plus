package dev.raiddenplus.compat.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.raiddenplus.compat.SvRaidDensClient;
import dev.raiddenplus.megafight.MegaDuelClient;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hides name tags in our raid dens, as in the games. */
@Mixin(EntityRenderer.class)
public abstract class RaidNameTagMixin {
    @Inject(method = "renderNameTag", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$raidNoNames(Entity entity, Component name, PoseStack poses, MultiBufferSource buffers, int light,
            float partialTick, CallbackInfo info) {
        if (SvRaidDensClient.type() != null || MegaDuelClient.on()) info.cancel();
    }
}
