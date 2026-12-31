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
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.mixin.RaidInstanceAccessor;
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
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

// These are Raid Dens' own cheers but you don't need the items for them
public final class SvRaidCheer {
    public static final int ATTACK = 0;
    public static final int DEFENCE = 1;
    public static final int HEAL = 2;
    private static final String[] CHEER_ITEMS = {"cheer_attack", "cheer_defense", "cheer_heal"};
    private static final String[] MESSAGES = {"cheered_attack", "cheered_defence", "cheered_heal"};
    private static final double HOLD_SECONDS = 175 / 60.0;

    public interface Listener {
        void onCheer(ServerPlayer player, int kind);
    }

    private static final List<Listener> LISTENERS = new CopyOnWriteArrayList<>();
    private static final Map<UUID, Long> MESSAGE_SHOWN_UNTIL = new HashMap<>();
    private static boolean cheering;

    public static void addListener(Listener listener) { LISTENERS.add(listener); }

    public record CheerPacket(int kind) implements CustomPacketPayload {
        public static final Type<CheerPacket> TYPE = new Type<>(RaidDenPlus.id("sv_raid_cheer"));
        public static final StreamCodec<RegistryFriendlyByteBuf, CheerPacket> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, CheerPacket::kind,
                CheerPacket::new);

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record CheersLeftPacket(int cheersLeft, boolean hasAllies) implements CustomPacketPayload {
        public static final Type<CheersLeftPacket> TYPE = new Type<>(RaidDenPlus.id("sv_raid_cheer_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, CheersLeftPacket> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, CheersLeftPacket::cheersLeft,
                ByteBufCodecs.BOOL, CheersLeftPacket::hasAllies,
                CheersLeftPacket::new);

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    static void register() {
        Packets.registerToServer(CheerPacket.TYPE, CheerPacket.CODEC,
                (payload, context) -> onCheerChosen(context.player(), payload.kind()));
        Packets.registerToClient(CheersLeftPacket.TYPE, CheersLeftPacket.CODEC);
    }

    public static boolean isCheering() { return cheering; }

    public static boolean hasShownMessage(PokemonBattle battle) {
        Long shownUntil = MESSAGE_SHOWN_UNTIL.remove(battle.getBattleId());
        return shownUntil != null && System.nanoTime() < shownUntil;
    }

    private static final class BattleHold {
        final long startedAt = System.nanoTime();
        boolean cancelled;

        boolean isDone() { return cancelled || System.nanoTime() - startedAt >= (long) (HOLD_SECONDS * 1e9); }
    }

    private static List<PokemonBattle> holdBattles(RaidInstance raid, PokemonBattle ownBattle, BattleHold hold) {
        List<PokemonBattle> battles = new ArrayList<>(SvRaidAccess.getBattles(raid));
        if (!battles.contains(ownBattle)) battles.add(ownBattle);
        MESSAGE_SHOWN_UNTIL.values().removeIf(shownUntil -> hold.startedAt > shownUntil);
        for (PokemonBattle battle : battles) {
            battle.dispatch((BattleDispatch) ignored -> new UntilDispatch(hold::isDone));
            MESSAGE_SHOWN_UNTIL.put(battle.getBattleId(), hold.startedAt + 30_000_000_000L);
        }
        return battles;
    }

    private static void onCheerChosen(ServerPlayer player, int kind) {
        RaidInstance raid = SvRaidAccess.getRaidOf(player);
        // When the menu opens it sends -1 to ask how many are left
        if (raid != null && SvRaidAccess.isInOurDen(raid) && kind >= ATTACK && kind <= HEAL && !MaxRaids.isInMaxRaid(player)) {
            tryCheer(player, raid, kind);
        }
        sendState(player, raid);
    }

    private static void tryCheer(ServerPlayer player, RaidInstance raid, int kind) {
        String playerName = player.getName().getString();
        boolean worked = false;
        BattleHold hold = new BattleHold();
        List<PokemonBattle> battles = List.of();
        try {
            PokemonBattle battle = BattleRegistry.getBattleByParticipatingPlayer(player);
            BattleActor actor = battle == null ? null : battle.getActor(player);
            BattlePokemon battlePokemon;
            if (actor == null || actor.getActivePokemon().isEmpty()) battlePokemon = null;
            else battlePokemon = actor.getActivePokemon().getFirst().getBattlePokemon();
            Item item = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("cobblemonraiddens", CHEER_ITEMS[kind]));
            if (battlePokemon != null && item instanceof CheerItem cheerItem) {
                battles = holdBattles(raid, battle, hold);
                cheering = true;
                worked = cheerItem.handleInteraction(player, battlePokemon, new ItemStack(item));
            }
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("{}'s {} failed in Raid Dens", playerName, CHEER_ITEMS[kind], e);
        } finally {
            cheering = false;
        }

        if (!worked) {
            hold.cancelled = true;
            for (PokemonBattle battle : battles) MESSAGE_SHOWN_UNTIL.remove(battle.getBattleId());
            return;
        }
        for (PokemonBattle battle : battles) {
            battle.broadcastChatMessage(Component.translatable("raid_den_plus.sv_raid." + MESSAGES[kind], playerName));
        }
        for (Listener listener : LISTENERS) {
            try {
                listener.onCheer(player, kind);
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.warn("A cheer listener failed", e);
            }
        }
    }

    static void sendStates() {
        for (RaidInstance raid : SvRaidAccess.getRaids()) {
            for (ServerPlayer player : SvRaidAccess.getPlayers(raid)) sendState(player, raid);
        }
    }

    private static void sendState(ServerPlayer player, @Nullable RaidInstance raid) {
        boolean hasAllies = raid != null && SvRaidAccess.getPlayers(raid).stream()
                .anyMatch(other -> !other.getUUID().equals(player.getUUID()));
        Packets.send(player, new CheersLeftPacket(raid == null ? 0 : getCheersLeft(raid, player), hasAllies));
    }

    private static int getCheersLeft(RaidInstance raid, ServerPlayer player) {
        RaidInstance.RaidPlayer raidPlayer = ((RaidInstanceAccessor) raid).raid_den_plus$getPlayerMap().get(player.getUUID());
        if (raidPlayer != null) return raidPlayer.getCheers();
        RaidBoss boss = raid.boss();
        Integer maxCheers = boss == null ? null : boss.getMaxCheers();
        if (maxCheers == null) return 0;
        return maxCheers;
    }
}
