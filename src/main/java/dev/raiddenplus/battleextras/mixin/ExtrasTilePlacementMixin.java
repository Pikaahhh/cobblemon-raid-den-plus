package dev.raiddenplus.battleextras.mixin;

import dev.raiddenplus.battleextras.BattleExtrasLayout;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Pseudo
@Mixin(targets = "name.modid.client.CustomBattleTileRenderer", remap = false)
public class ExtrasTilePlacementMixin {
    @ModifyArg(method = "calculateTilePlacement", index = 0, require = 0, at = @At(value = "INVOKE", target = "Lname/modid/client/CustomBattleTileRenderer$TilePlacement;<init>(FIII)V"))
    private static float raid_den_plus$moveX(float x, int y, int width, int height) {
        if (!raid_den_plus$isLeftSide(x) && BattleExtrasLayout.hasBossBar()) return BattleExtrasLayout.getBossTileX(width);
        return x;
    }

    @ModifyArg(method = "calculateTilePlacement", index = 1, require = 0, at = @At(value = "INVOKE", target = "Lname/modid/client/CustomBattleTileRenderer$TilePlacement;<init>(FIII)V"))
    private static int raid_den_plus$moveY(float x, int y, int width, int height) {
        if (raid_den_plus$isLeftSide(x)) return BattleExtrasLayout.getOwnY(y);
        if (BattleExtrasLayout.hasBossBar()) return BattleExtrasLayout.getBossTileY(height);
        return y;
    }

    private static boolean raid_den_plus$isLeftSide(float x) {
        return x < 60 && Minecraft.getInstance().getWindow().getGuiScaledWidth() > 200;
    }
}
