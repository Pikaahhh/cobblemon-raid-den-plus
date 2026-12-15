package dev.raiddenplus.config;

import net.fabricmc.fabric.api.gamerule.v1.GameRuleFactory;
import net.fabricmc.fabric.api.gamerule.v1.GameRuleRegistry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.GameRules;
import org.jetbrains.annotations.Nullable;

/**
 * The mod's gamerules.
 * <ul>
 * <li>sixStarRaids (default true): 6-star dens can appear.</li>
 * <li>sevenStarRaids (default false): 7-star dens, whose bosses are legendary and mythical Pokémon, can appear.</li>
 * </ul>
 */
public final class RaidRules {
    public static final GameRules.Key<GameRules.BooleanValue> SIX_STAR_RAIDS =
            GameRuleRegistry.register("sixStarRaids", GameRules.Category.SPAWNING, GameRuleFactory.createBooleanRule(true));
    public static final GameRules.Key<GameRules.BooleanValue> SEVEN_STAR_RAIDS =
            GameRuleRegistry.register("sevenStarRaids", GameRules.Category.SPAWNING, GameRuleFactory.createBooleanRule(false));

    private RaidRules() {
    }

    /** Loads the class, which registers the rules. */
    public static void register() {
    }

    public static boolean sixStarRaids(@Nullable MinecraftServer server) {
        return server != null && server.getGameRules().getBoolean(SIX_STAR_RAIDS);
    }

    public static boolean sevenStarRaids(@Nullable MinecraftServer server) {
        return server != null && server.getGameRules().getBoolean(SEVEN_STAR_RAIDS);
    }
}
