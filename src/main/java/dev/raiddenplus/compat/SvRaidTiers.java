package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.api.pokemon.evolution.Evolution;
import com.cobblemon.mod.common.api.pokemon.evolution.PreEvolution;
import com.cobblemon.mod.common.pokemon.FormData;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.Species;
import com.necro.raid.dens.common.CobblemonRaidDens;
import com.necro.raid.dens.common.config.TierConfig;
import com.necro.raid.dens.common.data.raid.RaidBoss;
import com.necro.raid.dens.common.data.raid.RaidTier;
import com.necro.raid.dens.common.data.raid.RaidType;
import com.necro.raid.dens.common.registry.CustomRaidRegistries;
import com.necro.raid.dens.common.registry.custom.RaidRegistry;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.config.RaidsConfig;
import dev.raiddenplus.megaden.MegaDens;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Keeps raid bosses suited to their star level. */
public final class SvRaidTiers {
    private static final Pattern OURS = Pattern.compile("t([1-7])/(?:" + SvRaidStars.GMAX + ")?(.+)");
    private static final ThreadLocal<Boolean> REPICKING = ThreadLocal.withInitial(() -> false);
    private static final ThreadLocal<List<RaidType>> REQUESTED = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> DEN_MAX = new ThreadLocal<>();
    private static final int SIX_STAR_DEFAULT = 75;
    private static final int SIX_STAR_LEVEL = 90;

    private SvRaidTiers() {
    }

    record Kind(String species, String form, int stage, int stages, int bst, boolean evolves, Set<String> labels, boolean implemented) {
        String name() {
            return form.isEmpty() ? species : species + "-" + form;
        }
    }

    private record Seven(RaidType tera, @Nullable RaidType crystal) {
    }

    private static final Map<ResourceLocation, String> SPECIES = new ConcurrentHashMap<>();
    private static final Set<ResourceLocation> SEVENS = ConcurrentHashMap.newKeySet();
    private static final Map<ResourceLocation, Boolean> MAX_ONLY = new ConcurrentHashMap<>();
    private static final Map<ResourceLocation, Seven> TERA = new ConcurrentHashMap<>();
    private static volatile long sevensAt = 0;
    private static volatile boolean sevensFit;
    private static final long SEVENS_CHECK = 5000;
    private static final Set<String> NOT_SIX = Set.of("legendary", "mythical", "ultra_beast", "restricted");
    private static final Set<String> OUT = Set.of("koraidon", "miraidon", "walkingwake", "ironleaves", "gougingfire", "ragingbolt",
            "ironboulder", "ironcrown");

    public static @Nullable List<RaidType> anyType(@Nullable List<RaidType> types) {
        if (StandardDens.picking()) return types;
        if (!REPICKING.get()) REQUESTED.set(types);
        return null;
    }

    public static @Nullable Boolean noAdventure(@Nullable Boolean adventure) {
        return StandardDens.picking() ? adventure : Boolean.FALSE;
    }

