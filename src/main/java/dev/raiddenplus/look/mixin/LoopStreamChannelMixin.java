package dev.raiddenplus.look.mixin;

import com.mojang.blaze3d.audio.Channel;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.look.LoopStream;
import dev.raiddenplus.look.MusicStall;
import net.minecraft.client.sounds.AudioStream;
import org.lwjgl.openal.AL10;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Keeps a LoopStream's channel going through a client stall (MusicStall). Runs on the sound thread after each stream update, before
 * the game releases stopped channels.
 */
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
    private void pumpBuffers(int count) {
        throw new AssertionError();
    }

    @Inject(method = "stop", at = @At("HEAD"))
    private void raid_den_plus$stopAsked(CallbackInfo info) {
        raid_den_plus$stopAsked = true;
    }

    @Inject(method = "updateStream", at = @At("TAIL"))
    private void raid_den_plus$keepPlaying(CallbackInfo info) {
        if (!(stream instanceof LoopStream)) return;
        int queued = AL10.alGetSourcei(source, AL10.AL_BUFFERS_QUEUED);
        int state = AL10.alGetSourcei(source, AL10.AL_SOURCE_STATE);
        if (MusicStall.reprime(state, queued, raid_den_plus$stopAsked)) {
            AL10.alSourcePlay(source);
            state = AL10.alGetSourcei(source, AL10.AL_SOURCE_STATE);
            RaidDenPlus.LOGGER.debug("A raid theme ran dry in a long client stall, playing on with {} buffers", queued);
        }
        int more = MusicStall.topUp(state, queued, raid_den_plus$stopAsked);
        if (more > 0) pumpBuffers(more);
    }
}
