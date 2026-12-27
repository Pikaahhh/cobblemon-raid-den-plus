package dev.raiddenplus.compat;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.battles.ActiveBattlePokemon;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.necro.raid.dens.common.raids.RaidInstance;
import com.necro.raid.dens.common.util.IRaidBattle;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battle.BattleHold;
import dev.raiddenplus.dev.DevCommands;
import dev.raiddenplus.megafight.MegaRaids;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/** The Tera raid timer. */
public final class SvRaidTimer {
    static int seconds(int stars) {
        return stars >= 6 ? 450 : 300;
    }

    static final float REVIVE = 5f;
    static final float REVIVE_MAX = 30f;
    static final float WARN = 0.1f;
    static final int FALLBACK_TURN_TICKS = 50;
    static final int REJOIN_HOLD = 100;
    static final int REJOIN_PLAYING = 300;
    private static final int START_OVER = 20;
    public static final String WARN_LINE = "raid_den_plus.raid.time_warning";
    private static final Set<Object> WARNED = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Map<UUID, Integer> FAINTS = new HashMap<>();
    static final int LEAVE_WAIT = 90;
    public static final String LINE = "raid_den_plus.raid.out_of_time";

    public record OutOfTime(Component boss, int bossId, double x, double y, double z) implements CustomPacketPayload {
        public static final Type<OutOfTime> TYPE = new Type<>(RaidDenPlus.id("sv_raid_out_of_time"));
        public static final StreamCodec<RegistryFriendlyByteBuf, OutOfTime> CODEC = StreamCodec.composite(
                ComponentSerialization.STREAM_CODEC, OutOfTime::boss, ByteBufCodecs.VAR_INT, OutOfTime::bossId, ByteBufCodecs.DOUBLE,
                OutOfTime::x, ByteBufCodecs.DOUBLE, OutOfTime::y, ByteBufCodecs.DOUBLE, OutOfTime::z, OutOfTime::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record Home() implements CustomPacketPayload {
        public static final Type<Home> TYPE = new Type<>(RaidDenPlus.id("sv_raid_home"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Home> CODEC = StreamCodec.unit(new Home());

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record Run() implements CustomPacketPayload {
        public static final Type<Run> TYPE = new Type<>(RaidDenPlus.id("sv_raid_run"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Run> CODEC = StreamCodec.unit(new Run());

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record RunAnswer(boolean go) implements CustomPacketPayload {
        public static final Type<RunAnswer> TYPE = new Type<>(RaidDenPlus.id("sv_raid_run_answer"));
        public static final StreamCodec<RegistryFriendlyByteBuf, RunAnswer> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, RunAnswer::go,
                RunAnswer::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    private static final class Out {
        final RaidInstance raid;
        final Set<UUID> waiting = new LinkedHashSet<>();
        final long until;

        Out(RaidInstance raid, long until) {
            this.raid = raid;
            this.until = until;
        }
    }

    private record Revive(RaidInstance raid, @Nullable UUID pokemon, long due, int tries) {
    }

    private static final int MOST_TRIES = 8;

    private static final class MaxWait {
        final RaidInstance raid;
        final int back;
        int shown = -1;
        long stall = -1;

        MaxWait(RaidInstance raid, int back) {
            this.raid = raid;
            this.back = back;
        }
    }

    private static final Map<UUID, MaxWait> MAX_WAIT = new HashMap<>();

    private static final class Rejoin {
        final RaidInstance raid;
        final long until, last;
        boolean told;

        Rejoin(RaidInstance raid, long from) {
            this.raid = raid;
            this.until = from + REJOIN_HOLD;
            this.last = from + REJOIN_PLAYING;
        }
    }

    private static final Map<UUID, Rejoin> REJOINING = new HashMap<>();

    private static final Map<RaidInstance, Out> OUT = new IdentityHashMap<>();
    private static final Map<UUID, Revive> REVIVING = new HashMap<>();
    private static final Set<UUID> HELD = new LinkedHashSet<>();
    private static final Map<UUID, RaidInstance> STRANDED = new HashMap<>();

    private record Fainted(UUID pokemon, int level, PokemonBattle battle) {
    }

    private static final Map<UUID, Fainted> FAINTED = new HashMap<>();
    private static @Nullable Object releasing;
    private static boolean quiet;
    private static long now;
    private static @Nullable MinecraftServer server;

    private SvRaidTimer() {
    }

    static void register() {
        ServerLifecycleEvents.SERVER_STOPPED.register(stopped -> clear());
        RaidKnockouts.register();
        PayloadTypeRegistry.playS2C().register(OutOfTime.TYPE, OutOfTime.CODEC);
        PayloadTypeRegistry.playC2S().register(Home.TYPE, Home.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Home.TYPE, (payload, context) -> home(context.player()));
        PayloadTypeRegistry.playC2S().register(Run.TYPE, Run.CODEC);
        PayloadTypeRegistry.playS2C().register(RunAnswer.TYPE, RunAnswer.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Run.TYPE, (payload, context) -> giveUp(context.player()));
        DevCommands.register(dev -> dev.then(Commands.literal("raidrun").executes(c -> {
            ServerPlayNetworking.send(c.getSource().getPlayerOrException(), new RunAnswer(true));
            return 1;
        }))
                .then(Commands.literal("raidstrand")
                        .executes(c -> strand(c.getSource().getPlayerOrException(), false))
                        .then(Commands.literal("lost").executes(c -> strand(c.getSource().getPlayerOrException(), true))))
                .then(Commands.literal("raidtimer")
                        .executes(c -> command(c.getSource(), -1))
                        .then(Commands.argument("seconds", IntegerArgumentType.integer(0, 3600))
                                .executes(c -> command(c.getSource(), IntegerArgumentType.getInteger(c, "seconds"))))));
    }

    private static void clear() {
        WARNED.clear();
        FAINTS.clear();
        MAX_WAIT.clear();
        REJOINING.clear();
        OUT.clear();
        REVIVING.clear();
        HELD.clear();
        STRANDED.clear();
        FAINTED.clear();
        RaidKnockouts.clear();
        releasing = null;
        quiet = false;
        server = null;
    }

    private static int strand(ServerPlayer player, boolean lost) {
        RaidInstance raid = SvRaidAccess.raidOf(player);
        PokemonBattle battle = BattleRegistry.getBattleByParticipatingPlayer(player);
        if (raid == null || battle == null) return 0;
        raid.getBattles().remove(battle);
        ((IRaidBattle) battle).crd_setRaidSession(null);
        battle.getDispatches().clear();
        if (!battle.getEnded()) battle.stop();
        if (lost) raid.session().failedPlayers().add(player.getUUID());
        RaidDenPlus.LOGGER.debug("{} left with no battle{}", player.getName().getString(), lost ? ", counted out" : "");
        return 1;
    }

    private static int command(CommandSourceStack source, int seconds) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        RaidInstance raid = SvRaidAccess.raidOf(player);
        if (raid == null || !SvRaidAccess.active(raid)) {
            source.sendFailure(Component.literal("You aren't in a raid"));
            return 0;
        }
        if (seconds >= 0) {
            if (SvRaidAccess.maxTime(raid) <= 0) SvRaidAccess.initTimer(raid, Math.max(1, seconds));
            SvRaidAccess.setTime(raid, seconds * 20);
            RaidDenPlus.LOGGER.debug("{} set the time left to {} s", player.getName().getString(), seconds);
        }
        int left = SvRaidAccess.time(raid);
        int max = SvRaidAccess.maxTime(raid);
        source.sendSuccess(
                () -> Component.literal(
                        Math.max(0, left) / 20 + " of " + max / 20 + " s left" + (SvRaidAccess.ours(raid) ? "" : " (not one of our dens)")),
                false);
        return 1;
    }

    public static void battleAdded(RaidInstance raid) {
        if (!SvRaidAccess.ours(raid) || SvRaidAccess.maxTime(raid) > 0) return;
        int stars = SvRaidWin.raidStars(raid);
        int seconds = seconds(stars);
        SvRaidAccess.initTimer(raid, seconds);
        WARNED.remove(raid);
        for (ServerPlayer player : SvRaidAccess.players(raid)) {
            FAINTS.remove(player.getUUID());
        }
        RaidDenPlus.LOGGER.debug("Raid timer started: {} s ({} stars)", seconds, stars);
    }

    public static void leaving(RaidInstance raid, ServerPlayer player, @Nullable PokemonBattle battle, boolean ignoreLives) {
        FAINTED.remove(player.getUUID());
        if (ignoreLives || battle == null || !SvRaidAccess.ours(raid) && !MegaRaids.revives(raid)) return;
        BattleActor actor = battle.getActor(player);
        if (actor == null) return;
        for (BattlePokemon each : actor.getPokemonList()) {
            if (each.getHealth() <= 0) {
                FAINTED.put(player.getUUID(),
                        new Fainted(each.getOriginalPokemon().getUuid(), each.getOriginalPokemon().getLevel(), battle));
                return;
            }
        }
    }

    public static boolean knockedOut(RaidInstance raid, UUID player) {
        Fainted fainted = FAINTED.remove(player);
        boolean mega = MegaRaids.revives(raid);
        if (fainted == null || !SvRaidAccess.ours(raid) && !mega || OUT.containsKey(raid) || SvRaidAccess.finished(raid)) return false;
        if (!mega && SvRaidAccess.maxTime(raid) <= 0 || SvRaidAccess.hp(raid) <= 0) return false;
        boolean max = MaxRaids.isMax(raid);
        boolean storm = max || mega;
        if (max) MaxStorm.fainted(raid);
        int off = storm ? 0 : fainted.level() * 20;
        int left = SvRaidAccess.time(raid) - off;
        if (!storm) SvRaidAccess.setTime(raid, left);
        int before = FAINTS.merge(player, 1, Integer::sum) - 1;
        ServerPlayer who = server == null ? null : server.getPlayerList().getPlayer(player);
        RaidKnockouts.down(who, raid, fainted.battle(), true);
        if (storm) {
            int back = MaxStorm.back(raid);
            MAX_WAIT.put(player, new MaxWait(raid, back));
            REVIVING.put(player, new Revive(raid, fainted.pokemon(), Long.MAX_VALUE, 0));
            HELD.add(player);
            RaidDenPlus.LOGGER.debug("A Pokémon of {} fainted (Lv. {}, faint {}) {} turn {} of the raid: back in {} turn(s)", name(player),
                    fainted.level(), before + 1, RaidTurns.sharing(raid) && !RaidTurns.playing(raid) ? "before" : "in",
                    MaxStorm.turns(raid) + 1, back - MaxStorm.passed(raid));
            return true;
        }
        float back = Math.min(REVIVE_MAX, REVIVE * (1 + before));
        REVIVING.put(player, new Revive(raid, fainted.pokemon(), now + Math.round(back * 20), 0));
        HELD.add(player);
        if (who != null) {
            SvRaidFx.play(who, SvRaidFx.REVIVE, null, who.position(), "normal", Component.empty(), Math.round(back));
        }
        RaidDenPlus.LOGGER.debug("A Pokémon of {} fainted (Lv. {}, faint {}): {} s off, {} s left; back in {} s", name(player),
                fainted.level(), before + 1, off / 20, Math.max(0, left) / 20, back);
        return true;
    }

    private static void warn() {
        for (RaidInstance raid : SvRaidAccess.raids()) {
            if (WARNED.contains(raid) || MaxRaids.isMax(raid) || !SvRaidAccess.ours(raid) || OUT.containsKey(raid)
                    || !SvRaidAccess.active(raid))
                continue;
            int max = SvRaidAccess.maxTime(raid);
            int left = SvRaidAccess.time(raid);
            if (max <= 0 || left <= 0 || left > max * WARN) continue;
            WARNED.add(raid);
            for (PokemonBattle battle : SvRaidAccess.battles(raid)) {
                battle.broadcastChatMessage(Component.translatable(WARN_LINE));
            }
            RaidKnockouts.say(raid, Component.translatable(WARN_LINE));
            RaidDenPlus.LOGGER.debug("{} s left of {}: the warning line", left / 20, max / 20);
        }
    }

    public static boolean holdStop(RaidInstance raid, boolean success) {
        if (raid != releasing && SvRaidAccess.finished(raid) && SvRaidAccess.ours(raid)) return true;
        if (raid == releasing || success || !SvRaidAccess.ours(raid)) return false;
        if (OUT.containsKey(raid)) return true;
        if (SvRaidAccess.hp(raid) <= 0) return true;
        return SvRaidAccess.maxTime(raid) > 0 && SvRaidAccess.time(raid) <= 0 && start(raid);
    }

    public static boolean quiet() {
        return quiet;
    }

    public static boolean outOfTime(RaidInstance raid) {
        return OUT.containsKey(raid);
    }

    public static boolean reviving(ServerPlayer player) {
        return REVIVING.containsKey(player.getUUID());
    }

    static @Nullable RaidInstance raidOf(ServerPlayer player) {
        RaidInstance duel = MegaRaids.duelOf(player);
        return duel != null ? duel : SvRaidAccess.raidOf(player);
    }

    static @Nullable ServerPlayer downIn(RaidInstance raid, UUID host) {
        if (REVIVING.isEmpty() || server == null || OUT.containsKey(raid)) return null;
        ServerPlayer pick = null;
        for (Map.Entry<UUID, Revive> each : REVIVING.entrySet()) {
            if (each.getValue().raid() != raid) continue;
            ServerPlayer player = server.getPlayerList().getPlayer(each.getKey());
            if (player == null || player.isRemoved()) continue;
            if (player.getUUID().equals(host)) return player;
            if (pick == null) pick = player;
        }
        return pick;
    }

    static boolean goesOn(ServerPlayer player) {
        RaidInstance raid = SvRaidAccess.raidOf(player);
        return raid != null && SvRaidAccess.ours(raid) && SvRaidAccess.active(raid) && !SvRaidAccess.finished(raid)
                && !OUT.containsKey(raid) && SvRaidAccess.hp(raid) > 0;
    }

    private static boolean start(RaidInstance raid) {
        PokemonEntity boss = SvRaidAccess.boss(raid);
        if (boss == null) return false;
        Out out = new Out(raid, now + LEAVE_WAIT * 20L);
        OUT.put(raid, out);
        Set<ServerPlayer> everyone = new LinkedHashSet<>(SvRaidAccess.players(raid));
        everyone.addAll(boss.level().getEntitiesOfClass(ServerPlayer.class, boss.getBoundingBox().inflate(64)));
        for (PokemonBattle battle : SvRaidAccess.battles(raid)) {
            if (!battle.getEnded()) battle.stop();
        }
        Component name = boss.getPokemon().getSpecies().getTranslatedName();
        for (ServerPlayer player : everyone) {
            if (player.hasDisconnected() || player.level() != boss.level()) continue;
            Revive waiting = REVIVING.remove(player.getUUID());
            MAX_WAIT.remove(player.getUUID());
            if (waiting != null) heal(player, waiting.pokemon());
            out.waiting.add(player.getUUID());
            RaidKnockouts.free(player, "out of time");
            ServerPlayNetworking.send(player, new OutOfTime(name, boss.getId(), boss.getX(), boss.getY(), boss.getZ()));
        }
        RaidDenPlus.LOGGER.debug("Out of time against {}: battles stopped, {} player(s) told: {}", name.getString(), out.waiting.size(),
                everyone.stream().map(p -> p.getName().getString()).toList());
        if (out.waiting.isEmpty()) release(out);
        return true;
    }

    private static void home(ServerPlayer player) {
        for (Out out : List.copyOf(OUT.values())) {
            if (!out.waiting.remove(player.getUUID())) continue;
            RaidDenPlus.LOGGER.debug("{} read the line: back where they stood", player.getName().getString());
            if (out.waiting.isEmpty()) release(out);
            sendBack(player);
            return;
        }
    }

    private static void giveUp(ServerPlayer player) {
        if (MegaRaids.run(player)) return;
        String who = player.getName().getString();
        RaidInstance raid = SvRaidAccess.raidOf(player);
        String no = null;
        if (raid == null || !SvRaidAccess.active(raid) || !SvRaidAccess.ours(raid)) {
            no = "they're in no raid of ours that's on";
        } else if (OUT.containsKey(raid)) {
            no = "it's out of time already";
        } else if (SvRaidAccess.hp(raid) <= 0) {
            no = "the boss is beaten";
        } else if (SvRaidAccess.players(raid).stream().anyMatch(p -> !p.getUUID().equals(player.getUUID()))) {
            no = "other players are in it";
        }
        if (no != null) {
            RaidDenPlus.LOGGER.debug("{} can't give up: {}", who, no);
            ServerPlayNetworking.send(player, new RunAnswer(false));
            return;
        }
        Out out = new Out(raid, now);
        OUT.put(raid, out);
        List<UUID> down = new ArrayList<>();
        Revive waiting = REVIVING.remove(player.getUUID());
        MAX_WAIT.remove(player.getUUID());
        if (waiting != null && waiting.pokemon() != null) down.add(waiting.pokemon());
        for (PokemonBattle battle : SvRaidAccess.battles(raid)) {
            BattleActor actor = battle.getActor(player);
            if (actor != null) {
                for (BattlePokemon each : actor.getPokemonList()) {
                    if (each.getHealth() <= 0) down.add(each.getOriginalPokemon().getUuid());
                }
            }
            if (!battle.getEnded()) battle.stop();
        }
        FAINTED.remove(player.getUUID());
        RaidKnockouts.free(player, "they gave up");
        for (Pokemon pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) {
            PokemonEntity there = pokemon == null ? null : pokemon.getEntity();
            if (there != null && !there.isRemoved()) pokemon.recall();
        }
        SvRaidHelpers.quietRecall(player.getUUID());
        for (UUID id : down) {
            heal(player, id);
        }
        release(out);
        sendBack(player);
        RaidDenPlus.LOGGER.debug("{} gave up: back where they stood", who);
    }

    static void failedStart(ServerPlayer player) {
        if (MegaRaids.duelFailed(player)) return;
        player.displayClientMessage(Component.translatable("raid_den_plus.raid_lobby.start_failed"), true);
        RaidInstance raid = SvRaidAccess.raidOf(player);
        boolean alone = raid != null && SvRaidAccess.players(raid).stream().noneMatch(p -> !p.getUUID().equals(player.getUUID()));
        RaidDenPlus.LOGGER.debug("{}'s battle couldn't start: sent home ({})", player.getName().getString(),
                alone ? "the raid given up" : "the others stay");
        if (alone) {
            ServerPlayNetworking.send(player, new RunAnswer(true));
        } else {
            MinecraftServer s = player.level().getServer();
            s.tell(new TickTask(s.getTickCount(), () -> sendBack(player)));
        }
    }

    static boolean busy(ServerPlayer player, RaidInstance raid) {
        return BattleRegistry.getBattleByParticipatingPlayer(player) != null || reviving(player) || outOfTime(raid);
    }

    static void stranded(ServerPlayer player, RaidInstance raid, boolean on) {
        String who = player.getName().getString();
        if (on && STRANDED.put(player.getUUID(), raid) != raid) {
            RaidDenPlus.LOGGER.warn("{} was left in a raid with no battle, starting one", who);
            REVIVING.put(player.getUUID(), new Revive(raid, null, now, 0));
            HELD.add(player.getUUID());
            return;
        }
        STRANDED.remove(player.getUUID());
        RaidDenPlus.LOGGER.warn("{} was left in a raid {}, sending them home", who, on ? "with no battle" : "that is over for them");
        boolean alone = SvRaidAccess.players(raid).stream().allMatch(p -> p.getUUID().equals(player.getUUID()));
        if (alone && SvRaidAccess.active(raid)) giveUp(player);
        if (SvRaidReturn.inRaid(player.level())) {
            BattleHold.unlock(player);
            HELD.remove(player.getUUID());
            SvRaidAccess.takeOut(player);
        }
    }

    private static void sendBack(ServerPlayer player) {
        RaidKnockouts.free(player, "sent home");
        if (!player.level().dimension().location().toString().equals("cobblemonraiddens:raid_dimension")) return;
        BattleHold.unlock(player);
        HELD.remove(player.getUUID());
        SvRaidAccess.returnHome(player);
    }

    private static void release(Out out) {
        OUT.remove(out.raid);
        if (!SvRaidAccess.active(out.raid)) return;
        releasing = out.raid;
        quiet = true;
        try {
            SvRaidAccess.stopRaid(out.raid, false);
        } finally {
            quiet = false;
            releasing = null;
        }
        RaidDenPlus.LOGGER.debug("Raid Dens' failure run, the raid is over");
    }

    static void tick(MinecraftServer server, long tick) {
        now = tick;
        SvRaidTimer.server = server;
        if (tick % 10 == 0) warn();
        for (Out out : List.copyOf(OUT.values())) {
            out.waiting.removeIf(id -> server.getPlayerList().getPlayer(id) == null);
            if (now >= out.until && !out.waiting.isEmpty()) {
                List<ServerPlayer> late = new ArrayList<>();
                for (UUID id : out.waiting) {
                    ServerPlayer player = server.getPlayerList().getPlayer(id);
                    if (player != null) late.add(player);
                }
                out.waiting.clear();
                RaidDenPlus.LOGGER.debug("{} s gone: sending the rest back ({})", LEAVE_WAIT,
                        late.stream().map(p -> p.getName().getString()).toList());
                release(out);
                late.forEach(SvRaidTimer::sendBack);
            } else if (out.waiting.isEmpty()) {
                release(out);
            }
        }
        MAX_WAIT.keySet().retainAll(REVIVING.keySet());
        REJOINING.values().removeIf(r -> now > r.last + 20);
        if (!REVIVING.isEmpty()) {
            for (Map.Entry<UUID, Revive> each : List.copyOf(REVIVING.entrySet())) {
                Revive revive = each.getValue();
                ServerPlayer player = server.getPlayerList().getPlayer(each.getKey());
                if (player == null) {
                    REVIVING.remove(each.getKey());
                    MAX_WAIT.remove(each.getKey());
                    continue;
                }
                boolean on = SvRaidAccess.active(revive.raid()) && !OUT.containsKey(revive.raid()) && raidOf(player) == revive.raid();
                MaxWait wait = MAX_WAIT.get(each.getKey());
                if (on && (wait != null ? !maxDue(player, wait) : now < revive.due())) continue;
                if (on && SvRaidAccess.hp(revive.raid()) <= 0) continue;
                REVIVING.remove(each.getKey());
                if (wait != null) {
                    MAX_WAIT.remove(each.getKey());
                    if (!on) {
                        RaidDenPlus.LOGGER.debug("{}'s revival dropped: the raid is over", player.getName().getString());
                    }
                }
                Pokemon healed = heal(player, revive.pokemon());
                if (!on) continue;
                PokemonEntity boss = SvRaidAccess.boss(revive.raid());
                if (boss == null || player.level() != boss.level() || BattleRegistry.getBattleByParticipatingPlayer(player) != null)
                    continue;
                Pokemon lead = healed;
                if (lead == null) {
                    for (Pokemon pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) {
                        if (pokemon != null && !pokemon.isFainted() && !LevelCap.above(pokemon)) {
                            lead = pokemon;
                            break;
                        }
                    }
                }
                if (lead == null) {
                    failedStart(player);
                    continue;
                }
                BattleHold.lock(player);
                HELD.add(player.getUUID());
                if (revive.tries() == 0) {
                    SvRaidFx.play(player, SvRaidFx.RESEND, null, boss.position(), "normal", lead.getSpecies().getTranslatedName(), 0);
                }
                boolean again = SvRaidIntro.resume(player, boss, lead);
                if (again && RaidTurns.takesTurns(revive.raid())) REJOINING.put(each.getKey(), new Rejoin(revive.raid(), now));
                if (!again && revive.tries() < MOST_TRIES) {
                    REVIVING.put(each.getKey(), new Revive(revive.raid(), lead.getUuid(), now + 20, revive.tries() + 1));
                } else if (!again) {
                    failedStart(player);
                }
                RaidDenPlus.LOGGER.debug("{}'s {} is back up: battle {}", player.getName().getString(), lead.getSpecies().getName(),
                        again ? "started again"
                                : revive.tries() < MOST_TRIES ? "refused by Raid Dens, asked again in a second"
                                        : "refused by Raid Dens: sent home");
            }
        }
        if (!HELD.isEmpty()) {
            HELD.removeIf(id -> {
                ServerPlayer player = server.getPlayerList().getPlayer(id);
                if (player == null) return true;
                boolean inDen = (SvRaidDens.isOurs(player.level(), player.position()) || MegaRaids.duelling(player))
                        && player.level().dimension().location().toString().equals("cobblemonraiddens:raid_dimension");
                if (inDen && (REVIVING.containsKey(id) || BattleRegistry.getBattleByParticipatingPlayer(player) != null)) {
                    BattleHold.lock(player);
                    return false;
                }
                BattleHold.unlock(player);
                return true;
            });
        }
    }

    private static boolean maxDue(ServerPlayer player, MaxWait wait) {
        String who = player.getName().getString();
        if (otherBattle(wait.raid, player)) {
            if (wait.stall >= 0) {
                wait.stall = -1;
                RaidDenPlus.LOGGER.debug("{}: another battle of the raid is on, its turns count again", who);
            }
        } else if (wait.stall < 0) {
            wait.stall = now;
            RaidDenPlus.LOGGER.debug("{}: no other battle on in the raid, so its turns can't pass: one turn each {} s instead", who,
                    FALLBACK_TURN_TICKS / 20f);
        } else if (now - wait.stall >= FALLBACK_TURN_TICKS) {
            wait.stall = now;
            MaxStorm.standIn(wait.raid, "nobody is up");
        }
        int raidTurns = MaxStorm.turns(wait.raid);
        int gone = MaxStorm.passed(wait.raid);
        int left = Math.max(0, wait.back - gone);
        if (left != wait.shown) {
            wait.shown = left;
            if (left > 0) {
                RaidDenPlus.LOGGER.debug("{}: {} {} until revival (raid turns gone {}, {} stood in for)", who, left,
                        left == 1 ? "turn" : "turns", raidTurns, gone - raidTurns);
            } else {
                RaidDenPlus.LOGGER.debug("{}: back up for turn {} (raid turns gone {}, {} stood in for)", who, raidTurns + 1, raidTurns,
                        gone - raidTurns);
            }
        }
        return left <= 0;
    }

    static boolean missesTurn(ServerPlayer player) {
        MaxWait wait = MAX_WAIT.get(player.getUUID());
        return wait != null && MaxStorm.passed(wait.raid) < wait.back;
    }

    private static boolean otherBattle(RaidInstance raid, ServerPlayer player) {
        if (SvRaidHelpers.joining(raid)) return true;
        for (PokemonBattle battle : SvRaidAccess.battles(raid)) {
            if (!battle.getEnded() && battle.getActor(player) == null && (!SvRaidHelpers.helps(battle) || RaidTurns.shared(battle)))
                return true;
        }
        return false;
    }

    static boolean rejoining(RaidInstance raid, Set<UUID> seated) {
        if (REJOINING.isEmpty()) return false;
        boolean hold = false;
        for (Iterator<Map.Entry<UUID, Rejoin>> it = REJOINING.entrySet().iterator(); it.hasNext();) {
            Map.Entry<UUID, Rejoin> each = it.next();
            Rejoin r = each.getValue();
            if (r.raid != raid) continue;
            if (seated.contains(each.getKey())) {
                it.remove();
                RaidDenPlus.LOGGER.debug("{}'s new battle joined the shared round", name(each.getKey()));
                continue;
            }
            if (now > r.until && (now > r.last || !starting(each.getKey()))) {
                it.remove();
                RaidDenPlus.LOGGER.debug("{}'s new battle didn't join the shared round within {} s: the round goes on without it",
                        name(each.getKey()), (now - r.until + REJOIN_HOLD) / 20);
                continue;
            }
            if (!r.told) {
                r.told = true;
                RaidDenPlus.LOGGER.debug("The round waits for {}'s new battle to join", name(each.getKey()));
            }
            hold = true;
        }
        return hold;
    }

    private static boolean starting(UUID id) {
        PokemonBattle battle = BattleRegistry.getBattleByParticipatingPlayerId(id);
        return battle != null && !battle.getEnded() && (!battle.getDispatches().isEmpty() || !battle.getDispatchResult().canProceed());
    }

    static void startOver(ServerPlayer player, RaidInstance raid, PokemonBattle battle, String why) {
        UUID id = player.getUUID();
        if (REVIVING.containsKey(id)) return;
        BattleActor actor = battle.getActor(player);
        UUID lead = null;
        if (actor != null) {
            for (ActiveBattlePokemon each : actor.getActivePokemon()) {
                if (each.getBattlePokemon() != null) lead = each.getBattlePokemon().getOriginalPokemon().getUuid();
            }
            if (lead == null && !actor.getPokemonList().isEmpty()) lead = actor.getPokemonList().getFirst().getOriginalPokemon().getUuid();
        }
        RaidDenPlus.LOGGER.warn("Restarting {}'s raid battle: {}", player.getName().getString(), why);
        RaidKnockouts.down(player, raid, battle, false);
        raid.getBattles().remove(battle);
        ((IRaidBattle) battle).crd_setRaidSession(null);
        try {
            battle.getDispatches().clear();
            if (!battle.getEnded()) battle.stop();
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't stop {}'s raid battle cleanly", player.getName().getString(), e);
        }
        for (Pokemon pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) {
            PokemonEntity there = pokemon == null ? null : pokemon.getEntity();
            if (there != null && !there.isRemoved()) pokemon.recall();
        }
        FAINTED.remove(id);
        REVIVING.put(id, new Revive(raid, lead, now + START_OVER, 0));
        HELD.add(id);
        BattleHold.lock(player);
        if (MaxRaids.isMax(raid)) REJOINING.put(id, new Rejoin(raid, now + START_OVER));
    }

    private static @Nullable Pokemon heal(ServerPlayer player, @Nullable UUID id) {
        if (id == null) return null;
        for (Pokemon pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) {
            if (pokemon != null && pokemon.getUuid().equals(id)) {
                if (pokemon.isFainted()) pokemon.heal();
                return pokemon;
            }
        }
        return null;
    }

    private static String name(UUID id) {
        ServerPlayer player = server == null ? null : server.getPlayerList().getPlayer(id);
        return player == null ? id.toString() : player.getName().getString();
    }
}
