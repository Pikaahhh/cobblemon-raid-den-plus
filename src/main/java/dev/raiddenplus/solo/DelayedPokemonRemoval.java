package dev.raiddenplus.solo;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.List;

// Cobblemon takes a Pokemon back as soon as its owner can't see it.
// Doing that while the game loops over its entities can crash the server
public final class DelayedPokemonRemoval {
    private record Held(PokemonEntity pokemon, ServerPlayer player) {}

    private static final List<Held> HELD_REMOVALS = new ArrayList<>();
    private static int activeLoops;
    private static boolean releasing;

    private DelayedPokemonRemoval() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> {
            activeLoops = 0; // In case a loop crashed and never got to the end
            releaseHeld();
        });
    }

    public static void startLoop() { activeLoops++; }
    public static void endLoop() { if (activeLoops > 0 && --activeLoops == 0) releaseHeld(); }

    public static boolean hold(PokemonEntity pokemon, ServerPlayer player) {
        if (activeLoops == 0 || releasing) return false;
        HELD_REMOVALS.add(new Held(pokemon, player));
        return true;
    }

    private static void releaseHeld() {
        if (HELD_REMOVALS.isEmpty() || releasing) return;

        releasing = true;
        try {
            List<Held> removals = List.copyOf(HELD_REMOVALS);
            HELD_REMOVALS.clear();
            for (Held held : removals) {
                if (held.pokemon.isRemoved()) continue;
                try {
                    held.pokemon.stopSeenByPlayer(held.player);
                } catch (RuntimeException e) {
                    RaidDenPlus.LOGGER.warn("Couldn't take back {} after its owner stopped seeing it",
                            held.pokemon.getPokemon().getSpecies().getName(), e);
                }
            }
        } finally {
            releasing = false;
        }
    }
}
