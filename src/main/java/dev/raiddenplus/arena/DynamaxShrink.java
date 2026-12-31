package dev.raiddenplus.arena;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.necro.raid.dens.common.dimensions.ModDimensions;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.MaxRaids;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

public final class DynamaxShrink {
    public static final int SHRINK_TICKS = 25;
    public static final double SHRINK_SECONDS = SHRINK_TICKS / 20.0;
    private static final double VIEW_RANGE = 128;
    private static boolean isInMaxDen;

    public record ShrinkPacket(int entityId, float startScale, float endScale) implements CustomPacketPayload {
        public static final Type<ShrinkPacket> TYPE = new Type<>(RaidDenPlus.id("dynamax_shrink"));
        public static final StreamCodec<ByteBuf, ShrinkPacket> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, ShrinkPacket::entityId,
                ByteBufCodecs.FLOAT, ShrinkPacket::startScale,
                ByteBufCodecs.FLOAT, ShrinkPacket::endScale,
                ShrinkPacket::new);

        @Override public Type<ShrinkPacket> type() { return TYPE; }
    }

    public static void onShrinkStart(Pokemon pokemon) {
        isInMaxDen = false;
        try {
            PokemonEntity entity = pokemon.getEntity();
            if (entity == null || entity.isRemoved() || !(entity.level() instanceof ServerLevel level)) return;
            isInMaxDen = level.dimension().equals(ModDimensions.RAID_DIMENSION) && MaxRaids.isMaxDen(level, entity.position());
            float startScale = pokemon.getScaleModifier();
            float endScale = pokemon.getPersistentData().getFloat("orignal_size"); // Mega Showdown spells it like this
            if (!isInMaxDen || endScale <= 0 || startScale - endScale < 1e-3f) return;
            ShrinkPacket packet = new ShrinkPacket(entity.getId(), startScale, endScale);
            for (ServerPlayer player : level.players()) {
                if (player.distanceToSqr(entity) <= VIEW_RANGE * VIEW_RANGE) Packets.send(player, packet);
            }
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't tell anyone about a Dynamax shrink", e);
        }
    }

    public static int getShrinkTicks(int defaultTicks) {
        boolean wasInMaxDen = isInMaxDen;
        isInMaxDen = false;
        return wasInMaxDen ? SHRINK_TICKS : defaultTicks;
    }
}
