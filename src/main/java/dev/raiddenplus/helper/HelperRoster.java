package dev.raiddenplus.helper;

import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.api.pokemon.evolution.Evolution;
import com.cobblemon.mod.common.api.pokemon.evolution.PreEvolution;
import com.cobblemon.mod.common.api.pokemon.requirement.Requirement;
import com.cobblemon.mod.common.pokemon.FormData;
import com.cobblemon.mod.common.pokemon.Species;
import com.cobblemon.mod.common.pokemon.evolution.variants.ItemInteractionEvolution;
import com.cobblemon.mod.common.pokemon.evolution.variants.TradeEvolution;
import com.cobblemon.mod.common.pokemon.requirements.FriendshipRequirement;
import com.cobblemon.mod.common.pokemon.requirements.LevelRequirement;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import org.jetbrains.annotations.Nullable;

import java.util.*;

public final class HelperRoster {
    private static final List<String> MALE_NAMES = List.of("Tom", "Ben", "Sam", "Jack", "Liam", "Noah", "Owen", "Ryan", "Luke", "Adam",
            "Daniel", "Harry", "Josh", "Mark", "Nathan", "Pete", "Callum", "George", "Lewis", "Toby");
    private static final List<String> FEMALE_NAMES = List.of("Emma", "Lucy", "Sophie", "Chloe", "Grace", "Amy", "Hannah", "Ella", "Mia",
            "Rose", "Kate", "Sarah", "Holly", "Jess", "Megan", "Zoe", "Abby", "Olivia", "Laura", "Beth");
    private static final Set<String> LEGENDARY_LABELS = Set.of("legendary", "mythical", "ultra_beast", "restricted", "paradox");
    private static final int TRADE_LEVEL = 36;
    private static final int ITEM_LEVEL = 30;
    private static final int FRIENDSHIP_LEVEL = 20;
    private static final int DEFAULT_LEVEL = 25;
    private static volatile @Nullable List<Species> familyBases;

    private HelperRoster() {}

    public static String[] createTrainer(long seed, Set<String> takenNames) {
        RandomSource random = RandomSource.create(seed);
        boolean isGirl = random.nextBoolean();
        List<String> nameList = isGirl ? FEMALE_NAMES : MALE_NAMES;
        int nameIndex = random.nextInt(nameList.size());
        String name = nameList.get(nameIndex);
        for (int i = 1; i < nameList.size() && takenNames.contains(name); i++) name = nameList.get((nameIndex + i) % nameList.size());
        takenNames.add(name);
        return new String[]{"Trainer " + name, HelperNpc.lookToText(HelperNpc.pickTrainerLook(seed, isGirl))};
    }

    public static List<Species> getFamilyBases() {
        List<Species> bases = familyBases;
        if (bases != null) return bases;
        bases = PokemonSpecies.getImplemented().stream().filter(species -> species != null && !isLegendary(species))
                .map(HelperRoster::getFirstStage).filter(base -> !isLegendary(base) && !isBaby(base, base.getStandardForm()))
                .distinct().toList();
        familyBases = bases;
        return bases;
    }

    private static Species getFirstStage(Species species) {
        for (int stage = 0; stage < 4; stage++) {
            PreEvolution preEvolution = species.getStandardForm().getPreEvolution();
            if (preEvolution == null || isBaby(preEvolution.getSpecies(), preEvolution.getForm())) break;
            species = preEvolution.getSpecies();
        }
        return species;
    }

    private static boolean isBaby(Species species, FormData form) {
        return species.getLabels().contains("baby") || form.getLabels().contains("baby");
    }

    private static boolean isLegendary(Species species) {
        return species.getLabels().stream().anyMatch(label -> LEGENDARY_LABELS.contains(label.toLowerCase(Locale.ROOT)));
    }

    public static Species evolveToLevel(Species base, int level, Random random) {
        Species species = base;
        for (int stage = 0; stage < 4; stage++) {
            FormData form = species.getStandardForm();
            List<Species> evolvedSpecies = new ArrayList<>();
            for (Evolution evolution : form.getEvolutions()) {
                Species evolved = findSpecies(evolution.getResult().getSpecies());
                if (evolved == null || evolved == species || isLegendary(evolved) || evolvedSpecies.contains(evolved)) continue;
                int requiredLevel = getEvolutionLevel(form, evolved);
                if (requiredLevel > 0 && level >= requiredLevel) evolvedSpecies.add(evolved);
            }
            if (evolvedSpecies.isEmpty()) break;
            species = evolvedSpecies.get(random.nextInt(evolvedSpecies.size()));
        }
        return species;
    }

    private static int getEvolutionLevel(FormData from, Species evolved) {
        ResourceLocation id = evolved.getResourceIdentifier();
        return from.getEvolutions().stream().filter(evolution -> {
            String resultName = evolution.getResult().getSpecies();
            return resultName != null && (resultName.equalsIgnoreCase(id.getPath()) || resultName.equalsIgnoreCase(id.toString()));
        }).mapToInt(HelperRoster::getRequiredLevel).min().orElse(0);
    }

    private static int getRequiredLevel(Evolution evolution) {
        int level = 0;
        boolean needsFriendship = false;
        for (Requirement requirement : evolution.getRequirements()) {
            if (requirement instanceof LevelRequirement levelRequirement) level = Math.max(level, levelRequirement.getMinLevel());
            if (requirement instanceof FriendshipRequirement) needsFriendship = true;
        }
        if (level > 1) return level;
        if (evolution instanceof TradeEvolution) return TRADE_LEVEL;
        if (evolution instanceof ItemInteractionEvolution) return ITEM_LEVEL;
        return needsFriendship ? FRIENDSHIP_LEVEL : DEFAULT_LEVEL;
    }

    private static @Nullable Species findSpecies(@Nullable String name) {
        if (name == null || name.isBlank()) return null;
        ResourceLocation id = ResourceLocation.tryParse((name.contains(":") ? name : "cobblemon:" + name).toLowerCase(Locale.ROOT));
        if (id == null) return null;
        return PokemonSpecies.getByIdentifier(id);
    }
}
