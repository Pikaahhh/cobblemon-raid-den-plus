package dev.raiddenplus.look.mixin;

import dev.raiddenplus.battle.RaidMusic;
import dev.raiddenplus.look.LoopStream;
import net.minecraft.Util;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceProvider;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 * Plays raid themes that have loop points (RaidMusic.loop) through LoopStream, so the intro plays once and then only the loop. A
 * resumed theme opens where its clock is (RaidMusic.opening).
 */
@Mixin(SoundBufferLibrary.class)
public abstract class LoopStreamMixin {
    @Shadow
    @Final
    private ResourceProvider resourceManager;

    @Inject(method = "getStream", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$loop(ResourceLocation location, boolean looping, CallbackInfoReturnable<CompletableFuture<AudioStream>> cir) {
        if (!looping) return;
        LoopStream.Loop loop = RaidMusic.loop(location);
        if (loop == null) return;
        RaidMusic.Opening opening = RaidMusic.opening(location);
        cir.setReturnValue(CompletableFuture.supplyAsync(() -> {
            try {
                LoopStream stream = new LoopStream(resourceManager.open(location), loop);
                if (opening != null) stream.startAt(opening.frame(), opening.asked());
                return stream;
            } catch (IOException e) {
                throw new CompletionException(e);
            }
        }, Util.nonCriticalIoPool()));
    }
}
