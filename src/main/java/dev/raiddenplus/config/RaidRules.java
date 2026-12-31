package dev.raiddenplus.config;

import com.mojang.serialization.DynamicLike;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.StandardDens;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.GameRules;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import org.jetbrains.annotations.Nullable;

public final class RaidRules {
    private static GameRules.Key<GameRules.BooleanValue> sixStar;
    private static GameRules.Key<GameRules.BooleanValue> sevenStar;
    private static GameRules.Key<GameRules.IntegerValue> originalSplit;
    private static GameRules.Key<GameRules.BooleanValue> unsetMegas;
    private static GameRules.Key<GameRules.BooleanValue> megaStones;

    private RaidRules() {}

    public static void register() {
        // Otherwise two mods could add rules at the same time
        RaidDenPlus.modBus.addListener(FMLCommonSetupEvent.class, event -> event.enqueueWork(() -> {
            sixStar = registerRule("sixStarRaids", GameRules.BooleanValue.create(true));
            sevenStar = registerRule("sevenStarRaids", GameRules.BooleanValue.create(false));
            originalSplit = registerRule("originalRaidSplitPercentage",
                    GameRules.IntegerValue.create(0, 0, 100, (server, rule) -> StandardDens.onRuleChanged(server)));
            unsetMegas = registerRule("useUnsetMegas", GameRules.BooleanValue.create(false));
            megaStones = registerRule("raidsGiveMegaStones", GameRules.BooleanValue.create(true));
        }));
    }

    private static <T extends GameRules.Value<T>> GameRules.Key<T> registerRule(String name, GameRules.Type<T> type) {
        return GameRules.register(name, GameRules.Category.SPAWNING, type);
    }

    public static boolean sixStarRaids(@Nullable MinecraftServer server) {
        return server != null && server.getGameRules().getBoolean(sixStar);
    }

    public static boolean sevenStarRaids(@Nullable MinecraftServer server) {
        return server != null && server.getGameRules().getBoolean(sevenStar);
    }

    public static int originalRaidSplitPercentage(@Nullable MinecraftServer server) {
        // Also gets asked while the server is starting and there's no world yet then
        return server == null ? 0 : server.getWorldData().getGameRules().getInt(originalSplit);
    }

    // This one replaced preserveStandardRaids, which made half the dens original
    public static void readOldSplitRule(GameRules rules, DynamicLike<?> saved) {
        boolean wasOn = saved.get("preserveStandardRaids").asString("").equals("true");
        boolean hasNewRule = saved.get("originalRaidSplitPercentage").result().isPresent();
        if (wasOn && !hasNewRule) rules.getRule(originalSplit).set(50, null);
    }

    public static boolean useUnsetMegas(@Nullable MinecraftServer server) {
        return server != null && server.getWorldData().getGameRules().getBoolean(unsetMegas);
    }

    public static boolean raidsGiveMegaStones(MinecraftServer server) { return server.getGameRules().getBoolean(megaStones); }
}
