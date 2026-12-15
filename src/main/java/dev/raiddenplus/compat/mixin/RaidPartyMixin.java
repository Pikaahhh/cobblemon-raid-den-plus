package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.api.storage.party.PlayerPartyStore;
import com.cobblemon.mod.common.battles.BattleStartResult;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.necro.raid.dens.common.data.raid.RaidBoss;
import com.necro.raid.dens.common.raids.RaidBuilder;
import dev.raiddenplus.compat.SvRaidAccess;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.UUID;

/**
 * Raid Dens' battle builder (RaidBuilder.build) swaps a raider's party for a raid party of raid_party_size Pokémon (getRaidParty,
 * kept in its RaidStoreFactory) until they leave the raid. In our dens the party stays the player's own, as our win EXP, healing
 * and revivals work on the whole party. The battle team is picked from it: the lead first, then Pokémon able to battle that aren't
 * on Raid Dens' blacklists, up to raid_party_size (SvRaidAccess.raidTeam).
 */
@Mixin(value = RaidBuilder.class, remap = false)
public abstract class RaidPartyMixin {
    @Inject(method = "build", at = @At("HEAD"))
    private static void raid_den_plus$svBuilding(ServerPlayer player, PokemonEntity boss, UUID lead, RaidBoss raidBoss, RaidBoss active,
                                                 CallbackInfoReturnable<BattleStartResult> info) {
        SvRaidAccess.building(boss, raidBoss);
    }

    @Inject(method = "build", at = @At("RETURN"))
    private static void raid_den_plus$svBuilt(ServerPlayer player, PokemonEntity boss, UUID lead, RaidBoss raidBoss, RaidBoss active,
                                              CallbackInfoReturnable<BattleStartResult> info) {
        SvRaidAccess.building(null, null);
    }

    @Inject(method = "getRaidParty", at = @At("HEAD"), cancellable = true)
    private static void raid_den_plus$svOwnParty(ServerPlayer player, UUID lead, RaidBoss boss, CallbackInfoReturnable<PlayerPartyStore> info) {
        PlayerPartyStore own = SvRaidAccess.ownParty(player);
        if (own != null) info.setReturnValue(own);
    }

    @WrapOperation(method = "build", at = @At(value = "INVOKE",
            target = "Lcom/cobblemon/mod/common/api/storage/party/PlayerPartyStore;toBattleTeam(ZZLjava/util/UUID;)Ljava/util/List;"))
    private static List<BattlePokemon> raid_den_plus$svTeam(PlayerPartyStore party, boolean clone, boolean checkHealth, UUID lead,
                                                         Operation<List<BattlePokemon>> original) {
        return SvRaidAccess.raidTeam(original.call(party, clone, checkHealth, lead));
    }
}
