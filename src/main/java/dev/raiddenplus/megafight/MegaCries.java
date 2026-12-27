package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.ActiveAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.PrimaryAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.BedrockActiveAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.BedrockAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.BedrockAnimationRepository;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.BedrockEffectKeyframe;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.BedrockSoundKeyframe;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.RaidDenPlus;
import kotlin.Unit;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/** Cry animations for the Megas whose models don't have one. */
public final class MegaCries {
    private static final String CRY = "cry";
    private static final List<String> FILES = List.of("raid_den_plus_cries_1", "raid_den_plus_cries_2");

    private static final Set<String> OVER = Set.of("diancie", "gyarados", "manectric", "mewtwo", "zygarde");
    private static final Map<String, String> BROUGHT = Map.of("victreebel_mega", "victreebelmega");
    private static final float ROARS = 0.58f;
    private static final Map<String, Float> SILENT = Map.of("abomasnow", 0.4f, "crabominable", 0.1f, "heatran", 0.55f, "rayquaza", 0.25f);
    private static final float OPENS = 0.3f;

    private static final Map<PosableState, String> DRAWN = new WeakHashMap<>();

    private MegaCries() {
    }

    public static void drawn(PosableState state, ResourceLocation species) {
        DRAWN.put(state, species.getPath());
    }

    static @Nullable String drawn(PosableState state) {
        return DRAWN.get(state);
    }

    public static @Nullable ActiveAnimation instead(PosableModel model, PosableState state, String name, @Nullable ActiveAnimation own) {
        if (!name.equals(CRY)) return null;
        String species;
        Set<String> aspects;
        if (MegaFightAnims.entity(state) instanceof PokemonEntity e) {
            species = e.getPokemon().getSpecies().getResourceIdentifier().getPath();
            aspects = e.getPokemon().getAspects();
        } else {
            species = DRAWN.get(state);
            aspects = state.getCurrentAspects();
        }
        RaidDenPlus.LOGGER.debug("Cry asked of {} {}, its own is {}", species, aspects, own);
        if (species == null || !MegaFightAnims.mega(aspects)) return null;
        if (!still(own) && !OVER.contains(species)) return voiced(own, species, aspects);
        List<String> groups = MegaFightAnims.groups(species, aspects);
        ActiveAnimation ours = ours(model, species, groups, own);
        return ours == null && still(own) ? brought(model, groups) : ours;
    }

    private static @Nullable ActiveAnimation voiced(ActiveAnimation own, String species, Set<String> aspects) {
        if (!((own instanceof PrimaryAnimation p ? p.getAnimation() : own) instanceof BedrockActiveAnimation b)) return null;
        BedrockAnimation clip = b.getAnimation();
        if (clip.getEffects().stream().anyMatch(k -> k instanceof BedrockSoundKeyframe)) return null;
        ResourceLocation voice = MegaVoice.of(species, aspects);
        if (voice == null) return null;
        List<BedrockEffectKeyframe> effects = new ArrayList<>(clip.getEffects());
        effects.add(new BedrockSoundKeyframe(SILENT.getOrDefault(species, OPENS), voice));
        BedrockAnimation out = new BedrockAnimation(clip.getShouldLoop(), clip.getAnimationLength(), effects, clip.getBoneTimelines());
        out.setName(clip.getName());
        BedrockActiveAnimation body = new BedrockActiveAnimation(out);
        return own instanceof PrimaryAnimation p ? new PrimaryAnimation(body, p.getCurve(), p.getExcludedLabels(), p.isTransition()) : body;
    }

    private static @Nullable ActiveAnimation ours(PosableModel model, String species, List<String> groups, @Nullable ActiveAnimation own) {
        for (String file : FILES) {
            String name = MegaActs.clip(file, groups, true, List.of(CRY));
            BedrockAnimation clip = name == null ? null : clip(file, name);
            if (clip == null || !fits(model, clip, name)) continue;
            RaidDenPlus.LOGGER.debug("Mega cry: {} for {}", name, species);
            return faded(sounding(clip, sound(species, own)));
        }
        return null;
    }

    private static @Nullable ActiveAnimation brought(PosableModel model, List<String> groups) {
        for (String group : groups) {
            String there = BROUGHT.get(group);
            BedrockAnimation clip = there == null ? null : clip(there, CRY);
            if (clip == null || !fits(model, clip, group)) continue;
            RaidDenPlus.LOGGER.debug("Mega cry: {}'s own clip for {}", there, group);
            return faded(clip);
        }
        return null;
    }

