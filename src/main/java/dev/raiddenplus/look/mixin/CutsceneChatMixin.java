package dev.raiddenplus.look.mixin;

import dev.raiddenplus.look.CutsceneHud;
import net.minecraft.client.multiplayer.chat.ChatListener;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Holds system chat lines back until a cutscene is over. */
@Mixin(ChatListener.class)
public abstract class CutsceneChatMixin {
    @Inject(method = "handleSystemMessage", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$holdLine(Component message, boolean overlay, CallbackInfo info) {
        if (overlay || !CutsceneHud.holding()) return;
        CutsceneHud.hold(message);
        info.cancel();
    }
}
