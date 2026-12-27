package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.api.types.ElementalType;
import com.cobblemon.mod.common.pokemon.FormData;
import com.cobblemon.mod.common.pokemon.Species;
import com.necro.raid.dens.common.blocks.entity.RaidCrystalBlockEntity;
import com.necro.raid.dens.common.data.raid.RaidBoss;
import com.necro.raid.dens.common.registry.CustomRaidRegistries;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.megaden.MegaDens;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Looks up a raid boss's own types and species for its den on the maps. */
public final class SvRaidBossTypes {
    private static final Pattern OURS = Pattern.compile("t([1-7])/(?:" + SvRaidStars.GMAX + ")?(.+)");
    private static final Map<ResourceLocation, List<String>> KNOWN = new ConcurrentHashMap<>();
    private static final Map<ResourceLocation, Shape> SHAPES = new ConcurrentHashMap<>();

    private SvRaidBossTypes() {
    }

    public record Shape(String species, List<String> aspects) {
        public static final Shape NONE = new Shape("", List.of());

        public Shape {
            aspects = List.copyOf(aspects);
        }
    }

    public static @Nullable ResourceLocation id(@Nullable BlockEntity crystal) {
        return crystal instanceof RaidCrystalBlockEntity raidCrystal ? raidCrystal.getRaidBossLocation() : null;
    }

    public static Shape shape(@Nullable BlockEntity crystal) {
        if (!(crystal instanceof RaidCrystalBlockEntity raidCrystal)) return Shape.NONE;
        ResourceLocation id = raidCrystal.getRaidBossLocation();
        Shape shape = shape(id);
        if (shape != Shape.NONE || id == null) return shape;
        shape = shape(raidCrystal.getRaidBoss());
        if (shape != Shape.NONE) SHAPES.put(id, shape);
        return shape;
    }

    public static Shape shape(@Nullable ResourceLocation boss) {
        if (boss == null) return Shape.NONE;
        Shape known = SHAPES.get(boss);
        if (known != null) return known;
        Shape shape = Shape.NONE;
        Matcher ours = OURS.matcher(boss.getPath());
        if (boss.getNamespace().equals(RaidDenPlus.NAMESPACE) && ours.matches()) {
            FormData form = SvRaidTiers.formOf(ourSpecies(ours.group(2)));
            if (form != null) {
                shape = new Shape(form.getSpecies().getResourceIdentifier().toString(),
                        SvRaidStars.gmax(boss) ? List.of(MaxRaids.GMAX_LOOK) : form.getAspects());
            }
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
        Set<String> aspects = aspects(raidBoss, props);
        if (Boolean.TRUE.equals(props.getGmaxFactor())) aspects.add(MaxRaids.GMAX_LOOK);
        return new Shape(species.getResourceIdentifier().toString(), List.copyOf(aspects));
    }

    public static List<String> of(@Nullable BlockEntity crystal) {
        if (!(crystal instanceof RaidCrystalBlockEntity raidCrystal)) return List.of();
        ResourceLocation id = raidCrystal.getRaidBossLocation();
        List<String> types = of(id);
        if (!types.isEmpty() || id == null) return types;
        types = types(raidCrystal.getRaidBoss());
        if (!types.isEmpty()) KNOWN.put(id, types);
        return types;
    }

    public static List<String> of(@Nullable ResourceLocation boss) {
        if (boss == null) return List.of();
        List<String> known = KNOWN.get(boss);
        if (known != null) return known;
        List<String> types = List.of();
        Matcher ours = OURS.matcher(boss.getPath());
        if (boss.getNamespace().equals(RaidDenPlus.NAMESPACE) && ours.matches()) {
            FormData form = SvRaidTiers.formOf(ourSpecies(ours.group(2)));
            types = form == null ? List.of() : types(form.getSpecies(), Set.copyOf(form.getAspects()));
        }
        if (types.isEmpty()) types = types(CustomRaidRegistries.RAID_REGISTRY.getRaidBoss(boss));
        if (!types.isEmpty()) KNOWN.put(boss, types);
        return types;
    }

    private static List<String> types(@Nullable RaidBoss raidBoss) {
        if (raidBoss == null) return List.of();
        PokemonProperties props = raidBoss.getBossProperties();
        if (props == null) return List.of();
        return types(species(props.getSpecies()), aspects(raidBoss, props));
    }

    private static Set<String> aspects(RaidBoss raidBoss, PokemonProperties props) {
        if (MegaDens.is(raidBoss)) {
            if (raidBoss.getDisplaySpeciesIdentifier() != null && raidBoss.getDisplayAspects() != null) {
                return new HashSet<>(raidBoss.getDisplayAspects());
            }
            try {
                return new HashSet<>(props.create().getAspects());
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.warn("Couldn't make the Mega boss {} to read its form: {}", raidBoss.getId(), e.toString());
            }
        }
        return props.getAspects() == null ? new HashSet<>() : new HashSet<>(props.getAspects());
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
