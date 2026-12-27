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
import com.cobblemon.mod.common.client.render.models.blockbench.repository.VaryingModelRepository;
import com.cobblemon.mod.common.entity.PoseType;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/** Plays the attack, hurt and faint animations in a Mega fight. */
public final class MegaFightAnims {
    public static final int RELEASE_PHYSICAL = 0;
    public static final int RELEASE_SPECIAL = 1;
    public static final int STATUS = 2;
    public static final int ROAR = 3;
    public static final int FLINCH = 4;
    public static final int DOWN = 5;
    public static final int GET_UP = 6;
    public static final int RUIN = 7;
    static final long FALLBACK_MS = 120;
    static final Map<Integer, List<String>> CANDIDATES = Map.of(RELEASE_PHYSICAL,
            List.of("physical", "attack", "attack_physical", "bite", "tackle", "slash", "scratch", "punch", "headbutt"), RELEASE_SPECIAL,
            List.of("special", "attack_special", "shoot", "beam", "attack"), STATUS, List.of("status", "happy", "cry"), ROAR,
            List.of("cry", "roar"), FLINCH, List.of("recoil", "hurt", "damage"), DOWN, List.of("recoil", "hurt", "damage"), GET_UP,
            List.of("cry", "roar"));
    private static final String KNOCKED = "raid_den_plus_knocked";

    private static final String HELD_OUT = "raid_den_plus_ruin";

    private record Act(int kind, long at) {
    }

    private static final Map<Integer, Act> FALLBACK = new HashMap<>();
    private static boolean warned;
    private static final Map<PosableState, Float> HEARD = new WeakHashMap<>();
    private static final float SAME_CRY = 0.5f;

    private MegaFightAnims() {
    }

    static void cue(MegaFightNet.Cue cue) {
        Minecraft mc = Minecraft.getInstance();
        if (MegaDefeatClient.active() || mc.level == null || !(mc.level.getEntity(cue.entity()) instanceof PokemonEntity e)) return;
        int kind = cue.rgb();
        switch (kind) {
            case STATUS, ROAR, FLINCH, DOWN, GET_UP -> play(e, kind);
            case RUIN -> own(e, HELD_OUT);
            case RELEASE_PHYSICAL, RELEASE_SPECIAL -> FALLBACK.put(e.getId(), new Act(kind, MegaFightClock.millis()));
            default -> MegaActs.cue(e, kind, cue.ticks());
        }
    }

    static void tick() {
        MegaActs.tick();
        Minecraft mc = Minecraft.getInstance();
        long now = MegaFightClock.millis();
        if (MegaDefeatClient.active()) FALLBACK.clear();
        if (FALLBACK.isEmpty() || mc.level == null) return;
        FALLBACK.entrySet().removeIf(entry -> {
            if (now - entry.getValue().at < FALLBACK_MS) return false;
            if (mc.level.getEntity(entry.getKey()) instanceof PokemonEntity e && e.getDelegate() instanceof PosableState state
                    && state.getPrimaryAnimation() == null) {
                play(e, entry.getValue().kind);
            }
            return true;
        });
    }

    static void clear() {
        MegaActs.clear();
        FALLBACK.clear();
        HEARD.clear();
    }

    private static void own(PokemonEntity e, String file) {
        if (!(e.getDelegate() instanceof PosableState state)) return;
        for (String group : groups(e)) {
            if (has(file, group) && fits(e, file, group)) {
                state.addFirstAnimation(new LinkedHashSet<>(List.of(alone(file, group))));
                return;
            }
        }
        RaidDenPlus.LOGGER.debug("Mega fight: {} has no clip for any of {}", file, groups(e));
    }

    public static boolean cryGuard(PosableState state, ActiveAnimation next) {
        BedrockActiveAnimation clip = clip(next);
        if (clip == null || !MegaFightClient.active() || !(entity(state) instanceof PokemonEntity e)) return false;
        PrimaryAnimation primary = state.getPrimaryAnimation();
        BedrockActiveAnimation on = clip(primary);
        if (cries(clip)) {
            if (crying(state)) return true;
            boolean busy = on != null && !cries(on);
            for (ActiveAnimation a : state.getActiveAnimations()) {
                if (clip(a) instanceof BedrockActiveAnimation b && !cries(b)) busy = true;
            }
            if (busy) {
                RaidDenPlus.LOGGER.debug("Mega fight: {}'s cry is only heard, over its attack", e.getPokemon().getSpecies().getName());
                sound(e, state, clip);
            }
            return busy;
        }
        if (flinches(clip)) {
            if (on != null && !cries(on) && clash(clip, on)) return true;
        } else {
            state.getActiveAnimations().removeIf(a -> clip(a) instanceof BedrockActiveAnimation b && flinches(b) && clash(clip, b));
        }
        if (on != null && cries(on)) {
            RaidDenPlus.LOGGER.debug("Mega fight: {}'s cry gives way to {}", e.getPokemon().getSpecies().getName(),
                    clip.getAnimation().getName());
            unheard(e, state, on);
            state.setPrimaryAnimation(null);
        }
        state.getActiveAnimations().removeIf(a -> {
            BedrockActiveAnimation b = clip(a);
            if (b == null || !cries(b)) return false;
            RaidDenPlus.LOGGER.debug("Mega fight: {}'s cry gives way to {}", e.getPokemon().getSpecies().getName(),
                    clip.getAnimation().getName());
            unheard(e, state, b);
            return true;
        });
        return false;
    }

