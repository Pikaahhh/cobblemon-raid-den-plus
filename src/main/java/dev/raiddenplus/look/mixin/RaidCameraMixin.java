package dev.raiddenplus.look.mixin;

import dev.raiddenplus.compat.*;
import dev.raiddenplus.look.CutsceneHud;
import dev.raiddenplus.maxmove.MaxMovesClient;
import dev.raiddenplus.megafight.MegaDefeatClient;
import dev.raiddenplus.megafight.MegaEntranceClient;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Camera.class, priority = 900)
public abstract class RaidCameraMixin {
    @Shadow
    protected abstract void setPosition(Vec3 position);

    @Shadow
    protected abstract void setRotation(float yRot, float xRot);

    @Shadow
    @Final
    private Quaternionf rotation;
    @Shadow
    @Final
    private Vector3f up;
    @Shadow
    @Final
    private Vector3f left;

    @Inject(method = "setup", at = @At("HEAD"))
    private void raid_den_plus$freshFrame(BlockGetter level, Entity entity, boolean detached, boolean mirrored, float partialTick,
            CallbackInfo info) {
        CutsceneHud.cameraTaken = false;
        RaidClearView.startFrame();
    }

    @Inject(method = "setup", at = @At("TAIL"))
    private void raid_den_plus$raidShots(BlockGetter level, Entity entity, boolean detached, boolean mirrored, float partialTick,
            CallbackInfo info) {
        SvRaidIntroClient.View entranceView = MegaEntranceClient.getView();
        if (raid_den_plus$applyView(entranceView != null ? entranceView : MegaDefeatClient.getView(), 0)) return;
        SvRaidIntroClient.View introView = IntroCamera.getView(partialTick);
        if (raid_den_plus$applyView(introView, SvRaidIntroClient.getRoll())
                || raid_den_plus$applyView(SvRaidCheerShow.getView(partialTick), 0)) {
            return;
        }
        MaxMovesClient.View moveView = MaxMovesClient.updateView(partialTick);
        if (moveView != null) {
            setRotation(moveView.yaw(), moveView.pitch());
            setPosition(DenCameraClient.keepInsideDen(moveView.position()));
        } else if (!raid_den_plus$applyView(MaxSignalShow.getCameraView(partialTick), 0)) {
            raid_den_plus$applyView(RaidBattleCamera.getBattleView(partialTick), 0);
        }
    }

    @Unique
    private boolean raid_den_plus$applyView(SvRaidIntroClient.View view, float roll) {
        if (view == null) return false;
        CutsceneHud.cameraTaken = true;
        setRotation(view.yaw(), view.pitch());
        if (roll != 0) {
            rotation.rotateZ(roll);
            up.set(0, 1, 0).rotate(rotation);
            left.set(-1, 0, 0).rotate(rotation);
        }
        setPosition(DenCameraClient.keepInsideDen(view.position()));
        return true;
    }
}
