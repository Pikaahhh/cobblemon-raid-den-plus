package dev.raiddenplus.megafight;

import com.google.gson.*;
import com.google.gson.annotations.SerializedName;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.resources.Resource;
import org.jetbrains.annotations.Nullable;
import org.slf4j.LoggerFactory;

import java.io.*;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

final class FxScripts {
    static final double FPS = 60;
    private static final String FOLDER = "/assets/raid_den_plus/mega_fx/";
    // Which part of a move a layer shows in
    static final int CHARGE = 0;
    static final int RELEASE = 1;
    static final int SHOT = 2;
    static final int SPENT = 3;
    static final int HIT = 4;
    static final int DASH = 5;
    static final int FALL = 6;

    // Where a layer goes
    static final int FEET = 0;
    static final int FRONT = 1;
    static final int AREA = 2;
    static final int HEAD = 3;
    static final int TRAIL = 4;
    static final int SPOT = 6;
    static final int BODY = 7;
    static final int UNDER = 8;
    static final int TOP = 9;
    static final int STRUCK = 10;
    static final int FIELD = 11;
    static final int DOOR = 12;

    // What a layer gets drawn as
    static final int SPRITE = 0;
    static final int STREAK = 1;
    static final int UP = 2;
    static final int FLAT = 3;
    static final int BAND = 4;
    static final int BOULDER = 5;
    static final int SPIKE = 6;
    static final int BEAM = 7;
    static final int RING = 9;
    static final int QUAD = 10;
    static final int CREST = 11;
    static final int SHEET = 12;

    static final int HELD = 21;
    static final int RIBBON = 22;
    static final int MODEL = 23;
    static final int PLANE = 24;
    static final int CARD = 25;
    static final int TUBE = 26;
    static final int SOLID = 27;
    static final int WAKE = 28;

    // Which way a layer spins
    static final int BY_WIDTH = 1;
    static final int BY_LENGTH = 2;
    static final int BY_UP = 3;
    static final int BY_PATH = 4;
    static final int BY_ANY = 5;

    static final int FLYING_SHOTS = 1;
    static final int STILL_SHOTS = 2;

    static final int WITH_PARENT = 0;
    static final int AFTER_PARENT = 1;

    static final int VOLUME_RING = 1;
    static final int VOLUME_SPACED_RING = 2;
    static final int VOLUME_DISC = 3;
    static final int VOLUME_BALL = 7;
    static final int VOLUME_BOX = 10;
    static final int VOLUME_STAR = 20;
    static final int VOLUME_UPRIGHT_RING = 21;
    static final int VOLUME_SPIRAL = 22;
    static final int VOLUME_EXACT_RING = 23;
    static final int VOLUME_EXACT_UPRIGHT_RING = 24;

    static final int WAKE_FLAT = 1;
    static final int WAKE_TO_CAMERA = 2;
    static final int WAKE_TO_CENTRE = 3;

    static final int FAR_END = 1;
    static final int NEAR_END = 2;

    // Colours that come from the move's type
    static final int TYPE_MAIN = -1;
    static final int TYPE_LIGHT = -2;
    static final int TYPE_DARK = -3;

    static final class Piece {
        int frameCount;
        int turnCount;
        int atlasIndex;
        int largestSize;
        float fps;
        float pixelU, pixelV;
        int[] sheetX, sheetY;
        int[] widths;
        int[] heights;
        int[] columns;
        int[] frameSpacing;
        int[][][] edges;

        int closestSize(double texels) {
            int best = 0;
            for (int i = 1; i < widths.length; i++) {
                if (Math.abs(Math.max(widths[i], heights[i]) - texels) < Math.abs(Math.max(widths[best], heights[best]) - texels)) best = i;
            }
            return best;
        }
    }

