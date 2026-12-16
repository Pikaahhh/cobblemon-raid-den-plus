package dev.raiddenplus.compat;

import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.config.RaidsConfig;

import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.api.pokemon.evolution.Evolution;
import com.cobblemon.mod.common.api.pokemon.evolution.PreEvolution;
import com.cobblemon.mod.common.pokemon.FormData;
import com.cobblemon.mod.common.pokemon.Species;
import com.necro.raid.dens.common.data.raid.RaidBoss;
import com.necro.raid.dens.common.data.raid.RaidTier;
import com.necro.raid.dens.common.data.raid.RaidType;
import com.necro.raid.dens.common.registry.CustomRaidRegistries;
import com.necro.raid.dens.common.registry.custom.RaidRegistry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Keeps raid bosses suited to their star level. Our boss pool (data/raid_den_plus/raid/boss/t1..t6) has every non-legendary
 * species at every star, and Raid Dens picks by weight within the star alone, so without this a Lotad could be a 5 star boss.
 * Each pick (Raid Dens' RaidRegistry.getRandomRaidBoss, through RaidTierPickMixin) is checked against Scarlet/Violet style rules
 * using Cobblemon's species data, so new species sort themselves: evolution stage (baby Pokémon not counted), whether it evolves
 * further, and base stat total. A pick that doesn't fit is re-rolled.
 * <ul>
 * <li>1 and 2 stars: basic Pokémon that still evolve, or single-stage ones of BST 420 or less.</li>
 * <li>3 stars: anything that still evolves, or single-stage ones of BST 470 or less.</li>
 * <li>4 stars: middle stages, fully evolved ones under BST 500, and single-stage ones of BST 400 to 519.</li>
 * <li>5 stars: fully evolved with BST 470 or more (480 or more for single-stage).</li>
 * <li>6 stars, and other packs' 7 star bosses: fully evolved with BST 500 or more, or a Paradox; never one labelled legendary,
 *     mythical, ultra_beast or restricted, nor a legendary Paradox (OUT, in case Cobblemon doesn't label them). The G-Max bosses
 *     (t6/gmax_&lt;species&gt;, SvRaidStars) are Sword's 5 star Gigantamax den Pokémon whatever their stats, so they always fit (Max dens
 *     only, SvRaidCycle.fitSix).</li>
 * </ul>
 * A species Cobblemon hasn't implemented (or doesn't have at all, for another pack's boss) never fits any star. Other packs'
 * bosses are checked from their species and star as Raid Dens registered them (indexed), since Raid Dens only loads a boss when
 * it is first asked for. With otherPackLegendaries on (RaidsConfig), a legendary, mythical, Ultra Beast or restricted boss from
 * another datapack skips these rules and keeps the star its pack gave it.
 * <p>
 * Our 7 star pool (t7/&lt;species&gt;, a few with a form after an underscore) is the legendary and mythical Pokémon, each with its
 * own Raid Dens boss file, and any of them fits 7 stars once Cobblemon (or a mod) has implemented it. A 7 star pick is any 7
 * star boss that fits, ours or another pack's, by Raid Dens' weights (sevenFor); when none does, the star is rolled again below 7.
 * <p>
 * A boss whose file gives it raid_feature dynamax or force_dynamax (our t7 Max den ones, or another pack's) is only ever the boss of
 * a Max den, and one with raid_feature tera only of a Tera den (denFits). Whether a den is Max is only decided once its boss is
 * picked (SvRaidTypes), so SvRaidCycle swaps a boss that turns out wrong for its den for one picked with the den's kind known
 * (pickFor). A 7 star Tera den takes its boss's own Tera type (sevenTera).
 */
public final class SvRaidTiers {
    private static final Pattern OURS = Pattern.compile("t([1-7])/(?:" + SvRaidStars.GMAX + ")?(.+)");
    private static final ThreadLocal<Boolean> REPICKING = ThreadLocal.withInitial(() -> false);
    /** The Tera types the current pick was asked for, which RaidPickAnyTypeMixin takes off the call (null for any). */
    private static final ThreadLocal<List<RaidType>> REQUESTED = new ThreadLocal<>();
    /** Whether the den the current pick is for is a Max den (pickFor), or null when that isn't known yet. */
    private static final ThreadLocal<Boolean> DEN_MAX = new ThreadLocal<>();
    /** Raid Dens' default 6 star boss level, and Scarlet and Violet's (raid_enemy_06). */
    private static final int SIX_STAR_DEFAULT = 75, SIX_STAR_LEVEL = 90;

    private SvRaidTiers() {
    }

    record Kind(String species, int stage, int stages, int bst, boolean evolves, Set<String> labels, boolean implemented) {
    }

    /** A 7 star boss's Tera type, and its crystal's type: the Tera type, or the raid_type where that is Stellar (null for neither). */
    private record Seven(RaidType tera, @Nullable RaidType crystal) {
    }

    /** Other packs' and our 7 star bosses' species, by id, as Raid Dens registered them (indexed). */
    private static final Map<ResourceLocation, String> SPECIES = new ConcurrentHashMap<>();
    /** 7 star bosses that can be rolled, ours and other packs'. */
    private static final Set<ResourceLocation> SEVENS = ConcurrentHashMap.newKeySet();
    /** Bosses their file makes Dynamax (true) or Tera (false) bosses. Any other can be either. */
    private static final Map<ResourceLocation, Boolean> MAX_ONLY = new ConcurrentHashMap<>();
    /** 7 star bosses' Tera type from their file (its tera_type, or else its raid_type), and the type their den's crystal takes. */
    private static final Map<ResourceLocation, Seven> TERA = new ConcurrentHashMap<>();
    /** Whether any 7 star boss fits, worked out at most every SEVENS_CHECK ms (sevens). */
    private static volatile long sevensAt = 0;
    private static volatile boolean sevensFit;
    private static final long SEVENS_CHECK = 5000;
    private static final Set<String> NOT_SIX = Set.of("legendary", "mythical", "ultra_beast", "restricted");
    private static final Set<String> OUT = Set.of("koraidon", "miraidon", "walkingwake", "ironleaves", "gougingfire", "ragingbolt",
            "ironboulder", "ironcrown");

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
     * Called from RaidPickAnyTypeMixin at the start of getRandomRaidBoss: an adventure boss (Raid Dens' raids of several battles in a
     * row) is never picked, since our dens, lobby and intro run one boss each. Our pool has none; this keeps out any a datapack adds.
     */
    public static Boolean noAdventure(@Nullable Boolean adventure) {
        return Boolean.FALSE;
    }

    /**
     * Called from RaidTierPickMixin when getRandomRaidBoss returns: the pick if it fits, otherwise a re-roll (with the same
     * arguments) that does. A pick fits when its species suits its star level and, for a boss that isn't one of ours, its type is
     * one of those asked for. Other packs' bosses are judged from what was noted as Raid Dens registered them (indexed), so the
     * rules hold on the first roll too, before Raid Dens has loaded the boss.
     * <p>
     * A 7 star pick that doesn't fit is swapped for one that does (sevenFor). When none does, the star is rolled again below 7
     * (SvRaidStars.again) and the boss picked from that.
     */
    public static @Nullable ResourceLocation check(@Nullable ResourceLocation picked, RandomSource random, Level level, List<RaidTier> tiers,
                                                   List<RaidType> types, List<String> features, @Nullable Boolean adventure) {
        if (REPICKING.get()) return picked;
        List<RaidType> requested = REQUESTED.get();
        REQUESTED.remove();
        if (picked == null) return null;
        try {
            ResourceLocation id = picked, kept = picked;
            String why = null;
            for (int tries = 0; tries < 60; tries++) {
                int stars = starsOf(id);
                String unfit = !ours(id) && !asked(requested, id) ? id + " isn't one of the types asked for" : null;
                Boolean max = DEN_MAX.get();
                if (unfit == null && max != null && !denFits(id, max)) unfit = id + " can't be the boss of a " + (max ? "Max" : "Tera") + " den";
                if (unfit == null) {
                    if (stars <= 0 || SvRaidStars.gmax(id)) return id;
                    unfit = unfitFor(stars, id);
                }
                if (unfit == null) {
                    if (RaidDenPlus.LOGGER.isDebugEnabled()) {
                        Kind k = kind(speciesFor(id));
                        RaidDenPlus.LOGGER.debug("{}\u2605 boss {}{}{}", stars, id,
                                k == null ? "" : " (" + k.species + ", stage " + (k.stage + 1) + " of " + k.stages + ", BST " + k.bst + ")",
                                why == null ? "" : " after " + tries + " re-pick(s), the first unfit: " + why);
                    }
                    return id;
                }
                if (why == null) why = unfit;
                if (stars == 7) {
                    ResourceLocation other = sevenFor(random, requested, features);
                    if (other != null) {
                        id = other;
                        continue;
                    }
                    // no 7 star boss fits this roll: a lower star, as for a star that's turned off
                    RaidTier lower = SvRaidStars.again(random, 6);
                    RaidDenPlus.LOGGER.debug("no 7 star boss fits ({}): {} stars instead", why, lower.ordinal() + 1);
                    tiers = List.of(lower);
                    id = repick(random, level, tiers, types, features, adventure);
                    if (id == null) break;
                    kept = id;
                    continue;
                }
                id = repick(random, level, tiers, types, features, adventure);
                if (id == null) break;
            }
            RaidDenPlus.LOGGER.debug("no fitting boss found in 60 re-picks ({}): {} kept", why, kept);
            return kept;
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't check raid boss pick {}, keeping it", picked, e);
            return picked;
        }
    }

    /**
     * Called from RaidBossIndexMixin as Raid Dens registers a boss from its file: notes the species of another pack's boss or one of
     * our 7 star ones, and whether it is a 7 star one that can be rolled (with its Tera type) or a Dynamax or Tera one (denFits).
     * Raid Dens keeps the boss itself on disk until it is asked for.
     */
    public static void indexed(RaidBoss boss) {
        ResourceLocation id = boss.getId();
        if (id == null || !otherPack(id) && !ourSeven(id)) return;
        sevensAt = 0;
        PokemonProperties props = pokemon(boss);
        String species = props == null ? null : props.getSpecies();
        if (species != null) SPECIES.put(id, species);
        else SPECIES.remove(id);
        boolean seven = boss.getTier() == RaidTier.TIER_SEVEN;
        if (seven && boss.getWeight() != null && boss.getWeight() > 0) SEVENS.add(id);
        else SEVENS.remove(id);
        TERA.remove(id);
        if (seven && species != null) noteTera(id, props, boss.getType());
        String feature = boss.getFeature();
        if (Boolean.TRUE.equals(boss.getForceDynamax()) || "dynamax".equalsIgnoreCase(feature)) MAX_ONLY.put(id, true);
        else if ("tera".equalsIgnoreCase(feature)) MAX_ONLY.put(id, false);
        else MAX_ONLY.remove(id);
    }

    /** A boss file's Pokémon. Raid Dens moves it out of the boss once the file is read (getBoss then only has the defaults it added),
     *  so this asks for the whole of it. */
    static @Nullable PokemonProperties pokemon(RaidBoss boss) {
        PokemonProperties props = boss.getBossProperties();
        return props != null ? props : boss.getBoss();
    }

    private static void noteTera(ResourceLocation id, @Nullable PokemonProperties props, @Nullable RaidType type) {
        RaidType tera = teraOf(props, type);
        if (tera != null) TERA.put(id, new Seven(tera, plain(tera) ? tera : plain(type) ? type : null));
    }

    /** A 7 star boss's Tera type, read from its boss when the index doesn't have it yet (Raid Dens may only fill in a boss's Pokémon
     *  after registering it). */
    private static @Nullable Seven seven(@Nullable ResourceLocation id) {
        if (id == null) return null;
        Seven seven = TERA.get(id);
        if (seven != null || !SEVENS.contains(id)) return seven;
        RaidBoss boss = CustomRaidRegistries.RAID_REGISTRY.getRaidBoss(id);
        PokemonProperties props = boss == null ? null : pokemon(boss);
        if (props == null || props.getSpecies() == null) return null;
        noteTera(id, props, boss.getType());
        return TERA.get(id);
    }

    /** The Tera type in a boss file: its tera_type, or else its raid_type. Null for neither. */
    private static @Nullable RaidType teraOf(@Nullable PokemonProperties props, @Nullable RaidType type) {
        String tera = props == null ? null : props.getTeraType();
        if (tera != null) {
            try {
                return RaidType.valueOf(tera.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                // not one Raid Dens has: the raid_type instead
            }
        }
        return type == null || type == RaidType.NONE ? null : type;
    }

    /** One of the 18 types a crystal can show (not None, or Stellar, which on a crystal means a Max den). */
    private static boolean plain(@Nullable RaidType type) {
        return type != null && type != RaidType.NONE && type != RaidType.STELLAR;
    }

    /** Called from RaidBossIndexMixin when Raid Dens clears its bosses for a reload. */
    public static void forget() {
        SPECIES.clear();
        SEVENS.clear();
        MAX_ONLY.clear();
        TERA.clear();
        sevensAt = 0;
    }

    /** Whether this boss may be the boss of a Max den (max) or a Tera den: any boss but a Dynamax or Tera one (indexed). */
    static boolean denFits(ResourceLocation id, boolean max) {
        Boolean only = MAX_ONLY.get(id);
        return only == null || only == max;
    }

    /** A boss of these stars for a den known to be Max (max) or Tera, picked as Raid Dens picks and checked as any pick is, but never
     *  one that can't be that den's boss (SvRaidCycle). Null when Raid Dens picks nothing. */
    static @Nullable ResourceLocation pickFor(RandomSource random, Level level, RaidTier tier, boolean max) {
        DEN_MAX.set(max);
        try {
            return CustomRaidRegistries.RAID_REGISTRY.getRandomRaidBoss(random, level, tier, null, null, false);
        } finally {
            DEN_MAX.remove();
        }
    }

    /** Whether this boss's file makes it a Dynamax boss (indexed), such as another pack's 6 star one for a Max den (SvRaidCycle). */
    static boolean dynamaxOnly(ResourceLocation id) {
        return Boolean.TRUE.equals(MAX_ONLY.get(id));
    }

    /** The Tera type of a 7 star boss from its file (tera_type, or else raid_type), or null when it has none or isn't 7 stars. */
    static @Nullable RaidType sevenTera(@Nullable ResourceLocation id) {
        Seven seven = seven(id);
        return seven == null ? null : seven.tera;
    }

    /** The type a 7 star boss's Tera den crystal takes (SvRaidStars.crystalType), or null for a random one. */
    static @Nullable RaidType sevenCrystal(@Nullable ResourceLocation id) {
        Seven seven = seven(id);
        return seven == null ? null : seven.crystal;
    }

    /** Whether any 7 star boss, ours or another pack's, fits 7 stars now (SvRaidStars.offered). Our legendaries only count once
     *  implemented, which other mods can do as they load, so this is worked out again every few seconds. */
    static boolean sevens() {
        long now = System.currentTimeMillis();
        if (now - sevensAt < SEVENS_CHECK) return sevensFit;
        boolean fit = false;
        for (ResourceLocation id : List.copyOf(SEVENS)) {
            if (unfitFor(7, id) == null) {
                fit = true;
                break;
            }
        }
        sevensFit = fit;
        sevensAt = now;
        return fit;
    }

    /** Whether this boss is another pack's: not ours, and not one of Raid Dens' own (which RaidBossPoolMixin never loads). */
    static boolean otherPack(ResourceLocation id) {
        return !ours(id) && !id.getNamespace().equals("cobblemonraiddens");
    }

    private static boolean ours(ResourceLocation id) {
        return id.getNamespace().equals(RaidDenPlus.NAMESPACE);
    }

    /** Whether this boss is one of our 7 star legendaries (t7/...). */
    private static boolean ourSeven(ResourceLocation id) {
        return ours(id) && id.getPath().startsWith("t7/");
    }

    /** The stars of this boss: ours by its id (t&lt;star&gt;/...), any other by Raid Dens' index. 0 when it has no such boss. */
    static int starsOf(ResourceLocation id) {
        Matcher m = OURS.matcher(id.getPath());
        if (ours(id) && m.matches()) return Integer.parseInt(m.group(1));
        RaidTier tier = tierOf(id);
        return tier == null ? 0 : tier.ordinal() + 1;
    }

    /** The species name in this boss's file: as noted when it was registered (another pack's, or one of our 7 star ones, whose id
     *  can carry a form), ours by its id, or failing that from the boss once Raid Dens has loaded it. Null when unknown. */
    private static @Nullable String speciesFor(ResourceLocation id) {
        String noted = SPECIES.get(id);
        if (noted != null) return noted;
        Matcher m = OURS.matcher(id.getPath());
        if (ours(id) && m.matches() && !ourSeven(id)) return m.group(2);
        RaidBoss boss = CustomRaidRegistries.RAID_REGISTRY.getRaidBoss(id);
        PokemonProperties props = boss == null ? null : pokemon(boss);
        String species = props == null ? null : props.getSpecies();
        if (species != null && (ourSeven(id) || otherPack(id))) SPECIES.put(id, species);
        return species;
    }

    /**
     * Why this boss doesn't fit these stars, or null when it does. Our 7 star legendaries fit once implemented; with
     * otherPackLegendaries on, another pack's legendary keeps the star its pack gave it. Another pack's boss naming a species
     * Cobblemon doesn't have never fits, nor does one of our 7 star ones; one of our other bosses whose species can't be read is let
     * through, as is another pack's boss whose species isn't named.
     */
    private static @Nullable String unfitFor(int stars, ResourceLocation id) {
        boolean others = RaidsConfig.otherPackLegendaries();
        String speciesName = speciesFor(id);
        Kind k = kind(speciesName);
        if (ourSeven(id)) {
            if (k == null) return id + " (" + speciesName + ") isn't a species Cobblemon has";
            return k.implemented ? null : k.species + " (not implemented) doesn't fit " + stars + " stars";
        }
        if (k == null) return ours(id) || speciesName == null ? null : id + " (" + speciesName + ") isn't a species Cobblemon has";
        String unfit = unfit(stars, k);
        // otherPackLegendaries: another pack's legendary keeps the star its pack gave it
        if (unfit != null && k.implemented && others && otherPack(id) && special(k)) unfit = null;
        return unfit == null ? null : k.species + " " + unfit;
    }

    /**
     * A 7 star boss for a pick, ours or another pack's, by Raid Dens' weights: one that fits, of a type asked for (another pack's)
     * and with a feature asked for, never an adventure boss, and one that may be the boss of the den when that is known (pickFor).
     * Null when none does.
     */
    private static @Nullable ResourceLocation sevenFor(RandomSource random, @Nullable List<RaidType> requested, @Nullable List<String> features) {
        RaidRegistry registry = CustomRaidRegistries.RAID_REGISTRY;
        BitSet adventures = registry.adventureBitSet();
        List<ResourceLocation> ids = new ArrayList<>();
        List<Double> weights = new ArrayList<>();
        double total = 0;
        for (ResourceLocation id : List.copyOf(SEVENS)) {
            Integer index = registry.getIndex(id);
            if (index == null || adventures != null && adventures.get(index) || !featured(registry, features, index)) continue;
            if (!ours(id) && !asked(requested, id) || unfitFor(7, id) != null || DEN_MAX.get() != null && !denFits(id, DEN_MAX.get())) continue;
            double weight = registry.getWeight(index);
            if (weight <= 0) continue;
            ids.add(id);
            weights.add(weight);
            total += weight;
        }
        double roll = random.nextDouble() * total;
        for (int i = 0; i < ids.size(); i++) if ((roll -= weights.get(i)) < 0) return ids.get(i);
        return ids.isEmpty() ? null : ids.getLast();
    }

    /** Whether the boss at this index has one of the features asked for (any, when none were). */
    private static boolean featured(RaidRegistry registry, @Nullable List<String> features, int index) {
        if (features == null || features.isEmpty()) return true;
        for (String feature : features) {
            BitSet with = feature == null ? null : registry.getBitSet(feature.toLowerCase(Locale.ROOT));
            if (with != null && with.get(index)) return true;
        }
        return false;
    }

    /** Whether this boss's own type is among those asked for (any, when none were). */
    private static boolean asked(@Nullable List<RaidType> requested, ResourceLocation id) {
        if (requested == null || requested.isEmpty() || !CustomRaidRegistries.RAID_REGISTRY.exists(id)) return true;
        return requested.contains(typeOf(id));
    }

    /** The star tier Raid Dens has this boss under, or null when it has no such boss. */
    static @Nullable RaidTier tierOf(ResourceLocation id) {
        RaidRegistry registry = CustomRaidRegistries.RAID_REGISTRY;
        Integer index = registry.getIndex(id);
        if (index == null) return null;
        for (RaidTier tier : RaidTier.values()) {
            BitSet bosses = registry.getBitSet(tier);
            if (bosses != null && bosses.get(index)) return tier;
        }
        return null;
    }

    /** The type Raid Dens has this boss under (our bosses' is a placeholder), or null when it has no such boss. */
    static @Nullable RaidType typeOf(ResourceLocation id) {
        RaidRegistry registry = CustomRaidRegistries.RAID_REGISTRY;
        Integer index = registry.getIndex(id);
        if (index == null) return null;
        for (RaidType type : RaidType.values()) {
            BitSet bosses = registry.getBitSet(type);
            if (bosses != null && bosses.get(index)) return type;
        }
        return null;
    }

    private static @Nullable ResourceLocation repick(RandomSource random, Level level, List<RaidTier> tiers, List<RaidType> types, List<String> features,
                                                     @Nullable Boolean adventure) {
        REPICKING.set(true);
        try {
            return CustomRaidRegistries.RAID_REGISTRY.getRandomRaidBoss(random, level, tiers, types, features, adventure);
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

    /** Whether this boss fits 7 stars by the same rules as check (SvRaidStars.keeps). */
    static boolean fitsSeven(ResourceLocation id) {
        return unfitFor(7, id) == null;
    }

    /** Whether the boss with this id fits these stars by the same rules as check, whoever's it is (SvRaidCycle.sixFor). A G-Max boss
     *  always does; one whose species can't be read doesn't. */
    static boolean fits(int stars, ResourceLocation id) {
        return SvRaidStars.gmax(id) || kind(speciesFor(id)) != null && unfitFor(stars, id) == null;
    }

    /** Labelled legendary, mythical, Ultra Beast or restricted, or a legendary Paradox. */
    static boolean special(Kind k) {
        if (OUT.contains(k.species)) return true;
        for (String label : k.labels) if (NOT_SIX.contains(label)) return true;
        return false;
    }

    /** Why this kind doesn't fit the star level, or null when it does. */
    static @Nullable String unfit(int stars, Kind k) {
        boolean single = k.stage == 0 && !k.evolves;
        boolean fits = switch (stars) {
            case 1, 2 -> k.stage == 0 && k.evolves || single && k.bst <= 420;
            case 3 -> k.evolves || single && k.bst <= 470;
            case 4 -> k.stage >= 1 && k.evolves || k.stage >= 1 && !k.evolves && k.bst < 500 || single && k.bst >= 400 && k.bst < 520;
            case 5 -> !k.evolves && (k.stage >= 1 ? k.bst >= 470 : k.bst >= 480);
            default -> !k.evolves && k.bst >= 500 || k.labels.contains("paradox");
        };
        if (fits && stars >= 6) {
            for (String label : k.labels) if (NOT_SIX.contains(label)) return "(labelled " + label + ") doesn't fit " + stars + " stars";
            if (OUT.contains(k.species)) return "(a legendary Paradox) doesn't fit " + stars + " stars";
        }
        // other packs' boss files can name species Cobblemon has no model for yet
        if (!k.implemented) return "(not implemented) doesn't fit " + stars + " stars";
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
        Set<String> labels = new HashSet<>(species.getLabels());
        labels.addAll(form.getLabels());
        return new Kind(species.getResourceIdentifier().getPath(), stage, stage + 1 + after, bst, after > 0, labels, species.getImplemented());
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
