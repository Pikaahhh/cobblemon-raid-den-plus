package dev.raiddenplus.megafight;

import com.bedrockk.molang.runtime.MoLangRuntime;
import com.bedrockk.molang.runtime.struct.QueryStruct;
import com.bedrockk.molang.runtime.value.DoubleValue;
import com.cobblemon.mod.common.api.molang.ExpressionLike;
import com.cobblemon.mod.common.api.molang.MoLangFunctions;
import com.cobblemon.mod.common.api.moves.MoveTemplate;
import com.cobblemon.mod.common.api.moves.Moves;
import com.cobblemon.mod.common.api.moves.animations.ActionEffectContext;
import com.cobblemon.mod.common.api.moves.animations.ActionEffectTimeline;
import com.cobblemon.mod.common.api.moves.animations.ActionEffects;
import com.cobblemon.mod.common.api.moves.animations.TargetsProvider;
import com.cobblemon.mod.common.api.moves.animations.UsersProvider;
import com.cobblemon.mod.common.api.moves.animations.keyframes.ActionEffectKeyframe;
import com.cobblemon.mod.common.api.moves.animations.keyframes.AnimationActionEffectKeyframe;
import com.cobblemon.mod.common.api.moves.animations.keyframes.EntityConditionalActionEffectKeyframe;
import com.cobblemon.mod.common.api.moves.animations.keyframes.ParallelActionEffectKeyframe;
import com.cobblemon.mod.common.api.moves.animations.keyframes.PauseActionEffectKeyframe;
import com.cobblemon.mod.common.api.moves.animations.keyframes.RemoveHoldsActionEffectKeyframe;
import com.cobblemon.mod.common.api.moves.animations.keyframes.SequenceActionEffectKeyframe;
import com.cobblemon.mod.common.api.scheduling.SchedulingFunctionsKt;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.util.DistributionUtilsKt;
import dev.raiddenplus.RaidDenPlus;
import kotlin.Unit;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/** Cobblemon's own move animations in a Mega fight. */
final class MoveFx {
    record Split(List<ActionEffectKeyframe> windUp, ActionEffectTimeline impact, ActionEffectTimeline source, boolean hasAnimation) {
    }

    static final double LEAST_PACE = 0.25;
    static final double LINE_TRAVEL = 0.1;

    private static final ResourceLocation GENERIC = ResourceLocation.fromNamespaceAndPath("cobblemon", "generic_move");
    private static final Set<String> NOT_MOVES = Set.of("statuses", "activates", "damages", "misc", "npc", "starts");

    private record Found(Object packs, Map<ResourceLocation, ActionEffectTimeline> moves, Set<ActionEffectTimeline> others) {
    }

    private static volatile Found found = new Found(new Object(), Map.of(), Set.of());

    private static final Map<ActionEffectTimeline, Split> SPLITS = new ConcurrentHashMap<>();
    private static final Set<String> FAILED = ConcurrentHashMap.newKeySet();

    private MoveFx() {
    }

    static @Nullable ActionEffectTimeline placed(String move, @Nullable PokemonEntity user) {
        String id = move.toLowerCase(Locale.ROOT);
        if (KeptAnims.of(id).asIs()) return own(id, user);
        try {
            return ActionEffects.INSTANCE.getActionEffects().get(ResourceLocation.fromNamespaceAndPath("raid_den_plus", "area_" + id));
        } catch (RuntimeException | LinkageError e) {
            return null;
        }
    }

    private static boolean area(String move) {
        ZaMoves.Move m = ZaMoves.get(move);
        return m != null && FxClass.area(m);
    }

    static @Nullable ActionEffectTimeline playing(String move, @Nullable PokemonEntity user) {
        if (area(move)) return placed(move, user);
        String id = move.toLowerCase(Locale.ROOT);
        if (KeptAnims.of(id).timed()) {
            try {
                ActionEffectTimeline t = ActionEffects.INSTANCE.getActionEffects()
                        .get(ResourceLocation.fromNamespaceAndPath("raid_den_plus", "timed_" + id));
                if (t != null) return t;
            } catch (RuntimeException | LinkageError e) {
                return null;
            }
        }
        return own(move, user);
    }

