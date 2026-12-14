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

/**
 * The Dynamax end, server side. Mega Showdown shrinks a Pokémon back with MaxGimmick.startGradualScalingDown: its red glow off, the
 * scale modifier from its Dynamax size to its own ("orignal_size") over 60 ticks, however the Dynamax ends (its turns run out, held
 * to the turn's end by compat.MaxPace; fainted; switched; the battle over). In a Max den compat.mixin.MsdShrinkMixin makes that TICKS,
 * as Sword's giant is its normal size again in about a second and a quarter, and everyone near the Pokémon is told as it starts (Go),
 * so each client plays Sword's end over it (DynamaxShrinkClient). Anywhere else Mega Showdown's own shrink is left alone. In a Max
 * raid the raid camera films it (compat.RaidCam.shrink, from MaxPace's turn end).
 */
public final class DynamaxShrink {
    /** Mega Showdown's shrink in our dens, in ticks (its own is 60). */
    public static final int TICKS = 25;
    public static final double SECONDS = TICKS / 20.0;
    /** Players this near the Pokémon (blocks) are told. */
    static final double NEAR = 128;
    /** Whether the shrink Mega Showdown is starting now is in a Max den (set by starts, read by ticks, both on the server thread). */
    private static boolean ours;

    /** Server to client: this Pokémon (entity) shrinks back from scale modifier from to to, starting now. */
    public record Go(int entity, float from, float to) implements CustomPacketPayload {
        public static final Type<Go> TYPE = new Type<>(RaidDenPlus.id("dynamax_shrink"));
        public static final StreamCodec<ByteBuf, Go> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Go::entity, ByteBufCodecs.FLOAT, Go::from,
                ByteBufCodecs.FLOAT, Go::to, Go::new);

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

    /** Called by compat.mixin.MsdShrinkMixin at the start of Mega Showdown's startGradualScalingDown: in a Max den, everyone near is
     *  told. */
    public static void starts(Pokemon pokemon) {
        ours = false;
        try {
            PokemonEntity mon = pokemon.getEntity();
            if (mon == null || mon.isRemoved() || !(mon.level() instanceof ServerLevel level)) return;
            if (!level.dimension().equals(ModDimensions.RAID_DIMENSION) || !MaxRaids.isMaxDen(level, mon.position())) return;
            ours = true;
            float from = pokemon.getScaleModifier(), to = pokemon.getPersistentData().getFloat("orignal_size");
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

    /** Called by compat.mixin.MsdShrinkMixin for the shrink's length: TICKS in a Max den, else what Mega Showdown asked. */
    public static int ticks(int asked) {
        boolean in = ours;
        ours = false;
        return in ? TICKS : asked;
    }

    private static String f(double v) {
        return String.format(Locale.ROOT, "%.2f", v);
    }
}
