package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.pokemon.Pokemon;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** How each Rogue Mega fights in Legends Z-A. */
final class ZaBosses {
    record Def(int id, double speed, double life, double distance, int shape, double radius, double height, int moves, double homing,
            boolean sized, int land, int child, double every, boolean now, double interval, int touches, int trainer, double grows,
            double over, String thing, boolean looks, @Nullable Special special) {
        static final int RAY = 4;

        Def(int id, double speed, double life, double distance, int shape, double radius, double height, int moves, double homing,
                boolean sized, int land, int child, double every, boolean now, double interval, int touches, int trainer, double grows,
                double over, String thing, boolean looks) {
            this(id, speed, life, distance, shape, radius, height, moves, homing, sized, land, child, every, now, interval, touches,
                    trainer, grows, over, thing, looks, null);
        }

        boolean hurts() {
            return touches != 0;
        }

        Def lasting(double seconds) {
            return new Def(id, speed, seconds, distance, shape, radius, height, moves, homing, sized, land, child, every, now, interval,
                    touches, trainer, grows, over, thing, looks, special);
        }

        Def hurting(double wide, int much) {
            return new Def(id, speed, life, distance, shape, wide, height, moves, homing, sized, land, child, every, now, interval, 3, much,
                    grows, over, thing, looks, special);
        }

        double seconds() {
            return life > 0 ? life : speed > 0 && distance > 0 ? distance / speed : speed > 0 ? 3 : 0.3;
        }
    }

    record Special(int[] rainAt, int rain, double high, double spread, double[][] trace, int trail, int until, double @Nullable [] band) {
        boolean rains() {
            return rainAt.length > 0;
        }

        boolean traces() {
            return trace.length > 0;
        }

        double[] end(double frame) {
            for (int i = 1; i < trace.length; i++) {
                if (frame >= trace[i][0]) continue;
                double[] a = trace[i - 1];
                double[] b = trace[i];
                double k = Math.clamp((frame - a[0]) / (b[0] - a[0]), 0, 1);
                return new double[]{a[1] + (b[1] - a[1]) * k, a[2] + (b[2] - a[2]) * k};
            }
            return new double[]{trace[trace.length - 1][1], trace[trace.length - 1][2]};
        }
    }

    record Shoot(int frame, int shot, int count, String from, Vec3 offset, Vec3 turn, Vec3 first, Vec3 step, String point, String when) {
    }

    record Health(double[][] hp, double @Nullable [] stats, double[] stagger, List<Integer> down, Map<String, Double> checks) {
        double times(int level) {
            if (level <= hp[0][0]) return hp[0][1];
            for (int i = 1; i < hp.length; i++) {
                if (level <= hp[i][0]) return hp[i - 1][1] + (hp[i][1] - hp[i - 1][1]) * (level - hp[i - 1][0]) / (hp[i][0] - hp[i - 1][0]);
            }
            return hp[hp.length - 1][1];
        }
    }

    private static final Health PLAIN = new Health(new double[][]{{34, 12}, {70, 20}}, null,
            new double[]{.06, .06, .06, .06, .06, .06, .06, .06, .06, .06}, List.of(3, 6, 10), Map.of());
    private static final String HEALTH = "/data/" + RaidDenPlus.NAMESPACE + "/za/health.json";
    private static final String SIZES = "/data/" + RaidDenPlus.NAMESPACE + "/za/sizes.json";
    private static volatile Map<String, Health> healths;

    static Health health(String dex) {
        if (healths == null) {
            Map<String, Health> read = new HashMap<>();
            try (InputStream in = AddonFiles.openOurs(HEALTH)) {
                if (in == null) throw new IOException("health.json is missing from the jar");
                for (Map.Entry<String, JsonElement> e : AddonFiles
                        .merge(HEALTH, JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject(), false)
                        .entrySet()) {
                    JsonObject o = e.getValue().getAsJsonObject();
                    JsonArray hp = o.getAsJsonArray("hp");
                    double[][] at = new double[hp.size()][];
                    for (int i = 0; i < at.length; i++) {
                        at[i] = doubles(hp.get(i).getAsJsonArray());
                    }
                    List<Integer> down = new ArrayList<>();
                    for (JsonElement d : o.getAsJsonArray("down")) {
                        down.add(d.getAsInt());
                    }
                    Map<String, Double> checks = new HashMap<>();
                    for (Map.Entry<String, JsonElement> c : o.getAsJsonObject("checks").entrySet()) {
                        checks.put(c.getKey(), c.getValue().getAsDouble());
                    }
                    read.put(e.getKey(), new Health(at, o.has("stats") ? doubles(o.getAsJsonArray("stats")) : null,
                            doubles(o.getAsJsonArray("stagger")), List.copyOf(down), checks));
                }
            } catch (IOException | RuntimeException e) {
                RaidDenPlus.LOGGER.warn("Mega fight: couldn't read the bosses' health", e);
            }
            healths = read;
        }
        Health own = healths.get(dex);
        return own != null ? own : healths.getOrDefault("", PLAIN);
    }

