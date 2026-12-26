package dev.raiddenplus.config;

import dev.raiddenplus.compat.StandardDens;
import net.fabricmc.fabric.api.gamerule.v1.GameRuleFactory;
import net.fabricmc.fabric.api.gamerule.v1.GameRuleRegistry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.GameRules;
import org.jetbrains.annotations.Nullable;

/** The mod's gamerules. */
public final class RaidRules {
    public static final GameRules.Key<GameRules.BooleanValue> SIX_STAR_RAIDS = GameRuleRegistry.register("sixStarRaids",
            GameRules.Category.SPAWNING, GameRuleFactory.createBooleanRule(true));
    public static final GameRules.Key<GameRules.BooleanValue> SEVEN_STAR_RAIDS = GameRuleRegistry.register("sevenStarRaids",
            GameRules.Category.SPAWNING, GameRuleFactory.createBooleanRule(false));
    public static final GameRules.Key<GameRules.BooleanValue> PRESERVE_STANDARD_RAIDS = GameRuleRegistry.register("preserveStandardRaids",
            GameRules.Category.SPAWNING, GameRuleFactory.createBooleanRule(false, (server, rule) -> StandardDens.ruleChanged(server)));

    private RaidRules() {
    }

    public static void register() {
    }

    public static boolean sixStarRaids(@Nullable MinecraftServer server) {
        return server != null && server.getGameRules().getBoolean(SIX_STAR_RAIDS);
    }

    public static boolean sevenStarRaids(@Nullable MinecraftServer server) {
        return server != null && server.getGameRules().getBoolean(SEVEN_STAR_RAIDS);
    }

    public static boolean preserveStandardRaids(@Nullable MinecraftServer server) {
        return server != null && server.getWorldData().getGameRules().getBoolean(PRESERVE_STANDARD_RAIDS);
    }
}
