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
import dev.raiddenplus.compat.mixin.RaidPlayerAccessor;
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

/**
 * Server side of the Scarlet/Violet raid Cheers in our battle menu (the menu itself is SvRaidCheerClient). As in the games, Let's
 * Go All Out! raises attack, Hang Tough! raises defence and Heal Up! heals, and each takes the player's turn.
 * <p>
 * Raid Dens already has matching cheers (its Attack, Defense and Heal Cheer items: 1.5x Atk and Sp. Atk, 1.5x Def and Sp. Def, 50%
 * heal, across every raider's battle, limited by the boss's max_cheers). We call CheerItem.handleInteraction without giving or
 * using up an item; it runs its checks, counts the cheer (RaidInstance.runCheer) and applies it. The client's
 * choice is then answered with Cobblemon's pass response. Only used in our dens (SvRaidAccess.ours).
 * <p>
 * Payloads: C2S {@code raid_den_plus:sv_raid_cheer} (kind 0 attack, 1 defence, 2 heal, -1 to ask for the state) and S2C
 * {@code sv_raid_cheer_state} (cheers left, and whether other players are in the raid). listen(...) lets other code react to a
 * cheer, for animations.
 */
public final class SvRaidCheer {
    public static final int ATTACK = 0, DEFENCE = 1, HEAL = 2;
    private static final String[] ITEMS = {"cobblemonraiddens:cheer_attack", "cobblemonraiddens:cheer_defense", "cobblemonraiddens:cheer_heal"};
    private static final String[] NAMES = {"Let's Go All Out!", "Hang Tough!", "Heal Up!"};

    /** Called on the server thread when a player's cheer goes through. */
    public interface Listener {
        void cheered(ServerPlayer player, int kind);
    }

    private static final List<Listener> LISTENERS = new CopyOnWriteArrayList<>();

    /** Adds a listener that is called once a cheer has gone through and Raid Dens has applied it. */
    public static void listen(Listener listener) {
        LISTENERS.add(listener);
    }

    public record Use(int kind) implements CustomPacketPayload {
        public static final Type<Use> TYPE = new Type<>(RaidDenPlus.id("sv_raid_cheer"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Use> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Use::kind, Use::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record State(int left, boolean others) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(RaidDenPlus.id("sv_raid_cheer_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, State::left, ByteBufCodecs.BOOL,
                State::others, State::new);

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

    /**
     * How long the raiders' battles hold their messages for a cheer's camera shot, in seconds. 175 frames is when the effect hits
     * the Pokémon in the game's timeline (SvRaidCheerShow). Only the display is delayed; the turn is worked out as normal.
     */
    private static final double HOLD = 175 / 60.0;
    /**
     * Our cheer message goes out when the shot starts, as in the game, so Raid Dens' later one is dropped (RaidCheerMessageMixin).
     * Maps each battle still due that message to a deadline in nanoseconds.
     */
    private static final Map<UUID, Long> TOLD = new HashMap<>();
    private static final String[] MESSAGES = {"cheer_attack", "cheer_defense", "cheer_heal"};
    private static boolean running;

    /** Whether one of our cheers is going through Raid Dens right now (RaidCheerSoundMixin mutes the herb sound then). */
    public static boolean running() {
        return running;
    }

    /** Whether Raid Dens' cheer message in this battle should be dropped, because ours already went out. */
    public static boolean told(PokemonBattle battle) {
        Long till = TOLD.remove(battle.getBattleId());
        return till != null && System.nanoTime() < till;
    }

    /** A pause queued in each raider's battle ahead of the cheer's messages. */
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
        TOLD.values().removeIf(deadline -> hold.began > deadline);   // drop entries whose message never came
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
        // no cheers in Max raids; the menu has no Cheer tile there either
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
                BattlePokemon mon = actor == null || actor.getActivePokemon().isEmpty() ? null : actor.getActivePokemon().getFirst().getBattlePokemon();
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
                for (PokemonBattle battle : battles) TOLD.remove(battle.getBattleId());
            } else {
                for (PokemonBattle battle : battles) battle.broadcastChatMessage(Component.translatable("battle.cobblemonraiddens.cheer." + MESSAGES[kind], who));
                RaidDenPlus.LOGGER.debug("{} battle(s)' messages held {} s for the shot", battles.size(), String.format(Locale.ROOT, "%.2f", HOLD));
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

    /** Someone left a raid: resend the state to everyone left, since it decides whether Run can be picked. */
    static void refresh() {
        for (RaidInstance raid : SvRaidAccess.raids()) for (ServerPlayer player : SvRaidAccess.players(raid)) state(player, raid);
    }

    private static void state(ServerPlayer player, RaidInstance raid) {
        if (!ServerPlayNetworking.canSend(player, State.TYPE)) return;
        boolean others = false;
        if (raid != null) for (ServerPlayer them : SvRaidAccess.players(raid)) others |= !them.getUUID().equals(player.getUUID());
        ServerPlayNetworking.send(player, new State(raid == null ? 0 : left(raid, player), others));
    }

    /** The cheers this player has left by Raid Dens' count (their RaidPlayer entry, or else the boss's max_cheers). */
    private static int left(RaidInstance raid, ServerPlayer player) {
        Object entry = ((RaidInstanceAccessor) raid).raid_den_plus$getPlayerMap().get(player.getUUID());
        if (entry != null) return ((RaidPlayerAccessor) entry).raid_den_plus$getCheers();
        RaidBoss boss = raid.getRaidBoss();
        Integer max = boss == null ? null : boss.getMaxCheers();
        return max == null ? 0 : max;
    }
}
