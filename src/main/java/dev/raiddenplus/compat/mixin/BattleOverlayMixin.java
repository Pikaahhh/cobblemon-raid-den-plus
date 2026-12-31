package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.api.pokedex.PokedexEntryProgress;
import com.cobblemon.mod.common.client.battle.ActiveClientBattlePokemon;
import com.cobblemon.mod.common.client.gui.battle.BattleOverlay;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.raiddenplus.compat.*;
import dev.raiddenplus.megafight.MegaDuelClient;
import net.minecraft.client.gui.GuiGraphics;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = BattleOverlay.class, remap = false)
public abstract class BattleOverlayMixin {
    @Inject(method = "drawTile", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$hideRaidBossTile(GuiGraphics context, float tickDelta, ActiveClientBattlePokemon pokemon, boolean isLeft,
            int rank, PokedexEntryProgress dexState, boolean hasCommand, boolean isHovered, boolean isCompact, CallbackInfo info) {
        if (!isLeft && SvRaidHudClient.hidesBossTile()) {
            pokemon.animate(tickDelta);
            info.cancel();
        }
    }

    @WrapMethod(method = "drawTile")
    private void raid_den_plus$ownBottomLeft(GuiGraphics context, float partialTicks, ActiveClientBattlePokemon pokemon, boolean isLeft,
            int rank, PokedexEntryProgress dex, boolean hasCommand, boolean hovered, boolean compact, Operation<Void> original) {
        if (!isLeft || !SvRaidBattleLayout.isActive()) {
            original.call(context, partialTicks, pokemon, isLeft, rank, dex, hasCommand, hovered, compact);
            return;
        }
        context.pose().pushPose();
        context.pose().translate(0f, SvRaidBattleLayout.getOwnTileOffset(), 0f);
        try {
            original.call(context, partialTicks, pokemon, isLeft, rank, dex, hasCommand, hovered, compact);
        } finally {
            context.pose().popPose();
        }
    }

    @WrapOperation(method = "drawBattleTile", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;enableScissor(IIII)V", remap = true))
    private void raid_den_plus$posedScissor(GuiGraphics context, int x0, int y0, int x1, int y1, Operation<Void> original) {
        if (!SvRaidFxClient.isInDen() && !MegaDuelClient.isActive()) {
            original.call(context, x0, y0, x1, y1);
            return;
        }
        Matrix4f pose = context.pose().last().pose(); // The scissor doesn't move along with the tile
        Vector3f firstCorner = pose.transformPosition(x0, y0, 0, new Vector3f());
        Vector3f secondCorner = pose.transformPosition(x1, y1, 0, new Vector3f());
        original.call(context, Math.round(Math.min(firstCorner.x, secondCorner.x)), Math.round(Math.min(firstCorner.y, secondCorner.y)),
                Math.round(Math.max(firstCorner.x, secondCorner.x)), Math.round(Math.max(firstCorner.y, secondCorner.y)));
    }
}
