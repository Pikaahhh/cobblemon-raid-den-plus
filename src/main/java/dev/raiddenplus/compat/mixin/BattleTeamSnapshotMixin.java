package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.net.messages.client.battle.BattleUpdateTeamPokemonPacket;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.util.DistributionUtilsKt;
import dev.raiddenplus.RaidDenPlus;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.network.connection.ConnectionType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Encodes a battle's team update on the server thread as it is created. The packet holds the live Pokémon and is normally
 * written on the network thread. If Mega Showdown changes the same Pokémon's NBT at that moment (a Mega fainting or a
 * battle ending), the write fails with a ConcurrentModificationException and disconnects the player.
 */
@Mixin(value = BattleUpdateTeamPokemonPacket.class, remap = false)
public abstract class BattleTeamSnapshotMixin {
    @Unique
    private byte[] raid_den_plus$written;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void raid_den_plus$write(Pokemon pokemon, CallbackInfo info) {
        MinecraftServer server = DistributionUtilsKt.server();
        // in singleplayer the client also creates one when it reads the packet
        if (server == null || !server.isSameThread()) return;
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), server.registryAccess(), ConnectionType.NEOFORGE);
        try {
            // the packet's own encoder, as nothing has been captured yet
            ((BattleUpdateTeamPokemonPacket) (Object) this).encode(buf);
            raid_den_plus$written = ByteBufUtil.getBytes(buf);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't encode {}'s team update early", pokemon.getSpecies().getName(), e);
        } finally {
            buf.release();
        }
    }

    @Inject(method = "encode", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$send(RegistryFriendlyByteBuf buf, CallbackInfo info) {
        // items are written differently for a client without NeoForge, so the early copy would be wrong for it
        if (raid_den_plus$written == null || !buf.getConnectionType().isNeoForge()) return;
        buf.writeBytes(raid_den_plus$written);
        info.cancel();
    }
}
