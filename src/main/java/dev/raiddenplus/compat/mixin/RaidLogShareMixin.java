package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import dev.raiddenplus.compat.RaidTurns;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Copies each battle log line in a shared raid battle into the other raiders' logs (RaidTurns.forward). Only the text is sent. */
@Mixin(value = PokemonBattle.class, remap = false)
public abstract class RaidLogShareMixin {
    @Inject(method = "broadcastChatMessage", at = @At("TAIL"))
    private void raid_den_plus$shareLine(Component component, CallbackInfo info) {
        RaidTurns.forward((PokemonBattle) (Object) this, component);
    }
}
