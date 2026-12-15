package dev.raiddenplus.compat;

import dev.raiddenplus.RaidDenPlus;

import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.api.types.ElementalType;
import com.cobblemon.mod.common.pokemon.FormData;
import com.cobblemon.mod.common.pokemon.Species;
import com.necro.raid.dens.common.blocks.entity.RaidCrystalBlockEntity;
import com.necro.raid.dens.common.data.raid.RaidBoss;
import com.necro.raid.dens.common.registry.CustomRaidRegistries;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

/**
 * Looks up a raid boss's own types and species for its den on the maps (maps.MapDens, maps.DenIcons). Our own bosses carry the
 * species in the id (t&lt;star&gt;/&lt;species&gt;, where a 7 star one can add a form after an underscore), read the same way as
 * SvRaidTiers, because Raid Dens only loads a boss once it is asked for. Other bosses are read from Raid Dens' RaidBoss once it has loaded, species and aspects included so regional
 * forms count. Types are Cobblemon's names in order ("fire", "flying") and are cached per id. When the types can't be found the
 * list is empty and the den shows "Dynamax".
 */
public final class SvRaidBossTypes {
    private static final Pattern OURS = Pattern.compile("t([1-7])/(?:" + SvRaidStars.GMAX + ")?(.+)");
    private static final Map<ResourceLocation, List<String>> KNOWN = new ConcurrentHashMap<>();
    private static final Map<ResourceLocation, Shape> SHAPES = new ConcurrentHashMap<>();

    private SvRaidBossTypes() {
    }

    /**
     * The boss's species id ("cobblemon:alakazam") and aspects, for its silhouette on the den's map card (maps.DenCard), or NONE
     * when unknown. Read the same way as the types, without creating the Pokémon.
     */
    public record Shape(String species, List<String> aspects) {
        public static final Shape NONE = new Shape("", List.of());

        public Shape {
            aspects = List.copyOf(aspects);
        }
    }

    /** Raid Dens' id for the boss in this crystal, or null with none: kept with the den's record while it is read loaded
     *  (maps.DenRecords.boss), so its species and types can still be looked up for the map while it is far off. */
    public static @Nullable ResourceLocation id(@Nullable BlockEntity crystal) {
        return crystal instanceof RaidCrystalBlockEntity raidCrystal ? raidCrystal.getRaidBossLocation() : null;
    }

    /** The species and aspects of this crystal's boss, or NONE. */
    public static Shape shape(@Nullable BlockEntity crystal) {
        if (!(crystal instanceof RaidCrystalBlockEntity raidCrystal)) return Shape.NONE;
        ResourceLocation id = raidCrystal.getRaidBossLocation();
        Shape shape = shape(id);
        if (shape != Shape.NONE || id == null) return shape;
        shape = shape(raidCrystal.getRaidBoss());
        if (shape != Shape.NONE) SHAPES.put(id, shape);
        return shape;
    }

    /** The species and aspects of the boss with this Raid Dens id (such as a den's next boss, maps.DenRecords.Next), or NONE. */
    public static Shape shape(@Nullable ResourceLocation boss) {
        if (boss == null) return Shape.NONE;
        Shape known = SHAPES.get(boss);
        if (known != null) return known;
        Shape shape = Shape.NONE;
        Matcher ours = OURS.matcher(boss.getPath());
        if (boss.getNamespace().equals(RaidDenPlus.NAMESPACE) && ours.matches()) {
            Species species = species(ourSpecies(ours.group(2)));
            // a G-Max boss (SvRaidStars.gmax) in its Gigantamax look on the den's card
            if (species != null) shape = new Shape(species.getResourceIdentifier().toString(), SvRaidStars.gmax(boss) ? List.of(MaxRaids.GMAX_LOOK) : List.of());
        }
        if (shape == Shape.NONE) shape = shape(CustomRaidRegistries.RAID_REGISTRY.getRaidBoss(boss));
        if (shape != Shape.NONE) SHAPES.put(boss, shape);
        return shape;
    }

    private static Shape shape(@Nullable RaidBoss raidBoss) {
        if (raidBoss == null) return Shape.NONE;
        PokemonProperties props = raidBoss.getBossProperties();
        Species species = props == null ? null : species(props.getSpecies());
        if (species == null) return Shape.NONE;
        Set<String> aspects = props.getAspects() == null ? new HashSet<>() : new HashSet<>(props.getAspects());
        if (Boolean.TRUE.equals(props.getGmaxFactor())) aspects.add(MaxRaids.GMAX_LOOK);
        return new Shape(species.getResourceIdentifier().toString(), List.copyOf(aspects));
    }

    /** The types of this crystal's boss, or an empty list. */
    public static List<String> of(@Nullable BlockEntity crystal) {
        if (!(crystal instanceof RaidCrystalBlockEntity raidCrystal)) return List.of();
        ResourceLocation id = raidCrystal.getRaidBossLocation();
        List<String> types = of(id);
        if (!types.isEmpty() || id == null) return types;
        // the crystal keeps its own RaidBoss once loaded, even when the registry can't supply it
        types = types(raidCrystal.getRaidBoss());
        if (!types.isEmpty()) KNOWN.put(id, types);
        return types;
    }

    /** The types of the boss with this Raid Dens id (such as a den's next boss, maps.DenRecords.Next), or an empty list. */
    public static List<String> of(@Nullable ResourceLocation boss) {
        if (boss == null) return List.of();
        List<String> known = KNOWN.get(boss);
        if (known != null) return known;
        List<String> types = List.of();
        Matcher ours = OURS.matcher(boss.getPath());
        if (boss.getNamespace().equals(RaidDenPlus.NAMESPACE) && ours.matches()) {
            types = types(species(ourSpecies(ours.group(2))), Set.of());
        }
        if (types.isEmpty()) types = types(CustomRaidRegistries.RAID_REGISTRY.getRaidBoss(boss));
        if (!types.isEmpty()) KNOWN.put(boss, types);
        return types;
    }

    private static List<String> types(@Nullable RaidBoss raidBoss) {
        if (raidBoss == null) return List.of();
        PokemonProperties props = raidBoss.getBossProperties();
        if (props == null) return List.of();
        Set<String> aspects = props.getAspects();
        return types(species(props.getSpecies()), aspects == null ? Set.of() : aspects);
    }

    private static List<String> types(@Nullable Species species, Set<String> aspects) {
        if (species == null) return List.of();
        FormData form = aspects.isEmpty() ? null : species.getForm(aspects);
        List<String> types = new ArrayList<>(2);
        for (ElementalType type : form != null ? form.getTypes() : species.getTypes()) {
            String name = type == null ? null : type.getName().toLowerCase(Locale.ROOT);
            if (name != null && !types.contains(name)) types.add(name);
        }
        return List.copyOf(types);
    }

    /** The species in one of our ids' names: a 7 star one's form after an underscore (ogerpon_wellspring) left off. */
    private static String ourSpecies(String name) {
        int form = name.indexOf('_');
        return form < 0 ? name : name.substring(0, form);
    }

    private static @Nullable Species species(@Nullable String name) {
        if (name == null || name.isBlank()) return null;
        String named = name.toLowerCase(Locale.ROOT);
        ResourceLocation id = ResourceLocation.tryParse(named.contains(":") ? named : "cobblemon:" + named);
        return id == null ? null : PokemonSpecies.INSTANCE.getByIdentifier(id);
    }
}
