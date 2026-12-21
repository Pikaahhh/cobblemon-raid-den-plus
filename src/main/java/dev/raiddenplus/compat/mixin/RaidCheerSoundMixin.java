package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.necro.raid.dens.common.raids.RaidInstance;
import dev.raiddenplus.compat.SvRaidCheer;
import net.minecraft.sounds.SoundEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Mutes the herb sound Raid Dens plays straight away on a Heal cheer (RaidInstance.cheer) while one of our menu cheers is running.
 * Those play their own sound in time with the cheer's animation (SvRaidCheerShow).
 */
@Mixin(value = RaidInstance.class, remap = false)
public abstract class RaidCheerSoundMixin {
    @WrapOperation(method = "cheer", at = @At(value = "INVOKE",
            target = "Lcom/cobblemon/mod/common/entity/pokemon/PokemonEntity;playSound(Lnet/minecraft/sounds/SoundEvent;FF)V", remap = true))
    // Entity.playSound is a Minecraft method, so the target itself is remapped
    private void raid_den_plus$noHerb(PokemonEntity entity, SoundEvent sound, float volume, float pitch, Operation<Void> original) {
        if (!SvRaidCheer.running()) original.call(entity, sound, volume, pitch);
    }
}
