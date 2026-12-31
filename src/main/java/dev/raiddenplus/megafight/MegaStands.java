package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.*;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.*;
import com.cobblemon.mod.common.client.render.models.blockbench.pose.Pose;
import com.cobblemon.mod.common.client.render.models.blockbench.quirk.*;
import com.cobblemon.mod.common.client.render.models.blockbench.repository.RenderContext;
import com.cobblemon.mod.common.entity.PoseType;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.*;

public final class MegaStands {
    private static final List<String> FILES = List.of("raid_den_plus_stands_1", "raid_den_plus_stands_2", "raid_den_plus_stands_3",
            "raid_den_plus_stands_4");
    // Idles in this file have moves that start and end on them
    private static final String MATCHING_FILE = "raid_den_plus_stands_4";
    private static final Set<String> HANGING = Set.of("sharpedo_mega_stand", "gyarados_mega_stand");
    private static final Set<PoseType> STANDING_POSES = EnumSet.of(PoseType.STAND, PoseType.NONE, PoseType.HOVER, PoseType.PORTRAIT,
            PoseType.PROFILE);
    private static final Map<String, Float> HEAD_SCALES = Map.of("gyarados_mega_stand", 1.15f);
    private static final float BLEND_SECONDS = 0.3f;

    private static final Set<PosableModel> WRAPPED_MODELS = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Map<PosableState, StandState> STAND_STATES = new WeakHashMap<>();

    private enum PoseKind { STAND, WALK, FLY, FLOAT, SWIM }

    private static final class StandState {
        final PosableModel model;
        final String species;
        final Set<String> aspects;
        @Nullable BedrockAnimation standAnimation;
        @Nullable BedrockAnimation walkAnimation;
        boolean isHanging;
        boolean hasMatchingMoves;
        @Nullable BedrockAnimation movingIdle;
        float headScale = 1;
        float blend;
        float lastSeconds = Float.NEGATIVE_INFINITY;

        StandState(PosableModel model, String species, Set<String> aspects) {
            this.model = model;
            this.species = species;
            this.aspects = Set.copyOf(aspects);
        }

        void findAnimations() {
            if (!MegaFightAnims.isMega(aspects)) return;
            List<String> groups = MegaFightAnims.getGroups(species, aspects);
            for (String file : FILES) {
                String name = MegaActs.findClip(file, groups, true, List.of("stand"));
                standAnimation = findAnimation(file, name);
                walkAnimation = findAnimation(file, MegaActs.findClip(file, groups, true, List.of("walk")));
                if (standAnimation != null) {
                    isHanging = HANGING.contains(name);
                    headScale = HEAD_SCALES.getOrDefault(name, 1f);
                }
                hasMatchingMoves = standAnimation != null && file.equals(MATCHING_FILE);
                if (standAnimation != null || walkAnimation != null) return;
            }
        }

        private @Nullable BedrockAnimation findAnimation(String file, @Nullable String name) {
            BedrockAnimation animation = name == null ? null : MegaCries.findClip(file, name);
            if (animation != null && MegaCries.fits(model, animation, name)) return animation;
            return null;
        }

        @Nullable
        BedrockAnimation getAnimation(PoseKind kind) {
            boolean isUsed = switch (kind) {
                case STAND, WALK -> true;
                case FLY -> isHanging || hasMatchingMoves;
                case FLOAT, SWIM -> hasMatchingMoves;
            };
            if (!isUsed) return null;
            return kind == PoseKind.STAND || kind == PoseKind.FLOAT ? standAnimation : walkAnimation;
        }
    }

    private MegaStands() {}

    public static void update(PosableModel model, PosableState state) {
        Entity entity = MegaFightAnims.getEntity(state);
        Pokemon pokemon = entity instanceof PokemonEntity pokemonEntity ? pokemonEntity.getPokemon() : null;
        String species = null;
        if (pokemon != null) species = pokemon.getSpecies().getResourceIdentifier().getPath();
        else if (entity == null) species = MegaCries.getSpecies(state);
        if (species == null) return;
        Set<String> aspects = pokemon == null ? state.getCurrentAspects() : pokemon.getAspects();
        StandState standState = STAND_STATES.get(state);
        if (standState == null || standState.model != model || !standState.species.equals(species) || !standState.aspects.equals(aspects)) {
            STAND_STATES.put(state, standState = new StandState(model, species, aspects));
            standState.findAnimations();
        }

        if (standState.standAnimation == null && standState.walkAnimation == null) return;
        if (WRAPPED_MODELS.add(model)) wrapPoses(model, state);
        float seconds = state.getAnimationSeconds();
        float elapsed = seconds - standState.lastSeconds;
        // Models have their own animations for being ridden
        float targetBlend = 1;
        if (entity != null && entity.isVehicle() && !(standState.isHanging && isGrounded(entity))) targetBlend = 0;
        if (elapsed < -0.1f || elapsed > 0.5f) standState.blend = targetBlend;
        else if (elapsed > 0) {
            standState.blend = Mth.clamp(standState.blend + Math.copySign(elapsed / BLEND_SECONDS, targetBlend - 0.5f), 0, 1);
        }
        if (elapsed < -0.1f || elapsed > 0) standState.lastSeconds = seconds;
        matchFraming(model, state);
    }

