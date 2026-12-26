package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Lets the mixins ask about an arena's walls. */
public final class MegaSolids {
    private MegaSolids() {
    }

    public static Vec3 lit(Entity e, Vec3 at) {
        return e instanceof PokemonEntity && e.level().isClientSide ? MegaBossLight.at(e, at) : at;
    }

    public static Vec3 held(Entity e, Vec3 move) {
        return ArenaSolids.held(e, move);
    }
}
