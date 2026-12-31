package dev.raiddenplus.look.mixin;

import com.mojang.blaze3d.audio.Channel;
import dev.raiddenplus.look.LoopStream;
import net.minecraft.client.sounds.AudioStream;
import org.lwjgl.openal.AL10;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// If the game freezes for longer than it had loaded, the music stops for good
@Mixin(Channel.class)
public abstract class LoopStreamChannelMixin {
    @Shadow
    @Final
    private int source;
    @Shadow
    private AudioStream stream;
    @Unique
    private volatile boolean raid_den_plus$stopAsked;

    @Shadow
    private void pumpBuffers(int count) { throw new AssertionError(); }

    @Inject(method = "stop", at = @At("HEAD"))
    private void raid_den_plus$stopAsked(CallbackInfo info) { raid_den_plus$stopAsked = true; }

    @Inject(method = "updateStream", at = @At("TAIL"))
    private void raid_den_plus$keepPlaying(CallbackInfo info) {
        if (raid_den_plus$stopAsked || !(stream instanceof LoopStream)) return;
        int queued = AL10.alGetSourcei(source, AL10.AL_BUFFERS_QUEUED);
        int state = AL10.alGetSourcei(source, AL10.AL_SOURCE_STATE);
        if (state == AL10.AL_STOPPED && queued > 0) {
            AL10.alSourcePlay(source);
            state = AL10.alGetSourcei(source, AL10.AL_SOURCE_STATE);
        }
        if (queued < 12 && (state == AL10.AL_PLAYING || state == AL10.AL_PAUSED)) pumpBuffers(1);
    }
}
