package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.client.gui.battle.BattleGUI;
import com.cobblemon.mod.common.client.render.RenderHelperKt;
import dev.raiddenplus.compat.RaidTurnsClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.MutableComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Shows what a raider's locked menu in a shared raid battle is waiting for (compat.RaidTurnsClient.waitHint: the others' picks),
 *  one line under Cobblemon's "Press ` to move around." hint, in its place, size and opacity. */
@Mixin(value = BattleGUI.class, remap = false)
public abstract class RaidWaitHintMixin {
    // BattleGUI.render is Screen's, "method_25394" in the shipped jar, so both names are listed
    @Inject(method = {"render", "method_25394"}, at = @At("TAIL"))
    private void raid_den_plus$raidWaitHint(GuiGraphics context, int mouseX, int mouseY, float delta, CallbackInfo info) {
        MutableComponent hint = RaidTurnsClient.waitHint();
        if (hint == null) return;
        BattleGUI gui = (BattleGUI) (Object) this;
        if (gui.getCurrentActionSelection() != null) return;
        float opacity = 0.75F * gui.getOpacity();
        if (opacity < 0.05F) return;
        Minecraft mc = Minecraft.getInstance();
        RenderHelperKt.drawScaledText(context, null, hint, mc.getWindow().getGuiScaledWidth() / 2,
                mc.getWindow().getGuiScaledHeight() / 5 + mc.font.lineHeight + 2, 1F, opacity, Integer.MAX_VALUE,
                0x00FFFFFF + ((int) (opacity * 255) << 24), true, false, null, null);
    }
}
