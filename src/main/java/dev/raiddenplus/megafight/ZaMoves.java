package dev.raiddenplus.megafight;

import com.google.gson.*;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.stream.Stream;

public final class ZaMoves {
    public record Bullet(double velocity, double life, double distance, double homing, int shape, double radius, double height,
            boolean scalesWithAttacker) {
        public double getLifeSeconds() {
            if (life > 0) return life;
            if (velocity > 0 && distance > 0) return distance / velocity;
            return velocity > 0 ? 2.0 : 0.3;
        }

        public double getHitRadius() { return Math.max(0.25, radius); }
    }

    public record Attack(double hitInterval, boolean hitOnce, List<Bullet> bullets, boolean groundOnly, int landingAttack,
            int playerDamage) {}
    public record StatChange(int stat, int value, int chance) {}

    public record MoveExtras(double heal, double drain, double recoil, double hpCost, boolean curesStatus, boolean isAimed,
            List<StatChange> userStatChanges) {
        static final MoveExtras NONE = new MoveExtras(0, 0, 0, 0, false, false, List.of());
    }

    public static final class Move implements Cloneable {
        public final String id;
        public int number;
        public String name = "";
        public String category = "";
        public int target;
        public int type;
        public int damageType;
        public int power;
        public int critRank;
        public int hitChance;
        public int playerDamage;
        public int statusId;
        public int statusChance;
        public int statusTurns;
        public List<StatChange> statChanges = List.of();
        public boolean affectsUser;
        public MoveExtras extras = MoveExtras.NONE;

        public int chargeFrames;
        public int loopFrames;
        public int motion;
        public double cooldownSeconds;
        public double megaGain;
        public double effectSeconds;
        public double rangeMin, rangeMax;
        public double effectiveRange;
        public int approach;
        public int shotsMin, shotsMax;
        public int origin;
        public double offsetX, offsetY, offsetZ;
        public List<Attack> attacks = List.of();

        Move(String id) { this.id = id; }

        public boolean isStatus() { return "status".equals(category) || power <= 0; }

        public boolean isPhysical() {
            return damageType == 1 || damageType != 2 && "physical".equals(category);
        }

        public boolean changesUserStats(StatChange rank) {
            return affectsUser || target == 7 || rank.value > 0;
        }

        public double getReach() {
            return rangeMax > 0 ? rangeMax : 99;
        }

        Move withChargeFrames(int frames) { return withTiming(frames, rangeMax, cooldownSeconds); }

        Move withType(int newType) {
            if (newType == type) return this;
            Move changed = copy();
            changed.type = newType;
            return changed;
        }

        Move withPowerScale(double scale) {
            Move changed = copy();
            changed.power = (int) Math.round(power * scale);
            return changed;
        }

        Move withTiming(int frames, double range, double cooldown) {
            Move changed = copy();
            changed.chargeFrames = frames;
            changed.rangeMax = range;
            changed.cooldownSeconds = cooldown;
            return changed;
        }

        private Move copy() {
            try {
                return (Move) clone();
            } catch (CloneNotSupportedException e) {
                throw new AssertionError(e);
            }
        }
    }

    public record Settings(double randomAmplitude, double wildBattleMultiplier, double sameTypeMultiplier, double criticalMultiplier,
            double[] typeMultipliers, double[] plusTypeMultipliers, double[] megaBossTypeMultipliers, int[] critOdds) {}

    public static final int MOVE_IN_PLACE = 0;
    public static final int MOVE_RUN_IN = 1;
    public static final int MOVE_RANGED = 3;

    // Where the move happens. These are the numbers that Z-A uses
    static final int ORIGIN_USER = 0;
    static final int ORIGIN_TARGET = 1;
    static final int ORIGIN_RUSH = 2;
    static final int ORIGIN_USER_FLOOR = 4;
    static final int ORIGIN_TARGET_FLOOR = 5;
    static final int ORIGIN_UNDERGROUND = 6;
    static final int ORIGIN_SKY = 7;