    private static boolean isGrounded(Entity entity) {
        return entity instanceof PokemonEntity pokemonEntity && pokemonEntity.getCurrentPoseType() != PoseType.FLY
                && pokemonEntity.getCurrentPoseType() != PoseType.HOVER;
    }

    static boolean isHanging(PosableState state) {
        StandState standState = STAND_STATES.get(state);
        return standState != null && standState.isHanging && standState.blend > 0;
    }

    // Gets a Mega's idle if its moves start and end on it, null if they don't
    public static @Nullable BedrockAnimation getMatchingIdle(PosableModel model, PosableState state) {
        StandState standState = STAND_STATES.get(state);
        if (standState == null || !standState.hasMatchingMoves || standState.model != model || standState.blend <= 0) return null;
        return standState.standAnimation;
    }

    static @Nullable BedrockAnimation getMovingIdle(PosableState state) {
        return STAND_STATES.get(state) instanceof StandState standState ? standState.movingIdle : null;
    }

    public static void scaleHead(PosableModel model, PosableState state) {
        StandState standState = STAND_STATES.get(state);
        if (standState == null || standState.headScale == 1 || standState.model != model
                || !(model.getRelevantPartsByName().get("head") instanceof ModelPart head)
                || model.getContext().request(RenderContext.Companion.getRENDER_STATE()) != RenderContext.RenderState.WORLD) {
            return;
        }
        head.xScale *= standState.headScale;
        head.yScale *= standState.headScale;
        head.zScale *= standState.headScale;
    }

    static PoseAnimation getOriginal(PoseAnimation animation) {
        return animation instanceof WrappedAnimation wrapped ? wrapped.original : animation;
    }

    // Models are shared, this only happens once for all the Pokemon using it
    private static void wrapPoses(PosableModel model, PosableState state) {
        for (Pose pose : model.getPoses().values()) {
            Set<PoseType> types = pose.getPoseTypes();
            PoseKind kind = getKind(types);
            if (types.contains(PoseType.SLEEP) || kind == null) continue;
            PoseAnimation[] animations = pose.getAnimations();
            if (animations.getClass().getComponentType() != PoseAnimation.class) continue;
            if (!types.contains(PoseType.PORTRAIT) && !types.contains(PoseType.PROFILE)
                    && Arrays.stream(animations).anyMatch(MegaStands::isSwimming)) {
                continue;
            }
            boolean isFirst = true;
            for (int i = 0; i < animations.length; i++) {
                if (animations[i].getLabels().contains("look")) continue;
                animations[i] = new WrappedAnimation(animations[i], isFirst, kind);
                isFirst = false;
            }
            ModelQuirk<?>[] quirks = pose.getQuirks();
            if (isFirst || quirks.getClass().getComponentType() != ModelQuirk.class) continue;
            for (int i = 0; i < quirks.length; i++) {
                if (!isBlink(quirks[i], state)) quirks[i] = new PausedQuirk(quirks[i], kind);
            }
        }
    }

    private static @Nullable PoseKind getKind(Set<PoseType> types) {
        if (types.stream().anyMatch(STANDING_POSES::contains)) return PoseKind.STAND;
        if (types.contains(PoseType.WALK)) return PoseKind.WALK;
        if (types.contains(PoseType.FLY)) return PoseKind.FLY;
        if (types.contains(PoseType.FLOAT)) return PoseKind.FLOAT;
        return types.contains(PoseType.SWIM) ? PoseKind.SWIM : null;
    }

    private static boolean isSwimming(PoseAnimation poseAnimation) {
        if (!(poseAnimation instanceof BedrockPoseAnimation animation)) return false;
        String name = getName(animation.getAnimation());
        return !name.startsWith("ride_") && (name.contains("water") || name.contains("swim"));
    }

