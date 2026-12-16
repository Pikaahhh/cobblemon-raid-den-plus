package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.moves.Move;
import com.cobblemon.mod.common.api.moves.MoveTemplate;
import com.cobblemon.mod.common.api.moves.Moves;
import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.battles.interpreter.instructions.MoveInstruction;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.net.messages.client.animation.PlayPosableAnimationPacket;
import com.cobblemon.mod.common.pokemon.FormData;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.Species;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.necro.raid.dens.common.CobblemonRaidDens;
import com.necro.raid.dens.common.config.TierConfig;
import com.necro.raid.dens.common.data.dimension.RaidRegion;
import com.necro.raid.dens.common.data.raid.RaidBoss;
import com.necro.raid.dens.common.data.raid.RaidTier;
import com.necro.raid.dens.common.raids.RaidInstance;
import com.necro.raid.dens.common.raids.RaidSession;
import com.necro.raid.dens.common.raids.helpers.RaidHelper;
import com.necro.raid.dens.common.raids.helpers.RaidJoinHelper;
import com.necro.raid.dens.common.raids.helpers.RaidRegionHelper;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.mixin.RaidDamageAccessor;
import dev.raiddenplus.dev.DevCommands;
import dev.raiddenplus.helper.HelperNpc;
import dev.raiddenplus.helper.HelperRoster;
import dev.raiddenplus.maxmove.MaxMoveList;
import dev.raiddenplus.maxmove.MaxMoves;
import kotlin.Unit;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundHurtAnimationPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * NPC helper trainers that fill a raid up to 4 against 1. The lobby asks roll for as many as it needs and hands them to join when
 * the raid starts; how they look, stand and fight is all here.
 * <ul>
 * <li>Who (roll): each helper is made like a random trainer (helper.HelperRoster.stranger: an outfit from the trainers'
 *     pool, the rest of the look from RaidDenPlus.random, and a name to match). Each brings one Pokémon from any family
 *     that isn't legendary, mythical, an Ultra Beast, restricted, paradox or a baby (HelperRoster.familyBases), evolved as far as
 *     its level allows (HelperRoster.grown). No two helpers in a raid share a species, none is wider than WIDEST or taller than
 *     TALLEST, and each has at least one damaging move. Its level is the star's boss level (Raid Dens' boss_level config, or
 *     BOSS_LEVELS if it can't be read) plus 0 to LEVEL_OVER, a fair match like the games' own helpers. Helper.aspects holds the
 *     Pokémon's Cobblemon aspects (comma-separated) for the lobby's icon; join recreates the Pokémon from species, level and
 *     gender.</li>
 * <li>Where (join): once the host's raid is running and its den has loaded (retried each tick for up to FIND_MAX), each helper
 *     takes the next free place in the players' line (SvRaidIntro.trainerSpot), after every player already in the raid and the
 *     places the lobby keeps for its players, facing the boss. They are in place before the intro's line shot. They are
 *     Townspeople of kind KIND: never saved, no AI, invulnerable, not pushable, no idle glances, nothing on click, and held in
 *     place each tick.</li>
 * <li>Send-out: once the first player's battle is running, the helpers join battleanim.BattleTrainers' list (trainers()) so every
 *     client poses them in the battle stance, and ARM ticks later each throws in turn, THROW_GAP apart, using Cobblemon's own
 *     send-out (Pokemon.sendOutWithAnimation) shown as our overhand throw (battleanim.BattleAnims). The Pokémon lands AHEAD blocks
 *     in front of its trainer facing the boss. To Cobblemon it is wild, but uncatchable, unbattleable, invulnerable, outside the
 *     spawn cap, without AI and held in place.</li>
 * <li>Attacking: each helper's Pokémon uses one of its damaging moves (weighted by power), first FIRST_MIN to FIRST_MAX ticks after
 *     its send-out and then about every EVERY ticks. It plays Cobblemon's own animation for the move (RaidMoveFx), or the bare
 *     physical or special attack pose if that can't play, and once the hit lands (RaidMoveFx.HIT_TICKS, or HIT_DELAY after the
 *     bare pose) the boss flinches and loses HIT of its Pokémon's max HP, give or take HIT_SPREAD, from the raid's shared health. The
 *     damage goes through Raid Dens' own RaidInstance.syncHealth on behalf of a player whose battle is running, so it updates every
 *     battle's boss HP, the boss bar, Raid Dens' damage and HP scripts and, at 0, its own win, exactly like a player's hit. The
 *     damage that call credits to that player (their RaidSession damage record, used for required_damage rewards) is put back
 *     afterwards. Helpers attack while at least one player's battle is running, and also while every raider is knocked out and
 *     waiting to revive (SvRaidTimer.downIn), as in the games: then the hit goes through one of the waiting raiders with no
 *     battle. In a Max raid with no battle running they attack at the end of each stand-in turn (standInTurn).</li>
 * <li>Tuning: a raid boss has Raid Dens' multiplier (5 to 30) times its own HP, and HIT is a share of that base HP, so it compares
 *     directly with player damage. A strong player Pokémon deals about 0.07 of it a second at 5 stars. The three helpers together
 *     deal about 0.023 a second at 1 and 2 stars, 0.032 at 3 and 0.047 at 4, where they only help, and 0.088 at 5, 0.105 at 6 and
 *     0.11 at 7, where the shield cuts everyone's hits to a fifth and a lone player would otherwise run out of time.</li>
 * <li>The boss attacks them too. Each round it picks a target from the raiders and the helpers with a Pokémon out (RaidTurns), and a
 *     picked helper's Pokémon takes the boss's move (bossHit): in a Max raid its Max Move is played on it outside the battle
 *     (maxmove.MaxMoves.playOn), otherwise the boss's attack animation and the Pokémon's hurt animation and red flash. The move's
 *     line goes in every battle log. Damage uses the standard formula (boss level, attacking stat and move power against the
 *     Pokémon's defence, STAB, type effectiveness from Showdown's chart, 85 to 100% roll) and comes off the Pokémon's own HP, so
 *     the ally list's bar drops. Spread moves the boss uses in a battle also hit every helper, at SPREAD_CUT (bossMoved). In a
 *     Tera raid every raider and helper fights the boss on their own, so the boss also turns on the helpers about every other
 *     boss turn, both while battles run and while a raider waits to revive (bossOnHelpers). At 0 HP the Pokémon faints, leaves
 *     the den FAINT_GONE ticks later, and is sent out again at full HP when a raider's would be: after MAX_REVIVE_TURNS raid
 *     turns in a Max raid (including stand-in turns, standInTurn), or after SvRaidTimer.REVIVE seconds, longer each faint, in a
 *     Tera raid.</li>
 * <li>Removed when the raid ends (won, lost or cancelled), is closed, its boss is gone, every player has been out of the den for
 *     GONE_GRACE ticks (or none arrived within ARRIVE_MAX), the server stops, or a dev command clears them. Anything of theirs
 *     loaded from a save (TAG) is dropped.</li>
 * </ul>
 * Dev builds add a command to add helpers to the caller's raid or clear them.
 */
public final class SvRaidHelpers {
    /** A helper trainer: display name, look (HelperNpc.lookText), and their Pokémon's species id, level and comma-separated aspects. */
    public record Helper(UUID id, String name, String look, String species, int level, String aspects) {
    }

