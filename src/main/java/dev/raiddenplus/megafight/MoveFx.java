package dev.raiddenplus.megafight;

import com.bedrockk.molang.runtime.MoLangRuntime;
import com.bedrockk.molang.runtime.struct.QueryStruct;
import com.bedrockk.molang.runtime.value.DoubleValue;
import com.cobblemon.mod.common.api.molang.ExpressionLike;
import com.cobblemon.mod.common.api.molang.MoLangFunctions;
import com.cobblemon.mod.common.api.moves.MoveTemplate;
import com.cobblemon.mod.common.api.moves.Moves;
import com.cobblemon.mod.common.api.moves.animations.*;
import com.cobblemon.mod.common.api.moves.animations.keyframes.*;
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
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

final class MoveFx {
    record Split(List<ActionEffectKeyframe> windUp, ActionEffectTimeline impact, ActionEffectTimeline source, boolean hasAnimation) {}

    private static final double MIN_DURATION_SCALE = 0.25;
    private static final double LINE_TRAVEL_SECONDS = 0.1;
    private static final ResourceLocation GENERIC_MOVE = cobblemon("generic_move");
    private static final Set<String> NOT_MOVE_FOLDERS = Set.of("statuses", "activates", "damages", "misc", "npc", "starts");

    private record LoadedAnimations(Object loadedFrom, Map<ResourceLocation, ActionEffectTimeline> moves,
            Set<ActionEffectTimeline> notMoves) {}

    private static volatile LoadedAnimations loadedAnimations = new LoadedAnimations(new Object(), Map.of(), Set.of());
    private static final Map<ActionEffectTimeline, Split> SPLIT_ANIMATIONS = new ConcurrentHashMap<>();
    private static final Set<String> FAILED_MOVES = ConcurrentHashMap.newKeySet();

    private MoveFx() {}

    private static ResourceLocation cobblemon(String path) {
        return ResourceLocation.fromNamespaceAndPath("cobblemon", path);
    }

    private static @Nullable ActionEffectTimeline getGenericAnimation() {
        return ActionEffects.INSTANCE.getActionEffects().get(GENERIC_MOVE);
    }

    private static @Nullable ActionEffectTimeline getOurAnimation(String path) {
        try {
            return ActionEffects.INSTANCE.getActionEffects().get(RaidDenPlus.id(path));
        } catch (RuntimeException | LinkageError e) {
            return null;
        }
    }

    static @Nullable ActionEffectTimeline getPlacedAnimation(String move, @Nullable PokemonEntity user) {
        String id = move.toLowerCase(Locale.ROOT);
        if (KeptAnims.get(id).asIs()) return getOwnAnimation(id, user);
        return getOurAnimation("area_" + id);
    }

    static @Nullable ActionEffectTimeline getAnimation(String move, @Nullable PokemonEntity user) {
        ZaMoves.Move zaMove = ZaMoves.get(move);
        if (zaMove != null && AreaMoves.isAreaMove(zaMove)) return getPlacedAnimation(move, user);
        String id = move.toLowerCase(Locale.ROOT);
        ActionEffectTimeline timedAnimation = null;
        if (KeptAnims.get(id).timed()) timedAnimation = getOurAnimation("timed_" + id);
        if (timedAnimation == null) return getOwnAnimation(move, user);
        return timedAnimation;
    }

    static boolean usesOnlyZaEffect(String move, PokemonEntity user) {
        return getAnimation(move, user) == null;
    }

    // Addons can have these under their own name so check just the path as well
    static @Nullable ActionEffectTimeline getOwnAnimation(String move, @Nullable PokemonEntity user) {
        return getSpeciesAnimation(move, user == null ? null : user.getPokemon().getSpecies().getResourceIdentifier().getPath()
                .toLowerCase(Locale.ROOT));
    }

    static @Nullable ActionEffectTimeline getSpeciesAnimation(String move, @Nullable String species) {
        try {
            Map<ResourceLocation, ActionEffectTimeline> animations = getLoadedAnimations().moves;
            List<String> names = new ArrayList<>();
            String id = move.toLowerCase(Locale.ROOT);
            if (species != null) names.add(id + "_" + species);
            names.add(id);
            for (String name : names) if (animations.get(cobblemon(name)) instanceof ActionEffectTimeline timeline) return timeline;
            for (String name : names) {
                for (Map.Entry<ResourceLocation, ActionEffectTimeline> entry : animations.entrySet()) {
                    if (entry.getKey().getPath().equals(name)) return entry.getValue();
                }
            }
            return null;
        } catch (RuntimeException | LinkageError e) {
            return null;
        }
    }

