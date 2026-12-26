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
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.dev.DevCommands;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** Sword and Shield's cheer for a knocked out raider in a Max raid. */
public final class RaidMaxCheer {
    static final int WAIT = 200;
    private static final int HIT = 58;
    private static final int WEAK = 42;
    private static final float SEEN = 2.5f;
    static final String CHEERED = "raid_den_plus.max_raid.cheered";
    static final String CHEERED_YOU = "raid_den_plus.max_raid.cheered_you";
    static final String FEEBLE = "raid_den_plus.max_raid.cheer_feeble";

    public record Menu(boolean open) implements CustomPacketPayload {
        public static final Type<Menu> TYPE = new Type<>(RaidDenPlus.id("max_raid_cheer_menu"));
        public static final StreamCodec<ByteBuf, Menu> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Menu::open, Menu::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record Press() implements CustomPacketPayload {
        public static final Type<Press> TYPE = new Type<>(RaidDenPlus.id("max_raid_cheer"));
        public static final StreamCodec<ByteBuf, Press> CODEC = StreamCodec.unit(new Press());

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record Effect(String kind, List<Integer> on) implements CustomPacketPayload {
        public static final Type<Effect> TYPE = new Type<>(RaidDenPlus.id("max_raid_cheer_effect"));
        public static final StreamCodec<ByteBuf, Effect> CODEC = StreamCodec.composite(ByteBufCodecs.stringUtf8(32), Effect::kind,
                ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(16)), Effect::on, Effect::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    private static final class Cheer {
        final ServerPlayer player;
        final CheerRoll roll;
        final boolean works;
        int ticks;

        Cheer(ServerPlayer player, CheerRoll roll, boolean works) {
            this.player = player;
            this.roll = roll;
            this.works = works;
        }
    }

    private static final class Round {
        final Set<UUID> open = new LinkedHashSet<>();
        final Set<UUID> cheers = new LinkedHashSet<>();
        final Set<UUID> waiting = new LinkedHashSet<>();
        int waited;
        @Nullable
        Cheer on;
    }

    private static final Map<RaidInstance, Round> ROUNDS = new HashMap<>();
    private static @Nullable CheerRoll next;
    private static final Set<UUID> FAINTING = new HashSet<>();

    private RaidMaxCheer() {
    }

    static void register() {
        PayloadTypeRegistry.playS2C().register(Menu.TYPE, Menu.CODEC);
        PayloadTypeRegistry.playS2C().register(Effect.TYPE, Effect.CODEC);
        PayloadTypeRegistry.playC2S().register(Press.TYPE, Press.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Press.TYPE, (payload, context) -> press(context.player()));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            ROUNDS.clear();
            FAINTING.clear();
            next = null;
        });
        devCommands();
    }

    static boolean hold(RaidInstance raid, String pool, List<BattleActor> team, boolean ready) {
        List<RaidKnockouts.Down> down = RaidKnockouts.in(raid);
        Round r = ROUNDS.get(raid);
        if (r == null) {
            if (down.isEmpty()) return false;
            ROUNDS.put(raid, r = new Round());
        }
        for (RaidKnockouts.Down each : down) {
            offer(r, each);
        }
        Set<UUID> out = new LinkedHashSet<>();
        for (RaidKnockouts.Down each : down) {
            if (each.player() != null && SvRaidTimer.reviving(each.player())) out.add(each.id);
        }
        r.open.retainAll(out);
        r.cheers.retainAll(out);
        if (!ready) {
            r.waited = 0;
            showWaits(r, down, true);
            return false;
        }
        if (!r.open.isEmpty()) {
            showWaits(r, down, true);
            if (r.waited++ < WAIT) return true;
            for (RaidKnockouts.Down each : down) {
                if (!r.open.remove(each.id)) continue;
                menu(each.player(), false);
                RaidDenPlus.LOGGER.debug("{} didn't cheer within {} s: the round goes on", name(each.player()), WAIT / 20);
            }
        }
        r.waited = 0;
        showWaits(r, down, false);
        if (r.on == null && !r.cheers.isEmpty()) {
            UUID first = r.cheers.iterator().next();
            r.cheers.remove(first);
            for (RaidKnockouts.Down each : down) {
                if (each.id.equals(first)) r.on = begin(raid, pool, each.player());
            }
        }
        if (r.on == null) return false;
        if (play(raid, pool, team, r.on)) r.on = null;
        return true;
    }

    static boolean choosing(RaidInstance raid) {
        Round r = ROUNDS.get(raid);
        return r != null && !r.open.isEmpty();
    }

    static void over(RaidInstance raid, String why) {
        Round r = ROUNDS.remove(raid);
        if (r == null) return;
        List<RaidKnockouts.Down> down = RaidKnockouts.in(raid);
        for (RaidKnockouts.Down each : down) {
            if (!r.open.contains(each.id)) continue;
            menu(each.player(), false);
            RaidDenPlus.LOGGER.debug("{}'s cheer menu closed: {}", name(each.player()), why);
        }
        showWaits(r, down, false);
    }

