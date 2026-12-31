package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.pokemon.Pokemon;
import com.google.gson.*;
import dev.raiddenplus.megaden.UnsetMegas;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Stream;

final class ZaBosses {
    record ShotDefinition(int id, double speed, double life, double distance, int shape, double radius, double height, int motion,
            double homing, boolean scalesWithBoss, int landingShot, int childShot, double childDelay, boolean dropsChildAtOnce,
            double hitInterval, int hitFlags, int trainerDamage, double growth, double growthSeconds, String arenaObject, boolean hasLook,
            @Nullable Special special) {
        static final int RAY = 4;

        ShotDefinition(int id, double speed, double life, double distance, int shape, double radius, double height, int motion,
                double homing, boolean scalesWithBoss, int landingShot, int childShot, double childDelay, boolean dropsChildAtOnce,
                double hitInterval, int hitFlags, int trainerDamage, double growth, double growthSeconds, String arenaObject,
                boolean hasLook) {
            this(id, speed, life, distance, shape, radius, height, motion, homing, scalesWithBoss, landingShot, childShot, childDelay,
                    dropsChildAtOnce, hitInterval, hitFlags, trainerDamage, growth, growthSeconds, arenaObject, hasLook, null);
        }

        boolean canHurt() { return hitFlags != 0; }
        boolean hurtsPokemon() { return (hitFlags & 1) != 0; }
        boolean hurtsTrainers() { return (hitFlags & 2) != 0; }

        ShotDefinition withLife(double seconds) {
            return new ShotDefinition(id, speed, seconds, distance, shape, radius, height, motion, homing, scalesWithBoss, landingShot,
                    childShot, childDelay, dropsChildAtOnce, hitInterval, hitFlags, trainerDamage, growth, growthSeconds, arenaObject,
                    hasLook, special);
        }

        double getLifeSeconds() {
            if (life > 0) return life;
            if (speed > 0 && distance > 0) return distance / speed;
            return speed > 0 ? 3 : 0.3;
        }
    }

    record Special(int[] rainFrames, int rainShot, double rainHeight, double rainSpread, double[][] path, int trailShot, int trailEndFrame,
            double @Nullable [] bandDirection) {
        boolean hasRain() { return rainFrames.length > 0; }
        boolean hasPath() { return path.length > 0; }

        double[] getPathPos(double frame) {
            for (int i = 1; i < path.length; i++) {
                if (frame >= path[i][0]) continue;
                double[] before = path[i - 1];
                double[] after = path[i];
                double progress = Math.clamp((frame - before[0]) / (after[0] - before[0]), 0, 1);
                return new double[]{before[1] + (after[1] - before[1]) * progress, before[2] + (after[2] - before[2]) * progress};
            }
            return new double[]{path[path.length - 1][1], path[path.length - 1][2]};
        }
    }

    record Health(double[][] hpScales, double @Nullable [] statMultipliers, double[] staggerShares, List<Integer> stunningStaggers,
            Map<String, Double> damageChecks) {
        double getHpScale(int level) {
            if (level <= hpScales[0][0]) return hpScales[0][1];
            for (int i = 1; i < hpScales.length; i++) {
                if (level <= hpScales[i][0]) {
                    return hpScales[i - 1][1] + (hpScales[i][1] - hpScales[i - 1][1]) * (level - hpScales[i - 1][0])
                            / (hpScales[i][0] - hpScales[i - 1][0]);
                }
            }
            return hpScales[hpScales.length - 1][1];
        }
    }

    record ShotCue(int frame, int shotId, int count, String source, Vec3 offset, Vec3 rotation, Vec3 firstRotation, Vec3 rotationStep,
            String targetPoint, String requiredTags) {}

    record Span(int from, int to, String requiredTags) {
        boolean contains(int frame) { return frame >= from && frame < to; }
    }

    record Tag(int frame, String tag, boolean isAdded, String requiredTags) {}
    record Jump(Span window, String tag, int targetFrame) {}
    record AnimationCue(int frame, int id, String requiredTags) {}
    record Hold(int frame, boolean isCharge, String requiredTags) {}
    record Turn(int from, int to, double degrees, String requiredTags) {}
    record Step(int from, int to, Vec3 offset, boolean isRelative, String requiredTags) {}

