package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.api.pokemon.evolution.PreEvolution;
import com.cobblemon.mod.common.pokemon.FormData;
import com.cobblemon.mod.common.pokemon.Species;
import com.necro.raid.dens.common.CobblemonRaidDens;
import com.necro.raid.dens.common.blocks.block.RaidCrystalBlock;
import com.necro.raid.dens.common.config.TierConfig;
import com.necro.raid.dens.common.data.raid.*;
import com.necro.raid.dens.common.registry.CustomRaidRegistries;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.config.RaidsConfig;
import dev.raiddenplus.megaden.MegaDens;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// Stops 1 star Garchomps and 6 star Pidgeys
public final class SvRaidTiers {
    static final Pattern OUR_BOSS_PATH = Pattern.compile("t([1-7])/(?:" + SvRaidStars.GMAX_PREFIX + ")?(.+)");
    private static final Set<String> SPECIAL_LABELS = Set.of("legendary", "mythical", "ultra_beast", "restricted");
    // Cobblemon labels most of these as paradox but not as legendary
    private static final Set<String> LEGENDARY_PARADOX = Set.of("koraidon", "miraidon", "walkingwake", "ironleaves", "gougingfire",
            "ragingbolt", "ironboulder", "ironcrown");
    private static final String BABY_LABEL = "baby";

    private record SpeciesStrength(String species, int stage, int baseStatTotal, boolean evolves, Set<String> labels,
            boolean implemented) {}

    private record SevenStarTypes(RaidType tera, @Nullable RaidType crystalType) {}

    private static final ThreadLocal<Boolean> REPICKING = ThreadLocal.withInitial(() -> false);
    private static final ThreadLocal<List<RaidType>> REQUESTED_TYPES = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> IS_MAX_DEN = new ThreadLocal<>();
    private static final Map<ResourceLocation, String> BOSS_SPECIES = new ConcurrentHashMap<>();
    private static final Set<ResourceLocation> SEVEN_STAR_BOSSES = ConcurrentHashMap.newKeySet();
    private static final Map<ResourceLocation, Boolean> NEEDS_MAX_DEN = new ConcurrentHashMap<>();
    private static final Map<ResourceLocation, SevenStarTypes> SEVEN_STAR_TYPES = new ConcurrentHashMap<>();
    private static volatile long sevensCheckedAt;
    private static volatile boolean sevensAvailable;

    // Our dens can have any Tera type, not just the one the crystal shows
    public static @Nullable List<RaidType> ignoreCrystalType(@Nullable List<RaidType> types) {
        if (StandardDens.isPickingStandard()) return types;
        if (!REPICKING.get()) REQUESTED_TYPES.set(types);
        return null;
    }

    public static @Nullable Boolean withoutAdventures(@Nullable Boolean adventure) {
        return StandardDens.isPickingStandard() ? adventure : Boolean.FALSE;
    }

    public static @Nullable ResourceLocation findSuitedBoss(@Nullable ResourceLocation picked, RandomSource random, Level level,
            List<RaidTier> tiers, List<RaidType> types, List<String> features, @Nullable Boolean adventure) {
        if (REPICKING.get() || StandardDens.isPickingStandard()) return picked;

        List<RaidType> requestedTypes = REQUESTED_TYPES.get();
        REQUESTED_TYPES.remove();
        if (picked == null || MegaDens.isMega(picked)) return picked;
        try {
            ResourceLocation id = picked;
            ResourceLocation fallback = picked;
            for (int tries = 0; tries < 60; tries++) {
                if (MegaDens.isMega(id)) return id;
                int stars = getStars(id);
                Boolean isMaxDen = IS_MAX_DEN.get();
                if ((isOurs(id) || isRequestedType(requestedTypes, id)) && (isMaxDen == null || fitsDen(id, isMaxDen))
                        && (stars <= 0 || SvRaidStars.isGmax(id) || suitsStars(stars, id))) {
                    return id;
                }
                if (stars == 7) {
                    ResourceLocation sevenStarBoss = pickSevenStarBoss(random, requestedTypes, features);
                    if (sevenStarBoss != null) {
                        id = sevenStarBoss;
                        continue;
                    }
                    tiers = List.of(SvRaidStars.rollTier(random, 6)); // There's no 7 star boss that fits. Go lower
                }
                id = pickAgain(random, level, tiers, types, features, adventure);
                if (id == null) break;
                if (stars == 7) fallback = id;
            }
            return fallback;
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't check raid boss pick {}, keeping it", picked, e);
            return picked;
        }
    }