    private static void offer(Round r, RaidKnockouts.Down down) {
        ServerPlayer player = down.player();
        if (down.cheered || player == null || !SvRaidTimer.reviving(player) || !ServerPlayNetworking.canSend(player, Menu.TYPE)) return;
        down.cheered = true;
        if (RaidTurns.autoplays(player)) {
            r.cheers.add(down.id);
            RaidDenPlus.LOGGER.debug("{} is knocked out: the server cheers for them", name(player));
            return;
        }
        r.open.add(down.id);
        menu(player, true);
        RaidDenPlus.LOGGER.debug("{} is knocked out: cheer menu shown", name(player));
    }

    private static void press(ServerPlayer player) {
        for (Round r : ROUNDS.values()) {
            if (!r.open.remove(player.getUUID())) continue;
            r.cheers.add(player.getUUID());
            RaidDenPlus.LOGGER.debug("{} picked Cheer", name(player));
            return;
        }
        RaidDenPlus.LOGGER.debug("{} picked Cheer, but has no cheer to make now", name(player));
    }

    private static void menu(@Nullable ServerPlayer player, boolean open) {
        if (player != null && ServerPlayNetworking.canSend(player, Menu.TYPE)) ServerPlayNetworking.send(player, new Menu(open));
    }

    private static void showWaits(Round r, List<RaidKnockouts.Down> down, boolean picking) {
        for (RaidKnockouts.Down each : down) {
            boolean wait = picking && r.cheers.contains(each.id);
            if (wait ? !r.waiting.add(each.id) : !r.waiting.remove(each.id)) continue;
            ServerPlayer player = each.player();
            if (player != null && ServerPlayNetworking.canSend(player, RaidTurns.Wait.TYPE)) {
                ServerPlayNetworking.send(player, new RaidTurns.Wait(wait ? RaidTurns.Wait.PICKS : RaidTurns.Wait.NONE));
            }
        }
    }

    private static @Nullable Cheer begin(RaidInstance raid, String pool, @Nullable ServerPlayer player) {
        if (player == null) return null;
        CheerRoll roll = next;
        next = null;
        if (roll == null) {
            ThreadLocalRandom random = ThreadLocalRandom.current();
            roll = CheerRoll.of(random.nextInt(100), random.nextInt(CheerRoll.Stat.values().length));
        }
        boolean works = !roll.asked().isEmpty() && RaidShowdown.cheer(pool, roll.asked(), true) > 0;
        RaidDenPlus.LOGGER.debug("{} cheers: rolled {}{}", name(player), roll.effect(),
                works || roll.asked().isEmpty() ? "" : ", which can't do anything now");
        SvRaidCheerAnim.play(player, "knocked out in a Max raid", !works ? SvRaidCheerAnim.NO_LIGHT : switch (roll.kind()) {
            case STAT -> SvRaidCheer.ATTACK;
            case REFLECT, LIGHTSCREEN -> SvRaidCheer.DEFENCE;
            default -> SvRaidCheer.HEAL;
        });
        RaidTurns.tell(raid, Component.translatable(CHEERED, player.getName()), player, Component.translatable(CHEERED_YOU));
        return new Cheer(player, roll, works);
    }

    private static boolean play(RaidInstance raid, String pool, List<BattleActor> team, Cheer cheer) {
        int t = cheer.ticks++;
        if (!cheer.works) {
            if (t == WEAK) feeble(raid, cheer.player);
            return t >= HIT;
        }
        if (t < HIT) return false;
        int changed = RaidShowdown.cheer(pool, cheer.roll.asked(), false);
        if (changed <= 0) {
            feeble(raid, cheer.player);
            return true;
        }
        List<Integer> on = new ArrayList<>();
        Map<UUID, PokemonEntity> own = new HashMap<>();
        PokemonEntity any = null;
        for (BattleActor side : team) {
            for (ActiveBattlePokemon each : side.getActivePokemon()) {
                BattlePokemon mon = each.getBattlePokemon();
                PokemonEntity entity = mon == null || mon.getHealth() <= 0 ? null : mon.getEntity();
                if (entity == null || entity.isRemoved()) continue;
                on.add(entity.getId());
                any = entity;
                for (UUID id : side.getPlayerUUIDs()) {
                    own.put(id, entity);
                }
            }
        }
        if (any != null) {
            for (ServerPlayer player : SvRaidAccess.players(raid)) {
                RaidCam.look(player, own.getOrDefault(player.getUUID(), any), SEEN);
            }
        }
        show(raid, cheer.roll.effect(), on);
        RaidDenPlus.LOGGER.debug("{}'s cheer: {} in {} battle(s), shown on {} Pokémon", name(cheer.player), cheer.roll.effect(), changed,
                on.size());
        return true;
    }