    static boolean zaFull(String move, PokemonEntity user) {
        return playing(move, user) == null;
    }

    static @Nullable ActionEffectTimeline own(String move, @Nullable PokemonEntity user) {
        try {
            Map<ResourceLocation, ActionEffectTimeline> all = found().moves;
            String id = move.toLowerCase(Locale.ROOT);
            String species = user == null ? null
                    : user.getPokemon().getSpecies().getResourceIdentifier().getPath().toLowerCase(Locale.ROOT);
            ActionEffectTimeline t = species == null ? null
                    : all.get(ResourceLocation.fromNamespaceAndPath("cobblemon", id + "_" + species));
            if (t == null) t = all.get(ResourceLocation.fromNamespaceAndPath("cobblemon", id));
            if (t != null) return t;
            ActionEffectTimeline plain = null;
            for (Map.Entry<ResourceLocation, ActionEffectTimeline> e : all.entrySet()) {
                String path = e.getKey().getPath();
                if (species != null && path.equals(id + "_" + species)) return e.getValue();
                if (plain == null && path.equals(id)) plain = e.getValue();
            }
            return plain;
        } catch (RuntimeException | LinkageError e) {
            return null;
        }
    }

    static boolean stray(ActionEffectTimeline t) {
        return t == ActionEffects.INSTANCE.getActionEffects().get(GENERIC) || found().others.contains(t);
    }

    private static Found found() {
        MinecraftServer server = DistributionUtilsKt.server();
        Map<ResourceLocation, ActionEffectTimeline> all = ActionEffects.INSTANCE.getActionEffects();
        if (server == null) return new Found(all, all, Set.of());
        ResourceManager packs = server.getResourceManager();
        Found was = found;
        if (was.packs == packs) return was;
        Map<ResourceLocation, ActionEffectTimeline> moves = new HashMap<>(all);
        Set<ActionEffectTimeline> others = Collections.newSetFromMap(new IdentityHashMap<>());
        Map<ResourceLocation, ResourceLocation> files = new HashMap<>();
        Set<ResourceLocation> taken = new HashSet<>();
        for (ResourceLocation file : packs.listResources("action_effects", f -> f.getPath().endsWith(".json")).keySet()) {
            String[] path = file.getPath().split("/");
            String name = path[path.length - 1];
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath(file.getNamespace(), name.substring(0, name.length() - 5));
            if (path.length > 2 && NOT_MOVES.contains(path[1])) {
                taken.add(id);
            } else {
                files.put(id, file);
            }
        }
        for (ResourceLocation id : taken) {
            ActionEffectTimeline t = moves.remove(id);
            if (t != null) others.add(t);
            ResourceLocation file = files.get(id);
            if (file == null) continue;
            try (Reader in = packs.openAsReader(file)) {
                moves.put(id, ActionEffects.INSTANCE.getGson().fromJson(in, ActionEffectTimeline.class));
            } catch (IOException | RuntimeException e) {
                RaidDenPlus.LOGGER.warn("Couldn't read a move's animation, {}", file, e);
            }
        }
        return found = new Found(packs, moves, others);
    }

    static @Nullable Split split(String move, PokemonEntity user) {
        ActionEffectTimeline t = playing(move, user);
        return t == null ? null : SPLITS.computeIfAbsent(t, MoveFx::cut);
    }

    private static Split cut(ActionEffectTimeline t) {
        List<ActionEffectKeyframe> all = t.getTimeline();
        int at = all.size();
        for (int i = 0; i < all.size(); i++) {
            if (reachesTarget(all.get(i))) {
                at = i;
                break;
            }
        }
        boolean animation = false;
        for (int i = 0; i < at; i++) {
            if (all.get(i) instanceof AnimationActionEffectKeyframe) animation = true;
        }
        return new Split(List.copyOf(all.subList(0, at)),
                new ActionEffectTimeline(new ArrayList<>(all.subList(at, all.size())), t.getCondition()), t, animation);
    }

