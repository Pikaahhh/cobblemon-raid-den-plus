package dev.raiddenplus.compat;

import com.cobblemon.mod.common.*;
import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.pokeball.catching.CaptureContext;
import com.cobblemon.mod.common.api.types.tera.TeraTypes;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.entity.pokeball.EmptyPokeBallEntity;
import com.cobblemon.mod.common.entity.pokeball.EmptyPokeBallEntity.CaptureState;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.platform.events.PlatformEvents;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.necro.raid.dens.common.data.raid.RaidBoss;
import com.necro.raid.dens.common.raids.RaidInstance;
import com.necro.raid.dens.common.util.*;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battle.BattleHold;
import dev.raiddenplus.dev.DevBuild;
import dev.raiddenplus.dev.DevCommands;
import dev.raiddenplus.megafight.MegaRaids;
import dev.raiddenplus.megafight.RogueMark;
import dev.raiddenplus.solo.SoloEntities;
import kotlin.Unit;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public final class SvRaidWin {
    static final String COPY_KEY = "sv_raid_win";
    static final String RAID_DIMENSION = "cobblemonraiddens:raid_dimension";
    private static final int BEATEN_TICKS = 112;
    private static final int BEATEN_SWAP_TICKS = 28;
    private static final int NO_CATCH_POOF_TICKS = 33;
    private static final int NO_CATCH_TICKS = 74;
    private static final int ASK_DELAY_TICKS = 30;
    private static final int POOF_TO_REWARDS_TICKS = 40;
    private static final int MAX_BATTLE_TICKS = 100;
    private static final int SAFE_READING_TICKS = 1200;
    private static final int THROW_DELAY_TICKS = 10;
    private static final int NO_BALLS_ASK_AGAIN_TICKS = 20;
    private static final int MAX_CATCH_TICKS = 300;
    private static final double MAX_HOME_DISTANCE = 24;

    public record CatchPacket(boolean canThrow) implements CustomPacketPayload {
        public static final Type<CatchPacket> TYPE = new Type<>(RaidDenPlus.id("sv_raid_catch"));
        public static final StreamCodec<RegistryFriendlyByteBuf, CatchPacket> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, CatchPacket::canThrow,
                CatchPacket::new);

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Rewards(Component name, int stars, String tera, List<RewardItem> items, boolean preview, boolean caught, String species,
            List<String> aspects) implements CustomPacketPayload {
        public static final Type<Rewards> TYPE = new Type<>(RaidDenPlus.id("sv_raid_rewards"));
        static final StreamCodec<RegistryFriendlyByteBuf, List<RewardItem>> ITEMS = RewardItem.STREAM_CODEC
                .apply(ByteBufCodecs.list());
        public static final StreamCodec<RegistryFriendlyByteBuf, Rewards> CODEC = StreamCodec.of((buf, rewards) -> {
            ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buf, rewards.name);
            buf.writeVarInt(rewards.stars).writeUtf(rewards.tera);
            ITEMS.encode(buf, rewards.items);
            buf.writeBoolean(rewards.preview).writeBoolean(rewards.caught).writeUtf(rewards.species);
            buf.writeCollection(rewards.aspects, FriendlyByteBuf::writeUtf);
        }, buf -> new Rewards(ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buf), buf.readVarInt(), buf.readUtf(), ITEMS.decode(buf),
                buf.readBoolean(), buf.readBoolean(), buf.readUtf(), buf.readList(FriendlyByteBuf::readUtf)));

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record NextPacket() implements CustomPacketPayload {
        public static final Type<NextPacket> TYPE = new Type<>(RaidDenPlus.id("sv_raid_next"));
        public static final StreamCodec<FriendlyByteBuf, NextPacket> CODEC = StreamCodec.unit(new NextPacket());

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public interface CustomWinScene {
        String getTypeCard();
        boolean isCopyDue();
        boolean isBossSwapDue();
        boolean isAskDue(ServerPlayer player);
        void startLeaving(ServerPlayer player);
        int getFadeTicks();
        boolean isHomeDue(ServerPlayer player);
        void onArrivedHome(ServerPlayer player);
        boolean isStoneDue(ServerPlayer player);
        boolean areRewardsDue(ServerPlayer player);
        @Nullable String getStone();
        Component getBossName();
        void sendHome(ServerPlayer player);
        void onPlayerLeft(ServerPlayer player);
    }

    enum Stage { WAIT, ASK, CATCH, BALL, CAUGHT, POOF, LEAVING, HOME, REWARDS }

    static final class Win {
        final UUID player;
        final RaidBoss raidBoss;
        final PokemonEntity boss;
        final Component name;
        final int stars;
        final String tera;
        final String type;
        final boolean isHost;
        final boolean isMax;
        final @Nullable Pokemon reward;
        final @Nullable CustomWinScene outside;
        ServerLevel level;
        @Nullable PokemonEntity copy; // A copy of the boss that only they can see
        @Nullable EmptyPokeBallEntity ball;
        Stage stage = Stage.WAIT;
        long stageTime = tick;
        long battleEndedAt = -1;
        long askAgainAt = -1;
        long poofAt = -1;
        long catchStartedAt;
        long sceneEndsAt;
        long rewardsShownAt;
        int flightTicksLeft;
        boolean begun;
        boolean copyCreated;
        boolean bossHidden;
        boolean keepsTeraLook;
        boolean isCaught;
        boolean recalled;
        boolean isHome;
        boolean rewardsGiven;
        boolean pokemonGiven;
        boolean expGiven;
        boolean stoneOffered;
        boolean stoneInHand;
        boolean looksLikeBoss;
        boolean heldItemVisible;
        float ownScale;
        Set<String> ownAspects = Set.of();
        Vec3 homePos = Vec3.ZERO;

        Win(ServerPlayer player, RaidBoss raidBoss, PokemonEntity boss, String tera, @Nullable Pokemon reward, boolean isHost,
                @Nullable CustomWinScene outside) {
            this.player = player.getUUID();
            this.raidBoss = raidBoss;
            this.boss = boss;
            this.tera = tera;
            this.reward = reward;
            this.isHost = isHost;
            this.outside = outside;
            level = (ServerLevel) boss.level();
            name = boss.getPokemon().getSpecies().getTranslatedName();
            stars = WinRewards.getStars(raidBoss);
            Pokemon rewardPokemon = reward == null ? boss.getPokemon() : reward;
            type = outside == null ? tera : rewardPokemon.getPrimaryType().getName().toLowerCase(Locale.ROOT);
            isMax = SvRaidReturn.isInRaid(level) && MaxCatch.isInMaxDen(level, boss.position());
        }

        boolean hasCopy() { return copy != null && !copy.isRemoved(); }
        Entity getShownEntity() {
            return hasCopy() ? copy : boss;
        }
        boolean isCatching() { return stage == Stage.CATCH || stage == Stage.BALL; }
    }

    static final Map<UUID, Win> WINS = new ConcurrentHashMap<>();
    private static final Map<UUID, Vec3> LAST_BOSS_POS = new ConcurrentHashMap<>();
    static final Map<Entity, Set<UUID>> HIDDEN_FROM = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<RaidInstance, Set<UUID>> RAID_WINNERS = new WeakHashMap<>();
    private static final Set<RaidInstance> STANDING_RAIDS = Collections.newSetFromMap(new WeakHashMap<>());
    private static final List<ServerPlayer> STOPPING_PLAYERS = new ArrayList<>();
    private static final Map<UUID, Pokemon> CLAIMED_REWARDS = new HashMap<>();
    private static @Nullable RaidInstance stoppingRaid;
    static long tick;

    public static void register() {
        Packets.registerToClient(CatchPacket.TYPE, CatchPacket.CODEC);
        Packets.registerToClient(Rewards.TYPE, Rewards.CODEC);
        Packets.registerToServer(NextPacket.TYPE, NextPacket.CODEC, (payload, player) -> onNext(player));
        SvRaidReturn.register();
        KeptItems.register();
        SvRaidFx.register();
        MaxCatch.register();
        TeraCatch.register();
        SvRaidRewards.register();
        SvRaidExp.register();
        SvRaidStars.init();
        SvRaidCleanup.register();
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> tick(event.getServer()));
        // Whatever they caught has to be in the party by now since Cobblemon saves it straight after
        PlatformEvents.SERVER_PLAYER_LOGOUT.subscribe(Priority.HIGH, event -> {
            onPlayerLeft(event.getPlayer());
            return Unit.INSTANCE;
        });

        NeoForge.EVENT_BUS.addListener(ServerStoppingEvent.class, event -> {
            for (Win win : List.copyOf(WINS.values())) {
                ServerPlayer player = null;
                if (win.outside != null) player = event.getServer().getPlayerList().getPlayer(win.player);
                if (player != null) onPlayerLeft(player);
            }
        });

        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> {
            for (Map<?, ?> map : List.of(WINS, HIDDEN_FROM, LAST_BOSS_POS, RAID_WINNERS)) map.clear();
            STANDING_RAIDS.clear();
            stoppingRaid = null;
        });
        CobblemonEvents.THROWN_POKEBALL_HIT.subscribe(Priority.HIGHEST, event -> {
            if (findWinByCopy(event.getPokemon()) != null || HIDDEN_FROM.containsKey(event.getPokemon())) event.cancel();
        });
        CobblemonEvents.POKE_BALL_CAPTURE_CALCULATED.subscribe(Priority.LOWEST, event -> {
            Win win = findWinByCopy(event.getPokemonEntity());
            if (win != null && win.stage == Stage.BALL) event.setCaptureResult(new CaptureContext(3, true, false));
        });

        CobblemonEvents.POKEMON_CAPTURED.subscribe(Priority.HIGHEST, event -> {
            ServerPlayer player = event.getPlayer();
            Win win = WINS.get(player.getUUID());
            if (win == null || !win.isCatching() || win.reward == null || !win.reward.getUuid().equals(event.getPokemon().getUuid())) {
                return;
            }
            RaidCatching.restoreLook(win);
            win.copy = null;
            win.pokemonGiven = true;
            if (win.outside != null) RogueMark.give(event.getPokemon());
            win.stage = Stage.CAUGHT;
            recallQuietly(player, win);
        });

        NeoForge.EVENT_BUS.addListener(LivingIncomingDamageEvent.class, event -> {
            if (event.getEntity() instanceof ServerPlayer player && !event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                    && isSafe(player)) {
                event.setCanceled(true);
            }
        });

        NeoForge.EVENT_BUS.addListener(PlayerInteractEvent.LeftClickBlock.class, event -> {
            if (event.getAction() == PlayerInteractEvent.LeftClickBlock.Action.START && blockInteraction(event.getEntity())) {
                event.setCanceled(true);
            }
        });
        NeoForge.EVENT_BUS.addListener(AttackEntityEvent.class, event -> {
            if (blockInteraction(event.getEntity())) event.setCanceled(true);
        });
        SvRaidNoItems.stopUsing(event -> blockInteraction(event.getEntity()));
        if (DevBuild.isDevBuild()) DevCommands.register(SvRaidWin::addDevCommands);
    }

    private static void addDevCommands(LiteralArgumentBuilder<CommandSourceStack> dev) {
        var stars = Commands.argument("stars", IntegerArgumentType.integer(1, 7));
        var type = Commands.argument("type", StringArgumentType.word());
        dev.then(Commands.literal("raidwin").executes(context -> hurtCommand(context, 0)));
        dev.then(Commands.literal("raidhp")
                .then(Commands.argument("percent", IntegerArgumentType.integer(1, 99))
                        .executes(context -> hurtCommand(context, IntegerArgumentType.getInteger(context, "percent")))));
        dev.then(Commands.literal("raidshiny")
                .executes(context -> WinRewards.testShinyRolls(context, 20000))
                .then(Commands.argument("rolls", IntegerArgumentType.integer(1, 200000))
                        .executes(context -> WinRewards.testShinyRolls(context, IntegerArgumentType.getInteger(context, "rolls")))));
        dev.then(Commands.literal("raidrewards").executes(context -> WinRewards.previewRewards(context, 6, "electric"))
                .then(stars.executes(context -> WinRewards.previewRewards(context, SvRaidRewards.getStars(context), "electric"))
                .then(type.executes(context -> WinRewards.previewRewards(context, SvRaidRewards.getStars(context),
                StringArgumentType.getString(context, "type"))))));

        dev.then(MaxCatch.createDevCommand()).then(TeraCatch.command());
    }

    public static boolean keepsBoss(@Nullable Entity entity) {
        if (!(entity instanceof PokemonEntity) || entity.level().isClientSide()) return false;
        if (!SvRaidReturn.isInRaid(entity.level()) || !entity.level().isLoaded(entity.blockPosition())) return false;
        return ((IRaidAccessor) entity).crd_getRaidId() != null
                && (SvRaidDens.isInOurDen(entity.level(), entity.position()) || MegaRaids.hasNormalBattles(entity));
    }

    public static void beforeRaidStops(RaidInstance raid, boolean success) {
        if (!success || raid.isFinished()) return;
        if (!keepsBoss(raid.getBossEntity()) && MegaRaids.getWinScene(raid) == null) return;
        stoppingRaid = raid;
        STANDING_RAIDS.add(raid);
        STOPPING_PLAYERS.clear();
        STOPPING_PLAYERS.addAll(raid.session().activePlayers());
        CLAIMED_REWARDS.clear();
    }

    public static boolean keepsBossStanding(RaidInstance raid) {
        return raid != null && (raid == stoppingRaid || STANDING_RAIDS.contains(raid));
    }

    // Raid Dens was about to just hand it over but they have to catch it first
    public static boolean claimReward(ServerPlayer player, @Nullable Pokemon reward) {
        if (stoppingRaid == null || !STOPPING_PLAYERS.contains(player)) return false;
        CLAIMED_REWARDS.put(player.getUUID(), reward);
        return true;
    }

    public static void afterRaidStops(RaidInstance raid) {
        if (raid == null || raid != stoppingRaid) return;

        stoppingRaid = null;
        try {
            PokemonEntity boss = raid.getBossEntity();
            SvRaidCleanup.keepBoss(boss);
            RaidBoss raidBoss = raid.boss();
            boss.getPokemon().heal();
            String tera = WinRewards.getTera(boss.getPokemon());
            List<ServerPlayer> expPlayers = new ArrayList<>();
            for (ServerPlayer player : STOPPING_PLAYERS) {
                if (player.isRemoved() || player.hasDisconnected() || player.level() != boss.level()) continue;
                if (!RAID_WINNERS.computeIfAbsent(raid, key -> new HashSet<>()).add(player.getUUID())) continue;
                Pokemon reward = CLAIMED_REWARDS.get(player.getUUID());
                if (reward == null) reward = WinRewards.buildReward(raidBoss, player);
                CustomWinScene outside = MegaRaids.getWinScene(raid);
                boolean isHost = SvRaidAccess.isHost(raid, player);
                if (outside != null) {
                    if (WINS.containsKey(player.getUUID())) continue;
                    if (reward != null) reward.setTeraType(TeraTypes.forElementalType(reward.getPrimaryType()));
                    addWin(player, new Win(player, raidBoss, boss, "", reward, isHost, outside));
                    continue;
                }
                if (reward != null && !MaxRaids.isMaxDen(boss.level(), boss.position())) {
                    try {
                        reward.setTeraType(boss.getPokemon().getTeraType());
                    } catch (RuntimeException e) {
                        RaidDenPlus.LOGGER.warn("Couldn't set the raid's Tera type on {}'s reward ({})", player.getName().getString(),
                                e.toString());
                    }
                }
                Win win = new Win(player, raidBoss, boss, tera, reward, isHost, null);
                addWin(player, win);
                expPlayers.add(player);
                BattleHold.lock(player);
                SvRaidFx.playScene(player, SvRaidFx.BEATEN, boss, boss.position(), tera, win.name, 0);
            }
            for (PokemonBattle battle : new ArrayList<>(raid.getBattles())) if (!battle.getEnded()) battle.stop();
            SvRaidExp.giveToWinners(expPlayers, boss.getPokemon(), WinRewards.getStars(raidBoss));
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't start the raid win for {}; they get no reward",
                    STOPPING_PLAYERS.stream().map(player -> player.getName().getString()).toList(), e);
        } finally {
            STOPPING_PLAYERS.clear();
            CLAIMED_REWARDS.clear();
        }
    }

    private static void addWin(ServerPlayer player, Win win) {
        WINS.put(player.getUUID(), win);
        LAST_BOSS_POS.put(player.getUUID(), win.boss.position());
    }

    public static void beginWin(ServerPlayer player) {
        Win win = WINS.get(player.getUUID());
        if (win == null || win.outside == null || win.begun) return;
        win.begun = true;
        win.stageTime = tick;
        if (player.level() == win.level && !player.isDeadOrDying()) BattleHold.lock(player);
        WinRewards.giveExp(player, win);
    }

    static @Nullable Vec3 getLastBossPos(UUID player) { return LAST_BOSS_POS.get(player); }
    public static boolean hasWin(UUID player) { return WINS.containsKey(player); }
    static boolean isWinning(ServerPlayer player) { return hasWin(player.getUUID()); }

    public static boolean isRaiding(ServerPlayer player) {
        if (isWinning(player)) return true;
        RaidInstance raid = SvRaidAccess.getRaidOf(player);
        return raid != null && SvRaidAccess.isInOurDen(raid);
    }

    static boolean isBossOfWin(Entity boss) {
        if (boss.getServer() == null) return false;
        for (Win win : WINS.values()) {
            ServerPlayer player = null;
            if (win.boss == boss) player = boss.getServer().getPlayerList().getPlayer(win.player);
            if (player != null && !player.isRemoved() && player.level() == boss.level()) return true;
        }
        return false;
    }

    static @Nullable PokemonEntity getCopy(UUID player) {
        Win win = WINS.get(player);
        if (win != null && win.hasCopy()) return win.copy;
        return null;
    }

    static @Nullable Win findWinByCopy(@Nullable Entity entity) {
        if (entity == null) return null;
        return WINS.values().stream().filter(win -> win.copy == entity).findFirst().orElse(null);
    }

    public static @Nullable CustomWinScene getOutside(UUID player) {
        Win win = WINS.get(player);
        if (win == null) return null;
        return win.outside;
    }

    private static boolean isSafe(ServerPlayer player) {
        Win win = WINS.get(player.getUUID());
        return win != null && win.isHome && (win.stage != Stage.REWARDS || tick - win.rewardsShownAt < SAFE_READING_TICKS);
    }

    private static boolean blockInteraction(Player player) {
        Win win = player instanceof ServerPlayer ? WINS.get(player.getUUID()) : null;
        return win != null && win.outside != null && win.stage != Stage.CATCH && win.stage != Stage.REWARDS;
    }

    public static boolean isHiddenFrom(Entity entity, ServerPlayer viewer) {
        Set<UUID> hiddenPlayers = HIDDEN_FROM.get(entity);
        if (hiddenPlayers != null && hiddenPlayers.contains(viewer.getUUID())) return true;
        if (!(entity instanceof EmptyPokeBallEntity ball) || !(ball.getOwner() instanceof ServerPlayer thrower) || thrower == viewer) {
            return false;
        }
        Win win = WINS.get(thrower.getUUID());
        return win != null && (win.isCatching() || win.stage == Stage.CAUGHT);
    }

    private static void hideBoss(Win win) {
        HIDDEN_FROM.computeIfAbsent(win.boss, entity -> ConcurrentHashMap.newKeySet()).add(win.player);
        SoloEntities.refreshViewers(win.boss);
    }

    private static void tick(MinecraftServer server) {
        tick++;
        if (tick % 200 == 0) {
            synchronized (HIDDEN_FROM) {
                HIDDEN_FROM.keySet().removeIf(Entity::isRemoved);
            }
        }
        for (Win win : List.copyOf(WINS.values())) {
            ServerPlayer player = server.getPlayerList().getPlayer(win.player);
            if (player == null) WINS.remove(win.player);
            else if (win.stage != Stage.REWARDS && (player.level() != win.level
                    || win.isHome && player.position().distanceToSqr(win.homePos) > MAX_HOME_DISTANCE * MAX_HOME_DISTANCE)) {
                onPlayerLeft(player);
            } else if (win.outside == null || win.begun && !player.isDeadOrDying()) tickWin(player, win);
        }
    }

    private static void tickWin(ServerPlayer player, Win win) {
        switch (win.stage) {
            case WAIT -> tickBeaten(player, win, tick - win.stageTime);
            case ASK -> {
                BattleHold.lock(player);
                if (win.askAgainAt < 0 || tick < win.askAgainAt) return;
                win.askAgainAt = -1;
                RaidCatching.askToCatch(player, win);
            }
            case CATCH -> {
                if (!win.hasCopy()) RaidCatching.spawnCopy(player, win);
                if (win.copy == null) {
                    RaidCatching.endCatch(player, win);
                    return;
                }
                if (win.ball == null && tick - win.catchStartedAt == THROW_DELAY_TICKS) RaidCatching.throwBallForPlayer(player, win);
                if (win.stage == Stage.CATCH && win.hasCopy()) {
                    if (win.outside != null) RaidCatching.tickFlight(player, win, win.copy);
                    else RaidCatching.startThrownScene(player, win);
                }
                if (win.stage == Stage.CATCH && win.ball == null) RaidCatching.tickThrowWait(player, win);
            }
            case BALL -> {
                RaidCatching.returnSpareBalls(player, win);
                if (win.outside == null) {
                    if (tick >= win.sceneEndsAt) RaidCatching.finishCatchScene(player, win);
                } else if (win.ball == null || win.ball.isRemoved() || win.ball.getCaptureState() == CaptureState.BROKEN_FREE
                        || tick - win.stageTime >= MAX_CATCH_TICKS) RaidCatching.finishCatch(player, win);
            }
            case CAUGHT -> RaidCatching.endCatch(player, win);
            case POOF -> {
                if (win.poofAt >= 0 && tick >= win.poofAt) {
                    win.poofAt = -1;
                    playPoof(player, win.getShownEntity());
                    RaidCatching.removeCopy(win);
                    recallQuietly(player, win);
                }
                if (win.poofAt < 0 && tick >= win.stageTime) RaidCatching.endCatch(player, win);
            }
            case LEAVING -> {
                if (!win.outside.isHomeDue(player)) return;
                win.outside.sendHome(player);
                win.isHome = true;
                win.level = player.serverLevel();
                win.homePos = player.position();
                win.stage = Stage.HOME;
                BattleHold.lock(player);
                win.outside.onArrivedHome(player);
            }
            case HOME -> {
                if (!win.stoneOffered && !win.rewardsGiven && win.outside.isStoneDue(player)) {
                    win.stoneOffered = true;
                    win.stoneInHand = SvRaidRewards.putInHand(player, win.outside.getStone());
                }
                if (win.outside.areRewardsDue(player)) WinRewards.showRewards(player, win);
            }
            case REWARDS -> {
                if (win.isHome && tick - win.rewardsShownAt >= SAFE_READING_TICKS && !SvRaidReturn.isInRaid(player.level())) {
                    WINS.remove(win.player);
                }
            }
        }
    }

    private static void tickBeaten(ServerPlayer player, Win win, long age) {
        BattleHold.lock(player);
        PokemonBattle battle = BattleRegistry.getBattleByParticipatingPlayer(player);
        if (battle != null) {
            win.battleEndedAt = -1;
            if (age > MAX_BATTLE_TICKS && !battle.getEnded()) battle.stop();
        } else if (win.battleEndedAt < 0) {
            win.battleEndedAt = tick;
            if (win.outside == null) recallQuietly(player, win);
        } else if (win.outside != null) {
            tickOutsideScene(player, win);
        } else if (!win.copyCreated && (age >= BEATEN_SWAP_TICKS || win.boss.isRemoved())) {
            win.copyCreated = true;
            hideBoss(win);
            win.keepsTeraLook = age < BEATEN_SWAP_TICKS;
            RaidCatching.spawnCopy(player, win);
            if (win.copy != null) return;
            playPoof(player, win.boss);
            win.stage = Stage.POOF;
            win.stageTime = tick + POOF_TO_REWARDS_TICKS;
        } else if (win.keepsTeraLook && age >= BEATEN_SWAP_TICKS) {
            win.keepsTeraLook = false;
            if (win.reward == null) return;
            Set<String> aspects = new HashSet<>(win.reward.getForcedAspects());
            aspects.removeIf(RaidCatching::isRaidLook);
            win.reward.setForcedAspects(aspects);
        } else if (age >= BEATEN_TICKS && tick - win.battleEndedAt >= ASK_DELAY_TICKS) RaidCatching.askToCatch(player, win);
    }

    private static void tickOutsideScene(ServerPlayer player, Win win) {
        if (!win.copyCreated && win.outside.isCopyDue()) {
            win.copyCreated = true;
            RaidCatching.spawnCopy(player, win);
        }
        if (win.copyCreated && !win.bossHidden && win.outside.isBossSwapDue()) {
            win.bossHidden = true;
            hideBoss(win);
        }
        if (!win.bossHidden || !win.outside.isAskDue(player)) return;
        if (win.copy != null) RaidCatching.askToCatch(player, win);
        else RaidCatching.endCatch(player, win);
    }

    public static boolean answerCatchPrompt(ServerPlayer player, boolean wantsCatch) {
        Win win = WINS.get(player.getUUID());
        if (win == null) return false;
        if (win.stage != Stage.ASK) return true;

        if (wantsCatch && !CarriedBalls.any(player)) {
            RaidCatching.sayNoBalls(player);
            win.askAgainAt = tick + NO_BALLS_ASK_AGAIN_TICKS;
            return true;
        }
        win.askAgainAt = -1;
        if (!wantsCatch) {
            SvRaidFx.playScene(player, SvRaidFx.NO_CATCH, win.getShownEntity(), win.getShownEntity().position(), win.tera, win.name, 0);
            win.stage = Stage.POOF;
            win.poofAt = tick + NO_CATCH_POOF_TICKS;
            win.stageTime = tick + NO_CATCH_TICKS - (win.outside == null ? 0 : win.outside.getFadeTicks() + 2);
            return true;
        }

        boolean hadCopy = win.hasCopy();
        if (!hadCopy) RaidCatching.spawnCopy(player, win);
        win.stage = Stage.CATCH;
        win.catchStartedAt = tick;
        PacketDistributor.sendToPlayer(player, new CatchPacket(true));
        if (hadCopy && win.outside == null) {
            RaidCatching.throwBallForPlayer(player, win);
            if (win.stage == Stage.CATCH) RaidCatching.startThrownScene(player, win);
        }
        return true;
    }

    private static void playPoof(ServerPlayer player, Entity entity) {
        ServerLevel level = player.serverLevel();
        Vec3 pos = entity.position();
        double radius = Math.max(0.3, entity.getBbWidth() * 0.4);
        double height = Math.max(0.6, entity.getBbHeight());
        int layers = Math.max(2, Math.min(6, (int) Math.ceil(height / 0.8)));
        for (int i = 0; i < layers; i++) {
            double y = pos.y + height * (i + 0.5) / layers;
            level.sendParticles(player, ParticleTypes.POOF, true, pos.x, y, pos.z, 10 + (int) (radius * 8), radius, height / layers * 0.5,
                    radius, 0.04);
            level.sendParticles(player, ParticleTypes.CLOUD, true, pos.x, y, pos.z, 4 + (int) (radius * 4), radius * 0.8,
                    height / layers * 0.4, radius * 0.8, 0.02);
        }
        player.connection.send(new ClientboundSoundPacket(
                Holder.direct(SoundEvent.createVariableRangeEvent(ResourceLocation.withDefaultNamespace("entity.generic.extinguish_fire"))),
                SoundSource.NEUTRAL, pos.x, pos.y + height / 2, pos.z, 0.7f, 1.2f, level.getRandom().nextLong()));
    }

    static void recallQuietly(ServerPlayer player, Win win) {
        if (win.recalled) return;
        win.recalled = true;
        for (Pokemon pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) {
            PokemonEntity entity = pokemon == null ? null : pokemon.getEntity();
            if (entity != null && !entity.isRemoved()) pokemon.recall();
        }
        SvRaidHelpers.recallQuietly(win.player);
    }

    private static void onNext(ServerPlayer player) {
        Win win = WINS.get(player.getUUID());
        if (win == null || win.stage != Stage.REWARDS) return;
        WINS.remove(player.getUUID());
        SoloEntities.remove(player.getUUID(), COPY_KEY);
        if (win.outside != null) win.outside.sendHome(player);
        else sendHome(player);
    }

    public static void sendHome(ServerPlayer player) {
        try {
            RaidUtils.leaveRaid(player);
            if (SvRaidReturn.isInRaid(player.level()) && !SvRaidReturn.sendHome(player, "the rewards' Next")) {
                ((IRaidTeleporter) player).crd_returnHome();
            }
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't send {} home through Raid Dens", player.getName().getString(), e);
        }
    }

    private static void onPlayerLeft(ServerPlayer player) {
        Win win = WINS.remove(player.getUUID());
        if (win == null) return;
        if (win.outside != null) {
            WinRewards.giveExp(player, win);
            win.outside.onPlayerLeft(player);
        }
        SoloEntities.remove(win.player, COPY_KEY);
        BattleHold.unlock(player);
        if (win.isCatching() && win.isCaught) RaidCatching.givePokemon(player, win);
        RaidCatching.restoreLook(win);
        recallQuietly(player, win);
        if (!win.rewardsGiven && win.stage != Stage.REWARDS) WinRewards.giveRewards(player, win);
    }

    static int getRaidStars(RaidInstance raid) { return WinRewards.getStars(raid.boss()); }

    public static boolean tryFinishBoss(RaidInstance raid, ServerPlayer player, PokemonBattle battle) {
        if (player == null || battle == null) return false;
        try {
            finishBoss(raid, player, battle);
            return true;
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't finish the raid boss at 1 HP", e);
            return false;
        }
    }

    private static void finishBoss(RaidInstance raid, ServerPlayer player, PokemonBattle battle) {
        raid.syncHealth(player, battle, raid.getMaxHealth() + 1f);
        PokemonEntity boss = raid.getBossEntity();
        if (boss != null) boss.getPokemon().setCurrentHealth(0);
    }

    private static int hurtCommand(CommandContext<CommandSourceStack> context, int percent) {
        ServerPlayer player = context.getSource().getPlayer();
        if (player == null) return 0;

        String problem = null;
        try {
            RaidInstance raid = percent == 0 ? SvRaidAccess.getRaidOf(player) : SvRaidTimer.getRaid(player);
            PokemonBattle battle = BattleRegistry.getBattleByParticipatingPlayer(player);
            float damage = 0;
            if (raid != null) damage = raid.getCurrentHealth() - raid.getMaxHealth() * percent / 100f;
            if (raid == null || battle == null) problem = "Not battling a raid boss (start the raid's battle first).";
            else if (percent == 0) finishBoss(raid, player, battle);
            else if (damage > 0) raid.syncHealth(player, battle, damage);
            else problem = "The raid's HP is already at or below " + percent + "%.";
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Dev raid {} failed", percent == 0 ? "win" : "HP", e);
            problem = "Couldn't: " + e;
        }

        if (problem != null) context.getSource().sendFailure(Component.literal(problem));
        if (problem == null) return 1;
        return 0;
    }
}
