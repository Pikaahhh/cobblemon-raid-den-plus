package dev.raiddenplus.compat;

import dev.raiddenplus.RaidDenPlus;

import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.api.pokemon.evolution.Evolution;
import com.cobblemon.mod.common.api.pokemon.evolution.PreEvolution;
import com.cobblemon.mod.common.pokemon.FormData;
import com.cobblemon.mod.common.pokemon.Species;
import com.necro.raid.dens.common.data.raid.RaidBoss;
import com.necro.raid.dens.common.data.raid.RaidTier;
import com.necro.raid.dens.common.data.raid.RaidType;
import com.necro.raid.dens.common.registry.RaidRegistry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Keeps raid bosses suited to their star level. Our boss pool (data/raid_den_plus/raid/boss/t1..t7) has every non-legendary
 * species at every star, and Raid Dens picks by weight within the star alone, so without this a Lotad could be a 5 star boss.
 * Each pick (RaidRegistry.getRandomRaidBoss, through RaidTierPickMixin) is checked against Scarlet/Violet style rules using
 * Cobblemon's species data, so new species sort themselves: evolution stage (baby Pokémon not counted), whether it evolves
 * further, and base stat total. A pick that doesn't fit is re-rolled.
 * <ul>
 * <li>1 and 2 stars: basic Pokémon that still evolve, or single-stage ones of BST 420 or less.</li>
 * <li>3 stars: anything that still evolves, or single-stage ones of BST 470 or less.</li>
 * <li>4 stars: middle stages, fully evolved ones under BST 500, and single-stage ones of BST 400 to 519.</li>
 * <li>5 stars: fully evolved with BST 470 or more (480 or more for single-stage).</li>
 * <li>6 and 7 stars: fully evolved with BST 500 or more.</li>
 * </ul>
 */
public final class SvRaidTiers {
    private static final Pattern OURS = Pattern.compile("t([1-7])/(.+)");
    private static final ThreadLocal<Boolean> REPICKING = ThreadLocal.withInitial(() -> false);
    /** The Tera types the current pick was asked for, which RaidPickAnyTypeMixin takes off the call (null for any). */
    private static final ThreadLocal<List<RaidType>> REQUESTED = new ThreadLocal<>();
    /** Raid Dens' default 6 star boss level, and Scarlet and Violet's (raid_enemy_06). */
    private static final int SIX_STAR_DEFAULT = 75, SIX_STAR_LEVEL = 90;

    private SvRaidTiers() {
    }

    record Kind(String species, int stage, int stages, int bst, boolean evolves) {
    }

    /**
     * Called from RaidPickAnyTypeMixin at the start of getRandomRaidBoss: remembers the Tera types asked for and returns null, so
     * Raid Dens picks from every type. Our own bosses only carry a placeholder type (each raid's Tera type is rolled on its crystal,
     * SvRaidTypes); other mods' bosses are held to the types asked for in check.
     */
    public static @Nullable List<RaidType> anyType(@Nullable List<RaidType> types) {
        if (!REPICKING.get()) REQUESTED.set(types);
        return null;
    }

    /**
     * Called from RaidTierPickMixin when getRandomRaidBoss returns: the pick if it fits, otherwise a re-roll (with the same
     * arguments) that does. A pick fits when its species suits its star level and, for a boss that isn't one of ours, its type is
     * one of those asked for.
     */
    public static @Nullable ResourceLocation check(@Nullable ResourceLocation picked, RandomSource random, Level level, List<RaidTier> tiers,
                                                   List<RaidType> types, List<String> features) {
        if (REPICKING.get()) return picked;
        List<RaidType> requested = REQUESTED.get();
        REQUESTED.remove();
        if (picked == null) return null;
        try {
            ResourceLocation id = picked;
            String why = null;
            for (int tries = 0; tries < 60; tries++) {
                int stars;
                String speciesName;
                Matcher ours = OURS.matcher(id.getPath());
                if (id.getNamespace().equals(RaidDenPlus.NAMESPACE) && ours.matches()) {
                    // Our own bosses carry the star and species in the id. Raid Dens only loads a boss when it is first asked
                    // for, so one that was just picked usually can't be looked up yet.
                    stars = Integer.parseInt(ours.group(1));
                    speciesName = ours.group(2);
                } else {
                    if (!asked(requested, id)) {
                        if (why == null) why = id + " isn't one of the types asked for";
                        id = repick(random, level, tiers, types, features);
                        if (id == null) break;
                        continue;
                    }
                    RaidBoss boss = RaidRegistry.getRaidBoss(id);
                    if (boss == null) return id;
                    stars = boss.getTier().ordinal() + 1;
                    PokemonProperties props = boss.getBoss();
                    speciesName = props == null ? null : props.getSpecies();
                }
                Kind k = kind(speciesName);
                if (k == null || stars <= 0) return id;
                String unfit = unfit(stars, k);
                if (unfit == null) {
                    RaidDenPlus.LOGGER.debug("{}\u2605 boss {} (stage {} of {}, BST {}){}", stars, k.species, k.stage + 1, k.stages, k.bst,
                            why == null ? "" : " after " + tries + " re-pick(s), the first unfit: " + why);
                    return id;
                }
                if (why == null) why = k.species + " " + unfit;
                id = repick(random, level, tiers, types, features);
                if (id == null) break;
            }
            RaidDenPlus.LOGGER.debug("no fitting boss found in 60 re-picks ({}): {} kept", why, picked);
            return picked;
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't check raid boss pick {}, keeping it", picked, e);
            return picked;
        }
    }

