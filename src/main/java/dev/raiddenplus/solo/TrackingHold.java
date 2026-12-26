package dev.raiddenplus.solo;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.List;

/** Keeps a level's tracked entities from changing while vanilla loops over them. */
public final class TrackingHold {
    private record Held(PokemonEntity pokemon, ServerPlayer player) {
    }

    private static final List<Held> HELD = new ArrayList<>();
    private static int loops;
    private static boolean running;

    private TrackingHold() {
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> {
            loops = 0;
            run();
        });
    }

    public static void enter() {
        loops++;
    }

    public static void exit() {
        if (loops > 0 && --loops == 0) run();
    }

    public static boolean hold(PokemonEntity pokemon, ServerPlayer player) {
        if (loops == 0 || running) return false;
        HELD.add(new Held(pokemon, player));
        return true;
    }

    private static void run() {
        if (HELD.isEmpty() || running) return;
        running = true;
        try {
            List<Held> now = List.copyOf(HELD);
            HELD.clear();
            for (Held held : now) {
                if (held.pokemon.isRemoved()) continue;
                try {
                    held.pokemon.stopSeenByPlayer(held.player);
                } catch (RuntimeException e) {
                    RaidDenPlus.LOGGER.warn("Couldn't take back {} after its owner stopped seeing it",
                            held.pokemon.getPokemon().getSpecies().getName(), e);
                }
            }
        } finally {
            running = false;
        }
    }
}
