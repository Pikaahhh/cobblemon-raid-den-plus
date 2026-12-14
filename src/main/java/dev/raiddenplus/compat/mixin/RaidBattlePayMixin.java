package dev.raiddenplus.compat.mixin;

import dev.raiddenplus.compat.SvRaidWin;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/** Stops CobbleDollars paying out for a won battle in our raid dens: raids pay no money. Does nothing without CobbleDollars. */
@Pseudo
@Mixin(targets = "fr.harmex.cobbledollars.common.utils.MiscUtilsKt", remap = false)
public abstract class RaidBattlePayMixin {
    // calculateAndAwardCobbleDollars takes the intermediary ServerPlayer in the shipped jar; it is the only method of that name, so
    // it is matched by name alone
    @Inject(method = "calculateAndAwardCobbleDollars", at = @At("HEAD"), cancellable = true,
            remap = false, require = 0)
    private static void raid_den_plus$raidPay(ServerPlayer player, List<Integer> levels, CallbackInfo info) {
        if (SvRaidWin.raiding(player)) info.cancel();
    }
}