    private static String getName(BedrockAnimation animation) {
        return animation.getName().substring(animation.getName().lastIndexOf('.') + 1);
    }

    private static boolean isBlink(ModelQuirk<?> quirk, PosableState state) {
        if (!(quirk instanceof SimpleQuirk simple)) return false;
        try {
            for (ActiveAnimation active : simple.getAnimations().invoke(state)) {
                ActiveAnimation inner = active;
                if (active instanceof PrimaryAnimation primary) inner = primary.getAnimation();
                if (!(inner instanceof BedrockActiveAnimation bedrock) || !getName(bedrock.getAnimation()).contains("blink")) return false;
            }
            return true;
        } catch (RuntimeException | LinkageError error) {
            return false;
        }
    }

    private static float getBlend(PosableState state, PoseKind kind) {
        StandState standState = STAND_STATES.get(state);
        if (standState == null || standState.getAnimation(kind) == null) return 0;
        return Mth.sin(standState.blend * Mth.HALF_PI);
    }

    private static final class WrappedAnimation extends PoseAnimation {
        private final PoseAnimation original;
        private final boolean isPrimary;
        private final PoseKind kind;
        private final Map<BedrockAnimation, Boolean> separateBones = new WeakHashMap<>();
        private final Map<BedrockAnimation, float[][]> framings = new WeakHashMap<>();

        WrappedAnimation(PoseAnimation original, boolean isPrimary, PoseKind kind) {
            this.original = original;
            this.isPrimary = isPrimary;
            this.kind = kind;
            setLabels(original.getLabels());
        }

        @Override
        protected void setupAnim(RenderContext context, PosableModel model, PosableState state, float limbSwing, float limbSwingAmount,
                float ageInTicks, float headYaw, float headPitch, float intensity) {
            float blend = getBlend(state, kind);
            BedrockAnimation animation = blend > 0 ? STAND_STATES.get(state).getAnimation(kind) : null;
            float originalShare;
            if (animation != null && sharesNoBones(animation)) originalShare = 1;
            else originalShare = 1 - blend;
            if (originalShare > 0) {
                original.apply(context, model, state, limbSwing, limbSwingAmount, ageInTicks, headYaw, headPitch,
                        intensity * originalShare);
            }
            if (isPrimary && STAND_STATES.get(state) instanceof StandState standState) standState.movingIdle = animation;
            if (animation != null && isPrimary) {
                animation.run(model, state, state.getAnimationSeconds(), limbSwing, limbSwingAmount, ageInTicks, intensity * blend);
            }
        }

        @Override
        public void applyEffects(@Nullable Entity entity, PosableState state, float previousSeconds, float seconds) {
            if (original.getCondition().invoke(state)) original.applyEffects(entity, state, previousSeconds, seconds);
        }

        // If they don't move any of the same bones they can both play
        private boolean sharesNoBones(BedrockAnimation animation) {
            return separateBones.computeIfAbsent(animation, key -> original instanceof BedrockPoseAnimation originalAnimation
                    && Collections.disjoint(originalAnimation.getAnimation().getBoneTimelines().keySet(), key.getBoneTimelines().keySet()));
        }
    }

    private static final class PausedQuirk extends ModelQuirk<QuirkData> {
        private final ModelQuirk<?> original;
        private final PoseKind kind;

        PausedQuirk(ModelQuirk<?> original, PoseKind kind) {
            this.original = original;
            this.kind = kind;
        }

        @Override
        public QuirkData createData() {
            return new QuirkData() {
                private @Nullable QuirkData originalData;

                @Override
                public void run(RenderContext context, PosableModel model, PosableState state, float limbSwing, float limbSwingAmount,
                        float ageInTicks, float headYaw, float headPitch, float intensity) {
                    if (getBlend(state, kind) > 0) return;
                    if (originalData != null) state.getQuirks().put(original, originalData);
                    original.apply(context, model, state, limbSwing, limbSwingAmount, ageInTicks, headYaw, headPitch, intensity);
                    originalData = state.getQuirks().get(original);
                }
            };
        }

        @Override protected void apply(RenderContext context, PosableState state, QuirkData data) {}
    }

