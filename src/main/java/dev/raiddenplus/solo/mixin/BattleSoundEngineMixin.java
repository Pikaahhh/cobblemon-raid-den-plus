package dev.raiddenplus.solo.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.audio.Library;
import dev.raiddenplus.solo.BattleSoundsClient;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;

@Mixin(SoundEngine.class)
public abstract class BattleSoundEngineMixin {
    @Shadow @Final private ChannelAccess channelAccess;
    @Shadow @Final private Map<SoundInstance, ChannelAccess.ChannelHandle> instanceToChannel;

    @Inject(method = "play", at = @At("HEAD"))
    private void raid_den_plus$battleMark(SoundInstance sound, CallbackInfo info) {
        BattleSoundsClient.onSoundStarted(sound);
    }

    @ModifyExpressionValue(method = "play", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/resources/sounds/Sound;getAttenuationDistance()I"))
    private int raid_den_plus$battleReach(int range, @Local(argsOnly = true) SoundInstance sound) {
        if (BattleSoundsClient.isBattleSound(sound)) return BattleSoundsClient.extendRange(sound, range);
        return range;
    }

    @ModifyExpressionValue(method = "play", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sounds/SoundEngine;calculateVolume(FLnet/minecraft/sounds/SoundSource;)F"))
    private float raid_den_plus$battleVolume(float volume, @Local(argsOnly = true) SoundInstance sound) {
        if (BattleSoundsClient.isBattleSound(sound)) return BattleSoundsClient.clampVolume(sound.getVolume());
        return volume;
    }

    @Inject(method = "calculateVolume(Lnet/minecraft/client/resources/sounds/SoundInstance;)F", at = @At("RETURN"), cancellable = true)
    private void raid_den_plus$battleVolumeTick(SoundInstance sound, CallbackInfoReturnable<Float> info) {
        if (BattleSoundsClient.isBattleSound(sound)) info.setReturnValue(BattleSoundsClient.clampVolume(sound.getVolume()));
    }

    @ModifyExpressionValue(method = "play", at = @At(value = "INVOKE", target = "Ljava/util/concurrent/CompletableFuture;join()Ljava/lang/Object;"))
    private Object raid_den_plus$battleChannel(Object handle, @Local(argsOnly = true) SoundInstance sound) {
        if (handle != null || !BattleSoundsClient.isBattleSound(sound) || sound.getSound() == null || sound.getSound().shouldStream()) {
            return handle;
        }
        SoundInstance leastImportant = BattleSoundsClient.findLeastImportant(instanceToChannel.keySet());
        if (leastImportant == null) return null;
        // Every channel is taken so stop one that matters less
        ((SoundEngine) (Object) this).stop(leastImportant);
        channelAccess.scheduleTick();
        return channelAccess.createHandle(Library.Pool.STATIC).join();
    }
}
