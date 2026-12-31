package dev.raiddenplus.compat.mixin;

import dev.raiddenplus.compat.SvRaidWin;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

// Raids don't give any CobbleDollars
@Pseudo
@Mixin(targets = "fr.harmex.cobbledollars.common.utils.MiscUtilsKt", remap = false)
public abstract class RaidBattlePayMixin {
    @Inject(method = "calculateAndAwardCobbleDollars", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void raid_den_plus$raidPay(ServerPlayer player, List<Integer> levels, CallbackInfo info) {
        if (SvRaidWin.isRaiding(player)) info.cancel();
    }
}
