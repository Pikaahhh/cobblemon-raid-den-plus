package dev.raiddenplus.battle.mixin;

import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Sets a sound instance's volume. RaidMusic fades a theme in with it: Cobblemon's BattleMusicInstance is tickable, so the sound engine
 *  copies its volume to the channel every tick. */
@Mixin(AbstractSoundInstance.class)
public interface SoundVolumeAccessor {
    @Accessor("volume")
    void raid_den_plus$setVolume(float volume);
}
