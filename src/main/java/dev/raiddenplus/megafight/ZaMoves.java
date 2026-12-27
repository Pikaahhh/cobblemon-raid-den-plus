package dev.raiddenplus.megafight;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.raiddenplus.RaidDenPlus;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** The moves and damage tables the Mega fight runs on. */
public final class ZaMoves {
    public record Bullet(double velocity, double life, double distance, double homing, int shape, double radius, double height,
            boolean attackerSize) {
        public double seconds() {
            if (life > 0) return life;
            if (velocity > 0 && distance > 0) return distance / velocity;
            return velocity > 0 ? 2.0 : 0.3;
        }

        public double hitRadius() {
            return Math.max(0.25, radius);
        }
    }

    public record Attack(double hitInterval, boolean hitOnce, List<Bullet> bullets, boolean groundOnly, int lands, int playerDamage) {
    }

    public record Rank(int stat, int value, int chance) {
    }

    public record More(double heal, double drain, double recoil, double cost, boolean cure, boolean aimed, List<Rank> own) {
        static final More NONE = new More(0, 0, 0, 0, false, false, List.of());
    }

    public record Move(String id, int num, String name, String category, int target, int type, int damageType, int power, int critRank,
            int sickId, int sickChance, int sickCont, List<Rank> ranks, boolean self, int chargeFrames, int loopFrames, double rangeMin,
            double rangeMax, double recast, double megaGain, double effectTime, int shotsMin, int shotsMax, int hitChance, int origin,
            String locator, double offX, double offY, double offZ, List<Attack> attacks, int moveType, int playerDamage, double effective,
            int motion, More more) {
        public boolean status() {
            return "status".equals(category) || power <= 0;
        }

        public boolean physical() {
            if (damageType == 1) return true;
            if (damageType == 2) return false;
            return "physical".equals(category);
        }

        public boolean ranksOnUser(Rank rank) {
            return self || target == 7 || rank.value() > 0;
        }

        Move charged(int frames) {
            return new Move(id, num, name, category, target, type, damageType, power, critRank, sickId, sickChance, sickCont, ranks, self,
                    frames, loopFrames, rangeMin, rangeMax, recast, megaGain, effectTime, shotsMin, shotsMax, hitChance, origin, locator,
                    offX, offY, offZ, attacks, moveType, playerDamage, effective, motion, more);
        }

        Move typed(int other) {
            return other == type ? this
                    : new Move(id, num, name, category, target, other, damageType, power, critRank, sickId, sickChance, sickCont, ranks,
                            self, chargeFrames, loopFrames, rangeMin, rangeMax, recast, megaGain, effectTime, shotsMin, shotsMax, hitChance,
                            origin, locator, offX, offY, offZ, attacks, moveType, playerDamage, effective, motion, more);
        }

        Move changed(int frames, double range, double cooldown) {
            return new Move(id, num, name, category, target, type, damageType, power, critRank, sickId, sickChance, sickCont, ranks, self,
                    frames, loopFrames, rangeMin, range, cooldown, megaGain, effectTime, shotsMin, shotsMax, hitChance, origin, locator,
                    offX, offY, offZ, attacks, moveType, playerDamage, effective, motion, more);
        }

        public double reach() {
            return rangeMax > 0 ? rangeMax : 99;
        }
    }

    public record Settings(double randomAmplitude, double wildBattle, double stab, double critical, double weatherAdvantage,
            double weatherDisadvantage, double[] typeAff, double[] typeAffPlus, double[] megaTypeAff, int[] criticalRatio) {
    }

    public static final int MOVE_IN_PLACE = 0;
    public static final int MOVE_RUN_IN = 1;
    public static final int MOVE_RANGED = 3;

    private static final String[] AFF_KEYS = {"per_type_1_8", "per_type_1_4", "per_type_1_2", "per_type_1", "per_type_2", "per_type_4",
            "per_type_8"};
    private static final List<String> BOSS_OWN = List.of("type", "dmg", "pow", "crit", "sick", "ranks");
    private static volatile Map<String, Move> moves;
    private static volatile Map<String, List<Move>> bosses = Map.of();
    private static volatile Map<String, Move> asBoss = Map.of();
    private static volatile Map<String, Move> asPlus = Map.of();
    private static volatile Map<Integer, Move> byNum = Map.of();
    private static volatile Map<String, Move> own = Map.of();
    private static volatile Map<String, Move> added = Map.of();
    private static volatile Set<String> lowers = Set.of();
    private static volatile int middle = 17;
    private static volatile int least = 10;
    private static volatile int most = 27;
    private static volatile Map<String, List<Move>> picked = Map.of();
    private static volatile Settings settings;

