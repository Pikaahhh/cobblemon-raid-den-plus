package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.registry.custom.RaidRegistry;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;
import java.util.Set;

/** Raid Dens' boss tags, so another pack's boss in one brings its version for standard dens with it. */
@Mixin(value = RaidRegistry.class, remap = false)
public interface RaidRegistryTagsAccessor {
    @Accessor("raidTags")
    Map<ResourceLocation, Set<ResourceLocation>> raid_den_plus$getTags();
}
