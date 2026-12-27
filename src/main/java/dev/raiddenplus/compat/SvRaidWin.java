package dev.raiddenplus.compat;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.CobblemonEntities;
import com.cobblemon.mod.common.CobblemonItems;
import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.events.pokemon.PokemonCapturedEvent;
import com.cobblemon.mod.common.api.pokeball.catching.CaptureContext;
import com.cobblemon.mod.common.api.storage.pc.ConstantsKt;
import com.cobblemon.mod.common.api.storage.pc.PCStore;
import com.cobblemon.mod.common.api.types.tera.TeraTypes;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.entity.pokeball.EmptyPokeBallEntity;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.item.PokeBallItem;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.util.PlayerExtensionsKt;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.necro.raid.dens.common.data.raid.RaidBoss;
import com.necro.raid.dens.common.data.raid.RaidTier;
import com.necro.raid.dens.common.network.RaidDenNetworkMessages;
import com.necro.raid.dens.common.raids.RaidInstance;
import com.necro.raid.dens.common.registry.CustomRaidRegistries;
import com.necro.raid.dens.common.util.IRaidAccessor;
import com.necro.raid.dens.common.util.IRaidTeleporter;
import com.necro.raid.dens.common.util.RaidUtils;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battle.BattleHold;
import dev.raiddenplus.compat.svwin.RaidCatchInvoker;
import dev.raiddenplus.dev.DevCommands;
import dev.raiddenplus.megafight.MegaRaids;
import dev.raiddenplus.megafight.RogueMark;
import dev.raiddenplus.solo.SoloEntities;
import io.netty.buffer.ByteBuf;
import kotlin.Unit;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/** Server side of a won raid. */
public final class SvRaidWin {
    public static final String PREFIX = "sv_raid_win_";
    public static final String YES = PREFIX + "yes";
    public static final String NO = PREFIX + "no";
    static final String KEY = "sv_raid_win";
    static final String RAID_DIMENSION = "cobblemonraiddens:raid_dimension";
    private static final int ASK_AFTER = 30;
    private static final int REASK = 40;
    private static final int POOF_TO_REWARDS = 40;
    private static final int BATTLE_STOP = 100;
    static final int BEATEN_TICKS = 112;
    static final int BEATEN_SWAP = 28;
    static final int NO_CATCH_POOF = 33;
    static final int NO_CATCH_TICKS = 74;
    private static final int THROW_AFTER = 10;
    private static final int CATCH_IDLE = 600;
    private static final int CATCH_MAX_WAIT = 2400;
    private static final int CATCH_REASK = 20;
    private static final int CATCH_MAX = 300;
    private static final int FLIGHT_MIN = 3;
    private static final int FLIGHT_MAX = 40;
    private static final double DRAG = 0.99;
    private static final double GONE = 24;
    private static final int SAFE_READING = 1200;

