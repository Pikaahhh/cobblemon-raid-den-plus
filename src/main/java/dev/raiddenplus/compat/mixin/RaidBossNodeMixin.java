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

/** Changes when and how Raid Dens brings a raid's boss out. */
@Mixin(value = BossNode.class, remap = false)
public abstract class RaidBossNodeMixin {
    @ModifyExpressionValue(method = "run", at = @At(value = "INVOKE", target = "Lcom/necro/raid/dens/common/raids/adventure/BossNode;delay()I"))
    private int raid_den_plus$svNoWait(int delay, @Local(argsOnly = true) RaidSession session) {
        return SvRaidAccess.ours(session) || MegaRaids.is(session) ? 0 : delay;
    }

    @WrapOperation(method = "startRaid", at = @At(value = "INVOKE", target = "Lcom/necro/raid/dens/common/data/raid/RaidBoss;getBossEntity"))
    private PokemonEntity raid_den_plus$megaBoss(RaidBoss boss, ServerLevel level, RaidSyncContext sync, Operation<PokemonEntity> original,
            @Local(argsOnly = true) RaidSession session) {
        PokemonEntity ours = MegaRaids.boss(session, boss, level);
        return ours != null ? ours : original.call(boss, level, sync);
    }

    @Inject(method = "startRaid", at = @At("HEAD"))
    private void raid_den_plus$typeOn(RaidSession session, MinecraftServer server, CallbackInfo info) {
        SvRaidTypes.forRaid(session.getRaid());
    }

    @Inject(method = "startRaid", at = @At("RETURN"))
    private void raid_den_plus$typeOff(RaidSession session, MinecraftServer server, CallbackInfo info) {
        SvRaidTypes.set(null);
    }
}