    static boolean isNotForMoves(ActionEffectTimeline timeline) {
        return timeline == getGenericAnimation() || getLoadedAnimations().notMoves.contains(timeline);
    }

    // Cobblemon only keeps one animation per file name. If a status took the place of a move's then it has to be read again
    private static LoadedAnimations getLoadedAnimations() {
        MinecraftServer server = DistributionUtilsKt.server();
        Map<ResourceLocation, ActionEffectTimeline> everything = ActionEffects.INSTANCE.getActionEffects();
        if (server == null) return new LoadedAnimations(everything, everything, Set.of());

        ResourceManager packs = server.getResourceManager();
        LoadedAnimations previous = loadedAnimations;
        if (previous.loadedFrom == packs) return previous;
        Map<ResourceLocation, ActionEffectTimeline> moves = new HashMap<>(everything);
        Set<ActionEffectTimeline> notMoves = Collections.newSetFromMap(new IdentityHashMap<>());
        Map<ResourceLocation, ResourceLocation> files = new HashMap<>();
        Set<ResourceLocation> replaced = new HashSet<>();
        for (ResourceLocation file : packs.listResources("action_effects", path -> path.getPath().endsWith(".json")).keySet()) {
            String[] folders = file.getPath().split("/");
            String name = folders[folders.length - 1];
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath(file.getNamespace(), name.substring(0, name.length() - 5));
            if (folders.length > 2 && NOT_MOVE_FOLDERS.contains(folders[1])) replaced.add(id);
            else files.put(id, file);
        }

        for (ResourceLocation id : replaced) {
            ActionEffectTimeline timeline = moves.remove(id);
            if (timeline != null) notMoves.add(timeline);
            ResourceLocation file = files.get(id);
            if (file == null) continue;
            try (Reader reader = packs.openAsReader(file)) {
                moves.put(id, ActionEffects.INSTANCE.getGson().fromJson(reader, ActionEffectTimeline.class));
            } catch (IOException | RuntimeException e) {
                RaidDenPlus.LOGGER.warn("Couldn't read a move's animation, {}", file, e);
            }
        }
        return loadedAnimations = new LoadedAnimations(packs, moves, notMoves);
    }

    private static @Nullable Split getSplit(String move, PokemonEntity user) {
        ActionEffectTimeline timeline = getAnimation(move, user);
        if (timeline == null) return null;
        // Cobblemon's sounds would play over ours
        boolean hasOurSounds = ZaMoves.get(move) != null;
        return SPLIT_ANIMATIONS.computeIfAbsent(timeline, animation -> {
            Split split = splitAtImpact(animation);
            if (!hasOurSounds) return split;
            return new Split(BattleMoves.withoutSounds(split.windUp), BattleMoves.withoutSounds(split.impact), split.source,
                    split.hasAnimation);
        });
    }

    private static Split splitAtImpact(ActionEffectTimeline timeline) {
        List<ActionEffectKeyframe> keyframes = timeline.getTimeline();
        int impactIndex = 0;
        while (impactIndex < keyframes.size() && !reachesTarget(keyframes.get(impactIndex))) impactIndex++;
        List<ActionEffectKeyframe> windUp = List.copyOf(keyframes.subList(0, impactIndex));
        return new Split(windUp, new ActionEffectTimeline(new ArrayList<>(keyframes.subList(impactIndex, keyframes.size())),
                timeline.getCondition()), timeline, windUp.stream()
                .anyMatch(keyframe -> keyframe instanceof AnimationActionEffectKeyframe));
    }

    private static boolean reachesTarget(ActionEffectKeyframe keyframe) {
        if (keyframe instanceof RemoveHoldsActionEffectKeyframe) return true;
        if (keyframe instanceof EntityConditionalActionEffectKeyframe conditional && !(keyframe instanceof AnimationActionEffectKeyframe)
                && isForTarget(conditional)) {
            return true;
        }
        if (keyframe instanceof SequenceActionEffectKeyframe sequence && sequence.getKeyframes().stream().anyMatch(MoveFx::reachesTarget)) {
            return true;
        }
        return keyframe instanceof ParallelActionEffectKeyframe parallel
                && parallel.getKeyframes().stream().anyMatch(MoveFx::reachesTarget);
    }