    private static double[] doubles(JsonArray a) {
        double[] out = new double[a.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = a.get(i).getAsDouble();
        }
        return out;
    }

    static final String ZYGARDE = "zygarde";
    static final String CELLS_10 = ZYGARDE + "10";
    static final String CELLS_50 = ZYGARDE + "50";
    static final String COMPLETE = ZYGARDE + "100";
    static final String ZYGARDE_MEGA = ZYGARDE + "mega";
    static final String ABSOL = "absol";
    static final String ABSOL_Z = ABSOL + "z";

    static String key(Pokemon pokemon) {
        String species = pokemon.getSpecies().getResourceIdentifier().getPath();
        Set<String> aspects = pokemon.getAspects();
        if (species.equals(ABSOL)) return aspects.stream().anyMatch(a -> a.startsWith("mega") && a.endsWith("_z")) ? ABSOL_Z : ABSOL;
        if (!species.equals(ZYGARDE)) return species;
        return aspects.contains("10-percent") ? CELLS_10 : aspects.contains("complete-percent") || mega(pokemon) ? COMPLETE : CELLS_50;
    }

    static boolean wholeFight(Pokemon pokemon) {
        return mega(pokemon) && key(pokemon).equals(COMPLETE);
    }

    static double partHp(Pokemon pokemon, String key) {
        int base = !wholeFight(pokemon) ? 216 : key.equals(CELLS_10) ? 54 : key.equals(CELLS_50) ? 108 : 216;
        double level = pokemon.getLevel();
        return ((base * 2 + 31) * level / 100 + level + 10) / ((216 * 2 + 31) * level / 100 + level + 10);
    }

    static String sizeKey(Pokemon pokemon) {
        String key = key(pokemon);
        return key.equals(COMPLETE) && mega(pokemon) ? ZYGARDE_MEGA : key;
    }

    private static boolean mega(Pokemon pokemon) {
        for (String a : pokemon.getAspects()) {
            if (a.startsWith("mega")) return true;
        }
        return false;
    }

    static Health health(String key, String dex) {
        Health any = health(dex);
        Health own = healths.get(key);
        return own != null ? own : any;
    }

    private static volatile Map<String, double[]> sizes;

    static double @Nullable [] size(String species) {
        if (sizes == null) {
            Map<String, double[]> read = new HashMap<>();
            try (InputStream in = AddonFiles.openOurs(SIZES)) {
                if (in != null) {
                    for (Map.Entry<String, JsonElement> e : AddonFiles
                            .merge(SIZES, JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject(),
                                    false)
                            .entrySet()) {
                        read.put(e.getKey(), doubles(e.getValue().getAsJsonArray()));
                    }
                }
            } catch (IOException | RuntimeException e) {
                RaidDenPlus.LOGGER.warn("Mega fight: couldn't read the bosses' sizes", e);
            }
            sizes = read;
        }
        return sizes.get(species);
    }

    record Span(int from, int to, String when) {
        boolean has(int frame) {
            return frame >= from && frame < to;
        }
    }

    record Tag(int frame, String tag, boolean add, String when) {
    }

    record Jump(Span in, String tag, int to) {
    }

    record Anim(int frame, int id, String when) {
    }

    record Hold(int frame, boolean charge, String when) {
    }

    record Turn(int from, int to, double degrees, String when) {
    }

    record Step(int from, int to, Vec3 by, boolean along, String when) {
    }

    record Stage(int end, List<Shoot> shots, List<Span> face, List<Span> gone, List<Tag> tags, List<Jump> jumps, List<Hold> holds,
            List<Anim> anims, List<Turn> turns, List<Step> steps, String arena) {
        boolean staged() {
            if (!gone.isEmpty() || !jumps.isEmpty() || !turns.isEmpty()) return true;
            for (Tag t : tags) {
                if (t.tag.startsWith("MegaWaza") || t.tag.startsWith("DPSCheck")) return true;
            }
            for (Shoot s : shots) {
                if (defs.get(s.shot) != null && defs.get(s.shot).special != null) return true;
            }
            for (Shoot s : shots) {
                if (!s.point.isEmpty() || !s.when.isEmpty() || s.frame != shots.getFirst().frame) return true;
            }
            return false;
        }
    }

    private static final int BOUNCE = 1006;
    private static volatile Map<Integer, Stage> stages;
    private static Map<Integer, Def> defs = Map.of();
    private static Map<String, Map<String, Vec3>> points = Map.of();
    private static Map<String, Map<String, List<String>>> groups = Map.of();
    private static Map<String, JsonArray> nodes = Map.of();
    private static Map<String, JsonArray> roots = Map.of();

