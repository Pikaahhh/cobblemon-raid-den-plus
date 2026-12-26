package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.ActiveAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.PoseAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.PrimaryAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.BedrockActiveAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.BedrockAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.BedrockPoseAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.pose.Pose;
import com.cobblemon.mod.common.client.render.models.blockbench.quirk.ModelQuirk;
import com.cobblemon.mod.common.client.render.models.blockbench.quirk.QuirkData;
import com.cobblemon.mod.common.client.render.models.blockbench.quirk.SimpleQuirk;
import com.cobblemon.mod.common.client.render.models.blockbench.repository.RenderContext;
import com.cobblemon.mod.common.entity.PoseType;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/** Idle and movement animations from Legends Z-A for the Megas that have them here. */
public final class MegaStands {
    private static final List<String> FILES = List.of("raid_den_plus_stands_1", "raid_den_plus_stands_2");
    private static final Set<String> HANG = Set.of("sharpedo_mega_stand", "gyarados_mega_stand");
    private static final Set<PoseType> STANDS = EnumSet.of(PoseType.STAND, PoseType.NONE, PoseType.HOVER, PoseType.PORTRAIT,
            PoseType.PROFILE);
    private static final Map<String, Float> HEADS = Map.of("gyarados_mega_stand", 1.15f);
    private static final float OVER = 0.3f;

    private static final Set<PosableModel> READY = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Map<PosableState, On> ON = new WeakHashMap<>();

    private static final class On {
        PosableModel model;
        String species = "";
        Set<String> aspects = Set.of();
        @Nullable
        BedrockAnimation stand, walk;
        boolean hangs;
        float head = 1;
        float much;
        float last = Float.NEGATIVE_INFINITY;
    }

    private MegaStands() {
    }

    public static void ready(PosableModel model, PosableState state) {
        Entity entity = MegaFightAnims.entity(state);
        String species = entity instanceof PokemonEntity e ? e.getPokemon().getSpecies().getResourceIdentifier().getPath()
                : entity == null ? MegaCries.drawn(state) : null;
        if (species == null) return;
        Set<String> aspects = entity instanceof PokemonEntity e ? e.getPokemon().getAspects() : state.getCurrentAspects();
        On on = ON.computeIfAbsent(state, s -> new On());
        if (on.model != model || !on.species.equals(species) || !on.aspects.equals(aspects)) look(on, model, species, aspects);
        if (on.stand == null) return;
        if (READY.add(model)) swap(model, state);
        float now = state.getAnimationSeconds();
        float since = now - on.last;
        float to = entity != null && entity.isVehicle() && !(on.hangs && grounded(entity)) ? 0 : 1;
        if (since < -0.1f || since > 0.5f) {
            on.much = to;
        } else if (since > 0) {
            on.much = Mth.clamp(on.much + Math.copySign(since / OVER, to - 0.5f), 0, 1);
        }
        if (since < -0.1f || since > 0) on.last = now;
        framed(model, state);
    }

    private static boolean grounded(Entity entity) {
        return entity instanceof PokemonEntity e && e.getCurrentPoseType() != PoseType.FLY && e.getCurrentPoseType() != PoseType.HOVER;
    }

    static boolean hangs(PosableState state) {
        On on = ON.get(state);
        return on != null && on.hangs && on.much > 0;
    }

    public static void sizes(PosableModel model, PosableState state) {
        On on = ON.get(state);
        if (on == null || on.head == 1 || on.model != model || !(model.getRelevantPartsByName().get("head") instanceof ModelPart head))
            return;
        if (model.getContext().request(RenderContext.Companion.getRENDER_STATE()) != RenderContext.RenderState.WORLD) return;
        head.xScale *= on.head;
        head.yScale *= on.head;
        head.zScale *= on.head;
    }

    static PoseAnimation own(PoseAnimation a) {
        return a instanceof Ours ours ? ours.own : a;
    }

    private static void look(On on, PosableModel model, String species, Set<String> aspects) {
        on.model = model;
        on.species = species;
        on.aspects = Set.copyOf(aspects);
        on.stand = on.walk = null;
        on.hangs = false;
        on.head = 1;
        on.last = Float.NEGATIVE_INFINITY;
        if (!MegaFightAnims.mega(aspects)) return;
        List<String> groups = MegaFightAnims.groups(species, aspects);
        for (String file : FILES) {
            String name = MegaActs.clip(file, groups, true, List.of("stand"));
            BedrockAnimation stand = name == null ? null : MegaCries.clip(file, name);
            if (stand == null || !MegaCries.fits(model, stand, name)) continue;
            String moves = MegaActs.clip(file, groups, true, List.of("walk"));
            BedrockAnimation walk = moves == null ? null : MegaCries.clip(file, moves);
            on.stand = stand;
            on.walk = walk != null && MegaCries.fits(model, walk, moves) ? walk : stand;
            on.hangs = HANG.contains(name);
            on.head = HEADS.getOrDefault(name, 1f);
            RaidDenPlus.LOGGER.debug("Mega stand: {} for {}", name, species);
            return;
        }
    }

