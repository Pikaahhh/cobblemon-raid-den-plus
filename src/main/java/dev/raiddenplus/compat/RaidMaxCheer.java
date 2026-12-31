package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.battles.ActiveBattlePokemon;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.necro.raid.dens.common.raids.RaidInstance;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.dev.DevBuild;
import dev.raiddenplus.dev.DevCommands;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public final class RaidMaxCheer {
    private static final int MENU_TICKS = 200;
    private static final int EFFECT_TICK = 58;
    private static final int FAIL_TICK = 42;

    public record Menu(boolean open) implements CustomPacketPayload {
        public static final Type<Menu> TYPE = new Type<>(RaidDenPlus.id("max_raid_cheer_menu"));
        public static final StreamCodec<ByteBuf, Menu> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, Menu::open,
                Menu::new);

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Press() implements CustomPacketPayload {
        public static final Type<Press> TYPE = new Type<>(RaidDenPlus.id("max_raid_cheer"));
        public static final StreamCodec<ByteBuf, Press> CODEC = StreamCodec.unit(new Press());

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Effect(String kind, List<Integer> entityIds) implements CustomPacketPayload {
        public static final Type<Effect> TYPE = new Type<>(RaidDenPlus.id("max_raid_cheer_effect"));
        public static final StreamCodec<ByteBuf, Effect> CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(32), Effect::kind,
                ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(16)), Effect::entityIds,
                Effect::new);

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    private static final class Cheer {
        final ServerPlayer player;
        final CheerRoll roll;
        final boolean succeeds;
        int ticks;

        Cheer(ServerPlayer player, CheerRoll roll, boolean succeeds) {
            this.player = player;
            this.roll = roll;
            this.succeeds = succeeds;
        }
    }

    private static final class Round {
        final Set<UUID> menusOpen = new LinkedHashSet<>();
        final Set<UUID> queuedCheers = new LinkedHashSet<>();
        final Set<UUID> shownWaiting = new LinkedHashSet<>();
        int menuTicks;
        @Nullable Cheer currentCheer;
    }

    private static final Map<RaidInstance, Round> ROUNDS = new HashMap<>();
    private static final Set<UUID> FAINT_NEXT_ROUND = new HashSet<>();
    private static @Nullable CheerRoll forcedRoll;

    static void register() {
        Packets.registerToClient(Menu.TYPE, Menu.CODEC);
        Packets.registerToClient(Effect.TYPE, Effect.CODEC);
        Packets.registerToServer(Press.TYPE, Press.CODEC, (payload, context) -> onCheerPressed(context.player()));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            ROUNDS.clear();
            FAINT_NEXT_ROUND.clear();
            forcedRoll = null;
        });
        devCommands();
    }

    static boolean holdTurn(RaidInstance raid, String pool, List<BattleActor> team, boolean everyoneReady) {
        List<RaidKnockouts.KnockedOutRaider> downRaiders = RaidKnockouts.getKnockedOut(raid);
        if (downRaiders.isEmpty() && !ROUNDS.containsKey(raid)) return false;

        Round round = ROUNDS.computeIfAbsent(raid, key -> new Round());
        Set<UUID> downIds = new HashSet<>();
        for (RaidKnockouts.KnockedOutRaider raider : downRaiders) {
            ServerPlayer player = raider.getPlayer();
            if (player == null || !SvRaidTimer.isReviving(player)) continue;
            downIds.add(raider.playerId);
            offerCheer(round, raider, player);
        }

        round.menusOpen.retainAll(downIds);
        round.queuedCheers.retainAll(downIds);
        if (!everyoneReady) round.menuTicks = 0;
        if (!everyoneReady || !round.menusOpen.isEmpty()) {
            updateWaitMessages(round, downRaiders, true);
            if (!everyoneReady) return false;
            if (round.menuTicks++ < MENU_TICKS) return true;
            closeMenus(round, downRaiders);
        }

        round.menuTicks = 0;
        updateWaitMessages(round, downRaiders, false);
        if (round.currentCheer == null && !round.queuedCheers.isEmpty()) {
            UUID nextId = round.queuedCheers.iterator().next();
            round.queuedCheers.remove(nextId);
            for (RaidKnockouts.KnockedOutRaider raider : downRaiders) {
                if (raider.playerId.equals(nextId)) round.currentCheer = startCheer(raid, pool, raider.getPlayer());
            }
        }

        if (round.currentCheer == null) return false;
        if (playCheer(raid, pool, team, round.currentCheer)) round.currentCheer = null;
        return true;
    }

    static boolean isAnyoneChoosing(RaidInstance raid) {
        Round round = ROUNDS.get(raid);
        return round != null && !round.menusOpen.isEmpty();
    }

    static void endCheering(RaidInstance raid, String reason) {
        Round round = ROUNDS.remove(raid);
        if (round == null) return;
        List<RaidKnockouts.KnockedOutRaider> downRaiders = RaidKnockouts.getKnockedOut(raid);
        closeMenus(round, downRaiders);
        updateWaitMessages(round, downRaiders, false);
    }

    private static void closeMenus(Round round, List<RaidKnockouts.KnockedOutRaider> downRaiders) {
        for (RaidKnockouts.KnockedOutRaider raider : downRaiders) {
            if (round.menusOpen.remove(raider.playerId)) sendMenu(raider.getPlayer(), false);
        }
    }

    private static void offerCheer(Round round, RaidKnockouts.KnockedOutRaider raider, ServerPlayer player) {
        if (raider.cheerUsed || !ServerPlayNetworking.canSend(player, Menu.TYPE)) return;
        raider.cheerUsed = true;
        if (RaidTurns.isAutoplayed(player)) round.queuedCheers.add(raider.playerId);
        else {
            round.menusOpen.add(raider.playerId);
            sendMenu(player, true);
        }
    }

    private static void onCheerPressed(ServerPlayer player) {
        for (Round round : ROUNDS.values()) {
            if (!round.menusOpen.remove(player.getUUID())) continue;
            round.queuedCheers.add(player.getUUID());
            return;
        }
    }

    private static void sendMenu(@Nullable ServerPlayer player, boolean open) {
        if (player != null) Packets.send(player, new Menu(open));
    }

    private static void updateWaitMessages(Round round, List<RaidKnockouts.KnockedOutRaider> downRaiders, boolean othersPicking) {
        for (RaidKnockouts.KnockedOutRaider raider : downRaiders) {
            boolean shouldWait = othersPicking && round.queuedCheers.contains(raider.playerId);
            boolean changed;
            if (shouldWait) changed = round.shownWaiting.add(raider.playerId);
            else changed = round.shownWaiting.remove(raider.playerId);
            ServerPlayer player = raider.getPlayer();
            if (changed && player != null) {
                Packets.send(player, new RaidTurns.Wait(shouldWait ? RaidTurns.Wait.PICKS : RaidTurns.Wait.NONE));
            }
        }
    }

    private static @Nullable Cheer startCheer(RaidInstance raid, String pool, @Nullable ServerPlayer player) {
        if (player == null) return null;

        ThreadLocalRandom random = ThreadLocalRandom.current();
        CheerRoll roll = forcedRoll;
        if (forcedRoll == null) {
            roll = CheerRoll.fromRolls(random.nextInt(100), random.nextInt(CheerRoll.Stat.values().length));
        }
        forcedRoll = null;
        boolean works = !roll.getShowdownCheer().isEmpty() && RaidShowdown.cheer(pool, roll.getShowdownCheer(), true) > 0;
        SvRaidCheerAnim.showCheer(player, !works ? SvRaidCheerAnim.NO_LIGHT : switch (roll.kind()) {
            case STAT -> SvRaidCheer.ATTACK;
            case REFLECT, LIGHTSCREEN -> SvRaidCheer.DEFENCE;
            default -> SvRaidCheer.HEAL;
        });

        RaidMessages.tellRaid(raid, Component.translatable("raid_den_plus.max_raid.cheered", player.getName()), player,
                Component.translatable("raid_den_plus.max_raid.cheered_you"));
        return new Cheer(player, roll, works);
    }

    private static boolean playCheer(RaidInstance raid, String pool, List<BattleActor> team, Cheer cheer) {
        int tick = cheer.ticks++;
        if (!cheer.succeeds) {
            if (tick == FAIL_TICK) showFeebleCheer(raid, cheer.player);
            return tick >= EFFECT_TICK;
        }
        if (tick < EFFECT_TICK) return false;
        if (RaidShowdown.cheer(pool, cheer.roll.getShowdownCheer(), false) <= 0) {
            showFeebleCheer(raid, cheer.player);
            return true;
        }

        List<Integer> entityIds = new ArrayList<>();
        Map<UUID, PokemonEntity> ownPokemon = new HashMap<>();
        PokemonEntity lastPokemon = null;
        for (BattleActor actor : team) {
            for (ActiveBattlePokemon slot : actor.getActivePokemon()) {
                BattlePokemon pokemon = slot.getBattlePokemon();
                PokemonEntity entity;
                if (pokemon == null || pokemon.getHealth() <= 0) entity = null;
                else entity = pokemon.getEntity();
                if (entity == null || entity.isRemoved()) continue;
                entityIds.add(entity.getId());
                lastPokemon = entity;
                for (UUID id : actor.getPlayerUUIDs()) ownPokemon.put(id, entity);
            }
        }

        if (lastPokemon != null) {
            for (ServerPlayer player : SvRaidAccess.getPlayers(raid)) {
                RaidCam.lookAt(player, ownPokemon.getOrDefault(player.getUUID(), lastPokemon), 2.5f);
            }
        }
        sendEffect(raid, cheer.roll.getEffectName(), entityIds);
        return true;
    }

    private static void showFeebleCheer(RaidInstance raid, ServerPlayer player) {
        RaidMessages.tellRaid(raid, Component.translatable("raid_den_plus.max_raid.cheer_feeble"), null, null);
        for (ServerPlayer viewer : SvRaidAccess.getPlayers(raid)) RaidCam.lookAt(viewer, player, 1.6f);
        sendEffect(raid, "feeble", List.of(player.getId()));
    }

    private static void sendEffect(RaidInstance raid, String kind, List<Integer> entityIds) {
        for (ServerPlayer player : SvRaidAccess.getPlayers(raid)) Packets.send(player, new Effect(kind, entityIds));
    }

    private interface CheerAction {
        int run(CommandSourceStack source, CheerRoll roll) throws CommandSyntaxException;
    }

    private static void devCommands() {
        if (DevBuild.isDevBuild()) DevCommands.register(dev -> {
            dev.then(Commands.literal("raidfaint")
                    .executes(context -> hurtPokemon(context.getSource().getPlayerOrException(), true))
                    .then(Commands.literal("round").executes(context -> {
                        FAINT_NEXT_ROUND.add(context.getSource().getPlayerOrException().getUUID());
                        return 1;
                    })));
            dev.then(Commands.literal("raidhurt").executes(context -> hurtPokemon(context.getSource().getPlayerOrException(), false)));
            dev.then(createCheerCommand("raidcheer", (source, roll) -> {
                forcedRoll = roll;
                return 1;
            }).then(createCheerCommand("show", RaidMaxCheer::showOnly)).then(Commands.literal("press").executes(context -> {
                onCheerPressed(context.getSource().getPlayerOrException());
                sendMenu(context.getSource().getPlayerOrException(), false);
                return 1;
            })));
        });
    }

    private static int showOnly(CommandSourceStack source, CheerRoll roll) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        RaidInstance raid = SvRaidAccess.getRaidOf(player);
        if (raid == null) return 0;

        Set<Integer> entityIds = new LinkedHashSet<>();
        Entity lookTarget = player;
        if (roll.getShowdownCheer().isEmpty()) entityIds.add(player.getId());
        else {
            for (PokemonBattle battle : SvRaidAccess.getBattles(raid)) {
                for (ActiveBattlePokemon slot : battle.getSide1().getActivePokemon()) {
                    PokemonEntity entity = null;
                    if (slot.getBattlePokemon() != null) entity = slot.getBattlePokemon().getEntity();
                    if (entity == null || entity.isRemoved()) continue;
                    entityIds.add(entity.getId());
                    if (battle.getActor(player) == null) lookTarget = entity;
                }
            }
        }

        RaidCam.lookAt(player, lookTarget, 3f);
        Packets.send(player, new Effect(roll.getEffectName(), List.copyOf(entityIds)));
        return entityIds.size();
    }

    private static LiteralArgumentBuilder<CommandSourceStack> createCheerCommand(String name, CheerAction action) {
        var command = Commands.literal(name);
        CheerRoll.Stat[] stats = CheerRoll.Stat.values();
        for (CheerRoll.Kind kind : CheerRoll.Kind.values()) {
            var literal = Commands.literal(kind.name().toLowerCase(Locale.ROOT))
                    .executes(context -> action.run(context.getSource(),
                    new CheerRoll(kind, stats[ThreadLocalRandom.current().nextInt(stats.length)])));
            for (CheerRoll.Stat stat : kind == CheerRoll.Kind.STAT ? stats : new CheerRoll.Stat[0]) {
                literal.then(Commands.literal(stat.name().toLowerCase(Locale.ROOT))
                        .executes(context -> action.run(context.getSource(), new CheerRoll(kind, stat))));
            }
            command.then(literal);
        }
        return command;
    }

    static boolean faintMarkedRaiders(RaidInstance raid) {
        boolean anyFainted = false;
        for (ServerPlayer player : SvRaidAccess.getPlayers(raid)) {
            if (FAINT_NEXT_ROUND.remove(player.getUUID()) && hurtPokemon(player, true) > 0) anyFainted = true;
        }
        return anyFainted;
    }

    private static int hurtPokemon(ServerPlayer player, boolean faint) {
        PokemonBattle battle = BattleRegistry.getBattleByParticipatingPlayer(player);
        RaidInstance raid = battle == null ? null : RaidTurns.getRaid(battle);
        if (raid == null) return 0;
        if (faint) RaidShowdown.knockOut(battle.getBattleId().toString());
        else RaidShowdown.hurt(SvRaidAccess.getBattles(raid).stream()
                .filter(raidBattle -> !raidBattle.getEnded()).map(raidBattle -> raidBattle.getBattleId().toString()).toList());
        return 1;
    }
}
