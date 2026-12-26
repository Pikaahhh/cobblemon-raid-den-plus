package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import dev.raiddenplus.compat.RaidTurns;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Gives battle log lines Raid Dens has no text for a readable one, leaves out those that don't belong, and copies each line of a shared
 * raid battle into the other raiders' logs. */
@Mixin(value = PokemonBattle.class, remap = false)
public abstract class RaidLogShareMixin {
    @Inject(method = "broadcastChatMessage", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$leaveOut(Component component, CallbackInfo info) {
        if (RaidTurns.leftOut((PokemonBattle) (Object) this, component)) info.cancel();
    }

    @ModifyVariable(method = "broadcastChatMessage", at = @At("HEAD"), argsOnly = true)
    private Component raid_den_plus$worded(Component component) {
        return RaidTurns.worded((PokemonBattle) (Object) this, component);
    }

    @Inject(method = "broadcastChatMessage", at = @At("TAIL"))
    private void raid_den_plus$shareLine(Component component, CallbackInfo info) {
        RaidTurns.forward((PokemonBattle) (Object) this, component);
    }
}
