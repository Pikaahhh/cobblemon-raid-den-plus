package dev.raiddenplus.compat;

import com.cobblemon.mod.common.CobblemonSounds;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.api.moves.MoveSet;
import com.cobblemon.mod.common.api.moves.MoveTemplate;
import com.cobblemon.mod.common.api.moves.categories.DamageCategories;
import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.api.types.ElementalType;
import com.cobblemon.mod.common.api.types.ElementalTypes;
import com.cobblemon.mod.common.battles.interpreter.instructions.MoveInstruction;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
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
import com.necro.raid.dens.common.util.RaidUtils;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.dev.DevCommands;
import dev.raiddenplus.helper.HelperNpc;
import dev.raiddenplus.helper.HelperRoster;
import kotlin.Unit;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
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
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * NPC helper trainers that fill a raid up to four raiders. The lobby asks roll for as many as it needs and hands them to
 * join when the raid starts.
 * <ul>
 * <li>Each helper has a random outfit and name and one Pokémon of any family that isn't legendary, mythical, an Ultra
 *     Beast, restricted, paradox or a baby. It is evolved as far as its level allows and knows an attack that works on the
 *     boss. Its level is the star's boss level plus 0 to LEVEL_OVER.</li>
 * <li>Once the host's raid is running, each helper takes the next free place in the players' line
 *     (SvRaidIntro.trainerSpot). They are HelperNpcs of kind KIND: never saved, no AI, invulnerable and held in place.</li>
 * <li>When the first player's battle is running they throw in turn, THROW_GAP apart, and each Pokémon lands in its place
 *     round the boss (SvRaidIntro.pokemonSpot). To Cobblemon it is wild, so it is made uncatchable, unbattleable and
 *     invulnerable, and kept out of the spawn cap.</li>
 * <li>Each helper then fights in a Cobblemon battle of its own (SvRaidHelperBattle). Only the damage taken off the raid's
 *     shared HP is scaled. A battle that breaks off with its Pokémon still standing is restarted AGAIN ticks later, at most
 *     MOST_TRIES times in a row.</li>
 * <li>A fainted Pokémon is recalled and sent out again when a raider's would be: after MAX_REVIVE_TURNS turns in a Max
 *     raid, or SvRaidTimer.REVIVE seconds (longer each time) in a Tera raid, where it costs no time.</li>
 * <li>They are removed when the raid ends, its boss is gone, every player has been out of the den for GONE_GRACE ticks, or
 *     the server stops. Anything of theirs loaded from a save (TAG) is dropped.</li>
 * </ul>
 * Dev builds add commands to add or clear helpers and to check their damage (SvRaidHelperSim).
 */
public final class SvRaidHelpers {
    /** A helper trainer: display name, look (HelperNpc.lookText), and their Pokémon's species id, level and comma-separated aspects. */
    public record Helper(UUID id, String name, String look, String species, int level, String aspects) {
    }

    public static final String KIND = "sv_raid_helper";
    public static final String TAG = "raid_den_plus.sv_raid_helper";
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
    /**
     * In ticks: the gap between two helpers' battles starting, and the wait before a broken-off one restarts (at most
     * MOST_TRIES times a send-out).
     */
    static final int STAGGER = 3, AGAIN = 60, MOST_TRIES = 4;
    /** In ticks after a faint: when the Pokémon is removed and its battle ended, whatever else happens. */
    static final int FAINT_GONE = 100, FAINT_OVER = 240;
    /** The tick of a fainted Pokémon's death at which Cobblemon beams a trainer's back to its ball, and that beam's mode. */
    private static final int BEAM_AT = 30, BEAM = 3;
    /** In ticks after landing: how long a Max raid's round waits for a helper to join it. */
    static final int JOIN_MAX = 160;

    private static final class Member {
        final Helper helper;
        final Vec3 at;
        int order;
        HelperNpc npc;
        PokemonEntity mon;
        Vec3 monAt;
        boolean thrown;
        /** The tick its Pokémon has landed, and the earliest tick its battle may start. */
        long settleAt = -1, startAt = -1;
        @Nullable SvRaidHelperBattle fight;
        int tries;
        /** Whether its Pokémon has fainted, and whether the recall beam has played. */
        boolean down, beamed;
        int faints, downAt;
        long fellAt = -1, downUntil = -1;

        Member(Helper helper, Vec3 at) {
            this.helper = helper;
            this.at = at;
        }

        boolean here() {
            return npc != null && !npc.isRemoved();
        }

