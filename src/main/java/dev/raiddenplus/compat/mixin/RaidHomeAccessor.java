package dev.raiddenplus.compat.mixin;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * The home Raid Dens stores on a player (fields its own ServerPlayerMixin adds), read as stored: IRaidTeleporter's getters fall back
 * to the world spawn when none is set. Priority 1500 applies this after Raid Dens' mixin (default 1000), so the fields exist.
 */
@Mixin(value = ServerPlayer.class, priority = 1500)
public interface RaidHomeAccessor {
    @Accessor(value = "crd_homePos", remap = false)
    Vec3 raid_den_plus$getHomePos();

    @Accessor(value = "crd_homeLevel", remap = false)
    ResourceLocation raid_den_plus$getHomeLevel();
}
