package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

// Some classes aren't public and this lets the mixins get to them
public final class MixinAccess {
    private MixinAccess() {}

    public static Vec3 getLightPos(Entity entity, Vec3 pos) {
        if (entity instanceof PokemonEntity && entity.level().isClientSide) return MegaBossLight.getLightPos(entity, pos);
        return pos;
    }

    public static Vec3 keepInArena(Entity entity, Vec3 movement) {
        return ArenaSolids.collide(entity, movement);
    }
}