    private static void swap(PosableModel model, PosableState state) {
        for (Pose pose : model.getPoses().values()) {
            Set<PoseType> types = pose.getPoseTypes();
            boolean stands = types.stream().anyMatch(STANDS::contains);
            boolean walks = types.contains(PoseType.WALK);
            boolean flies = types.contains(PoseType.FLY);
            if (types.contains(PoseType.SLEEP) || !stands && !walks && !flies) continue;
            PoseAnimation[] in = pose.getAnimations();
            if (in.getClass().getComponentType() != PoseAnimation.class) continue;
            if (!types.contains(PoseType.PORTRAIT) && !types.contains(PoseType.PROFILE) && wet(in)) continue;
            boolean first = true;
            for (int i = 0; i < in.length; i++) {
                if (in[i].getLabels().contains("look")) continue;
                in[i] = new Ours(in[i], first, !stands, !stands && !walks);
                first = false;
            }
            if (first) continue;
            ModelQuirk<?>[] quirks = pose.getQuirks();
            if (quirks.getClass().getComponentType() == ModelQuirk.class) {
                for (int i = 0; i < quirks.length; i++) {
                    if (!blinks(quirks[i], state)) quirks[i] = new Quiet(quirks[i], !stands && !walks);
                }
            }
        }
    }

    private static boolean wet(PoseAnimation[] in) {
        for (PoseAnimation a : in) {
            if (a instanceof BedrockPoseAnimation b && !name(b.getAnimation()).startsWith("ride_")
                    && (name(b.getAnimation()).contains("water") || name(b.getAnimation()).contains("swim")))
                return true;
        }
        return false;
    }

    private static String name(BedrockAnimation clip) {
        return clip.getName().substring(clip.getName().lastIndexOf('.') + 1);
    }

    private static boolean blinks(ModelQuirk<?> quirk, PosableState state) {
        if (!(quirk instanceof SimpleQuirk simple)) return false;
        try {
            for (ActiveAnimation a : simple.getAnimations().invoke(state)) {
                ActiveAnimation in = a instanceof PrimaryAnimation p ? p.getAnimation() : a;
                if (!(in instanceof BedrockActiveAnimation b) || !name(b.getAnimation()).contains("blink")) return false;
            }
            return true;
        } catch (RuntimeException | LinkageError ex) {
            return false;
        }
    }

    private static float much(PosableState state, boolean flying) {
        On on = ON.get(state);
        return on == null || on.stand == null || flying && !on.hangs ? 0 : Mth.sin(on.much * Mth.HALF_PI);
    }

    private static final class Ours extends PoseAnimation {
        private final PoseAnimation own;
        private final boolean leads, walks, flies;
        private final Map<BedrockAnimation, Boolean> apart = new WeakHashMap<>();
        private final Map<BedrockAnimation, float[][]> fits = new WeakHashMap<>();

        Ours(PoseAnimation own, boolean leads, boolean walks, boolean flies) {
            this.own = own;
            this.leads = leads;
            this.walks = walks;
            this.flies = flies;
            setLabels(own.getLabels());
        }

        @Override
        protected void setupAnim(RenderContext context, PosableModel model, PosableState state, float swing, float swings, float age,
                float yaw, float pitch, float intensity) {
            float k = much(state, flies);
            BedrockAnimation clip = k > 0 ? clip(state) : null;
            float left = clip != null && apart(clip) ? 1 : 1 - k;
            if (left > 0) own.apply(context, model, state, swing, swings, age, yaw, pitch, intensity * left);
            if (clip != null && leads) clip.run(model, state, state.getAnimationSeconds(), swing, swings, age, intensity * k);
        }

        @Override
        public void applyEffects(@Nullable Entity entity, PosableState state, float before, float now) {
            if (own.getCondition().invoke(state)) own.applyEffects(entity, state, before, now);
        }

        private BedrockAnimation clip(PosableState state) {
            On on = ON.get(state);
            return walks ? on.walk : on.stand;
        }

        private boolean apart(BedrockAnimation clip) {
            return apart.computeIfAbsent(clip, c -> own instanceof BedrockPoseAnimation b
                    && Collections.disjoint(b.getAnimation().getBoneTimelines().keySet(), c.getBoneTimelines().keySet()));
        }
    }

    private static final class Quiet extends ModelQuirk<QuirkData> {
        private final ModelQuirk<?> own;
        private final boolean flies;

