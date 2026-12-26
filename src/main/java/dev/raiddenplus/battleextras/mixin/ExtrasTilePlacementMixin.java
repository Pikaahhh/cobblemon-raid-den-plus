package dev.raiddenplus.battleextras.mixin;

import dev.raiddenplus.battleextras.BattleExtrasLayout;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Tells Battle Extras where our raid's battle tiles are. */
@Pseudo
@Mixin(targets = "name.modid.client.CustomBattleTileRenderer", remap = false)
public class ExtrasTilePlacementMixin {
    @ModifyArg(method = "calculateTilePlacement", index = 0, require = 0, at = @At(value = "INVOKE", target = "Lname/modid/client/CustomBattleTileRenderer$TilePlacement;<init>(FIII)V"))
    private static float raid_den_plus$x(float x, int y, int width, int height) {
        return !raid_den_plus$left(x) && BattleExtrasLayout.boss() ? BattleExtrasLayout.bossTileX(width) : x;
    }

    @ModifyArg(method = "calculateTilePlacement", index = 1, require = 0, at = @At(value = "INVOKE", target = "Lname/modid/client/CustomBattleTileRenderer$TilePlacement;<init>(FIII)V"))
    private static int raid_den_plus$y(float x, int y, int width, int height) {
        if (raid_den_plus$left(x)) return BattleExtrasLayout.own() ? BattleExtrasLayout.ownY(y) : y;
        return BattleExtrasLayout.boss() ? BattleExtrasLayout.bossTileY(height) : y;
    }

    private static boolean raid_den_plus$left(float x) {
        return x < 60 && Minecraft.getInstance().getWindow().getGuiScaledWidth() > 200;
    }
}