    static boolean play(PosableState state) {
        PosableModel model = state.getCurrentModel();
        if (model == null) return false;
        ActiveAnimation cry = model.getAnimation(state, CRY, state.getRuntime());
        if (cry instanceof PrimaryAnimation whole && (whole.getCurve() instanceof MegaActs.Pace || lent(whole.getAnimation()))) {
            state.addPrimaryAnimation(whole);
        } else if (lent(cry)) {
            state.addActiveAnimation(cry, s -> Unit.INSTANCE);
        } else {
            return false;
        }
        return true;
    }

    private static boolean lent(@Nullable ActiveAnimation cry) {
        return cry instanceof BedrockActiveAnimation b && b.getAnimation()
                .getEffects()
                .stream()
                .anyMatch(k -> k instanceof BedrockSoundKeyframe s && s.getSound().getPath().startsWith("cry."));
    }

    private static boolean still(@Nullable ActiveAnimation own) {
        ActiveAnimation in = own instanceof PrimaryAnimation p ? p.getAnimation() : own;
        return in == null || in instanceof BedrockActiveAnimation b && b.getAnimation().getBoneTimelines().size() < 2;
    }

    private static PrimaryAnimation faded(BedrockAnimation clip) {
        BedrockActiveAnimation body = new BedrockActiveAnimation(clip);
        PrimaryAnimation whole = new PrimaryAnimation(body, k -> 1f, Set.of(), false);
        whole.setCurve(new MegaActs.Pace(whole, body, 0, null, 0));
        return whole;
    }

    private static BedrockAnimation sounding(BedrockAnimation clip, ResourceLocation sound) {
        if (clip.getEffects().stream().anyMatch(k -> k instanceof BedrockSoundKeyframe)) return clip;
        BedrockAnimation out = new BedrockAnimation(clip.getShouldLoop(), clip.getAnimationLength(),
                List.of(new BedrockSoundKeyframe(ROARS, sound)), clip.getBoneTimelines());
        out.setName(clip.getName());
        return out;
    }

    public static ResourceLocation heard(ResourceLocation sound, @Nullable Entity entity, PosableState state) {
        if (!sound.getPath().endsWith(".cry")) return sound;
        boolean there = entity instanceof PokemonEntity;
        String species = there ? ((PokemonEntity) entity).getPokemon().getSpecies().getResourceIdentifier().getPath() : DRAWN.get(state);
        Set<String> aspects = there ? ((PokemonEntity) entity).getPokemon().getAspects() : state.getCurrentAspects();
        if (species == null) return sound;
        ResourceLocation voice = MegaVoice.of(species, aspects);
        RaidDenPlus.LOGGER.debug("Cry of {} {}: {} heard as {}", species, aspects, sound, voice);
        if (voice != null) return voice;
        return there(sound) || !MegaFightAnims.mega(aspects) ? sound : own(species);
    }

    private static boolean there(ResourceLocation sound) {
        return Minecraft.getInstance().getSoundManager().getSoundEvent(sound) != null;
    }

    private static ResourceLocation sound(String species, @Nullable ActiveAnimation own) {
        ActiveAnimation in = own instanceof PrimaryAnimation p ? p.getAnimation() : own;
        if (in instanceof BedrockActiveAnimation b) {
            for (BedrockEffectKeyframe k : b.getAnimation().getEffects()) {
                if (k instanceof BedrockSoundKeyframe s) return s.getSound();
            }
        }
        return own(species);
    }

    private static ResourceLocation own(String species) {
        return ResourceLocation.fromNamespaceAndPath("cobblemon", "pokemon." + species + ".cry");
    }

    static boolean fits(PosableModel model, BedrockAnimation clip, String name) {
        return fits(model, clip, name, 10);
    }

    static boolean fits(PosableModel model, BedrockAnimation clip, String name, int of) {
        Map<String, ?> parts = model.getRelevantPartsByName();
        List<String> without = clip.getBoneTimelines().keySet().stream().filter(b -> !parts.containsKey(b)).toList();
        if (without.size() * of <= clip.getBoneTimelines().size()) return true;
        RaidDenPlus.LOGGER.debug("Mega clip: {} isn't for this model, which has no {}", name, without);
        return false;
    }

    static @Nullable BedrockAnimation clip(String group, String name) {
        try {
            BedrockAnimation clip = BedrockAnimationRepository.INSTANCE.getAnimationOrNull(group, "animation." + group + "." + name);
            return clip != null ? clip : BedrockAnimationRepository.INSTANCE.getAnimationOrNull(group, name);
        } catch (RuntimeException | LinkageError ex) {
            return null;
        }
    }
}
