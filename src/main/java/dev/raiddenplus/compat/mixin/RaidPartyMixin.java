package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.api.storage.party.PlayerPartyStore;
import com.cobblemon.mod.common.battles.BattleStartResult;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.necro.raid.dens.common.data.raid.RaidBoss;
import com.necro.raid.dens.common.raids.RaidBuilder;
import dev.raiddenplus.compat.LevelCap;
import dev.raiddenplus.compat.SvRaidAccess;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Stream;

/** Has the raid party Raid Dens builds hold the Pokémon the raider picked. */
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
    private static void raid_den_plus$svOwnParty(ServerPlayer player, UUID lead, RaidBoss boss,
            CallbackInfoReturnable<PlayerPartyStore> info) {
        PlayerPartyStore own = SvRaidAccess.ownParty(player);
        if (own != null) info.setReturnValue(own);
    }

    @WrapOperation(method = "getRaidParty", at = @At(value = "INVOKE", target = "Ljava/util/stream/Stream;filter(Ljava/util/function/Predicate;)Ljava/util/stream/Stream;"))
    private static Stream<Pokemon> raid_den_plus$capped(Stream<Pokemon> party, Predicate<Pokemon> allowed,
            Operation<Stream<Pokemon>> original) {
        return original.call(party, allowed).filter(pokemon -> !LevelCap.above(pokemon));
    }

    @WrapOperation(method = "build", at = @At(value = "INVOKE", target = "Lcom/cobblemon/mod/common/api/storage/party/PlayerPartyStore;toBattleTeam(ZZLjava/util/UUID;)Ljava/util/List;"))
    private static List<BattlePokemon> raid_den_plus$svTeam(PlayerPartyStore party, boolean clone, boolean checkHealth, UUID lead,
            Operation<List<BattlePokemon>> original) {
        return SvRaidAccess.raidTeam(original.call(party, clone, checkHealth, lead));
    }
}
