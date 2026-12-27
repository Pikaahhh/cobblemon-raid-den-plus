package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.CobblemonEntities;
import com.cobblemon.mod.common.CobblemonSounds;
import com.cobblemon.mod.common.api.moves.Move;
import com.cobblemon.mod.common.api.moves.MoveTemplate;
import com.cobblemon.mod.common.api.moves.animations.ActionEffectTimeline;
import com.cobblemon.mod.common.api.moves.animations.keyframes.ActionEffectKeyframe;
import com.cobblemon.mod.common.api.moves.animations.keyframes.AnimationActionEffectKeyframe;
import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.api.pokemon.feature.ChoiceSpeciesFeatureProvider;
import com.cobblemon.mod.common.api.pokemon.feature.SpeciesFeatureProvider;
import com.cobblemon.mod.common.api.pokemon.feature.SpeciesFeatures;
import com.cobblemon.mod.common.api.storage.party.PlayerPartyStore;
import com.cobblemon.mod.common.api.types.ElementalType;
import com.cobblemon.mod.common.api.types.ElementalTypes;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.net.messages.client.animation.PlayPosableAnimationPacket;
import com.cobblemon.mod.common.net.messages.client.pokemon.update.HealthUpdatePacket;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.Species;
import com.github.yajatkaul.mega_showdown.api.codec.Effect;
import com.github.yajatkaul.mega_showdown.datapack.MegaShowdownDatapackRegister;
import com.github.yajatkaul.mega_showdown.gimmick.MegaGimmick;
import com.google.gson.JsonArray;
import com.necro.raid.dens.common.raids.RaidInstance;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.arena.ArenaTransform;
import dev.raiddenplus.battle.mixin.PokemonHealthAccessor;
import dev.raiddenplus.battleheal.BattleHeal;
import dev.raiddenplus.compat.LevelCap;
import kotlin.Unit;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundHurtAnimationPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** One Mega fight: up to four players and their partner Pokémon against a Rogue Mega, in real time. */
final class MegaFight {
    static final String TAG = MegaFightTags.FIGHT;
    static final String FIT_PATH = MegaFightTags.FIT_PATH;
    static final int APPROACH_TICKS = 80;
    static final int SETTLE_TICKS = 10;
    static final int FAINT_TICKS = 30;
    static final int WIN_TICKS = 40;
    static final int SEND_TIMEOUT = 100;
    static final int PARTNER_MIN_CHARGE = 7;
    static final int BOSS_TELEGRAPH = 20;
    static final double AREA_RADIUS = 1.75;
    static final double LINGERS = 1.5;
    static final double LINE_MIN_LENGTH = 4;
    static final double BEAM_SPEED = 30;
    static final double LINE_FRONT = 0.8;
    static final double LINE_MIN_RADIUS = 0.5;
    static final double LINE_DEFAULT = 8;
    static final double LINE_BEYOND = 4;
    static final double BOSS_LINE_MIN = 16;
    static final double BOSS_LINE_MAX = 22;
    static final int LINE_BEAM_TICKS = 3;
    static final int LINE_STREAM_MIN = 3;
    static final int LINE_STREAM_MAX = 14;
    static final int LINE_LINGER = 8;
    static final Set<String> STREAMS = Set.of("flamethrower", "dragonbreath", "frostbreath", "mysticalfire", "watergun", "bubblebeam",
            "dragonpulse", "scald", "hydropump", "icebeam", "hyperbeam", "solarbeam", "psybeam", "chargebeam", "aurorabeam", "signalbeam",
            "flashcannon", "steelbeam", "meteorbeam", "oblivionwing", "originpulse", "steameruption", "fleurcannon", "lightofruin",
            "coreenforcer", "powergem", "overheat", "blastburn", "hydrocannon", "frenzyplant", "eternabeam", "prismaticlaser",
            "moongeistbeam", "spacialrend", "roaroftime", "dynamaxcannon", "sludgewave", "heatwave");
    static final double FALL_LEAST = 3;
    static final Set<String> BLASTS = Set.of("fireblast", "magnetbomb");
    static final Set<String> BLAST_HITS_TOO = Set.of("magnetbomb");
    static final double BOSS_SHOT_MIN = 16;
    static final double BOSS_SHOT_MAX = 24;
    static final int BOSS_VERSION = 2000;
    static final double BOSS_SHOT_HEIGHT = 1.0;
    static final int BOSS_SHOT_SWEEP = 6;
    static final int DODGE_COOLDOWN = 20;
    static final int DODGE_INVULNERABLE = 14;
    static final int MEGA_TICKS = 1200;
    static final int MEGA_DONE_TICKS = MegaFightTags.MEGA_REVEAL_TICKS;
    private static final int MEGA_SAFE_TICKS = 54;
    private static final int MEGA_SOUND_TICKS = 9;
    static final double WALL_RADIUS = 22.5;
    Vec3 wallCentre = Vec3.ZERO;
    double wallRadius = WALL_RADIUS;
    boolean inArena;
    static final double RAISE_SEEN = 64;
    static final int RECALL_SETTLE = 6;
    static final int SWITCH_COOLDOWN = 80;
    static final int RECALL_BACK = 30;
    static final int RECALL_COOLDOWN = 36;
    static final double ARRIVED = 0.3;
    static final int STUCK_TICKS = 10;
    static final int EARLY_PRESS = 10;
    static final double TELEPORT = 24;
    static final double RANGED_REACH = 16;
    static final double LEAVE_DISTANCE = 64;
    static final double SPAWN_AHEAD = 10;
    static final double TARGET_RANGE = 16;
    static final int TARGET_LOSE_TICKS = 20;
    static final double BOSS_TALL = 3.5;
    static final double METRE = 1.16;
    static final double BOSS_DRAWN = 1.5;
    static final double LARGER = 1.3;
    static final double BOSS_MOST = 7;
    static final double LARGER_LEAST = 1.05;
    static final float BOSS_SCALE_MIN = 0.4f;
    static final float BOSS_SCALE_MAX = 4f;
    static final double BOSS_TURNS_FREELY = 5;
    static final int BOSS_MOVES = 4;
    static final int BOSS_STATUS_MOVES = 1;
    static final int BOSS_WEIGHT_DAMAGING = 8;
    static final int BOSS_WEIGHT_STATUS = 1;
    static final Set<String> BOSS_NEVER = Set.of("futuresight", "doomdesire", "focuspunch", "counter", "mirrorcoat", "metalburst", "bide",
            "shelltrap", "comeuppance", "dreameater", "nightmare", "snore", "sleeptalk", "explosion", "selfdestruct", "mistyexplosion",
            "mindblown", "steelbeam", "chloroblast", "memento", "healingwish", "lunardance", "finalgambit", "destinybond", "perishsong",
            "lastresort", "belch", "spitup", "swallow", "stockpile", "fling", "naturalgift", "struggle", "transform", "mimic", "sketch",
            "metronome", "assist", "copycat", "mirrormove", "mefirst", "focusenergy", "teleport", "splash", "celebrate");
    static final double FOLLOW_DISTANCE = 3.5;
    static final double FOLLOW_ANGLE = 45;
    static final double FOLLOW_START = 1.0;
    static final double FOLLOW_WALK_WITHIN = 1.0;
    static final double FOLLOW_ARRIVE = 0.5;
    static final double RETURN_DISTANCE = 6;
    static final double HOLD_NEAR_BOSS = 4;
    static final float REST_TURN = 30f;
    static final double LOCK_SIDE_ANGLE = 80;
    static final double LOCK_SIDE_DISTANCE = 3;
    static final double CAMERA_BACK = 3;
    static final double CAMERA_SHOULDER = 0.3;
    static final double CAMERA_AIM_SHOULDER = 0.85;
    static final double SPOT_STEP = 20;
    static final double VIEW_MARGIN = 0.4;
    static final int SPOT_TRIES = 4;
    static final double WIDE_HALF = 1.5;
    static final double WIDE_TALL = 3;
    static final double ASIDE_FROM = 0.35;
    static final int ASIDE_TICKS = 16;
    static final int RETURN_AFTER = 50;
    static final double PARTNER_WALK = 0.07;
    static final double RUN_S = 0.16;
    static final double RUN_M = 0.19;
    static final double RUN_L = 0.23;
    static final double RUN_LL = 0.27;
    static final double RUN_S_HALF = 0.35;
    static final double RUN_M_HALF = 0.6;
    static final double RUN_L_HALF = 1.3;
    static final double PARTNER_ACCEL = 0.05;
    static final double PARTNER_MIN_ALIGN = 0.35;
    static final double TRAINER_STILL = 0.03;
    static final float PARTNER_TURN = 12f;
    static final double APPROACH_RATE = 1.3;
    static final double DASH_ACCEL = 0.12;
    static final float BOSS_TURN = 4.4f;
    static final float BOSS_TURN_MOVING = 8.2f;
    static final float BOSS_TURN_MIN = 2.5f;
    static final float BOSS_FACE_ARC = 35f;
    static final double BOSS_RUN = 0.38;
    static final double BOSS_ACCEL = 0.05;
    static final double BOSS_CHASE_FROM = 15;
    static final double BOSS_CHASE_STOP = 5;
    static final double BOSS_CHASE_NEAR = 0.8;
    static final int BOSS_IDLE = 12;
    static final int BOSS_TRAINER_GAP = 160;
    static final double BOSS_RECAST_SCALE = 0.5;
    static final double BOSS_TRAINER_CHANCE = 0.6;
    static final double BOSS_LUNGE_REACH = 8;
    static final double BOSS_LUNGE_REACH_HEATED = 12;
    static final double BOSS_LUNGE_SPEED = 1.0;
    static final double LUNGE_HIT = 0.4;
    static final double BACKSTEP_WITHIN = 3;
    static final double BACKSTEP_BLOCKS = 2.5;
    static final double BACKSTEP_CHANCE = 0.5;
    static final int BOSS_LUNGE_MAX_TICKS = 14;
    static final int BACKSTEP_TICKS = 5;
    static final double LUNGE_SPEED = 1.2;
    static final double LUNGE_SHORT = 0.2;
    static final int LUNGE_MAX_TICKS = 6;
    static final double ROLL_BLOCKS = 3.6;
    static final double ROLL_SEEN = 64;
    static final int ROLL_TICKS = 14;
    static final int ROLL_SHOWN_TICKS = ROLL_TICKS;
    static final float REACT_TURN = 75;
    static final Set<String> PROTECT_MOVES = Set.of("protect", "detect", "kingsshield", "spikyshield", "banefulbunker", "silktrap",
            "obstruct", "burningbulwark", "maxguard");
    static final int PROTECT_MIN = 20;
    static final int PROTECT_RGB = 0x7FC8FF;
    static final int BIG_MOVE_POWER = 60;
    private static final double PUSH_ROOM = 4;
    static final double PARTNER_KNOCKBACK = 2.0;
    static final double BOSS_STAGGER = 0.25;
    static final double TRAINER_KNOCKBACK = 0.6;
    static final double TRAINER_LIFT = 0.3;
    static final int KNOCKBACK_TICKS = 10;
    static final int HIT_STOP = 3;
    private static final int ENERGY = 1907;
    static final int HIT_STOP_SHOWN = 2;
    static final int HIT_STOP_SHOWN_BIG = 5;
    static final double FLINCH_SHARE = 0.05;
    static final int TRAINER_REGEN_DELAY = 200;
    static final double TRAINER_REGEN = 0.21;
    static final int BOSS_ATTACK_CLIP = 45;
    static final int BOSS_RANGED_CLIP = 46;
    static final int BOSS_FILLER_MIN = 20;
    static final int BOSS_FILLER_MAX = 50;
    static final int BOSS_FIRST = 60;
    static final int COMBO_GAP = 6;
    static final double HEAT_GAP = 0.7;
    static final double[] PHASES = {0.5};
    static final double[] COMBO_CHANCE = {0, 0.25};
    static final int BIG_MIN_CHARGE_FRAMES = 60;
    static final int BIG_CHARGE = 60;
    static final int BIG_FIRST = 600;
    static final int BIG_EVERY = 1200;
    static final int BIG_SPREAD_TICKS = 42;
    static final int BIG_LINGER_TICKS = 20;
    static final double BIG_DAMAGE = 2.5;
    static final double BIG_FIELD = 8;
    static final double BIG_FIELD_MIN = 4;
    static final double BIG_FIELD_MAX = 16;
    static final double STUN_DAMAGE = 1.5;
    private static final int SETTLES = 12;
    private static final int STAGGER_TICKS = 24;
    private static final int STAGGER_ORBS = 2;
    private static final int WEAR_SHUT = 900;
    private static final Pattern WEAR = Pattern.compile("Stantrigger_\\w+_(\\d\\d|stop)");
    static final int STUN_TICKS = 140;
    static final int STUN_GETUP = 20;
    static final int STUN_ORBS = 6;
    static final int BIG_AFTER_STUN = 200;
    static final double ORB_CHANCE = 0.4;
    static final double ORB_MEGA = 12.5;
    static final int ORB_MIN = 1;
    static final int ORB_MAX = 3;
    static final int STREAM_RGB = 0x9CF04A;
    static final int STREAM_TICKS = 8;
    static final int TRAINER_GLOW_EVERY = 3;
    private static final DustParticleOptions MEGA_GLOW = new DustParticleOptions(new Vector3f(0.78f, 0.95f, 0.35f), 0.6f);
    static final double DEFAULT_EFFECT = 20;
    static final double SICK_SECONDS = 5;
    static final int MAX_PLAYERS = 4;
    private static final double[] GROUP_HP = {1, 2, 2.9, 3.7};
    private static final double[] GROUP_PAUSE = {1, 0.85, 0.6, 0.4};
    static final int HERE_WAIT = 900;
    static final double AIM_WAIT = 1;
    static final double AIM_DAMAGE = 0.75;
    static final double AIM_NEAR = 0.5;
    static final double AIM_FRONT = 0.35;
    static final float AIM_FRONT_ARC = 90;
    static final int BOSS_STOP_EVERY = 20;
    static final double APART = 0.4;
    static final double APART_OUT = 1.5;
    static final double APART_STEP = 25;
    static final int APART_TRIES = 4;
    static final int LARGE_TRIES = 6;
    private static final ZaMoves.Attack DEFAULT_ATTACK = new ZaMoves.Attack(10, false,
            List.of(new ZaMoves.Bullet(0, 0.3, 0, 0, 0, 1.0, 0, false)), false, 0, 0);
    private static final Set<String> LOGGED = ConcurrentHashMap.newKeySet();

    private record Aim(@Nullable Combatant pokemon, @Nullable Fighter trainer) {
    }

    final ServerLevel level;
    final Combatant boss;
    final Component bossName, bossTitle;
    final boolean bossMega;
    private int bossTotal;
    final Map<UUID, Fighter> fighters = new LinkedHashMap<>();
    private final List<Shot> shots = new ArrayList<>();
    final ArenaSolids solids = new ArenaSolids(this);
    private List<BossActs.Entry> acts = List.of();
    private @Nullable BossAct act;
    private final List<BossAct> beside = new ArrayList<>();
    private final Map<BossActs.Entry, Long> actDue = new HashMap<>();
    private BossActs.@Nullable Entry actNow, actNext;
    private int actTurn;
    private final List<MoveAction> watched = new ArrayList<>();
    private List<ZaMoves.Move> bossMoves;
    private @Nullable BossBrain brain;
    private final String bossArena;
    private ZaBosses.Health health;
    private String bossKey = "";
    private boolean cells, changes;
    private long changedAt;
    private boolean megaPerformed, afterStun;
    final BossHelpers helpers = new BossHelpers(this);
    private long lightUntil;
    private long reflectUntil;
    private long callNext = CALL_FIRST;
    private long lostAt = -1;
    private static final int LOSE_TICKS = 70;
    private @Nullable String check;
    private double runKeep, runSpeed;
    private long runUntil;
    private @Nullable Vec3 runTo;
    private final Map<String, Long> bossCooldowns = new HashMap<>();
    final MegaOrbs orbs = new MegaOrbs();
    private final SpecialMoves special = new SpecialMoves(this);
    final RandomSource random = RandomSource.create();
    long tick;
    private long bossNextPick = BOSS_FIRST;
    private long bigNext = BIG_FIRST;
    private long lastTrainerAim;
    private @Nullable ZaMoves.Move bossPlan;
    private @Nullable Aim bossAim;
    private boolean chasing;
    private int phase;
    private float bossNormalScale = 1f;
    private boolean bigPending;
    private double bigDamage;
    private double checkNeeds = 1;
    private boolean wearing = true;
    private int wear = 9;
    private double worn;
    private long wearAgain, staggerUntil;
    private int stunStage;
    private long getUpEnd;
    private boolean heatPending;
    static final int STUN_DOWN = 1;
    static final int STUN_RISING = 2;
    private long bigFieldAt = Long.MIN_VALUE / 2;
    private Vec3 bigFieldPos = Vec3.ZERO;
    private double bigFieldRadius;
    private int bigFieldId;
    boolean over, done;
    private long goneAt = -1;
    @Nullable
    MegaEntrance entrance;
    private @Nullable RaidInstance regular;
    @Nullable
    MegaDuel duel;
    private int started = 1;
    private long bossStopAt;

    private record Landing(Vec3 spot, double half) {
    }

    private final List<Landing> landings = new ArrayList<>();

    private MegaFight(ServerLevel level, PokemonEntity boss, double maxHp, Component name, Component title, boolean mega,
            List<ZaMoves.Move> moves) {
        this.level = level;
        this.boss = new Combatant(boss, null, maxHp, maxHp);
        this.bossName = name;
        this.bossTitle = title;
        this.bossMega = mega;
        this.bossArena = dex(boss.getPokemon().getSpecies());
        part = ZaBosses.wholeFight(boss.getPokemon()) ? ZaBosses.CELLS_10 : "";
        asItIs(moves);
    }

    private String part;

    private BossFile file = BossFile.NOTHING;
    private int[] atDone = new int[0];

    void fightsBy(BossFile file) {
        this.file = file;
        atDone = new int[file.at().size()];
        asItIs(bossMoves);
    }

    private Map<String, MoveFile> moveFiles;
    private @Nullable BossAct acting;

    private MoveFile moveFile(String name) {
        if (moveFiles == null) moveFiles = MoveFile.all(level.getServer());
        return moveFiles.getOrDefault(name, MoveFile.NOTHING);
    }

    private double bossHurts(ZaMoves.Move move) {
        return moveFile(move.id() + (ZaBosses.stage(move.num()) == null ? "" : BossFile.BIG)).damage();
    }

    private boolean ticks(BossAct each) {
        BossAct was = acting;
        double hurts = boss.hurts;
        acting = each;
        boss.hurts = each.file.damage();
        try {
            return each.tick();
        } finally {
            acting = was;
            boss.hurts = hurts;
        }
    }

    private void asItIs(List<ZaMoves.Move> moves) {
        Pokemon pokemon = boss.pokemon;
        bossMoves = moves;
        acts = BossActs.of(pokemon, bossMega);
        if (!file.moves().isEmpty()) bossMoves = file.moves();
        if (!file.specials().isEmpty()) acts = file.specials();
        bossMoves = bossMoves.stream().map(m -> moveFile(m.id()).of(m)).toList();
        acts = acts.stream().map(e -> moveFile(e.move() + BossFile.BIG).of(e)).toList();
        if (actTurn() instanceof BossActs.Entry own) bigNext = Math.max(tick, own.first());
        bossKey = part.isEmpty() ? ZaBosses.key(pokemon) : part;
        cells = bossKey.startsWith(ZaBosses.ZYGARDE);
        JsonArray trees = ZaBosses.trees(bossKey);
        BossBrain mind = trees == null ? null : new BossBrain(trees, new BrainBody());
        brain = mind == null || !mind.fits() || !file.moves().isEmpty() || !file.specials().isEmpty() ? null : mind;
        health = ZaBosses.health(bossKey, bossArena);
        int total = 0;
        try {
            for (int v : pokemon.getForm().getBaseStats().values()) {
                total += v;
            }
        } catch (RuntimeException e) {
            total = 500;
        }
        bossTotal = total > 0 ? total : 500;
        double height = boss.entity.getBbHeight();
        double tall = BOSS_TURNS_FREELY;
        double[] size = ZaBosses.size(ZaBosses.sizeKey(pokemon));
        if (size != null && size.length == 2) height = Math.min(height, Math.max(BOSS_TALL, size[1]) * METRE);
        boss.turnRate = Mth.clamp((float) (BOSS_TURN * Math.min(1, tall / Math.max(0.1, height))), BOSS_TURN_MIN, BOSS_TURN);
    }

    record Body(PokemonEntity entity, float normalScale, float scale, @Nullable String aspect) {
    }

    static Body body(ServerLevel world, Pokemon pokemon, @Nullable String aspect) {
        float normalScale = pokemon.getScaleModifier();
        float scale = bossScale(pokemon);
        pokemon.setScaleModifier(normalScale * scale);
        PokemonEntity entity = new PokemonEntity(world, pokemon, CobblemonEntities.POKEMON);
        entity.refreshDimensions();
        entity.setNoAi(true);
        entity.setInvulnerable(true);
        entity.setPersistenceRequired();
        entity.getEntityData().set(PokemonEntity.getUNBATTLEABLE(), true);
        entity.getEntityData().set(PokemonEntity.getCOUNTS_TOWARDS_SPAWN_CAP(), false);
        entity.addTag(TAG);
        if (entity.getBbWidth() > 1) entity.addTag(FIT_PATH);
        MegaFights.LIVE.add(entity.getUUID());
        return new Body(entity, normalScale, scale, aspect);
    }

    static @Nullable MegaFight start(ServerPlayer caller, Species species, int level, List<ServerPlayer> players, List<String> said) {
        return start(caller, species, "", level, players, said);
    }

    static @Nullable MegaFight start(ServerPlayer caller, Species species, String form, int level, List<ServerPlayer> players,
            List<String> said) {
        ServerLevel world = caller.serverLevel();
        boolean zygarde = species.getResourceIdentifier().getPath().equals(ZaBosses.ZYGARDE);
        String aspect = zygarde && !form.equals("mega") ? null : form.length() == 1 ? "mega_evolution=mega_" + form : megaAspect(species);
        String props = species.getResourceIdentifier().getPath() + " level=" + level + " uncatchable=yes"
                + (aspect == null ? "" : megaFrom(species, aspect) + " " + aspect) + (!zygarde || aspect != null ? ""
                        : " percent_cells=" + (form.isEmpty() ? "10" : form.length() == 3 || form.equals("mega") ? "complete" : form));
        Pokemon pokemon;
        try {
            pokemon = PokemonProperties.Companion.parse(props).create();
        } catch (RuntimeException e) {
            said.add("couldn't make " + props + ": " + e.getMessage());
            return null;
        }
        if (aspect == null && (!zygarde || form.equals("mega"))) {
            said.add(species.getName() + " has no Mega form in Mega Showdown, so the boss is its normal form");
        }
        Body body = body(world, pokemon, aspect);
        PokemonEntity entity = body.entity;
        Vec3 forward = Vec3.directionFromRotation(0, caller.getYRot());
        Vec3 at = ground(world, caller.position().add(forward.scale(SPAWN_AHEAD + entity.getBbWidth() / 2)), caller.getY());
        face(entity, at, caller);
        if (!world.addFreshEntity(entity)) {
            MegaFights.LIVE.remove(entity.getUUID());
            said.add("the boss couldn't be put in the world");
            return null;
        }
        Vec3 middle = new Vec3((caller.getX() + at.x) / 2, caller.getY(), (caller.getZ() + at.z) / 2);
        MegaFight fight = start(body, players, said, middle, 0, null, 1);
        if (!form.isEmpty() && !form.equals("mega")) fight.changes = false;
        return fight;
    }

    private static void face(PokemonEntity entity, Vec3 at, ServerPlayer caller) {
        float yaw = (float) (Mth.atan2(caller.getZ() - at.z, caller.getX() - at.x) * Mth.RAD_TO_DEG) - 90f;
        entity.moveTo(at.x, at.y, at.z, yaw, 0f);
        entity.setYBodyRot(yaw);
        entity.setYHeadRot(yaw);
    }

    static MegaFight raid(Body body, List<ServerPlayer> players, List<String> said, Vec3 middle, @Nullable RaidInstance regular,
            double health, double radius) {
        face(body.entity, MegaArena.spot(middle, MegaArena.BOSS, 0), players.getFirst());
        return start(body, players, said, middle, radius, regular, health);
    }

    private static String dex(Species species) {
        int number = species.getNationalPokedexNumber();
        return String.format(Locale.ROOT, "%04d", number == 978 ? 952 : number);
    }

    private static MegaFight start(Body body, List<ServerPlayer> players, List<String> said, Vec3 middle, double radius,
            @Nullable RaidInstance regular, double hpTimes) {
        boolean arena = radius > 0;
        PokemonEntity entity = body.entity;
        Pokemon pokemon = entity.getPokemon();
        Species species = pokemon.getSpecies();
        String aspect = body.aspect;
        int level = pokemon.getLevel();
        if (devNoTrainerDamage) {
            said.add("trainer damage is OFF (dev god toggle; /raiddenplus megafight god turns it back on)");
        }
        String first = ZaBosses.wholeFight(pokemon) ? ZaBosses.CELLS_10 : ZaBosses.key(pokemon);
        ZaBosses.Health health = ZaBosses.health(first, dex(species));
        double max = mostHp(pokemon, first, health, players.size()) * hpTimes;
        Component name = aspect != null ? MegaEntrance.name(species, aspect) : species.getTranslatedName();
        Component title = aspect != null ? Component.translatable("raid_den_plus.megafight.boss_title", name, level)
                : Component.translatable("raid_den_plus.megafight.boss_title_plain", species.getTranslatedName(), level);
        MegaFight fight = new MegaFight((ServerLevel) entity.level(), entity, max, name, title, aspect != null, bossMoves(pokemon, first));
        fight.boss.gain = health.stats();
        fight.changes = fight.bossKey.equals(ZaBosses.CELLS_10);
        fight.bossNormalScale = body.normalScale;
        fight.inArena = arena;
        fight.regular = regular;
        fight.wallCentre = middle;
        fight.wallRadius = arena ? radius : WALL_RADIUS;
        said.add("boss " + pokemon.getSpecies().getName() + " " + pokemon.getAspects() + " Lv. " + level + ", " + (int) max + " HP, x"
                + String.format(Locale.ROOT, "%.2f", body.scale) + " (" + String.format(Locale.ROOT, "%.1f", entity.getBbHeight())
                + " blocks tall, turns " + fight.boss.turnRate + " deg/tick), base total " + fight.bossTotal + ", moves "
                + fight.bossMoves.stream().map(ZaMoves.Move::id).toList() + ", big attack "
                + (fight.strongest() == null ? "none" : fight.strongest().id()));
        fight.started = Math.max(1, players.size());
        fight.hpTimes = hpTimes;
        for (ServerPlayer p : players) {
            fight.join(p);
        }
        if (arena) {
            try {
                fight.entrance = MegaEntrance.open(fight, species, aspect, body.scale, players);
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.warn("The Mega entrance couldn't be opened; the fight begins without it", e);
            }
        }
        if (fight.entrance == null) {
            for (ServerPlayer p : players) {
                MegaFightSounds.tell(p, MegaFightSounds.FIGHT_START, 1f, 1f);
            }
            fight.begin();
        }
        return fight;
    }

    private double hpTimes = 1;

    private static double mostHp(Pokemon pokemon, String key, ZaBosses.Health health, int players) {
        return Math.max(1, pokemon.getMaxHealth() * ZaBosses.partHp(pokemon, key) * health.times(pokemon.getLevel()) * groupHp(players));
    }

    static double groupHp(int players) {
        return GROUP_HP[Mth.clamp(players, 1, MAX_PLAYERS) - 1];
    }

    private void begin() {
        if (regular != null) {
            duel = new MegaDuel(this, regular);
            duel.start(players());
            return;
        }
        for (Fighter f : List.copyOf(fighters.values())) {
            ServerPlayer p = player(f);
            if (p == null) continue;
            Pokemon lead = firstHealthy(f, Cobblemon.INSTANCE.getStorage().getParty(p));
            if (lead != null) {
                sendOut(f, p, lead, false, firstSpot(p, lead));
            } else {
                f.out = true;
            }
            send(p, f);
        }
        logLine(Component.translatable("raid_den_plus.megafight.start", bossName), true, null);
    }

    private void tickEntrance() {
        for (Fighter f : List.copyOf(fighters.values())) {
            ServerPlayer p = online(f);
            if (p == null || p.level() != level || p.isDeadOrDying() || p.distanceToSqr(boss.entity) > LEAVE_DISTANCE * LEAVE_DISTANCE)
                leave(f, p);
        }
        if (fighters.isEmpty() || boss.entity.isRemoved()) {
            end(Component.translatable("raid_den_plus.megafight.stopped"), false);
            return;
        }
        holdControl(boss);
        boolean done;
        boolean failed = false;
        try {
            done = entrance.tick(players());
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("The Mega entrance failed; the fight begins now", e);
            done = failed = true;
        }
        if (!done) return;
        MegaEntrance over = entrance;
        entrance = null;
        over.close(players(), failed);
        begin();
    }

    void roar() {
        anim(boss.entity, List.of("cry"));
        bodyAnim(boss, MegaFightAnims.ROAR);
    }

    private static float bossScale(Pokemon pokemon) {
        double drawn = 0;
        double own = 0;
        double[] size = ZaBosses.size(ZaBosses.sizeKey(pokemon));
        if (size != null) {
            drawn = size[0];
            own = size[1];
        } else {
            try {
                drawn = pokemon.getForm().getHitbox().height() * pokemon.getForm().getBaseScale() * BOSS_DRAWN;
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.debug("Mega fight: {} has no size to read", pokemon.getSpecies().getName());
            }
        }
        drawn *= pokemon.getScaleModifier();
        if (drawn <= 0.05) return 1;
        boolean zygarde = size != null && size.length > 2;
        double tall = (zygarde ? own : Math.max(BOSS_TALL, own)) * METRE;
        if (!zygarde) {
            tall = Math.max(tall, Math.max(Math.min(drawn * LARGER, BOSS_MOST), drawn * LARGER_LEAST));
        }
        return (float) Mth.clamp(tall / drawn, BOSS_SCALE_MIN, BOSS_SCALE_MAX);
    }

    private static List<ZaMoves.Move> bossMoves(Pokemon pokemon, String key) {
        List<ZaMoves.Move> own = ZaMoves.bossMoves(key);
        if (own.isEmpty()) own = ZaMoves.picked(key);
        if (!own.isEmpty()) return own;
        Set<Integer> types = new HashSet<>();
        for (ElementalType t : pokemon.getTypes()) {
            types.add(ZaDamage.index(t.getName()));
        }
        List<ZaMoves.Move> damaging = new ArrayList<>();
        List<ZaMoves.Move> status = new ArrayList<>();
        Consumer<Iterable<MoveTemplate>> take = moves -> {
            for (MoveTemplate m : moves) {
                ZaMoves.Move z = ZaMoves.forBoss(m.getName());
                if (z == null || BOSS_NEVER.contains(z.id()) || damaging.contains(z) || status.contains(z)) continue;
                (z.status() ? status : damaging).add(z);
            }
        };
        var learnset = pokemon.getForm().getMoves();
        take.accept(learnset.getLevelUpMovesUpTo(pokemon.getLevel()));
        if (damaging.size() < BOSS_MOVES) {
            take.accept(learnset.getTmMoves());
            take.accept(learnset.getEggMoves());
        }
        if (damaging.isEmpty()) {
            for (String id : ZaMoves.all().keySet()) {
                ZaMoves.Move z = ZaMoves.forBoss(id);
                if (damaging.size() >= BOSS_MOVES) break;
                if (!z.status() && types.contains(z.type()) && !BOSS_NEVER.contains(z.id())) damaging.add(z);
            }
        }
        damaging.sort(Comparator.comparingDouble((ZaMoves.Move z) -> -z.power() * (types.contains(z.type()) ? 1.5 : 1)));
        List<ZaMoves.Move> out = new ArrayList<>(damaging.subList(0, Math.min(BOSS_MOVES, damaging.size())));
        for (int i = 0; i < Math.min(BOSS_STATUS_MOVES, status.size()) && out.size() < BOSS_MOVES; i++) {
            out.add(status.get(i));
        }
        return out;
    }

    static @Nullable String megaAspect(Species species) {
        Registry<MegaGimmick> megas = MegaShowdownDatapackRegister.MEGA_REGISTRY;
        if (megas == null) return null;
        String best = null;
        for (MegaGimmick g : megas) {
            if (!g.pokemons().contains(species.getName())) continue;
            for (String a : g.aspect_conditions().aspectApply().aspects()) {
                if (a.equals("mega_evolution=mega")) return a;
                if (best == null || best.endsWith("_z") && !a.endsWith("_z")) best = a;
            }
        }
        return best;
    }

    static String megaFrom(Species species, String aspect) {
        Registry<MegaGimmick> megas = MegaShowdownDatapackRegister.MEGA_REGISTRY;
        if (megas == null) return "";
        for (MegaGimmick g : megas) {
            if (!g.pokemons().contains(species.getName()) || !g.aspect_conditions().aspectApply().aspects().contains(aspect)) continue;
            List<List<String>> needs = g.aspect_conditions().aspectApply().aspect().required_aspects();
            if (needs.isEmpty()) return "";
            StringBuilder out = new StringBuilder();
            for (String need : needs.getFirst()) {
                for (SpeciesFeatureProvider<?> p : SpeciesFeatures.INSTANCE.getFeaturesFor(species)) {
                    if (!(p instanceof ChoiceSpeciesFeatureProvider choice)) continue;
                    for (String c : choice.getChoices()) {
                        if (choice.getAspectFormat().replace("{{choice}}", c).equals(need))
                            out.append(' ').append(choice.getKeys().getFirst()).append('=').append(c);
                    }
                }
            }
            return out.toString();
        }
        return "";
    }

