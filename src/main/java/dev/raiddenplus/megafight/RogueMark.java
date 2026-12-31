package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.api.mark.Mark;
import com.cobblemon.mod.common.api.mark.Marks;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.world.entity.Entity;

public final class RogueMark {
    private RogueMark() {}

    public static void give(Pokemon pokemon) {
        Mark mark = Marks.getByIdentifier(RaidDenPlus.id("mark_rogue"));
        if (mark == null) {
            RaidDenPlus.LOGGER.warn("There's no Rogue Mark to give: a datapack may have taken it out");
            return;
        }
        pokemon.exchangeMark(mark, true);
        pokemon.setActiveMark(mark);
    }

    static boolean shouldGlow(Entity entity) {
        return entity instanceof PokemonEntity pokemon && pokemon.getAspects().contains("rogue_glow");
    }
}
