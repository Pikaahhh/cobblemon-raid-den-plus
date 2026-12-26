package dev.raiddenplus.battleextras.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.raiddenplus.battleextras.BattleExtrasLayout;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Moves Battle Extras' battle speed button above the allies' tiles. */
@Pseudo
@Mixin(targets = "name.modid.client.BattleSpeedButton", remap = false)
public class ExtrasSpeedButtonMixin {
    @WrapOperation(method = "render", require = 0, at = @At(value = "FIELD", target = "Lname/modid/client/BattleSpeedButton;buttonY:I", opcode = Opcodes.PUTSTATIC, ordinal = 0))
    private static void raid_den_plus$y(int y, Operation<Void> original) {
        original.call(BattleExtrasLayout.own() ? BattleExtrasLayout.speedY(y) : y);
    }
}
