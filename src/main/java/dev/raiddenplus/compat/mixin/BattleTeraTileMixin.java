package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.api.types.ElementalType;
import com.cobblemon.mod.common.client.gui.battle.subscreen.BattleMoveSelection;
import com.cobblemon.mod.common.util.math.SimpleMathExtensionsKt;
import dev.raiddenplus.compat.BattleTeraClient;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = BattleMoveSelection.MoveTile.class, remap = false)
public abstract class BattleTeraTileMixin {
    @Shadow @Final @Mutable private ElementalType elementalType;

    @Inject(method = "render", at = @At("HEAD"))
    private void raid_den_plus$teraType(CallbackInfo info) {
        BattleMoveSelection.MoveTile tile = (BattleMoveSelection.MoveTile) (Object) this;
        ElementalType type = BattleTeraClient.readTile(tile);
        if (type == null) return;
        elementalType = type;
        tile.setRgb(SimpleMathExtensionsKt.toRGB(type.getHue()));
    }
}