    // Portraits and menus are framed for the model's own idle so ours has to line up with it
    private static void matchFraming(PosableModel model, PosableState state) {
        Object renderState;
        try {
            renderState = model.getContext().request(RenderContext.Companion.getRENDER_STATE());
        } catch (RuntimeException error) {
            return;
        }

        if (renderState != null && renderState != RenderContext.RenderState.PROFILE
                || !((Object) model.getRootPart() instanceof ModelPart root)) {
            return;
        }

        Pose pose = state.getCurrentPose() == null ? null : model.getPoses().get(state.getCurrentPose());
        if (pose == null) return;
        for (PoseAnimation animation : pose.getAnimations()) {
            if (!(animation instanceof WrappedAnimation wrapped) || !wrapped.isPrimary
                    || getBlend(state, wrapped.kind) <= 0) {
                continue;
            }
            BedrockAnimation bedrock = STAND_STATES.get(state).getAnimation(wrapped.kind);
            float[][] framings = wrapped.framings.computeIfAbsent(bedrock, key -> new float[2][]);
            int framingIndex = renderState == null ? 1 : 0;
            if (framings[framingIndex] == null) {
                framings[framingIndex] = computeFraming(framingIndex == 1, model, state, root, pose, bedrock);
            }
            float[] framing = framings[framingIndex];
            root.x += framing[0];
            root.y += framing[1];
            root.z += framing[2];
            root.xScale *= framing[3];
            root.yScale *= framing[3];
            root.zScale *= framing[3];
            return;
        }
    }

    private static float[] computeFraming(boolean isPortrait, PosableModel model, PosableState state, ModelPart root, Pose pose,
            BedrockAnimation bedrock) {
        bedrock.run(model, state, 0, 0, 0, 0, 1);
        Box ourBox = new Box(root, isPortrait);
        model.setDefault();
        for (PoseAnimation poseAnimation : pose.getAnimations()) {
            if (getOriginal(poseAnimation) instanceof BedrockPoseAnimation animation && animation.getCondition().invoke(state)) {
                animation.getAnimation().run(model, state, 0, 0, 0, 0, 1);
            }
        }

        Box originalBox = new Box(root, isPortrait);
        model.setDefault();
        if (ourBox.isEmpty() || originalBox.isEmpty()) return new float[]{0, 0, 0, 1};
        float scale = isPortrait ? 1 : originalBox.getSize() / ourBox.getSize();
        if (scale > 0.95f) scale = 1;
        float[] rootPos = {root.x, root.y, root.z};
        float[] framing = {0, 0, 0, scale};
        for (int axis = 0; axis < 3; axis++) {
            framing[axis] = originalBox.getCentre(axis) - rootPos[axis] - scale * (ourBox.getCentre(axis) - rootPos[axis]);
        }
        return framing;
    }

    // Menus turn them 35 degrees either way and that gets measured as well
    private static final class Box {
        private static final float COS = Mth.cos(35 * Mth.DEG_TO_RAD);
        private static final float SIN = Mth.sin(35 * Mth.DEG_TO_RAD);
        private final float[] min = new float[5], max = new float[5];

        Box(ModelPart root, boolean onlyHead) {
            if (onlyHead && (measure(root, "/head") || measure(root, "/jaw"))) return;
            measure(root, "");
        }

        private boolean measure(ModelPart root, String part) {
            Arrays.fill(min, Float.POSITIVE_INFINITY);
            Arrays.fill(max, Float.NEGATIVE_INFINITY);
            Vector3f corner = new Vector3f();
            root.visit(new PoseStack(), (pose, path, index, cube) -> {
                if (!path.endsWith(part)) return;
                for (int cornerIndex = 0; cornerIndex < 8; cornerIndex++) {
                    float cubeX = (cornerIndex & 1) == 0 ? cube.minX : cube.maxX;
                    float cubeY = (cornerIndex & 2) == 0 ? cube.minY : cube.maxY;
                    float cubeZ = (cornerIndex & 4) == 0 ? cube.minZ : cube.maxZ;
                    corner.set(cubeX, cubeY, cubeZ).div(16);
                    pose.pose().transformPosition(corner).mul(16);
                    float[] values = {corner.x, corner.y, corner.z, corner.x * COS - corner.z * SIN, corner.x * COS + corner.z * SIN};
                    for (int axis = 0; axis < 5; axis++) {
                        min[axis] = Math.min(min[axis], values[axis]);
                        max[axis] = Math.max(max[axis], values[axis]);
                    }
                }
            });
            return !isEmpty();
        }

        boolean isEmpty() { return min[0] > max[0]; }
        float getCentre(int axis) { return (min[axis] + max[axis]) / 2; }
        float getSize() { return Math.max(max[1] - min[1], Math.max(max[3] - min[3], max[4] - min[4])); }
    }
}