    // Raid Dens unloads its boss files so this saves what we need later
    public static void onBossIndexed(RaidBoss boss) {
        ResourceLocation id = boss.getId();
        String feature = boss.getFeature();
        if (id == null || !isFromOtherPack(id) && !isOurSevenStar(id) || "mega".equalsIgnoreCase(feature)) return;

        sevensCheckedAt = 0;
        PokemonProperties pokemon = getBossPokemon(boss);
        String species = pokemon == null ? null : getSpeciesName(pokemon);
        if (species == null) BOSS_SPECIES.remove(id);
        else BOSS_SPECIES.put(id, species);
        boolean isSevenStar = boss.getTier() == RaidTier.TIER_SEVEN;
        if (isSevenStar && boss.getWeight() != null && boss.getWeight() > 0) SEVEN_STAR_BOSSES.add(id);
        else SEVEN_STAR_BOSSES.remove(id);
        SEVEN_STAR_TYPES.remove(id);
        if (isSevenStar && species != null) saveTera(id, pokemon, boss.getType());
        Boolean needsMaxDen;
        if (Boolean.TRUE.equals(boss.getForceDynamax()) || "dynamax".equalsIgnoreCase(feature)) needsMaxDen = Boolean.TRUE;
        else if ("tera".equalsIgnoreCase(feature)) needsMaxDen = Boolean.FALSE;
        else needsMaxDen = null;
        NEEDS_MAX_DEN.compute(id, (key, oldValue) -> needsMaxDen);
    }

    public static void clear() {
        BOSS_SPECIES.clear();
        SEVEN_STAR_BOSSES.clear();
        NEEDS_MAX_DEN.clear();
        SEVEN_STAR_TYPES.clear();
        sevensCheckedAt = 0;
    }

    private static @Nullable PokemonProperties getBossPokemon(RaidBoss boss) {
        if (boss.getBossProperties() != null) return boss.getBossProperties();
        return boss.getBoss();
    }

    private static @Nullable PokemonProperties loadBossPokemon(ResourceLocation id) {
        RaidBoss boss = CustomRaidRegistries.RAID_REGISTRY.getRaidBoss(id);
        if (boss == null) return null;
        return getBossPokemon(boss);
    }

