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

// The Pokemon can change before the network thread gets around to it
@Mixin(value = BattleUpdateTeamPokemonPacket.class, remap = false)
public abstract class BattleTeamSnapshotMixin {
    @Unique private byte[] raid_den_plus$written;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void raid_den_plus$writeEarly(Pokemon pokemon, CallbackInfo info) {
        MinecraftServer server = DistributionUtilsKt.server();
        if (server == null || !server.isSameThread()) return;
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), server.registryAccess(), ConnectionType.NEOFORGE);
        try {
            ((BattleUpdateTeamPokemonPacket) (Object) this).encode(buffer);
            raid_den_plus$written = ByteBufUtil.getBytes(buffer);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't encode {}'s team update early", pokemon.getSpecies().getName(), e);
        } finally {
            buffer.release();
        }
    }

    @Inject(method = "encode", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$sendWritten(RegistryFriendlyByteBuf buffer, CallbackInfo info) {
        // If the client doesn't have NeoForge then items get written differently
        if (raid_den_plus$written == null || !buffer.getConnectionType().isNeoForge()) return;
        buffer.writeBytes(raid_den_plus$written);
        info.cancel();
    }
}
