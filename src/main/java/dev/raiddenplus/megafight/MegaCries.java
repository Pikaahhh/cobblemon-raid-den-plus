package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.ActiveAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.PrimaryAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.*;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import kotlin.Unit;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

import java.util.*;

public final class MegaCries {
    private static final String CRY = "cry";
    private static final List<String> CRY_FILES = List.of("raid_den_plus_cries_1", "raid_den_plus_cries_2");
    // Diancie, Gallade and the rest of these already have a cry animation but ours is better
    private static final Set<String> REPLACED = Set.of("abomasnow", "aggron", "alakazam", "chesnaught", "chimecho", "diancie",
            "gallade", "gyarados", "houndoom", "latias", "latios", "manectric", "mewtwo", "zeraora", "zygarde");
    private static final Map<String, String> RENAMED_GROUPS = Map.of("victreebel_mega", "victreebelmega");
    private static final Map<String, Float> MOUTH_OPEN_SECONDS = Map.of(
            "crabominable", 0.1f,
            "heatran", 0.55f,
            "rayquaza", 0.25f);

    private static final Map<PosableState, String> SPECIES_BY_STATE = new WeakHashMap<>();

    private MegaCries() {}

    public static void setSpecies(PosableState state, ResourceLocation species) {
        SPECIES_BY_STATE.put(state, species.getPath());
    }

    static @Nullable String getSpecies(PosableState state) { return SPECIES_BY_STATE.get(state); }

    private static @Nullable String findSpecies(@Nullable Entity entity, PosableState state) {
        if (entity instanceof PokemonEntity pokemon) {
            return pokemon.getPokemon().getSpecies().getResourceIdentifier().getPath();
        }
        return SPECIES_BY_STATE.get(state);
    }

    private static Set<String> getAspects(@Nullable Entity entity, PosableState state) {
        if (entity instanceof PokemonEntity pokemon) return pokemon.getPokemon().getAspects();
        return state.getCurrentAspects();
    }

    public static @Nullable ActiveAnimation getReplacement(PosableModel model, PosableState state, String name,
            @Nullable ActiveAnimation own) {
        if (!name.equals(CRY)) return null;

        Entity entity = MegaFightAnims.getEntity(state);
        String species = findSpecies(entity, state);
        Set<String> aspects = getAspects(entity, state);
        if (species == null || !MegaFightAnims.isMega(aspects)) return null;
        boolean isStill = isStill(own);
        if (!isStill && !REPLACED.contains(species)) return withVoice(own, species, aspects);
        List<String> groups = MegaFightAnims.getGroups(species, aspects);
        for (String file : CRY_FILES) {
            String clipName = MegaActs.findClip(file, groups, true, List.of(CRY));
            BedrockAnimation clip = clipName == null ? null : findClip(file, clipName);
            if (clip != null && fits(model, clip, clipName)) return withFade(withSound(clip, getOwnSound(species, own)));
        }

        if (!isStill) return null;
        for (String group : groups) {
            BedrockAnimation clip = null;
            if (RENAMED_GROUPS.containsKey(group)) clip = findClip(RENAMED_GROUPS.get(group), CRY);
            if (clip != null && fits(model, clip, group)) return withFade(clip);
        }

        // Some packs come with one but never use it
        for (String group : own == null ? MegaFightAnims.getModelGroups(model) : Set.<String>of()) {
            BedrockAnimation clip = findClip(group, CRY);
            if (clip != null && fits(model, clip, group)) return withFade(withSound(clip, getNormalCry(species)));
        }
        return null;
    }

    // The model's own animation is fine but it has no sound so we only add that
    private static @Nullable ActiveAnimation withVoice(ActiveAnimation own, String species, Set<String> aspects) {
        BedrockAnimation clip = getBedrockAnimation(own);
        ResourceLocation voice;
        if (clip == null || hasSound(clip)) voice = null;
        else voice = MegaVoice.findCry(species, aspects);
        if (voice == null) return null;
        List<BedrockEffectKeyframe> effects = new ArrayList<>(clip.getEffects());
        effects.add(new BedrockSoundKeyframe(MOUTH_OPEN_SECONDS.getOrDefault(species, 0.3f), voice));
        BedrockActiveAnimation body = new BedrockActiveAnimation(withEffects(clip, effects));
        if (own instanceof PrimaryAnimation animation) {
            return new PrimaryAnimation(body, animation.getCurve(), animation.getExcludedLabels(), animation.isTransition());
        }
        return body;
    }

    private static @Nullable BedrockAnimation getBedrockAnimation(@Nullable ActiveAnimation own) {
        if ((own instanceof PrimaryAnimation primary ? primary.getAnimation() : own) instanceof BedrockActiveAnimation animation) {
            return animation.getAnimation();
        }
        return null;
    }

