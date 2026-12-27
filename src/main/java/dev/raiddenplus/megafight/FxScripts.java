package dev.raiddenplus.megafight;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jetbrains.annotations.Nullable;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** The scripted move effects' data. */
final class FxScripts {
    static final double FPS = 60;
    private static final String FILE = "/assets/raid_den_plus/mega_fx/moves.json";

    static final int CHARGE = 0;
    static final int RELEASE = 1;
    static final int SHOT = 2;
    static final int SPENT = 3;
    static final int HIT = 4;
    static final int DASH = 5;
    static final int FALL = 6;
    static final int FEET = 0;
    static final int FRONT = 1;
    static final int AREA = 2;
    static final int HEAD = 3;
    static final int TRAIL = 4;
    static final int END = 5;
    static final int SPOT = 6;
    static final int BODY = 7;
    static final int UNDER = 8;
    static final int TOP = 9;
    static final int STRUCK = 10;
    static final int FIELD = 11;
    static final int DOOR = 12;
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
    static final int BY_FACE = 0;
    static final int BY_WIDTH = 1;
    static final int BY_LENGTH = 2;
    static final int BY_UP = 3;
    static final int BY_PATH = 4;
    static final int BY_ANY = 5;
    static final int TYPE_MAIN = -1;
    static final int TYPE_LIGHT = -2;
    static final int TYPE_DARK = -3;
    static final int TYPE_GROUND = -4;

    static final class Piece {
        int n, dirs;
        float fps;
        int[] w, h, x, y, cols, stride;
        int atlas;
        float iw, ih;
        int largest;
        int[][][] edges;

        int pick(double texels) {
            int best = 0;
            double gap = 1e9;
            for (int i = 0; i < w.length; i++) {
                double d = Math.abs(Math.max(w[i], h[i]) - texels);
                if (d < gap) {
                    gap = d;
                    best = i;
                }
            }
            return best;
        }
    }

    static final class Layer {
        int ev;
        int on;
        int draw;
        int of;
        int parent = -1;
        int childAt;
        int turn;
        Piece piece;
        String name;
        String model;
        double[] beside;
        double[] fling;
        boolean add, hold, floor, quarter;
        boolean mid, plain;
        boolean fit;
        double share;
        double yields;
        double needs;
        boolean flip;
        Piece edge;
        boolean clear;
        boolean ply;
        boolean middle;
        double apart;
        boolean side;
        boolean round;
        Piece cap;
        double toward;
        Piece puff;
        boolean down;
        boolean mark;
        int steps;
        double over, drop, fall;
        double[] wears;
        double[][] limb;
        double fade;
        double st, every, dur, life, lifeRand;
        double base, least, upto;
        int nth;
        double limit;
        double foe = 1;
        double open, most;
        int n;
        int per = 1;
        int seg = 12;
        double fallFrom, haste;
        double slant;
        int tilt;
        int set;
        boolean onto;
        boolean rides;
        double w, h, sizeRand;
        int vol;
        double rx, ry, rz, ox, oy, oz;
        double helix;
        double orbit;
        double speed;
        double dx;
        double dy;
        double dz;
        double spread;
        double air = 1;
        double gravity;
        double spin;
        double rot;
        double lean;
        int[] col = {0xFFFFFF};
        double[][] alpha, size;
        double[][] tip, rise;
        double[] sky;
        double[][] pose;
        double fold, curl, wing;
        double dish;
        double near;
        double aside;
        boolean steady;
        double ran;
        boolean fine;
        double cut = 1;
        boolean grows;
        boolean even;
        boolean light;
        boolean rim;
        boolean backs;
        boolean thin;
        boolean before;
        boolean home;
        boolean lands;
        boolean hangs;
        boolean fight;
        boolean solid;
        double small;
        double fits;
        boolean joins;
        double[] homes;
        double[] aims;
        boolean toEye;
        boolean tumble;
        boolean along, same;
        boolean stands;
        boolean below;
        boolean inside;
        boolean square;
        int axis;
        double[][] shape;
        double flow;
        double[] ends;
        boolean reach;
        boolean clears;
        int shut;
        double thick;
        double span;
        int lies;
        double wide = 1;
        double grip;
        double[] coil;
        double[][] wind;
        double phase;
        long salt;
    }

