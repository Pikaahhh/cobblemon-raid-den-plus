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

/** Tera types on the battle's move screen, client side. */
public final class BattleTeraClient {
    private static final String STELLAR = "stellar";
    private static final Set<String> TERA_MOVES = Set.of("terablast", "revelationdance", "terastarstorm");
    private static @Nullable BattleTera.State state;
    private static @Nullable String attack, user;

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(BattleTera.State.TYPE, (packet, context) -> state = packet);
    }

    public static @Nullable String type(@Nullable UUID pokemon) {
        ClientBattle battle = CobblemonClient.INSTANCE.getBattle();
        if (state == null || battle == null || pokemon == null || !state.battle().equals(battle.getBattleId())) return null;
        return state.types().get(pokemon);
    }

    public static @Nullable ElementalType tile(BattleMoveSelection.MoveTile tile) {
        MoveTemplate move = tile.getMoveTemplate();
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
                if (stellar && active != null && active.getSpecies().getResourceIdentifier().getPath().equals("terapagos"))
                    attack = STELLAR;
            }
            default -> {
                return null;
            }
        }
        ElementalType shown = ElementalTypes.get(attack);
        return shown == tile.getElementalType() ? null : shown;
    }

    public static @Nullable String attack() {
        return attack;
    }

    public static boolean teraStab() {
        return user != null && user.equals(attack);
    }

    public static MutableComponent line(MoveTemplate move, @Nullable String attack) {
        MutableComponent text = Component.empty();
        if (move.getDamageCategory() == DamageCategories.INSTANCE.getSTATUS()) return text;
        String type = attack != null ? attack : move.getElementalType().getShowdownId();
        boolean first = true;
        for (BattlePokemonMemory foe : BattleHUD.getActiveOpponents()) {
            if (foe.getRenderablePokemon() == null) continue;
            List<String> own = new ArrayList<>();
            for (ElementalType t : foe.getRenderablePokemon().getForm().getTypes()) {
                own.add(t.getShowdownId());
            }
            text.append(first ? "x" : ", x").append(String.valueOf(effectiveness(move.getName(), type, own, type(foe.getUuid()))));
            first = false;
        }
        return text;
    }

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

    private static double chart(String attack, String type) {
        double x = TypeEffectivenessUtils.getEffectiveness(attack, type);
        return x < 0 ? 1 : x;
    }
}
