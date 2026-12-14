package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.client.gui.battle.BattleGUI;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.raiddenplus.compat.SvRaidDensClient;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Blanks Cobblemon's "Press ` to move around." line at the top of the battle screen in our raid dens, where the camera is held
 * anyway and the games show no such line.
 * <p>
 * BattleGUI.render is Screen's, "method_25394" in the shipped jar, so both names are listed. battleLang is matched by owner and
 * name because its return type is a Minecraft class.
 */
@Mixin(value = BattleGUI.class, remap = false)
public class RaidBattleLabelMixin {
    @WrapOperation(method = {"render", "method_25394"}, at = @At(value = "INVOKE",
            target = "Lcom/cobblemon/mod/common/util/LocalizationUtilsKt;battleLang"))
    private MutableComponent raid_den_plus$noMoveAroundInRaid(String key, Object[] args, Operation<MutableComponent> original) {
        if ("ui.hide_label".equals(key) && SvRaidDensClient.type() != null) return Component.empty();
        return original.call(key, args);
    }
}
