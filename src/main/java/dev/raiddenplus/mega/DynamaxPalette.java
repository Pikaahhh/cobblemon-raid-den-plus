package dev.raiddenplus.mega;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** The colours of a Pokémon's Dynamax energy: red for nearly all, blue for Calyrex, as in Sword and Shield. */
public final class DynamaxPalette {
    public static final DynamaxPalette RED = new DynamaxPalette("red", 0, 0, 0);

    private static final String FILE = "/assets/raid_den_plus/dynamax_colours.json";
    private static @Nullable Map<String, DynamaxPalette> species;
    private static DynamaxPalette current = RED;

    public final String name;
    private final float shift, from, to;

    private DynamaxPalette(String name, float shift, float from, float to) {
        this.name = name;
        this.shift = shift;
        this.from = from;
        this.to = to;
    }

    public boolean red() {
        return shift == 0;
    }

    public static DynamaxPalette of(@Nullable Entity entity) {
        return entity instanceof PokemonEntity mon ? of(mon.getPokemon()) : RED;
    }

    public static DynamaxPalette of(@Nullable Pokemon pokemon) {
        if (pokemon == null) return RED;
        DynamaxPalette p = of(pokemon.getSpecies().getResourceIdentifier().getPath());
        return p.red() ? of(pokemon.getSpecies().getName()) : p;
    }

    public static DynamaxPalette of(@Nullable String speciesName) {
        if (speciesName == null) return RED;
        String key = speciesName.substring(speciesName.indexOf(':') + 1).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        return load().getOrDefault(key, RED);
    }

    private static synchronized Map<String, DynamaxPalette> load() {
        if (species != null) return species;
        Map<String, DynamaxPalette> out = new HashMap<>();
        try (InputStream in = DynamaxPalette.class.getResourceAsStream(FILE)) {
            if (in == null) throw new IllegalStateException("missing " + FILE);
            JsonObject json = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            Map<String, DynamaxPalette> palettes = new HashMap<>();
            for (Map.Entry<String, JsonElement> e : json.getAsJsonObject("palettes").entrySet()) {
                JsonObject p = e.getValue().getAsJsonObject();
                var band = p.getAsJsonArray("band");
                palettes.put(e.getKey(), new DynamaxPalette(e.getKey(), p.get("hue_shift").getAsFloat(), band.get(0).getAsFloat(),
                        band.get(1).getAsFloat()));
            }
            for (Map.Entry<String, JsonElement> e : json.getAsJsonObject("species").entrySet()) {
                DynamaxPalette p = palettes.get(e.getValue().getAsString());
                if (p == null) {
                    RaidDenPlus.LOGGER.warn("{}: {} has palette {}, which isn't defined", FILE, e.getKey(), e.getValue());
                } else {
                    out.put(e.getKey().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", ""), p);
                }
            }
        } catch (Exception e) {
            RaidDenPlus.LOGGER.warn("Couldn't read {}, so every Dynamax is red", FILE, e);
        }
        species = out;
        return out;
    }

    public static DynamaxPalette use(DynamaxPalette p) {
        DynamaxPalette before = current;
        current = p == null ? RED : p;
        return before;
    }

    public static DynamaxPalette current() {
        return current;
    }

    public static int tint(int argb) {
        return current.map(argb);
    }

    public int map(int argb) {
        if (shift == 0) return argb;
        int r = argb >> 16 & 255;
        int g = argb >> 8 & 255;
        int b = argb & 255;
        int max = Math.max(r, Math.max(g, b));
        int min = Math.min(r, Math.min(g, b));
        if (max == min) return argb;
        float d = max - min;
        float h;
        if (max == r) {
            h = 60 * (((g - b) / d) % 6);
        } else if (max == g) {
            h = 60 * ((b - r) / d + 2);
        } else {
            h = 60 * ((r - g) / d + 4);
        }
        if (h < 0) h += 360;
        boolean in = from > to ? h >= from || h < to : h >= from && h < to;
        if (!in) return argb;
        h = ((h + shift) % 360 + 360) % 360;
        float s = d / max;
        float v = max / 255f;
        float c = v * s;
        float x = c * (1 - Math.abs((h / 60) % 2 - 1));
        float m = v - c;
        float rr, gg, bb;
        switch ((int) (h / 60) % 6) {
            case 0 -> {
                rr = c;
                gg = x;
                bb = 0;
            }
            case 1 -> {
                rr = x;
                gg = c;
                bb = 0;
            }
            case 2 -> {
                rr = 0;
                gg = c;
                bb = x;
            }
            case 3 -> {
                rr = 0;
                gg = x;
                bb = c;
            }
            case 4 -> {
                rr = x;
                gg = 0;
                bb = c;
            }
            default -> {
                rr = c;
                gg = 0;
                bb = x;
            }
        }
        return argb & 0xFF000000 | Math.round((rr + m) * 255) << 16 | Math.round((gg + m) * 255) << 8 | Math.round((bb + m) * 255);
    }

    public ResourceLocation texture(ResourceLocation red) {
        if (red()) return red;
        String path = red.getPath();
        int dot = path.lastIndexOf('.');
        return ResourceLocation.fromNamespaceAndPath(red.getNamespace(),
                dot < 0 ? path + "_" + name : path.substring(0, dot) + "_" + name + path.substring(dot));
    }

    public String texture(String red) {
        return red() ? red : red + "_" + name;
    }
}
