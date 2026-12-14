package dev.raiddenplus.compat;

import com.bedrockk.molang.runtime.MoLangRuntime;
import com.bedrockk.molang.runtime.struct.QueryStruct;
import com.bedrockk.molang.runtime.value.DoubleValue;
import com.bedrockk.molang.runtime.value.StringValue;
import com.cobblemon.mod.common.api.molang.MoLangFunctions;
import com.cobblemon.mod.common.api.moves.MoveTemplate;
import com.cobblemon.mod.common.api.moves.animations.ActionEffectContext;
import com.cobblemon.mod.common.api.moves.animations.ActionEffectTimeline;
import com.cobblemon.mod.common.api.moves.animations.ActionEffects;
import com.cobblemon.mod.common.api.moves.animations.TargetsProvider;
import com.cobblemon.mod.common.api.moves.animations.UsersProvider;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.util.MiscUtilsKt;
import com.cobblemon.mod.common.util.MoLangExtensionsKt;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Plays Cobblemon's own move animation for a move used outside a battle, such as a raid helper's attack on the boss
 * (SvRaidHelpers.attack), so it gets the same attack, particles and hit sound a battle would show. It runs the action effect
 * Cobblemon's MoveInstruction runs: the move's own file (data/cobblemon/action_effects/moves/&lt;move&gt;.json, looked up as
 * cobblemon:&lt;move&gt;), or generic_move when there is none (the attack animation, then cobblemon:impact.&lt;type&gt;'s hit sound and
 * particles on the target). The MoLang sees what a battle's does for a hit that lands: q.user, q.target, q.targets, q.move, with
 * q.missed, q.failed and q.target_fainted false and q.hit_count 1. There is no battle provider, so keyframes that need one do
 * nothing. Cobblemon sends the animation, particles and sounds to the players round the user, as in a battle.
 */
public final class RaidMoveFx {
    /** Ticks from the effect's start to its hit: generic_move's attack keyframe (1.2 s) and the beat after it. */
    public static final int HIT_TICKS = 26;

    private RaidMoveFx() {
    }

    /** Plays the move's action effect from user onto targets; false when it can't (no server level, no effect, or Cobblemon threw). */
    public static boolean play(PokemonEntity user, List<? extends Entity> targets, @Nullable MoveTemplate move) {
        if (move == null || !(user.level() instanceof ServerLevel level)) return false;
        try {
            Map<ResourceLocation, ActionEffectTimeline> all = ActionEffects.INSTANCE.getActionEffects();
            ActionEffectTimeline timeline = all.get(MiscUtilsKt.cobblemonResource(move.getName()));
            boolean own = timeline != null;
            if (timeline == null) timeline = all.get(MiscUtilsKt.cobblemonResource("generic_move"));
            if (timeline == null) return false;
            List<Entity> hit = new ArrayList<>(targets);
            Entity first = hit.isEmpty() ? null : hit.getFirst();
            MoLangRuntime runtime = new MoLangRuntime();
            QueryStruct q = runtime.getEnvironment().query;
            MoLangFunctions.INSTANCE.addStandardFunctions(q);
            q.addFunction("user", p -> MoLangFunctions.INSTANCE.asMostSpecificMoLangValue(user));
            q.addFunction("targets", p -> MoLangExtensionsKt.asArrayValue(hit, e -> MoLangFunctions.INSTANCE.asMostSpecificMoLangValue(e)));
            if (first != null) q.addFunction("target", p -> MoLangFunctions.INSTANCE.asMostSpecificMoLangValue(first));
            q.addFunction("missed", p -> new DoubleValue(0.0));
            q.addFunction("failed", p -> new DoubleValue(0.0));
            q.addFunction("target_fainted", p -> new DoubleValue(0.0));
            q.addFunction("hurt", p -> new DoubleValue(1.0));
            q.addFunction("hit_count", p -> new DoubleValue(1.0));
            q.addFunction("move", p -> move.getStruct());
            String id = UUID.randomUUID().toString();
            q.addFunction("instruction_id", p -> new StringValue(id));
            List<Object> providers = new ArrayList<>();
            providers.add(new UsersProvider(user));
            if (!hit.isEmpty()) providers.add(new TargetsProvider(hit));
            ActionEffectContext context = new ActionEffectContext(timeline, new HashSet<>(), providers, runtime, false, false, new ArrayList<>(), level);
            timeline.run(context);
            RaidDenPlus.LOGGER.debug("{}'s {}: Cobblemon's {} action effect on {} target(s)", user.getPokemon().getSpecies().getName(), move.getName(),
                    own ? "own" : "generic_move", hit.size());
            return true;
        } catch (RuntimeException | LinkageError e) {
            RaidDenPlus.LOGGER.warn("{}'s {}: Cobblemon's action effect couldn't play", user.getPokemon().getSpecies().getName(), move.getName(), e);
            return false;
        }
    }
}
