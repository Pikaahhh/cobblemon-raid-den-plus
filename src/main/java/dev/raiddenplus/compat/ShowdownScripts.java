package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.google.gson.Gson;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

// Loads the scripts we run inside Showdown from data/raid_den_plus/showdown
public final class ShowdownScripts {
    private static final Gson GSON = new Gson();
    private static final Map<String, String> LOADED = new ConcurrentHashMap<>();

    public static String get(String name) {
        return LOADED.computeIfAbsent(name, ShowdownScripts::load);
    }

    static String call(String name, Object... arguments) {
        return get(name) + Arrays.stream(arguments).map(GSON::toJson).collect(Collectors.joining(", ", "(", ")"));
    }

    static void runInBattle(PokemonBattle battle, String name, Object... arguments) {
        // Showdown forgets a battle once it ends and sending it anything would crash the battle that's still going
        if (battle.getEnded()) return;
        // Showdown reads one command per line and our >eval turns \f back into line breaks
        battle.writeShowdownAction(">eval " + call(name, arguments).replace('\n', '\f'));
    }

    private static String load(String name) {
        try (InputStream stream = ShowdownScripts.class.getResourceAsStream("/data/raid_den_plus/showdown/" + name + ".js")) {
            if (stream == null) throw new IllegalStateException("Missing Showdown script " + name);
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8).replace("\r", "").strip();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
