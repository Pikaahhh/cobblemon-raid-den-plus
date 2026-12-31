package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.api.pokemon.stats.Stat;
import com.cobblemon.mod.common.pokemon.status.VolatileStatus;
import com.necro.raid.dens.common.showdown.events.ShowdownEvent;
import com.necro.raid.dens.common.showdown.events.ShowdownEvents;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

// Raid Dens gets the sides mixed up when a battle joins a raid that's already going
@Mixin(targets = "com.necro.raid.dens.common.showdown.events.StartRaidShowdownEvent$Builder", remap = false)
public abstract class RaidStartSidesMixin {
    private static final int BOSS_SIDE = 2;
    @Shadow @Final private List<ShowdownEvent> events;

    @Inject(method = "addSideConditions", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$addSideCondition(int side, String sideCondition, CallbackInfo info) {
        events.add(new ShowdownEvents.SetSideConditionShowdownEvent(sideCondition, side));
        info.cancel();
    }

    @Inject(method = "addVolatile", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$bossVolatile(VolatileStatus status, CallbackInfo info) {
        events.add(new ShowdownEvents.SetStatusShowdownEvent(status, BOSS_SIDE));
        info.cancel();
    }

    @Inject(method = "setBoost", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$bossBoost(Stat stat, int stages, CallbackInfo info) {
        events.add(new ShowdownEvents.SetBoostShowdownEvent(stat, stages, BOSS_SIDE));
        info.cancel();
    }
}
