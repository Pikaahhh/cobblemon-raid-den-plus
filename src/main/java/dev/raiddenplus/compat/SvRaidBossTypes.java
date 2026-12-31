package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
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

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.regex.Matcher;

public final class SvRaidBossTypes {
    public record Look(String species, List<String> aspects) {
        public static final Look NONE = new Look("", List.of());

        public Look { aspects = List.copyOf(aspects); }
    }

    // Raid Dens unloads boss files after a while so this keeps what was in them
    private record Lookup<T>(T fallback, BiFunction<ResourceLocation, FormData, T> fromForm, Function<RaidBoss, T> fromFile,
            Map<ResourceLocation, T> cache) {
        T find(@Nullable ResourceLocation id, @Nullable BlockEntity crystal) {
            if (id == null) return fallback;
            T found = cache.get(id);
            if (found != null) return found;
            FormData form = findOurForm(id);
            found = form == null ? fallback : fromForm.apply(id, form);
            if (found.equals(fallback)) found = readBossFile(CustomRaidRegistries.RAID_REGISTRY.getRaidBoss(id));
            if (found.equals(fallback) && crystal instanceof RaidCrystalBlockEntity raidCrystal) {
                found = readBossFile(raidCrystal.getRaidBoss());
            }
            if (!found.equals(fallback)) cache.put(id, found);
            return found;
        }

        private T readBossFile(@Nullable RaidBoss boss) {
            if (boss == null || boss.getBossProperties() == null) return fallback;
            return fromFile.apply(boss);
        }
    }

    private static final Lookup<Look> SHAPES = new Lookup<>(Look.NONE, SvRaidBossTypes::createShape, SvRaidBossTypes::createShape,
            new ConcurrentHashMap<>());
    private static final Lookup<List<String>> TYPES = new Lookup<>(List.of(), SvRaidBossTypes::readTypes, SvRaidBossTypes::readTypes,
            new ConcurrentHashMap<>());

    public static @Nullable ResourceLocation getBossId(@Nullable BlockEntity crystal) {
        if (crystal instanceof RaidCrystalBlockEntity raidCrystal) return raidCrystal.getRaidBossLocation();
        return null;
    }

    public static Look getShape(@Nullable BlockEntity crystal) {
        return SHAPES.find(getBossId(crystal), crystal);
    }

    public static Look getShape(@Nullable ResourceLocation boss) { return SHAPES.find(boss, null); }

    public static List<String> getTypes(@Nullable BlockEntity crystal) {
        return TYPES.find(getBossId(crystal), crystal);
    }

    public static List<String> getTypes(@Nullable ResourceLocation boss) { return TYPES.find(boss, null); }

    // Our bosses have the Pokemon in the file name so there's no need to load the file
    private static @Nullable FormData findOurForm(ResourceLocation boss) {
        Matcher matcher = SvRaidTiers.OUR_BOSS_PATH.matcher(boss.getPath());
        if (boss.getNamespace().equals(RaidDenPlus.NAMESPACE) && matcher.matches()) {
            return SvRaidTiers.findForm(matcher.group(2).split("_", 2)[0]);
        }
        return null;
    }

    private static Look createShape(ResourceLocation id, FormData form) {
        return new Look(form.getSpecies().getResourceIdentifier().toString(),
                SvRaidStars.isGmax(id) ? List.of(MaxRaids.GMAX_LOOK) : form.getAspects());
    }

    private static Look createShape(RaidBoss boss) {
        PokemonProperties properties = boss.getBossProperties();
        Species species = findSpecies(properties);
        if (species == null) return Look.NONE;
        Set<String> aspects = readAspects(boss, properties);
        if (Boolean.TRUE.equals(properties.getGmaxFactor())) aspects.add(MaxRaids.GMAX_LOOK);
        return new Look(species.getResourceIdentifier().toString(), List.copyOf(aspects));
    }

    private static List<String> readTypes(ResourceLocation id, FormData form) {
        return listTypes(form.getSpecies(), Set.copyOf(form.getAspects()));
    }

    private static List<String> readTypes(RaidBoss boss) {
        return listTypes(findSpecies(boss.getBossProperties()), readAspects(boss, boss.getBossProperties()));
    }

    private static Set<String> readAspects(RaidBoss boss, PokemonProperties properties) {
        if (MegaDens.isMega(boss)) {
            if (boss.getDisplaySpeciesIdentifier() != null && boss.getDisplayAspects() != null) {
                return new HashSet<>(boss.getDisplayAspects());
            }
            try {
                return new HashSet<>(properties.create().getAspects());
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.warn("Couldn't make the Mega boss {} to read its form: {}", boss.getId(), e.toString());
            }
        }
        if (properties.getAspects() == null) return new HashSet<>();
        return new HashSet<>(properties.getAspects());
    }

    private static List<String> listTypes(@Nullable Species species, Set<String> aspects) {
        if (species == null) return List.of();
        FormData form = aspects.isEmpty() ? null : species.getForm(aspects);
        Set<String> types = new LinkedHashSet<>();
        for (ElementalType type : form != null ? form.getTypes() : species.getTypes()) {
            if (type != null) types.add(type.getName().toLowerCase(Locale.ROOT));
        }
        return List.copyOf(types);
    }

    private static @Nullable Species findSpecies(PokemonProperties properties) {
        if (properties.getSpecies() == null) return null;
        return SvRaidTiers.findSpecies(properties.getSpecies().toLowerCase(Locale.ROOT));
    }
}
