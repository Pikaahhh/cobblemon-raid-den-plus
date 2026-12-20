package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.AIBattleActor;
import com.cobblemon.mod.common.api.battles.model.actor.ActorType;
import com.cobblemon.mod.common.api.battles.model.actor.EntityBackedBattleActor;
import com.cobblemon.mod.common.api.battles.model.ai.BattleAI;
import com.cobblemon.mod.common.api.moves.MoveTemplate;
import com.cobblemon.mod.common.api.moves.Moves;
import com.cobblemon.mod.common.api.moves.categories.DamageCategories;
import com.cobblemon.mod.common.battles.ActiveBattlePokemon;
import com.cobblemon.mod.common.battles.BattleSide;
import com.cobblemon.mod.common.battles.InBattleMove;
import com.cobblemon.mod.common.battles.MoveActionResponse;
import com.cobblemon.mod.common.battles.PassActionResponse;
import com.cobblemon.mod.common.battles.ShowdownActionRequest;
import com.cobblemon.mod.common.battles.ShowdownActionResponse;
import com.cobblemon.mod.common.battles.ShowdownMoveset;
import com.cobblemon.mod.common.battles.Targetable;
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
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * A helper trainer's side of their raid battle (SvRaidHelperBattle): an NPC actor backed by the trainer's entity, with one
 * Pokémon.
 * <p>Unlike Cobblemon's own AI actors it doesn't answer as soon as it is asked. SvRaidHelperBattle has it pick after a
 * short thinking time, or straight away in a shared round. The pick is held here until the turn is sent, because Raid Dens
 * regularly clears the responses and requests of a battle with no player in it.
 * <p>Moves come from Cobblemon's StrongBattleAI, checked against Showdown (RaidShowdown.rate) since the AI doesn't know
 * about Tera types. Much weaker attacks, moves that can't work and Raid Dens' blacklisted moves are replaced, and after
 * MOST_IDLE status moves in a row it attacks.
 */
final class SvRaidHelperActor extends AIBattleActor implements EntityBackedBattleActor<HelperNpc> {
    static final int SKILL = 5, MOST_IDLE = 2;
    static final double CLOSE = 0.6;
    private final Brain brain;
    private final HelperNpc npc;
    private final String trainer;
    private final Vec3 from;
    private @Nullable ShowdownActionRequest asked;
    private @Nullable ShowdownActionResponse pick;

    SvRaidHelperActor(UUID id, HelperNpc npc, String trainer, BattlePokemon pokemon) {
        this(id, npc, trainer, pokemon, new Brain());
    }

    private SvRaidHelperActor(UUID id, HelperNpc npc, String trainer, BattlePokemon pokemon, Brain brain) {
        super(id, new ArrayList<>(List.of(pokemon)), brain);
        this.brain = brain;
        this.npc = npc;
        this.trainer = trainer;
        this.from = npc.position();
    }

    @Override
    public @NotNull ActorType getType() {
        return ActorType.NPC;
    }

    @Override
    public HelperNpc getEntity() {
        return npc;
    }

    @Override
    public Vec3 getInitialPos() {
        return from;
    }

    @Override
    public @NotNull MutableComponent getName() {
        return Component.literal(trainer);
    }

    @Override
    public @NotNull MutableComponent nameOwned(@NotNull String name) {
        return Component.translatable("cobblemon.battle.owned_pokemon", getName(), name);
    }

    @Override
    public void onChoiceRequested() {
        ShowdownActionRequest request = getRequest();
        if (request == null || request.getWait()) {
            super.onChoiceRequested();
            return;
        }
        asked = request;
        pick = null;
    }

    /** Whether a choice is wanted and hasn't been sent yet. */
    boolean asked() {
        return asked != null;
    }

    /** Whether this turn's move is picked. */
    boolean picked() {
        return asked != null && pick != null;
    }

    /** Puts back a request Raid Dens cleared before it was answered. */
    void mend() {
        if (asked != null && getRequest() == null) setRequest(asked);
    }

    void decide() {
        if (asked == null || pick != null) return;
        mend();
        ShowdownActionResponse chosen = null;
        try {
            List<ShowdownActionResponse> all = asked.iterate(getActivePokemon(),
                    (active, moveset, forceSwitch) -> getBattleAI().choose(active, getBattle(), getSide(), moveset, forceSwitch));
            if (!all.isEmpty()) chosen = all.getFirst();
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("{} couldn't pick a move, passing", trainer, e);
        }
        pick = chosen != null ? chosen : PassActionResponse.INSTANCE;
    }