    private ZaBosses() {
    }

    static @Nullable Stage stage(int move) {
        load();
        Stage s = stages.get(move);
        return s == null || s.shots.isEmpty() && s.gone.isEmpty() || !s.staged() ? null : s;
    }

    static @Nullable Def def(int id) {
        load();
        return id == 0 ? null : defs.get(id);
    }

    static @Nullable Vec3 point(String arena, String name) {
        load();
        return points.getOrDefault(arena, Map.of()).get(name);
    }

    static List<String> group(String arena, String name) {
        load();
        return groups.getOrDefault(arena, Map.of()).getOrDefault(name, List.of());
    }

    static @Nullable JsonArray node(String id) {
        load();
        return nodes.get(id);
    }

    static @Nullable JsonArray trees(String species) {
        load();
        return roots.get(species);
    }

    private static synchronized void load() {
        if (stages != null) return;
        Map<Integer, Stage> out = new HashMap<>();
        Map<Integer, Def> shots = new HashMap<>();
        Map<String, Map<String, Vec3>> where = new HashMap<>();
        Map<String, Map<String, List<String>>> several = new HashMap<>();
        Map<String, JsonArray> tree = new HashMap<>();
        Map<String, JsonArray> first = new HashMap<>();
        String path = "/data/" + RaidDenPlus.NAMESPACE + "/za/bosses.json";
        try (InputStream in = AddonFiles.openOurs(path)) {
            if (in == null) throw new IllegalStateException(path + " is missing from the jar");
            JsonObject root = AddonFiles.merge(path,
                    JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject(), true);
            for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("moves").entrySet()) {
                out.put(Integer.parseInt(e.getKey()), stage(e.getValue().getAsJsonObject()));
            }
            for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("shots").entrySet()) {
                JsonObject o = e.getValue().getAsJsonObject();
                int id = Integer.parseInt(e.getKey());
                shots.put(id,
                        new Def(id, num(o, "v"), num(o, "life"), num(o, "dist"), (int) num(o, "shape"), num(o, "r"), num(o, "h"),
                                (int) num(o, "move"), num(o, "turn"), num(o, "size") != 0, (int) num(o, "land"), (int) num(o, "child"),
                                num(o, "every"), num(o, "now") != 0, num(o, "iv"), (int) num(o, "hurts"), (int) num(o, "pd"),
                                o.has("grow") ? o.getAsJsonArray("grow").get(0).getAsDouble() : 1,
                                o.has("grow") ? o.getAsJsonArray("grow").get(1).getAsDouble() / 30 : 0,
                                o.has("thing") ? o.get("thing").getAsString() : "", o.has("look"), special(o)));
            }
            for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("points").entrySet()) {
                Map<String, Vec3> at = new HashMap<>();
                for (Map.Entry<String, JsonElement> p : e.getValue().getAsJsonObject().entrySet()) {
                    at.put(p.getKey(), vec(p.getValue()));
                }
                where.put(e.getKey(), at);
            }
            if (root.has("groups")) {
                for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("groups").entrySet()) {
                    Map<String, List<String>> set = new HashMap<>();
                    for (Map.Entry<String, JsonElement> p : e.getValue().getAsJsonObject().entrySet()) {
                        List<String> names = new ArrayList<>();
                        for (JsonElement n : p.getValue().getAsJsonArray()) {
                            names.add(n.getAsString());
                        }
                        set.put(p.getKey(), List.copyOf(names));
                    }
                    several.put(e.getKey(), set);
                }
            }
            JsonObject trees = root.getAsJsonObject("trees");
            for (Map.Entry<String, JsonElement> e : trees.getAsJsonObject("nodes").entrySet()) {
                tree.put(e.getKey(), e.getValue().getAsJsonArray());
            }
            for (Map.Entry<String, JsonElement> e : trees.getAsJsonObject("roots").entrySet()) {
                if (!e.getValue().getAsJsonArray().isEmpty()) first.put(e.getKey(), e.getValue().getAsJsonArray());
            }
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.error("Couldn't read how the Mega bosses fight, they pick their moves at random", e);
            out.clear();
            first.clear();
        }
        Def lands = shots.get(BOUNCE);
        if (lands != null && !lands.hurts()) shots.put(BOUNCE, lands.hurting(2.5, 80));
        defs = shots;
        points = where;
        groups = several;
        nodes = tree;
        roots = first;
        stages = out;
    }

    private static @Nullable Special special(JsonObject o) {
        if (!o.has("rain") && !o.has("trace") && !o.has("band")) return null;
        JsonObject rain = o.has("rain") ? o.getAsJsonObject("rain") : new JsonObject();
        int[] at = new int[rain.has("at") ? rain.getAsJsonArray("at").size() : 0];
        for (int i = 0; i < at.length; i++) {
            at[i] = rain.getAsJsonArray("at").get(i).getAsInt();
        }
        double[][] trace = new double[o.has("trace") ? o.getAsJsonArray("trace").size() : 0][];
        for (int i = 0; i < trace.length; i++) {
            trace[i] = doubles(o.getAsJsonArray("trace").get(i).getAsJsonArray());
        }
        return new Special(at, (int) num(rain, "shot"), num(rain, "high"), num(rain, "spread"), trace, (int) num(o, "trail"),
                (int) num(o, "until"), o.has("band") ? doubles(o.getAsJsonArray("band")) : null);
    }

    private static Stage stage(JsonObject o) {
        List<Shoot> shots = new ArrayList<>();
        for (JsonArray r : rows(o, "shots")) {
            shots.add(new Shoot(r.get(0).getAsInt(), r.get(1).getAsInt(), Math.max(1, r.get(2).getAsInt()), r.get(3).getAsString(),
                    at(r, 4), at(r, 5), at(r, 6), at(r, 7),
                    r.size() > 8 && !r.get(8).getAsString().equals("0") ? r.get(8).getAsString() : "", when(r, 9)));
        }
        List<Tag> tags = new ArrayList<>();
        for (JsonArray r : rows(o, "tags")) {
            tags.add(new Tag(r.get(0).getAsInt(), r.get(2).getAsString(), r.get(3).getAsInt() != 0, when(r, 4)));
            if (r.get(2).getAsString().equals(MegaFight.UNTOUCHABLE))
                tags.add(new Tag(r.get(1).getAsInt(), MegaFight.UNTOUCHABLE, false, when(r, 4)));
        }
        List<Jump> jumps = new ArrayList<>();
        for (JsonArray r : rows(o, "jumps")) {
            jumps.add(
                    new Jump(new Span(r.get(0).getAsInt(), r.get(1).getAsInt(), when(r, 4)), r.get(2).getAsString(), r.get(3).getAsInt()));
        }
        List<Hold> holds = new ArrayList<>();
        for (JsonArray r : rows(o, "holds")) {
            holds.add(new Hold(r.get(0).getAsInt(), r.get(1).getAsString().equals("charge"), when(r, 2)));
        }
        List<Anim> anims = new ArrayList<>();
        for (JsonArray r : rows(o, "anims")) {
            anims.add(new Anim(r.get(0).getAsInt(), r.get(1).getAsInt(), when(r, 2)));
        }
        List<Turn> turns = new ArrayList<>();
        for (JsonArray r : rows(o, "turns")) {
            turns.add(new Turn(r.get(0).getAsInt(), r.get(1).getAsInt(), r.get(2).getAsDouble(), when(r, 3)));
        }
        List<Step> steps = new ArrayList<>();
        for (JsonArray r : rows(o, "steps")) {
            steps.add(new Step(r.get(0).getAsInt(), r.get(1).getAsInt(), at(r, 2), r.get(3).getAsInt() != 0, when(r, 4)));
        }
        return new Stage((int) num(o, "end"), List.copyOf(shots), spans(o, "face"), spans(o, "gone"), List.copyOf(tags), List.copyOf(jumps),
                List.copyOf(holds), List.copyOf(anims), List.copyOf(turns), List.copyOf(steps),
                o.has("arena") ? o.get("arena").getAsString() : "");
    }

    private static List<Span> spans(JsonObject o, String key) {
        List<Span> out = new ArrayList<>();
        for (JsonArray r : rows(o, key)) {
            out.add(new Span(r.get(0).getAsInt(), r.get(1).getAsInt(), when(r, 2)));
        }
        return List.copyOf(out);
    }

    private static List<JsonArray> rows(JsonObject o, String key) {
        List<JsonArray> out = new ArrayList<>();
        if (o.has(key)) {
            for (JsonElement e : o.getAsJsonArray(key)) {
                out.add(e.getAsJsonArray());
            }
        }
        return out;
    }

    private static String when(JsonArray row, int i) {
        return row.size() > i ? row.get(i).getAsString() : "";
    }

    private static Vec3 at(JsonArray row, int i) {
        return row.size() > i ? vec(row.get(i)) : Vec3.ZERO;
    }

    private static Vec3 vec(JsonElement e) {
        if (!e.isJsonArray()) return Vec3.ZERO;
        JsonArray a = e.getAsJsonArray();
        return new Vec3(a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble());
    }

    private static double num(JsonObject o, String key) {
        return o.has(key) ? o.get(key).getAsDouble() : 0;
    }
}
