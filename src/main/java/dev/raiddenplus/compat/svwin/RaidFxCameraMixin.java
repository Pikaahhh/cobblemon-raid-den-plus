package dev.raiddenplus.compat.svwin;

import dev.raiddenplus.compat.SvRaidFxClient;
import dev.raiddenplus.look.CutsceneHud;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The camera for the raid's event and ending scenes (SvRaidFxClient.view), only while one plays. Priority 950 puts it after
 * RaidCameraMixin (900) on the same TAIL, so a scene wins over the raid's battle camera, and before default-priority camera
 * mixins from other mods.
 */
@Mixin(value = Camera.class, priority = 950)
public abstract class RaidFxCameraMixin {
    @Shadow
    protected abstract void setPosition(Vec3 position);

    @Shadow
    protected abstract void setRotation(float yRot, float xRot);

    @Inject(method = "setup", at = @At("TAIL"))
    private void raid_den_plus$raidFx(BlockGetter level, Entity entity, boolean detached, boolean mirrored, float partialTick, CallbackInfo info) {
        SvRaidFxClient.View view = SvRaidFxClient.view(partialTick);
        if (view == null) return;
        CutsceneHud.cameraTaken = true;
        setRotation(view.yaw(), view.pitch());
        setPosition(view.position());
    }
}
