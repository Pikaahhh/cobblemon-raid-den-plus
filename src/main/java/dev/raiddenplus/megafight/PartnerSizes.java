package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.RaidDenPlus;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

import java.util.Locale;

/** A player's game tells the server how large a Pokémon in their Mega fight is drawn, for where it can stand. */
final class PartnerSizes {
    record Drawn(int entity, float front, float back, float side, float high) implements CustomPacketPayload {
        static final Type<Drawn> TYPE = new Type<>(RaidDenPlus.id("mega_fight_drawn"));
        static final StreamCodec<RegistryFriendlyByteBuf, Drawn> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeVarInt(p.entity);
            buf.writeFloat(p.front);
            buf.writeFloat(p.back);
            buf.writeFloat(p.side);
            buf.writeFloat(p.high);
        }, buf -> new Drawn(buf.readVarInt(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat()));

        @Override
        public Type<Drawn> type() {
            return TYPE;
        }
    }

    private PartnerSizes() {
    }

    static void register() {
        PayloadTypeRegistry.playC2S().register(Drawn.TYPE, Drawn.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Drawn.TYPE, (payload, context) -> {
            ServerPlayer from = context.player();
            context.server().execute(() -> {
                MegaFight fight = MegaFights.BY_PLAYER.get(from.getUUID());
                if (fight == null || !(fight.level.getEntity(payload.entity) instanceof PokemonEntity e)
                        || !MegaFights.LIVE.contains(e.getUUID()))
                    return;
                PartnerPlace.learn(e, payload.front, payload.back, payload.side, payload.high);
                RaidDenPlus.LOGGER.debug("Mega fight: {} is drawn {} ahead, {} back, {} to each side and {} high (hitbox {} by {})",
                        e.getPokemon().getSpecies().getName(), round(payload.front), round(payload.back), round(payload.side),
                        round(payload.high), round(e.getBbWidth()), round(e.getBbHeight()));
            });
        });
    }

    private static String round(double v) {
        return String.format(Locale.ROOT, "%.1f", v);
    }
}
