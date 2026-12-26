package dev.raiddenplus.megafight.mixin;

import dev.raiddenplus.megafight.MegaFightCamera;
import net.minecraft.client.Camera;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** The Mega fight's third-person camera. */
@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow
    protected abstract void setPosition(Vec3 position);

    @Shadow
    public abstract Vec3 getPosition();

    @Shadow
    public abstract Vector3f getLeftVector();

    @Shadow
    public abstract float getXRot();

    @Shadow
    public abstract float getYRot();

    @Shadow
    protected abstract void setRotation(float yaw, float pitch);

    @Shadow
    private BlockGetter level;

    @Shadow
    private Entity entity;

    @ModifyArg(method = "setup", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;getMaxZoom(F)F"), require = 0)
    private float raid_den_plus$megaFightCamera(float distance) {
        if (!MegaFightCamera.on()) return distance;
        Vector3f left = getLeftVector();
        float aim = MegaFightCamera.aim();
        float shoulder = Mth.lerp(aim, MegaFightCamera.SHOULDER, MegaFightCamera.AIM_SHOULDER);
        float raise = Mth.lerp(aim, MegaFightCamera.RAISE, MegaFightCamera.AIM_RAISE);
        Vec3 from = MegaFightCamera.follow(getPosition()).add(-left.x() * shoulder, raise, -left.z() * shoulder);
        Vec3 shake = MegaFightCamera.shake();
        float back = distance * Mth.lerp(aim, MegaFightCamera.ZOOM, MegaFightCamera.AIM_ZOOM);
        Vec3 look = Vec3.directionFromRotation(getXRot(), getYRot());
        Vec3 usual = from.subtract(look.scale(back));
        float clear = MegaFightCamera.clear(usual,
                usual.add(0, MegaFightCamera.CLEAR_UP, 0).subtract(look.scale(MegaFightCamera.CLEAR_BACK)));
        setPosition(from.add(shake));
        if (clear <= 0) return MegaFightCamera.pull(from, look, back);
        Vec3 over = from.add(0, MegaFightCamera.CLEAR_UP * clear, 0);
        HitResult roof = level.clip(new ClipContext(from, over.add(0, 0.3, 0), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, entity));
        if (roof.getType() != HitResult.Type.MISS) over = new Vec3(from.x, Math.max(from.y, roof.getLocation().y - 0.3), from.z);
        back += MegaFightCamera.CLEAR_BACK * clear;
        setRotation(getYRot(), getXRot() + MegaFightCamera.tilt(usual, over.subtract(look.scale(back))));
        setPosition(over.add(shake));
        return MegaFightCamera.pull(over, Vec3.directionFromRotation(getXRot(), getYRot()), back);
    }
}