    private static boolean reachesTarget(ActionEffectKeyframe k) {
        if (k instanceof RemoveHoldsActionEffectKeyframe) return true;
        if (k instanceof EntityConditionalActionEffectKeyframe c && !(k instanceof AnimationActionEffectKeyframe) && onTarget(c))
            return true;
        if (k instanceof SequenceActionEffectKeyframe s) {
            for (ActionEffectKeyframe inner : s.getKeyframes()) {
                if (reachesTarget(inner)) return true;
            }
        }
        if (k instanceof ParallelActionEffectKeyframe p) {
            for (ActionEffectKeyframe inner : p.getKeyframes()) {
                if (reachesTarget(inner)) return true;
            }
        }
        return false;
    }

    private static boolean onTarget(EntityConditionalActionEffectKeyframe k) {
        return k.getEntityCondition() != null && k.getEntityCondition().toString().replace(" ", "").contains("is_user==false");
    }

    static double impactIn(MoveAction a, PokemonEntity target) {
        double charge = a.big ? 0 : a.winds / 20.0;
        PokemonEntity u = a.user.entity;
        double gap = Math.max(0,
                Math.hypot(target.getX() - u.getX(), target.getZ() - u.getZ()) - (u.getBbWidth() + target.getBbWidth()) / 2);
        double travel = 0;
        if (a.placement == MoveAction.Placement.LINE) {
            travel = LINE_TRAVEL;
        } else if (a.placement == MoveAction.Placement.FLYING) {
            double speed = 0;
            for (ZaMoves.Attack at : a.move.attacks()) {
                for (ZaMoves.Bullet b : at.bullets()) {
                    if (speed <= 0) speed = b.velocity();
                }
            }
            travel = speed > 0 ? gap / speed : 0;
        } else if (a.move.origin() == 2) {
            travel = Math.min(MegaFight.LUNGE_MAX_TICKS, Math.ceil(gap / MegaFight.LUNGE_SPEED)) / 20.0;
        }
        return charge + travel;
    }

    static boolean windUp(MoveAction a, PokemonEntity target) {
        Split s = split(a.move.id(), a.user.entity);
        if (s == null) return false;
        if (s.windUp().isEmpty()) return s.hasAnimation();
        MoLangRuntime runtime = runtime(a.move.id(), a.user.entity, target);
        double waits = waits(s, runtime);
        double due = impactIn(a, target);
        double pace = waits <= due || waits <= 0 ? 1 : Math.max(LEAST_PACE, due / waits);
        if (a.swapped && waits > 0) pace = (a.real(a.begins + waits * pace * 20) - a.real(a.begins)) / 20 / waits;
        List<ActionEffectKeyframe> paced = new ArrayList<>();
        for (ActionEffectKeyframe k : s.windUp()) {
            paced.add(pace == 1 ? k : paced(k, pace));
        }
        run(new ActionEffectTimeline(paced, s.source().getCondition()), a.move.id(), a.user.entity, target, true, runtime);
        return s.hasAnimation();
    }

    static double early(MoveAction a, PokemonEntity target) {
        Split s = split(a.move.id(), a.user.entity);
        return s == null ? 0 : Math.max(0, impactIn(a, target) - waits(s, runtime(a.move.id(), a.user.entity, target)));
    }

    private static double waits(Split s, MoLangRuntime runtime) {
        double waits = 0;
        try {
            for (ActionEffectKeyframe k : s.windUp()) {
                waits += wait(k, runtime);
            }
        } catch (RuntimeException e) {
            return 0;
        }
        return waits;
    }

    private static double wait(ActionEffectKeyframe k, MoLangRuntime runtime) {
        if (k instanceof PauseActionEffectKeyframe p) return p.getPause().resolveDouble(runtime);
        if (k instanceof AnimationActionEffectKeyframe an && an.getDelay() != null) return an.getDelay().resolveDouble(runtime);
        return 0;
    }

    private static ActionEffectKeyframe paced(ActionEffectKeyframe k, double pace) {
        if (k instanceof PauseActionEffectKeyframe p) return new Paced(null, p.getPause(), pace);
        if (k instanceof AnimationActionEffectKeyframe an && an.getDelay() != null) return new Paced(an, an.getDelay(), pace);
        return k;
    }

    private record Paced(@Nullable ActionEffectKeyframe inner, ExpressionLike length, double pace) implements ActionEffectKeyframe {
        @Override
        public CompletableFuture<Unit> play(ActionEffectContext context) {
            if (inner != null) inner.play(context);
            return SchedulingFunctionsKt.delayedFuture((float) (length.resolveDouble(context.getRuntime()) * pace));
        }
    }

