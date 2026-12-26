package dev.raiddenplus.config;

import dev.raiddenplus.compat.StandardDens;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.GameRules;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import org.jetbrains.annotations.Nullable;

/** The mod's gamerules. */
public final class RaidRules {
    private static GameRules.Key<GameRules.BooleanValue> SIX_STAR_RAIDS;
    private static GameRules.Key<GameRules.BooleanValue> SEVEN_STAR_RAIDS;
    private static GameRules.Key<GameRules.BooleanValue> PRESERVE_STANDARD_RAIDS;

    private RaidRules() {
    }

    public static void register(IEventBus modBus) {
        modBus.addListener(FMLCommonSetupEvent.class, event -> event.enqueueWork(() -> {
            SIX_STAR_RAIDS = GameRules.register("sixStarRaids", GameRules.Category.SPAWNING, GameRules.BooleanValue.create(true));
            SEVEN_STAR_RAIDS = GameRules.register("sevenStarRaids", GameRules.Category.SPAWNING, GameRules.BooleanValue.create(false));
            PRESERVE_STANDARD_RAIDS = GameRules.register("preserveStandardRaids", GameRules.Category.SPAWNING,
                    GameRules.BooleanValue.create(false, (server, rule) -> StandardDens.ruleChanged(server)));
        }));
    }

    public static boolean sixStarRaids(@Nullable MinecraftServer server) {
        return server != null && SIX_STAR_RAIDS != null && server.getGameRules().getBoolean(SIX_STAR_RAIDS);
    }

    public static boolean sevenStarRaids(@Nullable MinecraftServer server) {
        return server != null && SEVEN_STAR_RAIDS != null && server.getGameRules().getBoolean(SEVEN_STAR_RAIDS);
    }

    public static boolean preserveStandardRaids(@Nullable MinecraftServer server) {
        return server != null && PRESERVE_STANDARD_RAIDS != null
                && server.getWorldData().getGameRules().getBoolean(PRESERVE_STANDARD_RAIDS);
    }
}
