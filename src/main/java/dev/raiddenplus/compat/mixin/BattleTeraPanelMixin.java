package dev.raiddenplus.compat.mixin;

import com.github.yajatkaul.mega_showdown.client.battle.hud.MovePreviewWidget;
import com.cobblemon.mod.common.api.moves.MoveTemplate;
import com.cobblemon.mod.common.api.types.ElementalType;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.raiddenplus.compat.BattleTeraClient;
import net.minecraft.network.chat.MutableComponent;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Makes Mega Showdown's move info panel show a move's effectiveness against a Terastallized foe's Tera type (BattleTeraClient).
 * The panel's renderWidget starts from Component.empty and appends an "x" multiplier for each of BattleHUD.getActiveOpponents;
 * here it starts from our line instead and gets no foes to add. setSTAB runs for the tile under the mouse as it draws, which is
 * where the panel learns the tile's type.
 * <p>
 * renderWidget is "method_48579" in the shipped jar, so both names are listed. Component.empty is a Minecraft method inside a
 * remap = false mixin, so its @At sets remap = true.
 */
@Mixin(value = MovePreviewWidget.class, remap = false)
public abstract class BattleTeraPanelMixin {
    @Shadow
    @Final
    private MoveTemplate move;
    @Shadow
    private boolean isSTAB;
    @Unique
    private String raid_den_plus$attack;

    @Inject(method = "setSTAB", at = @At("TAIL"))
    private void raid_den_plus$tileType(Pokemon pokemon, ElementalType type, CallbackInfo info) {
        raid_den_plus$attack = BattleTeraClient.attack();
        if (BattleTeraClient.teraStab()) isSTAB = true;
    }

    @WrapOperation(method = {"renderWidget", "method_48579"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/chat/Component;empty()Lnet/minecraft/network/chat/MutableComponent;", remap = true))
    private MutableComponent raid_den_plus$effectiveness(Operation<MutableComponent> original) {
        return BattleTeraClient.line(move, raid_den_plus$attack);
    }

    @WrapOperation(method = {"renderWidget", "method_48579"}, at = @At(value = "INVOKE",
            target = "Lcom/github/yajatkaul/mega_showdown/client/battle/hud/BattleHUD;getActiveOpponents()Ljava/util/List;"))
    private List<?> raid_den_plus$noFoes(Operation<List<?>> original) {
        return List.of();
    }
}
