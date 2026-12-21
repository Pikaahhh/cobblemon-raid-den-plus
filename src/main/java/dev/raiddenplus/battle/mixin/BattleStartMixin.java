package dev.raiddenplus.battle.mixin;

import com.cobblemon.mod.common.client.net.battle.BattleInitializeHandler;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.raiddenplus.battle.BattleTransition;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A battle's start opens its BattleGUI through the battle transition (BattleTransition.battleScreen: a raid's intro holds it). */
@Mixin(value = BattleInitializeHandler.class, remap = false)
public class BattleStartMixin {
    @WrapOperation(method = "handle(Lcom/cobblemon/mod/common/net/messages/client/battle/BattleInitializePacket;Lnet/minecraft/client/Minecraft;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;setScreen(Lnet/minecraft/client/gui/screens/Screen;)V", remap = true))
    private void raid_den_plus$transition(Minecraft minecraft, Screen screen, Operation<Void> original) {
        BattleTransition.battleScreen(minecraft, screen);
    }
}
