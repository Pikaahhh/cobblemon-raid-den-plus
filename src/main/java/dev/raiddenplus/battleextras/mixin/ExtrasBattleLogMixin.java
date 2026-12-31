package dev.raiddenplus.battleextras.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.raiddenplus.battleextras.BattleExtrasLayout;
import dev.raiddenplus.compat.RaidZaLogClient;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.*;

@Pseudo
@Mixin(targets = "name.modid.client.battlelog.EnhancedBattleLogWidget", remap = false)
public class ExtrasBattleLogMixin {
    @Unique private static int raid_den_plus$width;
    @Unique private static int raid_den_plus$height;

    @Inject(method = "render", require = 0, at = @At("HEAD"), cancellable = true)
    private static void raid_den_plus$hideLog(CallbackInfo info) {
        if (RaidZaLogClient.isActive()) info.cancel();
    }

    @Inject(method = {"onScroll", "onScrollScreen", "isMouseOverWidget"}, require = 0, at = @At("HEAD"), cancellable = true)
    private static void raid_den_plus$ignoreMouse(CallbackInfoReturnable<Boolean> info) {
        if (RaidZaLogClient.isActive()) info.setReturnValue(false);
    }

    @WrapOperation(method = "render", require = 0, at = @At(value = "INVOKE", target = "Lname/modid/client/BattleExtrasConfig;getBattleLogWidth()I"))
    private static int raid_den_plus$rememberWidth(Operation<Integer> original) {
        return raid_den_plus$width = original.call();
    }

    @WrapOperation(method = "render", require = 0, at = @At(value = "INVOKE", target = "Lname/modid/client/BattleExtrasConfig;getBattleLogHeight()I"))
    private static int raid_den_plus$rememberHeight(Operation<Integer> original) {
        return raid_den_plus$height = original.call();
    }

    @WrapOperation(method = "render", require = 0, at = @At(value = "INVOKE", target = "Lname/modid/client/BattleExtrasConfig;getBattleLogX()I"))
    private static int raid_den_plus$moveX(Operation<Integer> original) {
        return BattleExtrasLayout.getLogX(original.call(), raid_den_plus$width);
    }

    @WrapOperation(method = "render", require = 0, at = @At(value = "INVOKE", target = "Lname/modid/client/BattleExtrasConfig;getBattleLogY()I"))
    private static int raid_den_plus$moveY(Operation<Integer> original) {
        return BattleExtrasLayout.getLogY(original.call(), raid_den_plus$width, raid_den_plus$height);
    }
}
