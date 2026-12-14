package dev.raiddenplus.compat;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.battles.MoveActionResponse;
import com.cobblemon.mod.common.battles.ShowdownActionResponse;
import com.cobblemon.mod.common.battles.ShowdownMoveset;
import com.cobblemon.mod.common.battles.actor.PlayerBattleActor;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.github.yajatkaul.mega_showdown.gimmick.GimmickTurnCheck;
import com.necro.raid.dens.common.raids.RaidInstance;
import dev.raiddenplus.RaidDenPlus;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Sword's one-Dynamax-per-raid rule for Max raids.
 * <ul>
 * <li>The chance: each round one raider holds it, going round the raid's order (Raid Dens' players as they joined, host first). As each
 *     shared round ends (RaidTurns calls roundOver) it moves to the next raider whose battle is still on. Only raiders with a Dynamax
 *     Band of their own hold it. A solo raider keeps it.</li>
 * <li>Used: once anyone Dynamaxes (seen by mixin.RaidDynamaxPickMixin), nobody else may for the rest of the raid. That raider keeps the
 *     band for DYNAMAX_TURNS turns of the same battle so they can use their Max Moves.</li>
 * <li>The button: Mega Showdown only shows the Dynamax button to a player with the cobblemon:dynamax_band key item, which it sets
 *     before every battle request. check() (from mega.mixin.RaidGimmickCheckMixin) then gives it to the holder and removes it from
 *     every other Max raider, as SvRaidOrb does for the Tera Orb.</li>
 * <li>The announcement: whenever the chance moves to a new raider, their next battle request adds Sword's two lines to the battle log
 *     ("Dynamax Energy gathered around {trainer}!", "{trainer} can Dynamax now!"; RaidTurns copies them to the other raiders' logs). If
 *     the holder has a band of their own, every raider is also sent Signal so their client plays the energy scene (MaxSignalShow).</li>
 * </ul>
 */
public final class MaxChance {
    /** Turns the Dynamaxed raider keeps their band for: Showdown's Dynamax lasts 3, plus one because requests carry the next turn's
     *  number. */
    static final int DYNAMAX_TURNS = 4;
    static final String GATHERED = "raid_den_plus.max_raid.energy_gathered", CAN = "raid_den_plus.max_raid.can_dynamax";
    private static final ResourceLocation BAND = ResourceLocation.fromNamespaceAndPath("cobblemon", "dynamax_band");
    private static final Map<RaidInstance, Chance> RAIDS = new WeakHashMap<>();

    /** Server to every raider: play the Dynamax Energy scene on this trainer (the entity id of the player holding the chance). */
    public record Signal(int entity) implements CustomPacketPayload {
        public static final Type<Signal> TYPE = new Type<>(RaidDenPlus.id("max_raid_signal"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Signal> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Signal::entity, Signal::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    private static final class Chance {
        final List<UUID> order = new ArrayList<>();
        @Nullable UUID holder, announced, user;
        @Nullable PokemonBattle userBattle;
        int userTurn, round = 1;
        boolean started;
    }

    private MaxChance() {
    }

    public static void register() {
        PayloadTypeRegistry.playS2C().register(Signal.TYPE, Signal.CODEC);
        MaxSignalDev.register();
    }

    private static Chance chance(RaidInstance raid) {
        Chance c = RAIDS.computeIfAbsent(raid, k -> new Chance());
        for (ServerPlayer p : SvRaidAccess.players(raid)) if (!c.order.contains(p.getUUID())) c.order.add(p.getUUID());
        if (!c.started && c.user == null) {
            c.started = true;
            c.holder = next(raid, c, -1, false);
            RaidDenPlus.LOGGER.debug("Max raid Dynamax order is {}; round 1 goes to {}", names(raid, c.order), name(raid, c.holder));
        }
        return c;
    }

    /** The next raider in order after index from (-1 to start at the beginning) who can hold the chance, or null if nobody can. With
     *  fight set, their battle must also be on; it isn't checked for the first round, when battles may not all have started. */
    private static @Nullable UUID next(RaidInstance raid, Chance c, int from, boolean fight) {
        List<ServerPlayer> in = SvRaidAccess.players(raid);
        for (int step = 1; step <= c.order.size(); step++) {
            UUID id = c.order.get(Math.floorMod(from + step, c.order.size()));
            ServerPlayer p = find(in, id);
            if (p != null && hasBand(p) && (!fight || fighting(p))) return id;
        }
        return null;
    }

    private static boolean fighting(ServerPlayer player) {
        PokemonBattle battle = BattleRegistry.getBattleByParticipatingPlayer(player);
        return battle != null && !battle.getEnded();
    }

    private static @Nullable ServerPlayer find(List<ServerPlayer> in, @Nullable UUID id) {
        if (id == null) return null;
        for (ServerPlayer p : in) if (p.getUUID().equals(id)) return p;
        return null;
    }

    /** Called by RaidTurns as a shared round ends, before the next requests go out: moves the chance on. */
    static void roundOver(RaidInstance raid) {
        if (!MaxRaids.isMax(raid)) return;
        Chance c = chance(raid);
        c.round++;
        if (c.user != null) return;
        UUID was = c.holder;
        c.holder = next(raid, c, was == null ? -1 : c.order.indexOf(was), true);
        RaidDenPlus.LOGGER.debug("Max raid Dynamax chance for round {} goes to {}{}", c.round, name(raid, c.holder), c.holder != null && c.holder.equals(was) ? " again" : "");
    }

    /** Called by mega.mixin.RaidGimmickCheckMixin after Mega Showdown's check before a battle request. In a Max raid only the raider
     *  holding the chance keeps the Dynamax Band key item, and they are told the first time. */
    public static void check(ServerPlayer player) {
        RaidInstance raid = SvRaidAccess.raidOf(player);
        if (raid == null || !MaxRaids.isMax(raid)) return;
        Chance c = chance(raid);
        boolean may;
        if (c.user != null) {
            PokemonBattle battle = BattleRegistry.getBattleByParticipatingPlayer(player);
            may = c.user.equals(player.getUUID()) && battle != null && battle == c.userBattle && battle.getTurn() <= c.userTurn + DYNAMAX_TURNS;
        } else {
            if (c.holder == null) c.holder = next(raid, c, -1, false);
            may = player.getUUID().equals(c.holder);
        }
        var keys = Cobblemon.INSTANCE.getPlayerDataManager().getGenericData(player).getKeyItems();
        if (!may) {
            keys.remove(BAND);
            return;
        }
        keys.add(BAND);
        if (c.user == null && !player.getUUID().equals(c.announced) && keys.contains(BAND)) announce(raid, c, player);
    }

    private static void announce(RaidInstance raid, Chance c, ServerPlayer player) {
        c.announced = player.getUUID();
        PokemonBattle battle = BattleRegistry.getBattleByParticipatingPlayer(player);
        if (battle != null) {
            battle.broadcastChatMessage(Component.translatable(GATHERED, player.getName()));
            battle.broadcastChatMessage(Component.translatable(CAN, player.getName()));
        }
        int sent = 0;
        // the energy scene only plays for a trainer with a band of their own
        if (!hasBand(player)) {
            RaidDenPlus.LOGGER.debug("Dynamax Energy gathered around {} (round {}), no band so no scene", player.getName().getString(), c.round);
            return;
        }
        for (ServerPlayer p : SvRaidAccess.players(raid)) {
            if (!ServerPlayNetworking.canSend(p, Signal.TYPE)) continue;
            ServerPlayNetworking.send(p, new Signal(player.getId()));
            sent++;
        }
        RaidDenPlus.LOGGER.debug("Dynamax Energy gathered around {} (round {}), scene sent to {} raider(s)", player.getName().getString(), c.round, sent);
    }

    /** Called by mixin.RaidDynamaxPickMixin with a raider's choices; choosing the Dynamax gimmick uses up the raid's Dynamax. */
    public static void picked(BattleActor actor, List<? extends ShowdownActionResponse> responses) {
        if (!(actor instanceof PlayerBattleActor) || responses == null) return;
        boolean dynamax = false;
        for (ShowdownActionResponse r : responses) {
            if (r instanceof MoveActionResponse move && ShowdownMoveset.Gimmick.DYNAMAX.getId().equals(move.getGimmickID())) dynamax = true;
        }
        if (!dynamax) return;
        PokemonBattle battle;
        try {
            battle = actor.getBattle();
        } catch (RuntimeException e) {
            return;
        }
        if (battle == null || battle.getPlayers().isEmpty()) return;
        ServerPlayer player = battle.getPlayers().getFirst();
        RaidInstance raid = SvRaidAccess.raidOf(player);
        if (raid == null || !MaxRaids.isMax(raid)) return;
        Chance c = chance(raid);
        if (c.user != null) return;
        c.user = player.getUUID();
        c.userBattle = battle;
        c.userTurn = battle.getTurn();
        c.holder = null;
        RaidDenPlus.LOGGER.debug("{} Dynamaxes in a Max raid (turn {}, round {})", player.getName().getString(),
                c.userTurn, c.round);
    }

    /** Whether this raider has a Dynamax Band of their own. SvRaidIntro only shows the den's energy line to those without one. */
    public static boolean hasBand(ServerPlayer player) {
        return GimmickTurnCheck.hasGimmick(ShowdownMoveset.Gimmick.DYNAMAX, player);
    }

    private static String name(RaidInstance raid, @Nullable UUID id) {
        ServerPlayer p = find(SvRaidAccess.players(raid), id);
        return p != null ? p.getName().getString() : id == null ? "nobody" : id.toString().substring(0, 8);
    }

    private static String names(RaidInstance raid, List<UUID> ids) {
        List<String> out = new ArrayList<>();
        for (UUID id : ids) out.add(name(raid, id));
        return String.join(", ", out);
    }
}
