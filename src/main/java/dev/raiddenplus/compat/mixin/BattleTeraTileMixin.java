package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.api.types.ElementalType;
import com.cobblemon.mod.common.client.gui.battle.subscreen.BattleMoveSelection;
import com.cobblemon.mod.common.util.math.SimpleMathExtensionsKt;
import dev.raiddenplus.compat.BattleTeraClient;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Gives a move tile whose move takes its user's Tera type (Tera Blast, Revelation Dance) that type's colour and icon, and tells the
 * move info panel above it (BattleTeraClient.tile). Runs before the tile draws, because Mega Showdown queues its panel at the end
 * of the same method. Only MoveTile is touched, not BattleMoveSelection, whose mousePrimaryClicked Mega Showdown overwrites.
 */
@Mixin(value = BattleMoveSelection.MoveTile.class, remap = false)
public abstract class BattleTeraTileMixin {
    @Shadow
    @Final
    @Mutable
    private ElementalType elementalType;

    @Inject(method = "render", at = @At("HEAD"))
    private void raid_den_plus$teraType(GuiGraphics context, int mouseX, int mouseY, float delta, CallbackInfo info) {
        BattleMoveSelection.MoveTile tile = (BattleMoveSelection.MoveTile) (Object) this;
        ElementalType type = BattleTeraClient.tile(tile);
        if (type == null) return;
        elementalType = type;
        tile.setRgb(SimpleMathExtensionsKt.toRGB(type.getHue()));
    }
}