    private static @Nullable ResourceLocation findSound(@Nullable BedrockAnimation clip) {
        if (clip == null) return null;
        for (BedrockEffectKeyframe keyframe : clip.getEffects()) {
            if (keyframe instanceof BedrockSoundKeyframe soundKeyframe) return soundKeyframe.getSound();
        }
        return null;
    }

    private static boolean hasSound(BedrockAnimation clip) { return findSound(clip) != null; }

    private static BedrockAnimation withSound(BedrockAnimation clip, ResourceLocation sound) {
        if (hasSound(clip)) return clip;
        return withEffects(clip, List.of(new BedrockSoundKeyframe(0.58f, sound)));
    }

    private static BedrockAnimation withEffects(BedrockAnimation clip, List<BedrockEffectKeyframe> effects) {
        BedrockAnimation copy = new BedrockAnimation(clip.getShouldLoop(), clip.getAnimationLength(), effects, clip.getBoneTimelines());
        copy.setName(clip.getName());
        return copy;
    }

    static boolean play(PosableState state) {
        PosableModel model = state.getCurrentModel();
        if (model == null) return false;
        ActiveAnimation cry = model.getAnimation(state, CRY, state.getRuntime());
        if (cry instanceof PrimaryAnimation primary
                && (primary.getCurve() instanceof MegaActs.Pace || hasOurSound(primary.getAnimation()))) {
            state.addPrimaryAnimation(primary);
        } else if (hasOurSound(cry)) state.addActiveAnimation(cry, animatedState -> Unit.INSTANCE);
        else return false;
        return true;
    }

    private static boolean hasOurSound(@Nullable ActiveAnimation cry) {
        return cry instanceof BedrockActiveAnimation animation
                && animation.getAnimation().getEffects().stream()
                .anyMatch(keyframe -> keyframe instanceof BedrockSoundKeyframe soundKeyframe
                && soundKeyframe.getSound().getPath().startsWith("cry."));
    }

    // Some models have a cry that barely moves as a placeholder
    private static boolean isStill(@Nullable ActiveAnimation own) {
        ActiveAnimation animation = own;
        if (own instanceof PrimaryAnimation primary) animation = primary.getAnimation();
        return animation == null || animation instanceof BedrockActiveAnimation bedrock
                && bedrock.getAnimation().getBoneTimelines().size() < 2;
    }

    private static PrimaryAnimation withFade(BedrockAnimation clip) {
        BedrockActiveAnimation body = new BedrockActiveAnimation(clip);
        PrimaryAnimation primary = new PrimaryAnimation(body, k -> 1f, Set.of(), false);
        primary.setCurve(new MegaActs.Pace(primary, body, 0, null, 0));
        return primary;
    }

    // If the file it asks for isn't there this uses the species' normal cry
    public static ResourceLocation getCrySound(ResourceLocation sound, @Nullable Entity entity, PosableState state) {
        if (!sound.getPath().endsWith(".cry")) return sound;
        String species = findSpecies(entity, state);
        Set<String> aspects = getAspects(entity, state);
        if (species == null) return sound;
        ResourceLocation voice = MegaVoice.findCry(species, aspects);
        if (voice != null) return voice;
        boolean isLoaded = Minecraft.getInstance().getSoundManager().getSoundEvent(sound) != null;
        if (isLoaded || !MegaFightAnims.isMega(aspects)) return sound;
        return getNormalCry(species);
    }

    private static ResourceLocation getOwnSound(String species, @Nullable ActiveAnimation own) {
        ResourceLocation ownSound = findSound(getBedrockAnimation(own));
        if (ownSound != null) return ownSound;
        return getNormalCry(species);
    }

    private static ResourceLocation getNormalCry(String species) {
        return ResourceLocation.fromNamespaceAndPath("cobblemon", "pokemon." + species + ".cry");
    }

    static boolean fits(PosableModel model, BedrockAnimation clip, String name) {
        return fits(model, clip, 10);
    }

    // Another pack's model for the same Pokemon can have completely different bones
    static boolean fits(PosableModel model, BedrockAnimation clip, int bonesPerMissing) {
        Map<String, ?> parts = model.getRelevantPartsByName();
        Set<String> bones = clip.getBoneTimelines().keySet();
        return bones.stream().filter(bone -> !parts.containsKey(bone)).count() * bonesPerMissing <= bones.size();
    }

    static @Nullable BedrockAnimation findClip(String group, String name) {
        try {
            BedrockAnimationRepository repository = BedrockAnimationRepository.INSTANCE;
            BedrockAnimation clip = repository.getAnimationOrNull(group, "animation." + group + "." + name);
            if (clip != null) return clip;
            return repository.getAnimationOrNull(group, name);
        } catch (RuntimeException | LinkageError ex) {
            return null;
        }
    }
}
