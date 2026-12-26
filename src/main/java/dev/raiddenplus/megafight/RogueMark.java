package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.api.mark.Mark;
import com.cobblemon.mod.common.api.mark.Marks;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;

/** The Mark of a Pokémon caught at the end of a Mega raid. */
public final class RogueMark {
    private static final ResourceLocation ID = RaidDenPlus.id("mark_rogue");
    private static final String GLOW = "rogue_glow";

    private RogueMark() {
    }

    public static void give(Pokemon pokemon) {
        Mark mark = Marks.getByIdentifier(ID);
        if (mark == null) {
            RaidDenPlus.LOGGER.warn("There's no Rogue Mark to give: a datapack may have taken it out");
            return;
        }
        pokemon.exchangeMark(mark, true);
        pokemon.setActiveMark(mark);
    }

    static boolean glows(Entity entity) {
        return entity instanceof PokemonEntity pokemon && pokemon.getAspects().contains(GLOW);
    }
}