    /** Whether this boss's own type is among those asked for (any, when none were). */
    private static boolean asked(@Nullable List<RaidType> requested, ResourceLocation id) {
        if (requested == null || requested.isEmpty() || !RaidRegistry.RAID_INDEX.containsKey(id)) return true;
        return requested.contains(RaidRegistry.getTierAndType(id).getSecond());
    }

    private static @Nullable ResourceLocation repick(RandomSource random, Level level, List<RaidTier> tiers, List<RaidType> types, List<String> features) {
        REPICKING.set(true);
        try {
            return RaidRegistry.getRandomRaidBoss(random, level, tiers, types, features);
        } finally {
            REPICKING.set(false);
        }
    }

    /**
     * The level a boss is created at in one of our dens (RaidSixLevelMixin): 6 star bosses are Lv. 90 as in Scarlet and Violet where
     * Raid Dens' config is left at its default of 75. Any other configured level is kept.
     */
    public static int bossLevel(RaidTier tier, int configured) {
        return tier == RaidTier.TIER_SIX && configured == SIX_STAR_DEFAULT ? SIX_STAR_LEVEL : configured;
    }

    static int stars(String tier) {
        return switch (tier) {
            case "TIER_ONE" -> 1;
            case "TIER_TWO" -> 2;
            case "TIER_THREE" -> 3;
            case "TIER_FOUR" -> 4;
            case "TIER_FIVE" -> 5;
            case "TIER_SIX" -> 6;
            case "TIER_SEVEN" -> 7;
            default -> 0;
        };
    }

    /** Why this kind doesn't fit the star level, or null when it does. */
    static @Nullable String unfit(int stars, Kind k) {
        boolean single = k.stage == 0 && !k.evolves;
        boolean fits = switch (stars) {
            case 1, 2 -> k.stage == 0 && k.evolves || single && k.bst <= 420;
            case 3 -> k.evolves || single && k.bst <= 470;
            case 4 -> k.stage >= 1 && k.evolves || k.stage >= 1 && !k.evolves && k.bst < 500 || single && k.bst >= 400 && k.bst < 520;
            case 5 -> !k.evolves && (k.stage >= 1 ? k.bst >= 470 : k.bst >= 480);
            default -> !k.evolves && k.bst >= 500;
        };
        if (fits) return null;
        return "(stage " + (k.stage + 1) + " of " + k.stages + ", BST " + k.bst + (k.evolves ? ", evolves" : ", fully evolved") + ") doesn't fit " + stars + " stars";
    }

    static @Nullable Kind kind(@Nullable String speciesName) {
        if (speciesName == null) return null;
        Species species = speciesOf(speciesName);
        if (species == null) return null;
        FormData form = species.getStandardForm();
        int stage = 0;
        FormData at = form;
        for (int i = 0; i < 4; i++) {
            PreEvolution pre = at.getPreEvolution();
            if (pre == null) break;
            at = pre.getForm();
            if (!at.getLabels().contains(BABY) && !pre.getSpecies().getLabels().contains(BABY)) stage++;
        }
        int after = depth(form, 0);
        int bst = 0;
        for (int each : form.getBaseStats().values()) bst += each;
        return new Kind(species.getResourceIdentifier().getPath(), stage, stage + 1 + after, bst, after > 0);
    }

    /** How many evolutions follow this form, along the longest line. */
    private static int depth(FormData form, int seen) {
        if (seen > 3) return 0;
        int best = 0;
        for (Evolution evolution : form.getEvolutions()) {
            String next = evolution.getResult().getSpecies();
            Species s = next == null ? null : speciesOf(next);
            if (s == null) continue;
            best = Math.max(best, 1 + depth(s.getStandardForm(), seen + 1));
        }
        return best;
    }

    private static final String BABY = "baby";

    private static @Nullable Species speciesOf(@Nullable String name) {
        if (name == null || name.isBlank()) return null;
        ResourceLocation id = ResourceLocation.tryParse(name.contains(":") ? name : "cobblemon:" + name);
        return id == null ? null : PokemonSpecies.INSTANCE.getByIdentifier(id);
    }
}
