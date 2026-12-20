package dev.raiddenplus.solo;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * Keeps a level's tracked entities from changing while vanilla loops over them. Cobblemon's PokemonEntity.stopSeenByPlayer discards
 * a sent out Pokémon as soon as its owner stops seeing it, and vanilla calls that from inside ChunkMap's loops. The discard takes
 * the Pokémon out of the map being looped over, which can crash the server.
 * <p>TrackingLoopMixin marks those loops and TrackingPokemonMixin holds the call back during one. Held calls run as soon as the
 * loop is done, so the Pokémon still goes back to its ball in the same tick. Server thread only.
 */
public final class TrackingHold {
    private record Held(PokemonEntity pokemon, ServerPlayer player) {
    }

    private static final List<Held> HELD = new ArrayList<>();
    private static int loops;
    private static boolean running;

    private TrackingHold() {
    }

    public static void register() {
        // a loop that threw never reached its end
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

    /** Whether this call is held until the loop is done (the mixin then cancels it). */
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
                    RaidDenPlus.LOGGER.warn("Couldn't take back {} after its owner stopped seeing it", held.pokemon.getPokemon().getSpecies().getName(), e);
                }
            }
        } finally {
            running = false;
        }
    }
}
