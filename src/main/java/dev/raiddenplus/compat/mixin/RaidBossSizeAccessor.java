package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.necro.raid.dens.common.data.raid.RaidBoss;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(value = RaidBoss.class, remap = false)
public interface RaidBossSizeAccessor {
    @Accessor("scale") Float raid_den_plus$getScale();
    @Invoker("calculateScale") float raid_den_plus$calculateScale(PokemonEntity boss);
}
