package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.ActiveAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.PoseAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.PrimaryAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.*;
import com.cobblemon.mod.common.client.render.models.blockbench.pose.Pose;
import com.cobblemon.mod.common.client.render.models.blockbench.repository.VaryingModelRepository;
import com.cobblemon.mod.common.entity.PoseType;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

import java.util.*;

public final class MegaFightAnims {
    public static final int RELEASE_PHYSICAL = 0;
    public static final int RELEASE_SPECIAL = 1;
    public static final int STATUS = 2;
    public static final int ROAR = 3;
    public static final int FLINCH = 4;
    public static final int DOWN = 5;
    public static final int GET_UP = 6;
    public static final int RUIN = 7;
    // Every pack names these differently so the best match goes first
    private static final Map<Integer, List<String>> ANIMATION_NAMES = Map.of(
            RELEASE_PHYSICAL, List.of("physical", "attack", "attack_physical", "bite", "tackle", "slash", "scratch", "punch", "headbutt"),
            RELEASE_SPECIAL, List.of("special", "attack_special", "shoot", "beam", "attack"),
            STATUS, List.of("status", "happy", "cry"),
            ROAR, List.of("cry", "roar"),
            FLINCH, List.of("recoil", "hurt", "damage"),
            DOWN, List.of("recoil", "hurt", "damage"),
            GET_UP, List.of("cry", "roar"));
    private static final String FALL_FILE = "raid_den_plus_knocked";
    private static final String RUIN_FILE = "raid_den_plus_ruin";
    // The Mega Z of these has the same body as their other Mega and can use the same animations
    private static final Set<String> SHARED_MEGA_BODIES = Set.of("absol", "garchomp", "lucario");

    private record PendingAttack(int kind, long requestedAt) {}

    private static final Map<Integer, PendingAttack> PENDING_ATTACKS = new HashMap<>();
    private static final Map<PosableState, Float> CRY_HEARD_AT = new WeakHashMap<>();
    private static boolean hasWarned;

    private MegaFightAnims() {}

    static void handleCue(MegaFightNet.Cue cue) {
        Minecraft mc = Minecraft.getInstance();
        if (MegaDefeatClient.isActive() || mc.level == null || !(mc.level.getEntity(cue.entity()) instanceof PokemonEntity entity)) return;
        // The server wants an animation played. Those don't have a colour so that spot says which kind it is
        int kind = cue.rgb();
        switch (kind) {
            case STATUS, ROAR, FLINCH, DOWN, GET_UP -> play(entity, kind);
            case RUIN -> getGroups(entity).stream().filter(group -> hasAnimation(RUIN_FILE, group) && fitsModel(entity, RUIN_FILE, group))
                    .findFirst().ifPresent(group -> startAnimation(entity, asPrimary(RUIN_FILE, group)));
            case RELEASE_PHYSICAL, RELEASE_SPECIAL ->
                    PENDING_ATTACKS.put(entity.getId(), new PendingAttack(kind, MegaFightClock.getMillis()));
            default -> MegaActs.queue(entity, kind, cue.ticks());
        }
    }

    static void tick() {
        MegaActs.tick();
        Minecraft mc = Minecraft.getInstance();
        long now = MegaFightClock.getMillis();
        if (MegaDefeatClient.isActive()) PENDING_ATTACKS.clear();
        if (mc.level == null) return;
        PENDING_ATTACKS.entrySet().removeIf(entry -> {
            if (now - entry.getValue().requestedAt < 120) return false;
            if (mc.level.getEntity(entry.getKey()) instanceof PokemonEntity entity && entity.getDelegate() instanceof PosableState state
                    && state.getPrimaryAnimation() == null) play(entity, entry.getValue().kind);
            return true;
        });
    }

    static void clear() {
        MegaActs.clear();
        PENDING_ATTACKS.clear();
        CRY_HEARD_AT.clear();
    }

