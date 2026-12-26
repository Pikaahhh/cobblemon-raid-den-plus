package dev.raiddenplus.compat.mixin;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Reads the home Raid Dens stores on a player. */
@Mixin(value = ServerPlayer.class, priority = 1500)
public interface RaidHomeAccessor {
    @Accessor(value = "crd_homePos", remap = false)
    Vec3 raid_den_plus$getHomePos();

    @Accessor(value = "crd_homeLevel", remap = false)
    ResourceLocation raid_den_plus$getHomeLevel();
}