        Quiet(ModelQuirk<?> own, boolean flies) {
            this.own = own;
            this.flies = flies;
        }

        @Override
        public QuirkData createData() {
            return new QuirkData() {
                private @Nullable QuirkData known;

                @Override
                public void run(RenderContext context, PosableModel model, PosableState state, float swing, float swings, float age,
                        float yaw, float pitch, float intensity) {
                    if (much(state, flies) > 0) return;
                    if (known != null) state.getQuirks().put(own, known);
                    own.apply(context, model, state, swing, swings, age, yaw, pitch, intensity);
                    known = state.getQuirks().get(own);
                }
            };
        }

        @Override
        protected void apply(RenderContext context, PosableState state, QuirkData data) {
        }
    }

    private static void framed(PosableModel model, PosableState state) {
        Object drawn;
        try {
            drawn = model.getContext().request(RenderContext.Companion.getRENDER_STATE());
        } catch (RuntimeException ex) {
            return;
        }
        if (drawn != null && drawn != RenderContext.RenderState.PROFILE || !((Object) model.getRootPart() instanceof ModelPart root))
            return;
        Pose pose = state.getCurrentPose() == null ? null : model.getPoses().get(state.getCurrentPose());
        if (pose == null) return;
        for (PoseAnimation a : pose.getAnimations()) {
            if (!(a instanceof Ours ours) || !ours.leads || much(state, ours.flies) <= 0) continue;
            BedrockAnimation clip = ours.clip(state);
            float[] to = fit(ours.fits.computeIfAbsent(clip, c -> new float[2][]), drawn == null, model, state, root, pose, clip);
            root.x += to[0];
            root.y += to[1];
            root.z += to[2];
            root.xScale *= to[3];
            root.yScale *= to[3];
            root.zScale *= to[3];
            return;
        }
    }

    private static float[] fit(float[][] known, boolean portrait, PosableModel model, PosableState state, ModelPart root, Pose pose,
            BedrockAnimation clip) {
        int i = portrait ? 1 : 0;
        if (known[i] != null) return known[i];
        clip.run(model, state, 0, 0, 0, 0, 1);
        Box ours = new Box(root, portrait);
        model.setDefault();
        for (PoseAnimation a : pose.getAnimations()) {
            if (own(a) instanceof BedrockPoseAnimation b && b.getCondition().invoke(state))
                b.getAnimation().run(model, state, 0, 0, 0, 0, 1);
        }
        Box theirs = new Box(root, portrait);
        model.setDefault();
        if (ours.none() || theirs.none()) return known[i] = new float[]{0, 0, 0, 1};
        float size = portrait ? 1 : theirs.size() / ours.size();
        if (size > 0.95f) size = 1;
        float[] at = {root.x, root.y, root.z};
        float[] to = {0, 0, 0, size};
        for (int d = 0; d < 3; d++) {
            to[d] = theirs.middle(d) - at[d] - size * (ours.middle(d) - at[d]);
        }
        return known[i] = to;
    }

    private static final class Box {
        private static final float COS = Mth.cos(35 * Mth.DEG_TO_RAD);
        private static final float SIN = Mth.sin(35 * Mth.DEG_TO_RAD);
        private final float[] from = new float[5];
        private final float[] to = new float[5];

        Box(ModelPart root, boolean head) {
            if (head && (take(root, "/head") || take(root, "/jaw"))) return;
            take(root, "");
        }

        private boolean take(ModelPart root, String part) {
            Arrays.fill(from, Float.POSITIVE_INFINITY);
            Arrays.fill(to, Float.NEGATIVE_INFINITY);
            Vector3f v = new Vector3f();
            root.visit(new PoseStack(), (pose, path, index, cube) -> {
                if (!path.endsWith(part)) return;
                for (int c = 0; c < 8; c++) {
                    v.set((c & 1) == 0 ? cube.minX : cube.maxX, (c & 2) == 0 ? cube.minY : cube.maxY, (c & 4) == 0 ? cube.minZ : cube.maxZ)
                            .div(16);
                    pose.pose().transformPosition(v).mul(16);
                    float[] at = {v.x, v.y, v.z, v.x * COS - v.z * SIN, v.x * COS + v.z * SIN};
                    for (int d = 0; d < 5; d++) {
                        from[d] = Math.min(from[d], at[d]);
                        to[d] = Math.max(to[d], at[d]);
                    }
                }
            });
            return !none();
        }

        boolean none() {
            return from[0] > to[0];
        }

        float middle(int d) {
            return (from[d] + to[d]) / 2;
        }

        float size() {
            return Math.max(to[1] - from[1], Math.max(to[3] - from[3], to[4] - from[4]));
        }
    }
}
