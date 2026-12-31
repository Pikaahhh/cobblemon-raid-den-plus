package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.*;
import com.cobblemon.mod.common.api.battles.model.ai.BattleAI;
import com.cobblemon.mod.common.api.moves.*;
import com.cobblemon.mod.common.api.moves.categories.DamageCategories;
import com.cobblemon.mod.common.battles.*;
import com.cobblemon.mod.common.battles.ai.StrongBattleAI;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.exception.IllegalActionChoiceException;
import com.cobblemon.mod.common.net.messages.client.battle.BattleHealthChangePacket;
import com.necro.raid.dens.common.util.RaidUtils;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.helper.HelperNpc;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.stream.Collectors;

// Helpers pick straight away but wait until the whole raid has picked
final class SvRaidHelperActor extends AIBattleActor implements EntityBackedBattleActor<HelperNpc> {
    private static final int AI_SKILL = 5;
    private static final int MAX_STATUS_TURNS = 2;
    private static final double MIN_SHARE_OF_BEST = 0.6;
    private final HelperNpc npc;
    private final String trainerName;
    private final Vec3 startPos;
    private @Nullable ShowdownActionRequest currentRequest;
    private @Nullable ShowdownActionResponse pickedResponse;

    SvRaidHelperActor(UUID id, HelperNpc npc, String trainerName, BattlePokemon pokemon) {
        super(id, new ArrayList<>(List.of(pokemon)), new Brain());
        this.npc = npc;
        this.trainerName = trainerName;
        startPos = npc.position();
    }

    @Override public ActorType getType() { return ActorType.NPC; }
    @Override public HelperNpc getEntity() { return npc; }
    @Override public Vec3 getInitialPos() { return startPos; }
    @Override public MutableComponent getName() { return Component.literal(trainerName); }

    @Override public MutableComponent nameOwned(String name) {
        return Component.translatable("cobblemon.battle.owned_pokemon", getName(), name);
    }

    @Override
    public void onChoiceRequested() {
        ShowdownActionRequest request = getRequest();
        if (request == null || request.getWait()) {
            super.onChoiceRequested();
            return;
        }
        currentRequest = request;
        pickedResponse = null;
    }

    private Brain getBrain() { return (Brain) getBattleAI(); }
    boolean hasRequest() { return currentRequest != null; }
    boolean hasPicked() { return pickedResponse != null; }

    // Cobblemon sometimes clears the request before they've answered and this puts it back
    void restoreRequest() { if (currentRequest != null && getRequest() == null) setRequest(currentRequest); }

    void pickResponse() {
        if (currentRequest == null || pickedResponse != null) return;
        restoreRequest();
        ShowdownActionResponse chosen = BossChoices.askAi(this, currentRequest, "{} couldn't pick a move, passing", trainerName);
        pickedResponse = chosen == null ? PassActionResponse.INSTANCE : chosen;
    }

    void sendResponse() {
        if (currentRequest == null) return;
        pickResponse();
        restoreRequest();
        ShowdownActionResponse response = pickedResponse;
        currentRequest = null;
        pickedResponse = null;
        try {
            setActionResponses(List.of(response));
        } catch (IllegalActionChoiceException e) {
            RaidDenPlus.LOGGER.warn("Showdown would refuse {}'s {}, passing", trainerName, response);
            setActionResponses(List.of(PassActionResponse.INSTANCE));
        }
    }

    double getBestDamage() {
        String moves = getPokemonList().getFirst().getEffectedPokemon().getMoveSet().getMoves().stream().map(Move::getName)
                .collect(Collectors.joining(","));
        String bestMove = RaidShowdown.getBestMove(getBattle().getBattleId().toString(), moves, true);
        return RaidShowdown.parseNumber(bestMove.substring(bestMove.indexOf('/') + 1));
    }

    void rememberMove(String move, boolean immune, boolean failed) {
        if (immune) getBrain().immuneMoves.add(move);
        getBrain().failedMove = failed ? move : null;
    }

    void onTypesChanged() { getBrain().immuneMoves.clear(); }

    // Cobblemon's strong AI keeps using status moves or ones that do nothing to the boss
    private static final class Brain implements BattleAI {
        private final StrongBattleAI strongAi = new StrongBattleAI(AI_SKILL);
        private final Set<String> immuneMoves = new HashSet<>();
        private @Nullable String failedMove;
        private int statusTurns;

        @Override
        public ShowdownActionResponse choose(ActiveBattlePokemon active, PokemonBattle battle, BattleSide side,
                @Nullable ShowdownMoveset moveset, boolean forceSwitch) {
            if (moveset == null || forceSwitch) return PassActionResponse.INSTANCE;

            List<InBattleMove> usable = moveset.getMoves().stream()
                    .filter(move -> move.canBeUsed() && (move.mustBeUsed() || !RaidUtils.isMoveBlacklisted(move.getId()))).toList();
            if (usable.isEmpty()) return PassActionResponse.INSTANCE;
            Map<String, Double> damageRates = RaidShowdown.rateMoves(battle.getBattleId().toString(),
                    usable.stream().map(InBattleMove::getId).toList());
            if (!damageRates.isEmpty()) {
                List<InBattleMove> useful = usable.stream().filter(each -> each.mustBeUsed() || isUseful(each, damageRates)).toList();
                if (!useful.isEmpty()) usable = useful;
            }

            InBattleMove move = null;
            try {
                if (strongAi.choose(active, battle, side, moveset, false) instanceof MoveActionResponse strongChoice) {
                    for (InBattleMove each : usable) if (each.getId().equals(strongChoice.getMoveName())) move = each;
                }
            } catch (RuntimeException e) {
                // If this fails they just use their best move
            }

            InBattleMove bestMove = null;
            for (InBattleMove each : usable) {
                double damage = damageRates.getOrDefault(each.getId(), 0.0);
                if (damage > 0 && (bestMove == null || damage > damageRates.get(bestMove.getId()))) bestMove = each;
            }
            if (bestMove != null && (move == null || (isStatusMove(move) ? statusTurns >= MAX_STATUS_TURNS
                    : damageRates.getOrDefault(move.getId(), 0.0) < MIN_SHARE_OF_BEST * damageRates.get(bestMove.getId())))) {
                move = bestMove;
            }

            if (move == null) move = usable.getFirst();
            if (isStatusMove(move)) statusTurns++;
            else statusTurns = 0;
            return new MoveActionResponse(move.getId(), findTarget(active, move), null);
        }

        private boolean isUseful(InBattleMove move, Map<String, Double> damageRates) {
            String id = move.getId();
            if (immuneMoves.contains(id) || id.equals(failedMove)) return false;
            Double damage = damageRates.get(id);
            return damage == null || (isStatusMove(move) ? damage >= 0 : damage > 0);
        }

        @Override public void onHealthChange(BattleHealthChangePacket packet) {
            strongAi.onHealthChange(packet);
        }

        private static boolean isStatusMove(InBattleMove move) {
            MoveTemplate template = Moves.getByName(move.getId());
            return template != null && template.getDamageCategory() == DamageCategories.INSTANCE.getSTATUS();
        }

        private static @Nullable String findTarget(ActiveBattlePokemon active, InBattleMove move) {
            List<? extends Targetable> targets = move.mustBeUsed() ? null : move.getTargets(active);
            if (targets == null || targets.isEmpty()) return null;
            for (Targetable each : targets) if (!each.isAllied(active)) return ((ActiveBattlePokemon) each).getPNX();
            return ((ActiveBattlePokemon) targets.getFirst()).getPNX();
        }
    }
}
