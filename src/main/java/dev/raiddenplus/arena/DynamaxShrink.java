package dev.raiddenplus.arena;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.necro.raid.dens.common.dimensions.ModDimensions;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.MaxRaids;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.Locale;

/** The Dynamax end, server side. */
public final class DynamaxShrink {
    public static final int TICKS = 25;
    public static final double SECONDS = TICKS / 20.0;
    static final double NEAR = 128;
    private static boolean ours;

    public record Go(int entity, float from, float to) implements CustomPacketPayload {
        public static final Type<Go> TYPE = new Type<>(RaidDenPlus.id("dynamax_shrink"));
        public static final StreamCodec<ByteBuf, Go> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Go::entity, ByteBufCodecs.FLOAT,
                Go::from, ByteBufCodecs.FLOAT, Go::to, Go::new);

        @Override
        public Type<Go> type() {
            return TYPE;
        }
    }

    private DynamaxShrink() {
    }

    static void register() {
        PayloadTypeRegistry.playS2C().register(Go.TYPE, Go.CODEC);
    }

    public static void starts(Pokemon pokemon) {
        ours = false;
        try {
            PokemonEntity mon = pokemon.getEntity();
            if (mon == null || mon.isRemoved() || !(mon.level() instanceof ServerLevel level)) return;
            if (!level.dimension().equals(ModDimensions.RAID_DIMENSION) || !MaxRaids.isMaxDen(level, mon.position())) return;
            ours = true;
            float from = pokemon.getScaleModifier();
            float to = pokemon.getPersistentData().getFloat("orignal_size");
            if (to <= 0 || from - to < 1e-3f) return;
            Go go = new Go(mon.getId(), from, to);
            int told = 0;
            for (ServerPlayer p : level.players()) {
                if (p.distanceToSqr(mon) > NEAR * NEAR || !ServerPlayNetworking.canSend(p, Go.TYPE)) continue;
                ServerPlayNetworking.send(p, go);
                told++;
            }
            RaidDenPlus.LOGGER.debug("{} shrinks back: scale {} -> {} over {} s, sent to {} player(s)", pokemon.getSpecies().getName(),
                    f(from), f(to), f(SECONDS), told);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't tell anyone about a Dynamax shrink", e);
        }
    }

    public static int ticks(int asked) {
        boolean in = ours;
        ours = false;
        return in ? TICKS : asked;
    }

    private static String f(double v) {
        return String.format(Locale.ROOT, "%.2f", v);
    }
}
