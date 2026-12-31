package dev.raiddenplus.mega;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.google.gson.*;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

// The glow is red for nearly all of them but Calyrex has blue
public final class DynamaxPalette {
    public static final DynamaxPalette RED = new DynamaxPalette("red", 0, 0, 0);
    private static final String FILE = "/assets/raid_den_plus/dynamax_colours.json";
    private static final Map<String, DynamaxPalette> BY_SPECIES = load();
    private static DynamaxPalette current = RED;

    public final String name;
    private final float hueShift, hueFrom, hueTo; // These are degrees of hue

    private DynamaxPalette(String name, float hueShift, float hueFrom, float hueTo) {
        this.name = name;
        this.hueShift = hueShift;
        this.hueFrom = hueFrom;
        this.hueTo = hueTo;
    }

    public boolean isRed() { return hueShift == 0; }

    public static DynamaxPalette fromEntity(@Nullable Entity entity) {
        if (entity instanceof PokemonEntity pokemon) return fromPokemon(pokemon.getPokemon());
        return RED;
    }

    public static DynamaxPalette fromPokemon(@Nullable Pokemon pokemon) {
        if (pokemon == null) return RED;
        DynamaxPalette palette = fromSpecies(pokemon.getSpecies().getResourceIdentifier().getPath());
        if (palette.isRed()) return fromSpecies(pokemon.getSpecies().getName());
        return palette;
    }

    public static DynamaxPalette fromSpecies(@Nullable String species) {
        if (species == null) return RED;
        return BY_SPECIES.getOrDefault(toKey(species.substring(species.indexOf(':') + 1)), RED);
    }

    private static String toKey(String species) {
        return species.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private static Map<String, DynamaxPalette> load() {
        Map<String, DynamaxPalette> bySpecies = new HashMap<>();
        try (InputStream stream = DynamaxPalette.class.getResourceAsStream(FILE)) {
            if (stream == null) throw new IllegalStateException("missing " + FILE);
            JsonObject json = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
            Map<String, DynamaxPalette> palettes = new HashMap<>();
            json.getAsJsonObject("palettes").asMap().forEach((name, palette) -> {
                JsonObject paletteJson = palette.getAsJsonObject();
                JsonArray hueBand = paletteJson.getAsJsonArray("band");
                palettes.put(name, new DynamaxPalette(name, paletteJson.get("hue_shift").getAsFloat(), hueBand.get(0).getAsFloat(),
                        hueBand.get(1).getAsFloat()));
            });
            json.getAsJsonObject("species").asMap().forEach((species, name) -> {
                DynamaxPalette palette = palettes.get(name.getAsString());
                if (palette == null) RaidDenPlus.LOGGER.warn("{}: {} has palette {}, which isn't defined", FILE, species, name);
                else bySpecies.put(toKey(species), palette);
            });
        } catch (Exception e) {
            RaidDenPlus.LOGGER.warn("Couldn't read {}, so every Dynamax is red", FILE, e);
        }
        return bySpecies;
    }

    // Swaps the Dynamax colours and returns the old ones, put them back when you're done
    public static DynamaxPalette use(@Nullable DynamaxPalette palette) {
        DynamaxPalette previous = current;
        current = palette == null ? RED : palette;
        return previous;
    }

    public static DynamaxPalette getCurrent() { return current; }
    public static int tint(int argb) { return current.shiftHue(argb); }

    public int shiftHue(int argb) {
        if (hueShift == 0) return argb;

        int r = argb >> 16 & 255, g = argb >> 8 & 255, b = argb & 255;
        int max = Math.max(r, Math.max(g, b));
        float range = max - Math.min(r, Math.min(g, b));
        if (range == 0) return argb;
        float sixth;
        if (max == r) sixth = (g - b) / range % 6;
        else if (max == g) sixth = (b - r) / range + 2;
        else sixth = (r - g) / range + 4;
        float hue = 60 * sixth;
        if (hue < 0) hue += 360;
        if (hueFrom > hueTo ? hue < hueFrom && hue >= hueTo : hue < hueFrom || hue >= hueTo) return argb;
        hue = ((hue + hueShift) % 360 + 360) % 360;
        float v = max / 255f;
        float c = v * (range / max);
        float x = c * (1 - Math.abs(hue / 60 % 2 - 1));
        float m = v - c;
        float[] rgb = switch ((int) (hue / 60) % 6) {
            case 0 -> new float[]{c, x, 0};
            case 1 -> new float[]{x, c, 0};
            case 2 -> new float[]{0, c, x};
            case 3 -> new float[]{0, x, c};
            case 4 -> new float[]{x, 0, c};
            default -> new float[]{c, 0, x};
        };
        int newR = Math.round((rgb[0] + m) * 255);
        int newG = Math.round((rgb[1] + m) * 255);
        int newB = Math.round((rgb[2] + m) * 255);
        return argb & 0xFF000000 | newR << 16 | newG << 8 | newB;
    }

    public ResourceLocation getTexture(ResourceLocation redTexture) {
        if (isRed()) return redTexture;
        int extensionStart = redTexture.getPath().lastIndexOf('.');
        if (extensionStart < 0) return redTexture.withSuffix("_" + name);
        return redTexture.withPath(path -> path.substring(0, extensionStart) + "_" + name + path.substring(extensionStart));
    }

    public String getTexture(String redTexture) {
        if (isRed()) return redTexture;
        return redTexture + "_" + name;
    }
}
