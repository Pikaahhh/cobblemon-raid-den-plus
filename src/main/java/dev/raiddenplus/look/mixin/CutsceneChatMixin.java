package dev.raiddenplus.look.mixin;

import dev.raiddenplus.look.CutsceneHud;
import net.minecraft.client.multiplayer.chat.ChatListener;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** System chat lines are held through a cutscene (CutsceneHud.holding) and shown a little after it, a few ticks apart. The action bar
 *  (overlay) and other players' chat are never held. */
@Mixin(ChatListener.class)
public abstract class CutsceneChatMixin {
    @Inject(method = "handleSystemMessage", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$holdLine(Component message, boolean overlay, CallbackInfo info) {
        if (overlay || !CutsceneHud.holding()) return;
        CutsceneHud.hold(message);
        info.cancel();
    }
}
