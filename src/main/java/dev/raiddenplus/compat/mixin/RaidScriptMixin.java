package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.necro.raid.dens.common.raids.RaidInstance;
import com.necro.raid.dens.common.showdown.events.AbstractEvent;
import dev.raiddenplus.compat.RaidScripts;
import dev.raiddenplus.megafight.MegaRaids;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hands a boss script's actions in our dens to our own raid rules first; the rest run as Raid Dens runs them. */
@Mixin(value = RaidInstance.class, remap = false)
public abstract class RaidScriptMixin {
    @Inject(method = "sendEvent", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$ourRules(AbstractEvent event, PokemonBattle battle, CallbackInfo info) {
        RaidInstance raid = (RaidInstance) (Object) this;
        if (MegaRaids.is(raid) && !MegaRaids.regular(raid) || RaidScripts.route((RaidInstance) (Object) this, event, battle)) info.cancel();
    }
}
