package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;
import dev.raiddenplus.RaidDenPlus;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Reads the battle move files. */
final class BattleMoveTable {
    private static final String FOLDER = "data/raid_den_plus/battle_moves";
    private static final String SCRIPTS = "assets/raid_den_plus/mega_fx";
    private static final String OWN = "data/raid_den_plus/battle_own_anims.json";
    private static volatile Map<String, BattleMove> moves;
    private static volatile Map<String, Set<String>> own = Map.of();
    private static volatile Set<String> drawn = Set.of();

    private BattleMoveTable() {
    }

    static @Nullable BattleMove get(String id) {
        if (moves == null) load();
        return moves.get(id.toLowerCase(Locale.ROOT));
    }

    static @Nullable BattleMove get(String id, String word) {
        BattleMove m = get(id);
        BattleMove look = m == null ? null : m.looks().get(word);
        return look != null && drawn.contains(look.art()) ? look : m;
    }

    static String as(String id, String word, PokemonEntity user) {
        BattleMove m = word.isEmpty() ? get(id) : null;
        String species = user.getPokemon().getSpecies().getResourceIdentifier().getPath();
        return m != null && m.looks().containsKey(species) ? species : word;
    }

    static boolean own(String id, String species) {
        if (moves == null) load();
        return own.getOrDefault(id.toLowerCase(Locale.ROOT), Set.of()).contains(species);
    }

    private static synchronized void load() {
        if (moves != null) return;
        Map<String, BattleMove> all = new HashMap<>();
        Map<String, Set<String>> theirs = new HashMap<>();
        try {
            Set<String> scripts = scripts();
            drawn = scripts;
            for (Path p : BattleMoveFiles.in(FOLDER, "")) {
                try (Reader in = Files.newBufferedReader(p)) {
                    BattleMove
                            .read(in,
                                    (id, why) -> RaidDenPlus.LOGGER.warn("Battle moves: {} in {} was left out ({})", id, p.getFileName(),
                                            why))
                            .forEach((id, m) -> {
                                if (!scripts.contains(m.art())) {
                                    RaidDenPlus.LOGGER.debug("Battle moves: {} has no look yet", id);
                                } else if (all.putIfAbsent(id, m) != null) {
                                    RaidDenPlus.LOGGER.warn("Battle moves: {} is in more than one file", id);
                                }
                            });
                } catch (IOException | RuntimeException e) {
                    RaidDenPlus.LOGGER.warn("Battle moves: {} couldn't be read", p.getFileName(), e);
                }
            }
            for (Path p : BattleMoveFiles.in(OWN.substring(0, OWN.lastIndexOf('/')),
                    OWN.substring(OWN.lastIndexOf('/') + 1, OWN.length() - 5))) {
                try (Reader in = Files.newBufferedReader(p)) {
                    for (Map.Entry<String, JsonElement> e : JsonParser.parseReader(in).getAsJsonObject().entrySet()) {
                        Set<String> who = new HashSet<>();
                        for (JsonElement s : e.getValue().getAsJsonArray()) {
                            who.add(s.getAsString());
                        }
                        theirs.put(e.getKey(), who);
                    }
                }
            }
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Battle moves: they couldn't be read", e);
        }
        own = theirs;
        moves = all;
        RaidDenPlus.LOGGER.debug("Battle moves: {} moves only battles show", all.size());
    }

    private static Set<String> scripts() throws IOException {
        Set<String> out = new HashSet<>();
        for (Path p : BattleMoveFiles.in(SCRIPTS, "moves")) {
            try (JsonReader in = new JsonReader(Files.newBufferedReader(p))) {
                in.beginObject();
                while (in.hasNext()) {
                    if (!in.nextName().equals("moves")) {
                        in.skipValue();
                        continue;
                    }
                    in.beginObject();
                    while (in.hasNext()) {
                        out.add(in.nextName());
                        in.skipValue();
                    }
                    in.endObject();
                }
            } catch (IOException | RuntimeException e) {
                RaidDenPlus.LOGGER.warn("Battle moves: the looks in {} couldn't be read", p.getFileName(), e);
            }
        }
        return out;
    }
}
