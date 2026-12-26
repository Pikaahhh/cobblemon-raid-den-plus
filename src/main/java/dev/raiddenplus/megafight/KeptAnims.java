package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Fits moves' existing animations to the Mega fight. */
final class KeptAnims {
    record Part(String effect, double every, int spread, double least, double before) {
    }

    record Kept(boolean asIs, boolean timed, List<Part> parts, Set<Integer> bosses, Set<Integer> scripted) {
    }

    private static final Kept NONE = new Kept(false, false, List.of(), Set.of(), Set.of());
    private static final Map<String, Kept> READ = new ConcurrentHashMap<>();

    private KeptAnims() {
    }

    static List<Part> parts(String move, int num) {
        Kept own = num > 0 ? of(move + "_" + num) : NONE;
        return own.parts().isEmpty() ? of(move).parts() : own.parts();
    }

    static Kept of(String move) {
        return READ.computeIfAbsent(move, KeptAnims::read);
    }

    private static Kept read(String move) {
        try (InputStream in = KeptAnims.class.getResourceAsStream("/assets/raid_den_plus/mega_fx/keep/" + move + ".json")) {
            if (in == null) return NONE;
            JsonObject o = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            List<Part> parts = new ArrayList<>();
            for (JsonElement e : list(o, "parts")) {
                JsonObject p = e.getAsJsonObject();
                parts.add(new Part(p.get("effect").getAsString(), num(p, "every"), (int) num(p, "spread"), num(p, "least"),
                        num(p, "before")));
            }
            return new Kept(yes(o, "as_is"), yes(o, "timed"), List.copyOf(parts), numbers(o, "bosses"), numbers(o, "scripted"));
        } catch (IOException | RuntimeException e) {
            LoggerFactory.getLogger("Raid Den Plus").warn("Mega fight: {}'s kept animation couldn't be read", move, e);
            return NONE;
        }
    }

    private static boolean yes(JsonObject o, String k) {
        return o.has(k) && o.get(k).getAsBoolean();
    }

    private static JsonArray list(JsonObject o, String k) {
        return o.has(k) ? o.getAsJsonArray(k) : new JsonArray();
    }

    private static Set<Integer> numbers(JsonObject o, String k) {
        Set<Integer> out = new HashSet<>();
        for (JsonElement e : list(o, k)) {
            out.add(e.getAsInt());
        }
        return Set.copyOf(out);
    }

    private static double num(JsonObject o, String k) {
        return o.has(k) ? o.get(k).getAsDouble() : 0;
    }

    private record Alone(double strike, List<String> by) {
    }

    private static final Map<String, Alone> ALONE = new ConcurrentHashMap<>();

    static double alone(String move, @Nullable Entity user) {
        Alone a = ALONE.computeIfAbsent(move, m -> {
            try (InputStream in = KeptAnims.class.getResourceAsStream("/assets/raid_den_plus/mega_fx/keep/" + m + ".json")) {
                if (in == null) return new Alone(0, List.of());
                JsonObject o = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
                List<String> by = new ArrayList<>();
                for (JsonElement e : list(o, "by")) {
                    by.add(e.getAsString());
                }
                return new Alone(num(o, "alone"), List.copyOf(by));
            } catch (IOException | RuntimeException e) {
                return new Alone(0, List.of());
            }
        });
        if (a.strike <= 0 || a.by.isEmpty()) return a.strike;
        return user instanceof PokemonEntity p && a.by.contains(p.getPokemon().getSpecies().getResourceIdentifier().getPath()) ? a.strike
                : 0;
    }
}
