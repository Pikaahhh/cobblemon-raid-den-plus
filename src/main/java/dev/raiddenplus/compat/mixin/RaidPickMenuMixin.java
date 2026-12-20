package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.client.battle.SingleActionRequest;
import com.cobblemon.mod.common.client.gui.battle.BattleGUI;
import dev.raiddenplus.compat.RaidTurnsClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Makes a pick in a raid answer the battle's current request. When a request is sent again the client replaces it but
 * leaves the open menu on the old one, so the pick would be lost and the menu would start over.
 */
@Mixin(value = BattleGUI.class, remap = false)
public abstract class RaidPickMenuMixin {
    @ModifyVariable(method = "selectAction", at = @At("HEAD"), argsOnly = true)
    private SingleActionRequest raid_den_plus$current(SingleActionRequest request) {
        return RaidTurnsClient.current(request);
    }
}
