package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.util.PlayerExtensionsKt;
import com.necro.raid.dens.common.network.packets.RaidChallengePacket;
import dev.raiddenplus.compat.LevelCap;
import dev.raiddenplus.compat.SvRaidIntro;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = RaidChallengePacket.class, remap = false)
public abstract class RaidChallengeCapMixin {
    @Inject(method = "handle", at = @At(value = "INVOKE", target = "Lcom/necro/raid/dens/common/util/RaidUtils;isPokemonBlacklisted(Lcom/cobblemon/mod/common/pokemon/Pokemon;)Z"), cancellable = true)
    private void raid_den_plus$stopAboveLevelCap(ServerPlayer player, CallbackInfo info) {
        if (SvRaidIntro.isChallenging()) return;
        Pokemon lead = PlayerExtensionsKt.party(player).get(((RaidChallengePacket) (Object) this).selectedPokemonId());
        if (!LevelCap.isAboveCap(lead)) return;
        LevelCap.sendCapMessage(player, lead);
        info.cancel();
    }
}