    private static boolean isForTarget(EntityConditionalActionEffectKeyframe keyframe) {
        return keyframe.getEntityCondition() != null && keyframe.getEntityCondition().toString().replace(" ", "")
                .contains("is_user==false");
    }

    private static double getImpactSeconds(MoveAction action, PokemonEntity target) {
        PokemonEntity user = action.user.entity;
        double chargeSeconds = action.isBigMove ? 0 : action.originalWindup / 20.0;
        double centreDistance = Math.hypot(target.getX() - user.getX(), target.getZ() - user.getZ());
        double gap = Math.max(0, centreDistance - (user.getBbWidth() + target.getBbWidth()) / 2);
        if (action.placement == MoveAction.Placement.LINE) return chargeSeconds + LINE_TRAVEL_SECONDS;
        if (action.placement == MoveAction.Placement.FLYING) {
            for (ZaMoves.Attack attack : action.move.attacks) {
                for (ZaMoves.Bullet bullet : attack.bullets()) if (bullet.velocity() > 0) return chargeSeconds + gap / bullet.velocity();
            }
            return chargeSeconds;
        }

        if (action.move.origin == ZaMoves.ORIGIN_RUSH) {
            return chargeSeconds + Math.min(Footwork.LUNGE_MAX_TICKS, Math.ceil(gap / Footwork.LUNGE_SPEED))
                / 20.0;
        }
        return chargeSeconds;
    }

    static boolean playWindUp(MoveAction action, PokemonEntity target) {
        Split split = getSplit(action.move.id, action.user.entity);
        if (split == null) return false;
        if (split.windUp.isEmpty()) return split.hasAnimation;

        MoLangRuntime runtime = createRuntime(action.move.id, action.user.entity, target);
        double windUpSeconds = getWindUpSeconds(split, runtime);
        double impactSeconds = getImpactSeconds(action, target);
        double durationScale;
        if (windUpSeconds <= impactSeconds || windUpSeconds <= 0) durationScale = 1;
        else durationScale = Math.max(MIN_DURATION_SCALE, impactSeconds / windUpSeconds);
        if (action.windupSwapped && windUpSeconds > 0) {
            durationScale = (action.scaleToWindup(action.timelineStartTick + windUpSeconds * durationScale * 20)
                    - action.scaleToWindup(action.timelineStartTick)) / 20 / windUpSeconds;
        }

        List<ActionEffectKeyframe> scaledKeyframes = new ArrayList<>();
        for (ActionEffectKeyframe keyframe : split.windUp) {
            ExpressionLike delay = getDelay(keyframe);
            ActionEffectKeyframe scaled;
            if (durationScale == 1 || delay == null) {
                scaled = keyframe;
            } else {
                scaled = new ScaledKeyframe(keyframe instanceof PauseActionEffectKeyframe ? null : keyframe, delay, durationScale);
            }
            scaledKeyframes.add(scaled);
        }

        run(new ActionEffectTimeline(scaledKeyframes, split.source.getCondition()), action.move.id, action.user.entity,
                new TargetsProvider(target), true, runtime);
        return split.hasAnimation;
    }

    static double getHeadStartSeconds(MoveAction action, PokemonEntity target) {
        Split split = getSplit(action.move.id, action.user.entity);
        if (split == null) return 0;
        return Math.max(0, getImpactSeconds(action, target)
                - getWindUpSeconds(split, createRuntime(action.move.id, action.user.entity, target)));
    }

    static double getMinWindUpSeconds(ActionEffectTimeline timeline) {
        return getWindUpSeconds(splitAtImpact(timeline), new MoLangRuntime())
                * MIN_DURATION_SCALE;
    }

    private static double getWindUpSeconds(Split split, MoLangRuntime runtime) {
        double seconds = 0;
        try {
            for (ActionEffectKeyframe keyframe : split.windUp) {
                if (getDelay(keyframe) instanceof ExpressionLike delay) seconds += delay.resolveDouble(runtime);
            }
        } catch (RuntimeException e) {
            return 0;
        }
        return seconds;
    }

    private static @Nullable ExpressionLike getDelay(ActionEffectKeyframe keyframe) {
        if (keyframe instanceof PauseActionEffectKeyframe pause) return pause.getPause();
        if (keyframe instanceof AnimationActionEffectKeyframe animation) return animation.getDelay();
        return null;
    }

