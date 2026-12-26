package dev.raiddenplus.battleextras.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.raiddenplus.battleextras.BattleExtrasLayout;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Moves Battle Extras' battle log beside our raid menus. */
@Pseudo
@Mixin(targets = "name.modid.client.battlelog.EnhancedBattleLogWidget", remap = false)
public class ExtrasBattleLogMixin {
    @Unique
    private static int raid_den_plus$width, raid_den_plus$height;

    @WrapOperation(method = "render", require = 0, at = @At(value = "INVOKE", target = "Lname/modid/client/BattleExtrasConfig;getBattleLogWidth()I"))
    private static int raid_den_plus$width(Operation<Integer> original) {
        return raid_den_plus$width = original.call();
    }

    @WrapOperation(method = "render", require = 0, at = @At(value = "INVOKE", target = "Lname/modid/client/BattleExtrasConfig;getBattleLogHeight()I"))
    private static int raid_den_plus$height(Operation<Integer> original) {
        return raid_den_plus$height = original.call();
    }

    @WrapOperation(method = "render", require = 0, at = @At(value = "INVOKE", target = "Lname/modid/client/BattleExtrasConfig;getBattleLogX()I"))
    private static int raid_den_plus$x(Operation<Integer> original) {
        return BattleExtrasLayout.logX(original.call(), raid_den_plus$width);
    }

    @WrapOperation(method = "render", require = 0, at = @At(value = "INVOKE", target = "Lname/modid/client/BattleExtrasConfig;getBattleLogY()I"))
    private static int raid_den_plus$y(Operation<Integer> original) {
        return BattleExtrasLayout.logY(original.call(), raid_den_plus$width, raid_den_plus$height);
    }
}
