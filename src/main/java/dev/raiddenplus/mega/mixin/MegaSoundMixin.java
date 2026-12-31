package dev.raiddenplus.mega.mixin;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.github.yajatkaul.mega_showdown.api.codec.particles.SoundCodec;
import dev.raiddenplus.solo.BattleSounds;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = SoundCodec.class, remap = false)
public abstract class MegaSoundMixin {
    @Shadow public abstract String id();
    @Shadow public abstract float vol();
    @Shadow public abstract float pitch();

    @Inject(method = "play", at = @At("HEAD"), cancellable = true, remap = false)
    private void raid_den_plus$raidSound(PokemonEntity pokemon, CallbackInfo info) {
        ResourceLocation soundId = ResourceLocation.tryParse(id());
        SoundEvent sound = soundId == null ? null : BuiltInRegistries.SOUND_EVENT.get(soundId);
        if (sound != null && BattleSounds.playAt(pokemon, sound, SoundSource.PLAYERS, vol(), pitch())) info.cancel();
    }
}
