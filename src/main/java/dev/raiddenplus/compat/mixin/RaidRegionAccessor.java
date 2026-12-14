package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.data.dimension.RaidRegion;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The den template a raid region places (SvRaidDenClear). */
@Mixin(value = RaidRegion.class, remap = false)
public interface RaidRegionAccessor {
    @Accessor("structure")
    ResourceLocation raid_den_plus$getStructure();
}
