package dev.raiddenplus.megafight.mixin;

import dev.raiddenplus.megafight.MegaFightCamera;
import net.minecraft.client.Camera;
import net.minecraft.util.Mth;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow protected abstract void setPosition(Vec3 position);
    @Shadow protected abstract void setRotation(float yaw, float pitch);
    @Shadow private BlockGetter level;

    @ModifyArg(method = "setup", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;getMaxZoom(F)F"), require = 0)
    private float raid_den_plus$megaFightCamera(float distance) {
        if (!MegaFightCamera.isActive()) return distance;

        Camera self = (Camera) (Object) this;
        Vector3f left = self.getLeftVector();
        float aim = MegaFightCamera.getLockAmount();
        float shoulder = Mth.lerp(aim, MegaFightCamera.SHOULDER, MegaFightCamera.LOCKED_SHOULDER);
        float raise = Mth.lerp(aim, MegaFightCamera.HEIGHT, MegaFightCamera.LOCKED_HEIGHT);
        Vec3 pivot = MegaFightCamera.getSmoothEye(self.getPosition()).add(-left.x() * shoulder, raise, -left.z() * shoulder);
        Vec3 shake = MegaFightCamera.getShake();
        float cameraDistance = distance * Mth.lerp(aim, MegaFightCamera.ZOOM, MegaFightCamera.LOCKED_ZOOM);
        Vec3 lookDirection = Vec3.directionFromRotation(self.getXRot(), self.getYRot());
        Vec3 usualPos = pivot.subtract(lookDirection.scale(cameraDistance));
        float raiseProgress = MegaFightCamera.getLookOverAmount(usualPos,
                usualPos.add(0, MegaFightCamera.LOOK_OVER_UP, 0).subtract(lookDirection.scale(MegaFightCamera.LOOK_OVER_BACK)));
        setPosition(pivot.add(shake));
        if (raiseProgress <= 0) return MegaFightCamera.getClearDistance(pivot, lookDirection, cameraDistance);
        Vec3 raisedPivot = pivot.add(0, MegaFightCamera.LOOK_OVER_UP * raiseProgress, 0);
        HitResult ceilingHit = level.clip(new ClipContext(pivot, raisedPivot.add(0, 0.3, 0), ClipContext.Block.VISUAL,
                ClipContext.Fluid.NONE, self.getEntity()));
        if (ceilingHit.getType() != HitResult.Type.MISS) {
            raisedPivot = new Vec3(pivot.x, Math.max(pivot.y, ceilingHit.getLocation().y - 0.3), pivot.z);
        }
        cameraDistance += MegaFightCamera.LOOK_OVER_BACK * raiseProgress;
        setRotation(self.getYRot(), self.getXRot() + MegaFightCamera.getExtraPitch(usualPos,
                raisedPivot.subtract(lookDirection.scale(cameraDistance))));
        setPosition(raisedPivot.add(shake));
        return MegaFightCamera.getClearDistance(raisedPivot, Vec3.directionFromRotation(self.getXRot(), self.getYRot()), cameraDistance);
    }
}
