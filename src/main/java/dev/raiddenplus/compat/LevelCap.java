package dev.raiddenplus.compat;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.pokemon.Pokemon;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.config.RaidsConfig;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

/** Keeps to Radical Cobblemon Trainers' level cap in raids. */
public final class LevelCap {
    public static final boolean RCT = FabricLoader.getInstance().isModLoaded("rctmod");
    private static boolean warned;

    private LevelCap() {
    }

    public static int of(ServerPlayer player) {
        if (!RCT || !RaidsConfig.followRctLevelCap()) return 0;
        try {
            return RctLevelCap.of(player);
        } catch (RuntimeException | LinkageError e) {
            if (!warned) {
                RaidDenPlus.LOGGER.warn("Couldn't ask Radical Cobblemon Trainers for a level cap; raids go on without it", e);
            }
            warned = true;
            return 0;
        }
    }

    public static boolean above(int cap, int level) {
        return cap > 0 && level > cap;
    }

    public static boolean above(@Nullable Pokemon pokemon) {
        if (!RCT || pokemon == null) return false;
        ServerPlayer owner = pokemon.getOwnerPlayer();
        return owner != null && above(of(owner), pokemon.getLevel());
    }

    public static void tell(ServerPlayer player, @Nullable Pokemon pokemon) {
        int cap = of(player);
        SvRaidLobby.say(player, pokemon == null ? Component.translatable("raid_den_plus.level_cap.all", cap)
                : Component.translatable("raid_den_plus.level_cap.above", pokemon.getDisplayName(false), cap));
        RaidDenPlus.LOGGER.debug("{}: {} above their level cap of {}", player.getName().getString(),
                pokemon == null ? "every Pokémon" : pokemon.getSpecies().getName() + " Lv." + pokemon.getLevel(), cap);
    }

    public static boolean keepsOut(ServerPlayer player) {
        boolean above = false;
        for (Pokemon pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) {
            if (pokemon == null || pokemon.isFainted()) continue;
            if (!above(pokemon)) return false;
            above = true;
        }
        if (above) tell(player, null);
        return above;
    }
}
