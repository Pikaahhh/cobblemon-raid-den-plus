package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.battles.dispatch.BattleDispatch;
import com.cobblemon.mod.common.battles.dispatch.UntilDispatch;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.necro.raid.dens.common.data.raid.RaidBoss;
import com.necro.raid.dens.common.items.item.CheerItem;
import com.necro.raid.dens.common.raids.RaidInstance;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.mixin.RaidInstanceAccessor;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/** Server side of the Scarlet/Violet raid Cheers in our battle menu. */
public final class SvRaidCheer {
    public static final int ATTACK = 0;
    public static final int DEFENCE = 1;
    public static final int HEAL = 2;
    private static final String[] ITEMS = {"cobblemonraiddens:cheer_attack", "cobblemonraiddens:cheer_defense",
            "cobblemonraiddens:cheer_heal"};
    private static final String[] NAMES = {"Let's Go All Out!", "Hang Tough!", "Heal Up!"};

    public interface Listener {
        void cheered(ServerPlayer player, int kind);
    }

    private static final List<Listener> LISTENERS = new CopyOnWriteArrayList<>();

    public static void listen(Listener listener) {
        LISTENERS.add(listener);
    }

    public record Use(int kind) implements CustomPacketPayload {
        public static final Type<Use> TYPE = new Type<>(RaidDenPlus.id("sv_raid_cheer"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Use> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Use::kind,
                Use::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record State(int left, boolean others) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(RaidDenPlus.id("sv_raid_cheer_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, State::left,
                ByteBufCodecs.BOOL, State::others, State::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    private SvRaidCheer() {
    }

    static void register() {
        PayloadTypeRegistry.playC2S().register(Use.TYPE, Use.CODEC);
        PayloadTypeRegistry.playS2C().register(State.TYPE, State.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Use.TYPE, (payload, context) -> use(context.player(), payload.kind()));
    }

    private static final double HOLD = 175 / 60.0;
    private static final Map<UUID, Long> TOLD = new HashMap<>();
    private static final String[] MESSAGES = {"cheer_attack", "cheer_defense", "cheer_heal"};
    private static boolean running;

    public static boolean running() {
        return running;
    }

    public static boolean told(PokemonBattle battle) {
        Long till = TOLD.remove(battle.getBattleId());
        return till != null && System.nanoTime() < till;
    }

    private static final class Hold {
        final long began = System.nanoTime();
        boolean dropped;

        boolean done() {
            return dropped || System.nanoTime() - began >= (long) (HOLD * 1e9);
        }
    }

    private static List<PokemonBattle> hold(RaidInstance raid, PokemonBattle own, Hold hold) {
        List<PokemonBattle> battles = new ArrayList<>(SvRaidAccess.battles(raid));
        if (!battles.contains(own)) battles.add(own);
        TOLD.values().removeIf(deadline -> hold.began > deadline);
        for (PokemonBattle battle : battles) {
            battle.dispatch((BattleDispatch) b -> new UntilDispatch(hold::done));
            TOLD.put(battle.getBattleId(), hold.began + 30_000_000_000L);
        }
        return battles;
    }

    private static void use(ServerPlayer player, int kind) {
        RaidInstance raid = SvRaidAccess.raidOf(player);
        if (raid == null || !SvRaidAccess.ours(raid)) {
            state(player, raid);
            return;
        }
        if (kind >= ATTACK && kind <= HEAL && MaxRaids.noCheer(player, "the raid menu")) {
            state(player, raid);
            return;
        }
        if (kind >= ATTACK && kind <= HEAL) {
            String who = player.getName().getString();
            boolean done = false;
            Hold hold = new Hold();
            List<PokemonBattle> battles = List.of();
            try {
                PokemonBattle battle = BattleRegistry.getBattleByParticipatingPlayer(player);
                BattleActor actor = battle == null ? null : battle.getActor(player);
                BattlePokemon mon = actor == null || actor.getActivePokemon().isEmpty() ? null
                        : actor.getActivePokemon().getFirst().getBattlePokemon();
                Item item = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(ITEMS[kind])).orElse(null);
                if (mon != null && item instanceof CheerItem cheer) {
                    battles = hold(raid, battle, hold);
                    running = true;
                    done = cheer.handleInteraction(player, mon, new ItemStack(item));
                }
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.warn("{}'s {} cheer failed in Raid Dens", who, NAMES[kind], e);
            } finally {
                running = false;
            }
            if (!done) {
                hold.dropped = true;
                for (PokemonBattle battle : battles) {
                    TOLD.remove(battle.getBattleId());
                }
            } else {
                for (PokemonBattle battle : battles) {
                    battle.broadcastChatMessage(Component.translatable("battle.cobblemonraiddens.cheer." + MESSAGES[kind], who));
                }
                RaidDenPlus.LOGGER.debug("{} battle(s)' messages held {} s for the shot", battles.size(),
                        String.format(Locale.ROOT, "%.2f", HOLD));
            }
            int left = left(raid, player);
            if (done) {
                RaidDenPlus.LOGGER.debug("{} cheers {} ({} left)", who, NAMES[kind], left);
                for (Listener listener : LISTENERS) {
                    try {
                        listener.cheered(player, kind);
                    } catch (RuntimeException e) {
                        RaidDenPlus.LOGGER.warn("A cheer listener failed", e);
                    }
                }
            } else {
                RaidDenPlus.LOGGER.debug("{}'s {} refused ({} left)", who, NAMES[kind], left);
            }
        }
        state(player, raid);
    }

    static void refresh() {
        for (RaidInstance raid : SvRaidAccess.raids()) {
            for (ServerPlayer player : SvRaidAccess.players(raid)) {
                state(player, raid);
            }
        }
    }

    private static void state(ServerPlayer player, RaidInstance raid) {
        if (!ServerPlayNetworking.canSend(player, State.TYPE)) return;
        boolean others = false;
        if (raid != null) {
            for (ServerPlayer them : SvRaidAccess.players(raid)) {
                others |= !them.getUUID().equals(player.getUUID());
            }
        }
        ServerPlayNetworking.send(player, new State(raid == null ? 0 : left(raid, player), others));
    }

    private static int left(RaidInstance raid, ServerPlayer player) {
        RaidInstance.RaidPlayer entry = ((RaidInstanceAccessor) raid).raid_den_plus$getPlayerMap().get(player.getUUID());
        if (entry != null) return entry.getCheers();
        RaidBoss boss = raid.boss();
        Integer max = boss == null ? null : boss.getMaxCheers();
        return max == null ? 0 : max;
    }
}
