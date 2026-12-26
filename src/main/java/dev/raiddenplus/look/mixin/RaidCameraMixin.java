package dev.raiddenplus.look.mixin;

import dev.raiddenplus.compat.DenCameraClient;
import dev.raiddenplus.compat.MaxSignalShow;
import dev.raiddenplus.compat.RaidClearView;
import dev.raiddenplus.compat.SvRaidCheerShow;
import dev.raiddenplus.compat.SvRaidIntroClient;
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
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The raids' scripted cameras, first match wins. */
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
        RaidClearView.frame();
    }

    @Inject(method = "setup", at = @At("TAIL"))
    private void raid_den_plus$raidShots(BlockGetter level, Entity entity, boolean detached, boolean mirrored, float partialTick,
            CallbackInfo info) {
        SvRaidIntroClient.View mega = MegaEntranceClient.view();
        if (mega == null) mega = MegaDefeatClient.view();
        if (mega != null) {
            CutsceneHud.cameraTaken = true;
            setRotation(mega.yaw(), mega.pitch());
            setPosition(DenCameraClient.inside(mega.position()));
            return;
        }
        SvRaidIntroClient.View raid = SvRaidIntroClient.view(partialTick);
        if (raid != null) {
            CutsceneHud.cameraTaken = true;
            setRotation(raid.yaw(), raid.pitch());
            float roll = SvRaidIntroClient.roll();
            if (roll != 0) {
                rotation.rotateZ(roll);
                up.set(0, 1, 0).rotate(rotation);
                left.set(-1, 0, 0).rotate(rotation);
            }
            setPosition(DenCameraClient.inside(raid.position()));
            return;
        }
        SvRaidIntroClient.View cheer = SvRaidCheerShow.view(partialTick);
        if (cheer != null) {
            CutsceneHud.cameraTaken = true;
            setRotation(cheer.yaw(), cheer.pitch());
            setPosition(DenCameraClient.inside(cheer.position()));
            return;
        }
        MaxMovesClient.View maxMove = MaxMovesClient.view(partialTick);
        if (maxMove != null) {
            setRotation(maxMove.yaw(), maxMove.pitch());
            setPosition(DenCameraClient.inside(maxMove.position()));
            return;
        }
        SvRaidIntroClient.View signal = MaxSignalShow.view(partialTick);
        if (signal != null) {
            CutsceneHud.cameraTaken = true;
            setRotation(signal.yaw(), signal.pitch());
            setPosition(DenCameraClient.inside(signal.position()));
            return;
        }
        SvRaidIntroClient.View raidBattle = SvRaidIntroClient.battleView(partialTick);
        if (raidBattle != null) {
            CutsceneHud.cameraTaken = true;
            setRotation(raidBattle.yaw(), raidBattle.pitch());
            setPosition(DenCameraClient.inside(raidBattle.position()));
            return;
        }
    }
}