    static final class Script {
        Layer[] layers;
        boolean line;
        boolean roll;
        double radius, height, tail;
        boolean bare;
        boolean through;
        double out;
        boolean inside;
        private double last = -1;

        double last() {
            if (last < 0) {
                double most = 0;
                for (Layer l : layers) {
                    if (l.parent < 0 && !l.hold && l.every <= 0 && (l.ev == RELEASE || l.ev == SPENT || l.ev == HIT))
                        most = Math.max(most, l.st + l.dur + l.life);
                }
                last = Math.min(most, 2.5);
            }
            return last;
        }

        private double[] balls;

        double ball(int ev) {
            if (balls == null) {
                double[] most = new double[3];
                for (Layer l : layers) {
                    if (l.draw == SPRITE && !l.add && l.hold && l.vol == 0
                            && (l.ev == CHARGE && l.on == FRONT || l.ev == SHOT && l.on == HEAD))
                        most[l.ev] = Math.max(most[l.ev], l.most);
                }
                balls = most;
            }
            return balls[ev];
        }
    }

    private static volatile Map<String, Script> scripts;
    private static volatile Map<String, Piece> pieces = Map.of();
    private static final Map<String, Map<String, Piece>> SHEETS = new ConcurrentHashMap<>();
    private static final List<String> ATLASES = new ArrayList<>();

    private FxScripts() {
    }

    static @Nullable Script script(String move, int num) {
        if (scripts == null) open();
        String id = move.toLowerCase(Locale.ROOT);
        Script s = scripts.get(id + "#" + num);
        return s != null ? s : scripts.get(id);
    }

    private static final Map<String, String> LOOKS = Map.of("flamethrower", "flamethrower#2053", "mysticalfire", "flamethrower#2053",
            "hydropump", "hydropump#2056", "icebeam", "icebeam#2058", "psychic", "psychic#2094", "shadowball", "shadowball#2247",
            "dracometeor", "dracometeor@boss", "leafstorm", "leafstorm@boss", "iceshard", "iciclespear");

    static String look(String move, int num) {
        return script(move, num) != null ? move : LOOKS.getOrDefault(move.toLowerCase(Locale.ROOT), move);
    }

    static boolean runs(String move, int num) {
        Script s = script(move, num);
        if (s != null) {
            for (Layer l : s.layers) {
                if (l.ev == DASH) return true;
            }
        }
        return false;
    }

    static @Nullable Piece piece(String name) {
        if (scripts == null) open();
        return pieces.get(name);
    }

    static @Nullable Piece piece(String sheet, String name) {
        if (scripts == null) open();
        return SHEETS.getOrDefault(sheet, Map.of()).get(name);
    }

    static int atlases() {
        return ATLASES.size();
    }

    static String atlas(int i) {
        return ATLASES.get(i);
    }

    private static synchronized void open() {
        if (scripts != null) return;
        Map<String, Script> all = new HashMap<>();
        try (InputStream in = FxScripts.class.getResourceAsStream(FILE)) {
            if (in != null) load("moves", new InputStreamReader(in, StandardCharsets.UTF_8), all);
        } catch (IOException | RuntimeException e) {
            broken("moves", e);
        }
        FxScriptFiles.groups().forEach((name, file) -> {
            try (Reader in = file.openAsReader()) {
                load(name, in, all);
            } catch (IOException | RuntimeException e) {
                broken(name, e);
            }
        });
        scripts = all;
    }

    private static void broken(String name, Exception e) {
        LoggerFactory.getLogger("Raid Den Plus").warn("Mega fight: the move effects in {} couldn't be read", name, e);
    }

    static void use(Map<String, Reader> files) {
        Map<String, Script> all = new HashMap<>();
        ATLASES.clear();
        files.forEach((name, in) -> load(name, in, all));
        scripts = all;
    }

