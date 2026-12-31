package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import dev.raiddenplus.compat.RaidMessages;
import dev.raiddenplus.compat.RaidTurns;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = PokemonBattle.class, remap = false)
public abstract class RaidLogShareMixin {
    @Unique
    private PokemonBattle raid_den_plus$self() { return (PokemonBattle) (Object) this; }

    @Inject(method = "broadcastChatMessage", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$leaveOut(Component component, CallbackInfo info) {
        if (RaidTurns.shouldHide(raid_den_plus$self(), component)) info.cancel();
    }

    @ModifyVariable(method = "broadcastChatMessage", at = @At("HEAD"), argsOnly = true)
    private Component raid_den_plus$fixWording(Component component) {
        return RaidMessages.fixWording(raid_den_plus$self(), component);
    }

    @Inject(method = "broadcastChatMessage", at = @At("TAIL"))
    private void raid_den_plus$shareLine(Component component, CallbackInfo info) {
        RaidMessages.forwardLine(raid_den_plus$self(), component);
    }
}
