package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.api.moves.BenchedMoves;
import com.cobblemon.mod.common.api.moves.Move;
import com.cobblemon.mod.common.api.pokemon.feature.StringSpeciesFeature;
import com.cobblemon.mod.common.pokemon.Pokemon;
import java.util.List;
import net.minecraft.nbt.CompoundTag;

// The old form stays in its data in case the server stops halfway through
final class Forms {
    static final String ORIGINAL_FORM_KEY = "raid_den_plus_megafight_form";

    private Forms() {}

    static boolean changeForm(Combatant combatant, String form) {
        String[] feature = form.split("=");
        CompoundTag data = combatant.pokemon.getPersistentData();
        if (combatant.isBoss() || !(combatant.pokemon.getFeature(feature[0]) instanceof StringSpeciesFeature current)
                || current.getValue().equals(feature[1])) {
            return false;
        }
        if (!data.contains(ORIGINAL_FORM_KEY)) data.putString(ORIGINAL_FORM_KEY, feature[0] + "=" + current.getValue());
        applyForm(combatant.pokemon, form);
        scaleHp(combatant);
        combatant.entity.cry();
        return true;
    }

    static void revert(Combatant combatant) {
        revertPokemon(combatant.pokemon);
        scaleHp(combatant);
    }

    private static void scaleHp(Combatant combatant) {
        combatant.hp = combatant.hp / combatant.maxHp * combatant.pokemon.getMaxHealth();
        combatant.maxHp = combatant.pokemon.getMaxHealth();
    }

    static void revertPokemon(Pokemon pokemon) {
        String before = pokemon.getPersistentData().getString(ORIGINAL_FORM_KEY);
        if (before.isEmpty()) return;
        pokemon.getPersistentData().remove(ORIGINAL_FORM_KEY);
        applyForm(pokemon, before);
    }

    // Cobblemon changes its moves with the form but it should still come home with its own
    private static void applyForm(Pokemon pokemon, String form) {
        List<Move> moves = pokemon.getMoveSet().getMovesWithNulls();
        BenchedMoves benched = new BenchedMoves();
        benched.copyFrom(pokemon.getBenchedMoves());
        String[] feature = form.split("=");
        new StringSpeciesFeature(feature[0], feature[1]).apply(pokemon);
        for (int i = 0; i < moves.size(); i++) {
            if (pokemon.getMoveSet().get(i) != moves.get(i)) pokemon.getMoveSet().setMove(i, moves.get(i));
        }
        pokemon.getBenchedMoves().copyFrom(benched);
        pokemon.onChange(null);
    }
}
