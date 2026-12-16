package dev.raiddenplus.compat;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.CobblemonEntities;
import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.events.pokemon.PokemonCapturedEvent;
import com.cobblemon.mod.common.api.pokeball.catching.CaptureContext;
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
import dev.raiddenplus.compat.svwin.RaidCatchInvoker;
import dev.raiddenplus.dev.DevCommands;
import dev.raiddenplus.battle.BattleHold;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.solo.SoloEntities;
import io.netty.buffer.ByteBuf;
import kotlin.Unit;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.chat.ComponentSerialization;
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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server side of a won Tera raid in the Scarlet/Violet dens: the capture prompt and the rewards. The throw's view, the flash and the
 * rewards screen are SvRaidWinClient's and screen.RaidRewardsScreen's.
 * <ul>
 * <li>The boss doesn't faint. When the shared HP hits 0, Raid Dens' battle leaves the boss's Pokémon at 0 HP, and three seconds
 *     later RaidInstance.stopInstance(true) sets the boss's health to 0, and closeInstance blows it away a tick after (explosion
 *     particle and discard). In our dens (RaidWinBossHealthMixin, RaidWinInstanceMixin) none of that happens: the boss stays on its
 *     plinth, healed, until nobody of its win is left in the den, and then SvRaidCleanup discards it. It's never saved either
 *     (SvRaidCleanup). Nor does the battle's last hit kill it: Pokemon.setCurrentHealth(0), from Raid Dens' damage and Cobblemon's
 *     faint, would set the entity's own health to 0, so every client would play Cobblemon's faint and the boss would be removed
 *     before the copy stands in; RaidWinBossFaintMixin skips that for our bosses (skipsFaint). The rest
 *     of stopInstance runs as normal (the raid counts as won and cleared, with its stats and advancements), but the reward
 *     (RewardHandler.sendRewardMessage: the catch overlay and raid pouch) is handled here instead (RaidWinRewardMixin), using the
 *     reward Pokémon Raid Dens rolled for each player. The players' raid battles are stopped straight away.</li>
 * <li>Each player separately, once their battle has closed (ASK_AFTER): the boss they see becomes their own copy (the real one is
 *     hidden from them by RaidWinTrackedMixin, and the copy is visible only to them through solo.SoloEntities), and Raid Dens' own
 *     reward pop-up asks whether to catch it (Catch or Pass); its answer comes to respond (RewardResponseMixin).</li>
 * <li>Pass: their copy vanishes in a puff of smoke that only they see and hear, then the rewards appear.</li>
 * <li>Catch needs a Poké Ball in hand (Raid Dens' button checks, and so does respond). Without any ball they're told so each time
 *     it's asked, and can only Pass. A Catch given after their last ball is gone counts as Pass.</li>
 * <li>Catch: Cobblemon's "Throw a Poké Ball" message, and they throw the ball in their hand. The question comes back if they have
 *     no ball in hand and throw nothing for CATCH_IDLE, if nothing is thrown at all for CATCH_MAX_WAIT, or if their last ball is
 *     gone. Their copy is the reward Pokémon itself, dressed as the boss (its size and forced aspects) until caught, with the
 *     raid's Tera type. The catch is Cobblemon's own: the throw, the hit, the suck-in, three
 *     shakes, the stars and the click. Only a few things are ours: the ball flies an arc that ends on their copy whatever is in the
 *     way (guide), its hit can't be refused (ballHit, hit), it always catches (POKE_BALL_CAPTURE_CALCULATED), and if the ball
 *     disappears or never finishes the Pokémon is still given (caught). Extra balls come back to them, nobody else's ball touches
 *     their copy, and other players don't see it. Once caught (POKEMON_CAPTURED) its own size and aspects return and the rewards
 *     appear.</li>
 * <li>In a Max den the catch is Sword's (MaxCatch, MaxCatchClient). As soon as they throw, Cobblemon's ball is removed (maxThrow),
 *     the result is worked out by Cobblemon's catch logic with the sure catch above, and Sword's full sequence plays on their client
 *     with their own model throwing. The Pokémon is given, or lost, when it finishes (maxDone).</li>
 * <li>EXP: every raider's whole party gets EXP at the win (SvRaidExp).</li>
 * <li>Rewards replace Raid Dens' pouch: SvRaidRewards, rolled by star once for each player (or from the boss file's loot_table when
 *     it has one), into the inventory with any overflow dropped at their feet.</li>
 * <li>Next (sent at the peak of the client's white flash) takes them out of the raid and back where they stood before it.</li>
 * </ul>
 * A player who logs out or leaves the den before the rewards gets their roll then without the screen, and the Pokémon too if they
 * had already thrown the ball. Dev builds add commands to win the current raid and to preview the rewards screen.
 */
public final class SvRaidWin {
    /** The capture answers: Catch and Pass on Raid Dens' reward pop-up (respond). */
    public static final String PREFIX = "sv_raid_win_", YES = PREFIX + "yes", NO = PREFIX + "no";
    /** SoloEntities' key for each player's copy of the boss. */
    static final String KEY = "sv_raid_win", RAID_DIMENSION = "cobblemonraiddens:raid_dimension";
    /**
     * In ticks: from the battle closing to the question, before asking again, from the puff to the rewards, and the longest a raid
     * battle is left running after the win before it is stopped here.
     */
    private static final int ASK_AFTER = 30, REASK = 40, POOF_TO_REWARDS = 40, BATTLE_STOP = 100;
    /**
     * Lengths of the game's scenes in ticks (SvRaidFx; the game runs at 60 frames a second): the beaten scene (ej_raid_win01, 334
     * frames) and the point its Tera look goes (frame 85, where the copy takes the boss's place), and the No scene
     * (ej_raid_no_hokaku01, 220 frames) and the point the boss vanishes in smoke (frame 100).
     */
    static final int BEATEN_TICKS = 112, BEATEN_SWAP = 28, NO_CATCH_POOF = 33, NO_CATCH_TICKS = 74;
    /**
     * The longest wait for Cobblemon's catch (it takes about 200 ticks from the hit), and the fewest and most ticks the guided
     * ball's flight may take.
     */
    private static final int CATCH_MAX = 300, FLIGHT_MIN = 3, FLIGHT_MAX = 40;
    /** Ticks before the question comes back: with no ball in either hand, with nothing thrown at all, and after a Catch with no ball in hand. */
    private static final int CATCH_IDLE = 600, CATCH_MAX_WAIT = 2400, CATCH_REASK = 20;
    private static final double FLIGHT_SPEED = 1.25, DRAG = 0.99;

    /** Server to client: the throw has started (the client lets go of the question's shot and faces the copy) or is over. */
    public record Catch(boolean on) implements CustomPacketPayload {
        public static final Type<Catch> TYPE = new Type<>(RaidDenPlus.id("sv_raid_catch"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Catch> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Catch::on, Catch::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * Server to client: the rewards screen, with the boss's name, the stars, its Tera type id and the items given. preview marks a dev
     * preview, caught shows You Caught instead of You Defeated, and species and aspects are the Pokémon the screen draws (the one
     * caught, or else the boss).
     */
    public record Rewards(Component name, int stars, String tera, List<RewardItem> items, boolean preview, boolean caught, String species,
                          List<String> aspects) implements CustomPacketPayload {
        public static final Type<Rewards> TYPE = new Type<>(RaidDenPlus.id("sv_raid_rewards"));
        private static final StreamCodec<RegistryFriendlyByteBuf, List<RewardItem>> ITEMS = RewardItem.STREAM_CODEC.apply(ByteBufCodecs.list());
        private static final StreamCodec<ByteBuf, List<String>> STRINGS = ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list());
        // StreamCodec.composite only goes up to 6 fields, so this one is written by hand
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

    /** Client to server: Next on the rewards screen, at the flash's white. */
    public record Next() implements CustomPacketPayload {
        public static final Type<Next> TYPE = new Type<>(RaidDenPlus.id("sv_raid_next"));
        public static final StreamCodec<FriendlyByteBuf, Next> CODEC = StreamCodec.unit(new Next());

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** CATCH: waiting for the throw or the ball is in flight. BALL: it has hit and Cobblemon's catch is running. */
    private enum Stage { WAIT, ASK, CATCH, BALL, CAUGHT, POOF, REWARDS }

    /** One player's win: the raid's real (shared) boss, their reward Pokémon and their copy of the boss. */
    private static final class Win {
        final UUID player;
        final RaidBoss raidBoss;
        final PokemonEntity boss;
        final ServerLevel level;
        final Component name;
        final int stars;
        final String tera;
        @Nullable Pokemon reward;
        @Nullable PokemonEntity copy;
        Stage stage = Stage.WAIT;
        /** at is when the win came (later, when the rewards are due); free is when their battle was first seen gone (-1 until then). */
        long at, reaskAt = -1, free = -1, poofAt = -1;
        /** When the throw began (Yes). */
        long catchAt;
        /** Whether they hosted the raid, and whether the boss stood in a Max den (Sword's capture, MaxCatch). */
        boolean host, max;
        /** Sword's capture in Max dens: the tick it finishes on their client (-1 before the throw), and whether it catches. */
        long maxEnd = -1;
        boolean maxSuccess;
        boolean given, dressed, swapped, pokemonGiven, teraShown, recalled;
        /** The ball they threw, and its guided flight onto the copy (guide): position, motion and ticks left. */
        @Nullable EmptyPokeBallEntity ball;
        Vec3 flightAt = Vec3.ZERO, flightMotion = Vec3.ZERO;
        int flightLeft;
        float scale;
        Set<String> aspects = Set.of();

        Win(UUID player, RaidBoss raidBoss, PokemonEntity boss, Component name, int stars, String tera, @Nullable Pokemon reward, long at) {
            this.player = player;
            this.raidBoss = raidBoss;
            this.boss = boss;
            this.level = (ServerLevel) boss.level();
            this.name = name;
            this.stars = stars;
            this.tera = tera;
            this.reward = reward;
            this.at = at;
            this.max = MaxCatch.on(level, boss.position());
        }
    }

    private static final Map<UUID, Win> WINS = new ConcurrentHashMap<>();
    /** Where each player's last won boss stood, for a dev command when nothing is nearby. */
    private static final Map<UUID, Vec3> LAST_BOSS = new ConcurrentHashMap<>();

    static @Nullable Vec3 lastBossSpot(UUID player) {
        return LAST_BOSS.get(player);
    }

    /** For SvRaidCleanup: whether this is the boss of a win still going on for a player who is online and in its den. */
    static boolean inWin(Entity boss) {
        if (WINS.isEmpty() || boss.getServer() == null) return false;
        for (Win win : WINS.values()) {
            if (win.boss != boss) continue;
            ServerPlayer player = boss.getServer().getPlayerList().getPlayer(win.player);
            if (player != null && !player.isRemoved() && player.level() == boss.level()) return true;
        }
        return false;
    }

    /** The copy of the boss a player currently sees, or null. */
    static @Nullable PokemonEntity copyOf(UUID player) {
        Win win = WINS.get(player);
        return win == null || win.copy == null || win.copy.isRemoved() ? null : win.copy;
    }
    /** The real bosses of won raids, and who they're hidden from (each sees their own copy instead). */
    private static final Map<Entity, Set<UUID>> HIDDEN = Collections.synchronizedMap(new WeakHashMap<>());
    /** Players looking at a dev preview of the rewards screen; their Next does nothing else. */
    private static final Set<UUID> PREVIEW = ConcurrentHashMap.newKeySet();
    /** The raid currently being stopped as a win in one of our dens (between stopping and stopped), its players and their rolled rewards. */
    private static @Nullable RaidInstance stopping;
    /** Raids won in our dens, whose boss Raid Dens' closeInstance (the tick after the win) leaves standing too. */
    private static final Set<RaidInstance> STANDING = Collections.newSetFromMap(new WeakHashMap<>());
    private static final List<ServerPlayer> STOPPING = new ArrayList<>();
    private static final Map<UUID, Pokemon> CLAIMED = new HashMap<>();
    /** Each won raid and the players it has already counted as a win for. */
    private static final Map<RaidInstance, Set<UUID>> WON = new WeakHashMap<>();
    private static long tick;

    public static void register() {
        PayloadTypeRegistry.playS2C().register(Catch.TYPE, Catch.CODEC);
        PayloadTypeRegistry.playS2C().register(Rewards.TYPE, Rewards.CODEC);
        PayloadTypeRegistry.playC2S().register(Next.TYPE, Next.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Next.TYPE, (payload, context) -> next(context.player()));
        SvRaidReturn.register();
        SvRaidFx.register();
        MaxCatch.register();
        SvRaidRewards.init();
        SvRaidExp.init();
        SvRaidStars.init();
        SvRaidCleanup.init();
        ServerTickEvents.END_SERVER_TICK.register(SvRaidWin::tick);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> left(handler.getPlayer(), "logged out"));
        ServerLifecycleEvents.SERVER_STOPPED.register(stopped -> {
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
            // A player's own ball on their own copy never gets here (ballHit). Nobody else's ball touches a copy, and the real boss of
            // a won raid is never caught, since each player catches their own copy.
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
                    || !win.reward.getUuid().equals(event.getPokemon().getUuid())) return Unit.INSTANCE;
            undress(win);
            win.copy = null;
            win.pokemonGiven = true;
            win.stage = Stage.CAUGHT;
            win.at = tick;
            quietRecall(player, win, "caught");
            RaidDenPlus.LOGGER.debug("{} caught {} (level {}, Tera {})", player.getName().getString(), event.getPokemon().getSpecies().getName(),
                    event.getPokemon().getLevel(), win.tera);
            return Unit.INSTANCE;
        });
        // A player's Terastallization in our raid dens plays the normal Tera sequence (arena.ArenaShow), as in any battle; the
        // game's Tera scene (SvRaidFx.TERA) is only used by a dev command.
        DevCommands.register(dev -> dev.then(command()).then(hpCommand()).then(shinyCommand()).then(previewCommand()).then(MaxCatch.command()));
    }

    // ------------------------------------------------------------------ the boss stays up (svwin mixins)
    /**
     * Whether this is a Raid Dens boss in one of our dens: its raid id is set, it is in the raid dimension and our den's marker is
     * under it. The marker is only read there and with the boss's chunk loaded, so this never loads a distant chunk.
     */
    public static boolean keeps(@Nullable Entity entity) {
        if (!(entity instanceof PokemonEntity pokemon) || entity.level().isClientSide()) return false;
        if (!entity.level().dimension().location().toString().equals(RAID_DIMENSION) || !entity.level().isLoaded(entity.blockPosition())) return false;
        return ((IRaidAccessor) pokemon).crd_getRaidId() != null && SvRaidDens.isOurs(entity.level(), entity.position());
    }

    /** For RaidWinBossHealthMixin: whether a boss of ours whose Pokémon is at 0 HP after the last hit should be kept from fainting. */
    public static boolean holdsUp(PokemonEntity entity, Pokemon pokemon) {
        return pokemon.getCurrentHealth() <= 0 && keeps(entity);
    }

    /** For RaidWinBossFaintMixin, Pokemon.setCurrentHealth(0): whether a boss of ours is kept off 0 health, so it doesn't die and play
     *  Cobblemon's faint. */
    public static boolean skipsFaint(@Nullable PokemonEntity entity, Pokemon pokemon) {
        if (!keeps(entity)) return false;
        RaidDenPlus.LOGGER.debug("Raid boss {} (entity {}) at 0 HP stays standing: its faint is skipped", pokemon.getSpecies().getName(), entity.getId());
        return true;
    }

    /** Called from RaidWinInstanceMixin at the start of RaidInstance.stopInstance. */
    public static void stopping(RaidInstance raid, boolean success) {
        if (!success || raid.isFinished()) return;   // already ended, so SvRaidTimer.holdStop turns this one away
        PokemonEntity boss = raid.getBossEntity();
        if (!keeps(boss)) return;
        stopping = raid;
        STANDING.add(raid);
        STOPPING.clear();
        STOPPING.addAll(raid.session().activePlayers());
        CLAIMED.clear();
        List<String> names = new ArrayList<>();
        for (ServerPlayer player : STOPPING) names.add(player.getName().getString());
        RaidDenPlus.LOGGER.debug("{} beaten in a Scarlet/Violet den by {}: it stays standing; Raid Dens' rewards are replaced", boss.getPokemon().getSpecies().getName(), names);
    }

    /** For RaidWinInstanceMixin: whether to skip stopInstance's setHealth(0) on the boss, and closeInstance's explosion and discard,
     *  for this raid. */
    public static boolean keepsStanding(RaidInstance raid) {
        return raid != null && (raid == stopping || STANDING.contains(raid));
    }

    /**
     * Called from RaidWinRewardMixin in RewardHandler.sendRewardMessage. Returns true when the player belongs to the win being
     * stopped, so we handle their reward and Raid Dens' overlay and pouch are skipped.
     */
    public static boolean claim(ServerPlayer player, @Nullable Pokemon reward) {
        if (stopping == null || !STOPPING.contains(player)) return false;
        CLAIMED.put(player.getUUID(), reward);
        return true;
    }

    /** Called from RaidWinInstanceMixin when RaidInstance.stopInstance returns: starts everyone's win sequence. */
    public static void stopped(RaidInstance raid, boolean success) {
        if (raid == null || raid != stopping) return;
        stopping = null;
        try {
            PokemonEntity boss = raid.getBossEntity();
            SvRaidCleanup.kept(boss);   // kept standing for the win; discarded once nobody of it is left in the den
            RaidBoss raidBoss = raid.boss();
            boss.getPokemon().heal();   // its Pokémon was left at 0 HP by the last hit; heal it so nothing treats it as fainted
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
                // once per raid, however many times Raid Dens ends it
                if (!WON.computeIfAbsent(raid, r -> new HashSet<>()).add(player.getUUID())) {
                    RaidDenPlus.LOGGER.debug("{} has already won this raid", player.getName().getString());
                    continue;
                }
                Pokemon reward = CLAIMED.get(player.getUUID());
                if (reward == null) reward = buildReward(raidBoss, player);
                if (reward != null && !MaxRaids.isMaxDen(boss.level(), boss.position())) {
                    try {
                        reward.setTeraType(boss.getPokemon().getTeraType());   // the raid's rolled Tera type, not the boss file's
                    } catch (RuntimeException e) {
                        RaidDenPlus.LOGGER.warn("Couldn't set the raid's Tera type on {}'s reward ({})", player.getName().getString(), e.toString());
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
            // the whole team's raid EXP, once each, now that the battles are over
            SvRaidExp.won(expTo, boss.getPokemon(), stars);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't start the raid win for {}; they get no reward", STOPPING.stream().map(p -> p.getName().getString()).toList(), e);
        } finally {
            STOPPING.clear();
            CLAIMED.clear();
        }
    }

    // ------------------------------------------------------------------ who sees what (svwin.RaidWinTrackedMixin)
    /**
     * Whether this entity is hidden from this viewer: the real boss of their won raid (they see their copy instead), or a ball
     * someone else threw at their own copy. Called for every tracking decision, so it returns quickly when nothing is going on.
     */
    public static boolean hiddenFrom(Entity entity, ServerPlayer viewer) {
        if (!HIDDEN.isEmpty()) {
            Set<UUID> from = HIDDEN.get(entity);
            if (from != null && from.contains(viewer.getUUID())) return true;
        }
        if (!WINS.isEmpty() && entity instanceof EmptyPokeBallEntity ball && ball.getOwner() instanceof ServerPlayer thrower && thrower != viewer) {
            Win win = WINS.get(thrower.getUUID());
            return win != null && (win.stage == Stage.CATCH || win.stage == Stage.BALL || win.stage == Stage.CAUGHT);
        }
        return false;
    }

    private static void hide(Win win) {
        HIDDEN.computeIfAbsent(win.boss, e -> ConcurrentHashMap.newKeySet()).add(win.player);
        SoloEntities.refresh(win.boss);
    }

    // ------------------------------------------------------------------ each player's turn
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
                WINS.remove(win.player);
                continue;
            }
            if (player.level() != win.level && win.stage != Stage.REWARDS) {
                left(player, "left the den");
                continue;
            }
            switch (win.stage) {
                case WAIT -> {
                    BattleHold.lock(player);
                    PokemonBattle battle = BattleRegistry.getBattleByParticipatingPlayer(player);
                    if (battle != null) {
                        win.free = -1;
                        if (tick - win.at > BATTLE_STOP && !battle.getEnded()) battle.stop();
                    } else if (win.free < 0) {
                        win.free = tick;
                        // Their battle has closed at the win (the boss stays standing, RaidWinBossFaintMixin), so recall their
                        // Pokémon and the helpers' quietly now rather than with a beam later.
                        quietRecall(player, win, "gone with the battle (the win)");
                    } else if (!win.swapped && (tick - win.at >= BEATEN_SWAP || win.boss.isRemoved())) {
                        // Raid Dens may have removed the boss already: spawn the copy now, in its Tera look until the swap frame
                        swap(player, win, tick - win.at < BEATEN_SWAP);
                    } else if (win.teraShown && tick - win.at >= BEATEN_SWAP) {
                        win.teraShown = false;
                        if (win.reward != null) {
                            Set<String> look = new HashSet<>(win.reward.getForcedAspects());
                            look.removeIf(a -> a.startsWith("msd:tera_") || a.equals("msd:dmax") || a.equals(MaxRaids.GMAX_LOOK));
                            win.reward.setForcedAspects(look);
                        }
                        RaidDenPlus.LOGGER.debug("{}: the copy's Tera look off (the beaten scene's frame 85)", player.getName().getString());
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
                        spawnCopy(player, win);   // its chunk unloaded or something removed it: put it back for the throw
                        if (win.copy == null) rewards(player, win);
                    }
                    if (win.stage == Stage.CATCH && win.copy != null && !win.copy.isRemoved()) guide(player, win, win.copy);
                    if (win.stage == Stage.CATCH && win.ball == null) catchWait(player, win);
                }
                case BALL -> {
                    EmptyPokeBallEntity ball = win.ball;
                    spares(player, win);
                    if (win.maxEnd >= 0) {
                        // Sword's capture is playing on their client (MaxCatch); apply the result once it finishes
                        if (tick >= win.maxEnd) maxDone(player, win);
                        continue;
                    }
                    String wrong = ball == null || ball.isRemoved() ? "its ball is gone" : ball.getCaptureState() == EmptyPokeBallEntity.CaptureState.BROKEN_FREE
                            ? "its ball opened" : tick - win.at >= CATCH_MAX ? "it hasn't ended" : null;
                    if (wrong != null) {
                        RaidDenPlus.LOGGER.debug("{}'s catch of {} went wrong ({}): caught now", player.getName().getString(), win.name.getString(), wrong);
                        caught(player, win);
                    }
                }
                case CAUGHT -> {
                    if (tick >= win.at) rewards(player, win);
                }
                case POOF -> {
                    if (win.poofAt >= 0 && tick >= win.poofAt) {
                        win.poofAt = -1;
                        PokemonEntity copy = win.copy;
                        if (copy != null && !copy.isRemoved()) poof(player, copy.position(), copy.getBbWidth(), copy.getBbHeight());
                        else poof(player, win.boss.position(), win.boss.getBbWidth(), win.boss.getBbHeight());
                        SoloEntities.remove(player.getUUID(), KEY);
                        win.copy = null;
                        undress(win);
                        quietRecall(player, win, "gone in its puff of smoke");
                    }
                    if (win.poofAt < 0 && tick >= win.at) rewards(player, win);
                }
                case REWARDS -> {
                }
            }
        }
    }

    /** At the beaten scene's frame 85, where the Tera look goes: puts their copy, in its own look, in place of the boss. */
    private static void swap(ServerPlayer player, Win win, boolean early) {
        win.swapped = true;
        hide(win);
        win.teraShown = early;
        spawnCopy(player, win);
        RaidDenPlus.LOGGER.debug("{}: their copy of {} stands in ({}){}", player.getName().getString(), win.name.getString(),
                win.copy == null ? "none made" : "entity " + win.copy.getId(), early ? ", early: the boss was already gone, in its Tera look till frame 85" : "");
        if (win.copy == null) {
            // no reward Pokémon to catch (Raid Dens couldn't make one): the boss vanishes in smoke for them and the rewards follow
            poof(player, win.boss.position(), win.boss.getBbWidth(), win.boss.getBbHeight());
            win.stage = Stage.POOF;
            win.at = tick + POOF_TO_REWARDS;
            RaidDenPlus.LOGGER.debug("{}: no reward Pokémon, so no question; the rewards", player.getName().getString());
        }
    }

    /** The beaten scene has finished: asks the question. */
    private static void ask(ServerPlayer player, Win win) {
        win.stage = Stage.ASK;
        boolean balls = question(player, win);
        RaidDenPlus.LOGGER.debug("{} asked whether to capture {}{}", player.getName().getString(), win.name.getString(), balls ? "" : " (no Poké Balls: No alone)");
    }

    /**
     * Asks the question with Raid Dens' own reward pop-up (Catch or Pass), sent with a catch rate of 1 since the throw always catches.
     * Its Catch button needs a Poké Ball in hand; without any ball they're told so on the action bar. Returns whether they have one.
     */
    private static boolean question(ServerPlayer player, Win win) {
        boolean balls = hasBalls(player);
        if (!balls) player.displayClientMessage(Component.translatable("raid_den_plus.sv_raid.no_balls").withStyle(ChatFormatting.RED), true);
        String species = win.name.getContents() instanceof TranslatableContents translatable ? translatable.getKey() : win.name.getString();
        RaidDenNetworkMessages.REWARD_PACKET.accept(player, 1F, species);
        return balls;
    }

    /**
     * Called from RewardResponseMixin when a player answers Raid Dens' reward pop-up. Returns true when the answer is ours to handle
     * (the player is in one of our wins), so Raid Dens' instant catch or pouch is skipped. Catch without a Poké Ball in hand asks
     * again.
     */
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

    /** Spawns the player's copy of the boss: their reward Pokémon in the boss's place and facing, dressed as the boss (size, forced aspects). */
    private static void spawnCopy(ServerPlayer player, Win win) {
        Pokemon reward = win.reward;
        if (reward == null) {
            win.copy = null;
            return;
        }
        // the boss may already be gone (Raid Dens removed it when the raid ended); the copy still goes where it stood
        if (win.boss.isRemoved()) RaidDenPlus.LOGGER.debug("{}: the boss entity is already gone ({}); their copy goes where it stood",
                player.getName().getString(), win.boss.getRemovalReason());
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

    /** Makes the reward look like the boss while it stands in for it: the boss's size and forced aspects. */
    private static void dress(Win win) {
        if (win.dressed || win.reward == null) return;
        Pokemon reward = win.reward, boss = win.boss.getPokemon();
        win.scale = reward.getScaleModifier();
        win.aspects = new HashSet<>(reward.getForcedAspects());
        reward.setScaleModifier(boss.getScaleModifier());
        Set<String> look = new HashSet<>(win.aspects);
        // The boss's look without its Tera aspects (msd:tera_<type>), since the beaten scene has just shattered the crystal and crown.
        // A copy made before that frame keeps them (teraShown) until then.
        for (String aspect : boss.getForcedAspects())
            if (win.teraShown || !aspect.startsWith("msd:tera_") && !aspect.equals("msd:dmax") && !aspect.equals(MaxRaids.GMAX_LOOK)) look.add(aspect);
        // Raid Dens marks its boss with a raid=boss species feature, which isn't among the forced aspects, so the copy needs the
        // aspect added to count as the boss
        look.add("raid-boss");
        reward.setForcedAspects(look);
        win.dressed = true;
    }

    private static void undress(Win win) {
        if (!win.dressed || win.reward == null) return;
        win.reward.setScaleModifier(win.scale);
        win.reward.setForcedAspects(new HashSet<>(win.aspects));
        win.dressed = false;
    }

    /** Handles the Yes (Catch) or No (Pass) answer to the question (from respond). */
    private static void answer(ServerPlayer player, String option) {
        Win win = WINS.get(player.getUUID());
        if (win == null || win.stage != Stage.ASK) return;
        win.reaskAt = -1;
        if (option.equals(YES) && !hasBalls(player)) {
            // no ball any more, so the only option is not to catch
            player.displayClientMessage(Component.translatable("raid_den_plus.sv_raid.no_balls").withStyle(ChatFormatting.RED), true);
            RaidDenPlus.LOGGER.debug("{} said Yes with no Poké Balls: taken as No", player.getName().getString());
            option = NO;
        }
        if (option.equals(YES)) {
            if (win.copy == null || win.copy.isRemoved()) spawnCopy(player, win);
            String moved = holdsBall(player) ? " (a ball already in hand)" : ballToHand(player);
            win.stage = Stage.CATCH;
            win.catchAt = tick;
            ServerPlayNetworking.send(player, new Catch(true));
            player.displayClientMessage(Component.translatable("cobblemon.battle.throw_pokeball_prompt"), true);
            RaidDenPlus.LOGGER.debug("{} chose Catch: to throw the ball{}", player.getName().getString(), moved);
        } else if (option.equals(NO)) {
            // the game's No scene (ej_raid_no_hokaku01): the boss glows blue-white and at frame 100 vanishes in a puff of smoke
            PokemonEntity copy = win.copy;
            Entity shown = copy != null && !copy.isRemoved() ? copy : win.boss;
            SvRaidFx.play(player, SvRaidFx.NO_CATCH, shown, shown.position(), win.tera, win.name, 0);
            win.stage = Stage.POOF;
            win.poofAt = tick + NO_CATCH_POOF;
            win.at = tick + NO_CATCH_TICKS;
            RaidDenPlus.LOGGER.debug("{} said No: {} glows and goes in a puff of smoke", player.getName().getString(), win.name.getString());
        }
    }

    /**
     * Called from RaidCatchHitMixin at the start of EmptyPokeBallEntity.onHit; true means Cobblemon ignores the hit. For a player
     * who is due to catch, hitting any version of the boss counts as hitting their copy (in a group every copy and the real boss
     * share one spot), and anything else, such as a wall or a helper's Pokémon, is passed through (guide keeps it on course).
     */
    public static boolean ballHit(EmptyPokeBallEntity ball, HitResult what) {
        if (WINS.isEmpty() || ball.getCaptureState() != EmptyPokeBallEntity.CaptureState.NOT || !(ball.getOwner() instanceof ServerPlayer player)) return false;
        Win win = WINS.get(player.getUUID());
        if (win == null || win.stage != Stage.CATCH && win.stage != Stage.BALL) return false;
        PokemonEntity copy = win.copy;
        if (win.max && win.stage == Stage.CATCH && (win.ball == null || win.ball == ball) && copy != null && !copy.isRemoved()) {
            maxThrow(player, win, ball, copy);   // Max den: Sword's capture starts from the throw, whatever the ball hit
            return true;
        }
        if (win.stage == Stage.CATCH && (win.ball == null || win.ball == ball) && copy != null && !copy.isRemoved() && what instanceof EntityHitResult at
                && (at.getEntity() == copy || byCopy(at.getEntity()) != null || HIDDEN.containsKey(at.getEntity()))) {
            hit(player, win, ball, copy, what.getLocation());
        }
        return true;
    }

    /**
     * Their ball has hit their copy: starts Cobblemon's own catch (EmptyPokeBallEntity.attemptCatch: the knock, suck-in, fall,
     * shakes and click), skipping the onHitEntity checks that could drop the ball.
     */
    private static void hit(ServerPlayer player, Win win, EmptyPokeBallEntity ball, PokemonEntity copy, Vec3 at) {
        win.stage = Stage.BALL;
        win.ball = ball;
        win.at = tick;
        ServerPlayNetworking.send(player, new Catch(false));
        try {
            ball.setCapturingPokemon(copy);
            ball.getEntityData().set(EmptyPokeBallEntity.Companion.getHIT_VELOCITY(), ball.getDeltaMovement().normalize());
            ball.getEntityData().set(EmptyPokeBallEntity.Companion.getHIT_TARGET_POSITION(), at);
            ((RaidCatchInvoker) (Object) ball).raid_den_plus$attemptCatch(copy);
            RaidDenPlus.LOGGER.debug("{}'s {} hit their {}: Cobblemon's catch", player.getName().getString(), ball.getPokeBall().getName(), win.name.getString());
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't start {}'s catch of {}; giving it to them directly", player.getName().getString(), win.name.getString(), e);
            caught(player, win);
        }
    }

    /**
     * Runs each tick while they are due to throw. Their first ball in flight is put on an arc ending at the middle of their copy, so
     * a throw from far away still reaches it, and kept on that arc whatever it meets. When the arc ends, or the ball is inside the
     * copy, it counts as the hit if Cobblemon's own collision hasn't already caught it; a ball that disappears on the way still
     * catches.
     */
    private static void guide(ServerPlayer player, Win win, PokemonEntity copy) {
        EmptyPokeBallEntity ball = win.ball;
        if (ball == null) {
            for (EmptyPokeBallEntity each : balls(player)) {
                if (each.getCaptureState() != EmptyPokeBallEntity.CaptureState.NOT) continue;
                if (win.max) {
                    // Max den: remove the ball as it leaves the hand and play Sword's full sequence from the start, with their own
                    // model throwing
                    maxThrow(player, win, each, copy);
                    return;
                }
                win.ball = each;
                throwAt(win, each, copy.position().add(0, copy.getBbHeight() * 0.5, 0));
                RaidDenPlus.LOGGER.debug("{} threw a ball at their {} ({} blocks off): it gets there in {} ticks", player.getName().getString(), win.name.getString(),
                        Math.round(each.position().distanceTo(copy.position())), win.flightLeft);
                break;
            }
            spares(player, win);
            return;
        }
        spares(player, win);
        if (ball.isRemoved()) {
            RaidDenPlus.LOGGER.debug("{}'s ball went on its way to their {}: caught now", player.getName().getString(), win.name.getString());
            ServerPlayNetworking.send(player, new Catch(false));
            caught(player, win);
            return;
        }
        win.flightMotion = win.flightMotion.add(0, -ball.getGravity(), 0).scale(DRAG);
        win.flightAt = win.flightAt.add(win.flightMotion);
        win.flightLeft--;
        ball.setPos(win.flightAt);
        ball.setDeltaMovement(win.flightMotion);
        ball.hasImpulse = true;   // sync its position and motion to clients now
        if (win.flightLeft <= 0 || copy.getBoundingBox().contains(win.flightAt)) hit(player, win, ball, copy, copy.position().add(0, copy.getBbHeight() * 0.5, 0));
    }

    /**
     * Max den (MaxCatch): the ball has just left their hand. Works out the result now with Cobblemon's own catch logic
     * (MaxCatch.result: the calculator, then POKE_BALL_CAPTURE_CALCULATED, where the sure catch applies since the stage is set to
     * BALL first), removes the ball, and plays Sword's full capture on their client with their own model throwing. The Pokémon is
     * given, or lost, once it has played (maxDone).
     */
    private static void maxThrow(ServerPlayer player, Win win, EmptyPokeBallEntity ball, PokemonEntity copy) {
        win.stage = Stage.BALL;
        win.ball = ball;
        win.at = tick;
        ServerPlayNetworking.send(player, new Catch(false));
        Vec3 from = ball.position();
        String id = MaxCatch.ballId(ball);
        CaptureContext result;
        try {
            result = MaxCatch.result(player, ball, copy);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Max raid catch logic failed for {}; treating it as caught", player.getName().getString(), e);
            result = new CaptureContext(3, true, false);
        }
        win.maxSuccess = result.isSuccessfulCapture();
        win.maxEnd = tick + MaxCatch.ticks(MaxCatch.shakes(result), win.maxSuccess);
        ball.discard();
        MaxCatch.send(player, copy, id, from, result, false);
        RaidDenPlus.LOGGER.debug("{} pressed to throw a {} at their {} ({} blocks off): Cobblemon's ball out of the world as it left the hand, "
                        + "Sword's whole capture from its start on their client: {} in {} ticks", player.getName().getString(), id, win.name.getString(),
                Math.round(from.distanceTo(copy.position())), win.maxSuccess ? "caught" : "breaks free", win.maxEnd - tick);
    }

    /**
     * Sword's capture has finished on their client. Either caught (the ball's effects, into the party, POKEMON_CAPTURED, then the
     * rewards with their music) or broken free (the Pokémon is gone, nothing is given, then the rewards).
     */
    private static void maxDone(ServerPlayer player, Win win) {
        win.maxEnd = Long.MAX_VALUE;
        if (win.maxSuccess) {
            RaidDenPlus.LOGGER.debug("{}: the capture has played: {} caught", player.getName().getString(), win.name.getString());
            caught(player, win);
            win.at = tick;
            return;
        }
        SoloEntities.remove(player.getUUID(), KEY);
        win.copy = null;
        undress(win);
        quietRecall(player, win, "broke free and went");
        RaidDenPlus.LOGGER.debug("{}: the capture has played: {} broke free; the rewards", player.getName().getString(), win.name.getString());
        rewards(player, win);
    }

    /**
     * Sets up a throw that carries the ball from where it is to aim: as many ticks as its usual speed needs, with the starting motion
     * that gets it there under its own gravity and drag (applied each tick as gravity, then drag, then the move).
     */
    private static void throwAt(Win win, EmptyPokeBallEntity ball, Vec3 aim) {
        Vec3 way = aim.subtract(ball.position());
        int ticks = Math.clamp((int) Math.ceil(way.length() / FLIGHT_SPEED), FLIGHT_MIN, FLIGHT_MAX);
        double moved = 0, fallen = 0, keep = 1, fall = 0;   // distance covered by a motion of 1, and the drop from gravity of 1, over those ticks
        for (int i = 0; i < ticks; i++) {
            keep *= DRAG;
            fall = (fall + 1) * DRAG;
            moved += keep;
            fallen += fall;
        }
        win.flightAt = ball.position();
        win.flightMotion = way.add(0, ball.getGravity() * fallen, 0).scale(1 / moved);
        win.flightLeft = ticks;
        ball.setDeltaMovement(win.flightMotion);
        ball.hasImpulse = true;
    }

    private static List<EmptyPokeBallEntity> balls(ServerPlayer player) {
        return player.level().getEntitiesOfClass(EmptyPokeBallEntity.class, player.getBoundingBox().inflate(48), b -> !b.isRemoved() && b.getOwner() == player);
    }

    /** Returns any extra balls they throw (one is enough, and it always catches). */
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

    /**
     * Finishes the catch here when the ball couldn't (it disappeared, or never finished), the same way Cobblemon's own success does:
     * sets the caught ball and applies its effects, adds the Pokémon to the party (or the PC when full) and posts POKEMON_CAPTURED
     * for the Pokédex, other mods and this class's move to the rewards.
     */
    private static void caught(ServerPlayer player, Win win) {
        if (win.reward == null) {
            SoloEntities.remove(player.getUUID(), KEY);
            win.copy = null;
            rewards(player, win);
            return;
        }
        givePokemon(player, win);
        if (win.stage != Stage.CAUGHT) {
            // no capture event came back; go on to the rewards anyway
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
        if (ball != null && ball.getCaptureFuture().getNow(false)) win.pokemonGiven = true;   // Cobblemon's own catch already gave it
        if (pokemon == null || win.pokemonGiven) return;
        win.pokemonGiven = true;
        try {
            if (ball != null) {
                pokemon.setCaughtBall(ball.getPokeBall());
                for (var effect : ball.getPokeBall().getEffects()) effect.apply(player, pokemon);
            }
            PlayerExtensionsKt.party(player).add(pokemon);   // Cobblemon's party sends it to the PC when full
            if (ball != null) CobblemonEvents.POKEMON_CAPTURED.post(new PokemonCapturedEvent(pokemon, player, ball));
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Giving {} their caught {} failed", player.getName().getString(), pokemon.getSpecies().getName(), e);
        }
        RaidDenPlus.LOGGER.debug("{} caught {} (level {}, Tera {}), given here", player.getName().getString(), pokemon.getSpecies().getName(), pokemon.getLevel(), win.tera);
    }

    /**
     * Runs each tick of the throw while none of their balls is in flight. Asks the question again when their last ball has gone,
     * after CATCH_IDLE with no ball in either hand, or after CATCH_MAX_WAIT with nothing thrown, so they're never stuck.
     */
    private static void catchWait(ServerPlayer player, Win win) {
        long waited = tick - win.catchAt;
        if (waited <= 0 || waited % 20 != 0) return;
        String why = !hasBalls(player) ? "no Poké Balls left" : !holdsBall(player) && waited >= CATCH_IDLE ? "no ball in hand or thrown for " + waited / 20 + " s"
                : waited >= CATCH_MAX_WAIT ? "no ball thrown for " + waited / 20 + " s" : null;
        if (why != null) reask(player, win, why, REASK);
    }

    /** Goes back from the throw to the question after the given ticks, telling their client the throw is over. */
    private static void reask(ServerPlayer player, Win win, String why, int after) {
        win.stage = Stage.ASK;
        win.reaskAt = tick + after;
        ServerPlayNetworking.send(player, new Catch(false));
        RaidDenPlus.LOGGER.debug("{}: back to the capture question ({})", player.getName().getString(), why);
    }

    private static boolean holdsBall(ServerPlayer player) {
        return player.getMainHandItem().getItem() instanceof PokeBallItem || player.getOffhandItem().getItem() instanceof PokeBallItem;
    }


    /** Puts the first Poké Ball in the inventory in the player's hand for the throw: its hotbar slot is selected, or it swaps places
     *  with what's in the selected slot. With none loose in the inventory, one comes out of a storage item they carry, except with a worn
     *  Pokébelt holding one, which they throw from. Returns a note for the log. */
    private static String ballToHand(ServerPlayer player) {
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.items.size(); i++) {
            if (!(inv.items.get(i).getItem() instanceof PokeBallItem)) continue;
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
        if (CarriedBalls.beltReady(player)) return " (they throw from their worn Pokébelt)";
        ItemStack ball = CarriedBalls.takeFromStorage(player);
        if (ball.isEmpty()) return "";
        ItemStack held = inv.items.get(inv.selected);
        inv.items.set(inv.selected, ball);
        // what they were holding goes back into the inventory, or drops at their feet when it's full
        if (!held.isEmpty()) inv.placeItemBackInInventory(held);
        player.inventoryMenu.broadcastChanges();
        return " (a ball taken out of a storage item they carry)";
    }

    /** Whether the player carries any Poké Ball the capture can use (CarriedBalls). */
    private static boolean hasBalls(ServerPlayer player) {
        return CarriedBalls.any(player);
    }

    /** A puff of smoke where a Pokémon of this size stood, seen and heard only by this player. */
    private static void poof(ServerPlayer player, Vec3 at, float width, float height) {
        ServerLevel level = (ServerLevel) player.level();
        double r = Math.max(0.3, width * 0.4), h = Math.max(0.6, height);
        int layers = Math.max(2, Math.min(6, (int) Math.ceil(h / 0.8)));
        for (int i = 0; i < layers; i++) {
            double y = at.y + h * (i + 0.5) / layers;
            level.sendParticles(player, ParticleTypes.POOF, true, at.x, y, at.z, 10 + (int) (r * 8), r, h / layers * 0.5, r, 0.04);
            level.sendParticles(player, ParticleTypes.CLOUD, true, at.x, y, at.z, 4 + (int) (r * 4), r * 0.8, h / layers * 0.4, r * 0.8, 0.02);
        }
        player.connection.send(new ClientboundSoundPacket(Holder.direct(SoundEvent.createVariableRangeEvent(ResourceLocation.withDefaultNamespace("entity.generic.extinguish_fire"))),
                SoundSource.NEUTRAL, at.x, at.y + h / 2, at.z, 0.7f, 1.2f, level.getRandom().nextLong()));
    }

    // ------------------------------------------------------------------ the rewards
    /** For RaidBattlePayMixin: whether the player is in a raid in one of our dens, or its win sequence. */
    public static boolean raiding(ServerPlayer player) {
        if (WINS.containsKey(player.getUUID())) return true;
        RaidInstance raid = SvRaidAccess.raidOf(player);
        return raid != null && SvRaidAccess.ours(raid);
    }

    /**
     * Once the boss is gone for good (caught, vanished, rewards shown, or the player has left the den), removes their Pokémon and
     * their helpers' still out in the den straight away, with no recall beam, sound, particles or returning ball, as the game's den
     * is empty after the capture. Only after the battle, and once per win.
     */
    private static void quietRecall(ServerPlayer player, Win win, String why) {
        if (win.recalled) return;
        win.recalled = true;
        List<String> mine = new ArrayList<>();
        for (Pokemon pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) {
            PokemonEntity out = pokemon == null ? null : pokemon.getEntity();
            if (out == null || out.isRemoved()) continue;
            mine.add(pokemon.getSpecies().getName());
            pokemon.recall();   // back in the party and the entity removed at once (recallWithAnimation would show the beam)
        }
        int helpers = SvRaidHelpers.quietRecall(player.getUUID());
        RaidDenPlus.LOGGER.debug("{}: the boss {}; their Pokémon sent away quietly {} and {} helper Pokémon", player.getName().getString(), why, mine, helpers);
    }

    private static void rewards(ServerPlayer player, Win win) {
        quietRecall(player, win, "done with (the rewards)");
        SvRaidRewards.Got got = win.given ? SvRaidRewards.Got.NOTHING
                : SvRaidRewards.roll(player, win.raidBoss, win.stars, win.tera, win.boss.getPokemon(), win.host, win.max);
        win.given = true;
        SvRaidRewards.give(player, got);
        boolean caught = win.stage == Stage.CAUGHT || win.pokemonGiven;
        Pokemon shown = caught && win.reward != null ? win.reward : win.boss.getPokemon();
        win.stage = Stage.REWARDS;
        SoloEntities.remove(player.getUUID(), KEY);
        BattleHold.unlock(player);
        ServerPlayNetworking.send(player, new Rewards(win.name, win.stars, win.tera, got.items(), false, caught, shown.getSpecies().getResourceIdentifier().toString(),
                List.copyOf(shown.getAspects())));
        RaidDenPlus.LOGGER.debug("{}'s rewards ({} star(s)): {}", player.getName().getString(), win.stars, got);
    }

    /** Next on the rewards screen: takes them out of the raid and back where they stood before it. */
    private static void next(ServerPlayer player) {
        if (PREVIEW.remove(player.getUUID())) {
            RaidDenPlus.LOGGER.debug("{}: the rewards preview closed", player.getName().getString());
            return;
        }
        Win win = WINS.get(player.getUUID());
        if (win == null || win.stage != Stage.REWARDS) return;
        WINS.remove(player.getUUID());
        SoloEntities.remove(player.getUUID(), KEY);
        home(player);
    }

    private static void home(ServerPlayer player) {
        try {
            RaidUtils.leaveRaid(player);
            if (player.level().dimension().location().toString().equals(RAID_DIMENSION)) {
                // Raid Dens' home, made safe by SvRaidReturn (the ground below it, or else the den, or else the world spawn)
                if (!SvRaidReturn.home(player, "the rewards' Next")) ((IRaidTeleporter) player).crd_returnHome();
                RaidDenPlus.LOGGER.debug("{} back home from the raid", player.getName().getString());
            }
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't send {} home through Raid Dens", player.getName().getString(), e);
        }
    }

    /** The player logged out or left the den before the rewards: gives their roll now without the screen. */
    private static void left(ServerPlayer player, String why) {
        PREVIEW.remove(player.getUUID());
        Win win = WINS.remove(player.getUUID());
        if (win == null) return;
        SoloEntities.remove(player.getUUID(), KEY);
        BattleHold.unlock(player);
        // the ball was thrown and always catches (or, in a Max den, as already decided)
        if ((win.stage == Stage.BALL || win.stage == Stage.CATCH && win.ball != null) && (win.maxEnd < 0 || win.maxSuccess)) givePokemon(player, win);
        undress(win);
        quietRecall(player, win, "left behind (" + why + ")");
        if (win.given || win.stage == Stage.REWARDS) return;
        win.given = true;
        SvRaidRewards.Got got = SvRaidRewards.roll(player, win.raidBoss, win.stars, win.tera, win.boss.getPokemon(), win.host, win.max);
        SvRaidRewards.give(player, got);
        RaidDenPlus.LOGGER.debug("{} {} before the rewards screen, so given now: {}", player.getName().getString(), why, got);
    }

    private static @Nullable Win byCopy(@Nullable Entity entity) {
        if (entity == null || WINS.isEmpty()) return null;
        for (Win win : WINS.values()) if (win.copy == entity) return win;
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

    /** The stars of a raid (RaidInstance), or 1 when its boss is unknown. */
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

    // ------------------------------------------------------------------ dev commands
    /** Dev command: wins the raid you're battling as if your last hit took the shared HP to 0 (Raid Dens' syncHealth). */
    private static LiteralArgumentBuilder<CommandSourceStack> command() {
        return Commands.literal("raidwin").executes(SvRaidWin::winNow);
    }

    /**
     * Dev command: for a raid boss of each star level, creates its reward Pokémon the given number of times the way a win does and
     * reports how many were shiny. Nothing is given.
     */
    private static LiteralArgumentBuilder<CommandSourceStack> shinyCommand() {
        return Commands.literal("raidshiny").executes(ctx -> shinies(ctx, 20000))
                .then(Commands.argument("rolls", IntegerArgumentType.integer(1, 200000)).executes(ctx -> shinies(ctx, IntegerArgumentType.getInteger(ctx, "rolls"))));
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
                String said = "Shiny rolls: " + tier + " " + id + ", set to 1 in " + (boss == null ? "no boss" : boss.getShinyRate()) + ": " + shiny + " shiny of " + rolls;
                RaidDenPlus.LOGGER.debug(said);
                player.sendSystemMessage(Component.literal(said));
            }));
        }
        return done.size();
    }

    /** Dev command: shows the rewards screen with a roll. Nothing is given and Next only flashes. */
    private static LiteralArgumentBuilder<CommandSourceStack> previewCommand() {
        return Commands.literal("raidrewards").executes(ctx -> preview(ctx, 6, "electric"))
                .then(Commands.argument("stars", IntegerArgumentType.integer(1, 7)).executes(ctx -> preview(ctx, IntegerArgumentType.getInteger(ctx, "stars"), "electric"))
                        .then(Commands.argument("type", StringArgumentType.word()).executes(ctx -> preview(ctx, IntegerArgumentType.getInteger(ctx, "stars"),
                                StringArgumentType.getString(ctx, "type")))));
    }

    /**
     * Called by RaidTurns when the shared battle's boss is held at 1 HP (the pool never goes below 1): finishes it on the spot, the
     * same way the dev win command does, so it doesn't sit at 1 HP for a whole round.
     */
    public static boolean finishAtOne(ServerPlayer player, PokemonBattle battle) {
        if (player == null || battle == null) return false;
        try {
            RaidInstance raid = SvRaidAccess.raidOf(player);
            if (raid == null) return false;
            finish(raid, player, battle);
            RaidDenPlus.LOGGER.debug("the shared battle's boss beaten at 1 HP (by {})", player.getName().getString());
            return true;
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't finish the raid boss at 1 HP", e);
            return false;
        }
    }

    /** Takes the raid's shared HP to 0 through Raid Dens' syncHealth, as the battle's last hit would. */
    private static void finish(RaidInstance raid, ServerPlayer player, PokemonBattle battle) {
        raid.syncHealth(player, battle, raid.getMaxHealth() + 1f);
        PokemonEntity boss = raid.getBossEntity();
        if (boss != null) boss.getPokemon().setCurrentHealth(0);
    }

    /** Dev command: brings the raid's shared HP down to this percentage of its full HP, as damage, so HP-triggered scripts run. */
    private static LiteralArgumentBuilder<CommandSourceStack> hpCommand() {
        return Commands.literal("raidhp").then(Commands.argument("percent", IntegerArgumentType.integer(1, 99))
                .executes(ctx -> hpNow(ctx, IntegerArgumentType.getInteger(ctx, "percent"))));
    }

    private static int hpNow(CommandContext<CommandSourceStack> ctx, int percent) {
        ServerPlayer player = ctx.getSource().getPlayer();
        if (player == null) return 0;
        try {
            RaidInstance raid = SvRaidAccess.raidOf(player);
            PokemonBattle battle = BattleRegistry.getBattleByParticipatingPlayer(player);
            if (raid == null || battle == null) {
                ctx.getSource().sendFailure(Component.literal("Not battling a raid boss (start the raid's battle first)."));
                return 0;
            }
            float current = raid.getCurrentHealth(), target = raid.getMaxHealth() * percent / 100f;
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
            // no chat message, since it would show over the beaten scene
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
        ServerPlayNetworking.send(player, new Rewards(Component.translatable("cobblemon.species.magnezone.name"), stars, type, got.items(), true, false,
                "cobblemon:magnezone", List.of()));
        RaidDenPlus.LOGGER.debug("a {} star card for {} to look at: {}", stars, player.getName().getString(), got);
        return 1;
    }
}
