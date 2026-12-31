package dev.raiddenplus.compat;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.battles.*;
import com.cobblemon.mod.common.battles.actor.PlayerBattleActor;
import com.github.yajatkaul.mega_showdown.gimmick.GimmickTurnCheck;
import com.necro.raid.dens.common.raids.RaidInstance;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.dev.DevBuild;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

import java.util.*;

// The chance to Dynamax moves to the next raider each round until someone uses it, same as Sword
public final class MaxChance {
    private static final int DYNAMAX_TURNS = 4;
    private static final ResourceLocation DYNAMAX_BAND = ResourceLocation.fromNamespaceAndPath("cobblemon", "dynamax_band");
    private static final Map<RaidInstance, Chance> CHANCES = new WeakHashMap<>();

    public record Signal(int entityId) implements CustomPacketPayload {
        public static final Type<Signal> TYPE = new Type<>(RaidDenPlus.id("max_raid_signal"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Signal> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Signal::entityId,
                Signal::new);

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    private static final class Chance {
        final List<UUID> order = new ArrayList<>();
        @Nullable UUID holder;
        @Nullable UUID announced;
        @Nullable UUID user;
        @Nullable PokemonBattle userBattle;

        int userTurn;
        boolean started;
    }

    public static void register() {
        Packets.registerToClient(Signal.TYPE, Signal.CODEC);
        if (DevBuild.isDevBuild()) MaxSignalDev.register();
    }

    private static Chance getChance(RaidInstance raid) {
        Chance chance = CHANCES.computeIfAbsent(raid, key -> new Chance());
        for (ServerPlayer player : SvRaidAccess.getPlayers(raid)) {
            if (!chance.order.contains(player.getUUID())) chance.order.add(player.getUUID());
        }
        if (!chance.started && chance.user == null) {
            chance.started = true;
            chance.holder = findNextHolder(raid, chance, -1, false);
        }
        return chance;
    }

    private static @Nullable UUID findNextHolder(RaidInstance raid, Chance chance, int lastIndex, boolean mustBeFighting) {
        List<ServerPlayer> players = SvRaidAccess.getPlayers(raid);
        for (int step = 1; step <= chance.order.size(); step++) {
            UUID id = chance.order.get(Math.floorMod(lastIndex + step, chance.order.size()));
            if (players.stream().anyMatch(player -> player.getUUID().equals(id) && hasBand(player)
                    && (!mustBeFighting || isFighting(player)))) {
                return id;
            }
        }
        return null;
    }

    private static boolean isFighting(ServerPlayer player) {
        PokemonBattle battle = BattleRegistry.getBattleByParticipatingPlayer(player);
        return battle != null && !battle.getEnded();
    }

    static void onRoundOver(RaidInstance raid) {
        if (!MaxRaids.isMax(raid)) return;
        Chance chance = getChance(raid);
        if (chance.user == null) chance.holder = findNextHolder(raid, chance, chance.order.indexOf(chance.holder), true);
    }

    public static void updateBand(ServerPlayer player) {
        RaidInstance raid = SvRaidAccess.getRaidOf(player);
        if (raid == null || !MaxRaids.isMax(raid)) return;

        Chance chance = getChance(raid);
        boolean canDynamax;
        // Once a player uses it only they have the band until Dynamax ends
        if (chance.user != null) {
            PokemonBattle battle = BattleRegistry.getBattleByParticipatingPlayer(player);
            canDynamax = chance.user.equals(player.getUUID()) && battle != null && battle == chance.userBattle
                    && battle.getTurn() <= chance.userTurn + DYNAMAX_TURNS;
        } else {
            if (chance.holder == null) chance.holder = findNextHolder(raid, chance, -1, false);
            canDynamax = player.getUUID().equals(chance.holder);
        }

        Set<ResourceLocation> keyItems = Cobblemon.INSTANCE.getPlayerDataManager().getGenericData(player).getKeyItems();
        if (!canDynamax) {
            keyItems.remove(DYNAMAX_BAND);
            return;
        }
        keyItems.add(DYNAMAX_BAND);
        if (chance.user == null && !player.getUUID().equals(chance.announced)) announce(raid, chance, player);
    }

    private static void announce(RaidInstance raid, Chance chance, ServerPlayer player) {
        chance.announced = player.getUUID();
        PokemonBattle battle = BattleRegistry.getBattleByParticipatingPlayer(player);
        if (battle != null) {
            battle.broadcastChatMessage(Component.translatable("raid_den_plus.max_raid.energy_gathered", player.getName()));
            battle.broadcastChatMessage(Component.translatable("raid_den_plus.max_raid.can_dynamax", player.getName()));
        }
        if (hasBand(player)) SvRaidAccess.getPlayers(raid).forEach(raider -> Packets.send(raider, new Signal(player.getId())));
    }

    public static void onActionsPicked(BattleActor actor, List<? extends ShowdownActionResponse> responses) {
        if (!(actor instanceof PlayerBattleActor) || responses == null) return;
        if (responses.stream().noneMatch(response -> response instanceof MoveActionResponse move
                && ShowdownMoveset.Gimmick.DYNAMAX.getId().equals(move.getGimmickID()))) {
            return;
        }

        PokemonBattle battle;
        try {
            battle = actor.getBattle();
        } catch (RuntimeException e) {
            return;
        }

        if (battle == null || battle.getPlayers().isEmpty()) return;
        ServerPlayer player = battle.getPlayers().getFirst();
        RaidInstance raid = SvRaidAccess.getRaidOf(player);
        if (raid == null || !MaxRaids.isMax(raid)) return;
        Chance chance = getChance(raid);
        if (chance.user != null) return;
        chance.user = player.getUUID();
        chance.userBattle = battle;
        chance.userTurn = battle.getTurn();
        chance.holder = null;
    }

    private static boolean hasBand(ServerPlayer player) {
        return GimmickTurnCheck.hasGimmick(ShowdownMoveset.Gimmick.DYNAMAX, player);
    }
}