    /** Hands the pick to the battle. SvRaidHelperBattle.go sends the turn. */
    void answer() {
        if (asked == null) return;
        decide();
        mend();
        ShowdownActionResponse response = pick;
        asked = null;
        pick = null;
        try {
            setActionResponses(List.of(response));
        } catch (IllegalActionChoiceException e) {
            RaidDenPlus.LOGGER.warn("Showdown would refuse {}'s {}, passing", trainer, response);
            setActionResponses(List.of(PassActionResponse.INSTANCE));
        }
    }

    /**
     * The share of the boss's max HP the helper's best move should take against its current types, allowing for accuracy
     * but not stat changes. 0 when nothing would do damage.
     */
    double strength() {
        List<String> moves = new ArrayList<>();
        getPokemonList().getFirst().getEffectedPokemon().getMoveSet().getMoves().forEach(move -> moves.add(move.getName()));
        String best = RaidShowdown.best(getBattle().getBattleId().toString(), String.join(",", moves), true);
        try {
            return best.isEmpty() ? 0 : Double.parseDouble(best.substring(best.indexOf('/') + 1));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** Notes the result of this helper's move: whether the boss was immune, and whether it failed for another reason. */
    void seen(String move, boolean immune, boolean failed) {
        if (immune) brain.immune.add(move);
        brain.failed = failed ? move : null;
    }

    /** The boss's types have changed, so moves it was immune to may work. */
    void typesChanged() {
        brain.immune.clear();
    }

    private static final class Brain implements BattleAI {
        private final StrongBattleAI strong = new StrongBattleAI(SKILL);
        /** Moves the boss has been immune to, and the last move if it failed. */
        private final Set<String> immune = new HashSet<>();
        private @Nullable String failed;
        private int idle;

        @Override
        public @NotNull ShowdownActionResponse choose(@NotNull ActiveBattlePokemon active, @NotNull PokemonBattle battle, @NotNull BattleSide side,
                                                      @Nullable ShowdownMoveset moveset, boolean forceSwitch) {
            if (moveset == null || forceSwitch) return PassActionResponse.INSTANCE;   // it only has one Pokémon
            List<InBattleMove> usable = new ArrayList<>();
            for (InBattleMove move : moveset.getMoves()) {
                if (move.canBeUsed() && (move.mustBeUsed() || !RaidUtils.isMoveBlacklisted(move.getId()))) usable.add(move);
            }
            if (usable.isEmpty()) return PassActionResponse.INSTANCE;
            Map<String, Double> rates = RaidShowdown.rate(battle.getBattleId().toString(), usable.stream().map(InBattleMove::getId).toList());
            if (!rates.isEmpty()) {
                List<InBattleMove> working = usable.stream().filter(each -> each.mustBeUsed() || works(each, rates)).toList();
                if (!working.isEmpty()) usable = working;
            }
            InBattleMove move = null;
            try {
                if (strong.choose(active, battle, side, moveset, false) instanceof MoveActionResponse chosen) {
                    for (InBattleMove each : usable) if (each.getId().equals(chosen.getMoveName())) move = each;
                }
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.debug("Cobblemon's AI couldn't choose for a helper, using its best attack: {}", e.toString());
            }
            InBattleMove best = null;
            for (InBattleMove each : usable) {
                double does = rates.getOrDefault(each.getId(), 0.0);
                if (does > 0 && (best == null || does > rates.get(best.getId()))) best = each;
            }
            if (best != null && (move == null || (status(move) ? idle >= MOST_IDLE : rates.getOrDefault(move.getId(), 0.0) < CLOSE * rates.get(best.getId())))) move = best;
            if (move == null) move = usable.getFirst();
            idle = status(move) ? idle + 1 : 0;
            return new MoveActionResponse(move.getId(), target(active, move), null);
        }

        /** Whether a move would do something: an attack that does damage, or a status move that can work. */
        private boolean works(InBattleMove move, Map<String, Double> rates) {
            String id = move.getId();
            if (immune.contains(id) || id.equals(failed)) return false;
            Double does = rates.get(id);
            return does == null || (status(move) ? does >= 0 : does > 0);
        }

        @Override
        public void onHealthChange(@NotNull BattleHealthChangePacket packet) {
            strong.onHealthChange(packet);
        }

        private static boolean status(InBattleMove move) {
            MoveTemplate template = Moves.getByName(move.getId());
            return template != null && template.getDamageCategory() == DamageCategories.INSTANCE.getSTATUS();
        }

        /** The slot to aim a move at, a foe if possible, or null for a move without a target. */
        private static @Nullable String target(ActiveBattlePokemon active, InBattleMove move) {
            if (move.mustBeUsed()) return null;
            List<? extends Targetable> targets = move.getTargets(active);
            if (targets == null || targets.isEmpty()) return null;
            for (Targetable each : targets) if (!each.isAllied(active)) return ((ActiveBattlePokemon) each).getPNX();
            return ((ActiveBattlePokemon) targets.getFirst()).getPNX();
        }
    }
}