    static void impact(String move, PokemonEntity user, PokemonEntity victim, boolean withUser) {
        Split s = split(move, user);
        if (s != null && !s.impact().getTimeline().isEmpty()) run(s.impact(), move, user, victim, withUser, runtime(move, user, victim));
    }

    static void generic(String move, PokemonEntity user, PokemonEntity target, boolean lands, double later, @Nullable BattleMove look) {
        ActionEffectTimeline t = ActionEffects.INSTANCE.getActionEffects().get(GENERIC);
        if (t == null) return;
        MoLangRuntime runtime = runtime(move, user, target);
        if (!lands) runtime.getEnvironment().query.addFunction("missed", params -> DoubleValue.ONE);
        t = BattleMoves.later(MoveSounds.hasHitSound(move, "") ? BattleMoves.withoutSounds(t) : t, later);
        MoveTemplate template = Moves.getByName(move);
        run(look == null || template == null ? t : BattleMoves.typed(t, template, look), move, user, target, true, runtime);
    }

    static @Nullable ActionEffectTimeline generic(String move, double later, @Nullable BattleMove look) {
        ActionEffectTimeline t = ActionEffects.INSTANCE.getActionEffects().get(GENERIC);
        MoveTemplate template = Moves.getByName(move);
        if (t == null) return null;
        t = BattleMoves.later(t, later);
        return look == null || template == null ? t : BattleMoves.typed(t, template, look);
    }

    static void whole(ActionEffectTimeline timeline, String move, PokemonEntity user, List<PokemonEntity> targets) {
        MoLangRuntime runtime = runtime(move, user, targets.getFirst());
        run(timeline, move, user, new TargetsProvider(targets), true, runtime);
    }

    static double reaches(ActionEffectTimeline timeline, String move, PokemonEntity user, PokemonEntity target) {
        return waits(cut(timeline), runtime(move, user, target));
    }

    static void gathering(String move, PokemonEntity user, PokemonEntity target, boolean acts, double seconds) {
        ActionEffectTimeline t = ActionEffects.INSTANCE.getActionEffects().get(GENERIC);
        if (t != null) {
            run(BattleMoves.gathering(t, user, acts, seconds), move, user, target, true, runtime(move, user, target));
        }
    }

    private static void run(ActionEffectTimeline timeline, String move, PokemonEntity user, PokemonEntity target, boolean withUser,
            MoLangRuntime runtime) {
        run(timeline, move, user, new TargetsProvider(target), withUser, runtime);
    }

    private static void run(ActionEffectTimeline timeline, String move, PokemonEntity user, TargetsProvider targets, boolean withUser,
            MoLangRuntime runtime) {
        if (timeline.getTimeline().isEmpty()) return;
        try {
            List<Object> providers = new ArrayList<>();
            if (withUser) providers.add(new UsersProvider(user));
            providers.add(targets);
            timeline.run(
                    new ActionEffectContext(timeline, new HashSet<>(), providers, runtime, false, false, new ArrayList<>(), user.level()));
        } catch (RuntimeException | LinkageError e) {
            if (FAILED.add(move)) RaidDenPlus.LOGGER.warn("Mega fight: Cobblemon's animation for {} couldn't run", move, e);
        }
    }

    private static MoLangRuntime runtime(String move, PokemonEntity user, PokemonEntity target) {
        MoLangRuntime runtime = new MoLangRuntime();
        QueryStruct query = runtime.getEnvironment().query;
        MoLangFunctions.INSTANCE.addStandardFunctions(query);
        MoveTemplate template = Moves.getByName(move);
        if (template != null) query.addFunction("move", params -> template.getStruct());
        query.addFunction("user", params -> user.getStruct());
        query.addFunction("target", params -> target.getStruct());
        query.addFunction("missed", params -> DoubleValue.ZERO);
        query.addFunction("failed", params -> DoubleValue.ZERO);
        query.addFunction("hurt", params -> DoubleValue.ONE);
        query.addFunction("hit_count", params -> DoubleValue.ONE);
        query.addFunction("target_fainted", params -> DoubleValue.ZERO);
        return runtime;
    }
}
