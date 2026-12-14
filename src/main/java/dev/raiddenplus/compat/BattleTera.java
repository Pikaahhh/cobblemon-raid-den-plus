package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import dev.raiddenplus.RaidDenPlus;
import kotlin.Unit;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Tracks which Pokémon in a battle are Terastallized and into what type, and sends it to the battle's players so the move panel
 * shows the right effectiveness against Tera types (the client side is BattleTeraClient).
 * <p>
 * Only Showdown's own Terastallization counts, not the msd:tera_ look: Cobblemon posts TERASTALLIZATION for Showdown's
 * "-terastallize" line in any battle. A Pokémon that faints loses it, as in Showdown's faintMessages. Code that Terastallizes a
 * Pokémon in Showdown without that line calls mark itself. State is per battle, and a player who logs out leaves their battle,
 * so nothing needs resending on join.
 */
public final class BattleTera {
    /** Server to client: every Terastallized Pokémon in the battle (by battle id) and its Tera type as a Showdown id ("fire"). */
    public record State(UUID battle, Map<UUID, String> types) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(RaidDenPlus.id("battle_tera"));
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.composite(UUIDUtil.STREAM_CODEC, State::battle,
                ByteBufCodecs.map(HashMap::new, UUIDUtil.STREAM_CODEC, ByteBufCodecs.STRING_UTF8), State::types, State::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    private static final Map<PokemonBattle, Map<UUID, String>> BATTLES = new WeakHashMap<>();

    public static void register() {
        PayloadTypeRegistry.playS2C().register(State.TYPE, State.CODEC);
        // Runs before Mega Showdown's listeners and ours, which pause the battle for the animation.
        CobblemonEvents.TERASTALLIZATION.subscribe(Priority.HIGHEST, event -> {
            mark(event.getBattle(), event.getPokemon().getUuid(), event.getTeraType().showdownId());
            return Unit.INSTANCE;
        });
        CobblemonEvents.BATTLE_FAINTED.subscribe(Priority.NORMAL, event -> {
            mark(event.getBattle(), event.getKilled().getUuid(), null);
            return Unit.INSTANCE;
        });
    }

    /**
     * Records that a battle Pokémon (by BattlePokemon id) is Terastallized into this Showdown type, or no longer is when type is
     * null, and tells the battle's players. Server thread only.
     */
    public static void mark(PokemonBattle battle, UUID pokemon, @Nullable String type) {
        Map<UUID, String> types = BATTLES.get(battle);
        if (type == null) {
            if (types == null || types.remove(pokemon) == null) return;
        } else {
            if (types == null) BATTLES.put(battle, types = new HashMap<>());
            String id = type.toLowerCase(Locale.ROOT);
            if (id.equals(types.put(pokemon, id))) return;
        }
        RaidDenPlus.LOGGER.debug("battle {}: {} is {}", battle.getBattleId(), pokemon, type == null ? "no longer Terastallized" : "Tera " + type);
        State state = new State(battle.getBattleId(), Map.copyOf(types));
        for (ServerPlayer player : battle.getPlayers()) {
            if (ServerPlayNetworking.canSend(player, State.TYPE)) ServerPlayNetworking.send(player, state);
        }
    }
}
