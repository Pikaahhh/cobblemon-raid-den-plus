package dev.raiddenplus.battle.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.raiddenplus.battle.RaidMusic;
import net.minecraft.client.Minecraft;
import net.minecraft.client.sounds.SoundManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Lets MusicCarryMixin keep a fight's music through a level change. */
@Mixin(Minecraft.class)
public class LevelChangeSoundMixin {
    @WrapOperation(method = "updateScreenAndTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sounds/SoundManager;stop()V"))
    private void raid_den_plus$levelChange(SoundManager sounds, Operation<Void> stop) {
        RaidMusic.levelChanging(true);
        try {
            stop.call(sounds);
        } finally {
            RaidMusic.levelChanging(false);
        }
    }
}
