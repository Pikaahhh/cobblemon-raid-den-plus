package dev.raiddenplus.solo.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.audio.Library;
import dev.raiddenplus.solo.BattleSoundsClient;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;

/** solo.BattleSoundsClient on the sound engine: a raid sound is marked as it starts (play), heard from the camera as from a few blocks
 *  away (its reach, getAttenuationDistance), at its own volume under Master alone (calculateVolume, at the start and each tick or
 *  slider change after), and given a channel when all are taken (the handle join). */
@Mixin(SoundEngine.class)
public abstract class BattleSoundEngineMixin {
    @Shadow @Final private ChannelAccess channelAccess;
    @Shadow @Final private Map<SoundInstance, ChannelAccess.ChannelHandle> instanceToChannel;

    @Shadow
    public abstract void stop(SoundInstance sound);

    @Inject(method = "play", at = @At("HEAD"))
    private void raid_den_plus$battleMark(SoundInstance sound, CallbackInfo info) {
        BattleSoundsClient.started(sound);
    }

    @ModifyExpressionValue(method = "play", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/resources/sounds/Sound;getAttenuationDistance()I"))
    private int raid_den_plus$battleReach(int reach, @Local(argsOnly = true) SoundInstance sound) {
        return BattleSoundsClient.ours(sound) ? BattleSoundsClient.reach(sound, reach) : reach;
    }

    @ModifyExpressionValue(method = "play", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/sounds/SoundEngine;calculateVolume(FLnet/minecraft/sounds/SoundSource;)F"))
    private float raid_den_plus$battleVolume(float volume, @Local(argsOnly = true) SoundInstance sound) {
        return BattleSoundsClient.ours(sound) ? BattleSoundsClient.volume(sound.getVolume()) : volume;
    }

    @Inject(method = "calculateVolume(Lnet/minecraft/client/resources/sounds/SoundInstance;)F", at = @At("RETURN"), cancellable = true)
    private void raid_den_plus$battleVolumeTick(SoundInstance sound, CallbackInfoReturnable<Float> info) {
        if (BattleSoundsClient.ours(sound)) info.setReturnValue(BattleSoundsClient.volume(sound.getVolume()));
    }

    @ModifyExpressionValue(method = "play", at = @At(value = "INVOKE", target = "Ljava/util/concurrent/CompletableFuture;join()Ljava/lang/Object;"))
    private Object raid_den_plus$battleChannel(Object handle, @Local(argsOnly = true) SoundInstance sound) {
        if (handle != null || !BattleSoundsClient.ours(sound) || sound.getSound() == null || sound.getSound().shouldStream()) return handle;
        SoundInstance spare = BattleSoundsClient.spare(instanceToChannel.keySet());
        if (spare == null) return null;
        stop(spare);
        channelAccess.scheduleTick();
        return channelAccess.createHandle(Library.Pool.STATIC).join();
    }
}