    private ZaMoves() {
    }

    public static @Nullable Move get(@Nullable String id) {
        if (id == null) return null;
        return all().get(id.toLowerCase(Locale.ROOT));
    }

    public static @Nullable Move usable(@Nullable String id) {
        Move m = get(id);
        return m != null || id == null ? m : added.get(id.toLowerCase(Locale.ROOT));
    }

    static List<String> usableIds() {
        List<String> out = new ArrayList<>(all().keySet());
        out.addAll(added.keySet());
        return out;
    }

    static int swapped(int ticks) {
        return Math.clamp(2L * middle - ticks, least, most);
    }

    static boolean added(String id) {
        if (moves == null) load();
        return added.containsKey(id);
    }

    public static @Nullable Move forBoss(@Nullable String id) {
        Move m = get(id);
        return m == null ? null : asBoss.getOrDefault(m.id(), m);
    }

    static @Nullable Move own(String id) {
        if (moves == null) load();
        return own.get(id);
    }

    public static Move plus(Move m) {
        return asPlus.getOrDefault(m.id(), m);
    }

    public static Map<String, Move> all() {
        if (moves == null) load();
        return moves;
    }

    public static @Nullable Move byNum(int num) {
        if (moves == null) load();
        return byNum.get(num);
    }

    public static List<Move> bossMoves(String species) {
        if (moves == null) load();
        return bosses.getOrDefault(species.toLowerCase(Locale.ROOT), List.of());
    }

    static List<Move> picked(String species) {
        if (moves == null) load();
        return picked.getOrDefault(species.toLowerCase(Locale.ROOT), List.of());
    }

    public static Settings settings() {
        if (settings == null) load();
        return settings;
    }