    public static final String KIND = "sv_raid_helper";
    static final String TAG = "raid_den_plus.sv_raid_helper";
    /** Places in the line (SvRaidIntro.trainerSpot). */
    static final int LINE = 4;
    /** Raid Dens' default boss_level of tiers one to seven, for when its config can't be read. */
    private static final int[] BOSS_LEVELS = {12, 20, 35, 45, 75, 90, 100};
    static final int LEVEL_OVER = 5, TRIES = 60;
    /** The largest helper Pokémon in blocks (hitbox at base scale); bigger ones hide the boss in the battle camera. */
    static final double WIDEST = 1.8, TALLEST = 2.6;
    /** In ticks: how long join looks for the raid, how long the den waits for a player, and how long players can be away before helpers leave. */
    static final int FIND_MAX = 600, ARRIVE_MAX = 1200, GONE_GRACE = 40;
    /**
     * In ticks: from the first battle to the first throw, between throws, and the Pokémon's landing. All four throw almost together,
     * as in the game's line shot (SvRaidIntroClient.GO_FRAME), already standing ready (battleanim.BattleAnims.introStance).
     */
    static final int ARM = 2, THROW_GAP = 1, SETTLE = 40;
    /** In ticks: the first attack after the send-out, and from the animation to the damage. */
    static final int FIRST_MIN = 120, FIRST_MAX = 200, HIT_DELAY = 12;
    /** By star (1 to 7): a hit's share of the boss's own max HP, and the ticks between one helper's hits (varied by EVERY_SPREAD either way). */
    private static final double[] HIT = {0.14, 0.14, 0.17, 0.22, 0.35, 0.42, 0.45};
    private static final int[] EVERY = {360, 360, 320, 280, 240, 240, 240};
    static final double EVERY_SPREAD = 0.2;
    // In a Max raid helpers instead attack at the end of each turn, one after another, 1.5 s apart (MaxPace.turnRead, phaseAttack).
    /** How far a hit's damage varies either way, and how far ahead of its trainer the Pokémon lands. */
    static final double HIT_SPREAD = 0.25, AHEAD = 2.5;

    private static final class Member {
        final Helper helper;
        final Vec3 at;
        int order;
        HelperNpc npc;
        PokemonEntity mon;
        Vec3 monAt;
        boolean thrown;
        long settleAt = -1, nextHit = -1, hitAt = -1;
        String move = "";
        /** Max raids: the turn it last attacked in. */
        int hitTurn;
        /**
         * Fainted from the boss's hit. Also tracked: the number of faints, the Max raid turn it fell at (downAt), the tick a Tera
         * raid helper comes back (downUntil), and the tick its Pokémon leaves the den (goneAt, -1 once done).
         */
        boolean down;
        int faints, downAt;
        long downUntil = -1, goneAt = -1;

        Member(Helper helper, Vec3 at) {
            this.helper = helper;
            this.at = at;
        }
    }

    private static final class Raid {
        final UUID id, host;
        final RaidInstance instance;
        final ServerLevel level;
        final Vec3 forward;
        final float yaw;
        final long since;
        Vec3 boss = Vec3.ZERO, spot = Vec3.ZERO;
        double bossHalf;
        final List<Member> members = new ArrayList<>();
        long armedAt = -1, goneSince = -1;
        boolean seenPlayer;
        /** Stand-in turns (a Max raid with no battle running, SvRaidTimer): how many, and the tick of the last one. */
        int standIns;
        long standInAt = -1000;
        /**
         * A stand-in turn's end (standInStep): the tick the helpers start attacking (-1 when none is due), the helpers still to
         * attack, and the tick the next of them may.
         */
        long standInEndAt = -1, standInNext = -1;
        final List<UUID> standInAttacks = new ArrayList<>();
        /** A Tera raid: the tick of the boss's next move on the helpers (bossOnHelpers), -1 when none is due. */
        long bossNext = -1;

        Raid(UUID id, UUID host, RaidInstance instance, ServerLevel level, Vec3 forward, float yaw, long since) {
            this.id = id;
            this.host = host;
            this.instance = instance;
            this.level = level;
            this.forward = forward;
            this.yaw = yaw;
            this.since = since;
        }
    }

    private record Pending(UUID host, String hostName, List<Helper> helpers, long until) {
    }

    private static final List<Pending> PENDING = new ArrayList<>();
    private static final Map<UUID, Raid> RAIDS = new LinkedHashMap<>();
    private static final Set<UUID> LIVE = new HashSet<>();
    private static final List<Entity> STALE = new ArrayList<>();
    private static final Random RANDOM = new Random();
    private static long tick;

    public static void register() {
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> SvRaidHelpers.tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener(EntityJoinLevelEvent.class, event -> {
            Entity entity = event.getEntity();
            if (!event.getLevel().isClientSide() && entity.getTags().contains(TAG) && !LIVE.contains(entity.getUUID())) STALE.add(entity);
        });
        NeoForge.EVENT_BUS.addListener(ServerStoppingEvent.class, event -> {
            for (Raid r : new ArrayList<>(RAIDS.values())) clear(r, "the server is stopping");
            RAIDS.clear();
            PENDING.clear();
            LIVE.clear();
            STALE.clear();
        });
        DevCommands.register(dev -> dev
                .then(Commands.literal("raidhelpers")
                        .executes(context -> joinCommand(context, -1))
                        .then(Commands.argument("count", IntegerArgumentType.integer(0, LINE - 1))
                                .executes(context -> joinCommand(context, IntegerArgumentType.getInteger(context, "count"))))
                        .then(Commands.literal("clear").executes(SvRaidHelpers::clearCommand))));
    }