    private static final String FOLDER = "/data/raid_den_plus/za/";
    private static final String MOVES_FILE = FOLDER + "moves.json";
    private static final String OWN_MOVES_FILE = FOLDER + "own_moves.json";
    private static final String MORE_MOVES_FILE = FOLDER + "more_moves.json";
    private static final String BOSS_MOVES_FILE = FOLDER + "boss_moves.json";
    private static final JsonArray SELF_LOWERING_MOVES;
    private static final JsonObject TRICK_ROOM;
    private static final Settings SETTINGS = parseSettings(AddonFiles.read(FOLDER + "settings.json", false));
    private static final Map<String, Move> MOVES = new HashMap<>();
    private static final Map<String, Move> BOSS_VERSIONS = new HashMap<>();
    private static final Map<String, Move> PLUS_VERSIONS = new HashMap<>();
    private static final Map<String, Move> OWN_MOVES = new HashMap<>();
    private static final Map<String, Move> EXTRA_MOVES = new HashMap<>();
    private static final Map<Integer, Move> MOVES_BY_NUMBER = new HashMap<>();
    private static final Map<String, List<Move>> BOSS_MOVES = new HashMap<>();
    private static final Map<String, List<Move>> CHOSEN_BOSS_MOVES = new HashMap<>();

    static {
        JsonObject main = AddonFiles.read(MOVES_FILE, true);
        JsonObject more = AddonFiles.read(MORE_MOVES_FILE, true);
        SELF_LOWERING_MOVES = more.getAsJsonArray("lowers");
        TRICK_ROOM = more.getAsJsonObject("trickroom");
        AddonFiles.forEachEntry(MOVES_FILE, main.getAsJsonObject("moves"), (id, element) -> {
            JsonObject json = element.getAsJsonObject();
            MOVES.put(id, parseMove(id, json));
            if (json.has("boss")) BOSS_VERSIONS.put(id, parseMove(id, applyChanges(json, json.getAsJsonObject("boss"))));
            if (json.has("plus")) PLUS_VERSIONS.put(id, parseMove(id, applyChanges(json, json.getAsJsonObject("plus"))));
        });
        for (Move move : MOVES.values()) MOVES_BY_NUMBER.put(move.number, move);
        AddonFiles.forEachEntry(MOVES_FILE, main.getAsJsonObject("boss"), (num, element) -> {
            Move move = parseMove(getText(element.getAsJsonObject(), "base"), element.getAsJsonObject());
            MOVES_BY_NUMBER.put(move.number, move);
        });
        AddonFiles.forEachEntry(OWN_MOVES_FILE, AddonFiles.read(OWN_MOVES_FILE, false), (id, element) -> addMove(OWN_MOVES, id, element));
        AddonFiles.forEachEntry(MOVES_FILE, main.getAsJsonObject("bosses"),
                (key, nums) -> BOSS_MOVES.put(key, nums.getAsJsonArray().asList().stream().map(num -> MOVES_BY_NUMBER.get(num.getAsInt()))
                .filter(move -> move != null && !move.id.isEmpty()).toList()));
        AddonFiles.forEachEntry(MORE_MOVES_FILE, more.getAsJsonObject("moves"), (id, element) -> {
            if (!MOVES.containsKey(id)) addMove(EXTRA_MOVES, id, element);
        });
        AddonFiles.forEachEntry(BOSS_MOVES_FILE, AddonFiles.read(BOSS_MOVES_FILE, false), (species, ids) -> CHOSEN_BOSS_MOVES.put(species,
                ids.getAsJsonArray().asList().stream().map(id -> MOVES.get(id.getAsString())).filter(Objects::nonNull)
                        .map(move -> BOSS_VERSIONS.getOrDefault(move.id, move)).toList()));
    }

    private ZaMoves() {}

    public static @Nullable Move get(@Nullable String id) {
        if (id == null) return null;
        return MOVES.get(id.toLowerCase(Locale.ROOT));
    }

    public static @Nullable Move getUsable(@Nullable String id) {
        Move move = get(id);
        if (move != null || id == null) return move;
        return EXTRA_MOVES.get(id.toLowerCase(Locale.ROOT));
    }

