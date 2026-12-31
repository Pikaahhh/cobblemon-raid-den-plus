package dev.raiddenplus.megaden;

import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.pokemon.*;
import com.github.yajatkaul.mega_showdown.datapack.MegaShowdownDatapackRegister;
import com.github.yajatkaul.mega_showdown.gimmick.MegaGimmick;
import com.necro.raid.dens.common.data.raid.*;
import com.necro.raid.dens.common.registry.custom.RaidRegistry;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.StandardDens;
import dev.raiddenplus.config.RaidRules;
import dev.raiddenplus.megafight.MegaForms;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import org.jetbrains.annotations.Nullable;

import java.util.*;

// Always loaded or dens would lose their boss after a restart, but they only get picked while useUnsetMegas is on
public final class UnsetMegas {
    private static final String BASE_FORM_KEY = "raid_den_plus_unset_mega";
    private static final String MEGA_FEATURE = "mega_evolution";
    // One for each star, same as our boss files
    private static final int[] LEVEL_BY_STARS = {12, 20, 35, 45, 75, 90, 100};
    private static final Set<String> SEVEN_STAR_LABELS = Set.of("legendary", "mythical", "ultra_beast", "restricted");

    private static volatile Map<ResourceLocation, String> bosses = Map.of();

    private UnsetMegas() {}

    public static boolean isUnsetMega(@Nullable ResourceLocation boss) {
        return boss != null && bosses.containsKey(boss);
    }

    public static boolean areEnabled() { return RaidRules.useUnsetMegas(StandardDens.getServer()); }

    public static boolean canAppear(@Nullable ResourceLocation boss) {
        return !isUnsetMega(boss) || areEnabled();
    }

    public static boolean markBaseForm(Pokemon pokemon, ResourceLocation boss) {
        String baseForm = bosses.get(boss);
        if (baseForm != null) pokemon.getPersistentData().putString(BASE_FORM_KEY, baseForm);
        return baseForm != null;
    }

    public static boolean isMarked(Pokemon pokemon) {
        return pokemon.getPersistentData().contains(BASE_FORM_KEY);
    }

    public static String getBaseForm(Pokemon pokemon) {
        return pokemon.getPersistentData().getString(BASE_FORM_KEY);
    }

    // Runs after Raid Dens has read the boss files but before it registers them
    public static void registerBosses(RaidRegistry registry) {
        Map<ResourceLocation, String> added = new HashMap<>();
        MinecraftServer server = StandardDens.getServer();
        // Mega Showdown has its own field for this but it can be empty here or still be from the last world
        Registry<MegaGimmick> megas = null;
        if (server != null) {
            megas = server.registryAccess().registry(MegaShowdownDatapackRegister.MEGA_REGISTRY_KEY).orElse(null);
        }
        if (megas != null) {
            Map<String, Species> speciesByName = new HashMap<>();
            for (Species species : PokemonSpecies.getImplemented()) speciesByName.putIfAbsent(species.getName(), species);
            for (MegaGimmick mega : megas) {
                for (String name : mega.pokemons()) {
                    Species species = speciesByName.get(name);
                    if (species == null) continue;
                    registerBoss(registry, megas, species, mega.aspect_conditions().aspectApply().aspects(),
                            MegaForms.getRequiredProperties(species, mega), added);
                }
            }
            Species rayquaza = PokemonSpecies.getByName("rayquaza");
            if (rayquaza != null && rayquaza.getImplemented()) {
                registerBoss(registry, megas, rayquaza, List.of(MEGA_FEATURE + "=mega"), "", added);
            }
        }
        bosses = Map.copyOf(added);
    }

    private static void registerBoss(RaidRegistry registry, Registry<MegaGimmick> megas, Species species, List<String> aspects,
            @Nullable String baseForm, Map<ResourceLocation, String> added) {
        String aspect = aspects.stream().filter(name -> name.startsWith(MEGA_FEATURE + "=")).findFirst().orElse(null);
        if (aspect == null || baseForm == null || MegaDens.hasBossFile(registry, megas, species, aspect, baseForm)) return;

        try {
            String megaProperties = String.join(" ", aspects);
            FormData form = parseProperties(species, baseForm + " " + megaProperties).create().getForm();
            if (form.getAspects().stream().noneMatch(name -> name.startsWith("mega"))) return;
            int statTotal = form.getBaseStats().values().stream().mapToInt(Integer::intValue).sum();
            for (int stars : getStars(statTotal, species.getLabels().stream().anyMatch(SEVEN_STAR_LABELS::contains))) {
                ResourceLocation id = createBossId(species, aspect, baseForm, stars);
                // Two packs can have the same Mega
                if (added.containsKey(id) || registry.getLoading(id) != null) continue;
                RaidBoss boss = new RaidBoss();
                boss.setId(id);
                boss.setReward(parseProperties(species, stars == 7 ? baseForm + " level=" + LEVEL_BY_STARS[6] : baseForm));
                boss.setBoss(PokemonProperties.Companion.parse(megaProperties + " level=" + LEVEL_BY_STARS[stars - 1]));
                // The property already sets the form, same as in a boss file
                boss.getBoss().setAspects(Set.of());
                boss.setTier(RaidTier.values()[stars - 1]);
                boss.setType(MegaDens.getCrystalType(RaidType.fromType(form.getPrimaryType())));
                boss.setFeature("MEGA");
                boss.setMaxPlayers(4);
                boss.setWeight(1.0);
                if (stars == 7) boss.setLootTable(new BossLootTable(true, RaidDenPlus.id("raid/legendary/mega")));
                boss.applyDefaults();
                registry.register(boss);
                added.put(id, baseForm);
            }
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Mega {} can't be a boss", species.getName(), e);
        }
    }

    // About the same stars our own boss files give a Mega with these base stats
    private static int[] getStars(int statTotal, boolean legendary) {
        if (legendary) return new int[]{7};
        if (statTotal < 530) return new int[]{1, 2, 3};
        if (statTotal < 568) return new int[]{3, 4};
        if (statTotal <= 580) return new int[]{3, 4, 5};
        if (statTotal < 600) return new int[]{4, 5};
        if (statTotal <= 630) return new int[]{4, 5, 6};
        return new int[]{5, 6};
    }

    // Ends up like mega/t5/volcarona or mega/t4/raichu-alolan
    private static ResourceLocation createBossId(Species species, String aspect, String baseForm, int stars) {
        ResourceLocation speciesId = species.getResourceIdentifier();
        StringBuilder name = new StringBuilder(speciesId.getNamespace().equals("cobblemon") ? "" : speciesId.getNamespace() + "/")
                .append(speciesId.getPath());
        String form = aspect.substring(MEGA_FEATURE.length() + 1);
        if (!form.equals("mega")) name.append('_').append(form.startsWith("mega_") ? form.substring(5) : form);
        for (String property : baseForm.split(" ")) {
            int equalsAt = property.indexOf('=');
            if (equalsAt > 0) {
                name.append('-').append(property.endsWith("=true") ? property.substring(0, equalsAt) : property.substring(equalsAt + 1));
            }
        }
        return RaidDenPlus.id("mega/t" + stars + "/" + name.toString().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_./-]", "_"));
    }

    private static PokemonProperties parseProperties(Species species, String properties) {
        PokemonProperties parsed = PokemonProperties.Companion.parse(properties.trim());
        parsed.setSpecies(species.getResourceIdentifier().toString());
        return parsed;
    }
}
