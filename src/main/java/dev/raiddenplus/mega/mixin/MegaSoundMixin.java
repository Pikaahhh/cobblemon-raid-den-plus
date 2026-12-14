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

/** Mega Showdown's sounds at a raid Pokémon (Mega Evolution, Terastallisation, Dynamax and the rest of its effects) go out through
 *  solo.BattleSounds: to everyone in that raid wherever they stand, and to those within range who are sent that Pokémon. Mega
 *  Showdown plays them itself everywhere else. */
@Mixin(value = SoundCodec.class, remap = false)
public abstract class MegaSoundMixin {
    @Shadow
    public abstract String id();

    @Shadow
    public abstract float vol();

    @Shadow
    public abstract float pitch();

    @Inject(method = "play", at = @At("HEAD"), cancellable = true, remap = false)
    private void raid_den_plus$raidSound(PokemonEntity pokemon, CallbackInfo info) {
        ResourceLocation at = ResourceLocation.tryParse(id());
        SoundEvent sound = at == null ? null : BuiltInRegistries.SOUND_EVENT.get(at);
        if (sound != null && BattleSounds.at(pokemon, sound, SoundSource.PLAYERS, vol(), pitch())) info.cancel();
    }
}