    static List<String> getUsableIds() {
        return Stream.concat(MOVES.keySet().stream(), EXTRA_MOVES.keySet().stream()).toList();
    }

    // Trick Room makes the slow moves fast and the fast ones slow
    static int swapSpeed(int ticks) {
        return Math.clamp(2L * (int) getNumber(TRICK_ROOM, "middle") - ticks, (int) getNumber(TRICK_ROOM, "least"),
                (int) getNumber(TRICK_ROOM, "most"));
    }

    static boolean isExtraMove(String id) { return EXTRA_MOVES.containsKey(id); }

    public static @Nullable Move getForBoss(@Nullable String id) {
        Move move = get(id);
        if (move == null) return null;
        return BOSS_VERSIONS.getOrDefault(move.id, move);
    }

    static @Nullable Move getOwnMove(String id) { return OWN_MOVES.get(id); }
    public static Move getPlusVersion(Move move) { return PLUS_VERSIONS.getOrDefault(move.id, move); }
    public static Map<String, Move> getAll() { return Collections.unmodifiableMap(MOVES); }
    public static @Nullable Move getByNumber(int number) { return MOVES_BY_NUMBER.get(number); }

    public static List<Move> getBossMoves(String species) {
        return BOSS_MOVES.getOrDefault(species.toLowerCase(Locale.ROOT), List.of());
    }

    static List<Move> getChosenBossMoves(String species) {
        return CHOSEN_BOSS_MOVES.getOrDefault(species.toLowerCase(Locale.ROOT), List.of());
    }

    public static Settings getSettings() { return SETTINGS; }

    private static void addMove(Map<String, Move> moves, String id, JsonElement element) {
        Move move = parseMove(id, element.getAsJsonObject());
        moves.put(id, move);
        MOVES_BY_NUMBER.putIfAbsent(move.number, move);
    }

    private static JsonObject applyChanges(JsonObject move, JsonObject changes) {
        JsonObject changed = move.deepCopy();
        for (String key : List.of("type", "dmg", "pow", "crit", "sick", "ranks")) changed.remove(key);
        changes.asMap().forEach(changed::add);
        if (changes.has("shots")) for (String key : List.of("smin", "smax")) changed.getAsJsonObject("rt").add(key, changes.get("shots"));
        return changed;
    }

    static Move parseMove(String id, JsonObject json) {
        JsonObject runtime = json.has("rt") ? json.getAsJsonObject("rt") : new JsonObject();
        double[] status = getThreeNumbers(json, "sick");
        double[] offset = getThreeNumbers(runtime, "off");
        List<StatChange> statChanges = parseStatChanges(json, "ranks");
        MoveExtras extras = json.has("more") ? parseExtras(json.getAsJsonObject("more")) : MoveExtras.NONE;
        if (SELF_LOWERING_MOVES.contains(new JsonPrimitive(id))) {
            extras = new MoveExtras(0, 0, 0, 0, false, false, statChanges.stream().filter(rank -> rank.value < 0).toList());
            statChanges = statChanges.stream().filter(rank -> rank.value >= 0).toList();
        }

        Move move = new Move(id);
        move.number = (int) getNumber(json, "id");
        move.name = getText(json, "name");
        move.category = getText(json, "cat");
        move.target = (int) getNumber(json, "target");
        move.type = (int) getNumber(json, "type");
        move.damageType = (int) getNumber(json, "dmg");
        move.power = (int) getNumber(json, "pow");
        move.critRank = (int) getNumber(json, "crit");
        move.playerDamage = (int) getNumber(json, "pd");
        move.statusId = (int) status[0];
        move.statusChance = (int) status[1];
        move.statusTurns = (int) status[2];
        move.statChanges = statChanges;
        move.affectsUser = json.has("self") && json.get("self").getAsBoolean();
        move.attacks = AddonFiles.streamList(json, "atk").map(element -> parseAttack(element.getAsJsonObject())).toList();
        move.extras = extras;

        move.chargeFrames = (int) getNumber(runtime, "charge");
        move.loopFrames = (int) getNumber(runtime, "loop");
        move.motion = (int) getNumber(runtime, "mot");
        move.cooldownSeconds = getNumber(runtime, "recast");
        move.megaGain = getNumber(runtime, "mega");
        move.effectSeconds = getNumber(runtime, "eff");
        move.rangeMin = getNumber(runtime, "rmin");
        move.rangeMax = getNumber(runtime, "rmax");
        move.effectiveRange = getNumber(runtime, "near");
        move.approach = (int) getNumber(runtime, "mt");
        move.shotsMin = (int) getNumber(runtime, "smin");
        move.shotsMax = (int) getNumber(runtime, "smax");
        move.hitChance = (int) getNumber(runtime, "hit");
        move.origin = (int) getNumber(runtime, "origin");
        move.offsetX = offset[0];
        move.offsetY = offset[1];
        move.offsetZ = offset[2];
        return move;
    }

