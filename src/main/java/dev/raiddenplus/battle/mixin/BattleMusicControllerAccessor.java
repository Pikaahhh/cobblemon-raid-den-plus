package dev.raiddenplus.battle.mixin;

import com.cobblemon.mod.common.client.sound.BattleMusicController;
import com.cobblemon.mod.common.client.sound.instances.BattleMusicInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Makes a piece Cobblemon's battle music without pausing the one before it. */
@Mixin(value = BattleMusicController.class, remap = false)
public interface BattleMusicControllerAccessor {
    @Accessor("music")
    static void raid_den_plus$setMusic(BattleMusicInstance music) {
        throw new AssertionError();
    }
}
