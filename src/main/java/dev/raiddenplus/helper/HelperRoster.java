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
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;

/**
 * Who a raid helper trainer is (compat.SvRaidHelpers) and which Pokémon they may bring. stranger gives a name for their gender, titled
 * like a name tag ("Trainer Emma"), and a plain Cobblemon trainer look (HelperNpc.trainerLook, slim arms for a girl). familyBases
 * lists every family's base form among the implemented species, with no legends and no babies, and grown walks a base form up its line
 * as far as its level allows.
 */
public final class HelperRoster {
    /** The title before a trainer's name. */
    private static final String NPC_TITLE = "Trainer";
    /** Helper names by gender. */
    private static final List<String> MALE = List.of("Tom", "Ben", "Sam", "Jack", "Liam", "Noah", "Owen", "Ryan", "Luke", "Adam", "Daniel", "Harry",
            "Josh", "Mark", "Nathan", "Pete", "Callum", "George", "Lewis", "Toby");
    private static final List<String> FEMALE = List.of("Emma", "Lucy", "Sophie", "Chloe", "Grace", "Amy", "Hannah", "Ella", "Mia", "Rose", "Kate", "Sarah",
            "Holly", "Jess", "Megan", "Zoe", "Abby", "Olivia", "Laura", "Beth");
    private static final Set<String> LEGEND = Set.of("legendary", "mythical", "ultra_beast", "restricted", "paradox");
    private static final String BABY = "baby";
    /** The level an evolution without a level requirement counts as needing: a trade, an item, friendship, anything else. */
    private static final int NON_LEVEL_TRADE = 36, NON_LEVEL_ITEM = 30, NON_LEVEL_FRIENDSHIP = 20, NON_LEVEL_OTHER = 25;
    private static volatile @Nullable List<Species> families;

    private HelperRoster() {
    }

    /** A random trainer from this seed: a gender, a name for it not yet in names (it is then added), and a plain Cobblemon trainer
     *  look. Returns {name tag name ("Trainer Emma"), look as HelperNpc.lookText}. */
    public static @Nullable String[] stranger(long seed, Set<String> names) {
        RandomSource random = RandomSource.create(seed);
        boolean girl = random.nextBoolean();
        List<String> list = girl ? FEMALE : MALE;
        int at = random.nextInt(list.size());
        String name = list.get(at);
        for (int i = 1; i < list.size() && names.contains(name); i++) name = list.get((at + i) % list.size());
        names.add(name);
        return new String[] {NPC_TITLE + " " + name, HelperNpc.lookText(HelperNpc.trainerLook(seed, girl))};
    }

    /** Every family's base form among Cobblemon's implemented species that a trainer may have: no legendary, mythical, Ultra Beast,
     *  restricted or paradox Pokémon, never walked down into a baby, and no baby itself. Worked out once. */
    public static List<Species> familyBases() {
        List<Species> known = families;
        if (known != null) return known;
        Set<Species> out = new LinkedHashSet<>();
        for (Species species : PokemonSpecies.getImplemented()) {
            if (species == null || legend(species)) continue;
            Species base = base(species);
            if (legend(base) || base.getLabels().contains(BABY) || base.getStandardForm().getLabels().contains(BABY)) continue;
            out.add(base);
        }
        known = List.copyOf(out);
        families = known;
        RaidDenPlus.LOGGER.debug("{} family base forms among the implemented species", known.size());
        return known;
    }

    /** A base form walked up its line as far as level allows. Each step is a random one of the evolutions it has reached the level
     *  for. */
    public static Species grown(Species base, int level, Random random) {
        Species species = base;
        FormData form = base.getStandardForm();
        for (int step = 0; step < 4; step++) {
            List<Species> next = new ArrayList<>();
            for (Evolution evolution : form.getEvolutions()) {
                Species to = species(evolution.getResult().getSpecies());
                if (to == null || to == species || legend(to) || next.contains(to)) continue;
                int need = needs(form, to);
                if (need <= 0 || level < need) continue;
                next.add(to);
            }
            if (next.isEmpty()) break;
            species = next.get(random.nextInt(next.size()));
            form = species.getStandardForm();
        }
        return species;
    }

    private static Species base(Species species) {
        FormData form = species.getStandardForm();
        for (int step = 0; step < 4; step++) {
            PreEvolution pre = form.getPreEvolution();
            if (pre == null || pre.getSpecies().getLabels().contains(BABY) || pre.getForm().getLabels().contains(BABY)) break;
            species = pre.getSpecies();
            form = species.getStandardForm();
        }
        return species;
    }

    private static boolean legend(Species species) {
        for (String label : species.getLabels()) if (LEGEND.contains(label.toLowerCase(Locale.ROOT))) return true;
        return false;
    }

    /** The level pre's form evolves into species at (its level requirement, or the NON_LEVEL values), or 0 for no such evolution. */
    private static int needs(FormData pre, Species species) {
        int best = Integer.MAX_VALUE;
        for (Evolution evolution : pre.getEvolutions()) {
            String result = evolution.getResult().getSpecies();
            if (result == null || !(result.equalsIgnoreCase(species.getResourceIdentifier().getPath()) || result.equalsIgnoreCase(species.getResourceIdentifier().toString()))) continue;
            int level = 0;
            boolean friendship = false;
            for (Requirement requirement : evolution.getRequirements()) {
                if (requirement instanceof LevelRequirement each) level = Math.max(level, each.getMinLevel());
                if (requirement instanceof FriendshipRequirement) friendship = true;
            }
            if (level <= 1) {
                if (evolution instanceof TradeEvolution) level = NON_LEVEL_TRADE;
                else if (evolution instanceof ItemInteractionEvolution) level = NON_LEVEL_ITEM;
                else if (friendship) level = NON_LEVEL_FRIENDSHIP;
                else level = NON_LEVEL_OTHER;
            }
            best = Math.min(best, level);
        }
        return best == Integer.MAX_VALUE ? 0 : best;
    }

    private static @Nullable Species species(@Nullable String name) {
        if (name == null || name.isBlank()) return null;
        ResourceLocation id = ResourceLocation.tryParse(name.contains(":") ? name.toLowerCase(Locale.ROOT) : "cobblemon:" + name.toLowerCase(Locale.ROOT));
        return id == null ? null : PokemonSpecies.getByIdentifier(id);
    }
}