    record Stage(int endFrame, List<ShotCue> shots, List<Span> facingSpans, List<Span> hiddenSpans, List<Tag> tags, List<Jump> jumps,
            List<Hold> holds, List<AnimationCue> anims, List<Turn> turns, List<Step> steps, String arena) {
        private boolean needsStage() {
            return !hiddenSpans.isEmpty() || !shots.isEmpty()
                    && (!jumps.isEmpty() || !turns.isEmpty()
                    || tags.stream().anyMatch(tag -> tag.tag.startsWith("MegaWaza") || tag.tag.startsWith("DPSCheck"))
                    || shots.stream().anyMatch(shoot -> DEFS.containsKey(shoot.shotId) && DEFS.get(shoot.shotId).special != null
                    || !shoot.targetPoint.isEmpty() || !shoot.requiredTags.isEmpty() || shoot.frame != shots.getFirst().frame));
        }
    }

    static final String ZYGARDE = "zygarde";
    static final String CELLS_10 = ZYGARDE + "10";
    static final String CELLS_50 = ZYGARDE + "50";
    static final String COMPLETE = ZYGARDE + "100";
    static final String ZYGARDE_MEGA = ZYGARDE + "mega";
    static final String ABSOL = "absol";
    static final String ABSOL_Z = ABSOL + "z";
    private static final String FOLDER = "/data/raid_den_plus/za/";
    private static final String FIGHTS_FILE = FOLDER + "bosses.json";
    private static final String SIZES_FILE = FOLDER + "sizes.json";
    private static final String BOUNCE_LANDING_SHOT = "1006";
    private static final Map<String, Health> HEALTHS = BattleMoveFiles.readWithAddons(FOLDER + "health.json", json -> parseHealth(json));
    private static final Map<String, double[]> SIZES = new HashMap<>();
    private static final Map<Integer, ShotDefinition> DEFS = new HashMap<>();
    private static final Map<Integer, Stage> STAGES = new HashMap<>();
    private static final Map<String, Map<String, Vec3>> POINTS = new HashMap<>();
    private static final Map<String, Map<String, List<String>>> GROUPS = new HashMap<>();
    private static final Map<String, JsonArray> NODES = new HashMap<>();
    private static final Map<String, JsonArray> ROOTS = new HashMap<>();

    static {
        AddonFiles.forEachEntry(SIZES_FILE, AddonFiles.read(SIZES_FILE, false), (id, size) -> SIZES.put(id, toDoubles(size)));
        JsonObject all = AddonFiles.read(FIGHTS_FILE, true);
        JsonObject shots = all.getAsJsonObject("shots");
        JsonObject landing = shots.getAsJsonObject(BOUNCE_LANDING_SHOT);
        // The game's data doesn't have any damage for landing after a bounce
        landing.addProperty("r", 2.5);
        landing.addProperty("hurts", 3);
        landing.addProperty("pd", 80);
        AddonFiles.forEachEntry(FIGHTS_FILE, shots,
                (id, o) -> DEFS.put(Integer.parseInt(id), parseShot(Integer.parseInt(id), o.getAsJsonObject())));
        AddonFiles.forEachEntry(FIGHTS_FILE, all.getAsJsonObject("moves"),
                (id, o) -> STAGES.put(Integer.parseInt(id), parseStage(o.getAsJsonObject())));
        STAGES.values().removeIf(stage -> !stage.needsStage());
        AddonFiles.forEachEntry(FIGHTS_FILE, all.getAsJsonObject("points"), (arena, o) -> POINTS.put(arena, toMap(o, ZaBosses::toVec)));
        AddonFiles.forEachEntry(FIGHTS_FILE, all.getAsJsonObject("groups"), (arena, o) -> GROUPS.put(arena,
                toMap(o, names -> names.getAsJsonArray().asList().stream().map(JsonElement::getAsString).toList())));
        JsonObject trees = all.getAsJsonObject("trees");
        AddonFiles.forEachEntry(FIGHTS_FILE, trees.getAsJsonObject("nodes"), (id, element) -> NODES.put(id, element.getAsJsonArray()));
        AddonFiles.forEachEntry(FIGHTS_FILE, trees.getAsJsonObject("roots"),
                (species, element) -> ROOTS.put(species, element.getAsJsonArray()));
        ROOTS.values().removeIf(JsonArray::isEmpty);
    }

    private ZaBosses() {}

