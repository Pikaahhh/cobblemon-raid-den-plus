package dev.raiddenplus.compat;

import com.gitlab.srcmc.rctmod.api.RCTMod;
import net.minecraft.server.level.ServerPlayer;

// Can only be loaded with Radical Cobblemon Trainers installed
final class RctLevelCap {
    static int getLevelCap(ServerPlayer player) {
        return RCTMod.getInstance().getTrainerManager().getData(player).getLevelCap();
    }
}
