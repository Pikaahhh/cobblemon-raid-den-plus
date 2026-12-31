package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.necro.raid.dens.common.data.raid.RaidBoss;
import com.necro.raid.dens.common.data.raid.RaidSyncContext;
import com.necro.raid.dens.common.raids.RaidSession;
import com.necro.raid.dens.common.raids.adventure.BossNode;
import dev.raiddenplus.compat.SvRaidAccess;
import dev.raiddenplus.compat.SvRaidTypes;
import dev.raiddenplus.megafight.MegaRaids;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = BossNode.class, remap = false)
public abstract class RaidBossNodeMixin {
    @ModifyExpressionValue(method = "run", at = @At(value = "INVOKE", target = "Lcom/necro/raid/dens/common/raids/adventure/BossNode;delay()I"))
    private int raid_den_plus$skipDelay(int delay, @Local(argsOnly = true) RaidSession session) {
        if (SvRaidAccess.isInOurDen(session) || MegaRaids.isMegaRaid(session)) return 0;
        return delay;
    }

    @WrapOperation(method = "startRaid", at = @At(value = "INVOKE", target = "Lcom/necro/raid/dens/common/data/raid/RaidBoss;getBossEntity"))
    private PokemonEntity raid_den_plus$megaBoss(RaidBoss boss, ServerLevel level, RaidSyncContext sync, Operation<PokemonEntity> original,
            @Local(argsOnly = true) RaidSession session) {
        PokemonEntity megaBoss = MegaRaids.createBoss(session, boss, level);
        if (megaBoss != null) return megaBoss;
        return original.call(boss, level, sync);
    }

    @Inject(method = "startRaid", at = @At("HEAD"))
    private void raid_den_plus$typeOn(RaidSession session, MinecraftServer server, CallbackInfo info) {
        SvRaidTypes.setFromRaid(session.getRaid());
    }

    @Inject(method = "startRaid", at = @At("RETURN"))
    private void raid_den_plus$typeOff(CallbackInfo info) { SvRaidTypes.setTera(null); }
}
