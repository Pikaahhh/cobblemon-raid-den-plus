package dev.raiddenplus.mega.mixin;

import com.github.yajatkaul.mega_showdown.client.battle.hud.BattleHUD;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.raiddenplus.compat.SvRaidBattleLayout;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

/** Hides Mega Showdown's team preview in our raids. */
@Mixin(value = BattleHUD.class, remap = false)
public abstract class TeamPreviewMixin {
    @ModifyExpressionValue(method = "hudCallback", at = @At(value = "FIELD", opcode = Opcodes.GETSTATIC, ordinal = 1, target = "Lcom/github/yajatkaul/mega_showdown/client/battle/hud/BattleHUD;teamPreviews:Ljava/util/List;"))
    private static List<?> raid_den_plus$noneInRaids(List<?> previews) {
        return SvRaidBattleLayout.active() ? List.of() : previews;
    }
}
