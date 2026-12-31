package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.api.moves.MoveTemplate;
import com.github.yajatkaul.mega_showdown.client.battle.hud.MovePreviewWidget;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.raiddenplus.compat.BattleTeraClient;
import dev.raiddenplus.compat.SvRaidBattleLayout;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.MutableComponent;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(value = MovePreviewWidget.class, remap = false)
public abstract class MovePreviewWidgetMixin {
    @Shadow @Final private MoveTemplate move;
    @Shadow private boolean isSTAB;
    @Unique private String raid_den_plus$attack;

    @Inject(method = "realignToScreen", at = @At("TAIL"))
    private void raid_den_plus$besideMoves(CallbackInfo info) {
        if (!SvRaidBattleLayout.isActive()) return;
        int[] previewPos = SvRaidBattleLayout.getPreviewPos();
        AbstractWidget widget = (AbstractWidget) (Object) this;
        widget.setX(previewPos[0]);
        widget.setY(previewPos[1]);
    }

    @Inject(method = "setSTAB", at = @At("TAIL"))
    private void raid_den_plus$tileType(CallbackInfo info) {
        raid_den_plus$attack = BattleTeraClient.getAttackType();
        if (BattleTeraClient.hasTeraStab()) isSTAB = true;
    }

    @WrapOperation(method = {"renderWidget", "method_48579"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/network/chat/Component;empty()Lnet/minecraft/network/chat/MutableComponent;", remap = true))
    private MutableComponent raid_den_plus$showTeraEffectiveness(Operation<MutableComponent> original) {
        return BattleTeraClient.createEffectivenessText(move, raid_den_plus$attack);
    }

    @WrapOperation(method = {"renderWidget", "method_48579"}, at = @At(value = "INVOKE", target = "Lcom/github/yajatkaul/mega_showdown/client/battle/hud/BattleHUD;getActiveOpponents()Ljava/util/List;"))
    private List<?> raid_den_plus$noFoes(Operation<List<?>> original) { return List.of(); }
}
