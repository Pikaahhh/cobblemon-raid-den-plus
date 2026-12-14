package dev.raiddenplus.battle.mixin;

import com.cobblemon.mod.common.client.battle.ClientBattle;
import com.cobblemon.mod.common.client.gui.battle.BattleGUI;
import dev.raiddenplus.battle.RaidMusic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** No action choice on the battle screen while a theme hasn't reached its battle start yet (RaidMusic.holding, the raid intro's beat).
 *  The choice comes up once it has. render is Screen's method and is remapped; getMustChoose is Cobblemon's own, so it isn't. */
@Mixin(BattleGUI.class)
public class BattleHoldMixin {
    @Redirect(method = "render", at = @At(value = "INVOKE", target = "Lcom/cobblemon/mod/common/client/battle/ClientBattle;getMustChoose()Z", remap = false))
    private boolean raid_den_plus$hold(ClientBattle battle) {
        return RaidMusic.choice(battle.getMustChoose());
    }
}
