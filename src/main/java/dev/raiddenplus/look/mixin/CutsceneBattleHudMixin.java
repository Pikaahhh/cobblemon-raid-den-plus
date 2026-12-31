package dev.raiddenplus.look.mixin;

import com.cobblemon.mod.common.client.CobblemonClient;
import dev.raiddenplus.look.CutsceneHud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// On NeoForge Cobblemon's battle HUD still gets drawn while the HUD is hidden
@Mixin(CobblemonClient.class)
public class CutsceneBattleHudMixin {
    @Inject(method = "beforeChatRender", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$hideBattleHud(CallbackInfo info) { if (CutsceneHud.isHidden()) info.cancel(); }
}