    static Vec3 ground(Level level, Vec3 at, double fromY) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int x = Mth.floor(at.x);
        int z = Mth.floor(at.z);
        int top = Mth.floor(fromY) + 6;
        for (int y = top; y > top - 16; y--) {
            p.set(x, y - 1, z);
            if (level.getBlockState(p).getCollisionShape(level, p).isEmpty()) continue;
            p.set(x, y, z);
            if (!level.getBlockState(p).getCollisionShape(level, p).isEmpty()) continue;
            p.set(x, y + 1, z);
            if (!level.getBlockState(p).getCollisionShape(level, p).isEmpty()) continue;
            return new Vec3(at.x, y, at.z);
        }
        return new Vec3(at.x, fromY, at.z);
    }

    private void join(ServerPlayer p) {
        Fighter f = new Fighter(p.getUUID(), p.getDisplayName());
        fighters.put(p.getUUID(), f);
        MegaFights.BY_PLAYER.put(p.getUUID(), this);
        BattleHeal.snapshotOnly(p);
        PlayerPartyStore party = Cobblemon.INSTANCE.getStorage().getParty(p);
        for (Pokemon each : party) {
            if (each != null && each.getEntity() != null) each.recall();
        }
    }

    private Vec3 firstSpot(ServerPlayer p, Pokemon lead) {
        double half = halfWidth(lead);
        Vec3 ahead = Vec3.directionFromRotation(0, inArena ? MegaArena.YAW : p.getYRot());
        Vec3 right = new Vec3(-ahead.z, 0, ahead.x);
        Vec3 wide = landsWide(p, lead, Vec3.directionFromRotation(0, inArena ? MegaArena.YAW : p.getYRot()));
        Vec3 spot = wide != null ? wide
                : inArena ? p.position().add(ahead.scale(MegaArena.TRAINER - MegaArena.PARTNER)) : restSpot(p, ahead, half);
        if (!landings.isEmpty()) {
            Vec3 out = right.scale(spot.subtract(landings.getFirst().spot).dot(right) < 0 ? -0.25 : 0.25);
            for (int i = 0; i < 80 && !roomAt(spot, half); i++) {
                spot = spot.add(out);
            }
        }
        landings.add(new Landing(spot, half));
        return spot;
    }

    private @Nullable Vec3 landsWide(ServerPlayer p, Pokemon pokemon, Vec3 heading) {
        double half = halfWidth(pokemon);
        double tall = pokemon.getForm().getHitbox().height() * pokemon.getForm().getBaseScale();
        if (half < WIDE_HALF && tall < WIDE_TALL) return null;
        PartnerPlace.Size size = PartnerPlace.size(pokemon, half, tall);
        float yaw = (float) (Mth.atan2(heading.z, heading.x) * Mth.RAD_TO_DEG) - 90f;
        double out = Math.max(LOCK_SIDE_DISTANCE, PartnerPlace.beside(size) - half - p.getBbWidth() / 2);
        Vec3 right = spotAt(p, yaw, LOCK_SIDE_ANGLE, out, half);
        Vec3 left = spotAt(p, yaw, -LOCK_SIDE_ANGLE, out, half);
        return inWall(right, half) || !inWall(left, half) ? right : left;
    }

    private boolean roomAt(Vec3 spot, double half) {
        for (Landing l : landings) {
            if (!apart(l.spot, l.half, spot, half)) return false;
        }
        return true;
    }

    private static double halfWidth(Pokemon pokemon) {
        return pokemon.getForm().getHitbox().width() * pokemon.getForm().getBaseScale() / 2;
    }

    private static boolean apart(Vec3 a, double halfA, Vec3 b, double halfB) {
        return Math.hypot(a.x - b.x, a.z - b.z) >= halfA + halfB + APART;
    }

    private static @Nullable Pokemon firstHealthy(Fighter f, PlayerPartyStore party) {
        for (int i = 0; i < 6; i++) {
            Pokemon p = party.get(i);
            if (canFight(f, p)) return p;
        }
        return null;
    }

    private static boolean canFight(Fighter f, @Nullable Pokemon p) {
        return p != null && p.getCurrentHealth() > 0 && !f.fainted.contains(p.getUuid()) && !LevelCap.above(p);
    }

    private void sendOut(Fighter f, ServerPlayer p, Pokemon pokemon, boolean back) {
        sendOut(f, p, pokemon, back, null);
    }

    private void sendOut(Fighter f, ServerPlayer p, Pokemon pokemon, boolean back, @Nullable Vec3 spot) {
        f.sending = true;
        f.sendingId = pokemon.getUuid();
        f.sendingBack = back;
        f.queued = -1;
        f.readyAt = tick + SEND_TIMEOUT;
        f.recallReady = tick + RECALL_COOLDOWN;
        double half = halfWidth(pokemon);
        Vec3 heading = Vec3.directionFromRotation(0, p.getYRot());
        if (spot == null) spot = landsWide(p, pokemon, heading);
        Vec3 at = ground(level, spot != null ? spot : restSpot(p, heading, half), p.getY());
        long asked = tick;
        MegaFightSounds.play(level, at, MegaFightSounds.SEND_OUT, SoundSource.PLAYERS, 1f, 1f);
        try {
            pokemon.sendOutWithAnimation(p, level, at, null, true, null, entity -> {
                entity.setInvulnerable(true);
                entity.getEntityData().set(PokemonEntity.getUNBATTLEABLE(), true);
                entity.getEntityData().set(PokemonEntity.getCOUNTS_TOWARDS_SPAWN_CAP(), false);
                entity.addTag(TAG);
                if (entity.getBbWidth() > 1) entity.addTag(FIT_PATH);
                MegaFights.LIVE.add(entity.getUUID());
                if (over || !fighters.containsKey(f.id) || f.out) {
                    entity.getPokemon().recall();
                    return Unit.INSTANCE;
                }
                entity.getNavigation().stop();
                entity.setNoAi(true);
                if (f.wish != null && !back && f.fainted.contains(f.wish)) {
                    pokemon.setCurrentHealth(pokemon.getMaxHealth());
                    pokemon.setStatus(null);
                }
                f.wish = null;
                f.partner = new Combatant(entity, f, pokemon.getCurrentHealth(), pokemon.getMaxHealth());
                f.partner.doll = f.shed;
                f.shed = 0;
                f.partner.turnRate = PARTNER_TURN;
                f.following = false;
                f.holding = false;
                f.sending = false;
                f.readyAt = Math.max(tick, asked) + (back ? RECALL_SETTLE : SETTLE_TICKS);
                f.recallReady = Math.max(f.recallReady, tick + RECALL_COOLDOWN);
                if (!back) {
                    clearCooldowns(f);
                } else if (pokemon.getUuid().equals(f.megaEvolved) && !isMega(pokemon)) {
                    f.megaEvolved = null;
                    f.megaDoneAt = -1;
                    f.mega = 0;
                }
                return Unit.INSTANCE;
            });
        } catch (RuntimeException e) {
            f.sending = false;
            RaidDenPlus.LOGGER.warn("Mega fight: {} couldn't send out {}", p.getName().getString(), pokemon.getSpecies().getName(), e);
        }
    }

    static Vec3 restSpot(ServerPlayer p, Vec3 heading, double half) {
        Vec3 fwd = new Vec3(heading.x, 0, heading.z);
        fwd = fwd.lengthSqr() < 1.0E-6 ? Vec3.directionFromRotation(0, p.getYRot()) : fwd.normalize();
        Vec3 right = new Vec3(-fwd.z, 0, fwd.x);
        double angle = Math.toRadians(FOLLOW_ANGLE);
        Vec3 dir = fwd.scale(Math.cos(angle)).add(right.scale(Math.sin(angle)));
        return p.position().add(dir.scale(FOLLOW_DISTANCE + half + p.getBbWidth() / 2));
    }

    private static void clearCooldowns(Fighter f) {
        Arrays.fill(f.cooldownUntil, 0);
        Arrays.fill(f.cooldownSeconds, 0);
    }

    void tick() {
        if (entrance != null && !over) {
            tickEntrance();
            return;
        }
        if (duel != null && !over) {
            duel.tick();
            return;
        }
        if (paused && !over) {
            Fighter f = fighters.isEmpty() ? null : fighters.values().iterator().next();
            ServerPlayer p = f == null ? null : online(f);
            if (p != null && p.level() == level && !p.isDeadOrDying() && !boss.entity.isRemoved()) {
                holdStill(boss);
                if (f.active() != null) holdStill(f.active());
                return;
            }
            paused = false;
        }
        tick++;
        if (over) {
            if (tick >= goneAt) cleanup();
            return;
        }
        if (boss.entity.isRemoved()) {
            end(Component.translatable("raid_den_plus.megafight.stopped"), false);
            return;
        }
        holdControl(boss);
        orbs.tick(level, tick);
        special.tick();
        for (Fighter f : List.copyOf(fighters.values())) {
            ServerPlayer p = online(f);
            double far = LEAVE_DISTANCE * (untouchable() ? 2 : 1);
            if (p == null || p.level() != level || p.isDeadOrDying()
                    || Math.min(p.distanceToSqr(boss.entity), p.distanceToSqr(wallCentre)) > far * far) {
                leave(f, p);
                continue;
            }
            f.track(p.position());
            if (tick >= HERE_WAIT) f.here = true;
            collectOrbs(f, p);
            tickTrainer(f, p);
            tickFighter(f, p);
            if (over) return;
        }
        if (fighters.isEmpty()) {
            end(Component.translatable("raid_den_plus.megafight.stopped"), false);
            return;
        }
        double dot = boss.timers(tick);
        if (dot > 0 && !untouchable()) deal(boss, dot, null);
        if (over) return;
        tickBoss();
        if (over) return;
        helpers.tick();
        if (over) return;
        tickShots();
        if (over) return;
        tickMisses();
        boss.pose(tick);
        for (Fighter f : fighters.values()) {
            if (f.partner != null && !f.partner.entity.isRemoved()) f.partner.pose(tick);
        }
        Revive.tick(this);
        boolean everyoneOut = true;
        for (Fighter f : fighters.values()) {
            if (!f.out) everyoneOut = false;
        }
        if (!everyoneOut) {
            lostAt = -1;
        } else if (lostAt < 0) {
            lostAt = tick;
        }
        if (everyoneOut && tick - lostAt >= LOSE_TICKS) {
            for (ServerPlayer p : players()) {
                MegaFightSounds.tell(p, MegaFightSounds.FIGHT_LOSE, 1f, 1f);
            }
            boolean allFell = true;
            for (Fighter f : fighters.values()) {
                if (!f.fallen) allFell = false;
            }
            end(Component.translatable(allFell ? "raid_den_plus.megafight.lost_fell" : "raid_den_plus.megafight.lost", bossName), false);
            return;
        }
        if (tick % MegaFightNet.STATE_TICKS == 0) {
            for (Fighter f : fighters.values()) {
                ServerPlayer p = player(f);
                if (p != null) send(p, f);
            }
        }
    }

    private void holdControl(Combatant c) {
        PokemonEntity e = c.entity;
        if (!e.isNoAi()) {
            e.setNoAi(true);
            e.getNavigation().stop();
            e.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
            e.getBrain().eraseMemory(MemoryModuleType.LOOK_TARGET);
            e.setZza(0);
            e.setXxa(0);
            RaidDenPlus.LOGGER.debug("Mega fight: {}'s AI was turned back on (a form change); the fight has it again",
                    c.pokemon.getSpecies().getName());
        }
        if (e.getBbWidth() > 1 && !e.getTags().contains(FIT_PATH)) e.addTag(FIT_PATH);
    }

    private void tickTrainer(Fighter f, ServerPlayer p) {
        if (f.chilledUntil > 0 && (f.out || tick >= f.chilledUntil)) thaw(f, p);
        if (f.out) {
            f.ails.clear(p);
            return;
        }
        double ail = f.ails.tick(p, tick);
        if (ail > 0 && !devNoTrainerDamage && tick >= f.raisedUntil) {
            f.trainerHp = Math.max(0, f.trainerHp - ail);
            if (f.trainerHp <= 0) {
                fall(f, p);
                return;
            }
        }
        if (near(p, boss.entity)) f.nearAt = tick;
        if (!f.ails.noHealing(tick) && tick - f.lastHurt > TRAINER_REGEN_DELAY && f.trainerHp < f.most)
            f.trainerHp = Math.min(f.most, f.trainerHp + TRAINER_REGEN);
        if (f.mega > 0 && f.megaEvolved == null && tick % TRAINER_GLOW_EVERY == 0) {
            particle(MEGA_GLOW, p.getX(), p.getY() + p.getBbHeight() * 0.5, p.getZ(), f.mega >= 100 ? 2 : 1, 0.3, p.getBbHeight() * 0.3,
                    0.3, null);
        }
    }

    private void tickFighter(Fighter f, ServerPlayer p) {
        if (f.sending && tick > f.readyAt) f.sending = false;
        if (f.queued >= 0 && (f.fainting != null || f.partner == null && !f.sending || f.ails.noOrders(tick))) f.queued = -1;
        if (f.megaDoneAt >= 0 && tick == f.megaSoundAt && f.active() != null) {
            MegaFightSounds.play(level, f.active().centre(), MegaFightSounds.MEGA_START, SoundSource.PLAYERS, 1f, 1f);
        }
        if (f.megaDoneAt >= 0 && tick >= f.megaDoneAt) {
            f.megaDoneAt = -1;
            Combatant done = f.active();
            if (done != null) {
                MegaFightSounds.play(level, done.centre(), MegaFightSounds.MEGA_DONE, SoundSource.PLAYERS, 1f, 1f);
                done.entity.cry();
            }
        }
        if (f.fainting != null) {
            if (tick >= f.faintGoneAt) faintGone(f, p);
            return;
        }
        Combatant c = f.partner;
        if (c == null) return;
        if (c.entity.isRemoved()) {
            revertMega(f, c.pokemon);
            f.partner = null;
            return;
        }
        holdControl(c);
        double dot = c.timers(tick);
        if (special.safe(c)) dot = 0;
        if (dot > 0) {
            deal(c, dot, null);
            if (f.fainting != null) return;
        }
        if (f.megaEvolved != null) {
            f.mega -= 100.0 / MEGA_TICKS;
            if (f.mega <= 0) {
                f.mega = 0;
                revertMega(f, c.pokemon);
                log(c, Component.translatable("raid_den_plus.megafight.log.mega_end", c.pokemon.getDisplayName(false)), null);
                MegaFightSounds.play(level, c.centre(), MegaFightSounds.MEGA_REVERT, SoundSource.PLAYERS, 1f, 1f);
            }
        }
        if (tick % 10 == 0) f.canMega = megaReady(f, c);
        if (c.frozen(tick)) return;
        if (c.stopped()) {
            if (c.action != null && c.action.phase != MoveAction.Phase.ATTACK) cancel(c, true);
            if (f.queued >= 0) deny(f, MegaFightNet.DENIED_STOPPED);
            c.stand(null, 1, tick);
            if (c.action == null) return;
        }
        if (c.action != null) {
            tickAction(c);
            return;
        }
        if (f.megaDoneAt >= 0) {
            c.stand(null, 1, tick);
            return;
        }
        if (f.queued >= 0 && !waits(f, f.queued)) {
            int slot = f.queued;
            int why = refused(f, slot);
            if (why >= 0) {
                deny(f, why);
            } else {
                go(f, c, slot);
                return;
            }
        }
        follow(f, p, c);
    }

    private void follow(Fighter f, ServerPlayer p, Combatant c) {
        Vec3 at = c.entity.position();
        Vec3 trainer = p.position();
        double toTrainer = Math.hypot(trainer.x - at.x, trainer.z - at.z);
        if (Float.isNaN(f.restYaw) || f.lockOn || Math.abs(Mth.wrapDegrees(p.getYRot() - f.restYaw)) > REST_TURN) f.restYaw = p.getYRot();
        Vec3 spot = viewSpot(f, p, c);
        if (toTrainer > TELEPORT || Math.abs(at.y - trainer.y) > 12) {
            c.teleport(ground(level, spot, trainer.y));
            f.holding = false;
            f.following = false;
            return;
        }
        Vec3 face = boss.alive() ? boss.centre() : null;
        if (f.holding) {
            Vec3 look = Vec3.directionFromRotation(0, p.getYRot());
            boolean behind = (at.x - trainer.x) * look.x + (at.z - trainer.z) * look.z < 0;
            boolean nearBoss = boss.alive() && Math.hypot(at.x - boss.entity.getX(), at.z - boss.entity.getZ()) - boss.halfWidth()
                    - c.halfWidth() <= HOLD_NEAR_BOSS;
            boolean seen = seen(cameraAt(f, p), at, c.halfWidth());
            if (nearBoss && !behind && seen && !blocks(c, at) && toTrainer <= RETURN_DISTANCE + c.halfWidth()
                    && f.movingTicks < RETURN_AFTER) {
                c.stand(face, PARTNER_ACCEL, tick);
                return;
            }
            f.holding = false;
            f.following = true;
        }
        Vec3 to = new Vec3(spot.x - at.x, 0, spot.z - at.z);
        double dist = to.length();
        if (!f.following) {
            if (dist <= FOLLOW_START) {
                c.stand(face, PARTNER_ACCEL, tick);
                return;
            }
            f.following = true;
        }
        if (dist < FOLLOW_ARRIVE) {
            f.following = false;
            c.stand(face, PARTNER_ACCEL, tick);
            return;
        }
        double speed = dist >= FOLLOW_WALK_WITHIN ? partnerRun(c) : PARTNER_WALK;
        Vec3 want = to.scale(Math.min(speed, dist) / dist);
        want = avoid(at, want, c.halfWidth(), inTheWay(f), 2.5);
        if (want.lengthSqr() > 1.0E-6) {
            want = want.add(aside(at, want.normalize(), c.halfWidth(), trainer, 0.3, 2).scale(want.length()));
        }
        if (c.blocked(spot, tick)) {
            Vec3 step = c.pathStep(spot, tick);
            if (step != null) {
                want = step.scale(Math.max(want.length(), PARTNER_WALK));
            } else if (dist > RETURN_DISTANCE) {
                c.teleport(ground(level, spot, trainer.y));
                return;
            } else {
                f.following = false;
                c.stand(face, PARTNER_ACCEL, tick);
                return;
            }
        }
        c.steer(align(c, want), PARTNER_ACCEL, null, tick);
    }

    private Vec3 viewSpot(Fighter f, ServerPlayer p, Combatant c) {
        double half = c.halfWidth();
        Vec3 wide = wideSpot(f, p, f.restYaw, PartnerPlace.size(c.entity), c);
        if (wide != null) return f.rest = wide;
        double angle = f.lockOn ? LOCK_SIDE_ANGLE : FOLLOW_ANGLE;
        double dist = f.lockOn ? LOCK_SIDE_DISTANCE : FOLLOW_DISTANCE;
        Vec3 cam = cameraAt(f, p);
        Vec3 first = null;
        Vec3 any = null;
        for (int i = 0; i <= SPOT_TRIES; i++) {
            Vec3 spot = spotAt(p, f.restYaw, angle + i * SPOT_STEP, dist, half);
            if (first == null) first = spot;
            if (!seen(cam, spot, half) || !room(f, spot, half)) continue;
            if (!blocks(c, spot)) return f.rest = spot;
            if (any == null) any = spot;
        }
        if (fighters.size() > 1) {
            for (int out = 0; out <= 2; out++) {
                for (int i = 0; i * APART_STEP < 360; i++) {
                    Vec3 spot = spotAt(p, f.restYaw, angle + i * APART_STEP, dist + out * APART_OUT, half);
                    if (!seen(cam, spot, half) || !room(f, spot, half)) continue;
                    if (!blocks(c, spot)) return f.rest = spot;
                    if (any == null) any = spot;
                }
            }
        }
        return f.rest = any != null ? any : first;
    }

    private @Nullable Vec3 wideSpot(Fighter f, ServerPlayer p, float yaw, PartnerPlace.Size size, @Nullable Combatant c) {
        double from = size.half() + p.getBbWidth() / 2;
        double out = PartnerPlace.beside(size) - from;
        if (out <= LOCK_SIDE_DISTANCE) return null;
        Vec3 right = Vec3.directionFromRotation(0, yaw + 90);
        Vec3 cam = cameraAt(f, p);
        Vec3 any = null;
        int first = c != null && f.rest != null && c.entity.position().subtract(p.position()).dot(right) < 0 ? -1 : 1;
        for (int side : new int[]{first, -first}) {
            for (int i = 0; i <= SPOT_TRIES; i++) {
                Vec3 spot = spotAt(p, yaw, side * (LOCK_SIDE_ANGLE + i * SPOT_STEP), out, size.half());
                if (!inWall(spot, size.half())) continue;
                if (any == null) any = spot;
                if (seen(cam, spot, size.half()) && room(f, spot, size.half()) && (c == null || !blocks(c, spot))) return spot;
            }
        }
        return any;
    }

    private boolean inWall(Vec3 spot, double half) {
        return spot.subtract(wallCentre).horizontalDistance() <= wallRadius - half - 0.5;
    }

    private boolean blocks(Combatant c, Vec3 spot) {
        return hides(c, spot) > PartnerPlace.HIDES;
    }

    private static float yawTo(Vec3 from, Vec3 to) {
        return (float) (Mth.atan2(to.z - from.z, to.x - from.x) * Mth.RAD_TO_DEG) - 90f;
    }

    private double hides(Combatant c, Vec3 spot) {
        PartnerPlace.Size size = boss.alive() ? PartnerPlace.size(c.entity) : null;
        if (size == null || !size.large()) return 0;
        PartnerPlace.Size bossSize = PartnerPlace.size(boss.entity);
        Vec3 at = boss.entity.position();
        double most = 0;
        for (Fighter f : fighters.values()) {
            ServerPlayer p = player(f);
            if (p != null) {
                most = Math.max(most, PartnerPlace.hides(cameraAt(f, p), at, bossSize, spot, yawTo(spot, at), size));
            }
        }
        return most;
    }

    private boolean room(Fighter f, Vec3 spot, double half) {
        boolean before = true;
        for (Fighter other : fighters.values()) {
            if (other == f) {
                before = false;
                continue;
            }
            ServerPlayer p = player(other);
            if (p != null && !other.out && !apart(p.position(), p.getBbWidth() / 2, spot, half)) return false;
            Combatant c = other.active();
            if (!before || c == null) continue;
            Vec3 place = c.action != null || other.holding || other.rest == null ? c.entity.position() : other.rest;
            if (!apart(place, c.halfWidth(), spot, half)) return false;
        }
        return true;
    }

    private List<Combatant> inTheWay(Fighter f) {
        if (fighters.size() < 2) return List.of(boss);
        List<Combatant> out = new ArrayList<>();
        out.add(boss);
        for (Fighter other : fighters.values()) {
            if (other != f && other.active() != null) out.add(other.active());
        }
        return out;
    }

    private static Vec3 spotAt(ServerPlayer p, float yaw, double angle, double dist, double half) {
        Vec3 fwd = Vec3.directionFromRotation(0, Float.isNaN(yaw) ? p.getYRot() : yaw);
        Vec3 right = new Vec3(-fwd.z, 0, fwd.x);
        double a = Math.toRadians(angle);
        return p.position().add(fwd.scale(Math.cos(a)).add(right.scale(Math.sin(a))).scale(dist + half + p.getBbWidth() / 2));
    }

    private static Vec3 cameraAt(Fighter f, ServerPlayer p) {
        Vec3 look = Vec3.directionFromRotation(p.getXRot(), p.getYRot());
        Vec3 fwd = Vec3.directionFromRotation(0, p.getYRot());
        Vec3 right = new Vec3(-fwd.z, 0, fwd.x);
        return p.getEyePosition().subtract(look.scale(CAMERA_BACK)).add(right.scale(f.lockOn ? CAMERA_AIM_SHOULDER : CAMERA_SHOULDER));
    }

    private boolean seen(Vec3 cam, Vec3 spot, double half) {
        if (!boss.alive()) return true;
        Vec3 b = boss.entity.position();
        double reach = boss.halfWidth() + half * 0.5 + VIEW_MARGIN;
        if (Math.hypot(spot.x - b.x, spot.z - b.z) < boss.halfWidth() + half + VIEW_MARGIN) return false;
        double dx = spot.x - cam.x;
        double dz = spot.z - cam.z;
        double len2 = dx * dx + dz * dz;
        if (len2 < 1.0E-4) return true;
        double t = Mth.clamp(((b.x - cam.x) * dx + (b.z - cam.z) * dz) / len2, 0, 1);
        double ox = cam.x + dx * t - b.x;
        double oz = cam.z + dz * t - b.z;
        return ox * ox + oz * oz > reach * reach || t >= 1;
    }

    static double partnerRun(Combatant c) {
        double half = c.halfWidth();
        return half <= RUN_S_HALF ? RUN_S : half <= RUN_M_HALF ? RUN_M : half <= RUN_L_HALF ? RUN_L : RUN_LL;
    }

    private static Vec3 align(Combatant c, Vec3 want) {
        if (want.lengthSqr() < 1.0E-6) return want;
        float yaw = (float) (Mth.atan2(want.z, want.x) * Mth.RAD_TO_DEG) - 90f;
        double left = Math.min(90, Math.abs(Mth.wrapDegrees(yaw - c.entity.getYRot())));
        return want.scale(Math.max(PARTNER_MIN_ALIGN, Math.cos(Math.toRadians(left))));
    }

    private static Vec3 avoid(Vec3 pos, Vec3 want, double half, List<Combatant> obstacles, double look) {
        double speed = want.length();
        if (speed < 1.0E-4) return want;
        Vec3 dir = want.scale(1 / speed);
        Vec3 push = Vec3.ZERO;
        for (Combatant o : obstacles) {
            if (o.entity.isRemoved()) continue;
            push = push.add(aside(pos, dir, half, o.entity.position(), o.halfWidth(), look));
        }
        if (push.lengthSqr() < 1.0E-8) return want;
        return dir.add(push).normalize().scale(speed);
    }

    private static Vec3 aside(Vec3 pos, Vec3 dir, double half, Vec3 centre, double radius, double look) {
        Vec3 rel = new Vec3(centre.x - pos.x, 0, centre.z - pos.z);
        double ahead = rel.dot(dir);
        if (ahead <= 0 || ahead > look + radius) return Vec3.ZERO;
        Vec3 lateral = rel.subtract(dir.scale(ahead));
        double lat = lateral.length();
        double clear = radius + half + 0.4;
        if (lat >= clear) return Vec3.ZERO;
        Vec3 away = lat < 1.0E-3 ? new Vec3(-dir.z, 0, dir.x) : lateral.scale(-1 / lat);
        return away.scale(2 * (clear - lat) / clear * (1 - ahead / (look + radius)));
    }

    private @Nullable BossWard ward;

    private boolean guarded(MoveAction a) {
        return ward != null && a.target == boss && !a.user.boss() && a.user.owner != null;
    }

    private Vec3 aimPos(MoveAction a) {
        if (guarded(a)) return ward.foot;
        if (a.target != null) return a.target.entity.position();
        ServerPlayer p = a.trainer == null ? null : player(a.trainer);
        return p != null ? p.position() : a.spot != null ? a.spot : a.user.entity.position().add(a.user.forward());
    }

    private Vec3 aimCentre(MoveAction a) {
        if (guarded(a)) return ward.centre();
        if (a.target != null) return a.target.centre();
        ServerPlayer p = a.trainer == null ? null : player(a.trainer);
        return p != null ? p.position().add(0, p.getBbHeight() / 2, 0) : aimPos(a).add(0, 0.9, 0);
    }

    private AABB aimBox(MoveAction a) {
        if (guarded(a)) return ward.box;
        if (a.target != null) return a.target.box();
        ServerPlayer p = a.trainer == null ? null : player(a.trainer);
        return p != null ? p.getBoundingBox() : AABB.ofSize(aimPos(a).add(0, 0.9, 0), 0.6, 1.8, 0.6);
    }

    private double aimHalf(MoveAction a) {
        return guarded(a) ? ward.half : a.target != null ? Math.max(a.target.halfWidth(), a.target.shell) : 0.3;
    }

    private boolean aimAlive(MoveAction a) {
        if (a.target != null) return a.target.alive();
        return a.trainer != null && !a.trainer.out && player(a.trainer) != null;
    }

    private double aimEdge(MoveAction a) {
        Vec3 u = a.user.entity.position();
        Vec3 t = aimPos(a);
        return Math.max(0, Math.hypot(u.x - t.x, u.z - t.z) - a.user.halfWidth() - aimHalf(a));
    }

    private PokemonEntity fxTarget(MoveAction a) {
        if (a.target != null) return a.target.entity;
        Combatant c = a.trainer == null ? null : a.trainer.active();
        return c != null ? c.entity : a.user.entity;
    }

    private Vec3 spot(Aim aim) {
        if (aim.pokemon != null) return aim.pokemon.entity.position();
        ServerPlayer p = aim.trainer == null ? null : player(aim.trainer);
        return p == null ? boss.entity.position().add(boss.forward()) : p.position();
    }

    private boolean valid(Aim aim) {
        if (aim.pokemon != null) return aim.pokemon.alive() && aim.pokemon.owner != null && aim.pokemon.owner.active() == aim.pokemon;
        return aim.trainer != null && !aim.trainer.out && player(aim.trainer) != null;
    }

    private static final Set<String> CENTRED = Set.of("explosion", "selfdestruct");

    private static double blastReach(MoveAction a) {
        return Math.max(0.2, Math.min(a.move.reach(), a.radius - a.user.halfWidth() - 0.1));
    }

    static MoveAction.Placement placement(boolean boss, ZaMoves.Move move) {
        ZaMoves.Bullet first = null;
        for (ZaMoves.Attack a : move.attacks()) {
            if (!a.bullets().isEmpty() && (!boss || !carrier(true, move, a.bullets().getFirst()))) {
                first = a.bullets().getFirst();
                break;
            }
        }
        MoveAction.Placement p;
        if (line(move)) {
            p = MoveAction.Placement.LINE;
        } else if (first != null && first.velocity() > 0 && !falls(move)) {
            p = MoveAction.Placement.FLYING;
        } else if (CENTRED.contains(move.id())) {
            p = MoveAction.Placement.AROUND_USER;
        } else {
            p = switch (move.origin()) {
                case 4 -> MoveAction.Placement.AROUND_USER;
                case 1, 2, 5, 6, 7 -> MoveAction.Placement.AT_TARGET;
                default -> move.reach() <= 3 ? MoveAction.Placement.IN_FRONT : MoveAction.Placement.AT_TARGET;
            };
        }
        if (LOGGED.add("placement " + move.id())) {
            RaidDenPlus.LOGGER.debug("Mega fight: {} hits {} (origin {}, range {}-{})", move.id(), p, move.origin(), move.rangeMin(),
                    move.reach());
        }
        return p;
    }

    static boolean falls(ZaMoves.Move move) {
        if (move.origin() != 1 || move.offY() < FALL_LEAST) return false;
        for (ZaMoves.Attack a : move.attacks()) {
            for (ZaMoves.Bullet b : a.bullets()) {
                if (b.velocity() > 0) return true;
            }
        }
        return false;
    }

    private static boolean carrier(boolean boss, ZaMoves.Move move, ZaMoves.Bullet b) {
        if (b.velocity() > 0 || b.radius() > 0) return false;
        if (falls(move)) return true;
        if (boss) {
            for (ZaMoves.Attack a : move.attacks()) {
                for (ZaMoves.Bullet o : a.bullets()) {
                    if (o.velocity() > 0) return true;
                }
            }
        }
        return false;
    }

    static boolean line(ZaMoves.Move move) {
        if (move.status() || falls(move)) return false;
        if (STREAMS.contains(move.id())) return true;
        for (ZaMoves.Attack a : move.attacks()) {
            for (ZaMoves.Bullet b : a.bullets()) {
                if (beam(b)) return true;
            }
        }
        return false;
    }

    static boolean beam(ZaMoves.Bullet b) {
        return b.shape() == 1 && b.height() >= LINE_MIN_LENGTH;
    }

    private static boolean isBeam(ZaMoves.Attack a) {
        return !a.groundOnly() && !a.bullets().isEmpty() && a.bullets().getFirst().velocity() > 0;
    }

    static ZaMoves.Attack beamOf(ZaMoves.Move move) {
        ZaMoves.Attack best = null;
        ZaMoves.Attack first = null;
        for (ZaMoves.Attack a : move.attacks()) {
            if (a.bullets().isEmpty()) continue;
            if (first == null) first = a;
            if (!isBeam(a)) continue;
            double r = a.bullets().getFirst().radius();
            double most = best == null ? -1 : best.bullets().getFirst().radius();
            if (r > most || r == most && a.playerDamage() > best.playerDamage()) best = a;
        }
        return best != null ? best : first != null ? first : DEFAULT_ATTACK;
    }

    static @Nullable ZaMoves.Attack lands(MoveAction.Placement placement, ZaMoves.Move move) {
        for (ZaMoves.Attack a : move.attacks()) {
            if (placement == MoveAction.Placement.LINE && a.lands() > 0) {
                ZaMoves.Attack there = move.attacks().get(a.lands() - 1);
                if (!there.groundOnly()) return there;
            } else if (placement == MoveAction.Placement.FLYING && !a.groundOnly() && !a.bullets().isEmpty()
                    && a.bullets().getFirst().velocity() <= 0 && !carrier(true, move, a.bullets().getFirst())) {
                return a;
            }
        }
        return null;
    }

    private void aimBlast(MoveAction a, Vec3 dir, Vec3 target) {
        a.blastHit = a.big || !a.marked() ? null : lands(a.placement, a.move);
        if (a.blastHit == null) return;
        ZaMoves.Bullet thrown = a.placement == MoveAction.Placement.LINE ? beamOf(a.move).bullets().getFirst()
                : firstBullet(a.user.boss(), a.move);
        Vec3 from = spawnPoint(a.user, dir);
        Vec3 to = target;
        if (a.placement == MoveAction.Placement.LINE) {
            Vec3 through = aimCentre(a);
            double flat = Math.hypot(through.x - from.x, through.z - from.z);
            double drop = from.y - through.y;
            double most = a.lineLength - a.user.halfWidth();
            double far = drop < 0.05 ? most : Math.min(most, flat * (from.y - target.y) / drop);
            to = new Vec3(from.x + dir.x * far, target.y + 0.5, from.z + dir.z * far);
            HitResult wall = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, a.user.entity));
            if (wall.getType() != HitResult.Type.MISS) to = wall.getLocation();
            Vec3 stands = solids.isEmpty() ? null : solids.meets(from, to);
            if (stands != null) to = stands;
        }
        a.blast = ground(level, to, to.y);
        a.blastRadius = bulletRadius(a, a.blastHit.bullets().getFirst());
        a.blastDelay = Math.max(1, (int) Math.ceil(Math.hypot(to.x - from.x, to.z - from.z) / Math.max(0.1, thrown.velocity() / 20)));
    }

    private void sendBlast(MoveAction a) {
        ZaMoves.Bullet bullet = a.blastHit.bullets().getFirst();
        long at = tick + a.blastDelay;
        Shot shot = new Shot(a, a.blastHit, bullet, a.blast.add(0, 0.5, 0), Vec3.ZERO, at + Math.max(1, Math.round(bullet.seconds() * 20)),
                a.blastRadius);
        shot.starts = at;
        shots.add(shot);
    }

    private void showBlast(Shot s) {
        if (s.action.placement == MoveAction.Placement.FLYING) {
            fx(MegaFightNet.FX_SHOT, s.action, s.id, s.pos, Vec3.ZERO, s.radius, (int) (s.until - tick), MegaFightNet.FX_AREA);
            return;
        }
        double wide = s.radius * 0.4;
        particle(ParticleTypes.EXPLOSION_EMITTER, s.pos.x, s.pos.y + 0.5, s.pos.z, 1, 0, 0, 0, null);
        particle(ParticleTypes.EXPLOSION, s.pos.x, s.pos.y + 0.5, s.pos.z, 24, wide, 0.4, wide, null);
        MegaFightSounds.play(level, s.pos, MegaFightSounds.impact(s.action.move, true), SoundSource.HOSTILE, MegaFightSounds.BOSS_VOLUME,
                0.8f);
    }

    private double lineLength(MoveAction a) {
        double base = 0;
        for (ZaMoves.Attack at : a.move.attacks()) {
            for (ZaMoves.Bullet b : at.bullets()) {
                if (beam(b)) {
                    base = Math.max(base, b.height());
                } else if (b.velocity() > 0) {
                    base = Math.max(base, b.velocity() * b.seconds());
                }
            }
        }
        if (base <= 0) base = LINE_DEFAULT;
        if (!a.user.boss()) return ranged(a) && a.move.effective() > 0 ? Math.max(base, zaReach(a) + 1) : base;
        double past = aimEdge(a) + 2 * aimHalf(a) + LINE_BEYOND;
        return Mth.clamp(Math.max(base, past), BOSS_LINE_MIN, BOSS_LINE_MAX);
    }

    private static boolean ranged(MoveAction a) {
        return !a.user.boss() && a.move.moveType() == ZaMoves.MOVE_RANGED;
    }

    private double zaReach(MoveAction a) {
        return a.move.effective() > 0 ? a.move.effective() * metre() : ANYWHERE;
    }

    private static final double ANYWHERE = 64;

    private double maxReach(MoveAction a) {
        if (ranged(a))
            return a.placement == MoveAction.Placement.AROUND_USER ? Math.min(zaReach(a), Math.max(0.5, a.radius * 0.9)) : zaReach(a);
        double reach = Math.min(a.move.reach(), RANGED_REACH);
        if (a.placement == MoveAction.Placement.LINE) return Math.min(a.move.reach(), (a.user.boss() ? BOSS_LINE_MAX : lineLength(a)) - 1);
        if (a.placement == MoveAction.Placement.FLYING) {
            ZaMoves.Bullet b = firstBullet(a.user.boss(), a.move);
            double flight = b == null ? reach : b.velocity() * b.seconds();
            return a.user.boss() ? Math.min(a.move.reach(), BOSS_SHOT_MAX - LINE_BEYOND) : Math.min(reach, Math.max(1, flight - 0.5));
        }
        return a.user.boss() ? Math.min(a.move.reach(), BOSS_SHOT_MAX - LINE_BEYOND) : reach;
    }

    private static double bulletRadius(MoveAction a, ZaMoves.Bullet b) {
        double r = b.hitRadius() * (b.attackerSize() ? sizeScale(a.user) : 1);
        if (a.user.boss() && !b.attackerSize() && a.move.num() < BOSS_VERSION) r *= sizeScale(a.user);
        return r;
    }

    static boolean close(ZaMoves.Move move) {
        return move.reach() <= 3 || move.origin() == 2;
    }

    private double radius(MoveAction a) {
        if (a.placement == MoveAction.Placement.LINE)
            return Math.max(LINE_MIN_RADIUS, bulletRadius(a, beamOf(a.move).bullets().getFirst()));
        for (ZaMoves.Attack at : a.move.attacks()) {
            for (ZaMoves.Bullet b : at.bullets()) {
                if (carrier(a.user.boss(), a.move, b)) continue;
                return bulletRadius(a, b);
            }
        }
        return 1;
    }

    private static double widest(MoveAction a) {
        double r = a.radius;
        for (ZaMoves.Attack at : a.move.attacks()) {
            for (ZaMoves.Bullet b : at.bullets()) {
                if (b.velocity() <= 0 && b.homing() <= 0 && !carrier(a.user.boss(), a.move, b)) r = Math.max(r, bulletRadius(a, b));
            }
        }
        return r;
    }

    private static double widestThrown(MoveAction a) {
        double r = a.radius;
        for (ZaMoves.Attack at : a.move.attacks()) {
            for (ZaMoves.Bullet b : at.bullets()) {
                if (b.velocity() > 0) r = Math.max(r, bulletRadius(a, b));
            }
        }
        return r;
    }

    private static double sizeScale(Combatant c) {
        double[] own = c.boss() ? ZaBosses.size(ZaBosses.sizeKey(c.pokemon)) : null;
        if (own != null && own.length > 2) return own[2];
        return Mth.clamp(c.entity.getBbWidth() / 1.2, 0.75, 2.5);
    }

    private static final Map<String, Predicate<Combatant>> SECOND_LOOK = Map.of("curse", c -> !hasType(c, ElementalTypes.GHOST));

    static boolean secondLook(String move, Entity user) {
        if (!SECOND_LOOK.containsKey(move) || !(user instanceof PokemonEntity p)) return false;
        for (ElementalType t : p.getExposedForm().getTypes()) {
            if (t == ElementalTypes.GHOST) return false;
        }
        return true;
    }

    private static boolean hasType(Combatant c, ElementalType type) {
        for (ElementalType t : c.pokemon.getTypes()) {
            if (t == type) return true;
        }
        return false;
    }

    void startMove(Combatant user, ZaMoves.Move move, int slot, @Nullable Combatant target, @Nullable Fighter trainer) {
        user.action = new MoveAction(user, move, slot, target, trainer, tick, placement(user.boss(), move));
        if (user == boss && acting == null) user.action.hurts = bossHurts(move);
        user.action.radius = radius(user.action);
        user.action.placed = FxClass.area(move) && !(user.boss() && KeptAnims.of(move.id()).scripted().contains(move.num()))
                && MoveFx.placed(move.id(), user.entity) != null;
        user.action.zaFull = user.boss() && !user.action.placed && !KeptAnims.of(move.id()).bosses().contains(move.num())
                || !user.action.placed && MoveFx.zaFull(move.id(), user.entity);
        if (user.action.turned()) {
            user.action.placed = false;
            user.action.zaFull = true;
        }
        Predicate<Combatant> second = SECOND_LOOK.get(move.id());
        user.action.second = second != null && second.test(user);
        user.action.alone = (int) Math.round(KeptAnims.alone(move.id(), user.entity) * 20);
        if (ZaMoves.added(move.id()) && user.action.alone == 0) looks(user.action);
        if (user.action.alone > 0) {
            user.action.placed = false;
            user.action.zaFull = true;
        }
    }

    private void looks(MoveAction a) {
        String species = a.user.pokemon.getSpecies().getResourceIdentifier().getPath();
        if (BattleMoveTable.own(a.move.id(), species)) {
            a.alone = (int) Math.round(BattleMove.HIT * 20);
            return;
        }
        BattleMove look = a.zaFull && !a.turned() ? BattleMoveTable.get(a.move.id()) : null;
        if (look == null) return;
        a.as = look.looks().containsKey(SpecialMoves.LOOK) ? SpecialMoves.LOOK
                : a.move.type() != look.type() ? ZaDamage.TYPES[a.move.type()] : BattleMoveTable.as(a.move.id(), "", a.user.entity);
        a.look = BattleMoveTable.get(a.move.id(), a.as);
        a.placement = switch (a.look.goes()) {
            case LINE -> MoveAction.Placement.LINE;
            case AROUND, SELF, ALLY, FIELD -> MoveAction.Placement.AROUND_USER;
            default -> MoveAction.Placement.AT_TARGET;
        };
        a.placed = FxClass.area(a.move) && !a.move.status();
        a.radius = a.look.radius(a.move.attacks().getFirst().bullets().getFirst().radius(), BattleMoves.body(a.user.entity),
                BattleMoves.body(fxTarget(a)));
    }

    private void lay(MoveAction a) {
        Combatant u = a.user;
        BattleMove m = a.look;
        boolean aimed = !a.move.status() || a.move.more().aimed();
        PokemonEntity on = aimed ? fxTarget(a) : u.entity;
        PokemonEntity first = aimed || m.aimed() ? on : null;
        double gap = first == null ? 0 : BattleMoves.gap(u.entity, on);
        double hit = SpecialMoves.bides(a) ? SpecialMoves.BIDES / 20.0 : first == null ? m.hit() : m.hitAt(gap);
        double let = m.letGo(hit, gap, first == null, m.release());
        a.windup = Math.max(PARTNER_MIN_CHARGE, (int) Math.round(let * 20));
        swap(a);
        a.flight = Math.max(0, (int) Math.round(hit * 20) - a.winds);
        a.times = Math.max(1, a.move.shotsMin());
        if (a.placement == MoveAction.Placement.AROUND_USER && aimed)
            a.radius = BattleMove.round(a.radius, BattleMoves.body(u.entity), BattleMoves.body(on));
        a.timelineAt = tick + Math.round(a.real(Math.max(0, Math.round((hit - BattleMove.HIT) * 20))));
        BattleMoves.Used used = new BattleMoves.Used(a.move.id(), u.entity.getId(), first == null ? List.of() : List.of(first.getId()),
                first == null ? List.of() : List.of(BattleStage.Result.HIT.ordinal()), boss.entity.getId(), BattleMoves.FIGHT, (float) hit,
                a.move.status() ? 0 : a.times, a.as);
        for (ServerPlayer p : players()) {
            if (ServerPlayNetworking.canSend(p, BattleMoves.Used.TYPE)) ServerPlayNetworking.send(p, used);
        }
    }

    private void swap(MoveAction a) {
        a.winds = a.windup;
        boolean boss = a.user.boss();
        if (!special.swaps() || SpecialMoves.bides(a) || a.big || a.stage != null || boss && act != null) return;
        a.windup = ZaMoves.swapped(boss ? Math.max(a.chargeTicks(), a.alone) : a.windup);
        if (boss) a.windup = Math.max(BOSS_TELEGRAPH, a.windup);
        a.swapped = a.windup != a.winds;
        if (a.swapped) {
            fx(MegaFightNet.FX_PACE, a.move, a.user.entity.getId(), -1, a.user.entity.position(), Vec3.ZERO, 0, a.windup, 0);
        }
    }

    private void follows(MoveAction a) {
        Vec3 to = within(a, aimPos(a));
        Vec3 at = a.user.entity.position();
        Vec3 flat = new Vec3(to.x - at.x, 0, to.z - at.z);
        if (flat.lengthSqr() > 1.0E-4) a.aim = flat.normalize();
        a.spot = switch (a.placement) {
            case AROUND_USER -> at;
            case LINE -> at.add((a.aim == null ? a.user.forward() : a.aim).scale(a.user.halfWidth() * LINE_FRONT));
            default -> to;
        };
    }

    private void strike(MoveAction a) {
        ZaMoves.Attack attack = a.move.attacks().isEmpty() ? DEFAULT_ATTACK : a.move.attacks().getFirst();
        ZaMoves.Bullet bullet = attack.bullets().isEmpty() ? DEFAULT_ATTACK.bullets().getFirst() : attack.bullets().getFirst();
        if (a.placement == MoveAction.Placement.LINE) {
            spawnLine(a, attack, bullet, a.aim == null ? a.user.forward() : a.aim);
            return;
        }
        Vec3 at = a.placement == MoveAction.Placement.AROUND_USER ? a.user.entity.position().add(0, 0.5, 0) : struck(a);
        if ((a.look.goes() == BattleMove.Goes.THROWN || a.look.goes() == BattleMove.Goes.WAVE) && !solids.isEmpty()
                && solids.meets(a.user.centre(), at) instanceof Vec3 stands)
            at = stands;
        shots.add(new Shot(a, attack, bullet, at, Vec3.ZERO, tick + Mth.clamp(Math.round(a.look.life() * 20), 4, 20), a.radius));
    }

    private void cancel(Combatant c, boolean refund) {
        MoveAction a = c.action;
        c.action = null;
        if (a != null && a.stage != null) a.stage.drop();
        if (a != null) {
            fx(MegaFightNet.FX_STOP, a.move, c.entity.getId(), -1, c.entity.position(), Vec3.ZERO, 0, 0, 0);
        }
        if (refund && a != null && a.slot >= 0 && c.owner != null) c.owner.cooldownUntil[a.slot] = tick;
        if (c.owner != null) c.owner.holding = true;
        if (c == boss && bossNextPick == Long.MAX_VALUE) bossNextPick = tick + BOSS_FILLER_MIN;
    }

    private void tickAction(Combatant c) {
        MoveAction a = c.action;
        if (a.stage != null) {
            lockedInPlace(c, a.stage.faces() ? feet(a) : null);
            if (a.stage.tick() && c.action == a) {
                c.action = null;
                if (c != boss) return;
                bossNextPick = tick + gap(phase > 0 ? STAGE_GAP / 2 : STAGE_GAP);
            }
            return;
        }
        if (!c.boss() && a.phase != MoveAction.Phase.ATTACK && !aimAlive(a)) {
            cancel(c, true);
            return;
        }
        switch (a.phase) {
            case APPROACH -> {
                if (c.boss() && acting != null && aimAlive(a) && BossStage.rushes(firstBullet(true, a.move))) {
                    a.lunge = true;
                    windUp(a);
                } else if (a.goal == null ? inReach(a) && !stepsAside(a) : arrived(a) && inReach(a)) {
                    windUp(a);
                } else if (c.boss()) {
                    if (acting != null && aimAlive(a) && !a.lunge
                            && (a.placement == MoveAction.Placement.AT_TARGET || a.placement == MoveAction.Placement.FLYING)) {
                        windUp(a);
                        return;
                    }
                    if (!aimAlive(a) || !lungeable(a)) {
                        if (acting != null && aimAlive(a) && aimEdge(a) < a.move.rangeMin()) {
                            windUp(a);
                        } else {
                            c.action = null;
                        }
                        return;
                    }
                    a.lunge = true;
                    windUp(a);
                } else if (tick - a.phaseAt > APPROACH_TICKS && inReach(a)) {
                    windUp(a);
                } else if (tick - a.phaseAt > APPROACH_TICKS) {
                    cancel(c, true);
                    if (c.owner != null) deny(c.owner, a.slot, MegaFightNet.DENIED_LOST);
                } else {
                    dash(a);
                }
            }
            case CHARGE -> {
                if (a.look != null) {
                    follows(a);
                } else if (comesUp(a)) {
                    a.spot = within(a, aimPos(a));
                }
                Vec3 face = a.spot != null && a.placement != MoveAction.Placement.AROUND_USER ? a.spot : aimPos(a);
                lockedInPlace(c, a.big ? null : face);
                if (a.timelineAt > 0 && tick >= a.timelineAt) {
                    a.timelineAt = 0;
                    a.animated = a.alone > 0 || a.look != null ? playOwn(a) : MoveFx.windUp(a, fxTarget(a));
                }
                if (tick - a.phaseAt >= a.windup) attack(a);
            }
            case ATTACK -> {
                lockedInPlace(c, null);
                if (a.look != null && a.timelineAt > 0 && tick >= a.timelineAt) {
                    a.timelineAt = 0;
                    a.animated = playOwn(a);
                }
                while (a.shotsLeft > 0 && tick >= a.nextShot) {
                    fire(a);
                    a.shotsLeft--;
                    a.nextShot += Math.max(1, a.gap);
                }
                if (a.shotsLeft <= 0 && tick >= a.attackEnd) {
                    c.action = null;
                    if (c.boss()) {
                        bossMoveEnded(a);
                    } else if (c.owner != null) {
                        c.owner.holding = true;
                        special.over(c, a);
                    }
                }
            }
        }
    }

    private void lockedInPlace(Combatant c, @Nullable Vec3 face) {
        c.velocity = Vec3.ZERO;
        c.physics(0, 0, tick);
        if (face != null) c.turnTo(face, c.boss() ? 1f : 2f);
    }

    private boolean inReach(MoveAction a) {
        if (a.move.status() && !hasTargetEffects(a.move)) return true;
        double edge = aimEdge(a);
        if (a.placement == MoveAction.Placement.LINE) return edge >= a.move.rangeMin() && edge <= maxReach(a);
        if (CENTRED.contains(a.move.id())) return edge <= blastReach(a);
        switch (a.move.moveType()) {
            case ZaMoves.MOVE_RUN_IN -> {
                return edge >= a.move.rangeMin() && edge <= a.move.reach() && (a.user.boss() ? edge <= hitReach(a) : true)
                        || a.placement == MoveAction.Placement.IN_FRONT && closeEnough(a.user, aimPos(a), aimBox(a), a.radius);
            }
            case ZaMoves.MOVE_RANGED -> {
                return edge >= a.move.rangeMin() && edge <= maxReach(a);
            }
            default -> {
            }
        }
        return switch (a.placement) {
            case IN_FRONT -> closeEnough(a.user, aimPos(a), aimBox(a), a.radius) || edge <= Math.min(a.move.reach(), a.radius * 1.4);
            case AROUND_USER -> edge <= Math.max(0.5, Math.min(a.move.reach(), a.radius * 0.8));
            default -> edge >= a.move.rangeMin() && edge <= maxReach(a);
        };
    }

    private static double hitReach(MoveAction a) {
        return Math.max(0.5, a.radius * 1.2);
    }

    private boolean lungeable(MoveAction a) {
        if (!a.user.boss() || acting == null && special.pinned() || a.big || a.placement == MoveAction.Placement.LINE) return false;
        boolean close = a.move.moveType() == ZaMoves.MOVE_RUN_IN || a.placement == MoveAction.Placement.IN_FRONT || a.move.origin() == 2;
        double edge = aimEdge(a);
        return close && edge <= a.move.reach() && edge <= (phase > 0 ? BOSS_LUNGE_REACH_HEATED : BOSS_LUNGE_REACH);
    }

    private static boolean closeEnough(Combatant user, Vec3 targetPos, AABB bounds, double radius) {
        Vec3 flat = new Vec3(targetPos.x - user.entity.getX(), 0, targetPos.z - user.entity.getZ());
        Vec3 dir = flat.lengthSqr() < 1.0E-4 ? user.forward() : flat.normalize();
        Vec3 point = user.entity.position().add(dir.scale(user.halfWidth() + radius * 0.6));
        double dx = Mth.clamp(point.x, bounds.minX, bounds.maxX) - point.x;
        double dz = Mth.clamp(point.z, bounds.minZ, bounds.maxZ) - point.z;
        return dx * dx + dz * dz <= radius * radius && bounds.maxY >= point.y - 1 && bounds.minY <= point.y + Math.max(2, radius);
    }

    private Vec3 standSpot(MoveAction a) {
        Combatant u = a.user;
        Vec3 from = aimPos(a);
        double edge = aimEdge(a);
        double want = CENTRED.contains(a.move.id()) ? blastReach(a) * 0.6
                : ranged(a)
                        ? edge < a.move.rangeMin() ? a.move.rangeMin() + 0.6
                                : Math.max(a.move.rangeMin() + 0.3, Math.min(edge, maxReach(a) * 0.95))
                        : a.move.moveType() == ZaMoves.MOVE_RUN_IN && a.move.rangeMax() > 0 && a.placement != MoveAction.Placement.LINE
                                ? Math.max(a.move.rangeMin() + 0.1,
                                        Math.min(edge,
                                                a.move.rangeMin() + (Math.min(a.move.rangeMax(), RANGED_REACH) - a.move.rangeMin()) * 0.5))
                                : switch (a.placement) {
                                    case IN_FRONT -> Math.max(0.2, Math.min(a.move.reach(), a.radius * 1.4) * 0.6);
                                    case AROUND_USER -> Math.max(0.2, Math.min(a.move.reach(), a.radius * 0.8) * 0.6);
                                    default -> edge < a.move.rangeMin() ? a.move.rangeMin() + 0.6
                                            : Math.max(a.move.rangeMin() + 0.3, Math.min(edge, maxReach(a) * 0.8));
                                };
        Vec3 dir = new Vec3(u.entity.getX() - from.x, 0, u.entity.getZ() - from.z);
        dir = dir.lengthSqr() < 1.0E-4 ? u.forward().scale(-1) : dir.normalize();
        double out = aimHalf(a) + u.halfWidth() + want;
        Vec3 straight = from.add(dir.scale(out));
        if (u.owner == null) return inside(straight, u.halfWidth());
        double least = hides(u, straight);
        boolean fits = inWall(straight, u.halfWidth());
        if (fits && freeAt(a, straight) && least <= PartnerPlace.HIDES) return straight;
        Vec3 best = straight;
        boolean free = fits && freeAt(a, straight);
        for (int i = 1; i <= (least > 0 || !fits ? LARGE_TRIES : APART_TRIES); i++) {
            for (int side = -1; side <= 1; side += 2) {
                Vec3 spot = from.add(dir.yRot((float) Math.toRadians(APART_STEP * i * side)).scale(out));
                if (!freeAt(a, spot) || !inWall(spot, u.halfWidth())) continue;
                double hidden = hides(u, spot);
                if (hidden <= PartnerPlace.HIDES) return spot;
                if (free && hidden >= least) continue;
                free = true;
                least = hidden;
                best = spot;
            }
        }
        return inside(best, u.halfWidth());
    }

    private Vec3 goal(MoveAction a) {
        return inside(aimPos(a).add(a.goal), a.user.halfWidth());
    }

    private boolean stepsAside(MoveAction a) {
        if (a.user.boss() || tick - a.phaseAt >= ASIDE_TICKS) return false;
        double hidden = hides(a.user, a.user.entity.position());
        return hidden > ASIDE_FROM && hides(a.user, standSpot(a)) < hidden / 2;
    }

    private boolean freeAt(MoveAction a, Vec3 spot) {
        for (Fighter other : fighters.values()) {
            Combatant c = other == a.user.owner ? null : other.active();
            if (c == null || c.action == null && !other.holding) continue;
            Vec3 place = c.entity.position();
            if (c.action != null && c.action.phase == MoveAction.Phase.APPROACH) {
                if (c.action.dest == null || c.action.id > a.id) continue;
                place = c.action.dest;
            }
            if (!apart(place, c.halfWidth(), spot, a.user.halfWidth())) return false;
        }
        return true;
    }

    private boolean arrived(MoveAction a) {
        Vec3 goal = goal(a);
        Vec3 at = a.user.entity.position();
        double dist = Math.hypot(goal.x - at.x, goal.z - at.z);
        if (dist < a.nearest - 0.05 || dist > a.nearest + 0.75) {
            a.nearest = dist;
            a.nearestAt = tick;
        }
        return dist <= ARRIVED || tick - a.nearestAt > STUCK_TICKS;
    }

    private static boolean comesUp(MoveAction a) {
        return !a.marked() && !a.big && (a.move.origin() == 6 || a.move.origin() == 7);
    }

    private Vec3 within(MoveAction a, Vec3 target) {
        Vec3 at = a.user.entity.position();
        Vec3 to = new Vec3(target.x - at.x, 0, target.z - at.z);
        double far = to.length();
        double most = a.user.halfWidth() + aimHalf(a) + a.move.reach();
        return far <= most ? target : new Vec3(at.x, target.y, at.z).add(to.scale(most / far));
    }

    private void dash(MoveAction a) {
        Combatant u = a.user;
        if (a.goal == null || tick - a.nearestAt > STUCK_TICKS || !inWall(aimPos(a).add(a.goal), u.halfWidth() - 0.3)) {
            a.goal = standSpot(a).subtract(aimPos(a));
            RaidDenPlus.LOGGER.debug("Mega fight {}: {}'s marker for {} is {} blocks from the middle of an arena of {}", tick,
                    u.pokemon.getSpecies().getName(), a.move.id(),
                    String.format(Locale.ROOT, "%.1f", goal(a).subtract(wallCentre).horizontalDistance()), wallRadius);
            a.nearest = Double.MAX_VALUE;
            a.nearestAt = tick;
        }
        Vec3 goal = goal(a);
        Vec3 at = u.entity.position();
        a.dest = ground(level, goal, at.y);
        Vec3 to = new Vec3(goal.x - at.x, 0, goal.z - at.z);
        double dist = to.length();
        Vec3 dir = dist > 1.0E-3 ? to.scale(1 / dist) : u.forward();
        if (u.blocked(goal, tick)) {
            Vec3 step = u.pathStep(goal, tick);
            if (step != null) dir = step;
        }
        boolean near = dist < 1.5 && !u.blocked(goal, tick);
        Vec3 stride = dir.scale(Math.min(partnerRun(u) * APPROACH_RATE, near ? dist : Math.max(0.1, dist)));
        u.steer(near ? stride : align(u, stride), near ? 1 : DASH_ACCEL, null, tick);
        if (!a.dashShown) {
            a.dashShown = true;
            fx(MegaFightNet.FX_DASH, a, fxTargetId(a), goal, Vec3.ZERO, 0, APPROACH_TICKS, 0);
        }
    }

    private void windUp(MoveAction a) {
        Combatant u = a.user;
        if (a.goal != null) {
            RaidDenPlus.LOGGER.debug("Mega fight: {} uses {} {} blocks from its marker's middle, after {} ticks",
                    u.pokemon.getSpecies().getName(), a.move.id(),
                    String.format(Locale.ROOT, "%.2f", goal(a).subtract(u.entity.position()).horizontalDistance()), tick - a.phaseAt);
        }
        a.phase(MoveAction.Phase.CHARGE, tick);
        u.velocity = Vec3.ZERO;
        u.clearPath();
        a.dest = null;
        Vec3 target = aimPos(a);
        Vec3 flat = new Vec3(target.x - u.entity.getX(), 0, target.z - u.entity.getZ());
        Vec3 dir = flat.lengthSqr() < 1.0E-4 ? u.forward() : flat.normalize();
        a.spot = switch (a.placement) {
            case IN_FRONT -> u.entity.position().add(dir.scale(u.halfWidth() + a.radius * 0.6));
            case AROUND_USER -> u.entity.position();
            case AT_TARGET -> target;
            case FLYING -> u.entity.position();
            case LINE -> u.entity.position().add(dir.scale(u.halfWidth() * LINE_FRONT));
        };
        if (a.lunge) {
            a.spot = target;
            a.aim = dir;
            a.lineLength = flat.length() + aimHalf(a);
            a.radius = u.halfWidth() + LUNGE_HIT;
        } else if (a.placement == MoveAction.Placement.LINE) {
            a.aim = dir;
            a.lineLength = lineLength(a);
            aimBlast(a, dir, target);
        } else if (a.placement == MoveAction.Placement.FLYING && a.marked()) {
            double run = Math.max(1, flat.length());
            a.aim = new Vec3(dir.x, (target.y - u.entity.getY()) / run, dir.z).normalize();
            a.lineLength = shotReach(a, firstBullet(a.user.boss(), a.move));
            aimBlast(a, dir, target);
        } else if (a.placement == MoveAction.Placement.FLYING) {
            Vec3 from = spawnPoint(u, dir);
            Vec3 to = aimCentre(a).subtract(from);
            a.aim = to.lengthSqr() < 1.0E-4 ? dir : to.normalize();
            ZaMoves.Bullet b = firstBullet(a.user.boss(), a.move);
            a.lineLength = Math.min(RANGED_REACH + 4, b == null ? to.length() + 1 : b.velocity() * b.seconds());
        }
        if (a.aim == null && !u.boss()) a.aim = dir;
        if (!a.big) a.windup = Math.max(a.marked() ? BOSS_TELEGRAPH : PARTNER_MIN_CHARGE, a.chargeTicks());
        if (SpecialMoves.bides(a)) a.windup = SpecialMoves.BIDES;
        int strike = a.big || a.alone == 0 ? 0 : Math.max(1, a.alone - (rushes(a) ? rushTicks(a, rushReach(a)) : 0));
        a.windup = Math.max(a.windup, strike);
        if (a.look != null) {
            lay(a);
            follows(a);
            if (a.placement == MoveAction.Placement.LINE) a.lineLength = lineLength(a);
        } else {
            swap(a);
        }
        MegaFightSounds.play(level, u.centre(), MegaFightSounds.charge(a.move, u.boss()),
                u.boss() ? SoundSource.HOSTILE : SoundSource.NEUTRAL, u.boss() ? MegaFightSounds.BOSS_VOLUME : MegaFightSounds.MOVE_VOLUME,
                1f);
        double early = a.look == null && (a.placed || u.boss() && !a.zaFull) ? MoveFx.early(a, fxTarget(a)) : 0;
        if (strike > 0 && a.winds > strike) {
            a.timelineAt = tick + Math.round(a.real(a.winds - strike));
        } else if (strike > 0) {
            a.animated = playOwn(a);
        } else if (a.look != null && tick < a.timelineAt) {
            a.animated = false;
        } else if (a.look != null) {
            a.timelineAt = 0;
            a.animated = playOwn(a);
        } else if (early >= 0.05) {
            a.begins = (int) Math.floor(early * 20);
            a.timelineAt = tick + Math.round(a.real(a.begins));
        } else {
            a.animated = !a.big && !a.zaFull && MoveFx.windUp(a, fxTarget(a));
        }
        Vec3 later = a.lunge ? new Vec3(lungeTicks(lungeReach(a, lungesTo(a, dir))), 0, 0) : Vec3.ZERO;
        fx(MegaFightNet.FX_CHARGE, a, fxTargetId(a), a.spot != null ? a.spot : target, later, a.radius, a.winds,
                u == boss && act == null && a.stage == null ? MegaFightNet.FX_GOES : 0);
        if (!a.big && a.alone == 0 && a.stage == null && !a.move.status()) {
            int look = MegaActs.look(a.move.motion());
            act(u, look != 0 ? look : physicalLook(a) ? MegaActs.CLOSE : MegaActs.FIRED, a.loopTicks(),
                    a.windup + (a.look != null && physicalLook(a) ? a.flight : 0));
        }
        if (!u.boss() || !UNNAMED.contains(a.move.num())) {
            log(u, Component.translatable("raid_den_plus.megafight.log.used", u.pokemon.getDisplayName(false), moveName(a.move)), a.move);
        }
    }

    private boolean playOwn(MoveAction a) {
        anim(a.user.entity, animations(a.move));
        return true;
    }

    private static @Nullable ZaMoves.Bullet firstBullet(boolean boss, ZaMoves.Move move) {
        for (ZaMoves.Attack a : move.attacks()) {
            if (!a.bullets().isEmpty() && (!boss || !carrier(true, move, a.bullets().getFirst()))) return a.bullets().getFirst();
        }
        return null;
    }

    static boolean hasTargetEffects(ZaMoves.Move move) {
        if (move.sickId() > 0 || SpecialMoves.touches(move.id()) || move.more().aimed()) return true;
        for (ZaMoves.Rank r : move.ranks()) {
            if (!move.ranksOnUser(r)) return true;
        }
        return false;
    }

    private static final Set<Integer> UNNAMED = Set.of(2122, 2150);

    static Component moveName(ZaMoves.Move move) {
        return Component.translatable("cobblemon.move." + move.id());
    }

    private void attack(MoveAction a) {
        Combatant u = a.user;
        a.phase(MoveAction.Phase.ATTACK, tick);
        int loop = a.loopTicks();
        int lunge = a.look != null ? a.flight : a.lunge ? bossLunge(a) : rushes(a) ? lunge(a) : 0;
        a.attackEnd = tick + Math.max(loop, lunge + 4);
        fx(MegaFightNet.FX_RELEASE, a, fxTargetId(a), a.spot != null ? a.spot : aimPos(a), Vec3.ZERO, a.radius, loop, 0);
        if (a.big) {
            bigRelease(a);
            if (!a.animated) anim(u.entity, animations(a.move));
            return;
        }
        if (u.boss()) {
            int clip = a.move.moveType() == ZaMoves.MOVE_RANGED || a.placement == MoveAction.Placement.FLYING
                    || a.placement == MoveAction.Placement.LINE ? BOSS_RANGED_CLIP : BOSS_ATTACK_CLIP;
            a.attackEnd = Math.max(a.attackEnd, tick - a.winds + clip);
        }
        MegaFightSounds.play(level, u.centre(), MegaFightSounds.release(a.move, u.boss()),
                u.boss() ? SoundSource.HOSTILE : SoundSource.NEUTRAL, u.boss() ? MegaFightSounds.BOSS_VOLUME : MegaFightSounds.MOVE_VOLUME,
                1f);
        if (a.sure) u.sureUntil = 0;
        if (a.plus) u.focusUntil = 0;
        if (u.status == ZaDamage.PARALYSIS && random.nextInt(4) == 0 || SpecialMoves.bides(a) && a.took <= 0) {
            anim(u.entity, List.of("recoil", "hurt"));
            a.shotsLeft = 0;
            if (a.look != null) {
                a.timelineAt = 0;
                fx(MegaFightNet.FX_STOP, a.move, u.entity.getId(), -1, u.entity.position(), Vec3.ZERO, 0, 0, 0);
            }
            return;
        }
        if (!a.animated && a.look == null) anim(u.entity, animations(a.move));
        if (a.alone == 0) {
            bodyAnim(u, a.move.status() ? MegaFightAnims.STATUS
                    : physicalLook(a) ? MegaFightAnims.RELEASE_PHYSICAL : MegaFightAnims.RELEASE_SPECIAL);
        }
        if (u.owner != null && u.owner.megaEvolved == null) addMega(u.owner, a.move.megaGain());
        if (PROTECT_MOVES.contains(a.move.id())) {
            int ticks = Math.max(PROTECT_MIN, loop);
            u.protectedUntil = tick + ticks;
            cue(MegaFightNet.CUE_PROTECT, u.entity.getId(), u.centre(), PROTECT_RGB, ticks);
        }
        ZaMoves.More more = a.move.more();
        boolean pays = more.cost() <= 0 || u.hp > u.maxHp * more.cost();
        if (a.move.status() && pays) {
            for (ZaMoves.Rank r : a.move.ranks()) {
                if (!a.move.ranksOnUser(r) || !roll(r.chance())) continue;
                u.addStage(r.stat() == 0 ? 1 + random.nextInt(5) : r.stat(), r.value(), tick, effectSeconds(a.move));
            }
            if (more.cost() > 0) deal(u, u.maxHp * more.cost(), null);
            if (!more.aimed()) {
                mend(u, u.maxHp * more.heal());
                if (more.cure()) u.status = 0;
                special.used(u, a);
            }
        }
        if (a.lunge) {
            ZaMoves.Attack attack = a.move.attacks().isEmpty() ? DEFAULT_ATTACK : a.move.attacks().getFirst();
            ZaMoves.Bullet bullet = attack.bullets().isEmpty() ? DEFAULT_ATTACK.bullets().getFirst() : attack.bullets().getFirst();
            Shot ride = new Shot(a, attack, bullet, u.entity.position().add(0, 0.5, 0), Vec3.ZERO, tick + lunge + 2, a.radius);
            ride.rider = u;
            if (u.boss()) {
                ride.setsOff = ride.pos;
                ride.until += RUSH_SEEN;
            }
            shots.add(ride);
            if (u.boss()) {
                fx(MegaFightNet.FX_SHOT, a, ride.id, ride.pos,
                        a.aim == null ? Vec3.ZERO : a.aim.scale(Math.max(0.5, a.lineLength) / (lunge + 2)), a.radius, lunge + 2, 0);
            }
            a.shotsLeft = 0;
            return;
        }
        boolean shoots = !a.move.status() || hasTargetEffects(a.move);
        if (!shoots && a.target != null && !a.zaFull) MoveFx.impact(a.move.id(), u.entity, a.target.entity, true);
        int n = shoots
                ? Math.max(1,
                        a.move.shotsMin()
                                + (a.move.shotsMax() > a.move.shotsMin() ? random.nextInt(a.move.shotsMax() - a.move.shotsMin() + 1) : 0))
                : 0;
        if (!u.boss() && n > 0 && !a.move.status()) watched.add(a);
        a.fired = n;
        a.shotsLeft = n;
        a.gap = n > 1 ? a.look != null ? Math.max(1, (int) Math.round(a.look.every() * 20)) : Math.max(2, loop / n) : 0;
        if (a.look != null) a.attackEnd = Math.max(a.attackEnd, tick + lunge + n * a.gap + SETTLES);
        a.nextShot = tick + lunge;
        while (a.shotsLeft > 0 && tick >= a.nextShot) {
            fire(a);
            a.shotsLeft--;
            a.nextShot += Math.max(1, a.gap);
        }
    }

    private static boolean rushes(MoveAction a) {
        return !a.big && (a.move.origin() == 2 || a.zaFull && a.placement == MoveAction.Placement.AT_TARGET && ridden(a.move) > 0);
    }

    private static double ridden(ZaMoves.Move move) {
        if (move.origin() != 0) return 0;
        double far = 0;
        for (ZaMoves.Attack t : move.attacks()) {
            for (ZaMoves.Bullet b : t.bullets()) {
                if (b.velocity() <= 0 && b.homing() <= 0 && b.attackerSize()) far = Math.max(far, b.distance());
            }
        }
        return far;
    }

    private double rushReach(MoveAction a) {
        Combatant u = a.user;
        Vec3 to = a.spot != null ? a.spot : aimPos(a);
        return Math.hypot(to.x - u.entity.getX(), to.z - u.entity.getZ()) - u.halfWidth() - aimHalf(a) - LUNGE_SHORT;
    }

    private static int rushTicks(MoveAction a, double reach) {
        return reach < 0.5 ? 0
                : Mth.clamp((int) Math.ceil(reach / LUNGE_SPEED), 2,
                        Math.max(LUNGE_MAX_TICKS, (int) Math.ceil(ridden(a.move) / LUNGE_SPEED)));
    }

    private int lunge(MoveAction a) {
        Combatant u = a.user;
        Vec3 to = a.spot != null ? a.spot : aimPos(a);
        Vec3 flat = new Vec3(to.x - u.entity.getX(), 0, to.z - u.entity.getZ());
        double reach = rushReach(a);
        int ticks = rushTicks(a, reach);
        if (ticks == 0) return 0;
        u.push(flat, reach, ticks, tick);
        if (!u.boss()) {
            a.dest = ground(level, u.entity.position().add(flat.normalize().scale(reach)), u.entity.getY());
            a.destUntil = tick + ticks;
        }
        fx(MegaFightNet.FX_DASH, a, fxTargetId(a), to, Vec3.ZERO, 0, ticks, 0);
        return ticks;
    }

    private int bossLunge(MoveAction a) {
        Combatant u = a.user;
        Vec3 dir = a.aim == null ? u.forward() : new Vec3(a.aim.x, 0, a.aim.z).normalize();
        Vec3 to = lungesTo(a, dir);
        double travel = lungeReach(a, to);
        int ticks = lungeTicks(travel);
        if (ticks == 0) return 0;
        u.push(dir, travel, ticks, tick);
        fx(MegaFightNet.FX_DASH, a, fxTargetId(a), to, Vec3.ZERO, 0, ticks, 0);
        return ticks;
    }

    private static Vec3 lungesTo(MoveAction a, Vec3 dir) {
        return a.spot == null ? a.user.entity.position().add(dir.scale(4)) : a.spot;
    }

    private static double lungeReach(MoveAction a, Vec3 to) {
        Combatant u = a.user;
        return Mth.clamp(Math.hypot(to.x - u.entity.getX(), to.z - u.entity.getZ()) - u.halfWidth() * 0.3, 0,
                BOSS_LUNGE_REACH + u.halfWidth());
    }

    private static int lungeTicks(double travel) {
        return travel < 0.5 ? 0 : Mth.clamp((int) Math.ceil(travel / BOSS_LUNGE_SPEED), 3, BOSS_LUNGE_MAX_TICKS);
    }

    private static double effectSeconds(ZaMoves.Move move) {
        return move.effectTime() > 0 ? move.effectTime() : DEFAULT_EFFECT;
    }

    private boolean roll(int chance) {
        return chance <= 0 || chance >= 100 || random.nextInt(100) < chance;
    }

    static List<String> animations(ZaMoves.Move move) {
        String name = move.id();
        String kind = move.status() ? "status" : move.physical() ? "physical" : "special";
        List<String> names = new ArrayList<>();
        names.add(name);
        try {
            ActionEffectTimeline timeline = MoveFx.playing(name, null);
            if (timeline == null) timeline = MoveFx.own(name, null);
            if (timeline != null) {
                for (ActionEffectKeyframe keyframe : timeline.getTimeline()) {
                    if (!(keyframe instanceof AnimationActionEffectKeyframe animation)) continue;
                    for (String entry : animation.getAnimation()) {
                        String resolved = entry.equals("q.move.name") ? name : entry.equals("q.move.damage_category") ? kind : entry;
                        if (!resolved.startsWith("q.") && !names.contains(resolved)) names.add(resolved);
                    }
                    break;
                }
            }
        } catch (RuntimeException | LinkageError ignored) {
        }
        if (!names.contains(kind)) names.add(kind);
        if (!names.contains("physical")) names.add("physical");
        return names;
    }

    private static Vec3 spawnPoint(Combatant u, Vec3 dir) {
        Vec3 right = new Vec3(-dir.z, 0, dir.x);
        ZaMoves.Move m = u.action == null ? null : u.action.move;
        Vec3 off = m == null ? Vec3.ZERO : right.scale(m.offX()).add(0, m.offY(), 0).add(dir.scale(m.offZ()));
        return u.centre().add(dir.scale(u.halfWidth() + 0.2)).add(off);
    }

    private void fire(MoveAction a) {
        if (a.look != null) {
            strike(a);
            return;
        }
        List<ZaMoves.Attack> attacks = a.move.attacks().isEmpty() ? List.of(DEFAULT_ATTACK) : a.move.attacks();
        boolean blast = !a.big && !a.marked() && a.placement == MoveAction.Placement.FLYING && BLASTS.contains(a.move.id());
        Shot thrown = null;
        if (a.blastHit != null) sendBlast(a);
        if (!a.big && a.placement == MoveAction.Placement.LINE) {
            ZaMoves.Attack beam = beamOf(a.move);
            for (ZaMoves.Attack attack : attacks) {
                if (attack == beam || isBeam(attack)) spawnShot(a, attack, attack.bullets().getFirst());
            }
            if (beam == DEFAULT_ATTACK && !attacks.contains(beam)) spawnShot(a, beam, beam.bullets().getFirst());
            return;
        }
        for (ZaMoves.Attack attack : attacks) {
            List<ZaMoves.Bullet> bullets = attack.bullets().isEmpty() ? DEFAULT_ATTACK.bullets() : attack.bullets();
            for (ZaMoves.Bullet bullet : bullets) {
                if (!a.big && carrier(a.user.boss(), a.move, bullet)) continue;
                if (a.blastHit != null && bullet.velocity() <= 0) continue;
                if (thrown != null && bullet.velocity() <= 0) {
                    thrown.landing.add(new Shot.Landing(attack, bullet));
                    continue;
                }
                spawnShot(a, attack, bullet);
                if (a.big) return;
                if (blast && thrown == null && bullet.velocity() > 0) thrown = shots.getLast();
            }
        }
    }

    private void spawnShot(MoveAction a, ZaMoves.Attack attack, ZaMoves.Bullet bullet) {
        Combatant u = a.user;
        if (bullet.shape() != 0 && LOGGED.add("shape " + bullet.shape())) {
            RaidDenPlus.LOGGER.info("Mega fight: hit shape type {} (first seen on {}) is treated as a sphere", bullet.shape(), a.move.id());
        }
        double r = a.big ? a.radius : bulletRadius(a, bullet);
        long until = tick + Math.max(1, Math.round(bullet.seconds() * 20));
        Vec3 target = aimPos(a);
        Vec3 flat = new Vec3(target.x - u.entity.getX(), 0, target.z - u.entity.getZ());
        Vec3 dir = flat.lengthSqr() < 1.0E-4 ? u.forward() : flat.normalize();
        Shot shot;
        if (a.placement == MoveAction.Placement.LINE && !a.big) {
            spawnLine(a, attack, bullet, dir);
            return;
        }
        if (bullet.velocity() > 0 && !a.big && falls(a.move)) {
            Vec3 from = (a.marked() && a.spot != null ? a.spot : target).add(0, a.move.offY(), 0);
            double speed = bullet.velocity() / 20.0;
            shot = new Shot(a, attack, bullet, from, new Vec3(0, -speed, 0), tick + (long) Math.ceil(a.move.offY() / speed) + 1, r);
            shot.pierce = a.marked();
            fx(MegaFightNet.FX_SHOT, a, shot.id, from, shot.velocity, r, (int) (shot.until - tick), 0);
        } else if (bullet.velocity() > 0 && !a.big && a.marked()) {
            shot = bossThrow(a, attack, bullet, r, dir);
            fx(MegaFightNet.FX_SHOT, a, shot.id, shot.pos, shot.velocity, r, (int) (shot.until - tick), 0);
        } else if (bullet.velocity() > 0 && !a.big) {
            Vec3 from = spawnPoint(u, dir);
            Vec3 aim = aimCentre(a).subtract(from).normalize();
            double gap = aimCentre(a).distanceTo(from) + 2;
            if (ranged(a) && gap <= zaReach(a) + u.halfWidth() + 2 * aimHalf(a) + 6)
                until = Math.max(until, tick + (long) Math.ceil(gap / (bullet.velocity() / 20.0)));
            shot = new Shot(a, attack, bullet, from, aim.scale(bullet.velocity() / 20.0), until, r);
            if (bullet.homing() > 0) shot.homing = a.target;
            fx(MegaFightNet.FX_SHOT, a, shot.id, from, shot.velocity, r, (int) (until - tick), 0);
        } else {
            MoveAction.Placement p = a.big ? MoveAction.Placement.AROUND_USER
                    : a.placement == MoveAction.Placement.FLYING ? MoveAction.Placement.AT_TARGET : a.placement;
            Vec3 pos = switch (p) {
                case AT_TARGET -> a.marked() && a.spot != null ? a.spot.add(0, 0.5, 0)
                        : bullet.homing() > 0 || a.spot == null || a.placement == MoveAction.Placement.FLYING ? aimCentre(a) : struck(a);
                case AROUND_USER -> u.entity.position().add(0, 0.5, 0);
                default -> a.marked() && a.spot != null ? a.spot.add(0, 0.5, 0)
                        : u.entity.position().add((a.aim != null ? a.aim : dir).scale(u.halfWidth() + r * 0.6)).add(0, 0.5, 0);
            };
            shot = new Shot(a, attack, bullet, pos, Vec3.ZERO, until, r);
            if (!a.big && attack.hitInterval() > 0 && attack.hitInterval() < bullet.seconds()) {
                shot.repeatEvery = (int) Math.round(attack.hitInterval() * 20);
                shot.lingers = true;
            }
            fx(MegaFightNet.FX_SHOT, a, shot.id, pos, Vec3.ZERO, r, (int) (until - tick), area(a, p, r) ? MegaFightNet.FX_AREA : 0);
        }
        shots.add(shot);
    }

    private Vec3 struck(MoveAction a) {
        Vec3 at = new Vec3(a.spot.x, aimCentre(a).y, a.spot.z);
        if (!a.move.physical() || a.move.moveType() != ZaMoves.MOVE_RUN_IN || a.placed || comesUp(a)) return at;
        Vec3 u = a.user.entity.position();
        Vec3 back = new Vec3(u.x - at.x, 0, u.z - at.z);
        double far = back.length();
        return far < 1.0E-3 ? at : at.add(back.scale(Math.min(aimHalf(a), far) / far));
    }

    private boolean reaches(MoveAction a) {
        if (ward != null || boss.gone || untouchable()) return a.landed > 0;
        ZaMoves.Attack attack = a.move.attacks().isEmpty() ? DEFAULT_ATTACK : a.move.attacks().getFirst();
        ZaMoves.Bullet bullet = attack.bullets().isEmpty() ? DEFAULT_ATTACK.bullets().getFirst() : attack.bullets().getFirst();
        while (a.landed < a.fired && boss.alive() && !over) {
            int was = a.landed;
            a.lastHit.remove(boss);
            land(new Shot(a, attack, bullet, boss.centre(), Vec3.ZERO, tick, a.radius), boss);
            if (a.landed == was) break;
        }
        return true;
    }

    private void tickMisses() {
        if (watched.isEmpty()) return;
        for (Iterator<MoveAction> it = watched.iterator(); it.hasNext();) {
            MoveAction a = it.next();
            if ((!a.sure || a.landed >= a.fired) && (!a.impacted.isEmpty() || !a.trainersHit.isEmpty())) {
                it.remove();
                continue;
            }
            if (a.shotsLeft > 0 && a.user.action == a) continue;
            boolean flying = false;
            for (Shot s : shots) {
                if (s.action == a) flying = true;
            }
            if (flying) continue;
            it.remove();
            if (!boss.alive() || a.shotsLeft > 0) continue;
            if (a.sure && reaches(a)) {
                if (over) return;
                continue;
            }
            log(a.user, Component.translatable("raid_den_plus.megafight.log.missed", a.user.pokemon.getDisplayName(false)), null);
            RaidDenPlus.LOGGER.debug("Mega fight: {}'s {} missed ({}); the boss is {} blocks off", a.user.pokemon.getSpecies().getName(),
                    a.move.id(),
                    a.unlucky ? "by its own chance, " + a.move.hitChance() + "%"
                            : String.format(Locale.ROOT, "nearest %.1f blocks from it", a.closest),
                    String.format(Locale.ROOT, "%.1f", aimEdge(a)));
        }
    }

    private double shotReach(MoveAction a, @Nullable ZaMoves.Bullet b) {
        double own = b == null ? 0 : b.velocity() * b.seconds();
        double half = a.user.halfWidth();
        return Mth.clamp(Math.max(own, Math.max(BOSS_SHOT_MIN, half + aimEdge(a) + 2 * aimHalf(a) + LINE_BEYOND)), 1, BOSS_SHOT_MAX + half);
    }

    private Shot bossThrow(MoveAction a, ZaMoves.Attack attack, ZaMoves.Bullet bullet, double r, Vec3 dir) {
        Combatant u = a.user;
        Vec3 aim = a.aim != null ? a.aim : dir;
        Vec3 flat = new Vec3(aim.x, 0, aim.z);
        flat = flat.lengthSqr() < 1.0E-6 ? dir : flat.normalize();
        double front = u.halfWidth() + 0.2;
        Vec3 from = (a.spot != null ? a.spot : u.entity.position()).add(flat.scale(front)).add(0, BOSS_SHOT_HEIGHT, 0);
        double flight = Math.max(1, (a.lineLength > 0 ? a.lineLength : shotReach(a, bullet)) - front);
        double speed = Math.max(bullet.velocity() / 20.0, flight / BOSS_SHOT_SWEEP);
        Shot shot = new Shot(a, attack, bullet, from, aim.scale(speed), tick + Math.max(1, (long) Math.ceil(flight / speed)), r);
        shot.pierce = true;
        return shot;
    }

    private void spawnLine(MoveAction a, ZaMoves.Attack attack, ZaMoves.Bullet bullet, Vec3 dir) {
        Combatant u = a.user;
        Vec3 along = a.aim != null ? new Vec3(a.aim.x, 0, a.aim.z).normalize() : dir;
        double length = a.lineLength > 0 ? a.lineLength : lineLength(a);
        double r = Math.max(LINE_MIN_RADIUS, a.look != null ? a.radius : bulletRadius(a, bullet));
        int ticks = bullet.velocity() >= BEAM_SPEED || bullet.velocity() <= 0 ? LINE_BEAM_TICKS
                : Mth.clamp((int) Math.ceil(length / (bullet.velocity() / 20.0)), LINE_STREAM_MIN, LINE_STREAM_MAX);
        int stays = LINE_LINGER;
        boolean rolls = RollingWave.MOVES.contains(a.move.id());
        if (rolls) {
            ticks = (int) Math.ceil(RollingWave.time(length) * 20);
            stays = 0;
        }
        Vec3 mouth = spawnPoint(u, along);
        if (u.boss()) mouth = new Vec3(mouth.x, u.entity.getY() + BOSS_SHOT_HEIGHT, mouth.z);
        Vec3 from = rolls ? new Vec3(mouth.x, u.entity.getY(), mouth.z) : u.entity.position().add(along.scale(u.halfWidth() * LINE_FRONT));
        Shot shot = new Shot(a, attack, bullet, from, Vec3.ZERO, tick + ticks + stays, r);
        shot.line = true;
        shot.rolls = rolls;
        shot.pierce = a.marked();
        shot.dir = along;
        shot.fullLength = length;
        shot.lineStart = tick;
        shot.lineTicks = ticks;
        shot.grow(tick);
        shots.add(shot);
        fx(MegaFightNet.FX_SHOT, a, shot.id, mouth, along.scale(length / (ticks + stays)), r, ticks + stays, 0);
    }

    private void tickShots() {
        tickTurns();
        List<Shot> landed = new ArrayList<>();
        List<Runnable> born = new ArrayList<>();
        for (Iterator<Shot> it = shots.iterator(); it.hasNext();) {
            if (over) return;
            Shot s = it.next();
            if (tick > s.until || s.spent) {
                it.remove();
                if (!s.landing.isEmpty()) landed.add(s);
                continue;
            }
            if (tick < s.starts) continue;
            if (s.def != null && s.def.grows() != 1) {
                s.radius = s.first * Mth.lerp(Mth.clamp((tick - s.born) / Math.max(1, s.def.over() * 20), 0, 1), 1, s.def.grows());
            }
            if (tick >= s.childAt) {
                ZaBosses.Def child = ZaBosses.def(s.def.child());
                s.childAt = tick + Math.max(1, Math.round(s.def.every() * 20));
                if (s.childAt > s.until) s.childAt = Long.MAX_VALUE;
                Vec3 at = s.pos;
                Vec3 way = s.velocity;
                if (s.fellAt != null) {
                    Vec3 stands = s.fellAt;
                    born.add(() -> helpers.icicle(stands));
                }
                if (cells && child != null && child.hurts()) burst(s.pos, MegaFightSounds.release(s.action.move, true));
                if (child != null) {
                    born.add(() -> shoot(s.action, child, at, at, way.lengthSqr() < 1.0E-6 ? boss.forward() : way.normalize(), false));
                }
            }
            if (tick == s.starts && s.action.blastHit != null && !s.quiet) showBlast(s);
            if (s.def != null && s.def.special() != null) {
                if (s.def.special().rains()) rain(s, born);
                if (s.def.special().traces()) {
                    trace(s, born);
                    if (over) return;
                    continue;
                }
            }
            if (s.flies) {
                if (s.homing != null && s.homing.alive()) {
                    double speed = s.velocity.length();
                    Vec3 want = (ward != null && s.homing == boss ? ward.centre() : s.homing.centre()).subtract(s.pos)
                            .normalize()
                            .scale(speed);
                    s.velocity = s.velocity.lerp(want, Math.min(1, s.bullet.homing())).normalize().scale(speed);
                }
                Vec3 to = s.pos.add(s.velocity);
                HitResult wall = level
                        .clip(new ClipContext(s.pos, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, s.action.user.entity));
                boolean blocked = wall.getType() != HitResult.Type.MISS;
                if (blocked) to = wall.getLocation();
                Vec3 stands = solids.isEmpty() ? null : solids.meets(s.pos, to);
                if (stands != null) {
                    blocked = true;
                    to = stands;
                }
                Vec3 from = s.pos;
                int steps = Math.max(2, (int) Math.ceil(from.distanceTo(to) / Shot.STEP));
                for (int i = 1; i <= steps && !s.spent; i++) {
                    s.pos = from.lerp(to, i / (double) steps);
                    landOn(s);
                }
                if (s.spent || blocked) {
                    fx(MegaFightNet.FX_SHOT_END, s.action, s.id, s.pos, Vec3.ZERO, 0, 0, s.spent ? 0 : MegaFightNet.FX_AREA);
                    if (over) return;
                    ZaBosses.Def lands = s.def == null || !blocked ? null : ZaBosses.def(s.def.land());
                    Vec3 at = s.pos;
                    if (lands != null) born.add(() -> shoot(s.action, lands, at, at, boss.forward(), false));
                    it.remove();
                    if (!s.landing.isEmpty()) landed.add(s);
                }
                continue;
            }
            if (s.rider != null) s.pos = s.rider.entity.position().add(s.ahead).add(0, 0.5, 0);
            s.grow(tick);
            if (s.setsOff != null) {
                s.was.addLast(s.pos);
                if (s.was.size() <= RUSH_SEEN) continue;
                Vec3 from = s.setsOff;
                Vec3 to = s.was.removeFirst();
                if (from.distanceToSqr(to) < 0.01) continue;
                for (int i = 1; i < 4 && !over; i++) {
                    s.pos = from.lerp(to, i / 4.0);
                    landOn(s);
                }
                if (over) return;
                s.pos = to;
                s.setsOff = to;
            }
            landOn(s);
            if (over) return;
            if (s.rolls && s.spent) {
                fx(MegaFightNet.FX_SHOT_END, s.action, s.id, s.pos.add(s.dir.scale(s.length)), Vec3.ZERO, 0, 0, 0);
                it.remove();
            }
        }
        for (Shot s : landed) {
            blast(s);
        }
        for (Runnable b : born) {
            b.run();
        }
    }

    private void blast(Shot thrown) {
        MoveAction a = thrown.action;
        if (BLAST_HITS_TOO.contains(a.move.id())) a.lastHit.clear();
        for (Shot.Landing l : thrown.landing) {
            double r = bulletRadius(a, l.bullet());
            long until = tick + Math.max(1, Math.round(l.bullet().seconds() * 20));
            Shot shot = new Shot(a, l.attack(), l.bullet(), thrown.pos, Vec3.ZERO, until, r);
            shots.add(shot);
            fx(MegaFightNet.FX_SHOT, a, shot.id, shot.pos, Vec3.ZERO, r, (int) (until - tick),
                    area(a, MoveAction.Placement.AT_TARGET, r) ? MegaFightNet.FX_AREA : 0);
        }
    }

    private void landOn(Shot s) {
        Combatant user = s.action.user;
        if (s.def != null && !s.def.hurts()) return;
        List<Combatant> enemies = new ArrayList<>();
        if (s.action.turned()) {
            landOnTrainers(s, List.of(s.action.trainer));
            return;
        }
        if (user.boss()) {
            for (Fighter f : fighters.values()) {
                if (f.here && f.active() != null) enemies.add(f.active());
            }
        } else {
            for (Combatant h : helpers.bodies()) {
                if (s.touches(h.box())) {
                    fx(MegaFightNet.FX_HIT, s.action, h.entity.getId(), h.centre(), Vec3.ZERO, s.action.move.power(), 0, 0);
                    helpers.beaten(h);
                    if ((s.flies || s.rolls) && !s.pierce) {
                        s.spent = true;
                        return;
                    }
                }
            }
            helpers.breakRocks(s);
            if (ward != null && SpecialMoves.through(s.action)) {
                if (!s.touches(ward.box) || !s.hit.add(boss) || !boss.alive()) return;
                land(s, boss);
                return;
            }
            if (ward != null) {
                hitWard(s);
                return;
            }
            if (boss.alive() && !boss.gone && !untouchable()) enemies.add(boss);
        }
        for (Combatant enemy : enemies) {
            if (!user.boss()) {
                s.action.closest = Math.min(s.action.closest, Math.sqrt(enemy.box().distanceToSqr(s.pos)) - s.radius);
            }
            if (s.def != null && (s.def.touches() & 1) == 0 || s.action.move.num() == BLIZZARD && user == boss && covered(enemy.centre()))
                continue;
            if (!s.touches(enemy.box()) || !s.due(enemy.entity.getUUID(), tick) || s.repeatEvery <= 0 && s.hit.contains(enemy)) continue;
            s.hit.add(enemy);
            s.hits++;
            if (special.misses(s, enemy)) continue;
            if (enemy == boss && !special.lifted() && !s.action.sure && evaded(s)) {
                s.homing = null;
                continue;
            }
            land(s, enemy);
            if (over || (s.flies || s.rolls) && !s.pierce) {
                s.spent = true;
                return;
            }
        }
        if (user.boss() && !s.spares) landOnTrainers(s, List.copyOf(fighters.values()));
    }

    private boolean evaded(Shot s) {
        if (act != null && act.evades(s)) return true;
        for (BossAct each : beside) {
            if (each.evades(s)) return true;
        }
        return false;
    }

    private void landOnTrainers(Shot s, List<Fighter> who) {
        for (Fighter f : who) {
            if (s.action.turned() && s.action.trainersHit.contains(f.id)) continue;
            if (!open(f) || (s.repeatEvery <= 0 || s.lingers) && (s.hitTrainers.contains(f.id) || s.def == null && s.action.trainersHit.contains(f.id))
                    || s.def != null && tick - f.lastHurt < STAGED_MERCY || tick < f.invulnerableUntil + s.grace || f.untouched(tick))
                continue;
            ServerPlayer p = player(f);
            if (s.def != null && (s.def.touches() & 2) == 0
                    || p != null && s.action.move.num() == BLIZZARD && covered(p.position().add(0, 1, 0)))
                continue;
            if (p == null || !s.touches(p.getBoundingBox()) || !s.due(f.id, tick)) continue;
            if (s.action.user.boss() && special.guards(s, p.position())) continue;
            s.hitTrainers.add(f.id);
            s.hits++;
            s.action.trainersHit.add(f.id);
            pays(s.action);
            hitTrainer(s, f, p);
            if (over || (s.flies || s.rolls) && !s.pierce) {
                s.spent = true;
                return;
            }
        }
    }

    private void hitWard(Shot s) {
        BossWard w = ward;
        MoveAction a = s.action;
        s.action.closest = Math.min(s.action.closest, Math.sqrt(w.box.distanceToSqr(s.pos)) - s.radius);
        if (a.move.status() || !s.touches(w.box) || !s.due(w.id, tick) || s.repeatEvery <= 0 && !s.hitTrainers.add(w.id)) return;
        a.impacted.add(boss);
        a.landed++;
        Vec3 at = new Vec3(Mth.clamp(s.pos.x, w.box.minX, w.box.maxX), Mth.clamp(s.pos.y, w.box.minY + 0.5, w.box.maxY),
                Mth.clamp(s.pos.z, w.box.minZ, w.box.maxZ));
        fx(MegaFightNet.FX_HIT, a, -1, at, Vec3.ZERO, a.move.power(), 0, 0);
        MegaFightSounds.play(level, at, MegaFightSounds.impact(a.move, true), SoundSource.PLAYERS, MegaFightSounds.HIT_VOLUME, 1f);
        if (s.flies || s.rolls) s.spent = true;
        w.hp -= hits(a, boss).damage() * a.damageScale;
        if (w.hp > 0) {
            helpers.worn(w);
            return;
        }
        ward = null;
        bigDamage = 0;
        helpers.broken(w);
        endShot(w.shot);
        gustOver();
        MegaFightSounds.play(level, w.centre(), MegaFightSounds.BOSS_STUN, SoundSource.HOSTILE, MegaFightSounds.BOSS_VOLUME, 1f);
        orbs.drop(boss, ORB_MAX, tick, random);
        RaidDenPlus.LOGGER.debug("Mega fight {}: what guards it is broken", tick);
    }

    private void endShot(int id) {
        for (Shot s : shots) {
            if (s.id == id && !s.spent) {
                s.spent = true;
                fx(MegaFightNet.FX_SHOT_END, s.action, s.id, s.pos, Vec3.ZERO, 0, 0, 0);
            }
        }
    }

    private void land(Shot s, Combatant victim) {
        MoveAction a = s.action;
        ZaMoves.Move m = a.move;
        Combatant u = a.user;
        Long last = a.lastHit.get(victim);
        if (victim == boss) a.landed++;
        if (last != null && s.def == null && tick - last < Math.round(s.attack.hitInterval() / 1.5)) return;
        a.lastHit.put(victim, tick);
        if (tick < victim.safeUntil) return;
        if (!u.boss() && !special.lifted() && !a.sure && !roll(m.hitChance())) {
            a.unlucky = true;
            return;
        }
        if (tick < victim.protectedUntil) {
            cue(MegaFightNet.CUE_BLOCKED, victim.entity.getId(), victim.centre(), PROTECT_RGB, 6);
            MegaFightSounds.play(level, victim.centre(), MegaFightSounds.HIT_BLOCKED, SoundSource.NEUTRAL, MegaFightSounds.HIT_VOLUME, 1f);
            if (a.impacted.add(victim)) {
                log(victim, Component.translatable("raid_den_plus.megafight.log.protected", victim.pokemon.getDisplayName(false)), null);
            }
            return;
        }
        boolean first = a.impacted.add(victim);
        RaidDenPlus.LOGGER.debug("Mega fight {}: {} hits {}", tick, m.id(), victim.pokemon.getSpecies().getName());
        if (first && !a.zaFull) MoveFx.impact(m.id(), u.entity, victim.entity, a.impacted.size() == 1);
        if (!m.status()) {
            ZaDamage.Hit h = hits(a, victim);
            double damage = SpecialMoves.bides(a) ? h.damage()
                    : h.damage() * (victim == boss && tick < (m.physical() ? reflectUntil : lightUntil) ? SCREEN : 1) * a.damageScale
                            * a.hurts * special.softens(victim, m) * (victim.boss() && victim.stunned(tick) ? STUN_DAMAGE : 1);
            if (victim == boss && u.owner != null) {
                damage *= u.owner.ails.share(tick);
                if (act != null && !goesThrough(a)) damage = act.taken(s, u, damage);
                for (BossAct each : beside) {
                    if (damage >= 0) damage = each.taken(s, u, damage);
                }
                if (damage < 0) return;
            }
            if (special.takes(victim, damage)) return;
            impact(s, u, victim, h, first, damage);
            throughShield = goesThrough(a);
            deal(victim, damage, u);
            throughShield = false;
            if (over) return;
            if (m.more().drain() > 0) mend(u, damage * m.more().drain());
            if (m.more().recoil() > 0 && !u.boss() && u.alive()) {
                deal(u, damage * m.more().recoil(), null);
                RaidDenPlus.LOGGER.debug("Mega fight {}: {} takes {} HP of recoil, {} left", tick, u.pokemon.getSpecies().getName(),
                        Math.round(damage * m.more().recoil()), Math.round(u.hp));
            }
            if (over) return;
            if (first && victim.boss() && !u.boss() && random.nextDouble() < ORB_CHANCE) {
                orbs.drop(boss, ORB_MIN + random.nextInt(ORB_MAX - ORB_MIN + 1), tick, random);
                MegaFightSounds.play(level, boss.centre(), MegaFightSounds.ORB_DROP, SoundSource.NEUTRAL, MegaFightSounds.HIT_VOLUME, 1f);
            }
        }
        pays(a);
        if (m.status() && victim.doll > 0 && u.boss()) return;
        if (!victim.alive() || s.soft || m.status() && victim == boss && act != null && act.unmoved()) return;
        if (!first && ZaMoves.added(m.id())) return;
        if (m.more().aimed()) {
            if (!special.lands(u, victim, m)) return;
            mend(u, u.maxHp * m.more().heal());
        } else if (m.status() && victim == boss && u.owner != null) {
            special.touch(u, m);
        }
        if (special.safe(victim)) return;
        if (m.sickId() >= ZaDamage.PARALYSIS && m.sickId() <= ZaDamage.POISON) {
            if (m.sickChance() > 0 && random.nextInt(100) < m.sickChance()) {
                double seconds = Math.max(1, m.sickCont()) * SICK_SECONDS;
                if (victim.setStatus(m.sickId(), tick, seconds) && LOGGED.add("sick " + m.sickId())) {
                    RaidDenPlus.LOGGER.info("Mega fight: status {} lasts sickCont x {} s ({} s from {})", m.sickId(), SICK_SECONDS, seconds,
                            m.id());
                }
            }
        } else if (m.sickId() != 0 && !SpecialMoves.touches(m.id()) && LOGGED.add("sick " + m.sickId())) {
            RaidDenPlus.LOGGER.info("Mega fight: status id {} (from {}) does nothing here", m.sickId(), m.id());
        }
        for (ZaMoves.Rank r : m.ranks()) {
            if (!roll(r.chance())) continue;
            if (!m.ranksOnUser(r) && r.value() < 0 && special.misted(victim)) continue;
            if (!m.ranksOnUser(r)) {
                victim.addStage(r.stat(), r.value(), tick, effectSeconds(m));
            } else if (!m.status()) {
                u.addStage(r.stat(), r.value(), tick, effectSeconds(m));
            }
        }
    }

    private void impact(Shot s, Combatant u, Combatant victim, ZaDamage.Hit h, boolean first, double damage) {
        AABB box = victim.box();
        Vec3 at = s.line ? victim.centre()
                : new Vec3(Mth.clamp(s.pos.x, box.minX, box.maxX), Mth.clamp(s.pos.y, box.minY + box.getYsize() * 0.25, box.maxY),
                        Mth.clamp(s.pos.z, box.minZ, box.maxZ));
        boolean big = h.step() > 0 || h.critical();
        int stop = s.grace == 0 && !s.soft && (first || s.repeatEvery <= 0) && (h.step() > 0 || h.critical()) ? HIT_STOP : 0;
        MegaFightNet.Hit shown = new MegaFightNet.Hit(victim.entity.getId(), u.entity.getId(), (float) at.x, (float) at.y, (float) at.z,
                h.step(), h.critical(), big ? HIT_STOP_SHOWN_BIG : HIT_STOP_SHOWN, (float) damage,
                (float) (damage / Math.max(1, victim.maxHp)));
        for (ServerPlayer p : players()) {
            if (ServerPlayNetworking.canSend(p, MegaFightNet.Hit.TYPE)) ServerPlayNetworking.send(p, shown);
        }
        fx(MegaFightNet.FX_HIT, s.action, victim.entity.getId(), at, Vec3.ZERO, s.action.move.power(), s.soft ? MegaFightNet.HIT_SOFT : 0,
                (h.critical() ? MegaFightNet.FX_CRIT : 0) | (h.step() > 0 ? MegaFightNet.FX_SUPER : 0));
        MegaFightSounds.play(level, victim.centre(), MegaFightSounds.hit(h.step()), SoundSource.NEUTRAL, MegaFightSounds.HIT_VOLUME, 1f);
        MegaFightSounds.play(level, at, MegaFightSounds.impact(s.action.move, u.boss()),
                u.boss() ? SoundSource.HOSTILE : SoundSource.NEUTRAL, MegaFightSounds.HIT_VOLUME, 1f);
        if (victim.boss()) {
            MegaFightSounds.play(level, at, MegaFightSounds.BOSS_HIT, SoundSource.NEUTRAL, MegaFightSounds.BOSS_HIT_VOLUME, 1f);
        }
        MegaFightSounds.play(level, victim.centre(), big ? MegaFightSounds.HIT_LAYER_BIG : MegaFightSounds.HIT_LAYER, SoundSource.NEUTRAL,
                MegaFightSounds.HIT_LAYER_VOLUME, 0.8f + random.nextFloat() * 0.2f);
        if (h.critical()) {
            MegaFightSounds.play(level, victim.centre(), MegaFightSounds.HIT_CRITICAL, SoundSource.NEUTRAL, MegaFightSounds.HIT_VOLUME, 1f);
        }
        boolean hard = big || damage >= victim.maxHp * FLINCH_SHARE;
        boolean free = !s.soft && (victim.action == null || victim.action.phase == MoveAction.Phase.APPROACH
                || hard && victim.boss() && victim.action.phase == MoveAction.Phase.CHARGE && !victim.action.big);
        if (free) anim(victim.entity, List.of("recoil", "hurt"));
        Vec3 away = s.flies ? s.velocity : s.line ? s.dir : victim.entity.position().subtract(u.entity.position());
        if (victim.boss()) {
            boolean busy = victim.action != null && victim.action.phase != MoveAction.Phase.APPROACH;
            if (stunStage == 0 && !busy) victim.push(away, BOSS_STAGGER, 2, tick);
        } else if (!s.soft) {
            victim.push(away, PARTNER_KNOCKBACK * (s.action.big ? 2 : 1), KNOCKBACK_TICKS, tick);
        }
        if (stop > 0) {
            freeze(u, stop);
            freeze(victim, stop);
        }
        if (!first) return;
        Component name = victim.pokemon.getDisplayName(false);
        if (h.step() > 0) {
            log(victim, Component.translatable("raid_den_plus.megafight.log.super_effective", name), null);
        } else if (h.step() < 0) {
            log(victim, Component.translatable("raid_den_plus.megafight.log.not_very_effective", name), null);
        }
        if (h.critical()) log(victim, Component.translatable("raid_den_plus.megafight.log.critical", name), null);
    }

    private static final int KNOCKS_OUT = 999;

    private void hitTrainer(Shot s, Fighter f, ServerPlayer p) {
        MoveAction a = s.action;
        if (a.move.status() && s.trainer <= 0) return;
        double damage = devNoTrainerDamage ? 0
                : s.trainer > 0 ? s.trainer
                        : s.def != null && s.def.trainer() > 0 ? s.def.trainer()
                                : s.starts > 0 && s.attack.playerDamage() > 0 ? s.attack.playerDamage()
                                        : s.line && beamOf(a.move).playerDamage() > 0 ? beamOf(a.move).playerDamage()
                                                : a.move.playerDamage() > 0 && (s.def == null || a.move.playerDamage() < KNOCKS_OUT)
                                                        ? a.move.playerDamage()
                                                        : ZaDamage.trainerHit(a.move.power(), bossTotal);
        if (a.turned()) {
            damage = devNoTrainerDamage ? 0 : Mth.clamp(damage, TURNED_LEAST, TURNED_MOST);
        } else if (a.user != boss) {
            damage *= BossHelpers.SHARE;
        }
        damage *= a.hurts;
        f.trainerHp = Math.max(0, f.trainerHp - damage);
        f.lastHurt = tick;
        RaidDenPlus.LOGGER.debug("Mega fight {}: {} hits {}, {} health left", tick, a.move.id(), f.name.getString(), f.trainerHp);
        Vec3 at = p.position().add(0, p.getBbHeight() * 0.6, 0);
        MegaFightNet.Hit shown = new MegaFightNet.Hit(p.getId(), a.user.entity.getId(), (float) at.x, (float) at.y, (float) at.z, 0, false,
                0, (float) damage, (float) (damage / Fighter.TRAINER_MAX));
        for (ServerPlayer each : players()) {
            if (ServerPlayNetworking.canSend(each, MegaFightNet.Hit.TYPE)) ServerPlayNetworking.send(each, shown);
            if (!s.soft) each.connection.send(new ClientboundHurtAnimationPacket(p));
        }
        fx(MegaFightNet.FX_HIT, a, p.getId(), at, Vec3.ZERO, a.move.power(), s.soft ? MegaFightNet.HIT_SOFT : 0, MegaFightNet.FX_TRAINER);
        MegaFightSounds.play(level, at, MegaFightSounds.TRAINER_HIT, SoundSource.PLAYERS, MegaFightSounds.HIT_VOLUME, 1f);
        MegaFightSounds.play(level, at, MegaFightSounds.impact(a.move, true), SoundSource.HOSTILE, MegaFightSounds.HIT_VOLUME, 1f);
        if (!s.soft) {
            Vec3 from = s.flies ? p.position().subtract(s.velocity)
                    : s.rider != null ? s.rider.entity.position() : s.starts > 0 ? s.pos : a.user.entity.position();
            Vec3 away = new Vec3(p.getX() - from.x, 0, p.getZ() - from.z);
            away = away.lengthSqr() < 1.0E-4 ? a.user.forward() : away.normalize();
            Vec3 out = p.position().subtract(wallCentre).multiply(1, 0, 1);
            double far = out.length();
            double over = far < 0.1 ? 0 : away.dot(out) / far;
            if (over > 0 && far > wallRadius - PUSH_ROOM) away = away.subtract(out.scale(over / far));
            double push = TRAINER_KNOCKBACK * s.pushes;
            p.setDeltaMovement(away.x * push, TRAINER_LIFT * s.pushes, away.z * push);
            p.connection.send(new ClientboundSetEntityMotionPacket(p));
        }
        if (f.trainerHp <= 0) fall(f, p);
    }

    private void fall(Fighter f, ServerPlayer p) {
        f.trainerHp = 0;
        f.fallen = true;
        f.out = true;
        cue(MegaFightNet.CUE_DOWN, p.getId(), p.position(), 0, 0);
        Combatant c = f.partner;
        f.fellWith = c != null ? c.pokemon.getUuid() : f.recalled;
        if (c != null && f.fainting != c) {
            c.action = null;
            boolean midway = revertMega(f, c.pokemon);
            if (!c.entity.isRemoved()) {
                MegaFightSounds.play(level, c.centre(), MegaFightSounds.RECALL, SoundSource.PLAYERS, 1f, 1f);
                if (midway) {
                    c.pokemon.recall();
                } else {
                    c.entity.recallWithAnimation();
                }
            }
            f.partner = null;
        }
        MegaFightSounds.play(level, p.position(), MegaFightSounds.TRAINER_FALL, SoundSource.PLAYERS, 1.5f, 1f);
        logLine(Component.translatable("raid_den_plus.megafight.log.fell", f.name), false, null);
    }

    boolean canRise(Fighter f, ServerPlayer p) {
        return boss.alive() && f.fainting == null && firstHealthy(f, Cobblemon.INSTANCE.getStorage().getParty(p)) != null;
    }

    void rise(Fighter f, ServerPlayer p) {
        f.fallen = false;
        f.out = false;
        f.helped = false;
        f.risen = 0;
        f.trainerHp = Math.min(f.most, Fighter.TRAINER_MAX * Revive.SHARE);
        f.lastHurt = tick;
        f.raisedUntil = tick + Revive.SAFE;
        f.recalled = null;
        cue(MegaFightNet.CUE_UP, p.getId(), p.position(), 0, 0);
        MegaFightSounds.play(level, p.position(), CobblemonSounds.ITEM_USE, SoundSource.PLAYERS, 1f, 1f);
        logLine(Component.translatable("raid_den_plus.megafight.log.revived", f.name), false, null);
        PlayerPartyStore party = Cobblemon.INSTANCE.getStorage().getParty(p);
        Pokemon next = f.fellWith == null ? null : member(party, f.fellWith);
        if (next == null || next.getCurrentHealth() <= 0 || f.fainted.contains(next.getUuid())) next = firstHealthy(f, party);
        if (next != null) sendOut(f, p, next, false);
        RaidDenPlus.LOGGER.debug("Mega fight {}: {} is helped up, {} health", tick, f.name.getString(), f.trainerHp);
    }

    void freeze(Combatant c, int ticks) {
        if (c.boss() && fighters.size() > 1) {
            if (tick < bossStopAt) return;
            bossStopAt = tick + BOSS_STOP_EVERY;
        }
        long until = tick + ticks;
        if (until <= c.frozenUntil) return;
        long add = until - Math.max(tick, c.frozenUntil);
        c.frozenUntil = until;
        c.holdSlide(add, tick);
        for (Shot s : shots) {
            if (s.rider == c) s.until += add;
        }
        MoveAction a = c.action;
        if (a == null) return;
        a.phaseAt += add;
        a.nextShot += add;
        a.attackEnd += add;
    }

    private boolean throughShield;

    private boolean goesThrough(MoveAction a) {
        return SpecialMoves.through(a) && (ward != null || act instanceof ProtectAct);
    }

    private ZaDamage.Hit hits(MoveAction a, Combatant victim) {
        if (SpecialMoves.bides(a)) return new ZaDamage.Hit((int) Math.max(1, Math.round(a.took * 2)), false, 0);
        return ZaDamage.hit(a.user, victim, a.move, a.plus || a.user.plus(), victim.boss() && bossMega, random);
    }

    private void pays(MoveAction a) {
        if (a.paid) return;
        a.paid = true;
        for (ZaMoves.Rank r : a.move.more().own()) {
            if (a.user.alive() && roll(r.chance())) a.user.addStage(r.stat(), r.value(), tick, effectSeconds(a.move));
        }
    }

    void mend(Combatant c, double amount) {
        if (amount <= 0 || !c.alive() || c.boss()) return;
        double had = c.hp;
        c.hp = Math.min(c.maxHp, c.hp + amount);
        c.pokemon.setCurrentHealth((int) Math.ceil(c.hp));
        RaidDenPlus.LOGGER.debug("Mega fight {}: {} gets {} HP back, {} of {}", tick, c.pokemon.getSpecies().getName(),
                Math.round(c.hp - had), Math.round(c.hp), Math.round(c.maxHp));
    }

    private void deal(Combatant victim, double amount, @Nullable Combatant attacker) {
        if (devNoTrainerDamage && !victim.boss()) amount = 0;
        if (victim.boss() && (changedAt > 0 || tick < refillUntil)) return;
        victim.hp = Math.max(tick < victim.enduresUntil ? Math.min(1, victim.hp) : 0, victim.hp - amount);
        for (ServerPlayer p : players()) {
            p.connection.send(new ClientboundHurtAnimationPacket(victim.entity));
        }
        if (victim.boss()) {
            if (attacker != null && attacker.owner != null) attacker.owner.dealt(tick, amount);
            if (victim.hp <= 0) {
                if (changes) {
                    startChange();
                } else {
                    win();
                }
                return;
            }
            if (check != null && !throughShield) {
                bigDamage += amount;
                if (bigDamage >= victim.maxHp * checkNeeds) passed();
            }
            wear(amount);
            if (cells) return;
            if (stunStage != 0) {
                heatPending |= phase < PHASES.length && victim.hp <= victim.maxHp * PHASES[phase];
            } else {
                while (phase < PHASES.length && victim.hp <= victim.maxHp * PHASES[phase]) {
                    heatUp();
                }
            }
            return;
        }
        victim.pokemon.setCurrentHealth((int) Math.max(1, Math.ceil(victim.hp)));
        if (victim.action != null) victim.action.took += amount;
        if (victim.hp <= 0 && victim.owner != null) faint(victim.owner, victim);
    }

    private double shareIn() {
        int in = 0;
        for (Fighter f : fighters.values()) {
            if (!f.out) in++;
        }
        return Mth.clamp(in / (double) started, 1.0 / started, 1);
    }

    private void wear(double amount) {
        if (stunStage != 0 || tick < staggerUntil || act != null) return;
        if (!wearing) {
            if (tick < wearAgain) return;
            wearing = true;
            worn = 0;
        }
        worn += amount;
        if (boss.aloft || worn < boss.maxHp * health.stagger()[wear - 1] * shareIn()) return;
        worn = 0;
        boolean falls = health.down().contains(wear);
        RaidDenPlus.LOGGER.debug("Mega fight {}: worn down ({}), it {}", tick, wear, falls ? "is knocked down" : "staggers");
        wear = wear == 8 ? 4 : wear == 9 ? random.nextInt(10) < 3 ? 10 : random.nextInt(7) < 3 ? 1 : 2 : wear == 10 ? 1 : wear + 1;
        if (falls) {
            stun();
        } else {
            stagger();
        }
    }

    void pullDown() {
        if (!boss.aloft || act != null || stunStage != 0 || untouchable()) return;
        stagger();
        boss.aloft = false;
    }

    void pins() {
        chasing = false;
        MoveAction a = boss.action;
        if (act == null && acting == null && a != null && a.stage == null && a.lunge && a.phase == MoveAction.Phase.CHARGE)
            cancel(boss, false);
    }

    void lasts(MoveAction a, int id, Vec3 at, Vec3 way, double radius, int ticks) {
        fx(MegaFightNet.FX_LAST, a.move, a.user.entity.getId(), id, at, way, radius, ticks, 0);
    }

    void gives(Combatant c) {
        if (c.owner != null && c.owner.partner == c && c.owner.fainting == null) faint(c.owner, c);
    }

    private static @Nullable Pokemon revivable(Fighter f, PlayerPartyStore party) {
        for (int i = 0; i < 6; i++) {
            Pokemon each = party.get(i);
            if (each != null && (each.getCurrentHealth() <= 0 || f.fainted.contains(each.getUuid()))
                    && (f.fainting == null || f.fainting.pokemon != each) && !LevelCap.above(each))
                return each;
        }
        return null;
    }

    void revives(Fighter f) {
        ServerPlayer p = player(f);
        Pokemon back = p == null || f.revived ? null : revivable(f, Cobblemon.INSTANCE.getStorage().getParty(p));
        if (back == null) return;
        f.revived = true;
        f.fainted.remove(back.getUuid());
        back.setCurrentHealth(Math.max(1, back.getMaxHealth() / 2));
    }

    private boolean hasFor(Fighter f, ZaMoves.Move z) {
        boolean wish = z.id().equals("healingwish");
        if (!wish && !z.id().equals("revivalblessing")) return true;
        ServerPlayer p = player(f);
        if (p == null) return false;
        PlayerPartyStore party = Cobblemon.INSTANCE.getStorage().getParty(p);
        return wish ? healthy(f, party) > 1 : !f.revived && revivable(f, party) != null;
    }

    boolean liftable() {
        return act == null && stunStage == 0 && !boss.aloft && !boss.gone && !untouchable();
    }

    void shows(int cue, Combatant c, int rgb, int ticks) {
        cue(cue, c.entity.getId(), c.centre(), rgb, ticks);
    }

    void stumbles(double amount) {
        cancel(boss, false);
        anim(boss.entity, List.of("recoil", "hurt"));
        RaidDenPlus.LOGGER.debug("Mega fight {}: the boss hurts itself in its confusion", tick);
        deal(boss, amount, null);
    }

    void saps(double amount) {
        if (untouchable()) return;
        RaidDenPlus.LOGGER.debug("Mega fight {}: the boss is sapped of {} HP", tick, Math.round(amount));
        deal(boss, amount, null);
    }

    boolean costs(Combatant c, double share) {
        if (c.hp <= c.maxHp * share) return false;
        deal(c, c.maxHp * share, null);
        return true;
    }

    boolean over() {
        return over;
    }

    boolean varied() {
        return bossMoves.size() > 2;
    }

    void home(Combatant c) {
        ServerPlayer p = c.owner == null ? null : online(c.owner);
        if (p == null) return;
        Vec3 to = restSpot(p, Vec3.directionFromRotation(0, p.getYRot()), c.halfWidth());
        c.stopSlide();
        c.entity.teleportTo(to.x, floor(to), to.z);
    }

    void lured(Combatant c) {
        if (boss.action != null || act != null) return;
        bossAim = new Aim(c, null);
        bossPlan = null;
    }

    private void stagger() {
        cancel(boss, false);
        if (brain != null) brain.reset();
        comeBack();
        boss.stopSlide();
        bossPlan = null;
        chasing = false;
        staggerUntil = tick + STAGGER_TICKS;
        bossNextPick = staggerUntil;
        bodyAnim(boss, MegaFightAnims.FLINCH);
        orbs.drop(boss, STAGGER_ORBS, tick, random);
        MegaFightSounds.play(level, boss.centre(), MegaFightSounds.ORB_DROP, SoundSource.NEUTRAL, MegaFightSounds.HIT_VOLUME, 1f);
    }

    private void wearing(String at) {
        if (at.equals("stop")) {
            wearing = false;
            wearAgain = tick + WEAR_SHUT;
            return;
        }
        if (wearing) return;
        wearing = true;
        worn = 0;
        wear = Mth.clamp(Integer.parseInt(at), 1, 10);
    }

    private void faint(Fighter f, Combatant c) {
        c.hp = 0;
        c.action = null;
        c.velocity = Vec3.ZERO;
        f.fainting = c;
        f.faintGoneAt = tick + FAINT_TICKS;
        f.fainted.add(c.pokemon.getUuid());
        anim(c.entity, List.of("faint"));
        log(c, Component.translatable("raid_den_plus.megafight.log.fainted", c.pokemon.getDisplayName(false)), null);
    }

    private void faintGone(Fighter f, ServerPlayer p) {
        putAway(f);
        if (!f.out && firstHealthy(f, Cobblemon.INSTANCE.getStorage().getParty(p)) == null) {
            f.out = true;
            logLine(Component.translatable("raid_den_plus.megafight.all_fainted"), false, p);
        }
    }

    private void putAway(Fighter f) {
        Combatant c = f.fainting;
        f.fainting = null;
        f.partner = null;
        if (c != null) {
            revertMega(f, c.pokemon);
            Pokemon pokemon = c.pokemon;
            MegaFightSounds.play(level, c.centre(), MegaFightSounds.RECALL, SoundSource.PLAYERS, 1f, 1f);
            pokemon.recall();
            ((PokemonHealthAccessor) (Object) pokemon).raid_den_plus$setHealthField(0);
            pokemon.setFaintedTimer(Cobblemon.INSTANCE.getConfig().getDefaultFaintTimer());
            pokemon.onChange(new HealthUpdatePacket(() -> pokemon, 0));
        }
    }

    private void tickBoss() {
        refill();
        tickBeside();
        if (over) return;
        if (changedAt > 0) {
            tickChange();
            return;
        }
        if (boss.frozen(tick)) return;
        if (stunStage != 0) {
            tickStun();
            return;
        }
        if (act != null) {
            BossAct on = act;
            if (ticks(on) && act == on) actOver();
            return;
        }
        if (boss.action != null && (boss.stopped() || special.lifted()) && boss.action.phase != MoveAction.Phase.ATTACK)
            cancel(boss, false);
        if (boss.action != null) {
            tickAction(boss);
            return;
        }
        if (boss.sliding(tick)) {
            boss.physics(0, 0, tick);
            return;
        }
        if (lostAt >= 0 || special.lifted()) {
            boss.stand(null, BOSS_ACCEL, tick);
            return;
        }
        if (!hidden()) {
            for (int i = 0; i < atDone.length; i++) {
                if (!file.at().get(i).due(boss.hp / boss.maxHp, tick / 20.0, atDone[i])) continue;
                atDone[i]++;
                startAct(file.at().get(i).act());
                return;
            }
        }
        if (brain != null) {
            tickBrain(brain);
            return;
        }
        if (bossAim == null || !valid(bossAim)) {
            bossAim = pickAim();
            bossPlan = null;
        }
        if (boss.stopped() || bossAim == null) {
            boss.stand(bossAim == null ? null : spot(bossAim), BOSS_ACCEL, tick);
            return;
        }
        boolean hidden = hidden();
        if (tick >= bossNextPick && !hidden && actDue() instanceof BossActs.Entry due) {
            startAct(due);
            return;
        }
        if ((bigPending || tick >= bigNext) && tick >= bossNextPick && !hidden && bigMove() != null) {
            startBig();
            return;
        }
        if (bossPlan == null || special.bars(bossPlan) || !ready(bossPlan) || !usable(bossPlan, bossAim)) bossPlan = pickMove(bossAim);
        Vec3 at = spot(bossAim);
        float bearing = boss.yawTo(at);
        if (bossPlan == null && tick >= bossNextPick + BOSS_IDLE) bossPlan = pickMove(bossAim, true);
        boolean facing = Float.isNaN(bearing) || Math.abs(Mth.wrapDegrees(bearing - boss.entity.getYRot())) <= BOSS_FACE_ARC;
        if (tick >= bossNextPick && bossPlan != null && facing) {
            ZaMoves.Move move = bossPlan;
            Aim aim = bossAim;
            bossPlan = null;
            bossAim = null;
            chasing = false;
            startMove(boss, move, -1, aim.pokemon, aim.trainer);
            special.began(move, "", false);
            if (aim.trainer != null) lastTrainerAim = tick;
            wentFor(aim, move);
            bossCooldowns.put(move.id(), tick + Math.round(move.recast() * 20 * BOSS_RECAST_SCALE));
            bossNextPick = Long.MAX_VALUE;
            tickAction(boss);
            if (boss.action == null) bossNextPick = tick + BOSS_FILLER_MIN;
            return;
        }
        closeIn(at);
    }

    private @Nullable Aim pickAim() {
        if (special.lure() instanceof Combatant c) return new Aim(c, null);
        Fighter focus = pickFocus();
        if (focus == null) return null;
        Combatant c = focus.active();
        boolean trainerDue = tick - lastTrainerAim >= BOSS_TRAINER_GAP;
        if (player(focus) != null && (c == null || trainerDue || random.nextDouble() < BOSS_TRAINER_CHANCE)) return new Aim(null, focus);
        return c == null ? null : new Aim(c, null);
    }

    @Nullable
    Fighter pickFocus() {
        List<Fighter> in = new ArrayList<>();
        for (Fighter f : fighters.values()) {
            if (open(f) && player(f) != null) in.add(f);
        }
        if (in.size() < 2) return in.isEmpty() ? null : in.getFirst();
        double[] dealt = new double[in.size()];
        double[] weight = new double[in.size()];
        double most = 0;
        double near = Double.MAX_VALUE;
        double total = 0;
        int nearest = 0;
        for (int i = 0; i < dealt.length; i++) {
            Fighter f = in.get(i);
            most = Math.max(most, dealt[i] = f.recentDamage(tick));
            double d = player(f).distanceToSqr(boss.entity);
            if (f.active() != null) d = Math.min(d, f.active().entity.distanceToSqr(boss.entity));
            if (d < near) {
                near = d;
                nearest = i;
            }
        }
        for (int i = 0; i < dealt.length; i++) {
            Fighter f = in.get(i);
            float yaw = boss.yawTo(player(f).position());
            boolean front = Float.isNaN(yaw) || Math.abs(Mth.wrapDegrees(yaw - boss.entity.getYRot())) <= AIM_FRONT_ARC;
            weight[i] = (1 + AIM_WAIT * f.passedOver) * (1 + (most > 0 ? AIM_DAMAGE * dealt[i] / most : i == nearest ? AIM_NEAR : 0))
                    * (front ? 1 + AIM_FRONT : 1);
            total += weight[i];
        }
        double pick = random.nextDouble() * total;
        for (int i = 0; i < weight.length; i++) {
            if ((pick -= weight[i]) < 0) return in.get(i);
        }
        return in.getLast();
    }

    private void wentFor(Aim aim, ZaMoves.Move move) {
        Fighter at = aim.trainer != null ? aim.trainer : aim.pokemon == null ? null : aim.pokemon.owner;
        if (at != null && RaidDenPlus.LOGGER.isDebugEnabled()) {
            RaidDenPlus.LOGGER.debug("Mega fight {}: the boss uses {} on {}{}", tick, move.id(), at.name.getString(),
                    aim.trainer != null ? "" : "'s " + aim.pokemon.pokemon.getSpecies().getName());
        }
        for (Fighter f : fighters.values()) {
            f.passedOver = f == at ? 0 : f.passedOver + 1;
        }
    }

    private boolean usable(ZaMoves.Move move, Aim aim) {
        MoveAction probe = new MoveAction(boss, move, -1, aim.pokemon, aim.trainer, tick, placement(true, move));
        probe.radius = radius(probe);
        return inReach(probe) || lungeable(probe);
    }

    private void closeIn(Vec3 target) {
        Vec3 at = boss.entity.position();
        double edge = Math.hypot(target.x - at.x, target.z - at.z) - boss.halfWidth();
        double stop = bossPlan == null && tick >= bossNextPick ? BOSS_CHASE_NEAR : BOSS_CHASE_STOP;
        if (!chasing && (bossPlan == null || edge > BOSS_CHASE_FROM) && edge > stop) chasing = true;
        if (chasing && edge <= stop) chasing = false;
        if (chasing && !special.pinned()) {
            bossRun(target);
            return;
        }
        boss.stand(target, BOSS_ACCEL, tick);
    }

    private void bossRun(Vec3 goal) {
        Vec3 at = boss.entity.position();
        Vec3 to = new Vec3(goal.x - at.x, 0, goal.z - at.z);
        double dist = to.length();
        if (dist < 0.3) {
            boss.stand(null, BOSS_ACCEL, tick);
            return;
        }
        double speed = Math.min(dist, BOSS_RUN * (brain != null && tick < runUntil ? Math.max(1, runSpeed) : 1));
        List<Combatant> obstacles = new ArrayList<>();
        for (Fighter f : fighters.values()) {
            if (f.active() != null) obstacles.add(f.active());
        }
        Vec3 want = avoid(at, to.scale(speed / dist), boss.halfWidth(), obstacles, 3 + boss.halfWidth());
        for (Fighter f : fighters.values()) {
            ServerPlayer p = player(f);
            if (p != null) {
                want = want.add(aside(at, want.normalize(), boss.halfWidth(), p.position(), 0.3, 3 + boss.halfWidth()).scale(speed));
            }
        }
        if (boss.blocked(tick)) {
            Vec3 step = boss.pathStep(goal, tick);
            if (step != null) want = step.scale(speed);
        }
        float left = boss.turnToYaw((float) (Mth.atan2(want.z, want.x) * Mth.RAD_TO_DEG) - 90f, BOSS_TURN_MOVING / BOSS_TURN);
        double align = Math.max(0, Math.cos(Math.toRadians(left)));
        Vec3 stride = boss.forward().scale(want.length() * align * align);
        if (!clearOf(at.add(stride.scale(2)))) stride = Vec3.ZERO;
        boss.steer(stride, BOSS_ACCEL, at.add(boss.forward().scale(4)), tick);
    }

    private boolean clearOf(Vec3 spot) {
        AABB box = boss.box()
                .move(spot.x - boss.entity.getX(), spot.y - boss.entity.getY(), spot.z - boss.entity.getZ())
                .inflate(0.1, 0, 0.1);
        for (Fighter f : fighters.values()) {
            Combatant c = f.active();
            if (c != null && box.intersects(c.box())) return false;
            ServerPlayer p = player(f);
            if (p != null && box.intersects(p.getBoundingBox())) return false;
        }
        return true;
    }

    private boolean ready(ZaMoves.Move move) {
        Long until = bossCooldowns.get(move.id());
        return (until == null || until <= tick) && !special.bars(move);
    }

    private static final int STAGE_GAP = 16;
    private static final int RUN_LONGEST = 80;
    private static final int ROAR_TICKS = 26;
    private static final int STEP_TICKS = 12;
    private static final int MARKS_SENT = 24;
    private static final int STAGED_MERCY = 24;
    private static final int DARK_FIELD = 2399;
    private static final double SWELLS = 0.5;
    private static final double STEP_BLOCKS = 3.5;
    private static final double RAY_MIN = 0.6;
    private static final double RAY_SIGN = 0.2;

    private void tickBrain(BossBrain mind) {
        if (bossAim == null || !valid(bossAim)) {
            bossAim = pickAim();
            if (bossAim == null) {
                mind.reset();
                comeBack();
            }
        }
        if (bossAim == null) {
            boss.stand(null, BOSS_ACCEL, tick);
            return;
        }
        if (tick < runUntil && special.pinned()) runUntil = 0;
        if (tick < runUntil) {
            Vec3 goal = runTo != null ? runTo : spot(bossAim);
            if (Math.hypot(goal.x - boss.entity.getX(), goal.z - boss.entity.getZ()) - (runTo != null ? 0 : boss.halfWidth()) > runKeep
                    && !boss.aloft) {
                bossRun(goal);
                return;
            }
            runUntil = 0;
        }
        if (special.again() instanceof ZaMoves.Move again) {
            BrainBody body = new BrainBody();
            if (!body.busy() && body.move(again.num(), special.where())) return;
        }
        mind.tick(tick);
        if (over || boss.action != null || tick < runUntil) return;
        boss.stand(boss.aloft ? null : spot(bossAim), BOSS_ACCEL, tick);
    }

    private final class BrainBody implements BossBrain.Body {
        @Override
        public boolean busy() {
            return over || boss.action != null || tick < bossNextPick || tick < runUntil || boss.sliding(tick);
        }

        @Override
        public boolean state(String what) {
            if (what.startsWith("tag:")) return bossTag(what.substring(4));
            return what.equals("rogue") || what.equals("started") || what.equals("after_stun") && afterStun;
        }

        @Override
        public @Nullable Boolean tag(String tag) {
            if (tag.startsWith("MegaWazaFalse")) return !bigPending && tick < bigNext;
            if (tag.startsWith("WazaMultiFalse")) return null;
            if (tag.startsWith("MultiTagCount"))
                return (bossArena.equals(BEEDRILL) ? helpers.kinds() : helpers.count()) == tag.charAt(tag.length() - 1) - '0';
            if (tag.startsWith("Poke")) return tag.substring(4).equals(bossArena);
            return switch (tag) {
                case "Heat2_Performed" -> phase >= 1;
                case "Heat2_Not_Performed" -> phase < 1;
                case "MultiHeatUp1" -> phase < 1;
                case "Mega_Not_Performed" -> !megaPerformed;
                case "HeatUp:HeatUp1" -> phase < 1;
                case "HeatUp:HeatUp2" -> phase >= 1;
                case "Uncontrollable", "BeforeClearMega" -> true;
                case "BosoMegaRekkuuza" -> bossArena.equals("0384");
                case "BosoRekkuuza" -> !bossArena.equals("0384");
                case "BosoMegaDaakurai" -> bossArena.equals("0491");
                case "BosoMegaAbusoruZ" -> bossKey.equals("absolz");
                case "Nyaonikusu_Single_Bullet" -> bossArena.equals("0678") ? null : true;
                case "BosoGensiGuraadon" -> bossArena.equals("0383");
                case "BosoGensiKaiooga" -> bossArena.equals("0382");
                case "AfterClearMega" -> false;
                case "Zigarude_10%" -> bossKey.equals(ZaBosses.CELLS_10);
                case "Zigarude_50%" -> bossKey.equals(ZaBosses.CELLS_50);
                case "Zigarude_100%" -> bossKey.equals(ZaBosses.COMPLETE);
                case "FollowerCoolTime" -> tick < callNext;
                case "Reflector_False" -> tick >= reflectUntil;
                case "Hikarinokabe_False" -> tick >= lightUntil;
                default -> null;
            };
        }

        @Override
        public double distance(String to) {
            Vec3 at = to.isEmpty() ? spot(bossAim) : arenaPoint("", to);
            double far = Math.hypot(at.x - boss.entity.getX(), at.z - boss.entity.getZ());
            return to.isEmpty() ? Math.max(0, far - boss.halfWidth()) : far;
        }

        @Override
        public boolean move(int waza, String at) {
            ZaMoves.Move move = ZaMoves.byNum(waza);
            if (move == null || bossAim == null) return false;
            Aim aim = bossAim;
            if (waza == DARK_FIELD) {
                startBig();
                return boss.action != null;
            }
            if (special.bars(move)) return false;
            ZaBosses.Stage stage = ZaBosses.stage(waza);
            if (waza == LIGHT_SCREEN) lightUntil = tick + SCREEN_TICKS;
            if (waza == REFLECT) reflectUntil = tick + SCREEN_TICKS;
            if (stage == null && move.status() && waza != LIGHT_SCREEN && waza != REFLECT && !usable(move, aim)) return false;
            startMove(boss, move, -1, aim.pokemon, aim.trainer);
            special.began(move, at, stage != null);
            if (aim.trainer != null) lastTrainerAim = tick;
            wentFor(aim, move);
            bossNextPick = Long.MAX_VALUE;
            if (stage != null) {
                bossNextPick = tick;
                windUp(boss.action);
                boss.action.stage = new BossStage(MegaFight.this, boss.action, stage, at);
                RaidDenPlus.LOGGER.debug("Mega fight {}: {} stages {} ({}){}", tick, boss.pokemon.getSpecies().getName(), move.id(), waza,
                        at.isEmpty() ? "" : " to " + at);
            } else {
                tickAction(boss);
                if (boss.action == null) bossNextPick = tick + BOSS_FILLER_MIN;
            }
            return true;
        }

        @Override
        public boolean anim(int id) {
            if (id == CALL_MORE && !bossArena.equals(BEEDRILL)) id = ROAR;
            switch (id) {
                case CALL_HELPERS, CALL_MORE -> {
                    bossRoars();
                    helpers.callOthers(phase >= 1);
                    callNext = tick + CALL_EVERY;
                    bossNextPick = tick + ROAR_TICKS;
                    return true;
                }
                case SPLIT -> {
                    bossRoars();
                    helpers.split(phase < 1 ? 2 : 4);
                    bossTag("BosoMega_Control_1A", true);
                    bossNextPick = tick + ROAR_TICKS;
                    return true;
                }
                case NEXT_ROUND -> {
                    bossTag("BosoMega_Control_1B", true);
                    return false;
                }
                case LAST_ROUND -> {
                    bossTag("BosoMega_Control_1C", true);
                    return false;
                }
                case ALL_STRIKE -> {
                    if (bossTag("BosoMega_Control_1C")) bossTag("all_attack", true);
                    return false;
                }
                case DROP_ROCKS -> {
                    bossRoars();
                    dropRocks();
                    bossNextPick = tick + ROAR_TICKS * 2;
                    return true;
                }
                case SHAKEN, DAZED -> {
                    bodyAnim(boss, id == DAZED ? MegaFightAnims.DOWN : MegaFightAnims.FLINCH);
                    bossNextPick = tick + (id == DAZED ? DAZED_TICKS : ROAR_TICKS);
                    return true;
                }
                default -> {
                }
            }
            if (id == ROAR || id >= 4000 && id < 4136) {
                bossRoars();
                bossNextPick = tick + ROAR_TICKS;
                return true;
            }
            if (id >= 230 && id < 300 && !boss.aloft && !special.pinned()) {
                Vec3 ahead = boss.forward();
                boss.push(new Vec3(-ahead.z, 0, ahead.x).scale(random.nextBoolean() ? 1 : -1), STEP_BLOCKS, STEP_TICKS, tick);
                return true;
            }
            return false;
        }

        @Override
        public boolean run(double keep, double speed) {
            return go(null, keep, speed);
        }

        @Override
        public boolean goTo(String point, double speed) {
            return go(arenaPoint("", point), 1, speed);
        }

        private boolean go(@Nullable Vec3 to, double keep, double speed) {
            if (boss.aloft || special.pinned()) return false;
            runTo = to;
            runKeep = Math.max(keep, to == null ? 1.5 : 1);
            runSpeed = speed;
            runUntil = tick + RUN_LONGEST;
            return true;
        }

        @Override
        public boolean pause(double seconds) {
            bossNextPick = tick + gap(Math.round(seconds * 20));
            return true;
        }

        @Override
        public void set(String tag) {
            switch (tag) {
                case "Mega_Performed" -> megaPerformed = true;
                case "Before_Bousou_stan" -> afterStun = false;
                case "all_attack_false" -> bossTag("all_attack", false);
                case "Tosshin_kizetsu_Out" -> bossTag("rush_stun", false);
                case "AimPlayer", "AimPlayerPartner", "AimAlliedPartner" -> {
                    if (special.lure() instanceof Combatant c) {
                        bossAim = new Aim(c, null);
                        return;
                    }
                    Fighter focus = pickFocus();
                    if (focus == null) return;
                    Combatant c = focus.active();
                    bossAim = tag.equals("AimPlayer") && player(focus) != null || c == null ? new Aim(null, focus) : new Aim(c, null);
                }
                default -> {
                    Matcher worn = WEAR.matcher(tag);
                    if (worn.matches()) {
                        wearing(worn.group(1));
                    } else {
                        bossTag(tag, true);
                    }
                }
            }
        }

        @Override
        public double random() {
            return random.nextDouble();
        }

        @Override
        public boolean keepsToPoints() {
            return cells;
        }
    }

    private static final int CHANGE_TICKS = 68;
    private static final int CHANGED_WAIT = 40;
    private static final int REFILL_WAIT = 14;
    private static final int REFILL_AFTER = 26;
    private static final int CELL_RGB = 0x5CF08A;
    private static final int CELLS_BIG_EVERY = 900;
    private static final int BIG_SAID = 300;
    static final String UNTOUCHABLE = "Invincible";
    private long refillFrom, refillUntil;
    private int formsDone;
    private long bigSaid = -BIG_SAID;
    private long burstAt = -1;

    private void burst(Vec3 at, SoundEvent sound) {
        if (burstAt == tick) return;
        burstAt = tick;
        MegaFightSounds.play(level, at, sound, SoundSource.HOSTILE, MegaFightSounds.BOSS_VOLUME, 1f);
    }

    boolean untouchable() {
        return changedAt > 0 || tick < refillUntil || bossTag(UNTOUCHABLE) || act != null && act.away();
    }

    private void startChange() {
        boss.hp = 1;
        cancel(boss, false);
        boss.aloft = false;
        boss.stopSlide();
        boss.clearEffects();
        if (brain != null) brain.reset();
        comeBack();
        for (Shot s : shots) {
            if (s.action.user == boss && !s.spent) {
                s.spent = true;
                fx(MegaFightNet.FX_SHOT_END, s.action, s.id, s.pos, Vec3.ZERO, 0, 0, 0);
            }
        }
        helpers.clear();
        check = null;
        stunStage = 0;
        boss.stunnedUntil = staggerUntil = 0;
        bossAim = null;
        bossPlan = null;
        chasing = false;
        runUntil = 0;
        bossNextPick = Long.MAX_VALUE;
        changedAt = tick + CHANGE_TICKS;
        refillFrom = tick + REFILL_WAIT;
        refillUntil = changedAt + REFILL_AFTER;
        cue(MegaFightNet.CUE_PROTECT, boss.entity.getId(), boss.centre(), CELL_RGB, (int) (refillUntil - tick));
        bodyAnim(boss, MegaFightAnims.DOWN);
        orbs.drop(boss, STUN_ORBS, tick, random);
        MegaFightSounds.play(level, boss.centre(), MegaFightSounds.BOSS_STUN, SoundSource.HOSTILE, MegaFightSounds.BOSS_VOLUME, 1f);
        String to = nextCells();
        try {
            Effect.getEffect("mega_showdown:zygarde_power_construct")
                    .applyEffects(boss.pokemon, part.isEmpty() ? List.of("percent_cells=" + to) : List.of(), Optional.empty(), null);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Mega Showdown couldn't show Zygarde changing its form", e);
        }
        log(boss, Component.translatable("raid_den_plus.megafight.log.cells", boss.pokemon.getDisplayName(false)), null);
        RaidDenPlus.LOGGER.debug("Mega fight {}: {} is beaten, {} is next", tick, bossKey, to);
    }

    private String nextCells() {
        return bossKey.equals(ZaBosses.CELLS_10) ? "50" : "complete";
    }

    private boolean sized;

    private void size(Pokemon pokemon) {
        pokemon.setScaleModifier(bossNormalScale);
        pokemon.setScaleModifier(bossNormalScale * bossScale(pokemon));
        boss.entity.refreshDimensions();
        sized = true;
    }

    private void refill() {
        if (refillUntil == 0 || tick < refillFrom) return;
        boss.hp = Math.max(1, boss.maxHp * Mth.clamp((tick - refillFrom) / (double) (refillUntil - refillFrom), 0, 1));
        if (tick >= refillUntil) refillUntil = 0;
    }

    private void tickChange() {
        boss.velocity = Vec3.ZERO;
        boss.physics(0, 0, tick);
        Pokemon pokemon = boss.pokemon;
        if (part.isEmpty() && !sized && !ZaBosses.key(pokemon).equals(bossKey)) size(pokemon);
        if (tick < changedAt) return;
        changedAt = 0;
        String to = nextCells();
        if (part.isEmpty()) {
            PokemonProperties.Companion.parse("percent_cells=" + to).apply(pokemon);
            size(pokemon);
            sized = false;
        } else {
            part = bossKey.equals(ZaBosses.CELLS_10) ? ZaBosses.CELLS_50 : ZaBosses.COMPLETE;
        }
        String key = part.isEmpty() ? ZaBosses.key(pokemon) : part;
        asItIs(bossMoves(pokemon, key));
        boss.gain = health.stats();
        boss.maxHp = mostHp(pokemon, key, health, started) * hpTimes;
        refill();
        formsDone++;
        changes = bossKey.equals(ZaBosses.CELLS_50);
        megaPerformed = afterStun = false;
        wearing = true;
        wear = 9;
        worn = 0;
        bigPending = false;
        bigNext = tick + BIG_FIRST;
        bossCooldowns.clear();
        bossNextPick = tick + CHANGED_WAIT;
        bodyAnim(boss, MegaFightAnims.GET_UP);
        MegaFightSounds.play(level, boss.centre(), MegaFightSounds.BOSS_ROAR, SoundSource.HOSTILE, MegaFightSounds.BOSS_VOLUME, 1f);
        RaidDenPlus.LOGGER.debug("Mega fight {}: Zygarde is now {} with {} HP, {} blocks tall, moves {}", tick, bossKey, (int) boss.maxHp,
                String.format(Locale.ROOT, "%.1f", boss.entity.getBbHeight()), bossMoves.stream().map(ZaMoves.Move::id).toList());
    }

    private void comeBack() {
        if (brain == null || !bossTag(UNTOUCHABLE)) return;
        brain.unset(UNTOUCHABLE);
        boss.aloft = false;
        if (boss.entity.position().subtract(wallCentre).horizontalDistance() > wallRadius) bossAt(boss, wallCentre);
    }

    List<Vec3> several(String point) {
        if (!point.startsWith("@")) return List.of();
        List<Vec3> out = new ArrayList<>();
        for (String p : ZaBosses.group(bossArena, point.substring(1))) {
            out.add(arenaPoint("", p));
        }
        return out;
    }

    double reach(MoveAction a, ZaBosses.Def def) {
        ZaBosses.Special own = def.special();
        if (own == null) return BossStage.widest(def) * (def.sized() ? sizeScale(a.user) : 1);
        if (own.band() != null) return def.radius() * metre();
        ZaBosses.Def drops = ZaBosses.def(own.rain());
        return drops == null ? BossStage.widest(def) : own.spread() * metre() + drops.radius() * sizeScale(a.user);
    }

    boolean cells() {
        return cells;
    }

    static Vec3 across(double[] way) {
        return MegaArena.spot(Vec3.ZERO, way[1], way[0]).normalize();
    }

    double half(ZaBosses.Def def) {
        return def.height() * metre() / 2;
    }

    private Vec3 traced(ZaBosses.Special own, double frame) {
        double[] p = own.end(frame);
        Vec3 at = MegaArena.spot(wallCentre, p[1] * metre(), p[0] * metre());
        return new Vec3(at.x, floor(at), at.z);
    }

    private void rain(Shot s, List<Runnable> born) {
        ZaBosses.Special own = s.def.special();
        ZaBosses.Def drop = ZaBosses.def(own.rain());
        while (drop != null && s.fell < own.rainAt().length && own.rainAt()[s.fell] <= (tick - s.born) * 1.5) {
            s.fell++;
            double wide = own.spread() * metre();
            Vec3 from = new Vec3(s.pos.x + (random.nextDouble() * 2 - 1) * wide, s.pos.y + own.high() * metre(),
                    s.pos.z + (random.nextDouble() * 2 - 1) * wide);
            born.add(() -> {
                Shot fell = shoot(s.action, drop, from, from, new Vec3(0, -1, 0), false);
                if (fell == null) return;
                fell.hit = s.hit;
                fell.hitTrainers = s.hitTrainers;
            });
        }
    }

    private void trace(Shot s, List<Runnable> born) {
        ZaBosses.Special own = s.def.special();
        ZaBosses.Def left = ZaBosses.def(own.trail());
        double frame = (tick - s.born) * 1.5;
        for (int i = 1; i <= 4 && !over; i++) {
            double now = frame - 1.5 + 1.5 * i / 4;
            s.rayTo = traced(own, now);
            landOn(s);
            if (i % 2 != 0 || left == null || now > own.trace()[own.trace().length - 1][0] + 0.75) continue;
            Vec3 at = s.rayTo;
            born.add(() -> shoot(s.action, left.lasting(Math.max(0.1, (own.until() - now) / 30)), at, at, boss.forward(), false));
        }
    }

    private static final int CALL_HELPERS = 3522;
    private static final int CALL_MORE = 4112;
    private static final int SPLIT = 4128;
    private static final int NEXT_ROUND = 4129;
    private static final int DROP_ROCKS = 4111;
    private static final int SHAKEN = 4114;
    private static final int DAZED = 4118;
    private static final int LIGHT_SCREEN = 113;
    private static final int REFLECT = 115;
    private static final int SCREEN_TICKS = 400;
    private static final int CALL_FIRST = 300;
    private static final int CALL_EVERY = 900;
    private static final int DAZED_TICKS = 90;
    static final int TAKE_DOWN = 2036;
    private static final int ROAR = 40;
    private static final String BEEDRILL = "0015";
    private static final int FUTURE_SIGHT = 2248;
    private static final double EYE = 4.4;
    private static final double LOW = 6;
    private static final int PILLAR = 4;
    private static final int BOX = 2;
    private static final int LAST_ROUND = 4130;
    private static final int ALL_STRIKE = 4119;
    private static final int BLIZZARD = 2059;
    private static final int LAVA_PLUME = 2436;
    private static final int ICICLE = 1222;
    private static final double SCREEN = 0.5;
    private static final double ROCK_BLAST = 4;
    private static final double RUSH_PAST = 7;
    private static final double LONG_BODY = 8;
    private static final int RUSH_SEEN = 4;
    private static final int ROCK_HURTS = 35;

    boolean helperMove(Combatant c, int waza, String at, @Nullable Combatant pokemon, @Nullable Fighter trainer) {
        ZaMoves.Move move = ZaMoves.byNum(waza);
        if (move == null || pokemon == null && trainer == null) return false;
        startMove(c, move, -1, pokemon, trainer);
        c.action.damageScale = BossHelpers.SHARE;
        ZaBosses.Stage stage = ZaBosses.stage(waza);
        if (stage != null) {
            windUp(c.action);
            c.action.stage = new BossStage(this, c.action, stage, at);
        }
        return true;
    }

    void stageMove(Combatant c, int waza, int charge, @Nullable Combatant pokemon, @Nullable Fighter trainer) {
        ZaMoves.Move move = ZaMoves.byNum(waza);
        if (move == null) return;
        if (waza == LIGHT_SCREEN) lightUntil = tick + SCREEN_TICKS;
        if (waza == REFLECT) reflectUntil = tick + SCREEN_TICKS;
        startMove(c, charge > 0 ? move.charged(charge) : move, -1, pokemon, trainer);
        ZaBosses.Stage stage = ZaBosses.stage(waza);
        if (stage == null) return;
        windUp(c.action);
        c.action.stage = new BossStage(this, c.action, stage, "");
    }

    void helperAction(Combatant c) {
        tickAction(c);
    }

    @Nullable
    Vec3 standing(Fighter f) {
        ServerPlayer p = open(f) ? player(f) : null;
        return p == null ? null : p.position();
    }

    @Nullable
    Fighter anyone() {
        List<Fighter> in = new ArrayList<>();
        for (Fighter f : fighters.values()) {
            if (standing(f) != null || f.active() != null) in.add(f);
        }
        return in.isEmpty() ? null : in.get(random.nextInt(in.size()));
    }

    Vec3 inside(Vec3 at, double half) {
        Vec3 out = new Vec3(at.x - wallCentre.x, 0, at.z - wallCentre.z);
        double most = Math.max(1, wallRadius - half - 0.5);
        if (out.length() > most) at = wallCentre.add(out.normalize().scale(most));
        return new Vec3(at.x, floor(at), at.z);
    }

    private void dropRocks() {
        String set = random.nextBoolean() ? "target_1_" : "target_2_";
        for (int i = 1; i <= 12; i++) {
            if (ZaBosses.point(bossArena, set + i) != null) helpers.rock(arenaPoint("", set + i));
        }
        bossTag("BombRockDeployed", helpers.hasRocks());
    }

    private static final int BEAM_SEEN = 2;
    private static final int METEOR_BLAST = 2619;

    double rushes(MoveAction a, Vec3 to) {
        Combatant u = a.user;
        Vec3 at = u.entity.position();
        Vec3 way = new Vec3(to.x - at.x, 0, to.z - at.z);
        double far = way.length();
        Vec3 dir = far < 0.1 ? u.forward() : way.scale(1 / far);
        double x = at.x - wallCentre.x;
        double z = at.z - wallCentre.z;
        double most = Math.max(1, wallRadius - u.halfWidth() - 0.5);
        double half = x * dir.x + z * dir.z;
        double edge = -half + Math.sqrt(Math.max(0, half * half - x * x - z * z + most * most));
        double ahead = ahead(a);
        return a.move.num() == TAKE_DOWN ? edge : Math.min(edge, ahead > 0 ? Math.max(1, far - ahead) : far + RUSH_PAST);
    }

    double ahead(MoveAction a) {
        PartnerPlace.Size size = PartnerPlace.size(a.user.entity);
        return a.move.num() != TAKE_DOWN && size.front() + size.back() > LONG_BODY ? size.front() : 0;
    }

    boolean rush(MoveAction a, ZaBosses.Def def, Vec3 to) {
        Combatant u = a.user;
        Vec3 at = u.entity.position();
        Vec3 way = new Vec3(to.x - at.x, 0, to.z - at.z);
        double far = way.length();
        double blocks = rushes(a, to);
        Vec3 dir = far < 0.1 ? u.forward() : way.scale(1 / far);
        if (blocks < 0.5) return false;
        int ticks = Math.max(4, (int) Math.ceil(blocks / Mth.clamp(def.speed() / 20, 1.0, 1.7)));
        u.push(dir, blocks, ticks, tick);
        double r = Math.max(def.radius(), u.halfWidth() + 0.3);
        ZaMoves.Bullet bullet = new ZaMoves.Bullet(0, ticks / 20.0, 0, 0, 0, r, 0, false);
        Shot s = new Shot(a, new ZaMoves.Attack(0, false, List.of(bullet), false, 0, def.trainer()), bullet, at.add(0, 0.5, 0), Vec3.ZERO,
                tick + ticks + RUSH_SEEN, r);
        s.def = def;
        s.born = tick;
        s.first = r;
        s.pierce = true;
        s.rider = u;
        s.setsOff = at.add(0, 0.5, 0);
        s.ahead = dir.scale(Math.max(0, ahead(a) - r * 0.5));
        shots.add(s);
        fx(MegaFightNet.FX_DASH, a, fxTargetId(a), at.add(dir.scale(blocks)), Vec3.ZERO, 0, ticks, 0);
        if (a.move.num() != TAKE_DOWN) fx(MegaFightNet.FX_SHOT, a, s.id, s.pos, dir.scale(blocks / ticks), r, ticks, 0);
        return true;
    }

    void rushed(MoveAction a) {
        if (a.move.num() != TAKE_DOWN || a.user != boss) return;
        Vec3 c = boss.centre();
        particle(ParticleTypes.EXPLOSION, c.x, c.y, c.z, 3, 0.8, 0.8, 0.8, null);
        MegaFightSounds.play(level, c, MegaFightSounds.BOSS_HIT, SoundSource.HOSTILE, MegaFightSounds.BOSS_VOLUME, 1f);
        boolean hit = !a.trainersHit.isEmpty() || !a.impacted.isEmpty();
        RaidDenPlus.LOGGER.debug("Mega fight {}: the rush ends on the barrier, {}", tick, hit ? "having hit someone" : "it's dazed");
        if (!hit) bossTag("rush_stun", true);
    }

    private boolean covered(Vec3 at) {
        return !solids.isEmpty() && solids.meets(at, new Vec3(boss.entity.getX(), at.y, boss.entity.getZ())) != null;
    }

    private final Set<String> ownTags = new HashSet<>();

    boolean bossTag(String tag) {
        return brain != null ? brain.has(tag, tick) : ownTags.contains(tag) || tag.equals("BeforeClearMega");
    }

    private static final String TEN_SECONDS = "BosoMega_Timer_10";

    void bossTag(String tag, boolean add) {
        if (brain == null) {
            if (add) {
                ownTags.add(tag);
            } else {
                ownTags.remove(tag);
            }
            return;
        }
        if (tag.equals("MegaWazaEnd") && add) {
            bigPending = false;
            bigNext = tick + (cells ? CELLS_BIG_EVERY : BIG_EVERY);
        }
        if (add && (tag.equals("TuraraDestroyed") || tag.equals("BombRockFired"))) {
            if (tag.equals("BombRockFired")) {
                ZaBosses.Def blast = new ZaBosses.Def(-1, 0, 0.5, 0, 0, ROCK_BLAST, 0, 0, 0, false, 0, 0, 0, false, 0, 3, ROCK_HURTS, 1, 0,
                        "", true);
                RaidDenPlus.LOGGER.debug("Mega fight {}: the rocks go off", tick);
                for (Vec3 at : helpers.setOff()) {
                    if (boss.action != null) shoot(boss.action, blast, at, at.add(0, 0.5, 0), boss.forward(), false);
                }
                brain.unset("BombRockDeployed");
            } else {
                helpers.clearStands();
            }
            return;
        }
        if (tag.equals("BombRockDeployed") && add) {
            brain.set(tag, Long.MAX_VALUE);
            return;
        }
        if (add && tag.matches("(BosoMega_Control_\\d[A-C]|Mega_Manual_Count_\\d)"))
            brain.unsetAll(tag.substring(0, tag.length() - 1), tag);
        if (add) {
            brain.set(tag, tag.equals(TEN_SECONDS) ? tick + 200
                    : tag.endsWith("Deployed") || tag.endsWith("_Interval") || tag.endsWith("_Houkou") ? tick + 300 : Long.MAX_VALUE);
        } else {
            brain.unset(tag);
        }
    }

    void bigStarted() {
        bigPending = false;
        bigNext = tick + (cells ? CELLS_BIG_EVERY : BIG_EVERY);
        if (cells && tick - bigSaid < BIG_SAID) return;
        bigSaid = tick;
        MegaFightSounds.play(level, boss.centre(), MegaFightSounds.BOSS_BIG_CHARGE, SoundSource.HOSTILE, MegaFightSounds.BOSS_VOLUME, 1f);
        log(boss, Component.translatable("raid_den_plus.megafight.log.big_charge", boss.pokemon.getDisplayName(false)), null);
    }

    void check(String success) {
        if (check != null && !check.isEmpty()) return;
        check = success;
        checkNeeds = need(success.replace("DPSCheck_", "").replace("_Success", "") + (phase >= 1 ? "_2" : "_1"));
        bigDamage = 0;
        if (!success.isEmpty()) {
            bossTag(success, false);
            bossTag(success.replace("_Success", "_Fail"), false);
        }
    }

    private double need(String check) {
        Map<String, Double> all = health.checks();
        Double own = all.get(check);
        if (own == null) own = all.get(check.replaceAll("_\\d$", ""));
        return (own == null ? 0.05 : own) * shareIn();
    }

    void checkOver() {
        check = null;
    }

    double checkDone() {
        return check == null ? 0 : Mth.clamp(bigDamage / Math.max(1, boss.maxHp * checkNeeds), 0, 1);
    }

    private void passed() {
        String success = check;
        check = null;
        RaidDenPlus.LOGGER.debug("Mega fight {}: the damage check is passed{}", tick,
                success.isEmpty() ? ", it's knocked down" : " (" + success + ")");
        if (success.isEmpty()) {
            stun();
        } else {
            bossTag(success, true);
            anim(boss.entity, List.of("recoil", "hurt"));
            orbs.drop(boss, ORB_MAX, tick, random);
        }
    }

    void bossRoars() {
        boss.entity.cry();
        bodyAnim(boss, MegaFightAnims.ROAR);
        MegaFightSounds.play(level, boss.centre(), MegaFightSounds.BOSS_ROAR, SoundSource.HOSTILE, MegaFightSounds.BOSS_VOLUME, 1f);
    }

    void bossGone(Combatant who, boolean gone) {
        who.gone = gone;
        who.entity.setInvisible(gone);
        Vec3 c = who.centre();
        if (who.action != null && who.action.stage != null || who == boss && act != null) return;
        particle(ParticleTypes.POOF, c.x, c.y, c.z, 24, who.halfWidth(), who.entity.getBbHeight() * 0.3, who.halfWidth(), null);
    }

    Vec3 landing(Combatant who, Vec3 at) {
        Vec3 out = new Vec3(at.x - wallCentre.x, 0, at.z - wallCentre.z);
        double most = Math.max(1, wallRadius - who.halfWidth() - 0.5);
        if (out.length() > most && !(who == boss && untouchable()))
            at = wallCentre.add(out.normalize().scale(most)).add(0, at.y - wallCentre.y, 0);
        double floor = floor(at);
        return at.y > floor + 3 ? at : new Vec3(at.x, floor, at.z);
    }

    void bossAt(Combatant who, Vec3 at) {
        at = landing(who, at);
        double floor = floor(at);
        who.aloft = at.y > floor + 3;
        who.teleport(at);
        RaidDenPlus.LOGGER.debug("Mega fight {}: {} turns up {} blocks from the middle, {} over the floor", tick,
                who.pokemon.getSpecies().getName(), String.format(Locale.ROOT, "%.1f", at.subtract(wallCentre).horizontalDistance()),
                String.format(Locale.ROOT, "%.1f", at.y - floor));
    }

    double floor(Vec3 at) {
        return ground(level, new Vec3(at.x, wallCentre.y, at.z), wallCentre.y).y;
    }

    Vec3 arenaPoint(String arena, String name) {
        String own = name.startsWith("@") ? name.substring(1) : name;
        Vec3 p = ZaBosses.point(arena.isEmpty() ? bossArena : arena, own);
        double scale = wallRadius / ZA_ARENA;
        if (p == null) {
            Matcher n = Pattern.compile(".*_(\\d+)").matcher(own);
            int i = n.matches() ? Integer.parseInt(n.group(1)) : 0;
            double turn = Math.toRadians(45 + 90 * (i - 1));
            double out = i == 0 ? 0 : i <= 4 ? 10 : 14;
            p = new Vec3(Math.sin(turn) * out, 0, Math.cos(turn) * out);
        }
        Vec3 at = MegaArena.spot(wallCentre, p.z * scale, p.x * scale);
        return new Vec3(at.x, p.y > 3 ? wallCentre.y + p.y * scale : floor(at), at.z);
    }

    private static final double ZA_ARENA = 21.75;

    Vec3 feet(MoveAction a) {
        return aimPos(a);
    }

    Vec3 beside(MoveAction a) {
        Combatant u = a.user;
        Vec3 at = aimPos(a);
        Vec3 back = new Vec3(u.entity.getX() - at.x, 0, u.entity.getZ() - at.z);
        double far = back.length();
        double off = u.halfWidth() * 0.6;
        return far < off ? u.entity.position() : at.add(back.scale(off / far));
    }

    void stageCharges(MoveAction a, int ticks) {
        a.phase(MoveAction.Phase.CHARGE, tick);
        fx(MegaFightNet.FX_CHARGE, a, fxTargetId(a), a.spot != null ? a.spot : a.user.entity.position(), Vec3.ZERO, a.radius, ticks, 0);
    }

    void stageReleased(MoveAction a) {
        a.phase(MoveAction.Phase.ATTACK, tick);
        fx(MegaFightNet.FX_RELEASE, a, fxTargetId(a), aimPos(a), Vec3.ZERO, a.radius, a.loopTicks(), 0);
        MegaFightSounds.play(level, boss.centre(), MegaFightSounds.release(a.move, true), SoundSource.HOSTILE, MegaFightSounds.BOSS_VOLUME,
                1f);
        if (!a.animated) anim(a.user.entity, animations(a.move));
    }

    Vec3 wallSpot(double along, double right) {
        Direction ahead = Direction.fromYRot(MegaArena.YAW);
        Direction side = ahead.getClockWise();
        return Vec3.atBottomCenterOf(BlockPos.containing(wallCentre))
                .add(ahead.getStepX() * along + side.getStepX() * right, 0, ahead.getStepZ() * along + side.getStepZ() * right);
    }

    private double metre() {
        return wallRadius / ZA_ARENA;
    }

    private static final class Turning {
        final MoveAction action;
        final double degrees;
        final long at;
        final int ticks;
        double done;

        Turning(MoveAction action, double degrees, long at, int ticks) {
            this.action = action;
            this.degrees = degrees;
            this.at = at;
            this.ticks = ticks;
        }
    }

    private final List<Turning> turning = new ArrayList<>();

    void turn(MoveAction a, double degrees, int ticks) {
        ticks = Math.max(1, ticks);
        turning.add(new Turning(a, degrees, tick, ticks));
        fx(MegaFightNet.FX_TURN, a, -1, a.user.entity.position(), new Vec3(degrees, 0, 0), 0, ticks, 0);
    }

    private void tickTurns() {
        for (Iterator<Turning> it = turning.iterator(); it.hasNext();) {
            Turning t = it.next();
            if (t.action.user.action != t.action) {
                it.remove();
                continue;
            }
            double done = t.degrees * HandFx.eased((tick - t.at) / (double) t.ticks);
            double by = done - t.done;
            t.done = done;
            Combatant u = t.action.user;
            u.faceYaw((float) (u.entity.getYRot() + by));
            Vec3 c = u.entity.position();
            for (Shot s : shots) {
                if (s.action == t.action && s.rayTo != null) {
                    s.pos = about(s.pos, c, Math.toRadians(by));
                    s.rayTo = about(s.rayTo, c, Math.toRadians(by));
                }
            }
            if (tick - t.at >= t.ticks) it.remove();
        }
    }

    private static Vec3 about(Vec3 p, Vec3 c, double by) {
        double cos = Math.cos(by);
        double sin = Math.sin(by);
        double dx = p.x - c.x;
        double dz = p.z - c.z;
        return new Vec3(c.x + dx * cos - dz * sin, p.y, c.z + dx * sin + dz * cos);
    }

    boolean turning(MoveAction a) {
        for (Turning t : turning) {
            if (t.action == a) return true;
        }
        return false;
    }

    private static final int GUST_TICKS = 10;
    private static final double GUST_MOST = 1.2;
    private static final double DRAWS = 0.045;

    void gust(MoveAction a, Vec3 from, double power, double radius) {
        double wide = radius * metre();
        if (power < 0) {
            fx(MegaFightNet.FX_GUST, a, -1, from, new Vec3(-DRAWS, 0, 0), wide, LONGEST_GUST, 0);
            return;
        }
        double most = Math.min(GUST_MOST, power * metre() / 20);
        fx(MegaFightNet.FX_GUST, a, -1, from, new Vec3(most, 0, 0), wide, GUST_TICKS, 0);
        for (Fighter f : fighters.values()) {
            Combatant c = f.active();
            if (c == null) continue;
            Vec3 out = new Vec3(c.entity.getX() - from.x, 0, c.entity.getZ() - from.z);
            double gap = wide - out.length();
            if (gap <= 0) continue;
            if (c.action != null) cancel(c, true);
            c.push(out.lengthSqr() < 0.01 ? boss.forward() : out, Math.min(gap, most * GUST_TICKS), GUST_TICKS, tick);
        }
    }

    private static final int LONGEST_GUST = 400;

    private void gustOver() {
        fx(MegaFightNet.FX_GUST, null, boss.entity.getId(), -1, boss.entity.position(), Vec3.ZERO, 0, 0, 0);
    }

    Vec3 stepped(Vec3 from, Vec3 by, boolean along) {
        Vec3 to = MegaArena.spot(along ? from : wallCentre, by.z * metre(), by.x * metre());
        Vec3 out = new Vec3(to.x - wallCentre.x, 0, to.z - wallCentre.z);
        double most = wallRadius * 0.9;
        if (out.length() > most && !untouchable()) out = out.normalize().scale(most);
        return new Vec3(wallCentre.x + out.x, Math.max(floor(to), (along ? from.y : wallCentre.y) + by.y * metre()), wallCentre.z + out.z);
    }

    void stepTo(Combatant who, Vec3 at) {
        who.aloft = at.y > floor(at) + 0.3;
        who.teleport(at);
        who.entity.hasImpulse = true;
    }

    boolean puts(MoveAction a, ZaBosses.Def def, Vec3 at) {
        String thing = def.thing();
        if (thing.startsWith("emw0094_wall")) {
            boolean heated = thing.contains("_h2");
            if (thing.contains("target")) return true;
            if (thing.contains("broken")) {
                helpers.walls(WALL_HALF * metre(), WALL_OUT * metre(), WALL_HIGH * metre(), heated, false);
            } else {
                Vec3 foot = wallSpot(-Math.round(WALL_OUT * metre()), 0);
                foot = new Vec3(foot.x, floor(foot), foot.z);
                int front = helpers.walls(WALL_HALF * metre(), WALL_OUT * metre(), WALL_HIGH * metre(), heated, true);
                ward = new BossWard(new AABB(foot, foot).inflate(PANEL, 0, PANEL).expandTowards(0, WALL_HIGH * metre(), 0), foot, 0.5,
                        boss.maxHp * need("Kai") * WARD, front, -1);
            }
            return true;
        }
        if (thing.equals("emw0620_rankiryu_big")) {
            Vec3 foot = new Vec3(at.x, floor(at), at.z);
            int shot = stands(a, def, foot, WHIRL_WIDE * metre(), WHIRL_LASTS);
            ward = new BossWard(new AABB(foot, foot).inflate(WHIRL_HIT * metre(), 0, WHIRL_HIT * metre()).expandTowards(0, 6, 0), foot,
                    WHIRL_HIT * metre(), boss.maxHp * need("Kai") * WARD, -1, shot);
            gust(a, foot, -14, 50);
            return true;
        }
        if (thing.startsWith("emw0434")) {
            stands(a, def, new Vec3(at.x, floor(at), at.z), TOWER_WIDE * metre(), TOWER_LASTS);
            return true;
        }
        if (thing.equals("rankiryu_collision")) {
            helpers.pillar(at);
            return true;
        }
        return thing.startsWith("emw0620");
    }

    private static final double WARD = 2;
    private static final double WALL_HALF = 8.5;
    private static final double WALL_OUT = 8;
    private static final double WALL_HIGH = 6;
    private static final double PANEL = 2.2;
    private static final double WHIRL_WIDE = 9;
    private static final double WHIRL_HIT = 3;
    private static final double TOWER_WIDE = 2.2;
    private static final int WHIRL_LASTS = 400;
    private static final int TOWER_LASTS = 330;

    private int stands(MoveAction a, ZaBosses.Def def, Vec3 foot, double wide, int ticks) {
        ZaMoves.Bullet bullet = new ZaMoves.Bullet(0, ticks / 20.0, 0, 0, 0, wide, 0, false);
        Shot s = new Shot(a, new ZaMoves.Attack(0, false, List.of(bullet), true, 0, 0), bullet, foot.add(0, 0.5, 0), Vec3.ZERO,
                tick + ticks, wide);
        s.def = def;
        s.born = tick;
        s.first = wide;
        shots.add(s);
        fx(MegaFightNet.FX_SHOT, a, s.id, s.pos, Vec3.ZERO, wide, ticks, MegaFightNet.FX_AREA);
        return s.id;
    }

    void wardOver() {
        BossWard w = ward;
        ward = null;
        if (w != null) {
            endShot(w.shot);
            gustOver();
        }
        for (Shot s : List.copyOf(shots)) {
            if (s.def != null && !s.def.thing().isEmpty()) endShot(s.id);
        }
        helpers.wallsOver();
    }

    void rockBroken(Vec3 at) {
        orbs.dropAt(at, 1, tick, random);
        RaidDenPlus.LOGGER.debug("Mega fight {}: a rock is broken before it goes off", tick);
        if (!helpers.hasRocks()) brain.unset("BombRockDeployed");
    }

    @Nullable
    Shot shoot(MoveAction a, ZaBosses.Def def, Vec3 from, Vec3 at, Vec3 way, boolean first) {
        if (over) return null;
        if (def.id() >= ENERGY && def.id() < ENERGY + 3) {
            orbs.drop(boss, def.id() - ENERGY + 1, tick, random);
            return null;
        }
        ZaBosses.Special own = def.special();
        double r = own != null && !own.traces() ? reach(a, def) : def.radius() * (def.sized() ? sizeScale(a.user) : 1);
        int life = Math.max(1, (int) Math.round(def.seconds() * 20));
        ZaMoves.Bullet bullet = new ZaMoves.Bullet(def.speed(), def.life(), def.distance(), def.homing(), def.shape(), def.radius(),
                def.height(), def.sized());
        ZaMoves.Attack attack = new ZaMoves.Attack(def.interval(), false, List.of(bullet), !def.hurts(), 0, def.trainer());
        boolean ray = def.speed() > 0 && def.moves() == ZaBosses.Def.RAY;
        boolean flies = def.speed() > 0 && !ray;
        if (flies && (def.shape() == BOX || def.shape() == PILLAR
                || def.child() > 0 && !def.hurts() && way.y < 0.05 && from.y - floor(from) < LOW)) {
            from = new Vec3(from.x, floor(from) + 0.3, from.z);
            way = new Vec3(way.x, 0, way.z).normalize();
        }
        boolean eye = a.move.num() == FUTURE_SIGHT && def.child() > 0;
        if (a.move.num() == FUTURE_SIGHT && flies) {
            from = at.add(0, EYE, 0);
            way = aimCentre(a).subtract(from).normalize();
        }
        Shot s = new Shot(a, attack, bullet, def.speed() > 0 ? from : at, flies ? way.scale(def.speed() / 20) : Vec3.ZERO, tick + life, r);
        s.def = def;
        s.born = tick;
        s.first = r;
        s.pierce = true;
        if (flies && def.homing() > 0) s.homing = a.target;
        long every = Math.round(def.interval() * 20);
        s.repeatEvery = every > 0 && every < life ? (int) every : 0;
        if (def.child() > 0) s.childAt = tick + (def.now() ? 0 : Math.max(1, Math.round(def.every() * 20)));
        if (ray && own != null && own.traces()) {
            s.rayTo = traced(own, 0);
            s.radius = Math.max(RAY_MIN, r);
        } else if (ray) {
            Vec3 end = from.add(way.scale(Math.max(8, def.height() > 0 ? def.height() : 40)));
            HitResult hit = level.clip(new ClipContext(from, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, a.user.entity));
            Vec3 stands = solids.isEmpty() ? null : solids.meets(from, hit.getLocation());
            s.rayTo = stands != null ? stands : hit.getLocation();
            s.radius = Math.max(RAY_MIN, r);
            ZaBosses.Def lands = stands == null && hit.getType() == HitResult.Type.MISS ? null : ZaBosses.def(def.land());
            if (lands != null) shoot(a, lands, s.rayTo, s.rayTo, way, false);
        }
        if (ray && def.hurts() && life > 3 * BEAM_SEEN) s.starts = tick + BEAM_SEEN;
        shots.add(s);
        RaidDenPlus.LOGGER.debug("Mega fight {}: shot {} of {} at {}, going {}, for {}", tick, def.id(), a.move.id(), s.pos, s.velocity,
                life);
        if (def.id() == ICICLE) s.fellAt = at;
        if (own != null && own.band() != null) {
            s.line = true;
            s.dir = across(own.band());
            s.length = s.fullLength = half(def) * 2;
            burst(wallCentre.add(0, 1, 0), MegaFightSounds.impact(a.move, true));
            Vec3 foot = new Vec3(at.x, floor(at), at.z);
            s.pos = foot.subtract(s.dir.scale(half(def)));
            int n = Math.max(2, (int) Math.ceil(s.length / (r * 0.75)) + 1);
            for (int i = 0; i < n; i++) {
                fx(MegaFightNet.FX_SHOT, a, s.id, s.pos.add(s.dir.scale(s.length * i / (n - 1))).add(0, 0.5, 0), Vec3.ZERO, r, life,
                        MegaFightNet.FX_AREA);
            }
            return s;
        }
        if (def.id() == METEOR_BLAST) return s;
        if (own == null && !eye && !def.hurts() && !(cells && def.looks()) && (def.land() > 0 || def.child() > 0 || !def.looks())) return s;
        Vec3 going = ray ? s.rayTo.subtract(from).scale(1.0 / life) : s.velocity;
        double wide = eye ? 1
                : ray && !def.hurts() ? RAY_SIGN : Math.max(Math.min(r * def.grows(), Math.max(r, wallRadius)), ray ? RAY_MIN : 0);
        fx(MegaFightNet.FX_SHOT, a.move, a.user.entity.getId(), s.id, s.pos, going, wide, life,
                (a.zaFull ? MegaFightNet.FX_FULL : 0)
                        | (ray ? MegaFightNet.FX_RAY : !flies && wide >= AREA_RADIUS ? MegaFightNet.FX_AREA : 0),
                def.grows() == 1 ? 0 : def.over());
        if (own != null) {
            for (int i = 1; i < own.trace().length; i++) {
                double[] was = own.trace()[i - 1];
                double[] next = own.trace()[i];
                fx(MegaFightNet.FX_LEG, a, s.id, traced(own, next[0]), new Vec3(was[0] / 30, (next[0] - was[0]) / 30, 0), 0, 0, 0);
            }
        }
        return s;
    }

    private @Nullable ZaMoves.Move pickMove(Aim aim) {
        return pickMove(aim, false);
    }

    private @Nullable ZaMoves.Move pickMove(Aim aim, boolean any) {
        if (special.again() instanceof ZaMoves.Move again && usable(again, aim)) return again;
        List<ZaMoves.Move> ready = new ArrayList<>();
        List<Integer> weights = new ArrayList<>();
        int total = 0;
        ZaMoves.Move big = bigMove();
        for (ZaMoves.Move m : bossMoves) {
            if (m == big && bossMoves.size() > 1 || !any && !ready(m) || special.bars(m) || !usable(m, aim)) continue;
            int w = m.status() ? BOSS_WEIGHT_STATUS : BOSS_WEIGHT_DAMAGING;
            ready.add(m);
            weights.add(w);
            total += w;
        }
        if (ready.isEmpty()) return null;
        int pick = random.nextInt(total);
        for (int i = 0; i < ready.size(); i++) {
            pick -= weights.get(i);
            if (pick < 0) return ready.get(i);
        }
        return ready.getLast();
    }

    private void bossMoveEnded(MoveAction a) {
        if (brain != null && a.move.num() == DARK_FIELD) bossTag("BosoMega_Houkou", true);
        if (a.big) {
            bossNextPick = tick + gap(BOSS_FILLER_MAX);
            return;
        }
        boolean close = a.lunge || a.placement == MoveAction.Placement.IN_FRONT
                || a.move.moveType() == ZaMoves.MOVE_RUN_IN && a.move.reach() <= BOSS_LUNGE_REACH_HEATED;
        if (close && !special.pinned() && aimAlive(a) && aimEdge(a) <= BACKSTEP_WITHIN && random.nextDouble() < BACKSTEP_CHANCE) {
            boss.push(boss.forward().scale(-1), BACKSTEP_BLOCKS, BACKSTEP_TICKS, tick);
            Vec3 at = boss.entity.position();
            particle(ParticleTypes.POOF, at.x, at.y + 0.1, at.z, 6, boss.halfWidth() * 0.5, 0.05, boss.halfWidth() * 0.5, null);
        }
        if (phase > 0 && random.nextDouble() < COMBO_CHANCE[Math.min(phase, COMBO_CHANCE.length - 1)]) {
            Aim aim = pickAim();
            ZaMoves.Move next = aim == null ? null : pickMove(aim);
            if (next != null && next != a.move) {
                bossAim = aim;
                bossPlan = next;
                bossNextPick = tick + COMBO_GAP;
                return;
            }
        }
        int filler = BOSS_FILLER_MIN + random.nextInt(BOSS_FILLER_MAX - BOSS_FILLER_MIN + 1);
        bossNextPick = tick + gap(filler * (phase > 0 ? HEAT_GAP : 1));
    }

    private long gap(double ticks) {
        long in = fighters.values().stream().filter(f -> !f.out).count();
        return Math.max(1, Math.round(ticks * GROUP_PAUSE[(int) Mth.clamp(in, 1, MAX_PLAYERS) - 1]));
    }

    private BossActs.@Nullable Entry actTurn() {
        List<BossActs.Entry> turns = acts.stream().filter(e -> e.when() == BossActs.When.TURN).toList();
        return turns.isEmpty() ? null : turns.get(actTurn % turns.size());
    }

    private BossActs.@Nullable Entry actDue() {
        if (actNext != null) {
            BossActs.Entry asked = actNext;
            actNext = null;
            return asked;
        }
        for (BossActs.Entry e : acts) {
            if (e.when() != BossActs.When.TURN && tick >= actDue.getOrDefault(e, (long) e.first())) return e;
        }
        return null;
    }

    private void startAct(BossActs.Entry e) {
        ZaMoves.Move move = BossActs.move(e);
        actDue.put(e, Long.MAX_VALUE);
        if (move == null) {
            RaidDenPlus.LOGGER.warn("Mega fight: there's no {} for {}'s own act", e.move(), boss.pokemon.getSpecies().getName());
            acts = acts.stream().filter(o -> o != e).toList();
            return;
        }
        bossAim = null;
        bossPlan = null;
        chasing = false;
        RaidDenPlus.LOGGER.debug("Mega fight {}: its own act, {}", tick, e.move());
        MoveFile said = moveFile(e.move() + (e.plain() ? "" : BossFile.BIG));
        double hurts = boss.hurts;
        boss.hurts = said.damage();
        BossAct made = e.make().make(this, move);
        boss.hurts = hurts;
        made.entry = e;
        made.file = said;
        if (e.when() == BossActs.When.BESIDE) {
            beside.add(made);
            bossNextPick = tick + BOSS_FILLER_MIN;
            return;
        }
        if (e.when() == BossActs.When.TURN) bigPending = false;
        actNow = e;
        act = made;
    }

    private void actOver() {
        BossActs.Entry e = actNow;
        act = null;
        actNow = null;
        bossNextPick = tick + BOSS_FILLER_MIN;
        if (e == null) return;
        if (e.when() == BossActs.When.TURN) {
            bigPending = false;
            bigNext = tick + e.every();
        } else {
            again(e);
        }
    }

    void leaves(BossAct what) {
        beside.add(what);
    }

    <T extends BossAct> @Nullable T left(Class<T> kind) {
        for (BossAct each : beside) {
            if (kind.isInstance(each)) return kind.cast(each);
        }
        return null;
    }

    private void again(BossActs.@Nullable Entry e) {
        if (e == null) return;
        actDue.put(e, e.every() <= 0 ? Long.MAX_VALUE : tick + e.every());
    }

    private boolean hidden() {
        for (BossAct each : beside) {
            if (each.hides()) return true;
        }
        return act != null && act.hides();
    }

    private void tickBeside() {
        for (BossAct each : List.copyOf(beside)) {
            if (!ticks(each)) continue;
            if (over) return;
            if (beside.remove(each)) again(each.entry);
        }
    }

    private void dropActs(boolean all) {
        if (act != null) {
            act.drop();
            if (actNow != null && actNow.when() != BossActs.When.TURN) again(actNow);
        }
        act = null;
        actNow = null;
        for (BossAct each : List.copyOf(beside)) {
            if (!all && each.outlasts()) continue;
            each.drop();
            beside.remove(each);
            again(each.entry);
        }
    }

    void capTrainer(Fighter f, double share) {
        f.most = Fighter.TRAINER_MAX * share;
        f.trainerHp = Math.min(f.trainerHp, f.most);
    }

    void chill(Fighter f, double pace, int ticks, int rollWait) {
        f.chilledUntil = tick + ticks;
        f.chillWait = rollWait;
        ServerPlayer p = player(f);
        AttributeInstance speed = p == null ? null : p.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) {
            speed.addOrUpdateTransientModifier(new AttributeModifier(CHILLED, pace - 1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
    }

    static final ResourceLocation CHILLED = RaidDenPlus.id("megafight_chilled");

    private void thaw(Fighter f, @Nullable ServerPlayer p) {
        f.chilledUntil = 0;
        f.chillWait = 0;
        AttributeInstance speed = p == null ? null : p.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) speed.removeModifier(CHILLED);
    }

    private static final double TURNED_LEAST = 12;
    private static final double TURNED_MOST = 30;

    boolean turnOn(Fighter f) {
        Combatant c = f.active();
        if (c == null || c.action != null || c.stopped() || c.frozen(tick) || c.sliding(tick) || f.megaDoneAt >= 0 || tick < f.readyAt
                || !open(f) || player(f) == null)
            return false;
        List<ZaMoves.Move> can = new ArrayList<>();
        for (Move m : c.pokemon.getMoveSet()) {
            if (usable(c.pokemon, m) instanceof ZaMoves.Move z && !z.status()) can.add(z);
        }
        if (can.isEmpty()) return false;
        startMove(c, can.get(random.nextInt(can.size())), -1, null, f);
        f.holding = false;
        f.following = false;
        return true;
    }

    void turnBack(Fighter f) {
        Combatant c = f.partner;
        if (c != null && c.action != null && c.action.turned() && c.action.phase != MoveAction.Phase.ATTACK) cancel(c, true);
    }

    List<Shot> shots() {
        return shots;
    }

    boolean bossBusy() {
        return act != null || boss.action != null || stunStage != 0 || changedAt > 0 || boss.aloft || boss.gone || boss.stopped()
                || boss.frozen(tick) || boss.sliding(tick);
    }

    void bossWaits(int ticks) {
        bossNextPick = Math.max(bossNextPick, tick + ticks);
    }

    void bossPays(double share) {
        boss.hp = Math.max(1, boss.hp - boss.maxHp * share);
        while (stunStage == 0 && phase < PHASES.length && boss.hp <= boss.maxHp * PHASES[phase]) {
            heatUp();
        }
    }

    void bossHeals(double share) {
        boss.hp = Math.min(boss.maxHp, boss.hp + boss.maxHp * share);
    }

    boolean partner(Entity e) {
        for (Fighter f : fighters.values()) {
            if (f.partner != null && f.partner.entity == e) return true;
        }
        return false;
    }

    void hurtTrainer(Fighter f, MoveAction a, double damage, Vec3 from) {
        hurtTrainer(f, a, damage, from, false, 1);
    }

    void hurtTrainer(Fighter f, MoveAction a, double damage, Vec3 from, boolean soft) {
        hurtTrainer(f, a, damage, from, soft, 1);
    }

    void hurtTrainer(Fighter f, MoveAction a, double damage, Vec3 from, boolean soft, double pushes) {
        ServerPlayer p = open(f) ? player(f) : null;
        if (p == null || f.untouched(tick)) return;
        Shot s = new Shot(a, DEFAULT_ATTACK, DEFAULT_ATTACK.bullets().getFirst(), from, Vec3.ZERO, tick, 1);
        s.starts = tick;
        s.trainer = damage;
        s.soft = soft;
        s.pushes = pushes;
        hitTrainer(s, f, p);
    }

    @Nullable
    ZaMoves.Move strongest() {
        ZaMoves.Move best = null;
        for (ZaMoves.Move m : bossMoves) {
            if (!m.status() && (best == null || m.power() > best.power())) best = m;
        }
        return best;
    }

    @Nullable
    ZaMoves.Move bigMove() {
        if (actTurn() instanceof BossActs.Entry own) return BossActs.move(own);
        ZaMoves.Move best = null;
        for (ZaMoves.Move m : bossMoves) {
            if (!m.status() && (best == null || m.chargeFrames() > best.chargeFrames())) best = m;
        }
        return best != null && best.chargeFrames() >= BIG_MIN_CHARGE_FRAMES ? best : strongest();
    }

    @Nullable
    ZaMoves.Move finisher() {
        for (BossActs.When when : List.of(BossActs.When.TURN, BossActs.When.OPENER, BossActs.When.BESIDE)) {
            for (BossActs.Entry e : acts) {
                if (e.when() == when && BossActs.move(e) instanceof ZaMoves.Move own && !own.status()) return own;
            }
        }
        ZaMoves.Move strongest = null;
        ZaMoves.Move longest = null;
        for (ZaMoves.Move m : bossMoves) {
            if (m.status() || UNNAMED.contains(m.num())) continue;
            if (strongest == null || m.power() > strongest.power()) strongest = m;
            if (longest == null || m.chargeFrames() > longest.chargeFrames()) longest = m;
        }
        return longest != null && longest.chargeFrames() >= BIG_MIN_CHARGE_FRAMES ? longest : strongest;
    }

    private void heatUp() {
        phase++;
        bigPending = true;
        boss.entity.cry();
        bodyAnim(boss, MegaFightAnims.ROAR);
        Vec3 c = boss.centre();
        MegaFightSounds.play(level, c, MegaFightSounds.BOSS_HEAT_UP, SoundSource.HOSTILE, MegaFightSounds.BOSS_VOLUME, 1f);
        MegaFightSounds.play(level, c, MegaFightSounds.BOSS_ROAR, SoundSource.HOSTILE, MegaFightSounds.BOSS_VOLUME, 1f);
        log(boss, Component.translatable("raid_den_plus.megafight.log.heat_up", boss.pokemon.getDisplayName(false)), null);
    }

    private void startBig() {
        ZaMoves.Move move = bigMove();
        if (move == null) return;
        bigPending = false;
        if (actTurn() instanceof BossActs.Entry own) {
            actTurn++;
            startAct(own);
            return;
        }
        bigNext = tick + BIG_EVERY;
        bigDamage = 0;
        chasing = false;
        Aim aim = bossAim;
        startMove(boss, move, -1, aim == null ? null : aim.pokemon, aim == null ? null : aim.trainer);
        MoveAction a = boss.action;
        a.damageScale = BIG_DAMAGE;
        bigField(a);
        windUp(a);
        boss.entity.cry();
        bodyAnim(boss, MegaFightAnims.ROAR);
        MegaFightSounds.play(level, boss.centre(), MegaFightSounds.BOSS_BIG_CHARGE, SoundSource.HOSTILE, MegaFightSounds.BOSS_VOLUME, 1f);
        MegaFightSounds.play(level, boss.centre(), MegaFightSounds.BOSS_ROAR, SoundSource.HOSTILE, MegaFightSounds.BOSS_VOLUME, 1f);
        log(boss, Component.translatable("raid_den_plus.megafight.log.big_charge", boss.pokemon.getDisplayName(false)), null);
        bossNextPick = Long.MAX_VALUE;
    }

    private void bigField(MoveAction a) {
        a.big = a.zaFull = true;
        a.placed = false;
        a.radius = bigRadius(a.move);
        a.windup = a.move.chargeFrames() >= BIG_MIN_CHARGE_FRAMES ? a.chargeTicks() : BIG_CHARGE;
        a.placement = MoveAction.Placement.AROUND_USER;
    }

    private double bigRadius(ZaMoves.Move move) {
        double widest = 0;
        for (ZaMoves.Attack at : move.attacks()) {
            for (ZaMoves.Bullet b : at.bullets()) {
                widest = Math.max(widest, b.radius());
            }
        }
        if (widest <= 0) return boss.halfWidth() + BIG_FIELD;
        return Mth.clamp(widest, boss.halfWidth() + BIG_FIELD_MIN, BIG_FIELD_MAX);
    }

    private void bigRelease(MoveAction a) {
        a.animated = !a.zaFull && MoveFx.windUp(a, fxTarget(a));
        bodyAnim(boss, MegaFightAnims.RELEASE_SPECIAL);
        Vec3 at = boss.entity.position();
        MegaFightSounds.play(level, boss.centre(), MegaFightSounds.BOSS_BIG_RELEASE, SoundSource.HOSTILE, MegaFightSounds.BOSS_VOLUME,
                0.8f);
        MegaFightSounds.play(level, boss.centre(), MegaFightSounds.release(a.move, true), SoundSource.HOSTILE, MegaFightSounds.BOSS_VOLUME,
                1f);
        ZaMoves.Attack attack = a.move.attacks().isEmpty() ? DEFAULT_ATTACK : a.move.attacks().getFirst();
        ZaMoves.Bullet bullet = attack.bullets().isEmpty() ? DEFAULT_ATTACK.bullets().getFirst() : attack.bullets().getFirst();
        Shot field = new Shot(a, attack, bullet, at.add(0, 0.5, 0), Vec3.ZERO, tick + BIG_SPREAD_TICKS + BIG_LINGER_TICKS, a.radius);
        field.growFrom = boss.halfWidth();
        field.growStart = tick;
        field.growTicks = BIG_SPREAD_TICKS;
        int every = (int) Math.round(attack.hitInterval() * 20);
        field.repeatEvery = every < BIG_SPREAD_TICKS + BIG_LINGER_TICKS ? every : 0;
        shots.add(field);
        fx(MegaFightNet.FX_SHOT, a, field.id, at.add(0, 0.5, 0), Vec3.ZERO, a.radius, BIG_SPREAD_TICKS + BIG_LINGER_TICKS,
                MegaFightNet.FX_AREA);
        a.shotsLeft = 0;
        a.attackEnd = Math.max(a.attackEnd, tick + BIG_SPREAD_TICKS);
        bigFieldAt = tick;
        bigFieldPos = at;
        bigFieldRadius = a.radius;
        bigFieldId = a.id;
    }

    private void stun() {
        cancel(boss, false);
        dropActs(false);
        pose(boss, "", -1);
        check = null;
        boss.aloft = false;
        if (brain != null) brain.reset();
        comeBack();
        for (Shot s : shots) {
            if (s.action.user != boss || s.spent) continue;
            s.spent = true;
            fx(MegaFightNet.FX_SHOT_END, s.action, s.id, s.pos, Vec3.ZERO, 0, 0, 0);
        }
        stunStage = STUN_DOWN;
        helpers.knocked();
        if (brain != null) {
            for (String t : List.of("BosoMega_Control_1A", "BosoMega_Control_1B", "BosoMega_Control_1C", "all_attack", "rush_stun",
                    "BombRockDeployed")) {
                brain.unset(t);
            }
        }
        boss.stunnedUntil = tick + STUN_TICKS;
        boss.stopSlide();
        bossAim = null;
        bossPlan = null;
        chasing = false;
        bossNextPick = Long.MAX_VALUE;
        boss.entity.cry();
        anim(boss.entity, List.of("recoil", "hurt"));
        bodyAnim(boss, MegaFightAnims.DOWN);
        orbs.drop(boss, STUN_ORBS, tick, random);
        Vec3 c = boss.centre();
        MegaFightSounds.play(level, c, MegaFightSounds.BOSS_STUN, SoundSource.HOSTILE, MegaFightSounds.BOSS_VOLUME, 1f);
        MegaFightSounds.play(level, c, MegaFightSounds.ORB_DROP, SoundSource.NEUTRAL, MegaFightSounds.HIT_VOLUME, 1f);
        log(boss, Component.translatable("raid_den_plus.megafight.log.stunned", boss.pokemon.getDisplayName(false)), null);
    }

    private void tickStun() {
        boss.velocity = Vec3.ZERO;
        boss.physics(0, 0, tick);
        if (stunStage == STUN_DOWN && tick >= boss.stunnedUntil) {
            stunStage = STUN_RISING;
            getUpEnd = tick + STUN_GETUP;
            bodyAnim(boss, MegaFightAnims.GET_UP);
            boss.entity.cry();
        } else if (stunStage == STUN_RISING && tick >= getUpEnd) {
            stunStage = 0;
            wearing = true;
            worn = 0;
            bossNextPick = tick + BOSS_FILLER_MIN;
            if (heatPending) {
                heatPending = false;
                while (phase < PHASES.length && boss.hp <= boss.maxHp * PHASES[phase]) {
                    heatUp();
                }
            }
            bigPending = false;
            if (brain != null) {
                afterStun = true;
            } else {
                bigNext = Math.max(bigNext, tick + BIG_AFTER_STUN);
            }
        }
    }

    private void collectOrbs(Fighter f, ServerPlayer p) {
        if (f.out || orbs.orbs.isEmpty()) return;
        if (!wantsOrbs(f)) {
            for (Fighter other : fighters.values()) {
                if (other != f && !other.out && wantsOrbs(other)) return;
            }
        }
        List<Vec3> taken = orbs.collect(p.position());
        if (taken.isEmpty()) return;
        for (Vec3 from : taken) {
            cue(MegaFightNet.CUE_STREAM, p.getId(), from, STREAM_RGB, STREAM_TICKS);
        }
        MegaFightSounds.tell(p, MegaFightSounds.ORB_PICKUP, 0.8f, 1.1f + random.nextFloat() * 0.3f);
        if (f.megaEvolved == null) addMega(f, taken.size() * ORB_MEGA);
    }

    private static boolean wantsOrbs(Fighter f) {
        return f.megaEvolved == null && f.mega < 100;
    }

    private void addMega(Fighter f, double amount) {
        boolean wasFull = f.mega >= 100;
        f.mega = Math.min(100, f.mega + amount);
        if (!wasFull && f.mega >= 100) {
            ServerPlayer p = player(f);
            if (p != null) MegaFightSounds.tell(p, MegaFightSounds.MEGA_FULL, 1f, 1f);
        }
    }

    private List<MegaFightNet.Mark> marks(Fighter f) {
        List<MegaFightNet.Mark> out = new ArrayList<>();
        Revive.marks(this, out);
        boolean hidden = hidden();
        MoveAction b = hidden ? null : boss.action;
        if (b != null && b.stage != null) out.addAll(b.stage.marks());
        if (act != null && !hidden) out.addAll(act.marks());
        if (!hidden) {
            for (BossAct each : beside) {
                out.addAll(each.marks());
            }
        }
        for (Shot s : hidden ? List.<Shot>of() : shots) {
            ZaBosses.Def next = s.def == null || s.childAt == Long.MAX_VALUE ? null : ZaBosses.def(s.def.child());
            if (next == null || !next.hurts() || next.radius() < SWELLS || s.def.now() || s.def.every() < BossStage.SOON) continue;
            out.add(new MegaFightNet.Mark(s.id * 8 + 7, MegaFightNet.MARK_RING, (float) s.pos.x, (float) floor(s.pos), (float) s.pos.z,
                    (float) Math.min(next.radius() * (next.sized() ? sizeScale(s.action.user) : 1), wallRadius), 0, 0, 0,
                    (int) (tick - s.born), (int) (s.childAt - s.born)));
        }
        if (out.size() > MARKS_SENT) out.subList(MARKS_SENT, out.size()).clear();
        if (!hidden) telegraph(b, out);
        if (!hidden && tick - bigFieldAt < BIG_SPREAD_TICKS + BIG_LINGER_TICKS) {
            out.add(new MegaFightNet.Mark(bigFieldId * 8 + MegaFightNet.MARK_BIG_FIELD, MegaFightNet.MARK_BIG_FIELD, (float) bigFieldPos.x,
                    (float) bigFieldPos.y, (float) bigFieldPos.z, (float) bigFieldRadius, 0, 0, BIG_SPREAD_TICKS, (int) (tick - bigFieldAt),
                    BIG_SPREAD_TICKS + BIG_LINGER_TICKS));
        }
        Combatant own = f.active();
        MoveAction a = own == null ? null : own.action;
        if (a != null && a.turned()) telegraph(a, out);
        if (a != null && a.dest != null && (a.phase == MoveAction.Phase.APPROACH || tick < a.destUntil)) {
            out.add(new MegaFightNet.Mark(a.id * 8 + MegaFightNet.MARK_DEST, MegaFightNet.MARK_DEST, (float) a.dest.x, (float) a.dest.y,
                    (float) a.dest.z, (float) (own.halfWidth() * 0.6 + 0.3), 0, 0, 0, (int) (tick - a.phaseAt), 0));
        }
        if (a != null && a.placed && a.spot != null
                && (a.phase == MoveAction.Phase.CHARGE || a.look != null && a.shotsLeft > 0 && a.placement != MoveAction.Placement.LINE))
            out.add(areaMark(a, MegaFightNet.MARK_AREA, a.spot, a.radius, a.windup + a.flight));
        MoveAction lands = null;
        for (Shot s : shots) {
            if (s.def != null || hidden && s.action.user.boss()) continue;
            if (s.starts > 0 && (s.action.user.boss() || own != null && s.action.user == own && s.action.turned())) {
                if (s.action.blastRadius > 0) {
                    out.add(blastMark(s.action, (int) (s.action.windup + s.action.blastDelay - s.starts + tick)));
                }
                continue;
            }
            if (!s.action.placed || s.velocity != Vec3.ZERO || s.action == lands) continue;
            boolean theirs = own != null && s.action.user == own;
            if (!theirs && !(s.action.user.boss() && s.bullet.seconds() > LINGERS)) continue;
            lands = s.action;
            Shot widest = s;
            for (Shot o : shots) {
                if (o.action == lands && o.radius > widest.radius) widest = o;
            }
            out.add(areaMark(lands, theirs ? MegaFightNet.MARK_AREA : MegaFightNet.MARK_RING, ground(level, widest.pos, widest.pos.y),
                    widest.radius, 0));
        }
        special.marks(out);
        return out;
    }

    private void telegraph(@Nullable MoveAction b, List<MegaFightNet.Mark> out) {
        if (b != null && b.stage == null && b.phase == MoveAction.Phase.CHARGE && b.spot != null) {
            int age = (int) (tick - b.phaseAt);
            Vec3 at = b.user.entity.position();
            if (b.user.boss()) at = new Vec3(at.x, Math.min(at.y, floor(at)), at.z);
            if (b.big) {
                out.add(new MegaFightNet.Mark(b.id * 8 + MegaFightNet.MARK_BIG_RING, MegaFightNet.MARK_BIG_RING, (float) at.x, (float) at.y,
                        (float) at.z, (float) (b.user.halfWidth() + 0.4), 0, 0, (float) b.radius, age, b.windup));
            } else if (!b.move.status() || hasTargetEffects(b.move)) {
                if (b.lunge || b.placement == MoveAction.Placement.FLYING || b.placement == MoveAction.Placement.LINE) {
                    Vec3 from = b.lunge ? at : b.user.boss() ? new Vec3(b.spot.x, Math.min(b.spot.y, floor(b.spot)), b.spot.z) : b.spot;
                    Vec3 along = b.aim == null ? b.user.forward() : new Vec3(b.aim.x, 0, b.aim.z).normalize();
                    out.add(new MegaFightNet.Mark(b.id * 8 + MegaFightNet.MARK_LINE, MegaFightNet.MARK_LINE, (float) from.x, (float) from.y,
                            (float) from.z, (float) (b.placement == MoveAction.Placement.FLYING && !b.lunge ? widestThrown(b) : b.radius),
                            (float) along.x, (float) along.z, (float) b.lineLength, age, b.windup));
                    if (b.blastHit != null) out.add(blastMark(b, age));
                } else {
                    Vec3 c = b.placement == MoveAction.Placement.AROUND_USER ? at
                            : b.user.boss() ? new Vec3(b.spot.x, Math.min(b.spot.y, floor(b.spot)), b.spot.z) : b.spot;
                    out.add(new MegaFightNet.Mark(b.id * 8 + MegaFightNet.MARK_RING, MegaFightNet.MARK_RING, (float) c.x, (float) c.y,
                            (float) c.z, (float) widest(b), 0, 0, 0, age, b.windup));
                }
            }
        }
    }

    private void particle(ParticleOptions options, double x, double y, double z, int count, double dx, double dy, double dz,
            @Nullable ServerPlayer only) {
        if (only != null) {
            level.sendParticles(only, options, true, x, y, z, count, dx, dy, dz, 0);
            return;
        }
        for (ServerPlayer p : players()) {
            level.sendParticles(p, options, true, x, y, z, count, dx, dy, dz, 0);
        }
    }

    private void fx(int kind, MoveAction a, int target, Vec3 at, Vec3 vel, double radius, int ticks, int flags) {
        if (a.look != null && kind != MegaFightNet.FX_HIT && kind != MegaFightNet.FX_DASH) return;
        fx(kind, a.move, a.user.entity.getId(), target, at, vel, radius, ticks,
                flags | (a.zaFull ? MegaFightNet.FX_FULL : 0) | (a.big ? MegaFightNet.FX_BIG : 0)
                        | (a.alone > 0 && !a.big ? MegaFightNet.FX_ALONE : 0) | (a.second ? MegaFightNet.FX_SECOND : 0));
    }

    void fx(int kind, MoveAction a, int phase, Vec3 at, Vec3 way, double radius, int ticks, int flags, double grow) {
        fx(kind, a.move, a.user.entity.getId(), phase, at, way, radius, ticks, flags, grow);
    }

    void add(Shot shot) {
        shots.add(shot);
    }

    private void fx(int kind, @Nullable ZaMoves.Move move, int user, int target, Vec3 at, Vec3 vel, double radius, int ticks, int flags) {
        fx(kind, move, user, target, at, vel, radius, ticks, flags, 0);
    }

    void fx(int kind, @Nullable ZaMoves.Move move, int user, int target, Vec3 at, Vec3 vel, double radius, int ticks, int flags,
            double grow) {
        MegaFightNet.Fx fx = new MegaFightNet.Fx(kind, move == null ? 0 : move.num(), move == null ? 0 : Mth.clamp(move.type(), 0, 17),
                user, target, (float) at.x, (float) at.y, (float) at.z, (float) vel.x, (float) vel.y, (float) vel.z, (float) radius, ticks,
                flags, (float) grow);
        for (ServerPlayer p : players()) {
            if (ServerPlayNetworking.canSend(p, MegaFightNet.Fx.TYPE)) ServerPlayNetworking.send(p, fx);
        }
    }

    private int fxTargetId(MoveAction a) {
        if (a.target != null) return a.target.entity.getId();
        ServerPlayer p = a.trainer == null ? null : player(a.trainer);
        return p == null ? -1 : p.getId();
    }

    private static boolean area(MoveAction a, MoveAction.Placement p, double r) {
        return a.big || p == MoveAction.Placement.AROUND_USER || a.move.origin() == 4 || a.move.origin() == 5 || r >= AREA_RADIUS;
    }

    private static MegaFightNet.Mark blastMark(MoveAction a, int age) {
        return new MegaFightNet.Mark(a.id * 8 + MegaFightNet.MARK_RING, MegaFightNet.MARK_RING, (float) a.blast.x, (float) a.blast.y,
                (float) a.blast.z, (float) a.blastRadius, 0, 0, 0, age, a.windup + a.blastDelay);
    }

    MegaFightNet.Mark areaMark(MoveAction a, int kind, Vec3 at, double r, int over) {
        return new MegaFightNet.Mark(a.id * 8 + kind, kind, (float) at.x, (float) at.y, (float) at.z, (float) r, 0, 0,
                kind == MegaFightNet.MARK_AREA ? Mth.clamp(a.move.type(), 0, 17) : 0, (int) (tick - a.phaseAt), over);
    }

    private void cue(int kind, int entity, Vec3 at, int rgb, int ticks) {
        MegaFightNet.Cue cue = new MegaFightNet.Cue(kind, entity, (float) at.x, (float) at.y, (float) at.z, rgb, ticks);
        for (ServerPlayer p : players()) {
            if (ServerPlayNetworking.canSend(p, MegaFightNet.Cue.TYPE)) ServerPlayNetworking.send(p, cue);
        }
    }

    private static boolean physicalLook(MoveAction a) {
        if (a.lunge || a.placement == MoveAction.Placement.IN_FRONT || a.move.origin() == 2) return true;
        if (a.placement == MoveAction.Placement.LINE || a.placement == MoveAction.Placement.FLYING) return false;
        return a.move.physical() && a.move.moveType() == ZaMoves.MOVE_RUN_IN;
    }

    void bodyAnim(Combatant c, int kind) {
        cue(MegaFightNet.CUE_ANIM, c.entity.getId(), c.entity.position(), kind, 0);
    }

    void pose(Combatant c, String name, int instead) {
        pose(c, name, instead, 0);
    }

    void pose(Combatant c, String name, int instead, int ticks) {
        MegaFightNet.Pose pose = new MegaFightNet.Pose(c.entity.getId(), name, instead, ticks);
        for (ServerPlayer p : players()) {
            if (ServerPlayNetworking.canSend(p, MegaFightNet.Pose.TYPE)) ServerPlayNetworking.send(p, pose);
        }
    }

    void act(Combatant c, int look, int loop, int ticks) {
        cue(MegaFightNet.CUE_ANIM, c.entity.getId(), c.entity.position(), MegaActs.packed(look, loop), ticks);
    }

    private void anim(PokemonEntity e, List<String> names) {
        animate(e, names);
    }

    static void animate(PokemonEntity e, List<String> names) {
        new PlayPosableAnimationPacket(e.getId(), new LinkedHashSet<>(names), List.of()).sendToPlayersAround(e.getX(), e.getY(), e.getZ(),
                128.0, e.level().dimension(), viewer -> false);
    }

    static boolean devNoTrainerDamage;

    int devSlot(ServerPlayer p, String move) {
        Fighter f = fighters.get(p.getUUID());
        Combatant c = f == null ? null : f.active();
        if (c != null) {
            for (int i = 0; i < 4; i++) {
                Move m = c.pokemon.getMoveSet().get(i);
                if (m != null && m.getName().equals(move)) return i;
            }
        }
        return -1;
    }

    void dev(ServerPlayer p, int what, int arg) {
        Fighter f = fighters.get(p.getUUID());
        if (f == null || over) return;
        switch (what) {
            case 6 -> {
                if (arg > 0 && arg <= acts.size()) {
                    actNext = acts.get(arg - 1);
                } else {
                    bigPending = true;
                }
            }
            case 7 -> boss.hp = Math.max(1, boss.maxHp * arg / 9);
            case 8 -> {
                if (!f.out) fall(f, p);
            }
            case 9 -> f.mega = arg * 100.0 / 9;
            case 10 -> deal(boss, boss.maxHp * arg / 100, f.active());
            case 11 -> {
                if (f.active() != null) deal(f.active(), f.active().maxHp * arg / 100, null);
            }
            default -> {
            }
        }
    }

    private boolean paused;
    static final int ITEM_COOLDOWN = 200;

    private static void holdStill(Combatant c) {
        c.entity.setDeltaMovement(Vec3.ZERO);
    }

    private void useItem(Fighter f, ServerPlayer p, int slot, int member) {
        if (f.out || tick < f.itemReady || slot < 0 || slot >= p.getInventory().getContainerSize() || member < 0 || member > 5) return;
        ItemStack stack = p.getInventory().getItem(slot);
        Pokemon pokemon = Cobblemon.INSTANCE.getStorage().getParty(p).get(member);
        if (pokemon == null || !MegaItems.heals(stack)) return;
        Combatant out = f.active();
        if (out != null && (out.pokemon != pokemon || !out.alive())) out = null;
        Component name = stack.getHoverName().copy();
        if (f.fainting != null && f.fainting.pokemon == pokemon && MegaItems.revives(stack)) putAway(f);
        if (!MegaItems.use(p, stack, pokemon, pokemon.isFainted() || f.fainted.contains(pokemon.getUuid()), out)) return;
        f.fainted.remove(pokemon.getUuid());
        f.itemReady = tick + ITEM_COOLDOWN;
        MegaFightSounds.tell(p, CobblemonSounds.ITEM_USE, 1f, 1f);
        logLine(Component.translatable("raid_den_plus.megafight.log.item", name, pokemon.getDisplayName(false)), false, p);
        RaidDenPlus.LOGGER.debug("Mega fight {}: {} used {} on {}, now {}/{} HP", tick, f.name.getString(), name.getString(),
                pokemon.getSpecies().getName(), pokemon.getCurrentHealth(), pokemon.getMaxHealth());
        send(p, f);
    }

    void input(ServerPlayer p, MegaFightNet.Input in) {
        Fighter f = fighters.get(p.getUUID());
        if (f == null || over) return;
        f.here = true;
        if (entrance != null || duel != null || paused && in.action() != MegaFightNet.ITEMS && in.action() != MegaFightNet.USE_ITEM) return;
        switch (in.action()) {
            case MegaFightNet.MOVE -> useMove(f, in.arg());
            case MegaFightNet.DODGE -> dodge(f, p, in.x(), in.z());
            case MegaFightNet.SWITCH -> switchTo(f, p, in.arg());
            case MegaFightNet.MEGA -> {
                if (!f.ails.noOrders(tick)) megaEvolve(f, p, in.arg() == MegaFightNet.OLD_MEGA);
            }
            case MegaFightNet.LOCK -> f.lockOn = in.arg() != 0;
            case MegaFightNet.ITEMS -> {
                paused = in.arg() != 0 && !f.out && started == 1 && fighters.size() == 1;
                send(p, f);
            }
            case MegaFightNet.USE_ITEM -> useItem(f, p, in.arg(), (int) in.x());
            default -> {
            }
        }
    }

    private static final double UP_THERE = 6;

    static boolean near(Entity trainer, Entity boss) {
        if (boss.getY() - trainer.getY() > UP_THERE) return true;
        return Math.hypot(trainer.getX() - boss.getX(), trainer.getZ() - boss.getZ()) - boss.getBbWidth() / 2 <= TARGET_RANGE;
    }

    private boolean outOfReach(Fighter f) {
        ServerPlayer p = player(f);
        return ward == null && p != null && (untouchable() || boss.entity.getY() - p.getY() > UP_THERE);
    }

    private boolean inRange(Fighter f, ZaMoves.Move z) {
        return tick - f.nearAt <= TARGET_LOSE_TICKS && !outOfReach(f) || PROTECT_MOVES.contains(z.id())
                || z.status() && (z.self() || z.target() == 7);
    }

    private void useMove(Fighter f, int slot) {
        if (slot < 0 || slot > 3 || f.out || !boss.alive()) return;
        if (f.ails.has(TrainerAils.CONFUSED, tick) && random.nextDouble() < f.ails.muddled) slot = muddled(f, slot);
        int why = f.ails.noOrders(tick) ? MegaFightNet.DENIED_STOPPED : refused(f, slot);
        if (why >= 0) {
            deny(f, slot, why);
        } else if (waits(f, slot)) {
            f.queued = slot;
            RaidDenPlus.LOGGER.debug("Mega fight: {}'s move {} is held until their Pokemon can use it", f.name.getString(), slot);
        } else {
            go(f, f.partner, slot);
        }
    }

    private int muddled(Fighter f, int slot) {
        List<Integer> others = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            if (i != slot && refused(f, i) < 0) others.add(i);
        }
        return others.isEmpty() ? slot : others.get(random.nextInt(others.size()));
    }

    private static final Set<String> FIRST_TYPE = Set.of("judgment", "multiattack", "revelationdance");
    private static final Set<String> LAST_TYPE = Set.of("ivycudgel", "ragingbull");

    private @Nullable ZaMoves.Move usable(Pokemon pokemon, Move m) {
        ZaMoves.Move z = SpecialMoves.copies(m.getName()) ? special.copied()
                : m.getName().equals("metronome") ? special.metronome()
                        : SpecialMoves.idle(m.getName()) ? null : ZaMoves.usable(m.getName());
        if (z == null || !FIRST_TYPE.contains(z.id()) && !LAST_TYPE.contains(z.id())) return z;
        int type = -1;
        for (ElementalType t : pokemon.getTypes()) {
            if (type < 0 || LAST_TYPE.contains(z.id())) type = ZaDamage.index(t.getName());
        }
        return type < 0 ? z : z.typed(type);
    }

    private int refused(Fighter f, int slot) {
        Combatant c = f.active();
        Pokemon pokemon = c != null ? c.pokemon : sending(f);
        if (pokemon == null) return MegaFightNet.DENIED_NONE;
        if (c != null && c.stopped()) return MegaFightNet.DENIED_STOPPED;
        Move m = pokemon.getMoveSet().get(slot);
        ZaMoves.Move z = m == null ? null : usable(pokemon, m);
        if (z == null || !hasFor(f, z)) return MegaFightNet.DENIED_CANT;
        if (coolingUntil(f, slot) - Math.max(tick, c == null ? tick : f.readyAt) > EARLY_PRESS) return MegaFightNet.DENIED_COOLDOWN;
        return inRange(f, z) ? -1 : untouchable() ? MegaFightNet.DENIED_SAFE : MegaFightNet.DENIED_FAR;
    }

    private boolean waits(Fighter f, int slot) {
        Combatant c = f.active();
        return c == null || c.action != null || f.megaDoneAt >= 0 || tick < f.readyAt || c.frozen(tick) || tick < coolingUntil(f, slot);
    }

    private @Nullable Pokemon sending(Fighter f) {
        ServerPlayer p = f.sending && f.sendingId != null ? player(f) : null;
        return p == null ? null : member(Cobblemon.INSTANCE.getStorage().getParty(p), f.sendingId);
    }

    private static long coolingUntil(Fighter f, int slot) {
        return f.sending && !f.sendingBack ? 0 : f.cooldownUntil[slot];
    }

    private void deny(Fighter f, int why) {
        deny(f, f.queued, why);
    }

    private void deny(Fighter f, int slot, int why) {
        f.queued = -1;
        RaidDenPlus.LOGGER.debug("Mega fight: {}'s move {} is refused ({})", f.name.getString(), slot, why);
        ServerPlayer p = player(f);
        if (p != null && slot >= 0 && ServerPlayNetworking.canSend(p, MegaFightNet.Cue.TYPE)) {
            ServerPlayNetworking.send(p, new MegaFightNet.Cue(MegaFightNet.CUE_DENIED, slot, 0, 0, 0, why, 0));
        }
    }

    private void go(Fighter f, Combatant c, int slot) {
        ZaMoves.Move z = usable(c.pokemon, c.pokemon.getMoveSet().get(slot));
        boolean attacks = !z.status() && !z.id().equals("bide");
        boolean focused = attacks && tick < c.focusUntil;
        if (c.plus() || focused) z = ZaMoves.plus(z);
        f.queued = -1;
        boolean turns = tick < c.confusedUntil && !z.status() && random.nextDouble() < c.confused;
        startMove(c, z, slot, turns ? null : boss, turns ? f : null);
        if (c.pokemon.getMoveSet().get(slot).getName().equals("metronome")) special.rolled();
        c.action.plus = focused;
        c.action.sure = !turns && (z.id().equals("bide") || attacks && tick < c.sureUntil);
        c.turnTo(aimCentre(c.action), REACT_TURN / Math.max(1f, c.turnRate));
        if (!z.status() && z.power() >= BIG_MOVE_POWER) c.entity.cry();
        f.holding = false;
        f.following = false;
        f.cooldownSeconds[slot] = (float) z.recast();
        f.cooldownUntil[slot] = tick + Math.round(z.recast() * 20);
        if (!c.frozen(tick)) tickAction(c);
    }

    private void dodge(Fighter f, ServerPlayer p, float x, float z) {
        if (tick < f.dodgeReady || f.out || f.ails.held(tick)) return;
        f.dodgeReady = tick + DODGE_COOLDOWN + f.chillWait;
        f.queued = -1;
        f.invulnerableUntil = tick + DODGE_INVULNERABLE;
        Vec3 dir = new Vec3(x, 0, z);
        if (!Double.isFinite(dir.x) || !Double.isFinite(dir.z) || dir.lengthSqr() < 1.0E-4)
            dir = Vec3.directionFromRotation(0, p.getYRot()).scale(-1);
        dir = dir.normalize();
        MegaFightNet.Cue roll = new MegaFightNet.Cue(MegaFightNet.CUE_ROLL, p.getId(), (float) dir.x, 0, (float) dir.z, 0,
                ROLL_SHOWN_TICKS);
        for (ServerPlayer other : level.players()) {
            if (other != p && other.distanceToSqr(p) < ROLL_SEEN * ROLL_SEEN && ServerPlayNetworking.canSend(other, MegaFightNet.Cue.TYPE))
                ServerPlayNetworking.send(other, roll);
        }
        Combatant c = f.active();
        if (c != null && !c.stopped() && (c.action == null || !c.action.turned())) {
            if (c.action != null && c.action.phase != MoveAction.Phase.ATTACK) cancel(c, true);
            c.push(dir, ROLL_BLOCKS, ROLL_TICKS, tick);
            Vec3 at = c.entity.position();
            particle(ParticleTypes.POOF, at.x, at.y + 0.1, at.z, 4, c.halfWidth() * 0.5, 0.05, c.halfWidth() * 0.5, null);
        }
    }

    private void switchTo(Fighter f, ServerPlayer p, int slot) {
        if (f.sending || f.out || f.fainting != null || f.megaDoneAt >= 0 || f.ails.noOrders(tick)) return;
        PlayerPartyStore party = Cobblemon.INSTANCE.getStorage().getParty(p);
        Pokemon picked = slot >= 0 && slot <= 5 ? party.get(slot) : null;
        if (picked != null && (picked.getCurrentHealth() <= 0 || f.fainted.contains(picked.getUuid()))) picked = null;
        UUID own = f.partner != null ? f.partner.pokemon.getUuid() : f.recalled;
        if (picked != null && !picked.getUuid().equals(own) && LevelCap.above(picked)) {
            LevelCap.tell(p, picked);
            return;
        }
        if (f.recalled != null) {
            if (tick < f.recallBackAt) return;
            Pokemon was = member(party, f.recalled);
            Pokemon next = picked != null ? picked : was;
            f.recalled = null;
            if (next == null) return;
            boolean same = was != null && next.getUuid().equals(was.getUuid());
            if (was != null) {
                if (!same) {
                    revertMega(f, was);
                } else if (was.getEntity() != null) {
                    was.recall();
                }
            }
            if (!same) f.switchReady = tick + SWITCH_COOLDOWN;
            sendOut(f, p, next, same);
            return;
        }
        Combatant c = f.partner;
        if (c != null && (picked == null || picked.getUuid().equals(c.pokemon.getUuid()) || healthy(f, party) <= 1)) {
            if (tick < f.recallReady) return;
            recallDodge(f, c);
            return;
        }
        if (picked == null || tick < f.switchReady) return;
        f.switchReady = tick + SWITCH_COOLDOWN;
        if (c != null) {
            c.action = null;
            revertMega(f, c.pokemon);
            if (!c.entity.isRemoved()) {
                c.entity.recallWithAnimation();
                MegaFightSounds.play(level, c.centre(), MegaFightSounds.RECALL, SoundSource.PLAYERS, 1f, 1f);
            }
            f.partner = null;
        }
        sendOut(f, p, picked, false);
    }

    private void recallDodge(Fighter f, Combatant c) {
        if (c.action != null) cancel(c, c.action.phase != MoveAction.Phase.ATTACK);
        c.velocity = Vec3.ZERO;
        f.partner = null;
        f.queued = -1;
        f.recalled = c.pokemon.getUuid();
        f.recallBackAt = tick + RECALL_BACK;
        f.holding = false;
        f.following = false;
        if (!c.entity.isRemoved()) {
            c.entity.recallWithAnimation();
            MegaFightSounds.play(level, c.centre(), MegaFightSounds.RECALL, SoundSource.PLAYERS, 1f, 1f);
        }
    }

    private static @Nullable Pokemon member(PlayerPartyStore party, UUID id) {
        for (int i = 0; i < 6; i++) {
            Pokemon each = party.get(i);
            if (each != null && each.getUuid().equals(id)) return each;
        }
        return null;
    }

    private static int healthy(Fighter f, PlayerPartyStore party) {
        int n = 0;
        for (int i = 0; i < 6; i++) {
            if (canFight(f, party.get(i))) n++;
        }
        return n;
    }

    private static boolean isMega(Pokemon pokemon) {
        try {
            return MegaGimmick.isMega(pokemon);
        } catch (RuntimeException | LinkageError e) {
            return false;
        }
    }

    private boolean megaReady(Fighter f, Combatant c) {
        if (f.mega < 100 || f.megaEvolved != null) return false;
        try {
            CompoundTag data = c.pokemon.getPersistentData();
            if (data != null && data.getBoolean("form_changing")) return false;
            return !MegaGimmick.isMega(c.pokemon) && MegaGimmick.canMega(c.pokemon);
        } catch (RuntimeException | LinkageError e) {
            if (LOGGED.add("canMega")) RaidDenPlus.LOGGER.warn("Mega fight: Mega Showdown's canMega failed", e);
            return false;
        }
    }

    private void megaEvolve(Fighter f, ServerPlayer p, boolean old) {
        Combatant c = f.active();
        if (c == null || !megaReady(f, c)) return;
        if (old) {
            c.entity.addTag(MegaFightTags.OLD_MEGA);
        } else {
            c.entity.removeTag(MegaFightTags.OLD_MEGA);
        }
        try {
            MegaGimmick.megaEvolve(c.pokemon);
        } catch (RuntimeException | LinkageError e) {
            RaidDenPlus.LOGGER.warn("Mega fight: Mega Showdown couldn't Mega Evolve {}", c.pokemon.getSpecies().getName(), e);
            return;
        }
        f.megaEvolved = c.pokemon.getUuid();
        c.pokemon.getPersistentData().putBoolean(MEGA_MARK, true);
        c.pokemon.onChange(null);
        f.canMega = false;
        int done = old ? MegaFightTags.OLD_MEGA_REVEAL_TICKS : MEGA_DONE_TICKS;
        f.megaDoneAt = tick + done;
        f.megaSoundAt = tick + (old ? 1 : MEGA_SOUND_TICKS);
        f.invulnerableUntil = Math.max(f.invulnerableUntil, tick + MEGA_SAFE_TICKS);
        c.safeUntil = tick + MEGA_SAFE_TICKS;
        if (c.action != null && c.action.phase != MoveAction.Phase.ATTACK) cancel(c, true);
        f.readyAt = Math.max(f.readyAt, tick + done);
        f.holding = false;
        fx(MegaFightNet.FX_MEGA, null, c.entity.getId(), -1, c.entity.position(), Vec3.ZERO, 0, done, 0);
        ArenaTransform.Wrist wrist = ArenaTransform.megaWrist(p);
        for (ServerPlayer other : level.players()) {
            if (other.distanceToSqr(p) < RAISE_SEEN * RAISE_SEEN && ServerPlayNetworking.canSend(other, MegaFightNet.Raise.TYPE)) {
                ServerPlayNetworking.send(other, new MegaFightNet.Raise(p.getId(), c.entity.getId(), wrist.wrist(), wrist.drawn(), old));
            }
        }
        c.maxHp = c.pokemon.getMaxHealth();
        c.hp = Math.min(c.hp, c.maxHp);
        log(c, Component.translatable("raid_den_plus.megafight.log.mega_evolved", c.pokemon.getDisplayName(false)), null);
    }

    private boolean revertMega(Fighter f, Pokemon pokemon) {
        if (f.megaEvolved == null || !f.megaEvolved.equals(pokemon.getUuid())) return false;
        boolean midway = f.megaDoneAt >= 0;
        f.megaEvolved = null;
        f.megaDoneAt = -1;
        f.mega = 0;
        undoMega(pokemon);
        return midway;
    }

    static final String MEGA_MARK = "raid_den_plus_megafight_mega";

    static void undoMega(Pokemon pokemon) {
        CompoundTag data = pokemon.getPersistentData();
        data.remove(MEGA_MARK);
        try {
            if (MegaGimmick.isMega(pokemon)) MegaGimmick.unmegaEvolve(pokemon);
        } catch (RuntimeException | LinkageError e) {
            RaidDenPlus.LOGGER.warn("Mega fight: Mega Showdown couldn't change {} back", pokemon.getSpecies().getName(), e);
        }
        data.remove("form_changing");
        data.remove("aspects");
        pokemon.onChange(null);
    }

    void win() {
        if (over) return;
        Vec3 at = boss.centre();
        String species = boss.pokemon.getSpecies().getResourceIdentifier().getPath();
        ResourceLocation voice = MegaVoice.of(species, boss.pokemon.getAspects());
        if (voice == null) voice = ResourceLocation.fromNamespaceAndPath("cobblemon", "pokemon." + species + ".cry");
        level.playSound(null, at.x, at.y, at.z, SoundEvent.createVariableRangeEvent(voice), SoundSource.HOSTILE, 1.5f, 0.9f);
        end(Component.translatable("raid_den_plus.megafight.won", bossName), true);
        if (MegaRaids.won(this)) {
            goneAt = tick + MegaWin.CLEAR;
            return;
        }
        MegaFightSounds.play(level, at, MegaFightSounds.BOSS_DEFEAT, SoundSource.HOSTILE, MegaFightSounds.BOSS_VOLUME, 1f);
        MegaFightSounds.play(level, at, MegaFightSounds.BOSS_DOWN, SoundSource.HOSTILE, MegaFightSounds.BOSS_VOLUME, 1f);
        for (ServerPlayer p : players()) {
            MegaFightSounds.tell(p, MegaFightSounds.FIGHT_WIN, 1f, 1f);
        }
        cue(MegaFightNet.CUE_WON, boss.entity.getId(), at, 0, 0);
        anim(boss.entity, List.of("faint"));
    }

    void end(Component line, boolean won) {
        dropActs(true);
        for (Fighter f : fighters.values()) {
            thaw(f, player(f));
            f.ails.clear(player(f));
        }
        helpers.clear();
        solids.clear();
        if (over) return;
        over = true;
        goneAt = tick + (won ? WIN_TICKS : 0);
        tell(line);
        shots.clear();
        watched.clear();
        orbs.orbs.clear();
        boss.action = null;
        for (Fighter f : fighters.values()) {
            if (f.partner != null) {
                f.partner.action = null;
                f.partner.velocity = Vec3.ZERO;
            }
        }
        if (!won) {
            cleanup();
            return;
        }
        for (Fighter f : fighters.values()) {
            ServerPlayer p = player(f);
            if (p != null) send(p, f);
        }
    }

    void close() {
        end(Component.translatable("raid_den_plus.megafight.stopped"), false);
        cleanup();
    }

    private void cleanup() {
        if (done) return;
        done = true;
        if (entrance != null) {
            for (Fighter f : fighters.values()) {
                entrance.leave(f.id, online(f));
            }
            entrance.close(List.of(), false);
            entrance = null;
        }
        if (duel != null) duel.close(players(), false);
        for (Fighter f : List.copyOf(fighters.values())) {
            ServerPlayer p = online(f);
            putBack(f, p);
        }
        fighters.clear();
        MegaFights.LIVE.remove(boss.entity.getUUID());
        if (MegaRaids.takes(this)) return;
        boss.pokemon.setScaleModifier(bossNormalScale);
        if (!boss.entity.isRemoved()) boss.entity.discard();
    }

    void leave(Fighter f, @Nullable ServerPlayer p) {
        if (entrance != null) entrance.leave(f.id, p);
        thaw(f, p);
        f.ails.clear(p);
        putBack(f, p);
        fighters.remove(f.id);
        f.gone = true;
        f.out = true;
        if (p != null) MegaRaids.left(p);
        if (p != null) p.displayClientMessage(Component.translatable("raid_den_plus.megafight.left"), false);
    }

    private void putBack(Fighter f, @Nullable ServerPlayer p) {
        Combatant c = f.partner != null ? f.partner : f.fainting;
        if (c != null) {
            boolean midway = revertMega(f, c.pokemon);
            if (!c.entity.isRemoved()) {
                boolean seen = !MegaRaids.beaten(this);
                if (seen && p != null && c.alive() && f.fainting != c && !midway) {
                    c.entity.recallWithAnimation();
                } else {
                    c.pokemon.recall();
                }
            }
        }
        f.partner = null;
        f.fainting = null;
        MegaFights.BY_PLAYER.remove(f.id, this);
        if (p == null) return;
        if (f.megaEvolved != null) {
            for (Pokemon each : Cobblemon.INSTANCE.getStorage().getParty(p)) {
                if (each != null) revertMega(f, each);
            }
        }
        BattleHeal.restoreNow(p, "the Mega fight ended");
        MegaFights.removeBorrowed(p);
        if (ServerPlayNetworking.canSend(p, MegaFightNet.State.TYPE)) ServerPlayNetworking.send(p, MegaFightNet.State.NONE);
    }

    private @Nullable ServerPlayer online(Fighter f) {
        return level.getServer().getPlayerList().getPlayer(f.id);
    }

    @Nullable
    ServerPlayer player(Fighter f) {
        ServerPlayer p = f.gone ? null : online(f);
        return p != null && p.level() == level ? p : null;
    }

    static boolean open(Fighter f) {
        return !f.out && f.here;
    }

    List<ServerPlayer> players() {
        List<ServerPlayer> out = new ArrayList<>();
        for (Fighter f : fighters.values()) {
            ServerPlayer p = player(f);
            if (p != null) out.add(p);
        }
        return out;
    }

    private void tell(Component line) {
        for (ServerPlayer p : players()) {
            p.displayClientMessage(line, false);
        }
    }

    void log(Combatant subject, Component text, @Nullable ZaMoves.Move used) {
        Pokemon pk = subject.pokemon;
        MegaFightNet.Log line = new MegaFightNet.Log(text, pk.getSpecies().getResourceIdentifier().toString(),
                String.join(",", pk.getAspects()), subject.boss(), used == null ? Component.empty() : moveName(used),
                used == null ? -1 : subject.entity.getId());
        for (ServerPlayer p : players()) {
            if (ServerPlayNetworking.canSend(p, MegaFightNet.Log.TYPE)) ServerPlayNetworking.send(p, line);
        }
    }

    private void logLine(Component text, boolean bossSide, @Nullable ServerPlayer only) {
        MegaFightNet.Log line = new MegaFightNet.Log(text, "", "", bossSide, Component.empty(), -1);
        for (ServerPlayer p : only != null ? List.of(only) : players()) {
            if (ServerPlayNetworking.canSend(p, MegaFightNet.Log.TYPE)) ServerPlayNetworking.send(p, line);
        }
    }

    private void send(ServerPlayer p, Fighter f) {
        if (!ServerPlayNetworking.canSend(p, MegaFightNet.State.TYPE)) return;
        Combatant c = f.partner != null ? f.partner : f.fainting;
        PlayerPartyStore store = Cobblemon.INSTANCE.getStorage().getParty(p);
        Pokemon recalled = c == null && f.recalled != null ? member(store, f.recalled) : null;
        Pokemon pk = c != null ? c.pokemon : recalled != null ? recalled : sending(f);
        List<MegaFightNet.Slot> moves = new ArrayList<>();
        if (pk != null) {
            for (int i = 0; i < 4; i++) {
                Move m = pk.getMoveSet().get(i);
                if (m == null) {
                    moves.add(new MegaFightNet.Slot("", -1, false, 0, 0, 0, 0));
                    continue;
                }
                ZaMoves.Move z = usable(pk, m);
                int type = z != null ? z.type() : ZaDamage.index(m.getTemplate().getElementalType().getName());
                float left = Math.max(0, (coolingUntil(f, i) - tick) / 20f);
                moves.add(new MegaFightNet.Slot(m.getName(), type, z != null && inRange(f, z) && hasFor(f, z), left, f.cooldownSeconds[i],
                        m.getCurrentPp(), m.getMaxPp()));
            }
        }
        List<MegaFightNet.Member> party = new ArrayList<>();
        int cap = LevelCap.of(p);
        for (int i = 0; i < 6; i++) {
            Pokemon each = store.get(i);
            if (each == null) {
                party.add(new MegaFightNet.Member(Component.empty(), 0, 0, true, false, false));
                continue;
            }
            boolean fainted = each.getCurrentHealth() <= 0 || f.fainted.contains(each.getUuid());
            boolean current = pk != null && pk.getUuid().equals(each.getUuid());
            party.add(new MegaFightNet.Member(each.getDisplayName(false), each.getCurrentHealth(), each.getMaxHealth(), fainted, current,
                    !current && LevelCap.above(cap, each.getLevel())));
        }
        List<MegaFightNet.Bar> bars = new ArrayList<>();
        for (Fighter other : fighters.values()) {
            if (other == f || other.active() == null) continue;
            Combatant o = other.active();
            bars.add(new MegaFightNet.Bar(o.entity.getId(), (float) Mth.clamp(o.hp / Math.max(1, o.maxHp), 0, 1)));
        }
        List<MegaFightNet.OrbAt> orbsAt = new ArrayList<>();
        for (MegaOrbs.Orb o : orbs.orbs) {
            orbsAt.add(new MegaFightNet.OrbAt(o.id, (float) o.pos.x, (float) o.pos.y, (float) o.pos.z, (int) (tick - o.born)));
        }
        boolean isMega = pk != null && f.megaEvolved != null && f.megaEvolved.equals(pk.getUuid());
        long transformEnd = f.megaDoneAt;
        ServerPlayNetworking.send(p, new MegaFightNet.State(true, f.out, boss.entity.getId(), bossTitle, (float) boss.hp,
                (float) boss.maxHp, c == null ? -1 : c.entity.getId(), pk == null ? Component.empty() : pk.getDisplayName(false),
                pk == null ? "" : pk.getSpecies().getResourceIdentifier().toString(), pk == null ? "" : String.join(",", pk.getAspects()),
                pk == null ? 0 : pk.getLevel(), pk == null ? "GENDERLESS" : pk.getGender().name(),
                c != null ? (int) Math.ceil(c.hp) : pk != null ? pk.getCurrentHealth() : 0,
                c != null ? (int) c.maxHp : pk != null ? pk.getMaxHealth() : 0, c == null ? 0 : c.status, (float) f.mega,
                f.canMega && c != null, isMega, c != null && (c.action != null || f.megaDoneAt >= 0 || tick < f.readyAt), f.queued,
                recalled != null, moves, Math.max(0, (f.dodgeReady - tick) / 20f),
                Math.max(0, (Math.max(f.switchReady, transformEnd) - tick) / 20f),
                Math.max(0, (Math.max(recalled != null ? f.recallBackAt : f.recallReady, transformEnd) - tick) / 20f), party, bars, orbsAt,
                (float) f.trainerHp, (float) Fighter.TRAINER_MAX, (float) f.most, phase,
                formsDone > 0 || changes ? 3 | formsDone << 4 : PHASES.length + 1, boss.stunned(tick), marks(f), (float) wallCentre.x,
                (float) wallCentre.y, (float) wallCentre.z, (float) wallRadius, Math.max(0, (f.itemReady - tick) / 20f), paused,
                f.ails.bits(tick), act != null));
    }

    String describe() {
        return bossName.getString() + " " + (int) boss.hp + "/" + (int) boss.maxHp + " HP, " + fighters.size() + " player(s)";
    }
}
