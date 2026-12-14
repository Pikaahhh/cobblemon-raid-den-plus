package dev.raiddenplus.compat.mixin;

import dev.raiddenplus.compat.MaxCryEcho;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Passes every sound that starts to compat.MaxCryEcho, which echoes Pokémon cries in a Max den. Hooked at play's return, when the
 *  sound has been resolved and its volume is known; sounds that didn't resolve are skipped. Client only. */
@Mixin(SoundEngine.class)
public abstract class MaxCryEchoMixin {
    @Inject(method = "play(Lnet/minecraft/client/resources/sounds/SoundInstance;)V", at = @At("RETURN"))
    private void raid_den_plus$cryEcho(SoundInstance sound, CallbackInfo info) {
        if (sound.getSound() != null) MaxCryEcho.started(sound);
    }
}