    // Stellar crystals mean it's a Max den so Stellar bosses show the type from their file instead
    private static void saveTera(ResourceLocation id, PokemonProperties pokemon, @Nullable RaidType type) {
        RaidType tera = type == RaidType.NONE ? null : type;
        if (pokemon.getTeraType() != null) {
            try {
                tera = RaidType.valueOf(pokemon.getTeraType().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
            }
        }
        if (tera != null) {
            RaidType crystalType = null;
            if (isPlainType(tera)) crystalType = tera;
            else if (isPlainType(type)) crystalType = type;
            SEVEN_STAR_TYPES.put(id, new SevenStarTypes(tera, crystalType));
        }
    }

    private static boolean isPlainType(@Nullable RaidType type) {
        return type != null && type != RaidType.NONE && type != RaidType.STELLAR;
    }

    private static @Nullable SevenStarTypes getSevenStarTypes(@Nullable ResourceLocation id) {
        if (id == null) return null;
        if (!SEVEN_STAR_TYPES.containsKey(id) && SEVEN_STAR_BOSSES.contains(id)) {
            RaidBoss boss = CustomRaidRegistries.RAID_REGISTRY.getRaidBoss(id);
            PokemonProperties pokemon = boss == null ? null : getBossPokemon(boss);
            if (pokemon != null && pokemon.getSpecies() != null) saveTera(id, pokemon, boss.getType());
        }
        return SEVEN_STAR_TYPES.get(id);
    }

    static @Nullable RaidType getSevenStarTera(@Nullable ResourceLocation id) {
        SevenStarTypes types = getSevenStarTypes(id);
        if (types == null) return null;
        return types.tera;
    }

    static @Nullable RaidType getSevenStarCrystal(@Nullable ResourceLocation id) {
        SevenStarTypes types = getSevenStarTypes(id);
        if (types == null) return null;
        return types.crystalType;
    }

    static boolean fitsDen(ResourceLocation id, boolean isMaxDen) {
        Boolean needsMaxDen = NEEDS_MAX_DEN.get(id);
        return needsMaxDen == null || needsMaxDen == isMaxDen;
    }

    static boolean isDynamaxOnly(ResourceLocation id) { return Boolean.TRUE.equals(NEEDS_MAX_DEN.get(id)); }

    static @Nullable ResourceLocation pickBossForDen(RandomSource random, Level level, RaidTier tier, boolean isMaxDen) {
        IS_MAX_DEN.set(isMaxDen);
        try {
            return CustomRaidRegistries.RAID_REGISTRY.getRandomRaidBoss(random, level, tier, null, null, false);
        } finally {
            IS_MAX_DEN.remove();
        }
    }

    static boolean hasSevenStarBosses() {
        long now = System.currentTimeMillis();
        if (now - sevensCheckedAt < 5000) return sevensAvailable;
        boolean available = List.copyOf(SEVEN_STAR_BOSSES).stream().anyMatch(SvRaidTiers::suitsSevenStars);
        sevensAvailable = available;
        sevensCheckedAt = now;
        return available;
    }

    static boolean isFromOtherPack(ResourceLocation id) {
        return !isOurs(id) && !StandardDens.isLeftAlone(id);
    }

    private static boolean isOurs(ResourceLocation id) {
        return id.getNamespace().equals(RaidDenPlus.NAMESPACE);
    }

    private static boolean isOurSevenStar(ResourceLocation id) {
        return isOurs(id) && id.getPath().startsWith("t7/");
    }

    static int getStars(ResourceLocation id) {
        if (isOurs(id) && OUR_BOSS_PATH.matcher(id.getPath()).matches()) return id.getPath().charAt(1) - '0';
        RaidTier tier = getTier(id);
        if (tier == null) return 0;
        return tier.ordinal() + 1;
    }

    static int getStars(BlockState crystal) {
        if (crystal.hasProperty(RaidCrystalBlock.RAID_TIER)) {
            return crystal.getValue(RaidCrystalBlock.RAID_TIER).ordinal() + 1;
        }
        return 0;
    }

    private static @Nullable String getBossSpecies(ResourceLocation id) {
        String savedSpecies = BOSS_SPECIES.get(id);
        if (savedSpecies != null) return savedSpecies;
        Matcher pathMatcher = OUR_BOSS_PATH.matcher(id.getPath());
        if (isOurs(id) && pathMatcher.matches() && !isOurSevenStar(id)) return pathMatcher.group(2);
        PokemonProperties pokemon = loadBossPokemon(id);
        String species = pokemon == null ? null : getSpeciesName(pokemon);
        if (species != null && (isOurSevenStar(id) || isFromOtherPack(id))) BOSS_SPECIES.put(id, species);
        return species;
    }

    private static boolean suitsStars(int stars, ResourceLocation id) {
        String species = getBossSpecies(id);
        SpeciesStrength kind = getKind(species);
        // The 7 star ones were picked by hand and always fit
        if (isOurSevenStar(id)) return kind != null && kind.implemented;
        if (kind == null) return isOurs(id) || species == null;
        return suitsStars(stars, kind) || kind.implemented && RaidsConfig.otherPackLegendaries() && isFromOtherPack(id)
                && isLegendary(kind);
    }

    private static boolean suitsStars(int stars, SpeciesStrength kind) {
        boolean isFirstStage = kind.stage == 0;
        boolean isSingleStage = isFirstStage && !kind.evolves;
        int baseStatTotal = kind.baseStatTotal;
        boolean suitsStrength = switch (stars) {
            case 1, 2 -> isFirstStage && kind.evolves || isSingleStage && baseStatTotal <= 420;
            case 3 -> kind.evolves || isSingleStage && baseStatTotal <= 470;
            case 4 -> !isFirstStage && (kind.evolves || baseStatTotal < 500)
                    || isSingleStage && baseStatTotal >= 400 && baseStatTotal < 520;
            case 5 -> !kind.evolves && baseStatTotal >= (isFirstStage ? 480 : 470);
            default -> !kind.evolves && baseStatTotal >= 500 || kind.labels.contains("paradox");
        };
        return suitsStrength && kind.implemented && (stars < 6 || !isLegendary(kind));
    }

    private static boolean isLegendary(SpeciesStrength kind) {
        return LEGENDARY_PARADOX.contains(kind.species) || !Collections.disjoint(kind.labels, SPECIAL_LABELS);
    }

    static boolean suitsSevenStars(ResourceLocation id) { return suitsStars(7, id); }

    static boolean canHaveStars(int stars, ResourceLocation id) {
        return SvRaidStars.isGmax(id) || getKind(getBossSpecies(id)) != null && suitsStars(stars, id);
    }

    private static @Nullable ResourceLocation pickSevenStarBoss(RandomSource random, @Nullable List<RaidType> requestedTypes,
            @Nullable List<String> features) {
        BitSet adventures = CustomRaidRegistries.RAID_REGISTRY.adventureBitSet();
        Boolean isMaxDen = IS_MAX_DEN.get();
        return pickWeighted(SEVEN_STAR_BOSSES.stream()
                .filter(id -> !isInSet(adventures, id) && hasFeature(features, id) && (isOurs(id) || isRequestedType(requestedTypes, id))
                && suitsStars(7, id) && (isMaxDen == null || fitsDen(id, isMaxDen))).toList(), random);
    }

    static @Nullable ResourceLocation pickWeighted(List<ResourceLocation> ids, RandomSource random) {
        List<ResourceLocation> available = ids.stream().filter(id -> getWeight(id) > 0).toList();
        double total = 0;
        for (ResourceLocation id : available) total += getWeight(id);
        double roll = random.nextDouble() * total;
        for (ResourceLocation id : available) {
            if ((roll -= getWeight(id)) < 0) return id;
        }
        if (available.isEmpty()) return null;
        return available.getLast();
    }

    private static double getWeight(ResourceLocation id) {
        Integer index = CustomRaidRegistries.RAID_REGISTRY.getIndex(id);
        if (index == null) return 0;
        return CustomRaidRegistries.RAID_REGISTRY.getWeight(index);
    }

    // If this boss is in one of Raid Dens' sets. It has one for each tier, type and feature, with a bit for each boss
    private static boolean isInSet(@Nullable BitSet bosses, ResourceLocation id) {
        Integer index = CustomRaidRegistries.RAID_REGISTRY.getIndex(id);
        return bosses != null && index != null && bosses.get(index);
    }

    private static boolean hasFeature(@Nullable List<String> features, ResourceLocation id) {
        return features == null || features.isEmpty() || features.stream().anyMatch(feature -> feature != null
                && isInSet(CustomRaidRegistries.RAID_REGISTRY.getBitSet(feature.toLowerCase(Locale.ROOT)), id));
    }

    private static boolean isRequestedType(@Nullable List<RaidType> requestedTypes, ResourceLocation id) {
        return requestedTypes == null || requestedTypes.isEmpty() || !CustomRaidRegistries.RAID_REGISTRY.exists(id)
                || requestedTypes.contains(getType(id));
    }

    static @Nullable RaidTier getTier(ResourceLocation id) {
        for (RaidTier tier : RaidTier.values()) {
            if (isInSet(CustomRaidRegistries.RAID_REGISTRY.getBitSet(tier), id)) return tier;
        }
        return null;
    }

    static @Nullable RaidType getType(ResourceLocation id) {
        for (RaidType type : RaidType.values()) {
            if (isInSet(CustomRaidRegistries.RAID_REGISTRY.getBitSet(type), id)) return type;
        }
        return null;
    }

    private static @Nullable ResourceLocation pickAgain(RandomSource random, Level level, List<RaidTier> tiers, List<RaidType> types,
            List<String> features, @Nullable Boolean adventure) {
        REPICKING.set(true);
        try {
            return CustomRaidRegistries.RAID_REGISTRY.getRandomRaidBoss(random, level, tiers, types, features, adventure);
        } finally {
            REPICKING.set(false);
        }
    }

    // Raid Dens' 6 star bosses are level 75 but ours are 90 like the games, unless a server changed it
    public static int adjustBossLevel(RaidTier tier, int configured) {
        if (tier == RaidTier.TIER_SIX && configured == 75) return 90;
        return configured;
    }

    public static int getBossLevel(RaidBoss boss) {
        Integer ownLevel = boss.getBossProperties().getLevel();
        if (ownLevel != null) return ownLevel;
        TierConfig tierConfig = CobblemonRaidDens.TIER_CONFIG.get(boss.getTier());
        if (tierConfig == null) return 0;
        if (SvRaidDens.getDefaultDen(boss) != null) return adjustBossLevel(boss.getTier(), tierConfig.bossLevel());
        return tierConfig.bossLevel();
    }

    public static RaidTier getTierForLevel(ResourceLocation id, RaidTier ownTier, int level) {
        if (isOurs(id) || StandardDens.isLeftAlone(id)) return ownTier;
        RaidTier closest = ownTier;
        for (RaidTier tier : RaidTier.values()) if (getLevelDifference(tier, level) < getLevelDifference(closest, level)) closest = tier;
        return closest;
    }

    private static int getLevelDifference(RaidTier tier, int level) {
        TierConfig tierConfig = CobblemonRaidDens.TIER_CONFIG.get(tier);
        if (tierConfig == null) return Integer.MAX_VALUE;
        return Math.abs(adjustBossLevel(tier, tierConfig.bossLevel()) - level);
    }

    private static @Nullable SpeciesStrength getKind(@Nullable String speciesName) {
        FormData form = findForm(speciesName);
        if (form == null) return null;

        Species species = form.getSpecies();
        int stage = 0;
        PreEvolution preEvolution = form.getPreEvolution();
        // Baby Pokemon don't count so Pikachu is still a first stage
        for (int i = 0; i < 4 && preEvolution != null; i++) {
            if (!preEvolution.getForm().getLabels().contains(BABY_LABEL) && !preEvolution.getSpecies().getLabels().contains(BABY_LABEL)) {
                stage++;
            }
            preEvolution = preEvolution.getForm().getPreEvolution();
        }

        Set<String> labels = new HashSet<>(species.getLabels());
        labels.addAll(form.getLabels());
        String speciesPath = species.getResourceIdentifier().getPath();
        int baseStatTotal = form.getBaseStats().values().stream().mapToInt(Integer::intValue).sum();
        boolean evolves = form.getEvolutions().stream().anyMatch(evolution -> findSpecies(evolution.getResult().getSpecies()) != null);
        return new SpeciesStrength(speciesPath, stage, baseStatTotal, evolves, labels, species.getImplemented());
    }

    // You can also put a form after the name, like raichu-alola
    static @Nullable FormData findForm(@Nullable String name) {
        if (name == null) return null;
        Species species = findSpecies(name);
        if (species != null) return species.getStandardForm();
        int dash = name.lastIndexOf('-');
        species = dash < 0 ? null : findSpecies(name.substring(0, dash));
        if (species == null) return null;
        FormData form = findFormById(species, name.substring(dash + 1));
        if (form == null) return species.getStandardForm();
        return form;
    }

    private static @Nullable FormData findFormById(Species species, String id) {
        return species.getForms().stream().filter(form -> form.formOnlyShowdownId().equalsIgnoreCase(id)).findFirst().orElse(null);
    }

    private static @Nullable String getSpeciesName(PokemonProperties pokemon) {
        String speciesName = pokemon.getSpecies();
        Species species = findSpecies(speciesName);
        if (species == null) return speciesName;
        FormData form = null;
        if (pokemon.getForm() != null && !pokemon.getForm().isBlank()) form = findFormById(species, pokemon.getForm());
        else if (pokemon.getAspects() != null && !pokemon.getAspects().isEmpty()) form = species.getForm(pokemon.getAspects());
        if (form == null || form == species.getStandardForm()) return speciesName;
        return speciesName + "-" + form.formOnlyShowdownId();
    }

    // The species gets picked first or ones with lots of forms like Rotom come up way too often
    static ResourceLocation pickBySpecies(List<ResourceLocation> ids, RandomSource random) {
        Map<String, List<ResourceLocation>> bySpecies = new LinkedHashMap<>();
        for (ResourceLocation id : ids) {
            String path = id.getPath();
            int dash = isOurs(id) ? path.indexOf('-', path.lastIndexOf('/') + 1) : -1;
            bySpecies.computeIfAbsent(id.getNamespace() + ":" + (dash < 0 ? path : path.substring(0, dash)), key -> new ArrayList<>())
                    .add(id);
        }
        List<List<ResourceLocation>> speciesBosses = List.copyOf(bySpecies.values());
        List<ResourceLocation> forms = speciesBosses.get(random.nextInt(speciesBosses.size()));
        return forms.get(random.nextInt(forms.size()));
    }

    static @Nullable Species findSpecies(@Nullable String name) {
        if (name == null || name.isBlank()) return null;
        ResourceLocation id = ResourceLocation.tryParse(name.contains(":") ? name : "cobblemon:" + name);
        if (id == null) return null;
        return PokemonSpecies.INSTANCE.getByIdentifier(id);
    }
}