    // The names are short because there's thousands of these in the mega_fx files
    static final class Layer {
        @SerializedName("ev") int trigger;
        @SerializedName("on") int anchor;
        @SerializedName("draw") int drawStyle;
        @SerializedName("of") int shotKind;
        @SerializedName("turn") int turnPart;
        int parent = -1;
        @SerializedName("tilt") int tiltSteps;
        @SerializedName("set") int standMode;
        @SerializedName("steps") int tiers;
        @SerializedName("nth") int onlyNth;
        @SerializedName("n") int count = 1;
        @SerializedName("per") int countAtOnce = 1;
        @SerializedName("seg") int sideCount = -1;
        @SerializedName("vol") int volume;
        @SerializedName("axis") int spinAxis;
        @SerializedName("shut") int closedEnds = 3;
        @SerializedName("lies") int wakeFacing;
        @SerializedName("at") int childTiming;
        @SerializedName("col") int[] colours = {0xFFFFFF};
        @SerializedName("add") boolean isGlowing;
        @SerializedName("hold") boolean staysUntilEnd;
        @SerializedName("floor") boolean stopsAtFloor;
        @SerializedName("quarter") boolean hasRandomQuarterTurn;
        @SerializedName("mid") boolean isCentred;
        @SerializedName("plain") boolean isPlainBeam;
        @SerializedName("middle") boolean usesPictureMiddle;
        @SerializedName("fit") boolean fitsView;
        @SerializedName("flip") boolean flipsRandomly;
        @SerializedName("clear") boolean clearsView;
        @SerializedName("round") boolean goesAroundBody;
        @SerializedName("ply") boolean avoidsFlicker;
        @SerializedName("side") boolean mirrorsForCamera;
        @SerializedName("down") boolean pointsDown;
        @SerializedName("mark") boolean staysOnTarget;
        @SerializedName("steady") boolean keepsLevel;
        @SerializedName("grows") boolean growsWithBody;
        @SerializedName("even") boolean hasEvenSpeed;
        @SerializedName("light") boolean isEvenlyLit;
        @SerializedName("rim") boolean hasBrightRim;
        @SerializedName("backs") boolean showsOnlyInside;
        @SerializedName("thin") boolean keepsSmallPixels;
        @SerializedName("fight") boolean isMegaFightOnly;
        @SerializedName("home") boolean centresOnUser;
        @SerializedName("before") boolean staysInFrontOfTarget;
        @SerializedName("lands") boolean usesShotPosition;
        @SerializedName("hangs") boolean hangsAbove;
        @SerializedName("solid") boolean isSolid;
        @SerializedName("joins") boolean joinsUserToTarget;
        @SerializedName("toEye") boolean facesCamera;
        @SerializedName("tumble") boolean hasRandomTumble;
        @SerializedName("along") boolean pointsAlongPath;
        @SerializedName("stands") boolean staysUpright;
        @SerializedName("same") boolean spinsOneWay;
        @SerializedName("below") boolean showsOnlyFromBelow;
        @SerializedName("inside") boolean showsOnlyFromInside;
        @SerializedName("square") boolean snapsToBlocks;
        @SerializedName("reach") boolean reachesTarget;
        @SerializedName("clears") boolean stopsAtMouth;
        @SerializedName("rides") boolean ridesDash;
        @SerializedName("mine") boolean usesUserSize;
        @SerializedName("share") double maxViewShare;
        @SerializedName("yields") double maxHeightInFront;
        @SerializedName("cut") double pixelDensity = 1;
        @SerializedName("needs") double minTargetHeight;
        @SerializedName("orbit") double orbitSpeed;
        @SerializedName("apart") double beamSpacing;
        @SerializedName("fold") double foldAngle;
        @SerializedName("curl") double curlAngle;
        @SerializedName("dish") double bowlDepth;
        @SerializedName("near") double offsetToCamera;
        @SerializedName("aside") double offsetAside;
        @SerializedName("ran") double offsetAfterDash;
        @SerializedName("fits") double builtForUserHeight;
        @SerializedName("small") double minScale = FxScript.MIN_USER_SCALE;
        @SerializedName("wing") double wingAngle;
        @SerializedName("grip") double gripPoint = -1;
        @SerializedName("flow") double flowSpeed;
        @SerializedName("thick") double thickness = 0.125;
        @SerializedName("span") double wakeSeconds = 0.4;
        double phase;
        @SerializedName("toward") double maxTurnToCamera;
        @SerializedName("base") double builtForRadius;
        @SerializedName("least") double minRadius;
        @SerializedName("upto") double maxRadius = 1e9;
        @SerializedName("open") double animationSeconds;
        @SerializedName("haste") double fallEasing = 1.5;
        double slant;
        @SerializedName("onto") double ontoTarget;
        @SerializedName("fade") double fadeSeconds;
        @SerializedName("st") double startDelay;
        @SerializedName("every") double spawnInterval;
        @SerializedName("limit") double maxScale;
        @SerializedName("foe") double bossScale = 1;
        @SerializedName("dur") double spawnSeconds;
        double life = 0.5;
        double lean;
        @SerializedName("spin") double spinSpeed;
        @SerializedName("rot") double maxStartTurn;
        @SerializedName("spread") double pushSpread;
        @SerializedName("air") double speedKept = 1;
        @SerializedName("helix") double helixAngle;
        @SerializedName("drop") double fallFrom;
        @SerializedName("lr") double lifeRandomness;
        @SerializedName("sr") double sizeRandomness;
        @SerializedName("v") double speed;
        @SerializedName("g") double gravity;
        @SerializedName("r") MutableVec volumeSize = new MutableVec();
        @SerializedName("off") MutableVec offset = new MutableVec();
        @SerializedName("d") MutableVec push = new MutableVec();
        @SerializedName("beside") double[] offsetBesideUser;
        @SerializedName("fling") double[] throwArc;
        @SerializedName("wears") double[] wornAt;
        @SerializedName("sky") double[] skyline;
        @SerializedName("homes") double[] homing;
        @SerializedName("aims") double[] aimTimes;
        @SerializedName("ends") double[] endAlphas;
        @SerializedName("coil") double[] ribbonShape;
        @SerializedName("over") double[] fallSettings;
        @SerializedName("sz") double[] sizes;
        @SerializedName("limb") double[][] limbPoints;
        @SerializedName("tip") double[][] bendKeys;
        @SerializedName("rise") double[][] heightKeys;
        @SerializedName("pose") double[][] poseKeys;
        @SerializedName("wind") double[][] ribbonKeys;
        double[][] shape = {{0, 1}, {1, 1}};
        @SerializedName("a") double[][] alphaKeys;
        @SerializedName("sc") double[][] scaleKeys;
        @SerializedName("piece") Piece picture;
        @SerializedName("edge") Piece edgePicture;
        @SerializedName("cap") Piece secondPicture;
        @SerializedName("puff") Piece puffPicture;
        String model;
        transient double width, height;
        transient double widestScale = 1;
        transient double largestSize;
        transient double builtForHeight;
        transient double dropHeight;
        transient double fallSpeed;
        transient boolean hasFinePixels;
        transient long seed;
    }