    static @Nullable Stage getStage(int move) { return STAGES.get(move); }
    static @Nullable ShotDefinition getDef(int id) {
        if (id == 0) return null;
        return DEFS.get(id);
    }

    static @Nullable Vec3 getPoint(String arena, String name) {
        return POINTS.getOrDefault(arena, Map.of()).get(name);
    }

    static List<String> getGroup(String arena, String name) {
        return GROUPS.getOrDefault(arena, Map.of()).getOrDefault(name, List.of());
    }

    static @Nullable JsonArray getNode(String id) { return NODES.get(id); }
    static @Nullable JsonArray getTrees(String species) { return ROOTS.get(species); }
    static double @Nullable [] getSize(String species) { return SIZES.get(species); }

    static Health getHealth(String key, String dex) {
        return HEALTHS.getOrDefault(key, HEALTHS.getOrDefault(dex, HEALTHS.get("")));
    }

    static String getFormKey(Pokemon pokemon) {
        // Unset Megas can't use any of this, it wasn't made for them
        if (UnsetMegas.isMarked(pokemon)) return "";
        String species = pokemon.getSpecies().getResourceIdentifier().getPath();
        Set<String> aspects = pokemon.getAspects();
        if (species.equals(ABSOL)) {
            if (aspects.stream().anyMatch(aspect -> aspect.startsWith("mega") && aspect.endsWith("_z"))) return ABSOL_Z;
            return ABSOL;
        }
        if (!species.equals(ZYGARDE)) return species;
        if (aspects.contains("10-percent")) return CELLS_10;
        if (aspects.contains("complete-percent") || isMega(pokemon)) return COMPLETE;
        return CELLS_50;
    }

    private static boolean isMega(Pokemon pokemon) {
        return pokemon.getAspects().stream().anyMatch(aspect -> aspect.startsWith("mega"));
    }

    static boolean isWholeZygardeFight(Pokemon pokemon) {
        return isMega(pokemon) && getFormKey(pokemon).equals(COMPLETE);
    }

    static String getSizeKey(Pokemon pokemon) {
        if (isWholeZygardeFight(pokemon)) return ZYGARDE_MEGA;
        return getFormKey(pokemon);
    }

    // If a fight goes through all of Zygarde's forms then the smaller ones have their own HP
    static double getFormHpShare(Pokemon pokemon, String key) {
        int baseHp = 216;
        if (isWholeZygardeFight(pokemon)) {
            if (key.equals(CELLS_10)) baseHp = 54;
            else if (key.equals(CELLS_50)) baseHp = 108;
            else baseHp = 216;
        }

        double level = pokemon.getLevel();
        return ((baseHp * 2 + 31) * level / 100 + level + 10) / ((216 * 2 + 31) * level / 100 + level + 10);
    }

    private static Health parseHealth(JsonObject json) {
        double[][] hp = json.getAsJsonArray("hp").asList().stream().map(ZaBosses::toDoubles).toArray(double[][]::new);
        return new Health(hp, json.has("stats") ? toDoubles(json.get("stats")) : null, toDoubles(json.get("stagger")),
                AddonFiles.streamList(json, "down").map(JsonElement::getAsInt).toList(),
                toMap(json.get("checks"), JsonElement::getAsDouble));
    }

    private static ShotDefinition parseShot(int id, JsonObject json) {
        JsonArray growth = json.getAsJsonArray("grow");
        double growsTo = 1;
        double growthSeconds = 0;
        if (growth != null) {
            growsTo = growth.get(0).getAsDouble();
            growthSeconds = growth.get(1).getAsDouble() / 30;
        }
        String arenaObject = json.has("thing") ? json.get("thing").getAsString() : "";
        return new ShotDefinition(id, getNumber(json, "v"), getNumber(json, "life"), getNumber(json, "dist"), (int) getNumber(json, "shape"),
                getNumber(json, "r"), getNumber(json, "h"), (int) getNumber(json, "move"), getNumber(json, "turn"),
                getNumber(json, "size") != 0, (int) getNumber(json, "land"), (int) getNumber(json, "child"), getNumber(json, "every"),
                getNumber(json, "now") != 0, getNumber(json, "iv"), (int) getNumber(json, "hurts"), (int) getNumber(json, "pd"), growsTo,
                growthSeconds, arenaObject, json.has("look"), parseSpecial(json));
    }