        boolean fighting() {
            return fight != null && !fight.over();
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
        /** Whether it has moved out of the battle cameras' way (stepOut). */
        boolean stepped;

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
    private static long tick;

    public static void register() {
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> tick(event.getServer()));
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
            SvRaidHelperBattle.forget();
        });
        DevCommands.register(dev -> dev
                .then(Commands.literal("raidhelpers")
                        .executes(context -> joinCommand(context, -1))
                        .then(Commands.argument("count", IntegerArgumentType.integer(0, LINE - 1))
                                .executes(context -> joinCommand(context, IntegerArgumentType.getInteger(context, "count"))))
                        .then(Commands.literal("clear").executes(SvRaidHelpers::clearCommand))
                        .then(SvRaidHelperSim.logCommand())
                        .then(SvRaidHelperSim.reportCommand())
                        .then(SvRaidHelperSim.simCommand())));
        SvRaidHelperSim.register();
    }

    // ------------------------------------------------------------------ who
    /**
     * Rolls count helpers for a raid of this many stars (1 to 7). foe is the types its boss battles with, or empty when
     * unknown.
     */
    public static List<Helper> roll(ServerLevel level, int stars, int count, List<String> foe) {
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
                Pokemon made = make(grown.getResourceIdentifier().toString(), pokemonLevel, "", foe);
                if (made == null || !attacks(made, foe)) continue;
                species = grown;
                pokemon = made;
            }
            if (pokemon == null) {
                species = PokemonSpecies.getByName("pikachu");
                pokemon = species == null ? null : make(species.getResourceIdentifier().toString(), pokemonLevel, "", foe);
                RaidDenPlus.LOGGER.warn("No species fit for a {}-star helper after {} tries: {}", star, TRIES, pokemon == null ? "none" : "a Pikachu");
                if (pokemon == null) continue;
            }
            taken.add(species);
            String aspects = String.join(",", new TreeSet<>(pokemon.getAspects()));
            out.add(new Helper(UUID.randomUUID(), name, look, species.getResourceIdentifier().toString(), pokemonLevel, aspects));
        }
        RaidDenPlus.LOGGER.debug("Rolled {} helper(s) for a {}-star raid (boss level {}, type {}): {}", out.size(), star, bossLevel, foe,
                String.join(", ", out.stream().map(h -> h.name() + " with " + h.species() + " Lv. " + h.level() + (h.aspects().isEmpty() ? "" : " [" + h.aspects() + "]")).toList()));
        return out;
    }

    private static boolean fits(Species species) {
        FormData form = species.getStandardForm();
        EntityDimensions box = form.getHitbox();
        float scale = form.getBaseScale();
        return box.width() * scale <= WIDEST && box.height() * scale <= TALLEST;
    }

    /**
     * Creates a helper's Pokémon as Cobblemon does at that level, with the gender from aspects and never shiny, then
     * replaces unsuitable moves (moves). Null when it can't be made or has an Ability Raid Dens blacklists.
     */
    static @Nullable Pokemon make(String species, int level, String aspects, List<String> foe) {
        StringBuilder properties = new StringBuilder(species).append(" level=").append(level).append(" shiny=no uncatchable=yes");
        Set<String> has = aspects.isEmpty() ? Set.of() : Set.of(aspects.split(","));
        if (has.contains("female")) properties.append(" gender=female");
        else if (has.contains("male")) properties.append(" gender=male");
        try {
            for (int tries = 0; tries < 8; tries++) {
                Pokemon pokemon = PokemonProperties.Companion.parse(properties.toString()).create();
                if (RaidUtils.isAbilityBlacklisted(pokemon.getAbility())) continue;
                moves(pokemon, foe);
                return pokemon;
            }
            return null;
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't create a helper's {} at level {}: {}", species, level, e.toString());
            return null;
        }
    }

    /**
     * Moves helpers don't bring: ones that faint or badly hurt their user, end the battle, need a second Pokémon or do
     * little to a raid boss.
     */
    private static final Set<String> UNWANTED = Set.of("explosion", "selfdestruct", "mistyexplosion", "mindblown", "steelbeam", "chloroblast", "memento",
            "finalgambit", "healingwish", "lunardance", "perishsong", "destinybond", "curse", "bellydrum", "transform", "teleport", "batonpass",
            "shedtail", "revivalblessing", "allyswitch", "followme", "ragepowder", "roar", "whirlwind", "dragontail", "circlethrow", "snore",
            "sleeptalk", "spite", "grudge", "splash", "celebrate", "holdhands", "lastresort", "synchronoise", "dreameater", "focuspunch", "belch",
            "fling", "spitup", "swallow", "stockpile", "naturalgift", "copycat", "mefirst", "mirrormove", "guardswap", "luckychant", "lockon",
            "mindreader", "magiccoat", "snatch");
    /** How many of its moves should be attacks that work on the boss, if it has learnt that many. */
    private static final int ATTACKS = 2;

    private static boolean brings(MoveTemplate move) {
        return !UNWANTED.contains(move.getName()) && !RaidUtils.isMoveBlacklisted(move.getName());
    }

    private static boolean attack(MoveTemplate move) {
        return move.getDamageCategory() != DamageCategories.INSTANCE.getSTATUS() && move.getPower() > 0;
    }

    private static boolean attacks(Pokemon pokemon, List<String> foe) {
        return !hurting(pokemon.getMoveSet().getMoveTemplates(), foe).isEmpty();
    }

    /** The attacks that a boss of these types isn't immune to. */
    private static Set<MoveTemplate> hurting(List<MoveTemplate> moves, List<String> foe) {
        List<MoveTemplate> attacks = moves.stream().filter(SvRaidHelpers::attack).toList();
        double[] hits = foe.isEmpty() ? null : RaidShowdown.hits(attacks.stream().map(MoveTemplate::getName).toList(), foe);
        if (hits == null) return new HashSet<>(attacks);
        Set<MoveTemplate> out = new HashSet<>();
        for (int i = 0; i < hits.length; i++) if (hits[i] > 0) out.add(attacks.get(i));
        return out;
    }

    /**
     * The types a boss battles with, as Showdown ids: its Tera type in a Tera raid, or its own for Stellar, which Max dens
     * also use.
     */
    static List<String> foe(String tera, @Nullable FormData form) {
        String type = tera.toLowerCase(Locale.ROOT);
        if (!type.isEmpty() && !type.equals(MaxRaids.STELLAR) && ElementalTypes.get(type) != null) return List.of(type);
        List<String> own = new ArrayList<>();
        if (form != null) for (ElementalType each : form.getTypes()) own.add(each.showdownId());
        return own;
    }

    /** The types this raid's boss battles with, or empty when unknown. */
    private static List<String> foe(RaidInstance raid) {
        PokemonEntity boss = SvRaidAccess.boss(raid);
        if (boss == null) return List.of();
        return foe(MaxRaids.isMax(raid) ? MaxRaids.STELLAR : boss.getPokemon().getTeraType().showdownId(), boss.getPokemon().getForm());
    }

    /**
     * Replaces unwanted moves with the latest others the species has learnt by this level, then swaps in attacks that work
     * on the boss until there are ATTACKS of them.
     */
    private static void moves(Pokemon pokemon, List<String> foe) {
        MoveSet set = pokemon.getMoveSet();
        List<MoveTemplate> had = set.getMoveTemplates(), keep = new ArrayList<>(had);
        keep.removeIf(move -> !brings(move));
        List<MoveTemplate> learnt = new ArrayList<>(pokemon.getForm().getMoves().getLevelUpMovesUpTo(pokemon.getLevel()));
        Collections.reverse(learnt);
        learnt.removeIf(move -> !brings(move) || keep.contains(move));
        while (keep.size() < MoveSet.MOVE_COUNT && !learnt.isEmpty()) keep.add(learnt.removeFirst());
        List<MoveTemplate> all = new ArrayList<>(keep);
        all.addAll(learnt);
        Set<MoveTemplate> hurting = hurting(all, foe);
        learnt.removeIf(move -> !hurting.contains(move));
        while (!learnt.isEmpty() && keep.stream().filter(hurting::contains).count() < ATTACKS) {
            int out = -1;
            for (int i = 0; i < keep.size(); i++) {
                if (!hurting.contains(keep.get(i)) && (out < 0 || attack(keep.get(i)) || !attack(keep.get(out)))) out = i;
            }
            if (out < 0) break;
            keep.set(out, learnt.removeFirst());
        }
        if (keep.equals(had)) return;
        set.clear();
        for (MoveTemplate move : keep) set.add(move.create());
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
                RaidDenPlus.LOGGER.debug("Dropped a saved {} at {}", e.getName().getString(), e.blockPosition().toShortString());
                e.discard();
            }
            STALE.clear();
        }
        if (!PENDING.isEmpty()) {
            for (Pending p : new ArrayList<>(PENDING)) if (resolve(server, p)) PENDING.remove(p);
        }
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
        SvRaidIntro.rightOut(boss, false);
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
        if (end != null) {
            clear(r, end);
            return false;
        }
        hold(r);
        PokemonBattle battle = running(r);
        if (r.armedAt < 0) {
            if (battle == null) return true;
            r.armedAt = tick;
            RaidDenPlus.LOGGER.debug("The raid's battles have started: {} take their battle stance", names(r));
        }
        boolean max = MaxRaids.isMax(r.instance);
        // helpers fight on while knocked out raiders wait to revive
        boolean fighting = battle != null || SvRaidTimer.downIn(r.instance, r.host) != null;
        boolean on = fighting && SvRaidAccess.health(r.instance) > 0 && !SvRaidTimer.outOfTime(r.instance);
        for (int i = 0; i < r.members.size(); i++) {
            Member m = r.members.get(i);
            if (!m.here()) {
                if (m.fighting()) m.fight.stop("the helper is gone");
                continue;
            }
            if (m.down && !(downTick(r, m, max) && on)) continue;
            if (m.down) back(r, m, max);
            if (!m.thrown && tick >= r.armedAt + ARM + (long) i * THROW_GAP) throwOut(r, m);
            if (m.mon == null) continue;
            if (m.mon.getPokemon().getCurrentHealth() <= 0) {
                fell(r, m, max);
                continue;
            }
            if (m.fight != null && m.fight.over()) {
                if (m.fight.played() > 1) m.tries = 0;   // it has been working, so start counting failures afresh
                m.fight = null;
                m.startAt = tick + AGAIN;
            }
            if (m.mon.isRemoved()) {
                if (m.fight != null) m.fight.stop("its Pokémon is gone");
                continue;
            }
            if (m.fight != null) m.fight.tick(tick, fighting);
            else if (on && m.tries < MOST_TRIES && tick >= m.startAt) battle(r, m);
        }
        share(r, battle);
        return true;
    }

    private static void battle(Raid r, Member m) {
        m.tries++;
        try {
            m.fight = SvRaidHelperBattle.start(r.instance, m.helper.id(), m.helper.name(), m.npc, m.mon);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't start {}'s raid battle", m.helper.name(), e);
        }
        if (m.fight == null) m.startAt = tick + AGAIN;
    }

    /**
     * Sets the raid's current battle on the boss's Pokémon, which only remembers the last one to take it in. A raider's is
     * preferred.
     */
    private static void share(Raid r, @Nullable PokemonBattle battle) {
        PokemonEntity boss = r.instance.getBossEntity();
        UUID in = battle == null ? null : battle.getBattleId();
        for (Member m : r.members) if (in == null && m.fighting()) in = m.fight.battle.getBattleId();
        if (boss != null && in != null && !in.equals(boss.getBattleId())) boss.setBattleId(in);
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
        if (!r.stepped && SvRaidIntro.introOver(r.id)) stepOut(r);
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

    /**
     * After the intro in a Tera raid, moves the helper in the right place and their Pokémon out of the raiders' view of the
     * boss (SvRaidIntro.RIGHT). Max raid cameras stand elsewhere (MaxWaitCams).
     */
    private static void stepOut(Raid r) {
        r.stepped = true;
        if (MaxRaids.isMax(r.instance)) return;
        for (Member m : r.members) {
            if (m.order != SvRaidIntro.RIGHT) continue;
            SvRaidIntro.rightOut(r.boss, true);
            if (m.mon != null && !m.mon.isRemoved()) {
                m.monAt = SvRaidIntro.pokemonSpot(r.level, r.spot, r.forward, r.boss, m.order, SvRaidIntro.drawnHalf(m.mon), r.bossHalf);
            }
            RaidDenPlus.LOGGER.debug("{} steps aside, out of the raiders' view of the boss", m.helper.name());
        }
    }

    /** The helper sends out their Pokémon using Cobblemon's send-out, which battleanim plays as our throw. */
    private static void throwOut(Raid r, Member m) {
        m.thrown = true;
        if (m.npc == null || m.npc.isRemoved()) return;
        Helper h = m.helper;
        Pokemon pokemon = make(h.species(), h.level(), h.aspects(), foe(r.instance));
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
        m.startAt = m.settleAt + (long) r.members.indexOf(m) * STAGGER;
        m.tries = 0;
        m.fight = null;
        RaidDenPlus.LOGGER.debug("{} throws out {} Lv. {} at {}{}", h.name(), pokemon.getSpecies().getName(), h.level(),
                BlockPos.containing(target).toShortString(), m.mon == null ? " (Cobblemon didn't send it out)" : "");
    }

    /** A helper's Pokémon has reached 0 HP. Works out when it comes back. */
    private static void fell(Raid r, Member m, boolean max) {
        m.down = true;
        m.beamed = false;
        m.faints++;
        m.fellAt = tick;
        float back = Math.min(SvRaidTimer.REVIVE_MAX, SvRaidTimer.REVIVE * m.faints);
        if (max) {
            m.downAt = MaxStorm.passed(r.instance);
            // a helper's knockout grows the storm the same as a player's
            MaxStorm.fainted(r.instance);
        } else {
            m.downUntil = tick + Math.round(back * 20);
        }
        RaidDenPlus.LOGGER.debug("{}'s {} fainted (faint {}): back {}", m.helper.name(), m.mon.getPokemon().getSpecies().getName(), m.faints,
                max ? "after " + SvRaidTimer.MAX_REVIVE_TURNS + " turns (turn count " + m.downAt + ", nothing on screen)" : "in " + back + " s");
    }

    /** Ticks a fainted helper's recall and removal. Returns true when it is due back out. */
    private static boolean downTick(Raid r, Member m, boolean max) {
        PokemonEntity mon = m.mon;
        if (mon != null && !mon.isRemoved()) {
            if (!m.beamed && mon.deathTime >= BEAM_AT) {
                m.beamed = true;
                r.level.playSound(null, m.npc.getX(), m.npc.getY(), m.npc.getZ(), CobblemonSounds.POKE_BALL_RECALL, SoundSource.NEUTRAL, 0.6f, 1f);
                mon.setPhasingTargetId(m.npc.getId());
                mon.setBeamMode(BEAM);
            }
            if (tick < m.fellAt + FAINT_GONE) return false;
            mon.discard();
        }
        if (mon != null) LIVE.remove(mon.getUUID());
        if (m.fighting()) {
            if (tick < m.fellAt + FAINT_OVER) return false;
            m.fight.stop("its Pokémon has fainted");
        }
        return max ? MaxStorm.passed(r.instance) >= m.downAt + SvRaidTimer.MAX_REVIVE_TURNS : tick >= m.downUntil;
    }

    private static void back(Raid r, Member m, boolean max) {
        m.down = false;
        m.thrown = false;
        m.mon = null;
        m.monAt = null;
        m.fight = null;
        RaidDenPlus.LOGGER.debug("{}'s Pokémon is back ({}), sending it out", m.helper.name(),
                max ? "turn count " + MaxStorm.passed(r.instance) + ", fainted at " + m.downAt : "its time is up");
    }

    // ------------------------------------------------------------------ for the rest of the raid
    private static @Nullable Raid raidFor(@Nullable RaidInstance raid) {
        if (raid != null) for (Raid r : RAIDS.values()) if (r.instance == raid) return r;
        return null;
    }

    /** Whether there are helpers in this raid. */
    static boolean in(RaidInstance raid) {
        return raidFor(raid) != null;
    }

    /** Whether a helper is still on the way into the shared round, so it should wait for them (RaidTurns). */
    static boolean joining(RaidInstance raid) {
        Raid r = raidFor(raid);
        if (r == null || r.armedAt < 0) return false;
        for (Member m : r.members) {
            if (m.down || !m.here() || m.fight != null && (m.fight.over() || RaidTurns.shared(m.fight.battle))) continue;
            if (tick < (m.thrown ? m.settleAt : r.armedAt) + JOIN_MAX) return true;
        }
        return false;
    }

    /** Whether this is a helper's battle. */
    public static boolean helps(@Nullable PokemonBattle battle) {
        return SvRaidHelperBattle.of(battle) != null;
    }

    /** What a hit in this battle takes off the raid's shared HP, before the Tera shield. Only a helper's is changed. */
    public static float damage(RaidInstance raid, @Nullable PokemonBattle battle, float damage) {
        return SvRaidHelperBattle.shared(raid, battle, damage);
    }

    /** Whether this side's request must be kept (mixin.RaidHelperRequestMixin). */
    public static boolean keeps(BattleActor actor) {
        return SvRaidHelperBattle.keeps(actor);
    }

    /** Called for a move in any battle once it is read (mixin.RaidMoveUsedMixin). */
    public static void moveUsed(MoveInstruction move, PokemonBattle battle) {
        SvRaidHelperBattle.moveUsed(move, battle);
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

    /**
     * Called by SvRaidWin when the boss is gone at the end of the raid: removes the helpers' Pokémon straight away with no recall
     * beam, sound or ball. They aren't sent out again, and the helpers themselves stay until the raid is cleared.
     */
    public static int quietRecall(UUID host) {
        int gone = 0;
        for (Raid r : RAIDS.values()) {
            if (!r.host.equals(host)) continue;
            for (Member m : r.members) {
                if (m.fighting()) m.fight.stop("the raid is over");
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
            if (m.fighting()) m.fight.stop(why);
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
        RaidInstance on = SvRaidAccess.raid(raid);
        List<Helper> helpers = roll(player.serverLevel(), stars, n, on == null ? List.of() : foe(on));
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
}