    private static final Map<String, Field> LAYER_FIELDS = new HashMap<>();

    static {
        for (Field field : Layer.class.getDeclaredFields()) {
            SerializedName name = field.getAnnotation(SerializedName.class);
            if (!Modifier.isTransient(field.getModifiers())) LAYER_FIELDS.put(name == null ? field.getName() : name.value(), field);
        }
    }

    static final class Script {
        final boolean isLine;
        final boolean isRolling;
        final boolean skipsReadyEffect;
        final boolean passesThrough;
        final boolean endsInside;
        final double radius;
        final double height;
        final double tailSeconds;
        final double raySeconds;
        final Layer[] layers;
        final double lastSeconds;
        final double[] ballSizes = new double[3];

        private Script(JsonObject json, Layer[] layers) {
            this.layers = layers;
            isLine = json.has("line");
            isRolling = json.has("roll");
            radius = getNumber(json, "r", 1);
            height = getNumber(json, "h", 1.6);
            tailSeconds = getNumber(json, "tail", 1.5);
            skipsReadyEffect = getNumber(json, "bare", 0) != 0;
            passesThrough = getNumber(json, "through", 0) != 0;
            raySeconds = getNumber(json, "out", FxScript.RAY_SECONDS);
            endsInside = getNumber(json, "inside", 0) != 0;
            double longest = 0;
            for (Layer layer : layers) {
                if (layer.parent < 0 && !layer.staysUntilEnd && layer.spawnInterval <= 0
                        && (layer.trigger == RELEASE || layer.trigger == SPENT || layer.trigger == HIT)) {
                    longest = Math.max(longest, layer.startDelay + layer.spawnSeconds + layer.life);
                }
                if (layer.drawStyle == SPRITE && !layer.isGlowing && layer.staysUntilEnd && layer.volume == 0
                        && (layer.trigger == CHARGE && layer.anchor == FRONT || layer.trigger == SHOT && layer.anchor == HEAD)) {
                    ballSizes[layer.trigger] = Math.max(ballSizes[layer.trigger], layer.largestSize);
                }
            }
            lastSeconds = Math.min(longest, 2.5);
        }
    }

    private static volatile Map<String, Script> scripts;
    private static final Map<String, Map<String, Piece>> SHEETS = new ConcurrentHashMap<>();
    private static final List<String> ATLASES = new ArrayList<>();
    private static final Map<String, String> BORROWED_SCRIPTS = Map.of(
            "flamethrower", "flamethrower#2053",
            "mysticalfire", "flamethrower#2053",
            "hydropump", "hydropump#2056",
            "icebeam", "icebeam#2058",
            "psychic", "psychic#2094",
            "shadowball", "shadowball#2247",
            "dracometeor", "dracometeor@boss",
            "leafstorm", "leafstorm@boss",
            "iceshard", "iciclespear");