    private static @Nullable Special parseSpecial(JsonObject json) {
        if (!json.has("rain") && !json.has("trace") && !json.has("band")) return null;
        JsonObject rain = json.has("rain") ? json.getAsJsonObject("rain") : new JsonObject();
        return new Special(AddonFiles.streamList(rain, "at").mapToInt(JsonElement::getAsInt).toArray(), (int) getNumber(rain, "shot"),
                getNumber(rain, "high"), getNumber(rain, "spread"), getRows(json, "trace").map(ZaBosses::toDoubles).toArray(double[][]::new),
                (int) getNumber(json, "trail"), (int) getNumber(json, "until"), json.has("band") ? toDoubles(json.get("band")) : null);
    }

    private static Stage parseStage(JsonObject json) {
        List<ShotCue> shots = getRows(json, "shots")
                .map(row -> new ShotCue(getInt(row, 0), getInt(row, 1), Math.max(1, getInt(row, 2)), row.get(3).getAsString(),
                getVec(row, 4), getVec(row, 5), getVec(row, 6), getVec(row, 7), getText(row, 8).equals("0") ? "" : getText(row, 8),
                getText(row, 9))).toList();
        List<Tag> tags = getRows(json, "tags").flatMap(row -> {
            Tag tag = new Tag(getInt(row, 0), row.get(2).getAsString(), getInt(row, 3) != 0, getText(row, 4));
            if (tag.tag.equals(MegaFight.INVINCIBLE_TAG)) {
                return Stream.of(tag, new Tag(getInt(row, 1), tag.tag, false, tag.requiredTags));
            }
            return Stream.of(tag);
        }).toList();
        return new Stage((int) getNumber(json, "end"), shots, parseSpans(json, "face"), parseSpans(json, "gone"), tags,
                getRows(json, "jumps").map(row -> new Jump(new Span(getInt(row, 0), getInt(row, 1), getText(row, 4)),
                row.get(2).getAsString(), getInt(row, 3))).toList(),
                getRows(json, "holds").map(row -> new Hold(getInt(row, 0), row.get(1).getAsString().equals("charge"),
                getText(row, 2))).toList(),

                getRows(json, "anims").map(row -> new AnimationCue(getInt(row, 0), getInt(row, 1), getText(row, 2))).toList(),
                getRows(json, "turns").map(row -> new Turn(getInt(row, 0), getInt(row, 1), row.get(2).getAsDouble(),
                getText(row, 3))).toList(),
                getRows(json, "steps").map(row -> new Step(getInt(row, 0), getInt(row, 1), getVec(row, 2), getInt(row, 3) != 0,
                getText(row, 4))).toList(),
                json.has("arena") ? json.get("arena").getAsString() : "");
    }

    private static List<Span> parseSpans(JsonObject json, String key) {
        return getRows(json, key).map(row -> new Span(getInt(row, 0), getInt(row, 1), getText(row, 2))).toList();
    }

    private static Stream<JsonArray> getRows(JsonObject json, String key) {
        return AddonFiles.streamList(json, key).map(JsonElement::getAsJsonArray);
    }

    private static int getInt(JsonArray row, int i) { return row.get(i).getAsInt(); }

    private static String getText(JsonArray row, int i) {
        if (row.size() > i) return row.get(i).getAsString();
        return "";
    }

    private static Vec3 getVec(JsonArray row, int i) {
        if (row.size() > i) return toVec(row.get(i));
        return Vec3.ZERO;
    }

    private static double getNumber(JsonObject json, String key) {
        return json.has(key) ? json.get(key).getAsDouble() : 0;
    }

    private static double[] toDoubles(JsonElement element) {
        return element.getAsJsonArray().asList().stream().mapToDouble(JsonElement::getAsDouble).toArray();
    }

    private static Vec3 toVec(JsonElement element) {
        if (!element.isJsonArray()) return Vec3.ZERO;
        JsonArray coordinates = element.getAsJsonArray();
        return new Vec3(coordinates.get(0).getAsDouble(), coordinates.get(1).getAsDouble(), coordinates.get(2).getAsDouble());
    }

    private static <T> Map<String, T> toMap(JsonElement all, Function<JsonElement, T> reader) {
        Map<String, T> result = new HashMap<>();
        all.getAsJsonObject().asMap().forEach((key, element) -> result.put(key, reader.apply(element)));
        return result;
    }
}
