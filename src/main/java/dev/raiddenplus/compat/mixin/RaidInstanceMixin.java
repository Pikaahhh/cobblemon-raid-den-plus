package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.necro.raid.dens.common.raids.RaidInstance;
import com.necro.raid.dens.common.raids.RaidSession;
import com.necro.raid.dens.common.showdown.events.AbstractEvent;
import dev.raiddenplus.compat.*;
import dev.raiddenplus.megafight.MegaRaids;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = RaidInstance.class, remap = false)
public abstract class RaidInstanceMixin {
    @Unique
    private RaidInstance raid_den_plus$self() { return (RaidInstance) (Object) this; }

    @Unique
    private boolean raid_den_plus$realTime() {
        return MegaRaids.isMegaRaid(raid_den_plus$self()) && !MegaRaids.hasNormalBattles(raid_den_plus$self());
    }

    @ModifyExpressionValue(method = "addBattle", at = @At(value = "INVOKE", target = "Lcom/necro/raid/dens/common/data/raid/RaidBoss;getForceDynamax()Ljava/lang/Boolean;"))
    private Boolean raid_den_plus$noForcedDynamax(Boolean force) {
        return SvRaidAccess.isInOurDen(raid_den_plus$self()) ? Boolean.FALSE : force;
    }

    @ModifyExpressionValue(method = "addBattle", at = @At(value = "INVOKE", target = "Lcom/necro/raid/dens/common/data/raid/RaidBoss;getFeature()Ljava/lang/String;"))
    private String raid_den_plus$denFeature(String feature) {
        if (SvRaidAccess.isInOurDen(raid_den_plus$self())) return SvRaidDens.getFeature(feature);
        return feature;
    }

    @Inject(method = "addBattle", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$noBattle(CallbackInfo info) { if (raid_den_plus$realTime()) info.cancel(); }

    @Inject(method = "initTimer", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$noTimer(CallbackInfo info) {
        if (MegaRaids.isMegaRaid(raid_den_plus$self())) info.cancel();
    }

    @Inject(method = "addBattle", at = @At("TAIL"))
    private void raid_den_plus$onBattleAdded(ServerPlayer player, PokemonBattle battle, CallbackInfo info) {
        RaidInstance raid = raid_den_plus$self();
        if (MaxRaids.isMax(raid)) {
            MaxRaids.onBattleAdded(raid, battle);
            return;
        }
        SvRaidTimer.startTimer(raid);
        SvRaidTera.terastallizeBoss(raid, battle);
    }

    @Inject(method = "stopInstance", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$holdStop(boolean success, CallbackInfo info) {
        if (SvRaidTimer.holdStop(raid_den_plus$self(), success) || MegaRaids.shouldHoldStop(raid_den_plus$self(), success)) info.cancel();
    }

    @Inject(method = "addToBossEvent", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$hideBossBars(CallbackInfo info) {
        if (SvRaidHud.shouldHideBossBars(raid_den_plus$self())) info.cancel();
    }

    @WrapOperation(method = "cheer", at = @At(value = "INVOKE", target = "Lcom/cobblemon/mod/common/entity/pokemon/PokemonEntity;playSound(Lnet/minecraft/sounds/SoundEvent;FF)V", remap = true))
    private void raid_den_plus$noHerb(PokemonEntity entity, SoundEvent sound, float volume, float pitch, Operation<Void> original) {
        if (!SvRaidCheer.isCheering()) original.call(entity, sound, volume, pitch);
    }

    @ModifyVariable(method = "syncHealth", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private float raid_den_plus$changeDamage(float damage, @Local(argsOnly = true) PokemonBattle battle) {
        RaidInstance raid = raid_den_plus$self();
        return SvRaidShield.absorbDamage(raid, SvRaidHelpers.scaleDamage(raid, battle, damage));
    }

    @Inject(method = {"syncHealth", "healBoss", "addBattle"}, at = @At("TAIL"))
    private void raid_den_plus$shareBossHp(CallbackInfo info) { RaidScripts.shareBossHp(raid_den_plus$self()); }

    @WrapOperation(method = "syncHealth", at = @At(value = "INVOKE", target = "Lcom/necro/raid/dens/common/raids/RaidSession$DamageRecord;addDamage(F)V"))
    private void raid_den_plus$noCredit(RaidSession.DamageRecord record, float damage, Operation<Void> original,
            @Local(argsOnly = true) PokemonBattle battle) {
        if (!SvRaidHelpers.isHelperBattle(battle)) original.call(record, damage);
    }

    @Inject(method = "sendEvent", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$ourRules(AbstractEvent event, PokemonBattle battle, CallbackInfo info) {
        if (raid_den_plus$realTime() || RaidScripts.handleEvent(raid_den_plus$self(), event, battle)) info.cancel();
    }
}
