package dev.raiddenplus.config;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.GameRules;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import org.jetbrains.annotations.Nullable;

/**
 * The mod's gamerules.
 * <ul>
 * <li>sixStarRaids (default true): 6-star dens can appear.</li>
 * <li>sevenStarRaids (default false): 7-star dens, whose bosses are legendary and mythical Pokémon, can appear.</li>
 * </ul>
 * They're added on the main thread in common setup, because mods load in parallel and the gamerule list isn't thread-safe.
 */
public final class RaidRules {
    private static GameRules.Key<GameRules.BooleanValue> SIX_STAR_RAIDS;
    private static GameRules.Key<GameRules.BooleanValue> SEVEN_STAR_RAIDS;

    private RaidRules() {
    }

    public static void register(IEventBus modBus) {
        modBus.addListener(FMLCommonSetupEvent.class, event -> event.enqueueWork(() -> {
            SIX_STAR_RAIDS = GameRules.register("sixStarRaids", GameRules.Category.SPAWNING, GameRules.BooleanValue.create(true));
            SEVEN_STAR_RAIDS = GameRules.register("sevenStarRaids", GameRules.Category.SPAWNING, GameRules.BooleanValue.create(false));
        }));
    }

    public static boolean sixStarRaids(@Nullable MinecraftServer server) {
        return server != null && SIX_STAR_RAIDS != null && server.getGameRules().getBoolean(SIX_STAR_RAIDS);
    }

    public static boolean sevenStarRaids(@Nullable MinecraftServer server) {
        return server != null && SEVEN_STAR_RAIDS != null && server.getGameRules().getBoolean(SEVEN_STAR_RAIDS);
    }
}