    private static Attack parseAttack(JsonObject json) {
        List<Bullet> bullets = AddonFiles.streamList(json, "b").map(JsonElement::getAsJsonObject)
                .map(bullet -> new Bullet(getNumber(bullet, "v"), getNumber(bullet, "life"), getNumber(bullet, "dist"),
                getNumber(bullet, "homing"), (int) getNumber(bullet, "shape"), getNumber(bullet, "r"), getNumber(bullet, "h"),
                getNumber(bullet, "aSize") != 0)).toList();
        return new Attack(getNumber(json, "iv"), getNumber(json, "once") != 0, bullets, getNumber(json, "ground") != 0,
                (int) getNumber(json, "land"), (int) getNumber(json, "pd"));
    }

    private static MoveExtras parseExtras(JsonObject json) {
        return new MoveExtras(getNumber(json, "heal"), getNumber(json, "drain"), getNumber(json, "recoil"), getNumber(json, "cost"),
                getNumber(json, "cure") != 0, getNumber(json, "aimed") != 0, parseStatChanges(json, "own"));
    }

    private static List<StatChange> parseStatChanges(JsonObject json, String key) {
        return AddonFiles.streamList(json, key).map(JsonElement::getAsJsonArray)
                .map(array -> new StatChange(array.get(0).getAsInt(), array.get(1).getAsInt(), array.get(2).getAsInt())).toList();
    }

    private static double[] getThreeNumbers(JsonObject json, String key) {
        return Arrays.copyOf(AddonFiles.streamList(json, key).limit(3).mapToDouble(JsonElement::getAsDouble).toArray(), 3);
    }

    private static double getNumber(JsonObject json, String key) {
        if (!(json.get(key) instanceof JsonPrimitive primitive)) return 0;
        if (primitive.isBoolean()) {
            return primitive.getAsBoolean() ? 1 : 0;
        }
        return primitive.getAsDouble();
    }

    private static String getText(JsonObject json, String key) {
        if (json.get(key) instanceof JsonPrimitive primitive) return primitive.getAsString();
        return "";
    }

    private static Settings parseSettings(JsonObject json) {
        return new Settings(getPercent(json, "damage_per_random_amplitude"), getPercent(json, "damage_per_wild_battle"),
                getPercent(json, "damage_per_type_match"), getPercent(json, "damage_per_critical"),
                parseTypeMultipliers(json, "damage_per_type_aff"), parseTypeMultipliers(json, "damage_per_type_aff_plus"),
                parseTypeMultipliers(json, "damage_per_mega_type_aff"),
                AddonFiles.streamList(json, "critical_rank_ratio").mapToInt(JsonElement::getAsInt).toArray());
    }

    private static double[] parseTypeMultipliers(JsonObject json, String key) {
        return Stream.of("1_8", "1_4", "1_2", "1", "2", "4", "8")
                .mapToDouble(matchup -> getPercent(json.getAsJsonObject(key), "per_type_" + matchup)).toArray();
    }

    private static double getPercent(JsonObject json, String key) {
        return json.get(key).getAsDouble() / 100;
    }
}
