package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.google.gson.*;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

final class KeptAnims {
    record Part(String effect, double repeatSeconds, int extraCopies, double minDuration, double secondsBeforeHit) {}

    record Kept(boolean asIs, boolean timed, List<Part> parts, Set<Integer> bosses, Set<Integer> scripted) {}

    // Animations that do everything themselves (for every Pokemon if species is empty)
    private record Alone(double strikeSeconds, Set<String> species) {}

    private static final Kept NONE = new Kept(false, false, List.of(), Set.of(), Set.of());
    private static final Map<String, Kept> KEPT_BY_MOVE = new ConcurrentHashMap<>();
    private static final Map<String, Alone> ALONE_BY_MOVE = new ConcurrentHashMap<>();

    private KeptAnims() {}

    static List<Part> getParts(String move, int moveNumber) {
        List<Part> numberedParts = moveNumber > 0 ? get(move + "_" + moveNumber).parts : List.of();
        if (numberedParts.isEmpty()) return get(move).parts;
        return numberedParts;
    }

    static Kept get(String move) {
        return KEPT_BY_MOVE.computeIfAbsent(move,
                moveKey -> read(moveKey, NONE, json -> new Kept(getBoolean(json, "as_is"), getBoolean(json, "timed"),
                streamArray(json, "parts").map(part -> readPart(part.getAsJsonObject())).toList(), getIntegers(json, "bosses"),
                getIntegers(json, "scripted"))));
    }

    private static Part readPart(JsonObject json) {
        return new Part(json.get("effect").getAsString(), getNumber(json, "every"), (int) getNumber(json, "spread"),
                getNumber(json, "least"), getNumber(json, "before"));
    }

    static double getOwnStrikeSeconds(String move, @Nullable Entity user) {
        Alone alone = ALONE_BY_MOVE.computeIfAbsent(move,
                moveKey -> read(moveKey, new Alone(0, Set.of()),
                json -> new Alone(getNumber(json, "alone"),
                streamArray(json, "by").map(JsonElement::getAsString).collect(Collectors.toSet()))));
        boolean isForSpecies = alone.species.isEmpty() || user instanceof PokemonEntity entity
                && alone.species.contains(entity.getPokemon().getSpecies().getResourceIdentifier().getPath());
        if (isForSpecies || alone.strikeSeconds <= 0) return alone.strikeSeconds;
        return 0;
    }

    // Kept and Alone are read separately so a mistake in one doesn't lose the other
    private static <T> T read(String move, T fallback, Function<JsonObject, T> parser) {
        try (InputStream in = AddonFiles.open("/assets/raid_den_plus/mega_fx/keep/" + move + ".json")) {
            if (in == null) return fallback;
            return parser.apply(JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8))
                    .getAsJsonObject());
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Mega fight: {}'s kept animation couldn't be read", move, e);
            return fallback;
        }
    }

    private static boolean getBoolean(JsonObject json, String key) {
        return json.has(key) && json.get(key).getAsBoolean();
    }

    private static double getNumber(JsonObject json, String key) {
        return json.has(key) ? json.get(key).getAsDouble() : 0;
    }

    private static Stream<JsonElement> streamArray(JsonObject json, String key) {
        if (json.has(key)) return json.getAsJsonArray(key).asList().stream();
        return Stream.of();
    }

    private static Set<Integer> getIntegers(JsonObject json, String key) {
        return streamArray(json, key).map(JsonElement::getAsInt).collect(Collectors.toSet());
    }
}
