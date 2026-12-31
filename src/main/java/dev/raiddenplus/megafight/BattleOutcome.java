package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.api.battles.interpreter.BattleMessage;
import com.cobblemon.mod.common.api.battles.interpreter.Effect;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.battles.dispatch.InstructionSet;
import com.cobblemon.mod.common.battles.dispatch.InterpreterInstruction;
import com.cobblemon.mod.common.battles.interpreter.instructions.*;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import org.jetbrains.annotations.Nullable;

import java.util.*;

final class BattleOutcome {
    private static final Set<String> SHIELD_MOVES = Set.of("protect", "detect", "banefulbunker", "spikyshield", "kingsshield", "obstruct",
            "silktrap", "burningbulwark", "maxguard", "craftyshield", "matblock", "quickguard", "wideguard");

    final boolean failed;
    final boolean charging;
    boolean hasBegun;
    int hitCount;
    @Nullable BattlePokemon pickedUp;
    final List<BattlePokemon> affected = new ArrayList<>();
    private final Set<UUID> hurt = new HashSet<>();
    private final Set<UUID> missed = new HashSet<>();
    private final Set<UUID> blocked = new HashSet<>();
    private boolean anyMissed;

    private BattleOutcome(InstructionSet instructions, InterpreterInstruction start, @Nullable BattlePokemon user, String id,
            PokemonBattle battle) {
        boolean hasFailed = false;
        boolean isPreparing = false;
        boolean skipsCharge = false;
        for (InterpreterInstruction instruction : instructions.getSubsequentInstructions(start)) {
            if (instruction instanceof CantInstruction cant && user != null && affected.isEmpty() && !isPreparing
                    && getPokemon(cant.getMessage(), battle) == user && getEffectId(cant.getMessage()).equals(id)) {
                hasFailed = true;
            }
            if (instruction instanceof MoveInstruction || instruction instanceof CantInstruction || instruction instanceof SwitchInstruction
                    || instruction instanceof UpkeepInstruction || instruction instanceof TurnInstruction) {
                break;
            }
            switch (instruction) {
                case FailInstruction fail -> hasFailed = true;
                case StartInstruction started when getEffectId(started.getMessage()).equals(id) -> hasBegun = true;
                case PrepareInstruction prepare -> {
                    isPreparing = true;
                    pickedUp = prepare.getMessage().battlePokemon(2, battle);
                }
                case HitCountInstruction hits when hits.getHitCount() != null -> hitCount = hits.getHitCount();
                case EndItemInstruction endItem when getEffectId(endItem.getMessage()).equals("powerherb") -> skipsCharge = true;
                case DamageInstruction damage when !damage.getPublicMessage().hasOptionalArgument("from") ->
                        addTo(hurt, damage.getExpectedTarget());
                case MissInstruction miss -> {
                    anyMissed = true;
                    addTo(missed, miss.getTarget());
                }
                case ImmuneInstruction immune -> addTo(blocked, getPokemon(immune.getMessage(), battle));
                case BlockInstruction block -> addTo(blocked, getPokemon(block.getMessage(), battle));
                case ActivateInstruction shield when SHIELD_MOVES.contains(getEffectId(shield.getMessage())) ->
                        addTo(blocked, getPokemon(shield.getMessage(), battle));
                case ActivateInstruction substitute when getEffectId(substitute.getMessage()).equals("substitute") ->
                        addTo(hurt, getPokemon(substitute.getMessage(), battle));
                default -> {
                }
            }
        }
        failed = hasFailed && hurt.isEmpty() && !(isPreparing && skipsCharge);
        charging = isPreparing && !skipsCharge && affected.isEmpty();
    }

    static BattleOutcome fromMove(MoveInstruction move, PokemonBattle battle) {
        return new BattleOutcome(move.getInstructionSet(), move, move.getUserPokemon(), move.getEffect().getId(), battle);
    }

    static BattleOutcome fromInstructions(InstructionSet instructions, InterpreterInstruction start, PokemonBattle battle) {
        return new BattleOutcome(instructions, start, null, "", battle);
    }

    static String getEffectId(BattleMessage message) {
        return message.effectAt(1) instanceof Effect effect ? effect.getId() : "";
    }

    static @Nullable BattlePokemon getPokemon(BattleMessage message, PokemonBattle battle) {
        return message.battlePokemon(0, battle);
    }

    private void addTo(Set<UUID> group, @Nullable BattlePokemon pokemon) {
        if (pokemon == null) return;
        group.add(pokemon.getUuid());
        if (!affected.contains(pokemon)) affected.add(pokemon);
    }

    BattleStage.Result getResult(BattlePokemon target) {
        UUID id = target.getUuid();
        if (hurt.contains(id)) return BattleStage.Result.HIT;
        if (blocked.contains(id)) return BattleStage.Result.BLOCKED;
        if (missed.contains(id) || anyMissed && missed.isEmpty()) return BattleStage.Result.MISS;
        return BattleStage.Result.HIT;
    }
}
