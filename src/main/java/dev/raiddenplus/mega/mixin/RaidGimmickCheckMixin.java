package dev.raiddenplus.mega.mixin;

import com.github.yajatkaul.mega_showdown.gimmick.GimmickTurnCheck;
import dev.raiddenplus.compat.MaxChance;
import dev.raiddenplus.compat.RaidGimmicks;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Mega Showdown sets the gimmicks again every turn so they have to come off after that
@Mixin(value = GimmickTurnCheck.class, remap = false)
public class RaidGimmickCheckMixin {
    @Inject(method = "check", at = @At("TAIL"), remap = false)
    private static void raid_den_plus$raidGimmicks(ServerPlayer player, CallbackInfo info) {
        MaxChance.updateBand(player);
        RaidGimmicks.removeUsedKeyItems(player);
    }
}
