package dev.raiddenplus.solo.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.raiddenplus.solo.BattleSoundsClient;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.sounds.SoundSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

// Minecraft plays far away sounds late and the camera can be a long way from the battle
@Mixin(ClientLevel.class)
public abstract class BattleSoundLevelMixin {
    @ModifyVariable(method = "playSound(DDDLnet/minecraft/sounds/SoundEvent;Lnet/minecraft/sounds/SoundSource;FFZJ)V", at = @At("HEAD"), argsOnly = true)
    private boolean raid_den_plus$battleNow(boolean distanceDelay, @Local(argsOnly = true, ordinal = 0) double x,
            @Local(argsOnly = true, ordinal = 1) double y, @Local(argsOnly = true, ordinal = 2) double z,
            @Local(argsOnly = true) SoundSource source) {
        return distanceDelay && !BattleSoundsClient.isInBattleZone(x, y, z, source);
    }
}
