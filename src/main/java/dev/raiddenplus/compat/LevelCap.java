package dev.raiddenplus.compat;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.pokemon.Pokemon;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.config.RaidsConfig;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

public final class LevelCap {
    public static final boolean RCT_INSTALLED = FabricLoader.getInstance().isModLoaded("rctmod");
    private static boolean warned;

    public static int getLevelCap(ServerPlayer player) {
        if (!RCT_INSTALLED || !RaidsConfig.followRctLevelCap()) return 0;
        try {
            return RctLevelCap.getLevelCap(player);
        } catch (RuntimeException | LinkageError e) {
            if (!warned) RaidDenPlus.LOGGER.warn("Couldn't ask Radical Cobblemon Trainers for a level cap; raids go on without it", e);
            warned = true;
            return 0;
        }
    }

    public static boolean isAboveCap(int cap, int level) { return cap > 0 && level > cap; }

    public static boolean isAboveCap(@Nullable Pokemon pokemon) {
        if (!RCT_INSTALLED || pokemon == null) return false;
        ServerPlayer owner = pokemon.getOwnerPlayer();
        return owner != null && isAboveCap(getLevelCap(owner), pokemon.getLevel());
    }

    public static void sendCapMessage(ServerPlayer player, @Nullable Pokemon pokemon) {
        int cap = getLevelCap(player);
        SvRaidLobby.sendMessage(player, pokemon == null ? Component.translatable("raid_den_plus.level_cap.all", cap)
                : Component.translatable("raid_den_plus.level_cap.above", pokemon.getDisplayName(false), cap));
    }

    public static boolean keepsOut(ServerPlayer player) {
        boolean hasPokemonAboveCap = false;
        for (Pokemon pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) {
            if (pokemon == null || pokemon.isFainted()) continue;
            if (!isAboveCap(pokemon)) return false;
            hasPokemonAboveCap = true;
        }
        if (hasPokemonAboveCap) sendCapMessage(player, null);
        return hasPokemonAboveCap;
    }
}
