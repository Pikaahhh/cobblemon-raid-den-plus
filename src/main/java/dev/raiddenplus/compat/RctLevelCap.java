package dev.raiddenplus.compat;

import com.gitlab.srcmc.rctmod.api.RCTMod;
import net.minecraft.server.level.ServerPlayer;

/** Reads a player's level cap from Radical Cobblemon Trainers. Only loaded when that mod is installed. */
final class RctLevelCap {
    private RctLevelCap() {
    }

    static int of(ServerPlayer player) {
        return RCTMod.getInstance().getTrainerManager().getData(player).getLevelCap();
    }
}
