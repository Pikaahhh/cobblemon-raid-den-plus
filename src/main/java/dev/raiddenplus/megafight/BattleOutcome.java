package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.api.battles.interpreter.BattleMessage;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.battles.dispatch.InstructionSet;
import com.cobblemon.mod.common.battles.dispatch.InterpreterInstruction;
import com.cobblemon.mod.common.battles.interpreter.instructions.ActivateInstruction;
import com.cobblemon.mod.common.battles.interpreter.instructions.BlockInstruction;
import com.cobblemon.mod.common.battles.interpreter.instructions.CantInstruction;
import com.cobblemon.mod.common.battles.interpreter.instructions.DamageInstruction;
import com.cobblemon.mod.common.battles.interpreter.instructions.EndItemInstruction;
import com.cobblemon.mod.common.battles.interpreter.instructions.FailInstruction;
import com.cobblemon.mod.common.battles.interpreter.instructions.HitCountInstruction;
import com.cobblemon.mod.common.battles.interpreter.instructions.ImmuneInstruction;
import com.cobblemon.mod.common.battles.interpreter.instructions.MissInstruction;
import com.cobblemon.mod.common.battles.interpreter.instructions.MoveInstruction;
import com.cobblemon.mod.common.battles.interpreter.instructions.PrepareInstruction;
import com.cobblemon.mod.common.battles.interpreter.instructions.StartInstruction;
import com.cobblemon.mod.common.battles.interpreter.instructions.SwitchInstruction;
import com.cobblemon.mod.common.battles.interpreter.instructions.TurnInstruction;
import com.cobblemon.mod.common.battles.interpreter.instructions.UpkeepInstruction;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** What a move did, read from the battle messages after it. */
final class BattleOutcome {
    private static final Set<String> SHIELDS = Set.of("protect", "detect", "banefulbunker", "spikyshield", "kingsshield", "obstruct",
            "silktrap", "burningbulwark", "maxguard", "craftyshield", "matblock", "quickguard", "wideguard");

    final boolean failed, charging;
    final int times;
    final List<BattlePokemon> struck = new ArrayList<>();
    final @Nullable BattlePokemon taken;
    private final Set<UUID> hurt = new HashSet<>();
    private final Set<UUID> missed = new HashSet<>();
    private final Set<UUID> kept = new HashSet<>();
    private final boolean misses;

    final boolean begins;

    private BattleOutcome(InstructionSet all, InterpreterInstruction from, @Nullable BattlePokemon user, String id, PokemonBattle battle) {
        boolean begins = false;
        boolean fails = false;
        boolean prepares = false;
        boolean atOnce = false;
        boolean misses = false;
        int times = 0;
        BattlePokemon taken = null;
        for (InterpreterInstruction i : all.getSubsequentInstructions(from)) {
            if (i instanceof CantInstruction c && from instanceof MoveInstruction && user != null && struck.isEmpty() && !prepares
                    && c.getMessage().battlePokemon(0, battle) == user && named(c.getMessage()).equals(id))
                fails = true;
            if (i instanceof MoveInstruction || i instanceof CantInstruction || i instanceof SwitchInstruction
                    || i instanceof UpkeepInstruction || i instanceof TurnInstruction)
                break;
            if (i instanceof FailInstruction) {
                fails = true;
            } else if (i instanceof StartInstruction s && named(s.getMessage()).equals(id)) {
                begins = true;
            } else if (i instanceof PrepareInstruction p) {
                prepares = true;
                taken = p.getMessage().battlePokemon(2, battle);
            } else if (i instanceof HitCountInstruction h && h.getHitCount() != null) {
                times = h.getHitCount();
            } else if (i instanceof EndItemInstruction e && named(e.getMessage()).equals("powerherb")) {
                atOnce = true;
            } else if (i instanceof DamageInstruction d && !d.getPublicMessage().hasOptionalArgument("from")) {
                add(hurt, d.getExpectedTarget());
            } else if (i instanceof MissInstruction m) {
                misses = true;
                add(missed, m.getTarget());
            } else if (i instanceof ImmuneInstruction m) {
                add(kept, m.getMessage().battlePokemon(0, battle));
            } else if (i instanceof BlockInstruction m) {
                add(kept, m.getMessage().battlePokemon(0, battle));
            } else if (i instanceof ActivateInstruction a) {
                String what = named(a.getMessage());
                if (SHIELDS.contains(what)) {
                    add(kept, a.getMessage().battlePokemon(0, battle));
                } else if (what.equals("substitute")) {
                    add(hurt, a.getMessage().battlePokemon(0, battle));
                }
            }
        }
        this.begins = begins;
        this.times = times;
        this.misses = misses;
        this.taken = taken;
        failed = fails && hurt.isEmpty() && !(prepares && atOnce);
        charging = prepares && !atOnce && struck.isEmpty();
    }

    static BattleOutcome of(MoveInstruction move, PokemonBattle battle) {
        return new BattleOutcome(move.getInstructionSet(), move, move.getUserPokemon(), move.getEffect().getId(), battle);
    }

    static BattleOutcome after(InstructionSet all, InterpreterInstruction from, PokemonBattle battle) {
        return new BattleOutcome(all, from, null, "", battle);
    }

    static String named(BattleMessage m) {
        var effect = m.effectAt(1);
        return effect == null ? "" : effect.getId();
    }

    private void add(Set<UUID> to, @Nullable BattlePokemon p) {
        if (p == null) return;
        to.add(p.getUuid());
        if (!struck.contains(p)) struck.add(p);
    }

    BattleStage.Result on(BattlePokemon target) {
        UUID id = target.getUuid();
        if (hurt.contains(id)) return BattleStage.Result.HIT;
        if (kept.contains(id)) return BattleStage.Result.BLOCKED;
        return missed.contains(id) || misses && missed.isEmpty() ? BattleStage.Result.MISS : BattleStage.Result.HIT;
    }
}
