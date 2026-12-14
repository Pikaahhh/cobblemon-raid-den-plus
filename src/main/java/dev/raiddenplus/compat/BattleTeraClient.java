package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.moves.MoveTemplate;
import com.cobblemon.mod.common.api.moves.categories.DamageCategories;
import com.cobblemon.mod.common.api.types.ElementalType;
import com.cobblemon.mod.common.api.types.ElementalTypes;
import com.cobblemon.mod.common.battles.ShowdownMoveset;
import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.battle.ClientBattle;
import com.cobblemon.mod.common.client.battle.ClientBattlePokemon;
import com.cobblemon.mod.common.client.gui.battle.subscreen.BattleGimmickButton;
import com.cobblemon.mod.common.client.gui.battle.subscreen.BattleMoveSelection;
import com.github.yajatkaul.mega_showdown.client.battle.hud.BattleHUD;
import com.github.yajatkaul.mega_showdown.client.battle.storage.BattlePokemonMemory;
import com.github.yajatkaul.mega_showdown.utils.TypeEffectivenessUtils;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Tera types on the battle's move screen, client side (BattleTera). Mega Showdown's move info panel (MovePreviewWidget) works out
 * effectiveness from the foe's species types alone, so BattleTeraPanelMixin has it show {@link #line} instead. Cobblemon's move
 * tiles show the move's type, which for Tera Blast and the like follows the user's Tera type (BattleTeraTileMixin). The rules
 * follow Showdown as Mega Showdown ships it (sim/pokemon.js getTypes and runEffectiveness, data/moves.js):
 * <ul>
 * <li>A Terastallized Pokémon's only type is its Tera type; Tera Stellar keeps its own types.</li>
 * <li>A Stellar move hits anything Terastallized for double and anything else for normal damage.</li>
 * <li>Tera Blast takes its Terastallized user's Tera type, and so does Revelation Dance unless the user is Stellar. Tera
 *     Starstorm is Stellar from Terapagos in its Stellar form. With the Tera button on, the tile shows the type it will have.</li>
 * <li>The three moves with their own effectiveness: Freeze-Dry (Water x2), Flying Press (Flying's too), Thousand Arrows (Flying: x1).</li>
 * </ul>
 */
public final class BattleTeraClient {
    private static final String STELLAR = "stellar";
    /** The moves whose type is their Terastallized user's. */
    private static final Set<String> TERA_MOVES = Set.of("terablast", "revelationdance", "terastarstorm");
    private static @Nullable BattleTera.State state;
    /** The move tile being drawn: its move's type (a Showdown id), and its user's Tera type, Terastallized or about to be (null: none). */
    private static @Nullable String attack, user;

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(BattleTera.State.TYPE, (packet, context) -> state = packet);
    }

    /** This Pokémon's Tera type in the client's battle (a Showdown id), null if it isn't Terastallized. */
    public static @Nullable String type(@Nullable UUID pokemon) {
        ClientBattle battle = CobblemonClient.INSTANCE.getBattle();
        if (state == null || battle == null || pokemon == null || !state.battle().equals(battle.getBattleId())) return null;
        return state.types().get(pokemon);
    }

    /** Called by BattleTeraTileMixin before a move tile draws: the move's current type if it differs from the tile's, else null. */
    public static @Nullable ElementalType tile(BattleMoveSelection.MoveTile tile) {
        MoveTemplate move = tile.getMoveTemplate();
        // a Z-Move's or Max Move's tile has that move in place of its own
        attack = (move.getName().equals(tile.getMove().getId()) ? tile.getElementalType() : move.getElementalType()).getShowdownId();
        ClientBattlePokemon active = tile.getMoveSelection().getRequest().getActivePokemon().getBattlePokemon();
        user = active == null ? null : type(active.getUuid());
        if (user == null && TERA_MOVES.contains(move.getName()) && tile instanceof BattleGimmickButton.GimmickTile
                && ShowdownMoveset.Gimmick.TERASTALLIZATION.getId().equals(tile.getResponse().getGimmickID())) {
            ShowdownMoveset moves = tile.getMoveSelection().getRequest().getMoveSet();
            if (moves != null && moves.getCanTerastallize() != null) user = moves.getCanTerastallize().toLowerCase(Locale.ROOT);
        }
        if (user == null) return null;
        boolean stellar = user.equals(STELLAR);
        switch (move.getName()) {
            case "terablast" -> attack = user;
            case "revelationdance" -> {
                if (!stellar) attack = user;
            }
            case "terastarstorm" -> {
                if (stellar && active != null && active.getSpecies().getResourceIdentifier().getPath().equals("terapagos")) attack = STELLAR;
            }
            default -> {
                return null;
            }
        }
        // Cobblemon has no Stellar type to show, so the tile stays as it is
        ElementalType shown = ElementalTypes.get(attack);
        return shown == tile.getElementalType() ? null : shown;
    }

    /** The type (a Showdown id) of the move whose tile is being drawn. */
    public static @Nullable String attack() {
        return attack;
    }

    /** Whether that move matches its user's Tera type, which gives the same-type boost whatever its own types (battle-actions.js isSTAB). */
    public static boolean teraStab() {
        return user != null && user.equals(attack);
    }

    /** The move info panel's effectiveness text for BattleTeraPanelMixin: "x2.0" for each foe in battle, written as Mega Showdown
     *  writes it, and nothing for a status move. */
    public static MutableComponent line(MoveTemplate move, @Nullable String attack) {
        MutableComponent text = Component.empty();
        if (move.getDamageCategory() == DamageCategories.INSTANCE.getSTATUS()) return text;
        String type = attack != null ? attack : move.getElementalType().getShowdownId();
        boolean first = true;
        for (BattlePokemonMemory foe : BattleHUD.getActiveOpponents()) {
            if (foe.getRenderablePokemon() == null) continue;
            List<String> own = new ArrayList<>();
            for (ElementalType t : foe.getRenderablePokemon().getForm().getTypes()) own.add(t.getShowdownId());
            text.append(first ? "x" : ", x").append(String.valueOf(effectiveness(move.getName(), type, own, type(foe.getUuid()))));
            first = false;
        }
        return text;
    }

    /** A move's effectiveness on a Pokémon of these types, Terastallized into tera (null if it isn't). */
    static double effectiveness(String move, String attack, List<String> own, @Nullable String tera) {
        if (tera != null && attack.equals(STELLAR)) return 2;
        List<String> types = tera == null || tera.equals(STELLAR) ? own : List.of(tera);
        if (move.equals("thousandarrows") && types.contains("flying")) return 1;
        double all = 1;
        for (String type : types) {
            double one = move.equals("freezedry") && type.equals("water") ? 2 : chart(attack, type);
            all *= move.equals("flyingpress") ? one * chart("flying", type) : one;
        }
        return all;
    }

    /** The server's type chart as Mega Showdown syncs it. A missing type comes back as -99 and counts as 1, as in Showdown. */
    private static double chart(String attack, String type) {
        double x = TypeEffectivenessUtils.getEffectiveness(attack, type);
        return x < 0 ? 1 : x;
    }
}