    public record Catch(boolean on) implements CustomPacketPayload {
        public static final Type<Catch> TYPE = new Type<>(RaidDenPlus.id("sv_raid_catch"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Catch> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Catch::on,
                Catch::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record Rewards(Component name, int stars, String tera, List<RewardItem> items, boolean preview, boolean caught, String species,
            List<String> aspects) implements CustomPacketPayload {
        public static final Type<Rewards> TYPE = new Type<>(RaidDenPlus.id("sv_raid_rewards"));
        private static final StreamCodec<RegistryFriendlyByteBuf, List<RewardItem>> ITEMS = RewardItem.STREAM_CODEC
                .apply(ByteBufCodecs.list());
        private static final StreamCodec<ByteBuf, List<String>> STRINGS = ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list());
        public static final StreamCodec<RegistryFriendlyByteBuf, Rewards> CODEC = StreamCodec.of((buf, r) -> {
            ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buf, r.name());
            ByteBufCodecs.VAR_INT.encode(buf, r.stars());
            ByteBufCodecs.STRING_UTF8.encode(buf, r.tera());
            ITEMS.encode(buf, r.items());
            ByteBufCodecs.BOOL.encode(buf, r.preview());
            ByteBufCodecs.BOOL.encode(buf, r.caught());
            ByteBufCodecs.STRING_UTF8.encode(buf, r.species());
            STRINGS.encode(buf, r.aspects());
        }, buf -> new Rewards(ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buf), ByteBufCodecs.VAR_INT.decode(buf),
                ByteBufCodecs.STRING_UTF8.decode(buf), ITEMS.decode(buf), ByteBufCodecs.BOOL.decode(buf), ByteBufCodecs.BOOL.decode(buf),
                ByteBufCodecs.STRING_UTF8.decode(buf), STRINGS.decode(buf)));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record Next() implements CustomPacketPayload {
        public static final Type<Next> TYPE = new Type<>(RaidDenPlus.id("sv_raid_next"));
        public static final StreamCodec<FriendlyByteBuf, Next> CODEC = StreamCodec.unit(new Next());

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    private enum Stage {
        WAIT, ASK, CATCH, BALL, CAUGHT, POOF, LEAVING, HOME, REWARDS
    }

    private static final class Win {
        final UUID player;
        final RaidBoss raidBoss;
        final PokemonEntity boss;
        ServerLevel level;
        final Component name;
        final int stars;
        final String tera;
        @Nullable
        Pokemon reward;
        @Nullable
        PokemonEntity copy;
        Stage stage = Stage.WAIT;
        long at;
        long reaskAt = -1;
        long free = -1;
        long poofAt = -1;
        long catchAt;
        boolean host, max;
        long sceneEnd;
        boolean success;
        boolean itemShown;
        boolean given, dressed, swapped, pokemonGiven, teraShown, recalled;
        @Nullable
        EmptyPokeBallEntity ball;
        int flight;
        float scale;
        Set<String> aspects = Set.of();
        String type;
        @Nullable
        Outside outside;
        boolean begun, exp, changed;
        boolean away;
        Vec3 out = Vec3.ZERO;
        long shownAt;
        boolean handed, held;
        boolean owed;

        Win(UUID player, RaidBoss raidBoss, PokemonEntity boss, Component name, int stars, String tera, @Nullable Pokemon reward, long at) {
            this.player = player;
            this.raidBoss = raidBoss;
            this.boss = boss;
            this.level = (ServerLevel) boss.level();
            this.name = name;
            this.stars = stars;
            this.tera = tera;
            this.type = tera;
            this.reward = reward;
            this.at = at;
            this.max = level.dimension().location().toString().equals(RAID_DIMENSION) && MaxCatch.on(level, boss.position());
        }
    }

    private static final Map<UUID, Win> WINS = new ConcurrentHashMap<>();
    private static final Map<UUID, Vec3> LAST_BOSS = new ConcurrentHashMap<>();

    static @Nullable Vec3 lastBossSpot(UUID player) {
        return LAST_BOSS.get(player);
    }

    static boolean inWin(Entity boss) {
        if (WINS.isEmpty() || boss.getServer() == null) return false;
        for (Win win : WINS.values()) {
            if (win.boss != boss) continue;
            ServerPlayer player = boss.getServer().getPlayerList().getPlayer(win.player);
            if (player != null && !player.isRemoved() && player.level() == boss.level()) return true;
        }
        return false;
    }

    static @Nullable PokemonEntity copyOf(UUID player) {
        Win win = WINS.get(player);
        return win == null || win.copy == null || win.copy.isRemoved() ? null : win.copy;
    }

    private static final Map<Entity, Set<UUID>> HIDDEN = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Set<UUID> PREVIEW = ConcurrentHashMap.newKeySet();
    private static @Nullable RaidInstance stopping;
    private static final Set<RaidInstance> STANDING = Collections.newSetFromMap(new WeakHashMap<>());
    private static final List<ServerPlayer> STOPPING = new ArrayList<>();
    private static final Map<UUID, Pokemon> CLAIMED = new HashMap<>();
    private static final Map<RaidInstance, Set<UUID>> WON = new WeakHashMap<>();
    private static long tick;

    public static void register() {
        Packets.toClient(Catch.TYPE, Catch.CODEC);
        Packets.toClient(Rewards.TYPE, Rewards.CODEC);
        Packets.toServer(Next.TYPE, Next.CODEC);
        Packets.onServer(Next.TYPE, (payload, player) -> next(player));
        SvRaidReturn.register();
        SvRaidFx.register();
        MaxCatch.register();
        TeraCatch.register();
        SvRaidRewards.init();
        SvRaidExp.init();
        SvRaidStars.init();
        SvRaidCleanup.init();
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> SvRaidWin.tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class,
                event -> left((ServerPlayer) event.getEntity(), "logged out"));
        NeoForge.EVENT_BUS.addListener(ServerStoppingEvent.class, event -> {
            for (Win win : List.copyOf(WINS.values())) {
                ServerPlayer player = win.outside == null ? null : event.getServer().getPlayerList().getPlayer(win.player);
                if (player != null) left(player, "stopped with the server");
            }
        });
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> {
            WINS.clear();
            HIDDEN.clear();
            PREVIEW.clear();
            LAST_BOSS.clear();
            WON.clear();
            STANDING.clear();
            stopping = null;
        });
        CobblemonEvents.THROWN_POKEBALL_HIT.subscribe(Priority.HIGHEST, event -> {
            PokemonEntity target = event.getPokemon();
            if (byCopy(target) != null || !HIDDEN.isEmpty() && HIDDEN.containsKey(target)) event.cancel();
            return Unit.INSTANCE;
        });
        CobblemonEvents.POKE_BALL_CAPTURE_CALCULATED.subscribe(Priority.LOWEST, event -> {
            Win win = byCopy(event.getPokemonEntity());
            if (win != null && win.stage == Stage.BALL) {
                event.setCaptureResult(new CaptureContext(3, true, false));
                RaidDenPlus.LOGGER.debug("{}'s ball: a sure catch", event.getThrower().getName().getString());
            }
            return Unit.INSTANCE;
        });
        CobblemonEvents.POKEMON_CAPTURED.subscribe(Priority.HIGHEST, event -> {
            ServerPlayer player = event.getPlayer();
            Win win = WINS.get(player.getUUID());
            if (win == null || win.stage != Stage.CATCH && win.stage != Stage.BALL || win.reward == null
                    || !win.reward.getUuid().equals(event.getPokemon().getUuid()))
                return Unit.INSTANCE;
            undress(win);
            win.copy = null;
            win.pokemonGiven = true;
            if (win.outside != null) RogueMark.give(event.getPokemon());
            win.stage = Stage.CAUGHT;
            win.at = tick;
            quietRecall(player, win, "caught");
            RaidDenPlus.LOGGER.debug("{} caught {} (level {}, Tera {})", player.getName().getString(),
                    event.getPokemon().getSpecies().getName(), event.getPokemon().getLevel(), win.tera);
            return Unit.INSTANCE;
        });
        NeoForge.EVENT_BUS.addListener(LivingIncomingDamageEvent.class, event -> {
            if (event.getEntity() instanceof ServerPlayer player && !event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                    && safe(player))
                event.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener(PlayerInteractEvent.LeftClickBlock.class, event -> {
            if (event.getAction() == PlayerInteractEvent.LeftClickBlock.Action.START && busy(event.getEntity())) event.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener(AttackEntityEvent.class, event -> {
            if (busy(event.getEntity())) event.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener(PlayerInteractEvent.RightClickBlock.class, event -> {
            if (!busy(event.getEntity())) return;
            event.setCancellationResult(InteractionResult.FAIL);
            event.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener(PlayerInteractEvent.EntityInteractSpecific.class, event -> {
            if (!busy(event.getEntity())) return;
            event.setCancellationResult(InteractionResult.FAIL);
            event.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener(PlayerInteractEvent.EntityInteract.class, event -> {
            if (!busy(event.getEntity())) return;
            event.setCancellationResult(InteractionResult.FAIL);
            event.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener(PlayerInteractEvent.RightClickItem.class, event -> {
            if (!busy(event.getEntity())) return;
            event.setCancellationResult(InteractionResult.FAIL);
            event.setCanceled(true);
        });
        DevCommands.register(dev -> dev.then(command())
                .then(hpCommand())
                .then(shinyCommand())
                .then(previewCommand())
                .then(MaxCatch.command())
                .then(TeraCatch.command()));
    }

    public static boolean keeps(@Nullable Entity entity) {
        if (!(entity instanceof PokemonEntity pokemon) || entity.level().isClientSide()) return false;
        if (!entity.level().dimension().location().toString().equals(RAID_DIMENSION) || !entity.level().isLoaded(entity.blockPosition()))
            return false;
        return ((IRaidAccessor) pokemon).crd_getRaidId() != null
                && (SvRaidDens.isOurs(entity.level(), entity.position()) || MegaRaids.regular(entity));
    }

    public static boolean holdsUp(PokemonEntity entity, Pokemon pokemon) {
        return pokemon.getCurrentHealth() <= 0 && keeps(entity);
    }

    public static boolean skipsFaint(@Nullable PokemonEntity entity, Pokemon pokemon) {
        if (!keeps(entity)) return false;
        RaidDenPlus.LOGGER.debug("Raid boss {} (entity {}) at 0 HP stays standing: its faint is skipped", pokemon.getSpecies().getName(),
                entity.getId());
        return true;
    }

    public static void stopping(RaidInstance raid, boolean success) {
        if (!success || raid.isFinished()) return;
        PokemonEntity boss = raid.getBossEntity();
        if (!keeps(boss) && MegaRaids.staging(raid) == null) return;
        stopping = raid;
        STANDING.add(raid);
        STOPPING.clear();
        STOPPING.addAll(raid.session().activePlayers());
        CLAIMED.clear();
        List<String> names = new ArrayList<>();
        for (ServerPlayer player : STOPPING) {
            names.add(player.getName().getString());
        }
        RaidDenPlus.LOGGER.debug("{} beaten in a Scarlet/Violet den by {}: it stays standing; Raid Dens' rewards are replaced",
                boss.getPokemon().getSpecies().getName(), names);
    }

    public static boolean keepsStanding(RaidInstance raid) {
        return raid != null && (raid == stopping || STANDING.contains(raid));
    }

    public static boolean claim(ServerPlayer player, @Nullable Pokemon reward) {
        if (stopping == null || !STOPPING.contains(player)) return false;
        CLAIMED.put(player.getUUID(), reward);
        return true;
    }

    public static void stopped(RaidInstance raid, boolean success) {
        if (raid == null || raid != stopping) return;
        stopping = null;
        try {
            PokemonEntity boss = raid.getBossEntity();
            SvRaidCleanup.kept(boss);
            RaidBoss raidBoss = raid.boss();
            boss.getPokemon().heal();
            int stars = stars(raidBoss);
            String tera = tera(boss.getPokemon());
            Component name = boss.getPokemon().getSpecies().getTranslatedName();
            List<ServerPlayer> expTo = new ArrayList<>();
            for (ServerPlayer player : STOPPING) {
                if (player.isRemoved() || player.hasDisconnected()) continue;
                if (player.level() != boss.level()) {
                    RaidDenPlus.LOGGER.debug("{} isn't in the den any more: no win for them", player.getName().getString());
                    continue;
                }
                if (!WON.computeIfAbsent(raid, r -> new HashSet<>()).add(player.getUUID())) {
                    RaidDenPlus.LOGGER.debug("{} has already won this raid", player.getName().getString());
                    continue;
                }
                Pokemon reward = CLAIMED.get(player.getUUID());
                if (reward == null) reward = buildReward(raidBoss, player);
                Outside stage = MegaRaids.staging(raid);
                if (stage != null) {
                    outside(player, raidBoss, boss, stars, SvRaidAccess.hosted(raid, player), reward, stage);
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
                Win win = new Win(player.getUUID(), raidBoss, boss, name, stars, tera, reward, tick);
                win.host = SvRaidAccess.hosted(raid, player);
                WINS.put(player.getUUID(), win);
                LAST_BOSS.put(player.getUUID(), boss.position());
                expTo.add(player);
                BattleHold.lock(player);
                SvRaidFx.play(player, SvRaidFx.BEATEN, boss, boss.position(), tera, name, 0);
                RaidDenPlus.LOGGER.debug("{}: {} star(s), Tera {}, reward {} (level {})", player.getName().getString(), stars, tera,
                        reward == null ? "none" : reward.getSpecies().getName(), reward == null ? 0 : reward.getLevel());
            }
            for (PokemonBattle battle : new ArrayList<>(raid.getBattles())) {
                if (!battle.getEnded()) battle.stop();
            }
            SvRaidExp.won(expTo, boss.getPokemon(), stars);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't start the raid win for {}; they get no reward",
                    STOPPING.stream().map(p -> p.getName().getString()).toList(), e);
        } finally {
            STOPPING.clear();
            CLAIMED.clear();
        }
    }

    public interface Outside {
        String card();

        boolean copyDue();

        boolean changeDue();

        boolean askDue(ServerPlayer player);

        void leaves(ServerPlayer player);

        int fades();

        boolean homeDue(ServerPlayer player);

        void outside(ServerPlayer player);

        boolean stoneDue(ServerPlayer player);

        boolean rewardsDue(ServerPlayer player);

        @Nullable
        String stone();

        Component boss();

        void home(ServerPlayer player);

        void left(ServerPlayer player);
    }

    private static void outside(ServerPlayer player, RaidBoss raidBoss, PokemonEntity boss, int stars, boolean host,
            @Nullable Pokemon reward, Outside outside) {
        if (WINS.containsKey(player.getUUID())) return;
        Pokemon shown = reward != null ? reward : boss.getPokemon();
        if (reward != null) reward.setTeraType(TeraTypes.forElementalType(reward.getPrimaryType()));
        Win win = new Win(player.getUUID(), raidBoss, boss, boss.getPokemon().getSpecies().getTranslatedName(), stars, "", reward, tick);
        win.type = shown.getPrimaryType().getName().toLowerCase(Locale.ROOT);
        win.host = host;
        win.outside = outside;
        WINS.put(player.getUUID(), win);
        LAST_BOSS.put(player.getUUID(), boss.position());
        RaidDenPlus.LOGGER.debug("{}: {} star(s), a Mega raid, reward {} {} (level {})", player.getName().getString(), stars,
                reward == null ? "none" : reward.getSpecies().getName(), reward == null ? "" : reward.getAspects(),
                reward == null ? 0 : reward.getLevel());
    }

    public static void begins(ServerPlayer player) {
        Win win = WINS.get(player.getUUID());
        if (win == null || win.outside == null || win.begun) return;
        win.begun = true;
        win.at = tick;
        if (player.level() == win.level && !player.isDeadOrDying()) BattleHold.lock(player);
        exp(player, win);
    }

    public static @Nullable Outside outside(UUID player) {
        Win win = WINS.get(player);
        return win == null ? null : win.outside;
    }

    private static boolean safe(ServerPlayer player) {
        Win win = WINS.get(player.getUUID());
        return win != null && win.away && (win.stage != Stage.REWARDS || tick - win.shownAt < SAFE_READING);
    }

    private static boolean busy(Player player) {
        Win win = player instanceof ServerPlayer ? WINS.get(player.getUUID()) : null;
        return win != null && win.outside != null && win.stage != Stage.CATCH && win.stage != Stage.REWARDS;
    }

    public static boolean going(UUID player) {
        return WINS.containsKey(player);
    }

    private static void exp(ServerPlayer player, Win win) {
        if (win.outside == null || win.exp) return;
        win.exp = true;
        SvRaidExp.won(List.of(player), win.boss.getPokemon(), win.stars);
    }

    private static boolean waits(ServerPlayer player, Win win) {
        return win.outside != null && (!win.begun || player.isDeadOrDying());
    }

    public static boolean hiddenFrom(Entity entity, ServerPlayer viewer) {
        if (!HIDDEN.isEmpty()) {
            Set<UUID> from = HIDDEN.get(entity);
            if (from != null && from.contains(viewer.getUUID())) return true;
        }
        if (!WINS.isEmpty() && entity instanceof EmptyPokeBallEntity ball && ball.getOwner() instanceof ServerPlayer thrower
                && thrower != viewer) {
            Win win = WINS.get(thrower.getUUID());
            return win != null && (win.stage == Stage.CATCH || win.stage == Stage.BALL || win.stage == Stage.CAUGHT);
        }
        return false;
    }

    private static void hide(Win win) {
        HIDDEN.computeIfAbsent(win.boss, e -> ConcurrentHashMap.newKeySet()).add(win.player);
        SoloEntities.refresh(win.boss);
    }

    private static void tick(MinecraftServer server) {
        tick++;
        if (tick % 200 == 0 && !HIDDEN.isEmpty()) {
            synchronized (HIDDEN) {
                HIDDEN.keySet().removeIf(Entity::isRemoved);
            }
        }
        if (WINS.isEmpty()) return;
        for (Win win : List.copyOf(WINS.values())) {
            ServerPlayer player = server.getPlayerList().getPlayer(win.player);
            if (player == null) {
                if (!win.owed) WINS.remove(win.player);
                continue;
            }
            if (win.owed) {
                if (!player.isDeadOrDying()) left(player, "is up again");
                continue;
            }
            if (win.stage != Stage.REWARDS
                    && (player.level() != win.level || win.away && player.position().distanceToSqr(win.out) > GONE * GONE)) {
                left(player, "left the den");
                continue;
            }
            if (waits(player, win)) continue;
            switch (win.stage) {
                case WAIT -> {
                    BattleHold.lock(player);
                    PokemonBattle battle = BattleRegistry.getBattleByParticipatingPlayer(player);
                    if (battle != null) {
                        win.free = -1;
                        if (tick - win.at > BATTLE_STOP && !battle.getEnded()) battle.stop();
                    } else if (win.free < 0) {
                        win.free = tick;
                        if (win.outside == null) quietRecall(player, win, "gone with the battle (the win)");
                    } else if (win.outside != null) {
                        outsideScene(player, win);
                    } else if (!win.swapped && (tick - win.at >= BEATEN_SWAP || win.boss.isRemoved())) {
                        swap(player, win, tick - win.at < BEATEN_SWAP);
                    } else if (win.teraShown && tick - win.at >= BEATEN_SWAP) {
                        win.teraShown = false;
                        if (win.reward != null) {
                            Set<String> look = new HashSet<>(win.reward.getForcedAspects());
                            look.removeIf(a -> SvRaidIntro.teraLook(a) || a.equals("msd:dmax") || a.equals(MaxRaids.GMAX_LOOK));
                            win.reward.setForcedAspects(look);
                        }
                        RaidDenPlus.LOGGER.debug("{}: the copy's Tera look off (the beaten scene's frame 85)",
                                player.getName().getString());
                    } else if (win.swapped && win.stage == Stage.WAIT && tick - win.at >= BEATEN_TICKS && tick - win.free >= ASK_AFTER) {
                        ask(player, win);
                    }
                }
                case ASK -> {
                    BattleHold.lock(player);
                    if (win.reaskAt >= 0 && tick >= win.reaskAt) {
                        win.reaskAt = -1;
                        question(player, win);
                    }
                }
                case CATCH -> {
                    if (win.copy == null || win.copy.isRemoved()) {
                        spawnCopy(player, win);
                        if (win.copy == null) over(player, win);
                    }
                    if (win.stage == Stage.CATCH && win.ball == null && tick - win.catchAt == THROW_AFTER) throwForThem(player, win);
                    if (win.stage == Stage.CATCH && win.copy != null && !win.copy.isRemoved()) {
                        if (win.outside != null) {
                            flight(player, win, win.copy);
                        } else {
                            thrown(player, win, win.copy);
                        }
                    }
                    if (win.stage == Stage.CATCH && win.ball == null) catchWait(player, win);
                }
                case BALL -> {
                    spares(player, win);
                    if (win.outside != null) {
                        catching(player, win);
                    } else if (tick >= win.sceneEnd) {
                        sceneDone(player, win);
                    }
                }
                case CAUGHT -> {
                    if (tick >= win.at) over(player, win);
                }
                case POOF -> {
                    if (win.poofAt >= 0 && tick >= win.poofAt) {
                        win.poofAt = -1;
                        PokemonEntity copy = win.copy;
                        if (copy != null && !copy.isRemoved()) {
                            poof(player, copy.position(), copy.getBbWidth(), copy.getBbHeight());
                        } else {
                            poof(player, win.boss.position(), win.boss.getBbWidth(), win.boss.getBbHeight());
                        }
                        SoloEntities.remove(player.getUUID(), KEY);
                        win.copy = null;
                        undress(win);
                        quietRecall(player, win, "gone in its puff of smoke");
                    }
                    if (win.poofAt < 0 && tick >= win.at) over(player, win);
                }
                case LEAVING -> {
                    if (win.outside.homeDue(player)) goesHome(player, win);
                }
                case HOME -> {
                    if (!win.handed && !win.given && win.outside.stoneDue(player)) {
                        win.handed = true;
                        win.held = SvRaidRewards.hand(player, win.outside.stone());
                    }
                    if (win.outside.rewardsDue(player)) rewards(player, win);
                }
                case REWARDS -> {
                    if (win.away && tick - win.shownAt >= SAFE_READING
                            && !player.level().dimension().location().toString().equals(RAID_DIMENSION))
                        WINS.remove(win.player);
                }
            }
        }
    }

    private static void outsideScene(ServerPlayer player, Win win) {
        if (!win.swapped && win.outside.copyDue()) {
            win.swapped = true;
            spawnCopy(player, win);
            RaidDenPlus.LOGGER.debug("{}: their copy of {} is there ({})", player.getName().getString(), win.name.getString(),
                    win.copy == null ? "none made" : "entity " + win.copy.getId());
        }
        if (win.swapped && !win.changed && win.outside.changeDue()) {
            win.changed = true;
            hide(win);
        }
        if (!win.changed || !win.outside.askDue(player)) return;
        if (win.copy != null) {
            ask(player, win);
        } else {
            over(player, win);
        }
    }

    private static void over(ServerPlayer player, Win win) {
        if (win.outside == null) {
            rewards(player, win);
            return;
        }
        SoloEntities.remove(win.player, KEY);
        win.copy = null;
        undress(win);
        win.stage = Stage.LEAVING;
        win.outside.leaves(player);
    }

    private static void goesHome(ServerPlayer player, Win win) {
        win.outside.home(player);
        win.away = true;
        win.level = player.serverLevel();
        win.out = player.position();
        win.stage = Stage.HOME;
        BattleHold.lock(player);
        win.outside.outside(player);
    }

    private static void swap(ServerPlayer player, Win win, boolean early) {
        win.swapped = true;
        hide(win);
        win.teraShown = early;
        spawnCopy(player, win);
        RaidDenPlus.LOGGER.debug("{}: their copy of {} stands in ({}){}", player.getName().getString(), win.name.getString(),
                win.copy == null ? "none made" : "entity " + win.copy.getId(),
                early ? ", early: the boss was already gone, in its Tera look till frame 85" : "");
        if (win.copy == null) noCopy(player, win);
    }

    private static void noCopy(ServerPlayer player, Win win) {
        poof(player, win.boss.position(), win.boss.getBbWidth(), win.boss.getBbHeight());
        win.stage = Stage.POOF;
        win.at = tick + POOF_TO_REWARDS;
        RaidDenPlus.LOGGER.debug("{}: no reward Pokémon, so no question; the rewards", player.getName().getString());
    }

    private static void ask(ServerPlayer player, Win win) {
        win.stage = Stage.ASK;
        boolean balls = question(player, win);
        RaidDenPlus.LOGGER.debug("{} asked whether to capture {}{}", player.getName().getString(), win.name.getString(),
                balls ? "" : " (no Poké Balls: No alone)");
    }

    private static boolean question(ServerPlayer player, Win win) {
        boolean balls = hasBalls(player);
        if (!balls) {
            player.displayClientMessage(Component.translatable("raid_den_plus.sv_raid.no_balls").withStyle(ChatFormatting.RED), true);
        }
        String species = win.name.getContents() instanceof TranslatableContents translatable ? translatable.getKey() : win.name.getString();
        RaidDenNetworkMessages.REWARD_PACKET.accept(player, 1F, species);
        return balls;
    }

    public static boolean respond(ServerPlayer player, boolean catchIt) {
        Win win = WINS.get(player.getUUID());
        if (win == null) return false;
        if (win.stage != Stage.ASK) return true;
        if (catchIt && !hasBalls(player)) {
            player.displayClientMessage(Component.translatable("raid_den_plus.sv_raid.no_balls").withStyle(ChatFormatting.RED), true);
            win.reaskAt = tick + CATCH_REASK;
            return true;
        }
        answer(player, catchIt ? YES : NO);
        return true;
    }

    private static void spawnCopy(ServerPlayer player, Win win) {
        Pokemon reward = win.reward;
        if (reward == null) {
            win.copy = null;
            return;
        }
        if (win.boss.isRemoved()) {
            RaidDenPlus.LOGGER.debug("{}: the boss entity is already gone ({}); their copy goes where it stood",
                    player.getName().getString(), win.boss.getRemovalReason());
        }
        try {
            dress(win);
            PokemonEntity copy = new PokemonEntity(win.level, reward, CobblemonEntities.POKEMON);
            copy.moveTo(win.boss.getX(), win.boss.getY(), win.boss.getZ(), win.boss.getYRot(), win.boss.getXRot());
            copy.setYHeadRot(win.boss.getYHeadRot());
            copy.setYBodyRot(win.boss.yBodyRot);
            copy.setNoAi(true);
            copy.setNoGravity(true);
            copy.setPersistenceRequired();
            copy.setInvulnerable(true);
            copy.getEntityData().set(PokemonEntity.getUNBATTLEABLE(), true);
            copy.getEntityData().set(PokemonEntity.getCOUNTS_TOWARDS_SPAWN_CAP(), false);
            win.copy = SoloEntities.spawnFor(player.getUUID(), win.level, KEY, copy);
        } catch (RuntimeException e) {
            win.copy = null;
            undress(win);
            RaidDenPlus.LOGGER.warn("Couldn't create {}'s copy of the raid boss", player.getName().getString(), e);
        }
    }

    private static void dress(Win win) {
        if (win.dressed || win.reward == null) return;
        Pokemon reward = win.reward;
        Pokemon boss = win.boss.getPokemon();
        win.scale = reward.getScaleModifier();
        win.aspects = new HashSet<>(reward.getForcedAspects());
        reward.setScaleModifier(boss.getScaleModifier());
        Set<String> look = new HashSet<>(win.aspects);
        if (win.outside == null) {
            for (String aspect : boss.getForcedAspects()) {
                if (win.teraShown || !SvRaidIntro.teraLook(aspect) && !aspect.equals("msd:dmax") && !aspect.equals(MaxRaids.GMAX_LOOK))
                    look.add(aspect);
            }
        }
        look.add("raid-boss");
        reward.setForcedAspects(look);
        win.itemShown = reward.getHeldItemVisible();
        if (win.outside != null) reward.setHeldItemVisible(false);
        win.dressed = true;
    }

    private static void undress(Win win) {
        if (!win.dressed || win.reward == null) return;
        win.reward.setScaleModifier(win.scale);
        win.reward.setForcedAspects(new HashSet<>(win.aspects));
        win.reward.setHeldItemVisible(win.itemShown);
        win.dressed = false;
    }

    private static void answer(ServerPlayer player, String option) {
        Win win = WINS.get(player.getUUID());
        if (win == null || win.stage != Stage.ASK) return;
        win.reaskAt = -1;
        if (option.equals(YES) && !hasBalls(player)) {
            player.displayClientMessage(Component.translatable("raid_den_plus.sv_raid.no_balls").withStyle(ChatFormatting.RED), true);
            RaidDenPlus.LOGGER.debug("{} said Yes with no Poké Balls: taken as No", player.getName().getString());
            option = NO;
        }
        if (option.equals(YES)) {
            boolean there = win.copy != null && !win.copy.isRemoved();
            if (!there) spawnCopy(player, win);
            String moved = holdsBall(player) ? " (a ball already in hand)" : ballToHand(player);
            win.stage = Stage.CATCH;
            win.catchAt = tick;
            PacketDistributor.sendToPlayer(player, new Catch(true));
            RaidDenPlus.LOGGER.debug("{} chose Catch{}", player.getName().getString(), moved);
            if (there && win.outside == null) {
                throwForThem(player, win);
                if (win.stage == Stage.CATCH) thrown(player, win, win.copy);
            }
        } else if (option.equals(NO)) {
            PokemonEntity copy = win.copy;
            Entity shown = copy != null && !copy.isRemoved() ? copy : win.boss;
            SvRaidFx.play(player, SvRaidFx.NO_CATCH, shown, shown.position(), win.tera, win.name, 0);
            win.stage = Stage.POOF;
            win.poofAt = tick + NO_CATCH_POOF;
            win.at = tick + NO_CATCH_TICKS - (win.outside == null ? 0 : win.outside.fades() + 2);
            RaidDenPlus.LOGGER.debug("{} said No: {} glows and goes in a puff of smoke", player.getName().getString(),
                    win.name.getString());
        }
    }

    public static boolean ballHit(EmptyPokeBallEntity ball, HitResult what) {
        if (WINS.isEmpty() || ball.getCaptureState() != EmptyPokeBallEntity.CaptureState.NOT
                || !(ball.getOwner() instanceof ServerPlayer player))
            return false;
        Win win = WINS.get(player.getUUID());
        if (win == null || win.stage != Stage.CATCH && win.stage != Stage.BALL) return false;
        if (win.stage != Stage.CATCH || win.copy == null || win.copy.isRemoved()) return true;
        if (win.outside == null) {
            sceneThrow(player, win, ball, win.copy);
        } else if ((win.ball == null || win.ball == ball) && what instanceof EntityHitResult on
                && (on.getEntity() == win.copy || byCopy(on.getEntity()) != null || HIDDEN.containsKey(on.getEntity()))) {
            hit(player, win, ball, win.copy, what.getLocation());
        }
        return true;
    }

    private static void flight(ServerPlayer player, Win win, PokemonEntity copy) {
        EmptyPokeBallEntity ball = win.ball;
        if (ball == null) {
            for (EmptyPokeBallEntity each : balls(player)) {
                if (each.getCaptureState() != EmptyPokeBallEntity.CaptureState.NOT) continue;
                win.ball = each;
                win.success = true;
                win.flight = aim(each, copy);
                RaidDenPlus.LOGGER.debug("{} threw a {} at their {} from {} blocks", player.getName().getString(), MaxCatch.ballId(each),
                        win.name.getString(), Math.round(each.position().distanceTo(copy.position())));
                return;
            }
            return;
        }
        spares(player, win);
        if (ball.isRemoved()) {
            RaidDenPlus.LOGGER.debug("{}'s ball went on its way to their {}: caught now", player.getName().getString(),
                    win.name.getString());
            caught(player, win);
        } else if (--win.flight <= 0) {
            hit(player, win, ball, copy, copy.position().add(0, copy.getBbHeight() * 0.5, 0));
        }
    }

    private static int aim(EmptyPokeBallEntity ball, PokemonEntity copy) {
        Vec3 at = ball.position();
        Vec3 go = ball.getDeltaMovement();
        double falls = ball.getGravity();
        for (int i = 1; i <= FLIGHT_MAX; i++) {
            Vec3 next = at.add(go);
            if (copy.getBoundingBox().contains(at) || copy.getBoundingBox().clip(at, next).isPresent()) return i + 3;
            if (ball.level()
                    .clip(new ClipContext(at, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, ball))
                    .getType() != HitResult.Type.MISS)
                break;
            at = next;
            go = go.scale(DRAG).add(0, -falls, 0);
        }
        Vec3 way = copy.position().add(0, copy.getBbHeight() * 0.5, 0).subtract(ball.position());
        int ticks = Math.clamp((int) Math.ceil(way.length() / Math.max(0.5, ball.getDeltaMovement().length())), FLIGHT_MIN, FLIGHT_MAX);
        double moved = 0;
        double fallen = 0;
        double keep = 1;
        double fall = 0;
        for (int i = 0; i < ticks; i++) {
            moved += keep;
            fallen += fall;
            keep *= DRAG;
            fall = fall * DRAG + 1;
        }
        ball.setDeltaMovement(way.add(0, falls * fallen, 0).scale(1 / moved));
        ball.hasImpulse = true;
        RaidDenPlus.LOGGER.debug("The throw would have missed: sent on to the Pokémon, {} ticks", ticks);
        return ticks + 2;
    }

    private static void hit(ServerPlayer player, Win win, EmptyPokeBallEntity ball, PokemonEntity copy, Vec3 at) {
        win.stage = Stage.BALL;
        win.ball = ball;
        win.success = true;
        win.at = tick;
        PacketDistributor.sendToPlayer(player, new Catch(false));
        try {
            ball.setCapturingPokemon(copy);
            ball.getEntityData().set(EmptyPokeBallEntity.Companion.getHIT_VELOCITY(), ball.getDeltaMovement().normalize());
            ball.getEntityData().set(EmptyPokeBallEntity.Companion.getHIT_TARGET_POSITION(), at);
            ((RaidCatchInvoker) (Object) ball).raid_den_plus$attemptCatch(copy);
            RaidDenPlus.LOGGER.debug("{}'s ball hit their {}: Cobblemon's catch", player.getName().getString(), win.name.getString());
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't start {}'s catch of {}; giving it to them", player.getName().getString(),
                    win.name.getString(), e);
            caught(player, win);
        }
    }

    private static void catching(ServerPlayer player, Win win) {
        EmptyPokeBallEntity ball = win.ball;
        String wrong = ball == null || ball.isRemoved() ? "its ball is gone"
                : ball.getCaptureState() == EmptyPokeBallEntity.CaptureState.BROKEN_FREE ? "its ball opened"
                        : tick - win.at >= CATCH_MAX ? "it hasn't ended" : null;
        if (wrong == null) return;
        RaidDenPlus.LOGGER.debug("{}'s catch of {} went wrong ({}): caught now", player.getName().getString(), win.name.getString(), wrong);
        caught(player, win);
    }

    private static void thrown(ServerPlayer player, Win win, PokemonEntity copy) {
        for (EmptyPokeBallEntity ball : balls(player)) {
            if (ball.getCaptureState() != EmptyPokeBallEntity.CaptureState.NOT) continue;
            sceneThrow(player, win, ball, copy);
            return;
        }
    }

    private static void sceneThrow(ServerPlayer player, Win win, EmptyPokeBallEntity ball, PokemonEntity copy) {
        win.stage = Stage.BALL;
        win.ball = ball;
        win.at = tick;
        PacketDistributor.sendToPlayer(player, new Catch(false));
        Vec3 from = ball.position();
        String id = MaxCatch.ballId(ball);
        CaptureContext result;
        try {
            result = MaxCatch.result(player, ball, copy);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Raid catch logic failed for {}; treating it as caught", player.getName().getString(), e);
            result = new CaptureContext(3, true, false);
        }
        win.success = result.isSuccessfulCapture();
        ball.discard();
        if (win.max) MaxCatch.send(player, copy, id, from, result, false);
        win.sceneEnd = tick + (win.max ? MaxCatch.ticks(MaxCatch.shakes(result), win.success)
                : TeraCatch.send(player, copy, id, win.tera, result, false));
        RaidDenPlus.LOGGER.debug("{} threw a {} at their {} from {} blocks: " + "{} after a capture scene of {} ticks",
                player.getName().getString(), id, win.name.getString(), Math.round(from.distanceTo(copy.position())),
                win.success ? "caught" : "breaks free", win.sceneEnd - tick);
    }

    private static void sceneDone(ServerPlayer player, Win win) {
        win.sceneEnd = Long.MAX_VALUE;
        if (win.success) {
            RaidDenPlus.LOGGER.debug("{}: the capture has played: {} caught", player.getName().getString(), win.name.getString());
            caught(player, win);
            win.at = tick;
            return;
        }
        SoloEntities.remove(player.getUUID(), KEY);
        win.copy = null;
        undress(win);
        quietRecall(player, win, "broke free and went");
        RaidDenPlus.LOGGER.debug("{}: the capture has played: {} broke free; the rewards", player.getName().getString(),
                win.name.getString());
        rewards(player, win);
    }

    private static List<EmptyPokeBallEntity> balls(ServerPlayer player) {
        return player.level()
                .getEntitiesOfClass(EmptyPokeBallEntity.class, player.getBoundingBox().inflate(48),
                        b -> !b.isRemoved() && b.getOwner() == player);
    }

    private static void spares(ServerPlayer player, Win win) {
        if (win.ball == null) return;
        for (EmptyPokeBallEntity ball : balls(player)) {
            if (ball == win.ball || ball.getCaptureState() != EmptyPokeBallEntity.CaptureState.NOT) continue;
            ball.discard();
            if (player.hasInfiniteMaterials()) continue;
            ItemStack back = new ItemStack(ball.getPokeBall().item());
            if (!player.getInventory().add(back) && !back.isEmpty()) player.drop(back, false);
        }
    }

    private static void caught(ServerPlayer player, Win win) {
        if (win.reward == null) {
            SoloEntities.remove(player.getUUID(), KEY);
            win.copy = null;
            over(player, win);
            return;
        }
        givePokemon(player, win);
        if (win.stage != Stage.CAUGHT) {
            win.stage = Stage.CAUGHT;
            win.at = tick;
        }
    }

    private static void givePokemon(ServerPlayer player, Win win) {
        Pokemon pokemon = win.reward;
        EmptyPokeBallEntity ball = win.ball;
        if (ball != null && !ball.isRemoved()) ball.discard();
        SoloEntities.remove(player.getUUID(), KEY);
        win.copy = null;
        quietRecall(player, win, "caught");
        undress(win);
        if (ball != null && ball.getCaptureFuture().getNow(false)) win.pokemonGiven = true;
        if (pokemon == null || win.pokemonGiven) return;
        win.pokemonGiven = true;
        try {
            if (ball != null) {
                pokemon.setCaughtBall(ball.getPokeBall());
                for (var effect : ball.getPokeBall().getEffects()) {
                    effect.apply(player, pokemon);
                }
            }
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("The ball's effects on {}'s caught {} failed", player.getName().getString(),
                    pokemon.getSpecies().getName(), e);
        }
        try {
            makeRoom(player);
            PlayerExtensionsKt.party(player).add(pokemon);
            if (ball != null) CobblemonEvents.POKEMON_CAPTURED.post(new PokemonCapturedEvent(pokemon, player, ball));
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Giving {} their caught {} failed", player.getName().getString(), pokemon.getSpecies().getName(), e);
        }
        RaidDenPlus.LOGGER.debug("{} caught {} (level {}, Tera {}), given here", player.getName().getString(),
                pokemon.getSpecies().getName(), pokemon.getLevel(), win.tera);
    }

    private static void makeRoom(ServerPlayer player) {
        if (PlayerExtensionsKt.party(player).getFirstAvailablePosition() != null) return;
        PCStore pc = PlayerExtensionsKt.pc(player);
        if (pc.getFirstAvailablePosition() != null) return;
        int waiting = pc.getBackupStore().getPokemon().size();
        pc.resize(pc.getBoxes().size() + 1 + waiting / ConstantsKt.POKEMON_PER_BOX, true, pokemon -> Unit.INSTANCE);
        pc.sendTo(player);
        RaidDenPlus.LOGGER.info("{}'s party and PC were full: their PC has {} boxes now, for the Pokémon they caught",
                player.getName().getString(), pc.getBoxes().size());
    }

    private static void catchWait(ServerPlayer player, Win win) {
        long waited = tick - win.catchAt;
        if (waited <= 0 || waited % 20 != 0) return;
        String why = !hasBalls(player) ? "no Poké Balls left"
                : !holdsBall(player) && waited >= CATCH_IDLE ? "no ball in hand or thrown for " + waited / 20 + " s"
                        : waited >= CATCH_MAX_WAIT ? "no ball thrown for " + waited / 20 + " s" : null;
        if (why != null) reask(player, win, why, REASK);
    }

    private static void reask(ServerPlayer player, Win win, String why, int after) {
        win.stage = Stage.ASK;
        win.reaskAt = tick + after;
        PacketDistributor.sendToPlayer(player, new Catch(false));
        RaidDenPlus.LOGGER.debug("{}: back to the capture question ({})", player.getName().getString(), why);
    }

    private static void throwForThem(ServerPlayer player, Win win) {
        if (win.copy == null || !balls(player).isEmpty()) return;
        if (!holdsBall(player)) ballToHand(player);
        InteractionHand hand = player.getMainHandItem().getItem() instanceof PokeBallItem ? InteractionHand.MAIN_HAND
                : InteractionHand.OFF_HAND;
        ItemStack ball = player.getItemInHand(hand);
        if (ball.getItem() instanceof PokeBallItem) {
            player.lookAt(EntityAnchorArgument.Anchor.EYES, win.copy.position().add(0, win.copy.getBbHeight() * 0.5, 0));
            player.gameMode.useItem(player, player.serverLevel(), ball, hand);
            player.swing(hand, true);
        }
        if (!balls(player).isEmpty()) return;
        player.displayClientMessage(Component.translatable("cobblemon.battle.throw_pokeball_prompt"), true);
        RaidDenPlus.LOGGER.debug("{}'s ball couldn't be thrown for them: they throw it", player.getName().getString());
    }

    private static boolean holdsBall(ServerPlayer player) {
        return player.getMainHandItem().getItem() instanceof PokeBallItem || player.getOffhandItem().getItem() instanceof PokeBallItem;
    }

    private static String ballToHand(ServerPlayer player) {
        Inventory inv = player.getInventory();
        int from = -1;
        for (int i = 0; i < inv.items.size(); i++) {
            ItemStack each = inv.items.get(i);
            if (!(each.getItem() instanceof PokeBallItem)) continue;
            if (from < 0) from = i;
            if (each.is(CobblemonItems.MASTER_BALL)) continue;
            from = i;
            break;
        }
        if (from >= 0) {
            int i = from;
            if (Inventory.isHotbarSlot(i)) {
                inv.selected = i;
                player.connection.send(new ClientboundSetCarriedItemPacket(i));
                return " (hotbar slot " + i + " selected)";
            }
            ItemStack held = inv.items.get(inv.selected);
            inv.items.set(inv.selected, inv.items.get(i));
            inv.items.set(i, held);
            player.inventoryMenu.broadcastChanges();
            return " (a ball moved from slot " + i + " to the hand)";
        }
        ItemStack ball = CarriedBalls.takeFromStorage(player);
        if (ball.isEmpty()) return "";
        ItemStack held = inv.items.get(inv.selected);
        inv.items.set(inv.selected, ball);
        if (!held.isEmpty()) inv.placeItemBackInInventory(held);
        player.inventoryMenu.broadcastChanges();
        return " (a ball taken out of a storage item they carry)";
    }

    private static boolean hasBalls(ServerPlayer player) {
        return CarriedBalls.any(player);
    }

    private static void poof(ServerPlayer player, Vec3 at, float width, float height) {
        ServerLevel level = (ServerLevel) player.level();
        double r = Math.max(0.3, width * 0.4);
        double h = Math.max(0.6, height);
        int layers = Math.max(2, Math.min(6, (int) Math.ceil(h / 0.8)));
        for (int i = 0; i < layers; i++) {
            double y = at.y + h * (i + 0.5) / layers;
            level.sendParticles(player, ParticleTypes.POOF, true, at.x, y, at.z, 10 + (int) (r * 8), r, h / layers * 0.5, r, 0.04);
            level.sendParticles(player, ParticleTypes.CLOUD, true, at.x, y, at.z, 4 + (int) (r * 4), r * 0.8, h / layers * 0.4, r * 0.8,
                    0.02);
        }
        player.connection.send(new ClientboundSoundPacket(
                Holder.direct(SoundEvent.createVariableRangeEvent(ResourceLocation.withDefaultNamespace("entity.generic.extinguish_fire"))),
                SoundSource.NEUTRAL, at.x, at.y + h / 2, at.z, 0.7f, 1.2f, level.getRandom().nextLong()));
    }

    static boolean winning(ServerPlayer player) {
        return WINS.containsKey(player.getUUID());
    }

    public static boolean raiding(ServerPlayer player) {
        if (WINS.containsKey(player.getUUID())) return true;
        RaidInstance raid = SvRaidAccess.raidOf(player);
        return raid != null && SvRaidAccess.ours(raid);
    }

    private static void quietRecall(ServerPlayer player, Win win, String why) {
        if (win.recalled) return;
        win.recalled = true;
        List<String> mine = new ArrayList<>();
        for (Pokemon pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) {
            PokemonEntity out = pokemon == null ? null : pokemon.getEntity();
            if (out == null || out.isRemoved()) continue;
            mine.add(pokemon.getSpecies().getName());
            pokemon.recall();
        }
        int helpers = SvRaidHelpers.quietRecall(player.getUUID());
        RaidDenPlus.LOGGER.debug("{}: the boss {}; their Pokémon sent away quietly {} and {} helper Pokémon", player.getName().getString(),
                why, mine, helpers);
    }

    private static void rewards(ServerPlayer player, Win win) {
        quietRecall(player, win, "done with (the rewards)");
        SvRaidRewards.Got got = win.given ? SvRaidRewards.Got.NOTHING : roll(player, win);
        win.given = true;
        win.shownAt = tick;
        SvRaidRewards.give(player, win.held ? got.butFirst() : got, win.outside != null);
        boolean caught = win.stage == Stage.CAUGHT || win.pokemonGiven;
        Pokemon shown = caught && win.reward != null ? win.reward : win.boss.getPokemon();
        win.stage = Stage.REWARDS;
        SoloEntities.remove(player.getUUID(), KEY);
        BattleHold.unlock(player);
        PacketDistributor.sendToPlayer(player, new Rewards(win.outside == null || caught ? win.name : win.outside.boss(), win.stars, win.outside == null ? win.tera : win.outside.card(),
                got.items(), false, caught, shown.getSpecies().getResourceIdentifier().toString(), List.copyOf(shown.getAspects())));
        RaidDenPlus.LOGGER.debug("{}'s rewards ({} star(s)): {}", player.getName().getString(), win.stars, got);
    }

    private static SvRaidRewards.Got roll(ServerPlayer player, Win win) {
        SvRaidRewards.Got got = SvRaidRewards.roll(player, win.raidBoss, win.stars, win.type, beaten(win), win.host, win.max,
                win.outside != null);
        return win.outside == null ? got : SvRaidRewards.first(win.outside.stone(), got);
    }

    private static Pokemon beaten(Win win) {
        return win.outside != null && win.reward != null ? win.reward : win.boss.getPokemon();
    }

    private static void next(ServerPlayer player) {
        if (PREVIEW.remove(player.getUUID())) {
            RaidDenPlus.LOGGER.debug("{}: the rewards preview closed", player.getName().getString());
            return;
        }
        Win win = WINS.get(player.getUUID());
        if (win == null || win.stage != Stage.REWARDS) return;
        WINS.remove(player.getUUID());
        SoloEntities.remove(player.getUUID(), KEY);
        if (win.outside != null) {
            win.outside.home(player);
        } else {
            home(player);
        }
    }

    public static void home(ServerPlayer player) {
        try {
            RaidUtils.leaveRaid(player);
            if (player.level().dimension().location().toString().equals(RAID_DIMENSION)) {
                if (!SvRaidReturn.home(player, "the rewards' Next")) ((IRaidTeleporter) player).crd_returnHome();
                RaidDenPlus.LOGGER.debug("{} back home from the raid", player.getName().getString());
            }
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't send {} home through Raid Dens", player.getName().getString(), e);
        }
    }

    private static void left(ServerPlayer player, String why) {
        PREVIEW.remove(player.getUUID());
        Win win = WINS.remove(player.getUUID());
        if (win == null) return;
        if (win.outside != null) {
            exp(player, win);
            if (player.isDeadOrDying() && !win.given) {
                win.owed = true;
                WINS.put(win.player, win);
                SoloEntities.remove(win.player, KEY);
                return;
            }
            win.outside.left(player);
        }
        SoloEntities.remove(player.getUUID(), KEY);
        BattleHold.unlock(player);
        if ((win.stage == Stage.BALL || win.stage == Stage.CATCH) && win.success) givePokemon(player, win);
        undress(win);
        quietRecall(player, win, "left behind (" + why + ")");
        if (win.given || win.stage == Stage.REWARDS) return;
        win.given = true;
        SvRaidRewards.Got got = roll(player, win);
        SvRaidRewards.give(player, win.held ? got.butFirst() : got, win.outside != null);
        RaidDenPlus.LOGGER.debug("{} {} before the rewards screen, so given now: {}", player.getName().getString(), why, got);
    }

    private static @Nullable Win byCopy(@Nullable Entity entity) {
        if (entity == null || WINS.isEmpty()) return null;
        for (Win win : WINS.values()) {
            if (win.copy == entity) return win;
        }
        return null;
    }

    private static @Nullable Pokemon buildReward(@Nullable RaidBoss raidBoss, ServerPlayer player) {
        if (raidBoss == null) return null;
        try {
            return raidBoss.getRewardPokemon(player);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Raid Dens couldn't create {}'s reward Pokémon", player.getName().getString(), e);
            return null;
        }
    }

    static int raidStars(RaidInstance raid) {
        return stars(raid.boss());
    }

    private static int stars(@Nullable RaidBoss raidBoss) {
        return raidBoss == null ? 1 : raidBoss.getTier().ordinal() + 1;
    }

    private static String tera(Pokemon pokemon) {
        try {
            return pokemon.getTeraType().showdownId();
        } catch (RuntimeException e) {
            return "normal";
        }
    }

    private static LiteralArgumentBuilder<CommandSourceStack> command() {
        return Commands.literal("raidwin").executes(SvRaidWin::winNow);
    }

    private static LiteralArgumentBuilder<CommandSourceStack> shinyCommand() {
        return Commands.literal("raidshiny")
                .executes(ctx -> shinies(ctx, 20000))
                .then(Commands.argument("rolls", IntegerArgumentType.integer(1, 200000))
                        .executes(ctx -> shinies(ctx, IntegerArgumentType.getInteger(ctx, "rolls"))));
    }

    private static int shinies(CommandContext<CommandSourceStack> ctx, int rolls) {
        ServerPlayer player = ctx.getSource().getPlayer();
        if (player == null) return 0;
        Set<RaidTier> done = new HashSet<>();
        for (ResourceLocation id : List.copyOf(CustomRaidRegistries.RAID_REGISTRY.getAll())) {
            RaidTier tier = SvRaidTiers.tierOf(id);
            if (tier == null || !done.add(tier)) continue;
            CustomRaidRegistries.RAID_REGISTRY.requestRaidBoss(id).thenAccept(found -> ctx.getSource().getServer().execute(() -> {
                RaidBoss boss = found.orElse(null);
                int shiny = 0;
                for (int i = 0; boss != null && i < rolls; i++) {
                    Pokemon made = buildReward(boss, player);
                    if (made != null && made.getShiny()) shiny++;
                }
                String said = "Shiny rolls: " + tier + " " + id + ", set to 1 in " + (boss == null ? "no boss" : boss.getShinyRate()) + ": "
                        + shiny + " shiny of " + rolls;
                RaidDenPlus.LOGGER.debug(said);
                player.sendSystemMessage(Component.literal(said));
            }));
        }
        return done.size();
    }

    private static LiteralArgumentBuilder<CommandSourceStack> previewCommand() {
        return Commands.literal("raidrewards")
                .executes(ctx -> preview(ctx, 6, "electric"))
                .then(Commands.argument("stars", IntegerArgumentType.integer(1, 7))
                        .executes(ctx -> preview(ctx, IntegerArgumentType.getInteger(ctx, "stars"), "electric"))
                        .then(Commands.argument("type", StringArgumentType.word())
                                .executes(ctx -> preview(ctx, IntegerArgumentType.getInteger(ctx, "stars"),
                                        StringArgumentType.getString(ctx, "type")))));
    }

    public static boolean finishAtOne(RaidInstance raid, ServerPlayer player, PokemonBattle battle) {
        if (player == null || battle == null) return false;
        try {
            finish(raid, player, battle);
            RaidDenPlus.LOGGER.debug("The shared battle's boss was beaten at 1 HP (by {})", player.getName().getString());
            return true;
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't finish the raid boss at 1 HP", e);
            return false;
        }
    }

    private static void finish(RaidInstance raid, ServerPlayer player, PokemonBattle battle) {
        raid.syncHealth(player, battle, raid.getMaxHealth() + 1f);
        PokemonEntity boss = raid.getBossEntity();
        if (boss != null) boss.getPokemon().setCurrentHealth(0);
    }

    private static LiteralArgumentBuilder<CommandSourceStack> hpCommand() {
        return Commands.literal("raidhp")
                .then(Commands.argument("percent", IntegerArgumentType.integer(1, 99))
                        .executes(ctx -> hpNow(ctx, IntegerArgumentType.getInteger(ctx, "percent"))));
    }

    private static int hpNow(CommandContext<CommandSourceStack> ctx, int percent) {
        ServerPlayer player = ctx.getSource().getPlayer();
        if (player == null) return 0;
        try {
            RaidInstance duel = MegaRaids.duelOf(player);
            RaidInstance raid = duel != null ? duel : SvRaidAccess.raidOf(player);
            PokemonBattle battle = BattleRegistry.getBattleByParticipatingPlayer(player);
            if (raid == null || battle == null) {
                ctx.getSource().sendFailure(Component.literal("Not battling a raid boss (start the raid's battle first)."));
                return 0;
            }
            float current = raid.getCurrentHealth();
            float target = raid.getMaxHealth() * percent / 100f;
            if (target >= current) {
                ctx.getSource().sendFailure(Component.literal("The raid's HP is already at or below " + percent + "%."));
                return 0;
            }
            raid.syncHealth(player, battle, current - target);
            RaidDenPlus.LOGGER.debug("Dev raid HP by {}: {} -> {} ({}%)", player.getName().getString(), Math.round(current),
                    Math.round(raid.getCurrentHealth()), percent);
            return 1;
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Dev raid HP failed", e);
            ctx.getSource().sendFailure(Component.literal("Couldn't: " + e));
            return 0;
        }
    }

    private static int winNow(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer player = ctx.getSource().getPlayer();
        if (player == null) return 0;
        try {
            RaidInstance raid = SvRaidAccess.raidOf(player);
            PokemonBattle battle = BattleRegistry.getBattleByParticipatingPlayer(player);
            if (raid == null || battle == null) {
                ctx.getSource().sendFailure(Component.literal("Not battling a raid boss (start the raid's battle first)."));
                return 0;
            }
            finish(raid, player, battle);
            RaidDenPlus.LOGGER.debug("Dev raid win by {}: shared HP set to 0", player.getName().getString());
            return 1;
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Dev raid win failed", e);
            ctx.getSource().sendFailure(Component.literal("Couldn't: " + e));
            return 0;
        }
    }

    static int preview(CommandContext<CommandSourceStack> ctx, int stars, String type) {
        ServerPlayer player = ctx.getSource().getPlayer();
        if (player == null) return 0;
        SvRaidRewards.Got got = SvRaidRewards.roll(player, stars, type, null, true, type.equalsIgnoreCase(MaxRaids.STELLAR));
        PREVIEW.add(player.getUUID());
        PacketDistributor.sendToPlayer(player, new Rewards(Component.translatable("cobblemon.species.magnezone.name"), stars, type,
                got.items(), true, false, "cobblemon:magnezone", List.of()));
        RaidDenPlus.LOGGER.debug("A {} star card preview for {}: {}", stars, player.getName().getString(), got);
        return 1;
    }
}
