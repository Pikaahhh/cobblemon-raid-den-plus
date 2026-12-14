package dev.raiddenplus.compat.mixin;

import com.github.yajatkaul.mega_showdown.client.battle.hud.StatChangeRenderer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Mega Showdown's stat change box, used for the raid boss's stat stages so they look the same as its battle HUD. */
@Mixin(value = StatChangeRenderer.class, remap = false)
public interface StatBoxInvoker {
    /** Draws one box at x, y and returns its width less the one-pixel overlap with the next box. */
    @Invoker("renderBorderedText")
    static int raid_den_plus$renderBorderedText(GuiGraphics graphics, int x, int y, Component text) {
        throw new AssertionError();
    }
}
