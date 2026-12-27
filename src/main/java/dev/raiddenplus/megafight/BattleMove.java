package dev.raiddenplus.megafight;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.raiddenplus.maxmove.MaxMoveFx.Body;

import java.io.Reader;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;

/** How a move that isn't in Legends Z-A is shown in a battle. */
record BattleMove(String id, int num, int type, Goes goes, double r, double v, double high, double bow, double life, double hit,
        double release, int n, double every, double spread, String from, String way, String side, String follow, boolean grow, Moves user,
        double up, double hangs, double spin, int flip, double lean, String feet, boolean waits, boolean carry, boolean behind,
        double gather, double down, double second, double lift, boolean twirls, double later, boolean plumb, boolean only, String art,
        Map<String, BattleMove> looks) {
    enum Goes {
        CONTACT, THROWN, WAVE, LINE, FALLS, RISES, AROUND, SELF, ON, ALLY, BETWEEN, FIELD
    }

    enum Moves {
        NONE, FLY, LEAP, DIG, SINK, VANISH, RUSH, DASH, HOP, SPIN, BOUND, STEP, ROLL, CHARGE, HOVER, LUNGE, BOLT, PRESS, HOLE, SHROUD,
        DIVES, BORE;

        boolean leaves() {
            return this == FLY || this == DIG || this == SINK || this == SHROUD;
        }

        boolean feetStay() {
            return switch (this) {
                case FLY, DIG, SINK, SHROUD, LEAP, BOUND, STEP, HOVER, LUNGE, BOLT, PRESS, HOLE, DIVES, VANISH -> true;
                default -> false;
            };
        }

        boolean needsClip() {
            return switch (this) {
                case STEP, LUNGE, ROLL, CHARGE, PRESS, DIVES, BORE -> true;
                default -> false;
            };
        }
    }

    static final double HIT = 1.2;
    static final double LATEST = 3;
    static final double LEAST_CHARGE = 0.35;
    static final Set<String> KEYS = Set.of("num", "name", "type", "goes", "r", "v", "high", "bow", "plumb", "life", "hit", "release", "n",
            "every", "spread", "from", "way", "side", "follow", "grow", "user", "up", "hangs", "spin", "flip", "lean", "feet", "waits",
            "carry", "behind", "gather", "down", "second", "lift", "twirls", "later", "only", "art", "looks");

    static Map<String, BattleMove> read(Reader in, BiConsumer<String, String> bad) {
        Map<String, BattleMove> out = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> e : JsonParser.parseReader(in).getAsJsonObject().entrySet()) {
            try {
                out.put(e.getKey(), of(e.getKey(), e.getValue().getAsJsonObject()));
            } catch (RuntimeException x) {
                bad.accept(e.getKey(), x.getMessage());
            }
        }
        return out;
    }

    static BattleMove of(String id, JsonObject o) {
        for (String k : o.keySet()) {
            if (!KEYS.contains(k)) throw new IllegalArgumentException("no such field: " + k);
        }
        int type = List.of(ZaDamage.TYPES).indexOf(str(o, "type", ""));
        if (type < 0) throw new IllegalArgumentException("no such type: " + str(o, "type", ""));
        Goes goes = Goes.valueOf(str(o, "goes", "").toUpperCase(Locale.ROOT));
        Moves user = Moves.valueOf(str(o, "user", "none").toUpperCase(Locale.ROOT));
        double speed = num(o, "v", switch (goes) {
            case WAVE -> 5;
            case FALLS -> 15;
            case BETWEEN -> 9;
            default -> 13;
        });
        double lean = num(o, "lean", user == Moves.LEAP ? 0 : 1);
        return new BattleMove(id, (int) num(o, "num", 0), type, goes, num(o, "r", 0), Math.max(0.5, speed), num(o, "high", 6),
                Math.max(0, num(o, "bow", 0)), num(o, "life", goes == Goes.FIELD ? 2 : 0.4),
                Math.max(HIT, Math.min(LATEST, num(o, "hit", HIT))), num(o, "release", -1), Math.max(1, (int) num(o, "n", 1)),
                num(o, "every", 0.14), num(o, "spread", 0),
                one(o, "from", "", "eyes", "mouth", "jaws", "bird", "maw", "bowl", "moon", "chest", "core", "palm", "finger", "hand",
                        "prism", "barrel", "crown", "palms", "bow", "beak", "shell", "cannons", "over", "above", "aloft"),
                one(o, "way", "there", "back", "both"), one(o, "side", "all", "own", "foe"), one(o, "follow", "", "user", "target"),
                flag(o, "grow", true), user, num(o, "up", 0), Math.max(0, Math.min(3, num(o, "hangs", 0))),
                Math.round(2 * num(o, "spin", user == Moves.SPIN ? 3 : 0)) / 2.0, (int) num(o, "flip", 0), lean,
                one(o, "feet", user.feetStay() ? "stay" : "go", "stay", "go"), flag(o, "waits", true), flag(o, "carry", false),
                user == Moves.VANISH && flag(o, "behind", false), num(o, "gather", 0),
                Math.max(BattleParts.DOWN, Math.min(LATEST, num(o, "down", BattleParts.DOWN))),
                Math.max(HIT, Math.min(LATEST, num(o, "second", HIT))), Math.max(0, Math.min(3, num(o, "lift", 0))),
                flag(o, "twirls", false), str(o, "way", "").equals("both") ? Math.max(0, Math.min(1.5, num(o, "later", 0))) : 0,
                flag(o, "plumb", false), flag(o, "only", false), str(o, "art", id), looks(id, o));
    }

    private static boolean flag(JsonObject o, String name, boolean otherwise) {
        return o.has(name) ? o.get(name).getAsBoolean() : otherwise;
    }

    private static Map<String, BattleMove> looks(String id, JsonObject o) {
        Map<String, BattleMove> out = new LinkedHashMap<>();
        if (o.has("looks")) {
            for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("looks").entrySet()) {
                String word = e.getKey();
                if (!word.matches("[a-z0-9]+")) throw new IllegalArgumentException("no such look: " + word);
                JsonObject its = o.deepCopy();
                JsonObject differs = new JsonObject();
                its.remove("looks");
                its.remove("only");
                its.addProperty("art", id + "_" + word);
                if (List.of(ZaDamage.TYPES).contains(word)) its.addProperty("type", word);
                if (e.getValue().isJsonPrimitive()) {
                    differs.add("art", e.getValue());
                } else {
                    differs = e.getValue().getAsJsonObject();
                }
                for (Map.Entry<String, JsonElement> d : differs.entrySet()) {
                    if (!d.getKey().equals("num") && !d.getKey().equals("looks")) {
                        its.add(d.getKey(), d.getValue());
                    } else {
                        throw new IllegalArgumentException("a look has no " + d.getKey() + " of its own");
                    }
                }
                out.put(word, of(id, its));
            }
        }
        return out;
    }

    double hitAt(double gap) {
        return hitAt(gap, hit, release);
    }

    private double hitAt(double gap, double hit, double release) {
        if (goes != Goes.THROWN && goes != Goes.WAVE && goes != Goes.BETWEEN || goes == Goes.BETWEEN && way.equals("back")) return hit;
        return Math.max(hit, Math.min(LATEST, Math.max(LEAST_CHARGE, release) + gap / v + later));
    }

    double secondAt(double gap) {
        return switch (user) {
            case NONE, RUSH, DASH, HOP, SPIN, SHROUD -> hitAt(gap, second, -1);
            default -> hitAt(gap);
        };
    }

    static final double BEAMS = 0.3;
    static final double RISES = 0.1;
    static final double PLACED = 0.05;
    private static final double SHOWN = 0.5;
    private static final double SMALL = 0.75;
    private static final double LARGE = 2.5;
    private static final double ORDINARY = 1.2;
    private static final double LARGEST = 5;

    double letGo(double hit, double gap, boolean alone, double set) {
        double let = switch (goes) {
            case CONTACT, ON, AROUND -> hit - PLACED;
            case ALLY -> alone ? SHOWN : hit - PLACED;
            case THROWN, WAVE -> hit - gap / v;
            case FALLS -> hit - high / v;
            case BETWEEN -> way.equals("back") ? hit - PLACED : hit - gap / v - later;
            case LINE -> hit - BEAMS;
            case RISES -> hit - RISES;
            case SELF, FIELD -> SHOWN;
        };
        return Math.max(set >= 0 ? set : LEAST_CHARGE, set >= 0 && !flies() ? set : let);
    }

    boolean flies() {
        return goes == Goes.THROWN || goes == Goes.WAVE || goes == Goes.FALLS || goes == Goes.BETWEEN;
    }

    double radius(double made, Body user, Body target) {
        double k = this.user == Moves.HOVER ? over(user, target) : !grow ? 1 : switch (goes) {
            case FALLS, RISES, ON, ALLY -> size(id.equals("clamp") ? shut(target) : target);
            case CONTACT -> Math.sqrt(size(user) * size(target));
            default -> size(user);
        };
        return (r > 0 ? r : made) * k;
    }

    double over(Body user, Body target) {
        return Math.max(1, Math.min(LARGEST, Math.max((target.h() + CLEAR + user.h() / 2) / Math.max(1, up), target.w() / WITHIN)));
    }

    private static final double CLEAR = 0.4;
    private static final double WITHIN = 4;

    static double round(double radius, Body user, Body target) {
        return Math.max(radius,
                Math.min(Math.max(radius, LARGEST), Math.hypot(target.x() - user.x(), target.z() - user.z()) + target.w() / 2));
    }

    private static double size(Body b) {
        return Math.max(SMALL, Math.min(LARGE, b.w() / ORDINARY));
    }

    private static Body shut(Body b) {
        return new Body(b.x(), b.y(), b.z(), b.h(), Math.max(b.w(), b.h() / 1.85));
    }

    boolean aimed() {
        return goes != Goes.SELF && goes != Goes.FIELD && goes != Goes.AROUND && goes != Goes.ALLY;
    }

    private static double num(JsonObject o, String k, double or) {
        return o.has(k) ? o.get(k).getAsDouble() : or;
    }

    private static String str(JsonObject o, String k, String or) {
        return o.has(k) ? o.get(k).getAsString() : or;
    }

    private static String one(JsonObject o, String k, String... words) {
        String s = str(o, k, words[0]);
        if (!List.of(words).contains(s)) throw new IllegalArgumentException("no such " + k + ": " + s);
        return s;
    }
}
