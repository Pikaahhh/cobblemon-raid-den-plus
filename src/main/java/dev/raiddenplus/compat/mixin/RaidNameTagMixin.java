package dev.raiddenplus.compat.mixin;

import dev.raiddenplus.compat.SvRaidDensClient;
import net.minecraft.client.renderer.entity.EntityRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hides name tags in our raid dens, as in the games: the battle camera stands by the trainers, and another player's name could
 *  fill a quarter of the screen. EntityRenderer.renderNameTag covers living entities and players; PlayerRenderer's scoreboard line
 *  under a name, drawn before its super call, isn't covered. */
@Mixin(EntityRenderer.class)
public abstract class RaidNameTagMixin {
    @Inject(method = "renderNameTag", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$raidNoNames(Entity entity, Component name, PoseStack poses, MultiBufferSource buffers, int light, float partialTick, CallbackInfo info) {
        if (SvRaidDensClient.type() != null) info.cancel();
    }
}
