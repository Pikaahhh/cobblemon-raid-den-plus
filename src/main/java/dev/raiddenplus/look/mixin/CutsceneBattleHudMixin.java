package dev.raiddenplus.look.mixin;

import com.cobblemon.mod.common.client.CobblemonClient;
import dev.raiddenplus.look.CutsceneHud;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps Cobblemon's battle HUD off the screen during cutscenes, which NeoForge draws even while the HUD is hidden. */
@Mixin(CobblemonClient.class)
public class CutsceneBattleHudMixin {
    @Inject(method = "beforeChatRender", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$hideBattleHud(GuiGraphics graphics, float partialTick, CallbackInfo info) {
        if (CutsceneHud.hidden()) info.cancel();
    }
}
