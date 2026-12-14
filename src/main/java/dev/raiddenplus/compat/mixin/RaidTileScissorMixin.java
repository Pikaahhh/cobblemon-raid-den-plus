package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.client.gui.battle.BattleOverlay;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.raiddenplus.compat.SvRaidFxClient;
import net.minecraft.client.gui.GuiGraphics;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Cobblemon clips a battle tile's portrait to a box from the tile's own x and y, ignoring the pose. In our dens the player's tile is
 * moved (RaidBattleOwnTileMixin) and the allies' tiles are moved and scaled (SvRaidAlliesClient), so that box would miss the
 * portrait and clip it away. Here the box goes through the pose first.
 */
@Mixin(value = BattleOverlay.class, remap = false)
public abstract class RaidTileScissorMixin {
    @WrapOperation(method = "drawBattleTile", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;enableScissor(IIII)V", remap = true))
    private void raid_den_plus$posedScissor(GuiGraphics context, int x0, int y0, int x1, int y1, Operation<Void> original) {
        if (!SvRaidFxClient.inDen()) {
            original.call(context, x0, y0, x1, y1);
            return;
        }
        Matrix4f pose = context.pose().last().pose();
        Vector3f a = pose.transformPosition(x0, y0, 0, new Vector3f()), b = pose.transformPosition(x1, y1, 0, new Vector3f());
        original.call(context, Math.round(Math.min(a.x, b.x)), Math.round(Math.min(a.y, b.y)), Math.round(Math.max(a.x, b.x)), Math.round(Math.max(a.y, b.y)));
    }
}