    private FxScripts() {}

    static @Nullable Script getScript(String move, int num) {
        if (scripts == null) loadAll();
        String id = move.toLowerCase(Locale.ROOT);
        Script script = scripts.get(id + "#" + num);
        if (script != null) return script;
        return scripts.get(id);
    }

    static String getScriptedMove(String move, int num) {
        if (getScript(move, num) != null) return move;
        return BORROWED_SCRIPTS.getOrDefault(move.toLowerCase(Locale.ROOT), move);
    }

    static boolean hasDash(String move, int num) {
        Script script = getScript(move, num);
        return script != null && Arrays.stream(script.layers).anyMatch(layer -> layer.trigger == DASH);
    }

    static boolean coversField(Script script) {
        return Arrays.stream(script.layers).anyMatch(layer -> layer.anchor == FIELD);
    }

    static @Nullable Piece getPiece(String name) { return getPiece("moves", name); }

    static @Nullable Piece getPiece(String sheet, String name) {
        if (scripts == null) loadAll();
        return SHEETS.getOrDefault(sheet, Map.of()).get(name);
    }

    static String atlasName(int i) { return ATLASES.get(i); }
    static Set<String> scriptNames() { return scripts.keySet(); }

    private static synchronized void loadAll() {
        if (scripts != null) return;
        Map<String, Script> allScripts = new HashMap<>();
        load("moves", () -> new InputStreamReader(FxScripts.class.getResourceAsStream(FOLDER + "moves.json"), StandardCharsets.UTF_8),
                allScripts);
        Map<String, Resource> extraFiles = new TreeMap<>();
        Minecraft.getInstance().getResourceManager().listResources("mega_fx", id -> id.getNamespace().equals("raid_den_plus")
                && id.getPath().matches("mega_fx/moves_.*\\.json"))
                .forEach((id, file) -> extraFiles.put(id.getPath().replaceAll("^mega_fx/|\\.json$", ""), file));
        extraFiles.forEach((name, file) -> load(name, file::openAsReader, allScripts));
        scripts = allScripts;
    }

    private interface Source {
        Reader open() throws IOException;
    }

    private static void load(String name, Source file, Map<String, Script> allScripts) {
        try (Reader reader = file.open()) {
            load(name, reader, allScripts);
        } catch (IOException | RuntimeException e) {
            LoggerFactory.getLogger("Raid Den Plus").warn("Mega fight: the move effects in {} couldn't be read", name, e);
        }
    }

    private static void load(String name, Reader reader, Map<String, Script> allScripts) {
        JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
        double[] sheetSize = readDoubles(root.get("size"));
        ATLASES.add(name);
        int atlasIndex = ATLASES.size() - 1;
        Map<String, Piece> pieces = new HashMap<>();
        root.getAsJsonObject("pieces").asMap().forEach((id, element) ->
                pieces.put(id, readPiece(element.getAsJsonObject(), sheetSize, atlasIndex)));
        Map<String, Script> madeScripts = new HashMap<>();
        root.getAsJsonObject("moves").asMap().forEach((id, element) -> {
            JsonObject json = element.getAsJsonObject();
            List<JsonElement> layerJsons = json.getAsJsonArray("layers").asList();
            Layer[] layers = new Layer[layerJsons.size()];
            for (int i = 0; i < layers.length; i++) {
                layers[i] = readLayer(layerJsons.get(i).getAsJsonObject(), pieces);
                layers[i].hasFinePixels = getNumber(json, "fine", 0) != 0;
                layers[i].seed = id.hashCode() * 31L + i * 7919L;
            }
            // A twin layer copies another one's random numbers to end up in the same places
            for (int i = 0; i < layers.length; i++) {
                if (layerJsons.get(i).getAsJsonObject().has("twin")) {
                    layers[i].seed = layers[layerJsons.get(i).getAsJsonObject().get("twin").getAsInt()].seed;
                }
            }
            madeScripts.put(id, new Script(json, layers));
        });
        SHEETS.put(name, pieces);
        madeScripts.forEach(allScripts::putIfAbsent);
    }

