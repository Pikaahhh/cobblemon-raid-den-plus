package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.api.pokemon.stats.Stat;
import com.cobblemon.mod.common.pokemon.status.VolatileStatus;
import com.necro.raid.dens.common.showdown.events.ShowdownEvent;
import com.necro.raid.dens.common.showdown.events.ShowdownEvents;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Fixes the sides of the state sent to a battle that joins a raid under way (side conditions, the boss's stat changes and
 * confusion). Raid Dens subtracts one from the side twice there, so the boss's went to the raider and the raiders' to side
 * -1, an error that silenced the battle. Sides here are 1 for the raiders and 2 for the boss.
 */
@Mixin(targets = "com.necro.raid.dens.common.showdown.events.StartRaidShowdownEvent$Builder", remap = false)
public abstract class RaidStartSidesMixin {
    private static final int BOSS = 2;

    @Shadow
    @Final
    private List<ShowdownEvent> events;

    @Inject(method = "addSideConditions", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$side(int side, String sideCondition, CallbackInfo info) {
        events.add(new ShowdownEvents.SetSideConditionShowdownEvent(sideCondition, side));
        info.cancel();
    }

    @Inject(method = "addVolatile", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$bossVolatile(VolatileStatus status, CallbackInfo info) {
        events.add(new ShowdownEvents.SetStatusShowdownEvent(status, BOSS));
        info.cancel();
    }

    @Inject(method = "setBoost", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$bossBoost(Stat stat, int stages, CallbackInfo info) {
        events.add(new ShowdownEvents.SetBoostShowdownEvent(stat, stages, BOSS));
        info.cancel();
    }
}
