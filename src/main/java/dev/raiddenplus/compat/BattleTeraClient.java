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

import java.util.*;

public final class BattleTeraClient {
    private static final String STELLAR = "stellar";
    private static final Set<String> TERA_MOVES = Set.of("terablast", "revelationdance", "terastarstorm");
    private static @Nullable BattleTera.State state;
    private static @Nullable String attackType, userTeraType;

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(BattleTera.State.TYPE, (packet, context) -> state = packet);
    }

    public static @Nullable String getTeraType(@Nullable UUID pokemon) {
        ClientBattle battle = CobblemonClient.INSTANCE.getBattle();
        if (state == null || battle == null || pokemon == null || !state.battleId().equals(battle.getBattleId())) return null;
        return state.teraTypes().get(pokemon);
    }

    public static @Nullable ElementalType readTile(BattleMoveSelection.MoveTile tile) {
        MoveTemplate move = tile.getMoveTemplate();
        attackType = (move.getName().equals(tile.getMove().getId()) ? tile.getElementalType() : move.getElementalType()).getShowdownId();
        ClientBattlePokemon activePokemon = tile.getMoveSelection().getRequest().getActivePokemon().getBattlePokemon();
        userTeraType = activePokemon == null ? null : getTeraType(activePokemon.getUuid());
        if (userTeraType == null && TERA_MOVES.contains(move.getName()) && tile instanceof BattleGimmickButton.GimmickTile
                && ShowdownMoveset.Gimmick.TERASTALLIZATION.getId().equals(tile.getResponse().getGimmickID())) {
            ShowdownMoveset moveSet = tile.getMoveSelection().getRequest().getMoveSet();
            if (moveSet != null && moveSet.getCanTerastallize() != null) {
                userTeraType = moveSet.getCanTerastallize().toLowerCase(Locale.ROOT);
            }
        }

        if (userTeraType == null) return null;
        boolean isStellar = userTeraType.equals(STELLAR);
        switch (move.getName()) {
            case "terablast" -> attackType = userTeraType;
            case "revelationdance" -> attackType = isStellar ? attackType : userTeraType;
            case "terastarstorm" -> {
                if (isStellar && activePokemon != null && activePokemon.getSpecies().getResourceIdentifier().getPath()
                        .equals("terapagos")) {
                    attackType = STELLAR;
                }
            }
            default -> {
                return null;
            }
        }

        ElementalType changedType = ElementalTypes.get(attackType);
        if (changedType == tile.getElementalType()) return null;
        return changedType;
    }

    public static @Nullable String getAttackType() { return attackType; }
    public static boolean hasTeraStab() { return userTeraType != null && userTeraType.equals(attackType); }

    public static MutableComponent createEffectivenessText(MoveTemplate move, @Nullable String attackType) {
        MutableComponent text = Component.empty();
        if (move.getDamageCategory() == DamageCategories.INSTANCE.getSTATUS()) return text;
        String type = attackType == null ? move.getElementalType().getShowdownId() : attackType;
        for (BattlePokemonMemory foe : BattleHUD.getActiveOpponents()) {
            if (foe.getRenderablePokemon() == null) continue;
            List<String> foeTypes = new ArrayList<>();
            for (ElementalType pokemonType : foe.getRenderablePokemon().getForm().getTypes()) foeTypes.add(pokemonType.getShowdownId());
            text.append((text.getSiblings().isEmpty() ? "x" : ", x")
                    + effectiveness(move.getName(), type, foeTypes, getTeraType(foe.getUuid())));
        }
        return text;
    }

    private static double effectiveness(String move, String attackType, List<String> foeTypes, @Nullable String teraType) {
        if (teraType != null && attackType.equals(STELLAR)) return 2;
        List<String> types;
        if (teraType == null || teraType.equals(STELLAR)) types = foeTypes;
        else types = List.of(teraType);
        if (move.equals("thousandarrows") && types.contains("flying")) return 1;
        double total = 1;
        for (String type : types) {
            double multiplier;
            if (move.equals("freezedry") && type.equals("water")) multiplier = 2;
            else multiplier = getTypeMultiplier(attackType, type);
            total *= move.equals("flyingpress") ? multiplier * getTypeMultiplier("flying", type) : multiplier;
        }
        return total;
    }

    private static double getTypeMultiplier(String attackType, String type) {
        double multiplier = TypeEffectivenessUtils.getEffectiveness(attackType, type);
        return multiplier < 0 ? 1 : multiplier;
    }
}
