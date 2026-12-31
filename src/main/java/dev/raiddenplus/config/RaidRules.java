package dev.raiddenplus.config;

import com.mojang.serialization.DynamicLike;
import dev.raiddenplus.compat.StandardDens;
import net.fabricmc.fabric.api.gamerule.v1.GameRuleFactory;
import net.fabricmc.fabric.api.gamerule.v1.GameRuleRegistry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.GameRules;
import org.jetbrains.annotations.Nullable;

public final class RaidRules {
    public static final GameRules.Key<GameRules.BooleanValue> SIX_STAR_RAIDS = registerRule("sixStarRaids",
            GameRuleFactory.createBooleanRule(true));
    public static final GameRules.Key<GameRules.BooleanValue> SEVEN_STAR_RAIDS = registerRule("sevenStarRaids",
            GameRuleFactory.createBooleanRule(false));
    public static final GameRules.Key<GameRules.IntegerValue> ORIGINAL_RAID_SPLIT_PERCENTAGE = registerRule("originalRaidSplitPercentage",
            GameRuleFactory.createIntRule(0, 0, 100, (server, rule) -> StandardDens.onRuleChanged(server)));
    public static final GameRules.Key<GameRules.BooleanValue> USE_UNSET_MEGAS = registerRule("useUnsetMegas",
            GameRuleFactory.createBooleanRule(false));
    public static final GameRules.Key<GameRules.BooleanValue> RAIDS_GIVE_MEGA_STONES = registerRule("raidsGiveMegaStones",
            GameRuleFactory.createBooleanRule(true));

    private RaidRules() {}

    // Empty on purpose, calling it loads the class which registers the rules
    public static void register() {}

    private static <T extends GameRules.Value<T>> GameRules.Key<T> registerRule(String name, GameRules.Type<T> type) {
        return GameRuleRegistry.register(name, GameRules.Category.SPAWNING, type);
    }

    public static boolean sixStarRaids(@Nullable MinecraftServer server) {
        return server != null && server.getGameRules().getBoolean(SIX_STAR_RAIDS);
    }

    public static boolean sevenStarRaids(@Nullable MinecraftServer server) {
        return server != null && server.getGameRules().getBoolean(SEVEN_STAR_RAIDS);
    }

    public static int originalRaidSplitPercentage(@Nullable MinecraftServer server) {
        // Also gets asked while the server is starting and there's no world yet then
        return server == null ? 0 : server.getWorldData().getGameRules().getInt(ORIGINAL_RAID_SPLIT_PERCENTAGE);
    }

    // This one replaced preserveStandardRaids, which made half the dens original
    public static void readOldSplitRule(GameRules rules, DynamicLike<?> saved) {
        boolean wasOn = saved.get("preserveStandardRaids").asString("").equals("true");
        boolean hasNewRule = saved.get("originalRaidSplitPercentage").result().isPresent();
        if (wasOn && !hasNewRule) rules.getRule(ORIGINAL_RAID_SPLIT_PERCENTAGE).set(50, null);
    }

    public static boolean useUnsetMegas(@Nullable MinecraftServer server) {
        return server != null && server.getWorldData().getGameRules().getBoolean(USE_UNSET_MEGAS);
    }

    public static boolean raidsGiveMegaStones(MinecraftServer server) { return server.getGameRules().getBoolean(RAIDS_GIVE_MEGA_STONES); }
}
