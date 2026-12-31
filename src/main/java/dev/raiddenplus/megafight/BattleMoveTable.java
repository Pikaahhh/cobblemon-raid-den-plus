package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;
import dev.raiddenplus.RaidDenPlus;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

final class BattleMoveTable {
    private static volatile Map<String, BattleMove> moves;
    private static volatile Map<String, Set<String>> ownAnimations = Map.of();
    static volatile Set<String> effectNames = Set.of();

    private BattleMoveTable() {}

    private static @Nullable BattleMove getEntry(String id) {
        if (moves == null) load();
        return moves.get(id.toLowerCase(Locale.ROOT));
    }

    static @Nullable BattleMove get(String id) {
        BattleMove move = getEntry(id);
        if (move == null || move.onlyLooks) return null;
        return move;
    }

    static @Nullable BattleMove get(String id, String word) {
        BattleMove move = getEntry(id);
        BattleMove look = move == null ? null : move.looks.get(word);
        if (look != null && effectNames.contains(look.effectName)) return look;
        return get(id);
    }

    // Picks which look of the move this Pokemon gets. word is whatever else the battle said about the move, like its type
    static String pickLook(String id, String word, PokemonEntity user) {
        BattleMove move = getEntry(id);
        Pokemon pokemon = user.getPokemon();
        if (move == null || move.onlyLooks && pokemon.getAspects().stream()
                .anyMatch(aspect -> aspect.substring(aspect.indexOf('=') + 1).startsWith("mega"))) {
            return word;
        }
        String species = pokemon.getSpecies().getResourceIdentifier().getPath();
        String form = species + pokemon.getForm().getName().toLowerCase(Locale.ROOT);
        List<String> looks;
        if (!word.isEmpty()) looks = List.of(form + word, species + word);
        else if (pokemon.getShiny()) looks = List.of(species + "shiny", form, species);
        else looks = List.of(form, species);
        return looks.stream().filter(move.looks::containsKey).findFirst().orElse(word);
    }

    static boolean hasEffect(String id, PokemonEntity user) {
        BattleMove move = get(id);
        BattleMove look = get(id, pickLook(id, "", user));
        return move != null && effectNames.contains(move.effectName) || look != null && effectNames.contains(look.effectName);
    }

    static boolean hasOwnAnimation(String id, String species) {
        if (moves == null) load();
        return ownAnimations.getOrDefault(id.toLowerCase(Locale.ROOT), Set.of()).contains(species);
    }

    private static synchronized void load() {
        if (moves != null) return;

        Map<String, BattleMove> loadedMoves = new HashMap<>();
        Map<String, Set<String>> owners = new HashMap<>();
        try {
            if (effectNames.isEmpty()) effectNames = readEffectNames();
            for (Path path : BattleMoveFiles.listJsonFiles("data/raid_den_plus/battle_moves", "")) {
                try (Reader reader = Files.newBufferedReader(path)) {
                    Map<String, BattleMove> fileMoves = BattleMove.readAll(reader, (id, reason) ->
                            RaidDenPlus.LOGGER.warn("Battle moves: {} in {} was left out ({})", id, path.getFileName(), reason));
                    fileMoves.forEach((id, move) -> {
                        boolean hasAnyEffect = effectNames.contains(move.effectName)
                                || move.looks.values().stream().anyMatch(look -> effectNames.contains(look.effectName));
                        if (hasAnyEffect && loadedMoves.putIfAbsent(id, move) != null) {
                            RaidDenPlus.LOGGER.warn("Battle moves: {} is in more than one file", id);
                        }
                    });
                } catch (IOException | RuntimeException e) {
                    RaidDenPlus.LOGGER.warn("Battle moves: {} couldn't be read", path.getFileName(), e);
                }
            }
            for (Path path : BattleMoveFiles.listJsonFiles("data/raid_den_plus", "battle_own_anims")) {
                try (Reader reader = Files.newBufferedReader(path)) {
                    JsonParser.parseReader(reader).getAsJsonObject().asMap().forEach((id, speciesList) -> {
                        Set<String> species = new HashSet<>();
                        for (JsonElement name : speciesList.getAsJsonArray()) species.add(name.getAsString());
                        owners.put(id, species);
                    });
                } catch (IOException | RuntimeException e) {
                    RaidDenPlus.LOGGER.warn("Battle moves: {} couldn't be read", path.getFileName(), e);
                }
            }
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Battle moves: they couldn't be read", e);
        }
        ownAnimations = owners;
        moves = loadedMoves;
    }

    // The effects are big files and the server never needs them
    private static Set<String> readEffectNames() throws IOException {
        Set<String> names = new HashSet<>();
        for (Path path : BattleMoveFiles.listJsonFiles("assets/raid_den_plus/mega_fx", "moves")) {
            try (JsonReader reader = new JsonReader(Files.newBufferedReader(path))) {
                reader.beginObject();
                while (reader.hasNext()) {
                    if (reader.nextName().equals("moves")) {
                        reader.beginObject();
                        while (reader.hasNext()) {
                            names.add(reader.nextName());
                            reader.skipValue();
                        }
                        reader.endObject();
                    } else {
                        reader.skipValue();
                    }
                }
            } catch (IOException | RuntimeException e) {
                RaidDenPlus.LOGGER.warn("Battle moves: the looks in {} couldn't be read", path.getFileName(), e);
            }
        }
        return names;
    }
}
