package dev.raiddenplus.battle.mixin;

import com.cobblemon.mod.common.client.sound.instances.BattleMusicInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = BattleMusicInstance.class, remap = false)
public interface BattleMusicFadeAccessor {
    @Mutable
    @Accessor("fadeTime")
    void raid_den_plus$setFadeTime(double ticks);
}