    private static Piece readPiece(JsonObject json, double[] sheetSize, int atlasIndex) {
        Piece piece = new Piece();
        piece.frameCount = (int) getNumber(json, "n", 1);
        piece.turnCount = (int) getNumber(json, "dirs", 1);
        piece.fps = (float) getNumber(json, "fps", 0);
        piece.atlasIndex = atlasIndex;
        // A layer can use one of Minecraft's own textures instead of ours
        if (json.has("game")) {
            String texture = json.get("game").getAsString();
            sheetSize = readDoubles(json.get("size"));
            if (!ATLASES.contains(texture)) ATLASES.add(texture);
            piece.atlasIndex = ATLASES.indexOf(texture);
        }

        piece.pixelU = (float) (1 / sheetSize[0]);
        piece.pixelV = (float) (1 / sheetSize[1]);
        double[][] placements = readKeyframes(json.get("at"));
        piece.sheetX = column(placements, 0);
        piece.sheetY = column(placements, 1);
        piece.widths = column(placements, 2);
        piece.heights = column(placements, 3);
        piece.columns = column(placements, 4);
        piece.frameSpacing = column(placements, 5);
        for (int i = 0; i < placements.length; i++) {
            piece.largestSize = Math.max(piece.largestSize, Math.max(piece.widths[i], piece.heights[i]));
        }
        if (json.has("edges")) {
            piece.edges = elements(json.get("edges")).map(frames -> elements(frames).map(FxScripts::readInts).toArray(int[][]::new))
                    .toArray(int[][][]::new);
        }
        return piece;
    }

    private static Layer readLayer(JsonObject json, Map<String, Piece> pieces) {
        Layer layer = new Layer();
        try {
            for (Map.Entry<String, JsonElement> entry : json.entrySet()) {
                Field field = LAYER_FIELDS.get(entry.getKey());
                if (field != null && !(json.has("model") && entry.getKey().equals("piece"))) {
                    field.set(layer, readValue(field.getType(), entry.getValue(), pieces));
                }
            }
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }

        if (layer.model == null && layer.picture == null) throw new IllegalArgumentException("no piece " + json.get("piece"));
        if (layer.fallSettings != null) {
            layer.builtForHeight = layer.fallSettings[0];
            layer.dropHeight = layer.fallSettings[1];
            layer.fallSpeed = layer.fallSettings.length > 2 ? layer.fallSettings[2] : 1e9;
        }

        layer.foldAngle = Math.toRadians(layer.foldAngle);
        layer.curlAngle = Math.toRadians(layer.curlAngle);
        layer.wingAngle = Math.toRadians(layer.wingAngle);
        layer.maxTurnToCamera = Math.toRadians(layer.maxTurnToCamera);
        if (!json.has("grip")) {
            if (layer.drawStyle == CARD || layer.drawStyle == SOLID) layer.gripPoint = 0.5;
            else layer.gripPoint = 0;
        }

        if (!json.has("seg")) {
            layer.sideCount = layer.drawStyle == TUBE ? 0 : 12;
        }
        layer.width = layer.sizes[0];
        layer.height = layer.sizes.length > 1 ? layer.sizes[1] : layer.width;
        double maxGrowth = layer.scaleKeys == null ? 1 : 0;
        if (layer.scaleKeys != null) {
            for (double[] keyframe : layer.scaleKeys) {
                maxGrowth = Math.max(maxGrowth, Math.max(keyframe[1], keyframe[2]));
                layer.widestScale = Math.max(layer.widestScale, keyframe[1]);
            }
        }
        layer.largestSize = Math.max(layer.width, layer.height) * (layer.drawStyle == SPIKE ? 1 : maxGrowth);
        return layer;
    }

    private static Object readValue(Class<?> type, JsonElement element, Map<String, Piece> pieces) {
        if (type == boolean.class) return true;
        if (type == int.class) return (int) element.getAsDouble();
        if (type == double.class) return element.getAsDouble();
        if (type == double[].class) return readDoubles(element);
        if (type == double[][].class) return readKeyframes(element);
        if (type == int[].class) return readInts(element);
        if (type == MutableVec.class) return new MutableVec().set(readDoubles(element));
        if (type == Piece.class) return pieces.get(element.getAsString());
        return element.getAsString();
    }

    private static double getNumber(JsonObject json, String key, double fallback) {
        return json.has(key) ? json.get(key).getAsDouble() : fallback;
    }

    private static Stream<JsonElement> elements(JsonElement element) {
        return element.getAsJsonArray().asList().stream();
    }

    private static double[] readDoubles(JsonElement element) {
        return elements(element).mapToDouble(JsonElement::getAsDouble).toArray();
    }

    private static int[] readInts(JsonElement element) {
        return elements(element).mapToInt(JsonElement::getAsInt).toArray();
    }

    private static double[][] readKeyframes(JsonElement element) {
        return elements(element).map(FxScripts::readDoubles).toArray(double[][]::new);
    }

    private static int[] column(double[][] rows, int column) {
        return Arrays.stream(rows).mapToInt(row -> (int) row[column]).toArray();
    }
}