    private static synchronized void load() {
        if (moves != null && settings != null) return;
        Map<String, Move> out = new HashMap<>();
        Map<String, List<Move>> perBoss = new HashMap<>();
        Map<Integer, Move> byNumAll = new HashMap<>();
        Map<String, Move> bossOwn = new HashMap<>();
        Map<String, Move> plusOwn = new HashMap<>();
        try {
            JsonObject more = AddonFiles.has(folder("more_moves.json")) ? read("more_moves.json") : null;
            Set<String> own = new HashSet<String>();
            if (more != null && more.has("lowers")) {
                for (JsonElement id : more.getAsJsonArray("lowers")) {
                    own.add(id.getAsString());
                }
            }
            lowers = Set.copyOf(own);
            JsonObject root = read("moves.json");
            for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("moves").entrySet()) {
                JsonObject o = e.getValue().getAsJsonObject();
                out.put(e.getKey(), move(e.getKey(), o));
                if (o.has("boss")) bossOwn.put(e.getKey(), move(e.getKey(), with(o, o.getAsJsonObject("boss"))));
                if (o.has("plus")) plusOwn.put(e.getKey(), move(e.getKey(), with(o, o.getAsJsonObject("plus"))));
            }
            Map<Integer, Move> byNum = new HashMap<>();
            for (Move m : out.values()) {
                byNum.put(m.num(), m);
            }
            if (root.has("boss")) {
                for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("boss").entrySet()) {
                    JsonObject o = e.getValue().getAsJsonObject();
                    Move m = move(str(o, "base"), o);
                    byNum.put(m.num(), m);
                }
            }
            Map<String, Move> mine = new HashMap<>();
            for (Map.Entry<String, JsonElement> e : read("own_moves.json").entrySet()) {
                Move m = move(e.getKey(), e.getValue().getAsJsonObject());
                mine.put(e.getKey(), m);
                byNum.putIfAbsent(m.num(), m);
            }
            ZaMoves.own = Collections.unmodifiableMap(mine);
            byNumAll.putAll(byNum);
            Map<String, Move> others = new HashMap<>();
            if (more != null && more.has("trickroom")) {
                JsonObject room = more.getAsJsonObject("trickroom");
                middle = (int) num(room, "middle");
                least = (int) num(room, "least");
                most = (int) num(room, "most");
            }
            if (more != null) {
                for (Map.Entry<String, JsonElement> e : more.getAsJsonObject("moves").entrySet()) {
                    if (out.containsKey(e.getKey())) continue;
                    Move m = move(e.getKey(), e.getValue().getAsJsonObject());
                    others.put(e.getKey(), m);
                    byNumAll.putIfAbsent(m.num(), m);
                }
            }
            added = Collections.unmodifiableMap(others);
            Map<String, List<Move>> chosen = new HashMap<>();
            for (Map.Entry<String, JsonElement> e : read("boss_moves.json").entrySet()) {
                List<Move> list = new ArrayList<>();
                for (JsonElement id : e.getValue().getAsJsonArray()) {
                    Move m = out.get(id.getAsString());
                    if (m != null) list.add(bossOwn.getOrDefault(m.id(), m));
                }
                chosen.put(e.getKey(), List.copyOf(list));
            }
            picked = Collections.unmodifiableMap(chosen);
            if (root.has("bosses")) {
                for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("bosses").entrySet()) {
                    List<Move> list = new ArrayList<>();
                    for (JsonElement id : e.getValue().getAsJsonArray()) {
                        Move m = byNum.get(id.getAsInt());
                        if (m != null && !m.id().isEmpty()) list.add(m);
                    }
                    perBoss.put(e.getKey(), List.copyOf(list));
                }
            }
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.error("Couldn't read the Mega fight's move table, no move can be used in one", e);
        }
        ZaMoves.byNum = Collections.unmodifiableMap(byNumAll);
        bosses = Collections.unmodifiableMap(perBoss);
        asBoss = Collections.unmodifiableMap(bossOwn);
        asPlus = Collections.unmodifiableMap(plusOwn);
        moves = Collections.unmodifiableMap(out);
        Settings s;
        try {
            JsonObject o = read("settings.json");
            s = new Settings(pct(o, "damage_per_random_amplitude", 15), pct(o, "damage_per_wild_battle", 70),
                    pct(o, "damage_per_type_match", 150), pct(o, "damage_per_critical", 150), pct(o, "damage_per_weather_advantage", 120),
                    pct(o, "damage_per_weather_disadvantage", 80),
                    aff(o.getAsJsonObject("damage_per_type_aff"), new double[]{.15, .3, .6, 1, 2, 4, 8}),
                    aff(o.getAsJsonObject("damage_per_type_aff_plus"), new double[]{.18, .36, .72, 1.2, 2.6, 5.2, 10.4}),
                    aff(o.getAsJsonObject("damage_per_mega_type_aff"), new double[]{1, 1, 1, 1, 1, .63, .63}),
                    ratios(o.getAsJsonArray("critical_rank_ratio")));
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.error("Couldn't read the Mega fight's damage settings, using Z-A 2.0.2's", e);
            s = new Settings(.15, .7, 1.5, 1.5, 1.2, .8, new double[]{.15, .3, .6, 1, 2, 4, 8},
                    new double[]{.18, .36, .72, 1.2, 2.6, 5.2, 10.4}, new double[]{1, 1, 1, 1, 1, .63, .63}, new int[]{24, 8, 2, 1});
        }
        settings = s;
        RaidDenPlus.LOGGER.debug("Mega fight tables: {} moves with real-time data, and {} Z-A hasn't got", out.size(), added.size());
    }

    private static JsonObject with(JsonObject move, JsonObject own) {
        JsonObject out = move.deepCopy();
        for (String each : BOSS_OWN) {
            out.remove(each);
        }
        for (Map.Entry<String, JsonElement> e : own.entrySet()) {
            out.add(e.getKey(), e.getValue());
        }
        if (own.has("shots")) {
            for (String each : List.of("smin", "smax")) {
                out.getAsJsonObject("rt").add(each, own.get("shots"));
            }
        }
        return out;
    }

    private static final Set<String> SECTIONS = Set.of("moves.json", "more_moves.json");

    private static String folder(String file) {
        return "/data/" + RaidDenPlus.NAMESPACE + "/za/" + file;
    }

    private static JsonObject read(String file) {
        String path = folder(file);
        try (InputStream in = AddonFiles.openOurs(path)) {
            if (in == null) throw new IllegalStateException(path + " is missing from the jar");
            return AddonFiles.merge(path, JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject(),
                    SECTIONS.contains(file));
        } catch (IOException e) {
            throw new IllegalStateException("Couldn't read " + path, e);
        }
    }

    private static Move move(String id, JsonObject o) {
        JsonObject rt = o.has("rt") ? o.getAsJsonObject("rt") : new JsonObject();
        int[] sick = new int[3];
        if (o.has("sick")) {
            JsonArray a = o.getAsJsonArray("sick");
            for (int i = 0; i < 3 && i < a.size(); i++) {
                sick[i] = a.get(i).getAsInt();
            }
        }
        List<Rank> ranks = ranks(o, "ranks");
        More more = o.has("more") ? more(o.getAsJsonObject("more")) : More.NONE;
        if (lowers.contains(id)) {
            more = new More(0, 0, 0, 0, false, false, ranks.stream().filter(r -> r.value() < 0).toList());
            ranks = ranks.stream().filter(r -> r.value() >= 0).toList();
        }
        List<Attack> attacks = new ArrayList<>();
        if (o.has("atk")) {
            for (JsonElement e : o.getAsJsonArray("atk")) {
                JsonObject a = e.getAsJsonObject();
                List<Bullet> bullets = new ArrayList<>();
                if (a.has("b")) {
                    for (JsonElement b : a.getAsJsonArray("b")) {
                        JsonObject x = b.getAsJsonObject();
                        bullets.add(new Bullet(num(x, "v"), num(x, "life"), num(x, "dist"), num(x, "homing"), (int) num(x, "shape"),
                                num(x, "r"), num(x, "h"), num(x, "aSize") != 0));
                    }
                }
                attacks.add(new Attack(num(a, "iv"), num(a, "once") != 0, List.copyOf(bullets), num(a, "ground") != 0, (int) num(a, "land"),
                        (int) num(a, "pd")));
            }
        }
        double[] off = new double[3];
        if (rt.has("off")) {
            JsonArray a = rt.getAsJsonArray("off");
            for (int i = 0; i < 3 && i < a.size(); i++) {
                off[i] = a.get(i).getAsDouble();
            }
        }
        return new Move(id, (int) num(o, "id"), str(o, "name"), str(o, "cat"), (int) num(o, "target"), (int) num(o, "type"),
                (int) num(o, "dmg"), (int) num(o, "pow"), (int) num(o, "crit"), sick[0], sick[1], sick[2], ranks,
                o.has("self") && o.get("self").getAsBoolean(), (int) num(rt, "charge"), (int) num(rt, "loop"), num(rt, "rmin"),
                num(rt, "rmax"), num(rt, "recast"), num(rt, "mega"), num(rt, "eff"), (int) num(rt, "smin"), (int) num(rt, "smax"),
                (int) num(rt, "hit"), (int) num(rt, "origin"), str(rt, "loc"), off[0], off[1], off[2], List.copyOf(attacks),
                (int) num(rt, "mt"), (int) num(o, "pd"), num(rt, "near"), (int) num(rt, "mot"), more);
    }

    private static More more(JsonObject o) {
        return new More(num(o, "heal"), num(o, "drain"), num(o, "recoil"), num(o, "cost"), num(o, "cure") != 0, num(o, "aimed") != 0,
                ranks(o, "own"));
    }

    private static List<Rank> ranks(JsonObject o, String key) {
        List<Rank> out = new ArrayList<>();
        if (o.has(key)) {
            for (JsonElement e : o.getAsJsonArray(key)) {
                JsonArray a = e.getAsJsonArray();
                out.add(new Rank(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt()));
            }
        }
        return List.copyOf(out);
    }

    private static double num(JsonObject o, String key) {
        if (!o.has(key) || !o.get(key).isJsonPrimitive()) return 0;
        var p = o.getAsJsonPrimitive(key);
        if (p.isBoolean()) return p.getAsBoolean() ? 1 : 0;
        return p.getAsDouble();
    }

    private static String str(JsonObject o, String key) {
        return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : "";
    }

    private static double pct(JsonObject o, String key, double fallback) {
        return (o.has(key) ? o.get(key).getAsDouble() : fallback) / 100.0;
    }

    private static double[] aff(@Nullable JsonObject o, double[] fallback) {
        if (o == null) return fallback;
        double[] out = new double[AFF_KEYS.length];
        for (int i = 0; i < AFF_KEYS.length; i++) {
            out[i] = o.has(AFF_KEYS[i]) ? o.get(AFF_KEYS[i]).getAsDouble() / 100.0 : fallback[i];
        }
        return out;
    }

    private static int[] ratios(@Nullable JsonArray a) {
        if (a == null || a.isEmpty()) return new int[]{24, 8, 2, 1};
        int[] out = new int[a.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = Math.max(1, a.get(i).getAsInt());
        }
        return out;
    }
}
