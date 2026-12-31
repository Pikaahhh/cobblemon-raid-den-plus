package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.client.battle.SingleActionRequest;
import com.cobblemon.mod.common.client.gui.battle.BattleGUI;
import com.cobblemon.mod.common.client.render.RenderHelperKt;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.raiddenplus.compat.*;
import dev.raiddenplus.megafight.MegaDuelClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = BattleGUI.class, remap = false)
public abstract class BattleGuiMixin {
    @Unique
    private BattleGUI raid_den_plus$self() { return (BattleGUI) (Object) this; }

    @WrapOperation(method = {"render", "method_25394"}, at = @At(value = "INVOKE", target = "Lcom/cobblemon/mod/common/util/LocalizationUtilsKt;battleLang"))
    private MutableComponent raid_den_plus$noMoveAroundInRaid(String key, Object[] args, Operation<MutableComponent> original) {
        if ("ui.hide_label".equals(key) && (SvRaidDensClient.getDenType() != null || MegaDuelClient.isActive())) return Component.empty();
        return original.call(key, args);
    }

    @Inject(method = {"render", "method_25394"}, at = @At("TAIL"))
    private void raid_den_plus$raidWaitHint(GuiGraphics context, int mouseX, int mouseY, float delta, CallbackInfo info) {
        MutableComponent hint = RaidTurnsClient.getWaitHint();
        if (hint == null) return;
        BattleGUI gui = raid_den_plus$self();
        if (gui.getCurrentActionSelection() != null) return;
        float opacity = 0.75F * gui.getOpacity();
        if (opacity < 0.05F) return;
        Minecraft mc = Minecraft.getInstance();
        RenderHelperKt.drawScaledText(context, null, hint, mc.getWindow().getGuiScaledWidth() / 2,
                mc.getWindow().getGuiScaledHeight() / 5 + mc.font.lineHeight + 2, 1F, opacity, Integer.MAX_VALUE,
                0x00FFFFFF + ((int) (opacity * 255) << 24), true, false, null, null);
    }

    @ModifyVariable(method = "selectAction", at = @At("HEAD"), argsOnly = true)
    private SingleActionRequest raid_den_plus$useCurrentRequest(SingleActionRequest request) {
        return RaidTurnsClient.getCurrentRequest(request);
    }

    @Inject(method = {"render", "method_25394"}, at = @At("TAIL"))
    private void raid_den_plus$cheerMenu(GuiGraphics context, int mouseX, int mouseY, float delta, CallbackInfo info) {
        RaidMaxCheerClient.render(raid_den_plus$self(), context, mouseX, mouseY, delta);
    }

    @Inject(method = {"mouseClicked", "method_25402"}, at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$cheerClick(double mouseX, double mouseY, int button, CallbackInfoReturnable<Boolean> info) {
        if (button == 0 && RaidMaxCheerClient.click(raid_den_plus$self(), mouseX, mouseY)) info.setReturnValue(true);
    }
}
