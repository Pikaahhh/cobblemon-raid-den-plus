package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// The server can't see models so a player's game has to tell it how big they are
final class PartnerSizes {
    record DrawnSizePacket(int entityId, float front, float back, float side, float height) implements CustomPacketPayload {
        static final Type<DrawnSizePacket> TYPE = new Type<>(RaidDenPlus.id("mega_fight_drawn"));
        static final StreamCodec<ByteBuf, DrawnSizePacket> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, DrawnSizePacket::entityId,
                ByteBufCodecs.FLOAT, DrawnSizePacket::front,
                ByteBufCodecs.FLOAT, DrawnSizePacket::back,
                ByteBufCodecs.FLOAT, DrawnSizePacket::side,
                ByteBufCodecs.FLOAT, DrawnSizePacket::height,
                DrawnSizePacket::new);

        @Override public Type<DrawnSizePacket> type() { return TYPE; }
    }

    private PartnerSizes() {}

    static void register() {
        Packets.registerToServer(DrawnSizePacket.TYPE, DrawnSizePacket.CODEC, (drawn, context) -> context.server().execute(() -> {
            MegaFight fight = MegaFights.BY_PLAYER.get(context.player().getUUID());
            if (fight != null && fight.level.getEntity(drawn.entityId) instanceof PokemonEntity entity
                    && MegaFights.LIVE_ENTITIES.contains(entity.getUUID())) {
                PartnerPlace.saveSize(entity, drawn.front, drawn.back, drawn.side, drawn.height);
            }
        }));
    }
}