    // Cries and attacks would cut each other off. During an attack only the sound of the cry plays
    public static boolean shouldBlock(PosableState state, ActiveAnimation next) {
        BedrockActiveAnimation animation = getBedrockAnimation(next);
        if (animation == null || !MegaFightClient.isActive() || !(getEntity(state) instanceof PokemonEntity entity)) return false;

        BedrockActiveAnimation primary = getBedrockAnimation(state.getPrimaryAnimation());
        List<ActiveAnimation> others = state.getActiveAnimations();
        if (isCry(animation)) {
            if (isCrying(state)) return true;
            boolean isBusy = primary != null && !isCry(primary)
                    || others.stream().anyMatch(other -> getBedrockAnimation(other) instanceof BedrockActiveAnimation bedrock
                    && !isCry(bedrock));
            if (isBusy) playCrySound(entity, state, animation, 0);
            return isBusy;
        }

        if (!isFlinch(animation)) {
            others.removeIf(other -> getBedrockAnimation(other) instanceof BedrockActiveAnimation bedrock && isFlinch(bedrock)
                    && scaleSameBone(animation, bedrock));
        } else if (primary != null && !isCry(primary) && scaleSameBone(animation, primary)) return true;
        if (primary != null && isCry(primary)) {
            playRestOfCry(entity, state, primary);
            state.setPrimaryAnimation(null);
        }

        others.removeIf(other -> {
            BedrockActiveAnimation bedrock = getBedrockAnimation(other);
            if (bedrock == null || !isCry(bedrock)) return false;
            playRestOfCry(entity, state, bedrock);
            return true;
        });
        return false;
    }

    private static boolean isCrying(PosableState state) {
        float now = state.getAnimationSeconds();
        Float heardAt = CRY_HEARD_AT.get(state);
        return heardAt != null && isWithin(now, heardAt, 0.5f) || state.getPrimaryAnimation() instanceof PrimaryAnimation primary
                && isCry(primary) && isWithin(now, primary.getStarted(), primary.getDuration())
                || state.getActiveAnimations().stream().anyMatch(other ->
                getBedrockAnimation(other) instanceof BedrockActiveAnimation bedrock && isCry(bedrock)
                && isWithin(now, bedrock.getStartedSeconds(), bedrock.getDuration()));
    }

    private static boolean isWithin(float now, float start, float length) {
        return now >= start && now - start < length;
    }

