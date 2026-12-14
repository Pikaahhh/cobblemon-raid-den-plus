package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import dev.raiddenplus.compat.SvRaidNoItems;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** No bag items in raid battles: every way a player uses a bag item in battle (Cobblemon's PokemonSelectingItem,
 *  PokemonAndMoveSelectingItem, BagItemLike, revives, Raid Dens' cheer items) asks canFitForcedAction before the item is used up,
 *  and a player's side in the raid dimension is told no (compat.SvRaidNoItems.battleBlocked; our raid menu's Cheer still goes
 *  through). */
@Mixin(value = BattleActor.class, remap = false)
public abstract class RaidNoBagItemsMixin {
    @Inject(method = "canFitForcedAction", at = @At("RETURN"), cancellable = true)
    private void raid_den_plus$raidNoItems(CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValue() && SvRaidNoItems.battleBlocked((BattleActor) (Object) this)) cir.setReturnValue(false);
    }
}