    private static boolean crying(PosableState state) {
        float now = state.getAnimationSeconds();
        Float heard = HEARD.get(state);
        if (heard != null && within(now, heard, SAME_CRY)) return true;
        if (state.getPrimaryAnimation() instanceof PrimaryAnimation p && cries(p) && within(now, p.getStarted(), p.getDuration()))
            return true;
        for (ActiveAnimation a : state.getActiveAnimations()) {
            if (clip(a) instanceof BedrockActiveAnimation b && cries(b) && within(now, b.getStartedSeconds(), b.getDuration())) return true;
        }
        return false;
    }

    private static boolean within(float now, float from, float length) {
        return now >= from && now - from < length;
    }

    static Entity entity(PosableState state) {
        try {
            return state.getEntity();
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static BedrockActiveAnimation clip(ActiveAnimation a) {
        return a instanceof PrimaryAnimation p ? clip(p.getAnimation())
                : a instanceof Posing own && own.over() ? null : a instanceof BedrockActiveAnimation b ? b : null;
    }

    static boolean cries(PrimaryAnimation a) {
        BedrockActiveAnimation clip = clip(a);
        return clip != null && cries(clip);
    }

    private static boolean cries(BedrockActiveAnimation clip) {
        return name(clip).contains("cry");
    }

    private static boolean flinches(BedrockActiveAnimation clip) {
        String name = name(clip);
        return name.startsWith("recoil") || name.startsWith("hurt");
    }

    private static String name(BedrockActiveAnimation clip) {
        String name = clip.getAnimation().getName();
        return name.substring(name.lastIndexOf('.') + 1);
    }

    private static boolean clash(BedrockActiveAnimation a, BedrockActiveAnimation b) {
        var other = b.getAnimation().getBoneTimelines();
        for (var bone : a.getAnimation().getBoneTimelines().entrySet()) {
            var same = bone.getValue().getScale().isEmpty() ? null : other.get(bone.getKey());
            if (same != null && !same.getScale().isEmpty()) return true;
        }
        return false;
    }

    private static void sound(PokemonEntity e, PosableState state, BedrockActiveAnimation clip) {
        HEARD.put(state, state.getAnimationSeconds());
        for (BedrockEffectKeyframe effect : clip.getAnimation().getEffects()) {
            if (effect instanceof BedrockSoundKeyframe) {
                effect.run(e, state);
                return;
            }
        }
    }

    private static void unheard(PokemonEntity e, PosableState state, BedrockActiveAnimation clip) {
        HEARD.put(state, state.getAnimationSeconds());
        float into = clip.getStartedSeconds() < 0 ? 0 : state.getAnimationSeconds() - clip.getStartedSeconds();
        for (BedrockEffectKeyframe effect : clip.getAnimation().getEffects()) {
            if (effect instanceof BedrockSoundKeyframe) {
                if (into <= effect.getSeconds()) effect.run(e, state);
                return;
            }
        }
    }

    static void play(PokemonEntity e, int kind) {
        List<String> names = CANDIDATES.get(kind);
        if (names == null || !(e.getDelegate() instanceof PosableState state) || MegaActs.late(e, kind)) return;
        for (String group : groups(e)) {
            for (String name : names) {
                if (!has(group, name)) continue;
                if (name.equals("cry") && MegaCries.play(state)) return;
                try {
                    if (kind == RELEASE_PHYSICAL && MegaActs.stands(state, name) instanceof String other) name = other;
                    boolean whole = (kind == RELEASE_PHYSICAL || kind == RELEASE_SPECIAL)
                            && MegaActs.ownStrike("animation." + group + "." + name);
                    state.addFirstAnimation(new LinkedHashSet<>(
                            List.of(whole ? alone(group, name) : "q.bedrock_stateful('" + group + "', '" + name + "')")));
                } catch (RuntimeException | LinkageError ex) {
                    if (!warned) RaidDenPlus.LOGGER.warn("Mega fight: couldn't play {}'s {} animation", group, name, ex);
                    warned = true;
                }
                return;
            }
        }
        if (names.contains("cry")) MegaCries.play(state);
    }

    private static String knocked(PokemonEntity e) {
        String fall = fall(e);
        return fall == null ? null : alone(KNOCKED, fall);
    }

    private static String fall(PokemonEntity e) {
        boolean mega = mega(e);
        for (String group : groups(e)) {
            if ((!mega || group.contains("_mega")) && has(KNOCKED, group) && fits(e, KNOCKED, group)) return group;
        }
        return null;
    }

    static boolean fits(PokemonEntity e, String file, String name) {
        BedrockAnimation clip = MegaCries.clip(file, name);
        if (clip == null || !(e.getDelegate() instanceof PosableState state)) return true;
        String species = e.getPokemon().getSpecies().getResourceIdentifier().getPath();
        Set<String> aspects = e.getPokemon().getAspects();
        Set<String> were = state.getCurrentAspects();
        state.setCurrentAspects(aspects);
        PosableModel model = VaryingModelRepository.INSTANCE.getPoser(e.getPokemon().getSpecies().getResourceIdentifier(), state);
        state.setCurrentAspects(were);
        boolean lent = SAME_BODY.contains(species)
                && aspects.stream().anyMatch(a -> a.contains("mega_") && !name.startsWith(species + "_" + a.substring(a.indexOf('=') + 1)));
        return model.getRelevantPartsByName().isEmpty() || MegaCries.fits(model, clip, name, lent ? 3 : file.equals(KNOCKED) ? 5 : 10);
    }

    static boolean mega(PokemonEntity e) {
        return mega(e.getPokemon().getAspects());
    }

    static boolean mega(Set<String> aspects) {
        for (String aspect : aspects) {
            if (aspect.substring(aspect.indexOf('=') + 1).startsWith("mega")) return true;
        }
        return false;
    }

    private static String faint(PokemonEntity e) {
        for (String group : groups(e)) {
            if (has(group, "faint")) return alone(group, "faint");
        }
        return "";
    }

    static String alone(String group, String name) {
        return "q.bedrock_primary('" + group + "', '" + name + "', q.curve('one'))";
    }

    static boolean beaten(PokemonEntity e) {
        String own = knocked(e);
        for (String way : own == null ? List.of(faint(e)) : List.of(own, faint(e))) {
            if (way.isEmpty() || !(e.getDelegate() instanceof PosableState state)) continue;
            try {
                state.addFirstAnimation(new LinkedHashSet<>(List.of(way)));
                return true;
            } catch (RuntimeException | LinkageError ex) {
                RaidDenPlus.LOGGER.warn("Mega fight: couldn't play {}'s fall", e.getPokemon().getSpecies().getName(), ex);
            }
        }
        play(e, DOWN);
        return false;
    }

    static void hold(PokemonEntity e) {
        if (!(e.getDelegate() instanceof PosableState state)) return;
        PrimaryAnimation on = state.getPrimaryAnimation();
        if (on == null || state.getAnimationSeconds() - on.getStarted() <= on.getDuration() - 0.15f) return;
        String fall = fall(e);
        if (fall != null && has(KNOCKED, fall + "_rest")) state.addFirstAnimation(new LinkedHashSet<>(List.of(alone(KNOCKED, fall + "_rest"))));
        else MegaFightFreeze.freeze(e.getId(), 3);
    }

    static void asleep(PokemonEntity e) {
        String own = knocked(e);
        if (own != null && !mega(e) && e.getDelegate() instanceof PosableState state) {
            PrimaryAnimation on = state.getPrimaryAnimation();
            if (on == null || state.getAnimationSeconds() - on.getStarted() > on.getDuration() - 0.1f)
                state.addFirstAnimation(new LinkedHashSet<>(List.of(own)));
            return;
        }
        if (e.getEntityData().get(PokemonEntity.getPOSE_TYPE()) != PoseType.SLEEP)
            e.getEntityData().set(PokemonEntity.getPOSE_TYPE(), PoseType.SLEEP);
    }

    static boolean has(String group, String name) {
        try {
            BedrockAnimationRepository repo = BedrockAnimationRepository.INSTANCE;
            return repo.getAnimationOrNull(group, "animation." + group + "." + name) != null
                    || repo.getAnimationOrNull(group, name) != null;
        } catch (RuntimeException | LinkageError ex) {
            return false;
        }
    }

    static List<String> groups(PokemonEntity e) {
        return groups(e.getPokemon().getSpecies().getResourceIdentifier().getPath(), e.getPokemon().getAspects());
    }

    private static final Set<String> SAME_BODY = Set.of("absol", "garchomp", "lucario");

    static List<String> groups(String species, Set<String> aspects) {
        Set<String> out = new LinkedHashSet<>();
        boolean mega = false;
        boolean other = false;
        for (String aspect : aspects) {
            String a = aspect.contains("=") ? aspect.substring(aspect.indexOf('=') + 1) : aspect;
            out.add(species + "_" + a);
            if (a.startsWith("mega")) mega = true;
            if (a.startsWith("mega_") && !SAME_BODY.contains(species)) other = true;
        }
        if (mega && !other) out.add(species + "_mega");
        out.add(species);
        return new ArrayList<>(out);
    }
}
