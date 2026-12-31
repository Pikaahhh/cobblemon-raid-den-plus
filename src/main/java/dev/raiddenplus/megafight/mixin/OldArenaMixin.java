package dev.raiddenplus.megafight.mixin;

import com.mojang.serialization.Dynamic;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

// Without this worlds from when the arena was its own dimension won't load
@Mixin(LevelStorageSource.class)
public abstract class OldArenaMixin {
    @ModifyVariable(method = "getLevelDataAndDimensions", at = @At("HEAD"), argsOnly = true)
    private static Dynamic<?> raid_den_plus$noOldArena(Dynamic<?> world) {
        return world.update("WorldGenSettings", settings ->
                settings.update("dimensions", dimensions -> dimensions.remove("raid_den_plus:mega_arena")));
    }
}