    private static void load(String name, Reader in, Map<String, Script> out) {
        JsonObject root = JsonParser.parseReader(in).getAsJsonObject();
        double[] size = doubles(root.get("size"));
        Map<String, Piece> all = new HashMap<>();
        boolean first = ATLASES.isEmpty();
        int own = ATLASES.size();
        ATLASES.add(name);
        for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("pieces").entrySet()) {
            JsonObject o = e.getValue().getAsJsonObject();
            JsonArray at = o.getAsJsonArray("at");
            Piece p = new Piece();
            p.n = (int) num(o, "n", 1);
            p.dirs = (int) num(o, "dirs", 1);
            p.fps = (float) num(o, "fps", 0);
            double[] whole = size;
            p.atlas = own;
            if (o.has("game")) {
                String texture = o.get("game").getAsString();
                whole = doubles(o.get("size"));
                if (!ATLASES.contains(texture)) ATLASES.add(texture);
                p.atlas = ATLASES.indexOf(texture);
            }
            p.iw = (float) (1 / whole[0]);
            p.ih = (float) (1 / whole[1]);
            int k = at.size();
            p.x = new int[k];
            p.y = new int[k];
            p.w = new int[k];
            p.h = new int[k];
            p.cols = new int[k];
            p.stride = new int[k];
            for (int i = 0; i < k; i++) {
                double[] a = doubles(at.get(i));
                p.x[i] = (int) a[0];
                p.y[i] = (int) a[1];
                p.w[i] = (int) a[2];
                p.h[i] = (int) a[3];
                p.cols[i] = (int) a[4];
                p.stride[i] = (int) a[5];
                p.largest = Math.max(p.largest, Math.max(p.w[i], p.h[i]));
            }
            if (o.has("edges")) {
                JsonArray sizes = o.getAsJsonArray("edges");
                p.edges = new int[sizes.size()][][];
                for (int i = 0; i < p.edges.length; i++) {
                    JsonArray frames = sizes.get(i).getAsJsonArray();
                    p.edges[i] = new int[frames.size()][];
                    for (int j = 0; j < p.edges[i].length; j++) {
                        JsonArray runs = frames.get(j).getAsJsonArray();
                        p.edges[i][j] = new int[runs.size()];
                        for (int m = 0; m < runs.size(); m++) {
                            p.edges[i][j][m] = runs.get(m).getAsInt();
                        }
                    }
                }
            }
            all.put(e.getKey(), p);
        }
        Map<String, Script> made = new HashMap<>();
        for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("moves").entrySet()) {
            JsonObject o = e.getValue().getAsJsonObject();
            Script s = new Script();
            s.line = o.has("line");
            s.roll = o.has("roll");
            s.radius = num(o, "r", 1);
            s.height = num(o, "h", 1.6);
            s.tail = num(o, "tail", 1.5);
            s.bare = num(o, "bare", 0) != 0;
            s.through = num(o, "through", 0) != 0;
            s.out = num(o, "out", FxScript.RAY);
            s.inside = num(o, "inside", 0) != 0;
            JsonArray ls = o.getAsJsonArray("layers");
            s.layers = new Layer[ls.size()];
            for (int i = 0; i < s.layers.length; i++) {
                s.layers[i] = layer(ls.get(i).getAsJsonObject(), all, e.getKey().hashCode() * 31L + i * 7919L);
            }
            if (num(o, "fine", 0) != 0) {
                for (Layer l : s.layers) {
                    l.fine = true;
                }
            }
            for (int i = 0; i < s.layers.length; i++) {
                if (ls.get(i).getAsJsonObject().has("twin"))
                    s.layers[i].salt = s.layers[ls.get(i).getAsJsonObject().get("twin").getAsInt()].salt;
            }
            made.put(e.getKey(), s);
        }
        if (first) pieces = all;
        SHEETS.put(name, all);
        made.forEach(out::putIfAbsent);
    }

    static boolean covers(Script s) {
        for (Layer l : s.layers) {
            if (l.on == FIELD) return true;
        }
        return false;
    }

    private static Layer layer(JsonObject o, Map<String, Piece> pieces, long salt) {
        Layer l = new Layer();
        l.salt = salt;
        l.ev = (int) num(o, "ev", 0);
        l.on = (int) num(o, "on", 0);
        l.draw = (int) num(o, "draw", 0);
        l.of = (int) num(o, "of", 0);
        l.turn = (int) num(o, "turn", 0);
        l.parent = (int) num(o, "parent", -1);
        l.childAt = (int) num(o, "at", 0);
        l.model = o.has("model") ? o.get("model").getAsString() : null;
        l.beside = o.has("beside") ? doubles(o.get("beside")) : null;
        l.fling = o.has("fling") ? doubles(o.get("fling")) : null;
        l.name = l.model != null ? l.model : o.get("piece").getAsString();
        l.piece = l.model != null ? null : pieces.get(l.name);
        if (l.piece == null && l.model == null) throw new IllegalArgumentException("no piece " + o.get("piece"));
        l.add = o.has("add");
        l.hold = o.has("hold");
        l.floor = o.has("floor");
        l.quarter = o.has("quarter");
        l.mid = o.has("mid");
        l.tilt = (int) num(o, "tilt", 0);
        l.set = (int) num(o, "set", 0);
        l.plain = o.has("plain");
        l.middle = o.has("middle");
        l.fit = o.has("fit");
        l.share = num(o, "share", 0);
        l.yields = num(o, "yields", 0);
        l.cut = num(o, "cut", 1);
        l.needs = num(o, "needs", 0);
        l.flip = o.has("flip");
        l.edge = o.has("edge") ? pieces.get(o.get("edge").getAsString()) : null;
        l.clear = o.has("clear");
        l.round = o.has("round");
        l.ply = o.has("ply");
        l.side = o.has("side");
        l.down = o.has("down");
        l.steps = (int) num(o, "steps", 0);
        l.mark = o.has("mark");
        l.wears = o.has("wears") ? doubles(o.get("wears")) : null;
        if (o.has("limb")) {
            JsonArray points = o.getAsJsonArray("limb");
            l.limb = new double[points.size()][];
            for (int i = 0; i < l.limb.length; i++) {
                l.limb[i] = doubles(points.get(i));
            }
        }
        if (o.has("over")) {
            double[] r = doubles(o.get("over"));
            l.over = r[0];
            l.drop = r[1];
            l.fall = r.length > 2 ? r[2] : 1e9;
        }
        l.orbit = num(o, "orbit", 0);
        l.apart = num(o, "apart", 0);
        l.tip = keys(o.get("tip"));
        l.rise = keys(o.get("rise"));
        l.sky = o.has("sky") ? doubles(o.get("sky")) : null;
        l.pose = keys(o.get("pose"));
        l.fold = Math.toRadians(num(o, "fold", 0));
        l.curl = Math.toRadians(num(o, "curl", 0));
        l.dish = num(o, "dish", 0);
        l.near = num(o, "near", 0);
        l.aside = num(o, "aside", 0);
        l.steady = o.has("steady");
        l.ran = num(o, "ran", 0);
        l.grows = o.has("grows");
        l.even = o.has("even");
        l.light = o.has("light");
        l.rim = o.has("rim");
        l.backs = o.has("backs");
        l.thin = o.has("thin");
        l.fight = o.has("fight");
        l.home = o.has("home");
        l.before = o.has("before");
        l.lands = o.has("lands");
        l.hangs = o.has("hangs");
        l.solid = o.has("solid");
        l.fits = num(o, "fits", 0);
        l.small = o.has("small") ? o.get("small").getAsDouble() : FxScript.USER_LEAST;
        l.joins = o.has("joins");
        l.homes = o.has("homes") ? doubles(o.get("homes")) : null;
        l.aims = o.has("aims") ? doubles(o.get("aims")) : null;
        l.toEye = o.has("toEye");
        l.wing = Math.toRadians(num(o, "wing", 0));
        l.tumble = o.has("tumble");
        l.grip = num(o, "grip", l.draw == CARD || l.draw == SOLID ? 0.5 : 0);
        l.along = o.has("along");
        l.stands = o.has("stands");
        l.same = o.has("same");
        l.below = o.has("below");
        l.inside = o.has("inside");
        l.square = o.has("square");
        l.axis = (int) num(o, "axis", 0);
        l.shape = o.has("shape") ? keys(o.get("shape")) : new double[][]{{0, 1}, {1, 1}};
        l.flow = num(o, "flow", 0);
        l.ends = o.has("ends") ? doubles(o.get("ends")) : null;
        l.reach = o.has("reach");
        l.clears = o.has("clears");
        l.shut = (int) num(o, "shut", 3);
        l.thick = num(o, "thick", 0.125);
        l.span = num(o, "span", 0.4);
        l.lies = (int) num(o, "lies", 0);
        l.coil = o.has("coil") ? doubles(o.get("coil")) : null;
        l.wind = keys(o.get("wind"));
        l.phase = num(o, "phase", 0);
        l.cap = o.has("cap") ? pieces.get(o.get("cap").getAsString()) : null;
        l.toward = Math.toRadians(num(o, "toward", 0));
        l.puff = o.has("puff") ? pieces.get(o.get("puff").getAsString()) : null;
        l.base = num(o, "base", 0);
        l.least = num(o, "least", 0);
        l.upto = num(o, "upto", 1e9);
        l.nth = (int) num(o, "nth", 0);
        l.open = num(o, "open", 0);
        l.fallFrom = num(o, "drop", 0);
        l.haste = num(o, "haste", 1.5);
        l.slant = num(o, "slant", 0);
        l.onto = num(o, "onto", 0) > 0;
        l.rides = o.has("rides");
        l.fade = num(o, "fade", 0);
        l.st = num(o, "st", 0);
        l.every = num(o, "every", 0);
        l.limit = num(o, "limit", 0);
        l.foe = num(o, "foe", 1);
        l.dur = num(o, "dur", 0);
        l.n = (int) num(o, "n", 1);
        l.per = (int) num(o, "per", 1);
        l.life = num(o, "life", 0.5);
        l.lifeRand = num(o, "lr", 0);
        double[] sz = doubles(o.get("sz"));
        l.w = sz[0];
        l.h = sz.length > 1 ? sz[1] : sz[0];
        l.sizeRand = num(o, "sr", 0);
        l.seg = (int) num(o, "seg", l.draw == TUBE ? 0 : 12);
        l.lean = num(o, "lean", 0);
        l.spin = num(o, "spin", 0);
        l.rot = num(o, "rot", 0);
        l.vol = (int) num(o, "vol", 0);
        if (o.has("r")) {
            double[] r = doubles(o.get("r"));
            l.rx = r[0];
            l.ry = r[1];
            l.rz = r[2];
        }
        if (o.has("off")) {
            double[] r = doubles(o.get("off"));
            l.ox = r[0];
            l.oy = r[1];
            l.oz = r[2];
        }
        l.speed = num(o, "v", 0);
        if (o.has("d")) {
            double[] d = doubles(o.get("d"));
            l.dx = d[0];
            l.dy = d[1];
            l.dz = d[2];
        }
        l.spread = num(o, "spread", 0);
        l.air = num(o, "air", 1);
        l.gravity = num(o, "g", 0);
        if (o.has("col")) {
            JsonArray c = o.getAsJsonArray("col");
            l.col = new int[c.size()];
            for (int i = 0; i < l.col.length; i++) {
                l.col[i] = c.get(i).getAsInt();
            }
        }
        l.alpha = keys(o.get("a"));
        l.size = keys(o.get("sc"));
        l.helix = num(o, "helix", 0);
        double grow = l.size == null ? 1 : 0;
        if (l.size != null) {
            for (double[] k : l.size) {
                grow = Math.max(grow, Math.max(k[1], k[2]));
            }
        }
        if (l.size != null) {
            for (double[] k : l.size) {
                l.wide = Math.max(l.wide, k[1]);
            }
        }
        l.most = Math.max(l.w, l.h) * (l.draw == SPIKE ? 1 : grow);
        return l;
    }

    private static double num(JsonObject o, String k, double or) {
        return o.has(k) ? o.get(k).getAsDouble() : or;
    }

    private static double[] doubles(JsonElement e) {
        JsonArray a = e.getAsJsonArray();
        double[] r = new double[a.size()];
        for (int i = 0; i < r.length; i++) {
            r[i] = a.get(i).getAsDouble();
        }
        return r;
    }

    private static double @Nullable [][] keys(@Nullable JsonElement e) {
        if (e == null) return null;
        JsonArray a = e.getAsJsonArray();
        double[][] r = new double[a.size()][];
        for (int i = 0; i < r.length; i++) {
            r[i] = doubles(a.get(i));
        }
        return r;
    }
}