    // ------------------------------------------------------------------ who
    /** Rolls count trainers suited to a raid of this many stars (1 to 7), with Pokémon able to battle it. */
    public static List<Helper> roll(ServerLevel level, int stars, int count) {
        int star = Mth.clamp(stars, 1, 7);
        int bossLevel = bossLevel(star);
        Random random = new Random(level.getRandom().nextLong());
        List<Species> pool = HelperRoster.familyBases();
        Set<String> names = new HashSet<>();
        Set<Species> taken = new HashSet<>();
        List<Helper> out = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            String[] person = HelperRoster.stranger(random.nextLong(), names);
            String name = person != null ? person[0] : "Trainer";
            String look = person != null ? person[1] : "";
            int pokemonLevel = Math.min(100, bossLevel + random.nextInt(LEVEL_OVER + 1));
            Species species = null;
            Pokemon pokemon = null;
            for (int tries = 0; tries < TRIES && !pool.isEmpty() && pokemon == null; tries++) {
                Species grown = HelperRoster.grown(pool.get(random.nextInt(pool.size())), pokemonLevel, random);
                if (taken.contains(grown) || !fits(grown)) continue;
                Pokemon made = make(grown.getResourceIdentifier().toString(), pokemonLevel, "");
                if (made == null || damaging(made).isEmpty()) continue;
                species = grown;
                pokemon = made;
            }
            if (pokemon == null) {
                species = PokemonSpecies.getByName("pikachu");
                pokemon = species == null ? null : make(species.getResourceIdentifier().toString(), pokemonLevel, "");
                RaidDenPlus.LOGGER.warn("No species fit for a {}-star helper after {} tries: {}", star, TRIES, pokemon == null ? "none" : "a Pikachu");
                if (pokemon == null) continue;
            }
            taken.add(species);
            String aspects = String.join(",", new TreeSet<>(pokemon.getAspects()));
            out.add(new Helper(UUID.randomUUID(), name, look, species.getResourceIdentifier().toString(), pokemonLevel, aspects));
        }
        RaidDenPlus.LOGGER.debug("rolled {} helper(s) for a {}-star raid (boss level {}): {}", out.size(), star, bossLevel,
                String.join(", ", out.stream().map(h -> h.name() + " with " + h.species() + " Lv. " + h.level() + (h.aspects().isEmpty() ? "" : " [" + h.aspects() + "]")).toList()));
        return out;
    }

    private static boolean fits(Species species) {
        FormData form = species.getStandardForm();
        EntityDimensions box = form.getHitbox();
        float scale = form.getBaseScale();
        return box.width() * scale <= WIDEST && box.height() * scale <= TALLEST;
    }

    /** Creates a helper's Pokémon the way Cobblemon does at that level (level-up moves, ability, nature, IVs), with the gender from aspects and never shiny. */
    private static @Nullable Pokemon make(String species, int level, String aspects) {
        StringBuilder properties = new StringBuilder(species).append(" level=").append(level).append(" shiny=no uncatchable=yes");
        Set<String> has = aspects.isEmpty() ? Set.of() : Set.of(aspects.split(","));
        if (has.contains("female")) properties.append(" gender=female");
        else if (has.contains("male")) properties.append(" gender=male");
        try {
            return PokemonProperties.Companion.parse(properties.toString()).create();
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't create a helper's {} at level {}: {}", species, level, e.toString());
            return null;
        }
    }

    /** Moves that cost their user a faint or half its HP. A helper's moves are worked out outside the battle, where that cost isn't
     *  paid, so helpers don't use them. */
    private static final Set<String> COSTLY = Set.of("explosion", "selfdestruct", "mistyexplosion", "mindblown", "steelbeam", "chloroblast");

    private static List<Move> damaging(Pokemon pokemon) {
        List<Move> out = new ArrayList<>();
        for (Move move : pokemon.getMoveSet().getMoves()) {
            if (move == null || COSTLY.contains(move.getTemplate().getName())) continue;
            String category = move.getTemplate().getDamageCategory().getName();
            if (!"status".equals(category) && move.getTemplate().getPower() > 0) out.add(move);
        }
        return out;
    }

    /** The boss level for this many stars in our dens (Raid Dens' boss_level config, SvRaidTiers.bossLevel), or BOSS_LEVELS if it isn't set. */
    private static int bossLevel(int stars) {
        RaidTier tier = RaidTier.values()[stars - 1];
        TierConfig config = CobblemonRaidDens.TIER_CONFIG.get(tier);
        int level = config == null ? 0 : SvRaidTiers.bossLevel(tier, config.bossLevel());
        return level > 0 ? Math.min(100, level) : BOSS_LEVELS[stars - 1];
    }

    // ------------------------------------------------------------------ where
    /** The host's raid has started and its members are in the den: the helpers take the free places in the line and battle. */
    public static void join(ServerPlayer host, List<Helper> helpers) {
        if (helpers == null || helpers.isEmpty()) return;
        PENDING.add(new Pending(host.getUUID(), host.getName().getString(), List.copyOf(helpers), tick + FIND_MAX));
        RaidDenPlus.LOGGER.debug("{} helper(s) to join {}'s raid: {}", helpers.size(), host.getName().getString(),
                String.join(", ", helpers.stream().map(Helper::name).toList()));
    }

    /** The helpers whose raid battles are running, for battleanim.BattleTrainers to pose and animate as trainers in battle. */
    public static List<LivingEntity> trainers() {
        if (RAIDS.isEmpty()) return List.of();
        List<LivingEntity> out = new ArrayList<>();
        for (Raid r : RAIDS.values()) {
            if (r.armedAt < 0) continue;
            for (Member m : r.members) if (m.npc != null && !m.npc.isRemoved()) out.add(m.npc);
        }
        return out;
    }

    private static void tick(MinecraftServer server) {
        tick++;
        if (!STALE.isEmpty()) {
            for (Entity e : STALE) {
                if (e.isRemoved()) continue;
                RaidDenPlus.LOGGER.debug("a saved {} at {} dropped (not one of today's helpers)", e.getName().getString(), e.blockPosition().toShortString());
                e.discard();
            }
            STALE.clear();
        }
        if (!PENDING.isEmpty()) {
            for (Pending p : new ArrayList<>(PENDING)) if (resolve(server, p)) PENDING.remove(p);
        }
        if (!LANDINGS.isEmpty()) {
            for (Landing l : new ArrayList<>(LANDINGS)) {
                if (tick < l.at()) continue;
                LANDINGS.remove(l);
                land(l);
            }
        }
        SPREADS.removeIf(s -> tick > s.until());
        if (RAIDS.isEmpty()) return;
        for (Raid r : new ArrayList<>(RAIDS.values())) {
            if (!tickRaid(r)) RAIDS.remove(r.id);
        }
    }

    /** Puts a join's helpers into their raid's line once it exists; true when done (placed, or given up). */
    private static boolean resolve(MinecraftServer server, Pending p) {
        if (tick > p.until()) {
            RaidDenPlus.LOGGER.warn("{}'s raid wasn't found within {} s, so it gets no helpers", p.hostName(), FIND_MAX / 20);
            return true;
        }
        ServerPlayer host = server.getPlayerList().getPlayer(p.host());
        if (host == null) return false;
        UUID raidId = raidIdOf(host);
        RaidInstance instance = SvRaidAccess.raid(raidId);
        if (instance == null) return false;
        if (RAIDS.containsKey(raidId)) {
            RaidDenPlus.LOGGER.debug("{}'s raid already has its helpers: these {} not added", p.hostName(), p.helpers().size());
            return true;
        }
        if (instance.isFinished()) {
            RaidDenPlus.LOGGER.debug("{}'s raid is already over: no helpers", p.hostName());
            return true;
        }
        Entity bossEntity = instance.getBossEntity();
        RaidRegion region = RaidRegionHelper.getRegion(raidId);
        Vec3 spot = region == null ? null : region.getPlayerPos();
        List<ServerPlayer> players = instance.session().activePlayers();
        if (bossEntity == null || bossEntity.isRemoved() || !(bossEntity.level() instanceof ServerLevel level)) return false;
        boolean denSpot = spot != null;
        if (spot == null) {
            if (host.level() != level) return false;
            spot = host.position();   // the host is already standing on the (set back) line
        }
        if (!level.isLoaded(BlockPos.containing(spot))) return false;
        // in a Max den the line is set back from a large boss, at the same spot as the players' (MaxRaids.spacedSpot)
        if (denSpot && bossEntity instanceof PokemonEntity mon) spot = MaxRaids.spacedSpot(mon, spot);
        place(raidId, instance, host, level, spot, bossEntity.position(), SvRaidIntro.drawnHalf(bossEntity), players.size(), p.helpers());
        return true;
    }

    private static void place(UUID raidId, RaidInstance instance, ServerPlayer host, ServerLevel level, Vec3 spot, Vec3 boss, double bossHalf, int inRaid,
                              List<Helper> helpers) {
        Vec3 f = new Vec3(boss.x - spot.x, 0, boss.z - spot.z);
        f = f.lengthSqr() < 1e-6 ? new Vec3(0, 0, -1) : f.normalize();
        float yaw = (float) Math.toDegrees(Math.atan2(-f.x, f.z));
        Raid r = new Raid(raidId, host.getUUID(), instance, level, f, yaw, tick);
        r.boss = boss;
        r.spot = spot;
        r.bossHalf = bossHalf;
        int first = Math.max(inRaid, LINE - helpers.size());
        for (int i = 0; i < helpers.size(); i++) {
            Helper h = helpers.get(i);
            int order = first + i;
            Vec3 at = SvRaidIntro.trainerSpot(spot, f, boss, order);
            HelperNpc npc = HelperNpc.posted(level, KIND, HelperNpc.lookFrom(h.look()), h.name(), at, yaw);
            if (npc == null) {
                RaidDenPlus.LOGGER.warn("Couldn't create helper {}", h.name());
                continue;
            }
            npc.unsaved();
            npc.setNoAi(true);
            npc.addTag(TAG);
            LIVE.add(npc.getUUID());
            if (!level.addFreshEntity(npc)) {
                LIVE.remove(npc.getUUID());
                RaidDenPlus.LOGGER.warn("Couldn't place helper {} at {}", h.name(), BlockPos.containing(at).toShortString());
                continue;
            }
            Member m = new Member(h, at);
            m.order = order;
            m.npc = npc;
            r.members.add(m);
            RaidDenPlus.LOGGER.debug("{} ({} Lv. {}) stands in place {} of {}'s raid line (the game's) at {}, facing the boss",
                    h.name(), h.species(), h.level(), order, host.getName().getString(), BlockPos.containing(at).toShortString());
        }
        if (r.members.isEmpty()) return;
        RAIDS.put(raidId, r);
    }

    // ------------------------------------------------------------------ the raid
    /** Ticks a raid's helpers; false once they're gone. */
    private static boolean tickRaid(Raid r) {
        String end = ended(r);
        PokemonBattle battle = end == null ? running(r) : null;
        if (end != null) {
            clear(r, end);
            return false;
        }
        hold(r);
        if (r.armedAt < 0) {
            if (battle == null) return true;
            r.armedAt = tick;
            RaidDenPlus.LOGGER.debug("the raid's battles are on: {} take their battle stance", names(r));
        }
        boolean max = MaxRaids.isMax(r.instance);
        // No battle on because the raiders are knocked out and waiting to revive: the helpers fight on, their hits dealt through
        // one of the waiting raiders. In a Max raid they attack at the end of each stand-in turn instead (standInStep).
        ServerPlayer down = battle == null ? SvRaidTimer.downIn(r.instance, r.host) : null;
        if (battle != null || down == null) {
            r.standInAttacks.clear();
            r.standInEndAt = -1;
        } else if (max) {
            standInStep(r);
        }
        if (!max) bossOnHelpers(r, battle, down);
        for (int i = 0; i < r.members.size(); i++) {
            Member m = r.members.get(i);
            if (m.down && !downTick(r, m, max)) continue;
            if (!m.thrown && tick >= r.armedAt + ARM + (long) i * THROW_GAP) throwOut(r, m);
            if (m.mon == null || m.mon.isRemoved()) continue;
            if (m.hitAt >= 0 && tick >= m.hitAt) {
                m.hitAt = -1;
                if (battle != null) hit(r, m, battle.getPlayers().getFirst(), battle);
                else if (down != null) hit(r, m, down, null);
            }
            // Max raids go by turns: helpers attack at the end of each turn, one after another, when MaxPace asks (phaseAttack)
            if (max) m.nextHit = -1;
            if ((battle != null || down != null) && m.hitAt < 0 && m.nextHit >= 0 && tick >= m.nextHit) attack(r, m, true);
        }
        return true;
    }

    /** Why this raid's helpers should be removed now, or null to keep them. */
    private static @Nullable String ended(Raid r) {
        if (r.instance.isFinished()) return "the raid is over";
        if (SvRaidAccess.raid(r.id) != r.instance) return "the raid was closed";
        Entity boss = r.instance.getBossEntity();
        if (boss == null || boss.isRemoved()) return "the boss is gone";
        boolean anyHelper = false;
        for (Member m : r.members) if (m.npc != null && !m.npc.isRemoved()) anyHelper = true;
        if (!anyHelper) return "the helpers were taken out of the den";
        boolean here = false;
        for (ServerPlayer p : new ArrayList<>(r.instance.session().activePlayers())) {
            if (!p.isRemoved() && p.level() == r.level) here = true;
        }
        if (here) {
            r.seenPlayer = true;
            r.goneSince = -1;
        } else if (r.seenPlayer) {
            if (r.goneSince < 0) r.goneSince = tick;
            else if (tick - r.goneSince > GONE_GRACE) return "every player has left the den";
        } else if (tick - r.since > ARRIVE_MAX) {
            return "no player came into the den";
        }
        return null;
    }

    /** A running player battle in this raid (the host's if theirs is running), or null. */
    private static @Nullable PokemonBattle running(Raid r) {
        PokemonBattle pick = null;
        for (PokemonBattle b : new ArrayList<>(r.instance.getBattles())) {
            if (b.getEnded() || b.getPlayers().isEmpty()) continue;
            ServerPlayer player = b.getPlayers().getFirst();
            if (player.isRemoved()) continue;
            if (player.getUUID().equals(r.host)) return b;
            if (pick == null) pick = b;
        }
        return pick;
    }

    /** Keeps everyone in place facing the boss; nothing should move them, but this puts them back if anything does. */
    private static void hold(Raid r) {
        for (Member m : r.members) {
            HelperNpc npc = m.npc;
            // in the line, then from the intro's Pokémon close-ups (the game's ResetTrainerPosition) behind their Pokémon on the arc
            Vec3 at = !SvRaidIntro.inBattlePlaces(r.id) ? m.at : npc != null ? SvRaidIntro.battleTrainerSpot(npc.level(), r.spot, r.forward, r.boss, m.order)
                    : SvRaidIntro.battleTrainerSpot(r.spot, r.forward, r.boss, m.order);
            float yaw = at == m.at ? r.yaw : SvRaidIntro.faceYaw(at, r.boss);
            if (npc != null && !npc.isRemoved() && npc.position().distanceToSqr(at) > 0.01) {
                npc.moveTo(at.x, at.y, at.z, yaw, 0f);
                npc.setYHeadRot(yaw);
                npc.setYBodyRot(yaw);
            }
            PokemonEntity mon = m.mon;
            if (mon == null || mon.isRemoved() || tick < m.settleAt) continue;
            if (m.monAt == null) {
                m.monAt = mon.position();
                continue;
            }
            if (mon.position().distanceToSqr(m.monAt) > 0.04) mon.moveTo(m.monAt.x, m.monAt.y, m.monAt.z, SvRaidIntro.faceYaw(m.monAt, r.boss), 0f);
            SvRaidIntro.faceBoss(mon, r.boss);
        }
    }

    /** The helper sends out their Pokémon using Cobblemon's send-out, which battleanim plays as our throw. */
    private static void throwOut(Raid r, Member m) {
        m.thrown = true;
        if (m.npc == null || m.npc.isRemoved()) return;
        Helper h = m.helper;
        Pokemon pokemon = make(h.species(), h.level(), h.aspects());
        if (pokemon == null) return;
        FormData form = pokemon.getForm();
        double half = form.getHitbox().width() * form.getBaseScale() * 0.5;
        // its place on the arc like the players' Pokémon (SvRaidIntro.pokemonSpot), facing the boss
        Vec3 target = SvRaidIntro.pokemonSpot(r.level, r.spot, r.forward, r.boss, m.order, half, r.bossHalf);
        float yaw = SvRaidIntro.faceYaw(target, r.boss);
        try {
            pokemon.sendOutWithAnimation(m.npc, r.level, target, null, true, null, entity -> {
                entity.setNoAi(true);
                entity.setPersistenceRequired();
                entity.setInvulnerable(true);
                entity.getEntityData().set(PokemonEntity.getUNBATTLEABLE(), true);
                entity.getEntityData().set(PokemonEntity.getCOUNTS_TOWARDS_SPAWN_CAP(), false);
                entity.getEntityData().set(PokemonEntity.getSPAWN_DIRECTION(), Mth.wrapDegrees(yaw));
                entity.setYRot(yaw);
                entity.setYBodyRot(yaw);
                entity.setYHeadRot(yaw);
                entity.yRotO = yaw;
                entity.yBodyRotO = yaw;
                entity.yHeadRotO = yaw;
                entity.addTag(TAG);
                LIVE.add(entity.getUUID());
                m.mon = entity;
                return Unit.INSTANCE;
            });
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Helper {} couldn't send out their {}: {}", h.name(), h.species(), e.toString());
            return;
        }
        m.settleAt = tick + SETTLE;
        m.nextHit = tick + FIRST_MIN + RANDOM.nextInt(FIRST_MAX - FIRST_MIN + 1);
        if (m.faints > 0 && MaxRaids.isMax(r.instance)) {
            // back from a faint: it attacks again after the next turn, like everyone else
            m.nextHit = -1;
            m.hitTurn = MaxStorm.turns(r.instance);
        }
        RaidDenPlus.LOGGER.debug("{} throws out {} Lv. {} at {}{}", h.name(), pokemon.getSpecies().getName(), h.level(),
                BlockPos.containing(target).toShortString(), m.mon == null ? " (Cobblemon didn't send it out)" : "");
    }

    /**
     * The helper's Pokémon uses a move on the boss: the attack animation now and the damage HIT_DELAY later (hit). camera points
     * the raiders' cameras at it in a Max raid.
     */
    private static void attack(Raid r, Member m, boolean camera) {
        List<Move> moves = damaging(m.mon.getPokemon());
        Move move = null;
        double total = 0;
        for (Move each : moves) total += each.getTemplate().getPower();
        double roll = RANDOM.nextDouble() * total;
        for (Move each : moves) {
            roll -= each.getTemplate().getPower();
            move = each;
            if (roll <= 0) break;
        }
        PokemonEntity mon = m.mon;
        // play Cobblemon's own move animation on the boss as a battle would (attack, particles, hit sound); fall back to the bare
        // attack pose when it can't play
        PokemonEntity boss = SvRaidAccess.boss(r.instance);
        boolean played = move != null && boss != null && RaidMoveFx.play(mon, List.of(boss), move.getTemplate());
        if (!played) {
            String category = move == null ? "physical" : move.getTemplate().getDamageCategory().getName().toLowerCase(Locale.ROOT);
            Set<String> animation = new LinkedHashSet<>();
            animation.add(category);
            animation.add("special".equals(category) ? "physical" : "special");
            new PlayPosableAnimationPacket(mon.getId(), animation, List.of())
                    .sendToPlayersAround(mon.getX(), mon.getY(), mon.getZ(), 128.0, mon.level().dimension(), viewer -> false);
        }
        int hitIn = played ? RaidMoveFx.HIT_TICKS : HIT_DELAY;
        m.move = move == null ? "a move" : move.getName();
        // point every raider's camera at it (RaidCam), held a second past its hit
        if (camera) RaidCam.helper(r.instance, m.npc, mon, m.helper.name(), move == null ? "" : move.getName(), hitIn / 20.0 + 1.0);
        // add Cobblemon's move line to every raider's battle log in a Max raid: "Trainer Mark's Toedscruel used Hex!"
        if (move != null && MaxRaids.isMax(r.instance)) {
            Component line = Component.translatable("cobblemon.battle.used_move",
                    Component.translatable("cobblemon.battle.owned_pokemon", m.helper.name(), mon.getPokemon().getSpecies().getTranslatedName()), move.getDisplayName());
            allyLine(r.instance, line);
            RaidDenPlus.LOGGER.debug("\"{}\" shown in the raid's {} battle log(s)", line.getString(), SvRaidAccess.battles(r.instance).size());
        }
        m.hitAt = tick + hitIn;
        m.nextHit = tick + Math.round(EVERY[star(r)] * (1 + (RANDOM.nextDouble() * 2 - 1) * EVERY_SPREAD));
    }

    // ------------------------------------------------------------------ the boss hits them
    /** A hit on a helper's Pokémon that hasn't landed yet (at is the tick it lands). */
    private record Landing(Raid raid, Member member, int damage, long at, double effect) {
    }

    /** A spread move the boss is about to use in its battles; every helper takes it as it plays (bossMoved). Dropped at until. */
    private record Spread(RaidInstance raid, String move, long until) {
    }

    /** What a move does to a helper's Pokémon. */
    private record Hit(int damage, String type, double effect) {
    }

    private static final List<Landing> LANDINGS = new ArrayList<>();
    private static final List<Spread> SPREADS = new ArrayList<>();
    /** A spread move's damage multiplier against each of several targets (Showdown's spread reduction). */
    static final double SPREAD_CUT = 0.75;
    /**
     * In ticks: from the boss's attack animation to the damage in a Tera raid, how long the round is held for it, a fainted
     * Pokémon's time in the den, and how close two stand-in turns can be before they count as one.
     */
    static final int BOSS_HIT = 14, BOSS_HOLD = 34, FAINT_GONE = 30, STAND_IN_SAME = 20;
    /** In ticks: a Tera raid's first boss move on the helpers once it starts (bossOnHelpers); later ones go by EVERY. */
    static final int BOSS_FIRST_MIN = 60, BOSS_FIRST_MAX = 100;
    /** A Tera raid's boss turns on the helpers every BOSS_EVERY helper rhythms (EVERY), so they last the raid instead of fainting every few turns. */
    static final int BOSS_EVERY = 2;
    static final int MAX_REVIVE_TURNS = SvRaidTimer.MAX_REVIVE_TURNS;
    private static final String FAINT_LINE = "cobblemon.battle.fainted", USED_LINE = "cobblemon.battle.used_move", OWNED = "cobblemon.battle.owned_pokemon";

    private static @Nullable Raid raidFor(RaidInstance raid) {
        for (Raid r : RAIDS.values()) if (r.instance == raid) return r;
        return null;
    }

    private static boolean hittable(Member m) {
        return !m.down && m.mon != null && !m.mon.isRemoved() && m.mon.getPokemon().getCurrentHealth() > 0 && tick >= m.settleAt;
    }

    /** The helpers the boss can hit now (Pokémon out and not fainted), by id. */
    static List<UUID> targets(RaidInstance raid) {
        Raid r = raid == null ? null : raidFor(raid);
        if (r == null) return List.of();
        List<UUID> out = new ArrayList<>();
        for (Member m : r.members) if (hittable(m)) out.add(m.helper.id());
        return out;
    }

    /**
     * Called by RaidTurns when the boss uses this move on that helper's Pokémon this round instead of on a raider. The move is shown
     * now (a Max Move played on it, with the raiders' camera when camera is set, or else the boss's attack animation) and the damage
     * applied when it lands. Returns the ticks it takes, which the round waits, or -1 when it can't be used (the Pokémon is down, or
     * it's a status move).
     */
    static int bossHit(RaidInstance raid, UUID helperId, String moveId, boolean camera) {
        Raid r = raidFor(raid);
        Member m = null;
        if (r != null) for (Member each : r.members) if (each.helper.id().equals(helperId)) m = each;
        if (m == null || !hittable(m)) return -1;
        PokemonEntity boss = SvRaidAccess.boss(raid);
        if (boss == null) return -1;
        boolean max = MaxRaids.isMax(raid);
        Hit h = estimate(boss.getPokemon(), m.mon.getPokemon(), moveId, max, false);
        if (h == null) return -1;
        String shown = max ? MaxMoves.ofType(boss.getPokemon(), h.type()) : null;
        if (shown == null) shown = moveId;
        allyLine(raid, Component.translatable(USED_LINE, boss.getPokemon().getSpecies().getTranslatedName(), Component.translatable("cobblemon.move." + shown)));
        double length = -1;
        if (max && camera) {
            Set<ServerPlayer> cam = new LinkedHashSet<>();
            for (ServerPlayer p : SvRaidAccess.players(raid)) if (!p.isRemoved() && p.level() == boss.level()) cam.add(p);
            length = MaxMoves.playOn(boss, m.mon, shown, cam);
        }
        int land, hold;
        if (length > 0) {
            land = (int) Math.round(length * 20);
            hold = land + 6 + MaxPace.GAP_TICKS;   // plus the 1.5 s gap before the turn goes on
        } else {
            bossPose(boss, moveId);
            land = BOSS_HIT;
            hold = BOSS_HOLD + (max ? MaxPace.GAP_TICKS : 0);
        }
        if (camera) RaidCam.bossOnHelper(raid, boss, m.mon, shown, length > 0, land / 20.0);
        LANDINGS.add(new Landing(r, m, h.damage(), tick + land, h.effect()));
        RaidDenPlus.LOGGER.debug("the boss uses {} on {}'s {}: {} damage when it lands in {} s (x{} type match-up{})", shown, m.helper.name(),
                m.mon.getPokemon().getSpecies().getName(), h.damage(), String.format(Locale.ROOT, "%.1f", land / 20.0), h.effect(), camera ? "" : ", no camera");
        return hold;
    }

    /** The boss's bare attack pose for this move (physical or special). */
    private static void bossPose(PokemonEntity boss, String moveId) {
        String category = category(moveId);
        Set<String> animation = new LinkedHashSet<>();
        animation.add(category);
        animation.add("special".equals(category) ? "physical" : "special");
        new PlayPosableAnimationPacket(boss.getId(), animation, List.of())
                .sendToPlayersAround(boss.getX(), boss.getY(), boss.getZ(), 160.0, boss.level().dimension(), viewer -> false);
    }

    /**
     * A Tera raid, where each helper fights the boss on its own like a raider: every BOSS_EVERY helper rhythms (EVERY) the boss
     * uses one of its damaging moves on a random helper, or on every helper at SPREAD_CUT for a spread move. bossHit's damage,
     * pose, hurt, faint and revival apply; no camera and no log line. It runs while a battle is on or a raider waits to revive,
     * and stops when neither is true, time is out (downIn) or the boss is at 0 HP.
     */
    private static void bossOnHelpers(Raid r, @Nullable PokemonBattle battle, @Nullable ServerPlayer down) {
        if ((battle == null && down == null) || r.instance.getCurrentHealth() <= 0) {
            r.bossNext = -1;
            return;
        }
        if (r.bossNext < 0) {
            r.bossNext = tick + BOSS_FIRST_MIN + RANDOM.nextInt(BOSS_FIRST_MAX - BOSS_FIRST_MIN + 1);
            RaidDenPlus.LOGGER.debug("the boss turns on the helpers in {} s", String.format(Locale.ROOT, "%.1f", (r.bossNext - tick) / 20.0));
            return;
        }
        if (tick < r.bossNext || pending(r.instance)) return;
        r.bossNext = tick + Math.round(EVERY[star(r)] * BOSS_EVERY * (1 + (RANDOM.nextDouble() * 2 - 1) * EVERY_SPREAD));
        List<UUID> up = targets(r.instance);
        PokemonEntity boss = SvRaidAccess.boss(r.instance);
        List<Move> moves = boss == null ? List.of() : damaging(boss.getPokemon());
        if (up.isEmpty() || moves.isEmpty()) {
            RaidDenPlus.LOGGER.debug("the boss has {} to attack", up.isEmpty() ? "no helper" : "no damaging move");
            return;
        }
        String move = moves.get(RANDOM.nextInt(moves.size())).getName();
        String target = RaidShowdown.target(move);
        if (target.startsWith("allAdjacentFoes/") || target.startsWith("allAdjacent/")) {
            bossPose(boss, move);
            int hit = 0;
            for (Member m : r.members) {
                if (!hittable(m)) continue;
                Hit h = estimate(boss.getPokemon(), m.mon.getPokemon(), move, false, true);
                if (h == null) continue;
                LANDINGS.add(new Landing(r, m, h.damage(), tick + BOSS_HIT, h.effect()));
                hit++;
            }
            RaidDenPlus.LOGGER.debug("the boss uses spread move {} on {} helper(s), next in {} s", move, hit,
                    String.format(Locale.ROOT, "%.1f", (r.bossNext - tick) / 20.0));
            return;
        }
        int hold = bossHit(r.instance, up.get(RANDOM.nextInt(up.size())), move, false);
        RaidDenPlus.LOGGER.debug("the boss's turn on a helper ({}), next in {} s", hold < 0 ? "it couldn't use " + move : move,
                String.format(Locale.ROOT, "%.1f", (r.bossNext - tick) / 20.0));
    }

    /** Whether a boss hit on this raid's helpers has yet to land; RaidTurns holds the turn until it does, so the boss only hits one target per turn. */
    static boolean pending(RaidInstance raid) {
        for (Landing l : LANDINGS) if (l.raid().instance == raid) return true;
        return false;
    }

    /** Called by RaidTurns when the boss will use a spread move this round; every helper takes it as it plays (bossMoved). */
    static void spreadPending(RaidInstance raid, String moveId) {
        if (raid == null || targets(raid).isEmpty()) return;
        SPREADS.add(new Spread(raid, moveId, tick + 1200));
        RaidDenPlus.LOGGER.debug("the boss's spread move {} will hit the helpers too as it plays", moveId);
    }

    /** For MaxPace: the helpers who can attack the boss now (Pokémon up and a raider's battle running to deal it through), in line order. */
    static List<UUID> attackers(RaidInstance raid) {
        Raid r = raid == null ? null : raidFor(raid);
        if (r == null || running(r) == null) return List.of();
        List<UUID> out = new ArrayList<>();
        for (Member m : r.members) if (hittable(m) && m.hitAt < 0) out.add(m.helper.id());
        return out;
    }

    /**
     * Called by MaxPace at the end of a Max raid turn: this helper's Pokémon attacks the boss now (animation now, hit HIT_DELAY later).
     * Returns the ticks it takes, or -1 when it can't.
     */
    static int phaseAttack(RaidInstance raid, UUID helperId) {
        Raid r = raidFor(raid);
        return r == null ? -1 : attackNow(r, helperId, true);
    }

    /** One helper's attack at the end of a turn; the ticks until its hit has landed, or -1 when it can't attack. */
    private static int attackNow(Raid r, UUID helperId, boolean camera) {
        for (Member m : r.members) {
            if (!m.helper.id().equals(helperId)) continue;
            if (!hittable(m) || m.hitAt >= 0) return -1;
            attack(r, m, camera);
            m.nextHit = -1;
            // hold the turn until its hit has landed
            return (int) Math.max(MaxPace.HELPER_TICKS, m.hitAt - tick + 4);
        }
        return -1;
    }

    /**
     * Plays a stand-in turn's end, like MaxPace's: once standInEndAt comes, the helpers with a Pokémon up attack the boss one
     * after another, each GAP_TICKS after the one before has landed. No camera, as nothing is shown to the waiting raiders.
     */
    private static void standInStep(Raid r) {
        if (r.standInEndAt >= 0 && tick >= r.standInEndAt) {
            r.standInEndAt = -1;
            r.standInAttacks.clear();
            for (Member m : r.members) if (hittable(m) && m.hitAt < 0) r.standInAttacks.add(m.helper.id());
            r.standInNext = tick;
            RaidDenPlus.LOGGER.debug("stand-in turn end: {} helper attack(s)", r.standInAttacks.size());
        }
        if (r.standInAttacks.isEmpty() || tick < r.standInNext) return;
        int took = attackNow(r, r.standInAttacks.removeFirst(), false);
        r.standInNext = tick + Math.max(0, took) + (took >= 0 && !r.standInAttacks.isEmpty() ? MaxPace.GAP_TICKS : 0);
    }

    /** Whether a stand-in turn's end is still to play or playing; SvRaidTimer waits for it before counting the next turn. */
    static boolean standInBusy(RaidInstance raid) {
        Raid r = raidFor(raid);
        return r != null && (r.standInEndAt >= 0 || !r.standInAttacks.isEmpty() || tick < r.standInNext);
    }

    /**
     * Called from mixin.RaidMoveDispatchMixin when a move starts playing (rather than when it is read). A pending boss spread
     * move also lands on every helper as its animation ends.
     */
    public static void movePlays(MoveInstruction move, PokemonBattle battle) {
        if (SPREADS.isEmpty()) return;
        BattlePokemon user = move.getUserPokemon();
        if (user == null || user.getActor().getSide() != battle.getSide2()) return;
        bossMoved(battle);
    }

    private static void bossMoved(PokemonBattle battle) {
        if (SPREADS.isEmpty()) return;
        RaidInstance raid = RaidTurns.raidOf(battle);
        if (raid == null) return;
        Spread spread = null;
        for (Spread s : SPREADS) if (s.raid() == raid) spread = s;
        if (spread == null) return;
        SPREADS.removeIf(s -> s.raid() == raid);
        Raid r = raidFor(raid);
        PokemonEntity boss = SvRaidAccess.boss(raid);
        if (r == null || boss == null) return;
        boolean max = MaxRaids.isMax(raid);
        for (Member m : r.members) {
            if (!hittable(m)) continue;
            Hit h = estimate(boss.getPokemon(), m.mon.getPokemon(), spread.move(), max, true);
            if (h == null) continue;
            // timed with the battle's move: a Max Move's damage lands when it ends, a normal move's straight away
            String id = max ? MaxMoves.ofType(h.type()) : null;
            var fx = id == null ? null : MaxMoveList.of(id);
            long land = fx == null ? BOSS_HIT : Math.round((fx.length + 0.2) * 20);
            LANDINGS.add(new Landing(r, m, h.damage(), tick + land, h.effect()));
            RaidDenPlus.LOGGER.debug("the boss's spread move {} hits {}'s {} too: {} damage", spread.move(), m.helper.name(),
                    m.mon.getPokemon().getSpecies().getName(), h.damage());
        }
    }

    /**
     * Called by SvRaidTimer when a stand-in turn begins in a Max raid with no battle running (every raider down and waiting). It
     * counts towards the helpers' revivals, and the boss attacks one of them with a damaging move, using its attack animation
     * rather than the full Max Move sequence since a stand-in turn is only FALLBACK_TURN_TICKS long. Then, as at the end of a
     * real turn, the helpers attack the boss one after another (standInStep).
     */
    static void standInTurn(RaidInstance raid) {
        Raid r = raidFor(raid);
        if (r == null || tick - r.standInAt < STAND_IN_SAME) return;
        r.standInAt = tick;
        r.standIns++;
        List<UUID> up = targets(raid);
        PokemonEntity boss = SvRaidAccess.boss(raid);
        RaidDenPlus.LOGGER.debug("a stand-in turn ({} so far): {}", r.standIns, up.isEmpty() || boss == null ? "no helper to attack" : "the boss attacks a helper");
        if (up.isEmpty() || boss == null) return;
        List<Move> moves = damaging(boss.getPokemon());
        int hold = moves.isEmpty() ? -1 : bossHit(raid, up.get(RANDOM.nextInt(up.size())), moves.get(RANDOM.nextInt(moves.size())).getName(), false);
        if (r.standInEndAt < 0 && r.standInAttacks.isEmpty()) r.standInEndAt = tick + (hold > 0 ? hold : MaxPace.GAP_TICKS);
    }

    /** The damage the standard formula gives for this move from user to target (type and effectiveness from Showdown's chart); null for a status move. */
    private static @Nullable Hit estimate(Pokemon user, Pokemon target, String moveId, boolean max, boolean spread) {
        String[] f = RaidShowdown.hit(moveId, max, types(target), types(user)).split("/");
        int power;
        String type, category;
        double effect;
        boolean stab;
        if (f.length >= 5) {
            power = parse(f[0]);
            type = f[1];
            category = f[2];
            effect = parseDouble(f[3]);
            stab = f[4].equals("1");
        } else {
            // Showdown doesn't know it: use Cobblemon's move and power, with neutral effectiveness
            MoveTemplate t = Moves.getByName(moveId);
            if (t == null) return null;
            power = (int) Math.round(t.getPower() * (max ? 1.4 : 1));
            type = t.getElementalType().getName();
            category = t.getDamageCategory().getName();
            effect = 1;
            stab = types(user).contains(type.toLowerCase(Locale.ROOT));
        }
        if (power <= 0 || category.equalsIgnoreCase("status")) return null;
        boolean physical = category.equalsIgnoreCase("physical");
        double attack = physical ? user.getAttack() : user.getSpecialAttack();
        double defence = Math.max(1, physical ? target.getDefence() : target.getSpecialDefence());
        double base = Math.floor(Math.floor(Math.floor(2 * user.getLevel() / 5.0 + 2) * power * attack / defence) / 50) + 2;
        double damage = base * (spread ? SPREAD_CUT : 1) * (0.85 + RANDOM.nextDouble() * 0.15) * (stab ? 1.5 : 1) * effect;
        return new Hit(effect <= 0 ? 0 : Math.max(1, (int) Math.floor(damage)), type, effect);
    }

    private static String types(Pokemon pokemon) {
        FormData form = pokemon.getForm();
        String out = form.getPrimaryType().getName().toLowerCase(Locale.ROOT);
        if (form.getSecondaryType() != null) out += "," + form.getSecondaryType().getName().toLowerCase(Locale.ROOT);
        return out;
    }

    private static String category(String moveId) {
        MoveTemplate t = Moves.getByName(moveId);
        return t == null ? "physical" : t.getDamageCategory().getName().toLowerCase(Locale.ROOT);
    }

    private static int parse(String s) {
        try {
            return (int) Math.round(Double.parseDouble(s));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static double parseDouble(String s) {
        try {
            return Double.parseDouble(s);
        } catch (NumberFormatException e) {
            return 1;
        }
    }

    /** A hit lands: takes HP off the Pokémon (shown on the ally list), plays its hurt animation and red flash, and faints it at 0. */
    private static void land(Landing l) {
        Member m = l.member();
        Raid r = l.raid();
        if (m.down || m.mon == null || m.mon.isRemoved() || !RAIDS.containsValue(r)) {
            RaidDenPlus.LOGGER.debug("the boss's hit on {}'s Pokémon ({} damage) didn't land: {}", m.helper.name(), l.damage(),
                    !RAIDS.containsValue(r) ? "the raid's helpers are gone" : m.down ? "it had already fainted" : "it's out of the den");
            return;
        }
        PokemonEntity mon = m.mon;
        Pokemon pokemon = mon.getPokemon();
        int before = pokemon.getCurrentHealth(), after = Math.max(0, before - l.damage());
        // Never 0 on the entity: a Pokémon at 0 HP outside a battle dies like a wild one and drops loot. A fainted helper is shown
        // at 0 through m.down instead.
        pokemon.setCurrentHealth(Math.max(1, after));
        Component owned = Component.translatable(OWNED, m.helper.name(), pokemon.getSpecies().getTranslatedName());
        if (l.effect() <= 0) {
            allyLine(r.instance, Component.translatable("cobblemon.battle.immune", owned));
        } else {
            Set<String> hurt = new LinkedHashSet<>(List.of("recoil", "hurt"));
            new PlayPosableAnimationPacket(mon.getId(), hurt, List.of())
                    .sendToPlayersAround(mon.getX(), mon.getY(), mon.getZ(), 160.0, mon.level().dimension(), viewer -> false);
            for (ServerPlayer p : r.level.players()) {
                if (p.distanceToSqr(mon) < 160 * 160) p.connection.send(new ClientboundHurtAnimationPacket(mon));
            }
        }
        RaidDenPlus.LOGGER.debug("the boss hit {}'s {} for {} (hp {} -> {})", m.helper.name(), pokemon.getSpecies().getName(), before - after, before, after);
        if (after > 0) return;
        m.down = true;
        m.faints++;
        m.hitAt = -1;
        m.nextHit = -1;
        m.goneAt = tick + FAINT_GONE;
        boolean max = MaxRaids.isMax(r.instance);
        if (max) m.downAt = MaxStorm.turns(r.instance) + r.standIns;
        // a helper's knockout grows a Max raid's storm the same as a player's
        if (max) MaxStorm.fainted(r.instance);
        else m.downUntil = tick + Math.round(Math.min(SvRaidTimer.REVIVE_MAX, SvRaidTimer.REVIVE * m.faints) * 20);
        new PlayPosableAnimationPacket(mon.getId(), Set.of("faint"), List.of())
                .sendToPlayersAround(mon.getX(), mon.getY(), mon.getZ(), 160.0, mon.level().dimension(), viewer -> false);
        allyLine(r.instance, Component.translatable(FAINT_LINE, owned));
        RaidDenPlus.LOGGER.debug("{}'s {} fainted (faint {}): back {}", m.helper.name(), pokemon.getSpecies().getName(), m.faints,
                max ? "after " + MAX_REVIVE_TURNS + " turns (turn count " + m.downAt + ", nothing on screen)"
                        : "in " + Math.min(SvRaidTimer.REVIVE_MAX, SvRaidTimer.REVIVE * m.faints) + " s");
    }

    /**
     * Ticks a fainted helper: removes its Pokémon once the faint has played and sends it out again when due. Returns true when it
     * has been sent back out and the member should carry on this tick.
     */
    private static boolean downTick(Raid r, Member m, boolean max) {
        if (m.goneAt >= 0 && tick >= m.goneAt) {
            m.goneAt = -1;
            if (m.mon != null && !m.mon.isRemoved()) {
                LIVE.remove(m.mon.getUUID());
                m.mon.discard();
            }
        }
        if (m.goneAt >= 0) return false;
        int turns = MaxStorm.turns(r.instance) + r.standIns;
        if (max ? turns < m.downAt + MAX_REVIVE_TURNS : tick < m.downUntil) return false;
        m.down = false;
        m.thrown = false;
        m.mon = null;
        m.monAt = null;
        m.hitAt = -1;
        m.nextHit = -1;
        RaidDenPlus.LOGGER.debug("{}'s Pokémon is back up ({}): thrown out again", m.helper.name(),
                max ? "turn count " + turns + ", fainted at " + m.downAt : "its " + Math.min(SvRaidTimer.REVIVE_MAX, SvRaidTimer.REVIVE * m.faints) + " s are up");
        return true;
    }

    /** This raid's helpers for its ally list (SvRaidAllies), with the Pokémon they've thrown out (none before that). */
    static List<SvRaidAllies.Ally> allies(RaidInstance raid) {
        List<SvRaidAllies.Ally> out = new ArrayList<>();
        for (Raid r : RAIDS.values()) {
            if (r.instance != raid) continue;
            for (Member m : r.members) {
                Pokemon pokemon = m.mon == null ? null : m.mon.getPokemon();
                out.add(pokemon == null ? SvRaidAllies.Ally.waiting(m.helper.id(), m.helper.name(), m.helper.look())
                        : SvRaidAllies.ally(m.helper.id(), m.helper.name(), m.helper.look(), pokemon, m.down ? 0f : pokemon.getCurrentHealth() / (float) Math.max(1, pokemon.getMaxHealth())));
            }
        }
        return out;
    }

    private static int star(Raid r) {
        return Mth.clamp(SvRaidWin.raidStars(r.instance), 1, 7) - 1;
    }

    /**
     * Takes the helper's hit off the raid's shared health through Raid Dens' own syncHealth on behalf of that battle's player, then
     * removes the damage it credited to them. With no battle (battle null) it goes through a raider who is knocked out and still
     * in the raid's players, which syncHealth handles without a battle: every running battle and the boss bar are still updated.
     */
    private static void hit(Raid r, Member m, ServerPlayer player, @Nullable PokemonBattle battle) {
        try {
            float current = r.instance.getCurrentHealth();
            if (current <= 0 || SvRaidTimer.outOfTime(r.instance)) return;
            if (battle == null && !r.instance.session().activePlayers().contains(player)) {
                RaidDenPlus.LOGGER.debug("{}'s hit didn't land: no battle on and {} isn't in the raid's players", m.helper.name(), player.getName().getString());
                return;
            }
            PokemonEntity boss = r.instance.getBossEntity();
            if (boss == null) return;
            int own = Math.max(1, boss.getPokemon().getMaxHealth());
            double spread = 1 + (RANDOM.nextDouble() * 2 - 1) * HIT_SPREAD;
            float damage = Math.min(current, SvRaidShield.helperDamage(r.instance, (float) Math.max(1, Math.round(own * HIT[star(r)] * spread))));
            RaidDamageAccessor record = (RaidDamageAccessor) r.instance.session().getDamageRecord(player);
            float credit = record.raid_den_plus$getDamage();
            try {
                r.instance.syncHealth(player, battle, damage);
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.warn("Raid Dens' health sync failed part way through {}'s hit: {}", m.helper.name(), e.toString());
            } finally {
                record.raid_den_plus$setDamage(credit);
            }
            // the boss flinches as it does from a battle hit (Cobblemon's DamageInstruction plays "recoil" on the Pokémon hit)
            new PlayPosableAnimationPacket(boss.getId(), new LinkedHashSet<>(List.of("recoil", "hurt")), List.of())
                    .sendToPlayersAround(boss.getX(), boss.getY(), boss.getZ(), 160.0, boss.level().dimension(), viewer -> false);
            float after = r.instance.getCurrentHealth();
            RaidDenPlus.LOGGER.debug("{}'s {} used {} on the boss: {} damage, the raid's health {} -> {}{} (through {}'s {})",
                    m.helper.name(), m.mon.getPokemon().getSpecies().getName(), m.move, (int) damage, Math.round(current), Math.round(after),
                    after <= 0 ? ", the boss is down" : "", player.getName().getString(), battle == null ? "place while they wait to revive" : "battle");
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't apply helper {}'s hit: {}", m.helper.name(), e.toString());
        }
    }

    /**
     * Called by SvRaidWin when the boss is gone at the end of the raid: removes the helpers' Pokémon straight away with no recall
     * beam, sound or ball. They aren't sent out again, and the helpers themselves stay until the raid is cleared.
     */
    public static int quietRecall(UUID host) {
        int gone = 0;
        for (Raid r : RAIDS.values()) {
            if (!r.host.equals(host)) continue;
            for (Member m : r.members) {
                if (m.mon != null && !m.mon.isRemoved()) {
                    LIVE.remove(m.mon.getUUID());
                    m.mon.discard();
                    gone++;
                }
            }
        }
        return gone;
    }

    private static void clear(Raid r, String why) {
        int gone = 0;
        for (Member m : r.members) {
            if (m.npc != null) {
                LIVE.remove(m.npc.getUUID());
                if (!m.npc.isRemoved()) {
                    m.npc.discard();
                    gone++;
                }
            }
            if (m.mon != null) {
                LIVE.remove(m.mon.getUUID());
                if (!m.mon.isRemoved()) m.mon.discard();
            }
        }
        RaidDenPlus.LOGGER.debug("{} taken out of the raid ({}; {} were still in the den)", names(r), why, gone);
    }

    private static String names(Raid r) {
        return String.join(", ", r.members.stream().map(m -> m.helper.name()).toList());
    }

    /** The id of the raid this player is taking part in (Raid Dens' crystal UUID), or null. */
    private static @Nullable UUID raidIdOf(ServerPlayer player) {
        RaidJoinHelper.Participant participant = RaidJoinHelper.getParticipant(player);
        return participant == null ? null : participant.raid();
    }

    // ------------------------------------------------------------------ dev commands
    /** The caller's raid id, or null after telling them they're not in a raid. */
    private static @Nullable UUID callersRaid(CommandContext<CommandSourceStack> context, ServerPlayer player) {
        UUID id = raidIdOf(player);
        if (id == null || !RaidHelper.ACTIVE_RAIDS.containsKey(id)) {
            say(context, "You're not in a raid: start one (crd dens <x y z> tier TIER_THREE, then right-click the crystal) and run this in its den.");
            return null;
        }
        return id;
    }

    private static int joinCommand(CommandContext<CommandSourceStack> context, int count) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        UUID raid = callersRaid(context, player);
        if (raid == null) return 0;
        if (RAIDS.containsKey(raid)) {
            say(context, "This raid already has its helpers (the clear command takes them out).");
            return 0;
        }
        RaidSession session = RaidHelper.ACTIVE_RAIDS.get(raid);
        RaidBoss boss = session.boss();
        int stars = boss == null ? 3 : boss.getTier().ordinal() + 1;
        int inRaid = session.activePlayers().size();
        int n = count >= 0 ? count : Math.max(0, LINE - inRaid);
        if (n == 0) {
            say(context, "The line is full: no helpers needed.");
            return 0;
        }
        List<Helper> helpers = roll(player.serverLevel(), stars, n);
        join(player, helpers);
        say(context, "Rolled " + helpers.size() + " helper(s) for your " + stars + "-star raid: " + String.join(", ",
                helpers.stream().map(h -> h.name() + " (" + h.species() + " Lv. " + h.level() + ")").toList()) + ". They throw once your battle is on.");
        return helpers.size();
    }

    private static int clearCommand(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        UUID raid = callersRaid(context, player);
        if (raid == null) return 0;
        Raid r = RAIDS.remove(raid);
        if (r == null) {
            say(context, "This raid has no helpers.");
            return 0;
        }
        clear(r, "the dev command");
        say(context, "Helpers taken out.");
        return 1;
    }

    private static void say(CommandContext<CommandSourceStack> context, String text) {
        context.getSource().sendSuccess(() -> Component.literal(text), false);
        RaidDenPlus.LOGGER.debug("{}", text);
    }

    /** A line about the helpers in every raider's battle log. Max raids only: a Tera raider's log shows their own battle alone. */
    private static void allyLine(RaidInstance raid, Component line) {
        if (MaxRaids.isMax(raid)) SvRaidShield.say(raid, line);
    }
}