    public static @Nullable ResourceLocation check(@Nullable ResourceLocation picked, RandomSource random, Level level,
            List<RaidTier> tiers, List<RaidType> types, List<String> features, @Nullable Boolean adventure) {
        if (REPICKING.get() || StandardDens.picking()) return picked;
        List<RaidType> requested = REQUESTED.get();
        REQUESTED.remove();
        if (picked == null || MegaDens.is(picked)) return picked;
        try {
            ResourceLocation id = picked;
            ResourceLocation kept = picked;
            String why = null;
            for (int tries = 0; tries < 60; tries++) {
                if (MegaDens.is(id)) return id;
                int stars = starsOf(id);
                String unfit = !ours(id) && !asked(requested, id) ? id + " isn't one of the types asked for" : null;
                Boolean max = DEN_MAX.get();
                if (unfit == null && max != null && !denFits(id, max))
                    unfit = id + " can't be the boss of a " + (max ? "Max" : "Tera") + " den";
                if (unfit == null) {
                    if (stars <= 0 || SvRaidStars.gmax(id)) return id;
                    unfit = unfitFor(stars, id);
                }
                if (unfit == null) {
                    if (RaidDenPlus.LOGGER.isDebugEnabled()) {
                        Kind k = kind(speciesFor(id));
                        RaidDenPlus.LOGGER.debug("{}\u2605 boss {}{}{}", stars, id,
                                k == null ? "" : " (" + k.name() + ", stage " + (k.stage + 1) + " of " + k.stages + ", BST " + k.bst + ")",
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
                    RaidTier lower = SvRaidStars.again(random, 6);
                    RaidDenPlus.LOGGER.debug("No 7 star boss fits ({}): {} stars instead", why, lower.ordinal() + 1);
                    tiers = List.of(lower);
                    id = repick(random, level, tiers, types, features, adventure);
                    if (id == null) break;
                    kept = id;
                    continue;
                }
                id = repick(random, level, tiers, types, features, adventure);
                if (id == null) break;
            }
            RaidDenPlus.LOGGER.debug("No fitting boss found in 60 re-picks ({}): {} kept", why, kept);
            return kept;
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't check raid boss pick {}, keeping it", picked, e);
            return picked;
        }
    }

    public static void indexed(RaidBoss boss) {
        ResourceLocation id = boss.getId();
        if (id == null || !otherPack(id) && !ourSeven(id) || "mega".equalsIgnoreCase(boss.getFeature())) return;
        sevensAt = 0;
        PokemonProperties props = pokemon(boss);
        String species = props == null ? null : nameOf(props);
        if (species != null) {
            SPECIES.put(id, species);
        } else {
            SPECIES.remove(id);
        }
        boolean seven = boss.getTier() == RaidTier.TIER_SEVEN;
        if (seven && boss.getWeight() != null && boss.getWeight() > 0) {
            SEVENS.add(id);
        } else {
            SEVENS.remove(id);
        }
        TERA.remove(id);
        if (seven && species != null) noteTera(id, props, boss.getType());
        String feature = boss.getFeature();
        if (Boolean.TRUE.equals(boss.getForceDynamax()) || "dynamax".equalsIgnoreCase(feature)) {
            MAX_ONLY.put(id, true);
        } else if ("tera".equalsIgnoreCase(feature)) {
            MAX_ONLY.put(id, false);
        } else {
            MAX_ONLY.remove(id);
        }
    }

    static @Nullable PokemonProperties pokemon(RaidBoss boss) {
        PokemonProperties props = boss.getBossProperties();
        return props != null ? props : boss.getBoss();
    }

    private static void noteTera(ResourceLocation id, @Nullable PokemonProperties props, @Nullable RaidType type) {
        RaidType tera = teraOf(props, type);
        if (tera != null) TERA.put(id, new Seven(tera, plain(tera) ? tera : plain(type) ? type : null));
    }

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

    private static @Nullable RaidType teraOf(@Nullable PokemonProperties props, @Nullable RaidType type) {
        String tera = props == null ? null : props.getTeraType();
        if (tera != null) {
            try {
                return RaidType.valueOf(tera.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
            }
        }
        return type == null || type == RaidType.NONE ? null : type;
    }

    private static boolean plain(@Nullable RaidType type) {
        return type != null && type != RaidType.NONE && type != RaidType.STELLAR;
    }

    public static void forget() {
        SPECIES.clear();
        SEVENS.clear();
        MAX_ONLY.clear();
        TERA.clear();
        sevensAt = 0;
    }

    static boolean denFits(ResourceLocation id, boolean max) {
        Boolean only = MAX_ONLY.get(id);
        return only == null || only == max;
    }

    static @Nullable ResourceLocation pickFor(RandomSource random, Level level, RaidTier tier, boolean max) {
        DEN_MAX.set(max);
        try {
            return CustomRaidRegistries.RAID_REGISTRY.getRandomRaidBoss(random, level, tier, null, null, false);
        } finally {
            DEN_MAX.remove();
        }
    }

    static boolean dynamaxOnly(ResourceLocation id) {
        return Boolean.TRUE.equals(MAX_ONLY.get(id));
    }

    static @Nullable RaidType sevenTera(@Nullable ResourceLocation id) {
        Seven seven = seven(id);
        return seven == null ? null : seven.tera;
    }

    static @Nullable RaidType sevenCrystal(@Nullable ResourceLocation id) {
        Seven seven = seven(id);
        return seven == null ? null : seven.crystal;
    }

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

    static boolean otherPack(ResourceLocation id) {
        return !ours(id) && !StandardDens.untouched(id);
    }

    private static boolean ours(ResourceLocation id) {
        return id.getNamespace().equals(RaidDenPlus.NAMESPACE);
    }

    private static boolean ourSeven(ResourceLocation id) {
        return ours(id) && id.getPath().startsWith("t7/");
    }

    static int starsOf(ResourceLocation id) {
        Matcher m = OURS.matcher(id.getPath());
        if (ours(id) && m.matches()) return Integer.parseInt(m.group(1));
        RaidTier tier = tierOf(id);
        return tier == null ? 0 : tier.ordinal() + 1;
    }

    private static @Nullable String speciesFor(ResourceLocation id) {
        String noted = SPECIES.get(id);
        if (noted != null) return noted;
        Matcher m = OURS.matcher(id.getPath());
        if (ours(id) && m.matches() && !ourSeven(id)) return m.group(2);
        RaidBoss boss = CustomRaidRegistries.RAID_REGISTRY.getRaidBoss(id);
        PokemonProperties props = boss == null ? null : pokemon(boss);
        String species = props == null ? null : nameOf(props);
        if (species != null && (ourSeven(id) || otherPack(id))) SPECIES.put(id, species);
        return species;
    }

    private static @Nullable String unfitFor(int stars, ResourceLocation id) {
        boolean others = RaidsConfig.otherPackLegendaries();
        String speciesName = speciesFor(id);
        Kind k = kind(speciesName);
        if (ourSeven(id)) {
            if (k == null) return id + " (" + speciesName + ") isn't a species Cobblemon has";
            return k.implemented ? null : k.name() + " (not implemented) doesn't fit " + stars + " stars";
        }
        if (k == null) return ours(id) || speciesName == null ? null : id + " (" + speciesName + ") isn't a species Cobblemon has";
        String unfit = unfit(stars, k);
        if (unfit != null && k.implemented && others && otherPack(id) && special(k)) unfit = null;
        return unfit == null ? null : k.name() + " " + unfit;
    }

    private static @Nullable ResourceLocation sevenFor(RandomSource random, @Nullable List<RaidType> requested,
            @Nullable List<String> features) {
        RaidRegistry registry = CustomRaidRegistries.RAID_REGISTRY;
        BitSet adventures = registry.adventureBitSet();
        List<ResourceLocation> ids = new ArrayList<>();
        List<Double> weights = new ArrayList<>();
        double total = 0;
        for (ResourceLocation id : List.copyOf(SEVENS)) {
            Integer index = registry.getIndex(id);
            if (index == null || adventures != null && adventures.get(index) || !featured(registry, features, index)) continue;
            if (!ours(id) && !asked(requested, id) || unfitFor(7, id) != null || DEN_MAX.get() != null && !denFits(id, DEN_MAX.get()))
                continue;
            double weight = registry.getWeight(index);
            if (weight <= 0) continue;
            ids.add(id);
            weights.add(weight);
            total += weight;
        }
        double roll = random.nextDouble() * total;
        for (int i = 0; i < ids.size(); i++) {
            if ((roll -= weights.get(i)) < 0) return ids.get(i);
        }
        return ids.isEmpty() ? null : ids.getLast();
    }

    private static boolean featured(RaidRegistry registry, @Nullable List<String> features, int index) {
        if (features == null || features.isEmpty()) return true;
        for (String feature : features) {
            BitSet with = feature == null ? null : registry.getBitSet(feature.toLowerCase(Locale.ROOT));
            if (with != null && with.get(index)) return true;
        }
        return false;
    }

    private static boolean asked(@Nullable List<RaidType> requested, ResourceLocation id) {
        if (requested == null || requested.isEmpty() || !CustomRaidRegistries.RAID_REGISTRY.exists(id)) return true;
        return requested.contains(typeOf(id));
    }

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

    private static @Nullable ResourceLocation repick(RandomSource random, Level level, List<RaidTier> tiers, List<RaidType> types,
            List<String> features, @Nullable Boolean adventure) {
        REPICKING.set(true);
        try {
            return CustomRaidRegistries.RAID_REGISTRY.getRandomRaidBoss(random, level, tiers, types, features, adventure);
        } finally {
            REPICKING.set(false);
        }
    }

    public static int bossLevel(RaidTier tier, int configured) {
        return tier == RaidTier.TIER_SIX && configured == SIX_STAR_DEFAULT ? SIX_STAR_LEVEL : configured;
    }

    public static int levelOf(RaidBoss boss) {
        Integer own = boss.getBossProperties().getLevel();
        if (own != null) return own;
        TierConfig config = CobblemonRaidDens.TIER_CONFIG.get(boss.getTier());
        if (config == null) return 0;
        return SvRaidDens.denFor(boss) != null ? bossLevel(boss.getTier(), config.bossLevel()) : config.bossLevel();
    }

    public static RaidTier starsFor(ResourceLocation id, RaidTier own, int level) {
        if (ours(id) || StandardDens.untouched(id)) return own;
        RaidTier best = own;
        int nearest = distance(own, level);
        for (RaidTier tier : RaidTier.values()) {
            int distance = distance(tier, level);
            if (distance < nearest) {
                best = tier;
                nearest = distance;
            }
        }
        if (best != own) {
            RaidDenPlus.LOGGER.debug("{} is Lv. {}: {} stars, not {}", id, level, best.ordinal() + 1, own.ordinal() + 1);
        }
        return best;
    }

    private static int distance(RaidTier tier, int level) {
        TierConfig config = CobblemonRaidDens.TIER_CONFIG.get(tier);
        return config == null ? Integer.MAX_VALUE : Math.abs(bossLevel(tier, config.bossLevel()) - level);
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

    static boolean fitsSeven(ResourceLocation id) {
        return unfitFor(7, id) == null;
    }

    static boolean fits(int stars, ResourceLocation id) {
        return SvRaidStars.gmax(id) || kind(speciesFor(id)) != null && unfitFor(stars, id) == null;
    }

    static boolean special(Kind k) {
        if (OUT.contains(k.species)) return true;
        for (String label : k.labels) {
            if (NOT_SIX.contains(label)) return true;
        }
        return false;
    }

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
            for (String label : k.labels) {
                if (NOT_SIX.contains(label)) return "(labelled " + label + ") doesn't fit " + stars + " stars";
            }
            if (OUT.contains(k.species)) return "(a legendary Paradox) doesn't fit " + stars + " stars";
        }
        if (!k.implemented) return "(not implemented) doesn't fit " + stars + " stars";
        if (fits) return null;
        return "(stage " + (k.stage + 1) + " of " + k.stages + ", BST " + k.bst + (k.evolves ? ", evolves" : ", fully evolved")
                + ") doesn't fit " + stars + " stars";
    }

    static @Nullable Kind kind(@Nullable String speciesName) {
        FormData form = formOf(speciesName);
        if (form == null) return null;
        Species species = form.getSpecies();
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
        for (int each : form.getBaseStats().values()) {
            bst += each;
        }
        Set<String> labels = new HashSet<>(species.getLabels());
        labels.addAll(form.getLabels());
        return new Kind(species.getResourceIdentifier().getPath(), form == species.getStandardForm() ? "" : form.formOnlyShowdownId(),
                stage, stage + 1 + after, bst, after > 0, labels, species.getImplemented());
    }

    static @Nullable FormData formOf(@Nullable String name) {
        if (name == null) return null;
        Species species = speciesOf(name);
        if (species != null) return species.getStandardForm();
        int dash = name.lastIndexOf('-');
        species = dash < 0 ? null : speciesOf(name.substring(0, dash));
        if (species == null) return null;
        FormData form = byId(species, name.substring(dash + 1));
        return form == null ? species.getStandardForm() : form;
    }

    private static @Nullable FormData byId(Species species, String id) {
        for (FormData form : species.getForms()) {
            if (form.formOnlyShowdownId().equalsIgnoreCase(id)) return form;
        }
        return null;
    }

    private static @Nullable String nameOf(PokemonProperties props) {
        String named = props.getSpecies();
        Species species = speciesOf(named);
        if (species == null) return named;
        Set<String> aspects = props.getAspects();
        FormData form = null;
        if (props.getForm() != null && !props.getForm().isBlank()) {
            form = byId(species, props.getForm());
        } else if (aspects != null && !aspects.isEmpty()) {
            form = species.getForm(aspects);
        }
        return form == null || form == species.getStandardForm() ? named : named + "-" + form.formOnlyShowdownId();
    }

    private static int depth(FormData form, int seen) {
        if (seen > 3) return 0;
        int best = 0;
        for (Evolution evolution : form.getEvolutions()) {
            FormData next = resultForm(evolution.getResult());
            if (next == null) continue;
            best = Math.max(best, 1 + depth(next, seen + 1));
        }
        return best;
    }

    private static final Map<PokemonProperties, FormData> RESULT_FORMS = Collections.synchronizedMap(new WeakHashMap<>());

    private static @Nullable FormData resultForm(PokemonProperties result) {
        Species species = speciesOf(result.getSpecies());
        if (species == null) return null;
        FormData known = RESULT_FORMS.get(result);
        if (known != null) return known;
        FormData form = species.getStandardForm();
        try {
            Pokemon made = new Pokemon();
            result.apply(made);
            if (made.getSpecies() == species) form = made.getForm();
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.debug("Couldn't work out the form of the evolution into {}, using the standard one", result.getSpecies(), e);
        }
        RESULT_FORMS.put(result, form);
        return form;
    }

    static ResourceLocation pickBySpecies(List<ResourceLocation> ids, RandomSource random) {
        Map<String, List<ResourceLocation>> bySpecies = new LinkedHashMap<>();
        for (ResourceLocation id : ids) {
            String path = id.getPath();
            int dash = ours(id) ? path.indexOf('-', path.lastIndexOf('/') + 1) : -1;
            bySpecies.computeIfAbsent(id.getNamespace() + ":" + (dash < 0 ? path : path.substring(0, dash)), key -> new ArrayList<>())
                    .add(id);
        }
        List<List<ResourceLocation>> groups = new ArrayList<>(bySpecies.values());
        List<ResourceLocation> forms = groups.get(random.nextInt(groups.size()));
        return forms.get(random.nextInt(forms.size()));
    }

    private static final String BABY = "baby";

    private static @Nullable Species speciesOf(@Nullable String name) {
        if (name == null || name.isBlank()) return null;
        ResourceLocation id = ResourceLocation.tryParse(name.contains(":") ? name : "cobblemon:" + name);
        return id == null ? null : PokemonSpecies.INSTANCE.getByIdentifier(id);
    }
}