    // Null for a Pokemon that's only drawn on a screen
    static @Nullable Entity getEntity(PosableState state) {
        try {
            return state.getEntity();
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static @Nullable BedrockActiveAnimation getBedrockAnimation(@Nullable ActiveAnimation animation) {
        return switch (animation) {
            case PrimaryAnimation primary -> getBedrockAnimation(primary.getAnimation());
            case HeldPoseAnimation posing when posing.isStopped() -> null;
            case BedrockActiveAnimation bedrock -> bedrock;
            case null, default -> null;
        };
    }

    static boolean isCry(PrimaryAnimation primary) {
        return getBedrockAnimation(primary) instanceof BedrockActiveAnimation bedrock && isCry(bedrock);
    }

    private static boolean isCry(BedrockActiveAnimation animation) {
        return getName(animation).contains("cry");
    }

    private static boolean isFlinch(BedrockActiveAnimation animation) {
        return getName(animation).startsWith("recoil") || getName(animation).startsWith("hurt");
    }

    private static String getName(BedrockActiveAnimation animation) {
        String name = animation.getAnimation().getName();
        return name.substring(name.lastIndexOf('.') + 1);
    }

    // If two animations scale the same bone it ends up huge or tiny
    private static boolean scaleSameBone(BedrockActiveAnimation first, BedrockActiveAnimation second) {
        var secondTimelines = second.getAnimation().getBoneTimelines();
        return first.getAnimation().getBoneTimelines().entrySet().stream().anyMatch(bone -> !bone.getValue().getScale().isEmpty()
                && secondTimelines.get(bone.getKey()) instanceof BedrockBoneTimeline otherTimeline && !otherTimeline.getScale().isEmpty());
    }

    private static void playRestOfCry(PokemonEntity entity, PosableState state, BedrockActiveAnimation animation) {
        playCrySound(entity, state, animation, animation.getStartedSeconds() < 0 ? 0
                : state.getAnimationSeconds() - animation.getStartedSeconds());
    }

    private static void playCrySound(PokemonEntity entity, PosableState state, BedrockActiveAnimation animation, float secondsPlayed) {
        CRY_HEARD_AT.put(state, state.getAnimationSeconds());
        for (BedrockEffectKeyframe effect : animation.getAnimation().getEffects()) {
            if (!(effect instanceof BedrockSoundKeyframe)) continue;
            if (secondsPlayed <= effect.getSeconds()) effect.run(entity, state);
            return;
        }
    }

    static void play(PokemonEntity entity, int kind) {
        List<String> names = ANIMATION_NAMES.get(kind);
        if (names == null || !(entity.getDelegate() instanceof PosableState state) || MegaActs.playLate(entity, kind)) return;

        Set<String> modelGroups = getModelGroups(state.getCurrentModel());
        for (String group : getGroups(entity, modelGroups)) {
            for (String name : names) {
                if (!hasAnimation(group, name) || !suitsMega(entity, group, name, modelGroups)) continue;
                if (name.equals("cry") && MegaCries.play(state)) return;
                try {
                    if (kind == RELEASE_PHYSICAL && MegaActs.getStandIn(state, name) instanceof String standingName) name = standingName;
                    boolean isPrimary = (kind == RELEASE_PHYSICAL || kind == RELEASE_SPECIAL)
                            && MegaActs.hasOwnStrike("animation." + group + "." + name);
                    startAnimation(entity, isPrimary ? asPrimary(group, name) : "q.bedrock_stateful('" + group + "', '" + name + "')");
                } catch (RuntimeException | LinkageError error) {
                    if (!hasWarned) RaidDenPlus.LOGGER.warn("Mega fight: couldn't play {}'s {} animation", group, name, error);
                    hasWarned = true;
                }
                return;
            }
        }
        if (names.contains("cry")) MegaCries.play(state);
    }

    private static void startAnimation(PokemonEntity entity, String animation) {
        if (entity.getDelegate() instanceof PosableState state) state.addFirstAnimation(new LinkedHashSet<>(List.of(animation)));
    }

    static String asPrimary(String group, String name) {
        return "q.bedrock_primary('" + group + "', '" + name + "', q.curve('one'))";
    }

    private static @Nullable String findFall(PokemonEntity entity) {
        boolean isMega = isMega(entity);
        return getGroups(entity).stream().filter(group -> (!isMega || group.contains("_mega")) && hasAnimation(FALL_FILE, group)
                && fitsModel(entity, FALL_FILE, group)).findFirst().orElse(null);
    }

    public static @Nullable String getFaint(PosableState state) {
        String fall = !MegaFightClient.isActive() && getEntity(state) instanceof PokemonEntity entity ? findFall(entity) : null;
        return fall == null ? null : asPrimary(FALL_FILE, fall);
    }

    static boolean fitsModel(PokemonEntity entity, String file, String name) {
        BedrockAnimation animation = MegaCries.findClip(file, name);
        if (animation == null || !(entity.getDelegate() instanceof PosableState state)) return true;

        ResourceLocation id = entity.getPokemon().getSpecies().getResourceIdentifier();
        String species = id.getPath();
        Set<String> aspects = entity.getPokemon().getAspects();
        Set<String> oldAspects = state.getCurrentAspects();
        state.setCurrentAspects(aspects);
        PosableModel model = VaryingModelRepository.INSTANCE.getPoser(id, state);
        state.setCurrentAspects(oldAspects);
        // Checks if an animation fits this model. Borrowed ones and falls can be missing a few more bones
        boolean isBorrowed = SHARED_MEGA_BODIES.contains(species)
                && aspects.stream().anyMatch(aspect -> aspect.contains("mega_")
                && !name.startsWith(species + "_" + aspect.substring(aspect.indexOf('=') + 1)));
        if (model.getRelevantPartsByName().isEmpty()) return true;
        int fewestBones = 10;
        if (isBorrowed) fewestBones = 3;
        else if (file.equals(FALL_FILE)) fewestBones = 5;
        return MegaCries.fits(model, animation, fewestBones);
    }

    static boolean isMega(PokemonEntity entity) { return isMega(entity.getPokemon().getAspects()); }

    static boolean isMega(Set<String> aspects) {
        return aspects.stream().anyMatch(aspect -> aspect.substring(aspect.indexOf('=') + 1).startsWith("mega"));
    }

    static boolean playFaint(PokemonEntity entity) {
        String fall = findFall(entity);
        Set<String> modelGroups;
        if (entity.getDelegate() instanceof PosableState state) modelGroups = getModelGroups(state.getCurrentModel());
        else modelGroups = Set.of();
        String faint = getGroups(entity, modelGroups).stream()
                .filter(group -> hasAnimation(group, "faint") && suitsMega(entity, group, "faint", modelGroups)).findFirst()
                .map(group -> asPrimary(group, "faint")).orElse(null);
        for (String animation : Arrays.asList(fall == null ? null : asPrimary(FALL_FILE, fall), faint)) {
            if (animation == null || !(entity.getDelegate() instanceof PosableState)) continue;
            try {
                startAnimation(entity, animation);
                return true;
            } catch (RuntimeException | LinkageError error) {
                RaidDenPlus.LOGGER.warn("Mega fight: couldn't play {}'s fall", entity.getPokemon().getSpecies().getName(), error);
            }
        }
        play(entity, DOWN);
        return false;
    }

    // The boss would stand back up at the end of the fight
    static void stayDown(PokemonEntity entity) {
        if (!(entity.getDelegate() instanceof PosableState state)) return;
        PrimaryAnimation primary = state.getPrimaryAnimation();
        if (primary == null || state.getAnimationSeconds() - primary.getStarted() <= primary.getDuration() - 0.15f) return;
        String fall = findFall(entity);
        if (fall != null && hasAnimation(FALL_FILE, fall + "_rest")) startAnimation(entity, asPrimary(FALL_FILE, fall + "_rest"));
        else HitStop.freeze(entity.getId(), 3);
    }

    static void playAsleep(PokemonEntity entity) {
        String fall = findFall(entity);
        if (fall != null && !isMega(entity) && entity.getDelegate() instanceof PosableState state) {
            PrimaryAnimation primary = state.getPrimaryAnimation();
            if (primary == null || state.getAnimationSeconds() - primary.getStarted() > primary.getDuration() - 0.1f) {
                startAnimation(entity, asPrimary(FALL_FILE, fall));
            }
        } else if (entity.getEntityData().get(PokemonEntity.getPOSE_TYPE()) != PoseType.SLEEP) {
            entity.getEntityData().set(PokemonEntity.getPOSE_TYPE(), PoseType.SLEEP);
        }
    }

    static boolean hasAnimation(String group, String name) { return MegaCries.findClip(group, name) != null; }

    static List<String> getGroups(PokemonEntity entity) {
        return getGroups(entity.getPokemon().getSpecies().getResourceIdentifier().getPath(), entity.getPokemon().getAspects());
    }

    static Set<String> getModelGroups(@Nullable PosableModel model) {
        Set<String> groups = new LinkedHashSet<>();
        for (Pose pose : model == null ? List.<Pose>of() : model.getPoses().values()) {
            for (PoseAnimation poseAnimation : pose.getAnimations()) {
                if (!(MegaStands.getOriginal(poseAnimation) instanceof BedrockPoseAnimation bedrock)) continue;
                String name = bedrock.getAnimation().getName();
                int nameStart = name.lastIndexOf('.');
                if (name.startsWith("animation.") && nameStart > 10) groups.add(name.substring(10, nameStart));
            }
        }
        return groups;
    }

    private static List<String> getGroups(PokemonEntity entity, Set<String> modelGroups) {
        List<String> groups = getGroups(entity);
        // The plain species name has to stay last
        for (String group : modelGroups) if (!groups.contains(group)) groups.add(groups.size() - 1, group);
        return groups;
    }

    private static boolean suitsMega(PokemonEntity entity, String group, String name, Set<String> modelGroups) {
        return !isMega(entity) || modelGroups.contains(group)
                || !group.equals(entity.getPokemon().getSpecies().getResourceIdentifier().getPath()) || fitsModel(entity, group, name);
    }

    static List<String> getGroups(String species, Set<String> aspects) {
        Set<String> groups = new LinkedHashSet<>();
        boolean isMega = false, hasOtherBody = false;
        for (String aspect : aspects) {
            String form = aspect.substring(aspect.indexOf('=') + 1);
            groups.add(species + "_" + form);
            isMega |= form.startsWith("mega");
            hasOtherBody |= form.startsWith("mega_") && !SHARED_MEGA_BODIES.contains(species);
        }
        if (isMega && !hasOtherBody) groups.add(species + "_mega");
        groups.add(species);
        return new ArrayList<>(groups);
    }
}
