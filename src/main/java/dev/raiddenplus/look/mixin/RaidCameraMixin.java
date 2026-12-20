package dev.raiddenplus.look.mixin;

import dev.raiddenplus.compat.MaxSignalShow;
import dev.raiddenplus.compat.SvRaidCheerShow;
import dev.raiddenplus.compat.RaidClearView;
import dev.raiddenplus.compat.SvRaidIntroClient;
import dev.raiddenplus.look.CutsceneHud;
import dev.raiddenplus.maxmove.MaxMovesClient;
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

/**
 * The raids' scripted cameras, first match wins: a raid's intro (SvRaidIntroClient.view, with a roll on the last view of a Max raid's
 * opening as in Sword), this player's raid cheer (SvRaidCheerShow), a Max Move's shots (MaxMovesClient), a Max raid's Dynamax chance
 * (MaxSignalShow) and the raid battle camera over the trainer's shoulder (SvRaidIntroClient.battleView). All but the Max Move mark the
 * frame's camera as taken (CutsceneHud.cameraTaken, cleared at the start of each setup), which stops the player looking around.
 * Priority 900 runs it before compat.svwin.RaidFxCameraMixin (950, the win scenes), which takes over when it has a shot.
 */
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

    /** A new frame: no scripted camera until one takes it (CutsceneHud.locksLook). */
    @Inject(method = "setup", at = @At("HEAD"))
    private void raid_den_plus$freshFrame(BlockGetter level, Entity entity, boolean detached, boolean mirrored, float partialTick, CallbackInfo info) {
        CutsceneHud.cameraTaken = false;
        RaidClearView.frame();
    }

    @Inject(method = "setup", at = @At("TAIL"))
    private void raid_den_plus$raidShots(BlockGetter level, Entity entity, boolean detached, boolean mirrored, float partialTick, CallbackInfo info) {
        SvRaidIntroClient.View raid = SvRaidIntroClient.view(partialTick);
        if (raid != null) {
            CutsceneHud.cameraTaken = true;
            setRotation(raid.yaw(), raid.pitch());
            float roll = SvRaidIntroClient.roll();
            if (roll != 0) {
                // Sword leans the last view of a Max raid's opening
                rotation.rotateZ(roll);
                up.set(0, 1, 0).rotate(rotation);
                left.set(-1, 0, 0).rotate(rotation);
            }
            setPosition(raid.position());
            return;
        }
        SvRaidIntroClient.View cheer = SvRaidCheerShow.view(partialTick);
        if (cheer != null) {
            CutsceneHud.cameraTaken = true;
            setRotation(cheer.yaw(), cheer.pitch());
            setPosition(cheer.position());
            return;
        }
        MaxMovesClient.View maxMove = MaxMovesClient.view(partialTick);
        if (maxMove != null) {
            setRotation(maxMove.yaw(), maxMove.pitch());
            setPosition(maxMove.position());
            return;
        }
        SvRaidIntroClient.View signal = MaxSignalShow.view(partialTick);
        if (signal != null) {
            CutsceneHud.cameraTaken = true;
            setRotation(signal.yaw(), signal.pitch());
            setPosition(signal.position());
            return;
        }
        SvRaidIntroClient.View raidBattle = SvRaidIntroClient.battleView(partialTick);
        if (raidBattle != null) {
            CutsceneHud.cameraTaken = true;
            setRotation(raidBattle.yaw(), raidBattle.pitch());
            setPosition(raidBattle.position());
            return;
        }
    }
}