    // Waits longer or shorter than the keyframe says so the move hits when it should
    private record ScaledKeyframe(@Nullable ActionEffectKeyframe inner, ExpressionLike length,
            double durationScale) implements ActionEffectKeyframe {
        @Override
        public CompletableFuture<Unit> play(ActionEffectContext context) {
            if (inner != null) inner.play(context);
            return SchedulingFunctionsKt.delayedFuture((float) (length.resolveDouble(context.getRuntime()) * durationScale));
        }
    }

    static void playImpact(String move, PokemonEntity user, PokemonEntity victim, boolean withUser) {
        Split split = getSplit(move, user);
        if (split != null && !split.impact.getTimeline().isEmpty()) {
            run(split.impact, move, user, new TargetsProvider(victim), withUser, createRuntime(move, user, victim));
        }
    }

    static void playGeneric(String move, PokemonEntity user, PokemonEntity target, boolean hits, double delaySeconds,
            @Nullable BattleMove look) {
        ActionEffectTimeline timeline = getGenericAnimation();
        if (timeline == null) return;
        MoLangRuntime runtime = createRuntime(move, user, target);
        if (!hits) runtime.getEnvironment().query.addFunction("missed", params -> DoubleValue.ONE);
        timeline = applyLook(MoveSounds.hasHitSound(move, "") ? BattleMoves.withoutSounds(timeline) : timeline, move, delaySeconds, look);
        run(timeline, move, user, new TargetsProvider(target), true, runtime);
    }

    static @Nullable ActionEffectTimeline createGeneric(String move, double delaySeconds, @Nullable BattleMove look) {
        ActionEffectTimeline timeline = getGenericAnimation();
        if (timeline == null) return null;
        return applyLook(timeline, move, delaySeconds, look);
    }

    private static ActionEffectTimeline applyLook(ActionEffectTimeline timeline, String move, double delaySeconds,
            @Nullable BattleMove look) {
        MoveTemplate template = Moves.getByName(move);
        timeline = BattleMoves.delayTimeline(timeline, delaySeconds);
        if (look == null || template == null) return timeline;
        return BattleMoves.withLookType(timeline, template, look);
    }

    static void playWhole(ActionEffectTimeline timeline, String move, PokemonEntity user, List<PokemonEntity> targets) {
        run(timeline, move, user, new TargetsProvider(targets), true, createRuntime(move, user, targets.getFirst()));
    }

    static double getSecondsToTarget(ActionEffectTimeline timeline, String move, PokemonEntity user, PokemonEntity target) {
        return getWindUpSeconds(splitAtImpact(timeline), createRuntime(move, user, target));
    }

    static void playGathering(String move, PokemonEntity user, PokemonEntity target, boolean isActing, double seconds) {
        ActionEffectTimeline timeline = getGenericAnimation();
        if (timeline == null) return;
        run(BattleMoves.createGatherTimeline(timeline, user, isActing, seconds), move, user, new TargetsProvider(target), true,
                createRuntime(move, user, target));
    }

    private static void run(ActionEffectTimeline timeline, String move, PokemonEntity user, TargetsProvider targets, boolean withUser,
            MoLangRuntime runtime) {
        if (timeline.getTimeline().isEmpty()) return;
        try {
            List<Object> providers = new ArrayList<>();
            if (withUser) providers.add(new UsersProvider(user));
            providers.add(targets);
            timeline.run(new ActionEffectContext(timeline, new HashSet<>(), providers, runtime, false, false, new ArrayList<>(),
                    user.level()));
        } catch (RuntimeException | LinkageError e) {
            if (FAILED_MOVES.add(move)) RaidDenPlus.LOGGER.warn("Mega fight: Cobblemon's animation for {} couldn't run", move, e);
        }
    }

    private static MoLangRuntime createRuntime(String move, PokemonEntity user, PokemonEntity target) {
        MoLangRuntime runtime = new MoLangRuntime();
        QueryStruct query = runtime.getEnvironment().query;
        MoLangFunctions.INSTANCE.addStandardFunctions(query);
        MoveTemplate template = Moves.getByName(move);
        if (template != null) query.addFunction("move", params -> template.getStruct());
        query.addFunction("user", params -> user.getStruct());
        query.addFunction("target", params -> target.getStruct());
        for (String zeroQuery : List.of("missed", "failed", "target_fainted")) query.addFunction(zeroQuery, params -> DoubleValue.ZERO);
        for (String oneQuery : List.of("hurt", "hit_count")) query.addFunction(oneQuery, params -> DoubleValue.ONE);
        return runtime;
    }
}