    private static void feeble(RaidInstance raid, ServerPlayer player) {
        RaidTurns.tell(raid, Component.translatable(FEEBLE), null, null);
        for (ServerPlayer each : SvRaidAccess.players(raid)) {
            RaidCam.look(each, player, 1.6f);
        }
        show(raid, "feeble", List.of(player.getId()));
        RaidDenPlus.LOGGER.debug("{}'s cheer echoed feebly", name(player));
    }

    private static void show(RaidInstance raid, String kind, List<Integer> on) {
        for (ServerPlayer player : SvRaidAccess.players(raid)) {
            if (ServerPlayNetworking.canSend(player, Effect.TYPE)) ServerPlayNetworking.send(player, new Effect(kind, on));
        }
    }

    private static String name(@Nullable ServerPlayer player) {
        return player == null ? "Someone" : player.getName().getString();
    }

    private interface Use {
        int with(CommandSourceStack source, CheerRoll roll) throws CommandSyntaxException;
    }

    private static void devCommands() {
        DevCommands.register(dev -> {
            dev.then(Commands.literal("raidfaint")
                    .executes(c -> hit(c.getSource().getPlayerOrException(), true))
                    .then(Commands.literal("round").executes(c -> {
                        FAINTING.add(c.getSource().getPlayerOrException().getUUID());
                        return 1;
                    })));
            dev.then(Commands.literal("raidhurt").executes(c -> hit(c.getSource().getPlayerOrException(), false)));
            var cheer = Commands.literal("raidcheer");
            var show = Commands.literal("show");
            kinds(cheer, (source, roll) -> {
                next = roll;
                RaidDenPlus.LOGGER.debug("The next cheer in a Max raid: {}", roll.effect());
                return 1;
            });
            kinds(show, (source, roll) -> {
                ServerPlayer player = source.getPlayerOrException();
                RaidInstance raid = SvRaidAccess.raidOf(player);
                if (raid == null) return 0;
                Set<Integer> on = new LinkedHashSet<>();
                Entity seen = player;
                if (roll.asked().isEmpty()) {
                    on.add(player.getId());
                } else {
                    for (PokemonBattle battle : SvRaidAccess.battles(raid)) {
                        for (ActiveBattlePokemon each : battle.getSide1().getActivePokemon()) {
                            PokemonEntity entity = each.getBattlePokemon() == null ? null : each.getBattlePokemon().getEntity();
                            if (entity == null || entity.isRemoved()) continue;
                            on.add(entity.getId());
                            if (battle.getActor(player) == null) seen = entity;
                        }
                    }
                }
                RaidCam.look(player, seen, 3f);
                ServerPlayNetworking.send(player, new Effect(roll.effect(), List.copyOf(on)));
                RaidDenPlus.LOGGER.debug("Showing {} on {} of the raid, the camera on {}", roll.effect(), on.size(),
                        seen.getName().getString());
                return on.size();
            });
            cheer.then(show);
            cheer.then(Commands.literal("press").executes(c -> {
                ServerPlayer player = c.getSource().getPlayerOrException();
                press(player);
                menu(player, false);
                return 1;
            }));
            dev.then(cheer);
        });
    }

    private static void kinds(LiteralArgumentBuilder<CommandSourceStack> to, Use use) {
        for (CheerRoll.Kind kind : CheerRoll.Kind.values()) {
            var literal = Commands.literal(kind.name().toLowerCase(Locale.ROOT))
                    .executes(c -> use.with(c.getSource(), new CheerRoll(kind,
                            CheerRoll.Stat.values()[ThreadLocalRandom.current().nextInt(CheerRoll.Stat.values().length)])));
            if (kind == CheerRoll.Kind.STAT) {
                for (CheerRoll.Stat stat : CheerRoll.Stat.values()) {
                    literal.then(Commands.literal(stat.name().toLowerCase(Locale.ROOT))
                            .executes(c -> use.with(c.getSource(), new CheerRoll(kind, stat))));
                }
            }
            to.then(literal);
        }
    }

    static boolean faintsNow(RaidInstance raid) {
        boolean any = false;
        for (ServerPlayer player : FAINTING.isEmpty() ? List.<ServerPlayer>of() : SvRaidAccess.players(raid)) {
            if (FAINTING.remove(player.getUUID()) && hit(player, true) > 0) any = true;
        }
        return any;
    }

    private static int hit(ServerPlayer player, boolean faint) {
        PokemonBattle battle = BattleRegistry.getBattleByParticipatingPlayer(player);
        RaidInstance raid = battle == null ? null : RaidTurns.raidOf(battle);
        if (raid == null) return 0;
        String did;
        if (faint) {
            did = RaidShowdown.knockOut(battle.getBattleId().toString());
        } else {
            List<String> ids = new ArrayList<>();
            for (PokemonBattle each : SvRaidAccess.battles(raid)) {
                if (!each.getEnded()) ids.add(each.getBattleId().toString());
            }
            did = RaidShowdown.hurt(ids);
        }
        RaidDenPlus.LOGGER.debug("{} {}: {}", name(player),
                faint ? "knocks their own Pokémon out" : "has the raiders' Pokémon hurt and burned", did);
        return 1;
    }
}
