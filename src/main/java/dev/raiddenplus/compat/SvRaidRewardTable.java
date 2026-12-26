package dev.raiddenplus.compat;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.function.Predicate;

/** Raid reward tables by star, rolled the way Scarlet and Violet do it: the fixed rewards first, then a number of weighted draws from the
 * star's pool. */
public final class SvRaidRewardTable {
    public record Boss(String stat, String tera, List<Drop> drops) {
    }

    public record Drop(String item, double weight) {
    }

    public record Roll(Map<String, Integer> items) {
    }

    private record Stat(String up, String down, String feather, String berry, String vitamin, List<String> mints) {
    }

    private record Entry(String item, int count, double weight, double chance, boolean rare, String who) {
        static Entry of(JsonElement json) {
            JsonObject o = json.getAsJsonObject();
            return new Entry(o.get("item").getAsString(), o.has("count") ? o.get("count").getAsInt() : 1,
                    o.has("weight") ? o.get("weight").getAsDouble() : 1, o.has("chance") ? o.get("chance").getAsDouble() : 100,
                    o.has("rare") && o.get("rare").getAsBoolean(), o.has("who") ? o.get("who").getAsString() : "");
        }
    }

    private record Star(List<Entry> always, int draws, List<Entry> pool) {
    }

    private final Map<String, Stat> stats = new LinkedHashMap<>();
    private final List<Double> more = new ArrayList<>();
    private final TreeMap<Integer, Star> stars = new TreeMap<>();

    private SvRaidRewardTable() {
    }

    public static SvRaidRewardTable of(JsonObject json) {
        return of(json, json);
    }

    public static SvRaidRewardTable max(JsonObject json) {
        return of(json, json.getAsJsonObject("max"));
    }

    private static SvRaidRewardTable of(JsonObject json, JsonObject part) {
        SvRaidRewardTable table = new SvRaidRewardTable();
        for (Map.Entry<String, JsonElement> e : json.getAsJsonObject("stats").entrySet()) {
            JsonObject o = e.getValue().getAsJsonObject();
            table.stats.put(e.getKey(), new Stat(o.get("iv_up").getAsString(), o.get("iv_down").getAsString(),
                    o.get("feather").getAsString(), o.get("berry").getAsString(), o.get("vitamin").getAsString(), strings(o.get("mints"))));
        }
        for (JsonElement each : part.getAsJsonArray("more_draws")) {
            table.more.add(each.getAsDouble());
        }
        for (Map.Entry<String, JsonElement> e : part.getAsJsonObject("stars").entrySet()) {
            JsonObject o = e.getValue().getAsJsonObject();
            Star star = new Star(entries(o.get("always")), o.get("draws").getAsInt(), entries(o.get("pool")));
            if (star.pool.isEmpty() && star.draws > 0) throw new IllegalArgumentException("nothing to draw at " + e.getKey() + " stars");
            table.stars.put(Integer.parseInt(e.getKey()), star);
        }
        if (table.stars.isEmpty() || table.stats.isEmpty() || table.more.isEmpty())
            throw new IllegalArgumentException("no stars, stats or draws");
        return table;
    }

    private static List<Entry> entries(JsonElement json) {
        List<Entry> out = new ArrayList<>();
        for (JsonElement each : json.getAsJsonArray()) {
            out.add(Entry.of(each));
        }
        return List.copyOf(out);
    }

    private static List<String> strings(JsonElement json) {
        List<String> out = new ArrayList<>();
        for (JsonElement each : json.getAsJsonArray()) {
            out.add(each.getAsString());
        }
        return List.copyOf(out);
    }

    public Roll roll(int star, Boss boss, boolean host, Predicate<String> known, Random random) {
        Map.Entry<Integer, Star> found = stars.floorEntry(star);
        Star s = (found == null ? stars.firstEntry() : found).getValue();
        List<Stat> all = List.copyOf(stats.values());
        Stat mine = stats.getOrDefault(boss.stat, all.getFirst());
        String[] up = {mine.up, all.get(random.nextInt(all.size())).up};
        String down = all.get(random.nextInt(all.size())).down;
        Map<String, Integer> rare = new LinkedHashMap<>();
        Map<String, Integer> got = new LinkedHashMap<>();
        for (Entry e : s.always) {
            if ((e.who.isEmpty() || e.who.equals("host") == host) && (e.chance >= 100 || random.nextDouble() * 100 < e.chance)) {
                give(e, mine, boss, up, down, known, random, rare, got);
            }
        }
        double total = 0;
        for (Entry e : s.pool) {
            total += e.weight;
        }
        for (int i = s.pool.isEmpty() ? 0 : s.draws + pick(more, random); i > 0; i--) {
            double at = random.nextDouble() * total;
            Entry drawn = s.pool.getLast();
            for (Entry e : s.pool) {
                at -= e.weight;
                if (at < 0) {
                    drawn = e;
                    break;
                }
            }
            give(drawn, mine, boss, up, down, known, random, rare, got);
        }
        Map<String, Integer> rows = new LinkedHashMap<>(rare);
        got.forEach((item, n) -> rows.merge(item, n, Integer::sum));
        return new Roll(rows);
    }

    private static void give(Entry e, Stat mine, Boss boss, String[] up, String down, Predicate<String> known, Random random,
            Map<String, Integer> rare, Map<String, Integer> got) {
        Map<String, Integer> into = e.rare ? rare : got;
        if (e.item.equals("#material")) {
            for (int i = 0; i < e.count; i++) {
                String drop = drop(boss.drops, random);
                into.merge(drop == null ? up[random.nextInt(2)] : drop, 1, Integer::sum);
            }
            return;
        }
        String item = switch (e.item) {
            case "#none" -> null;
            case "#iv_up" -> up[random.nextInt(2)];
            case "#iv_down" -> down;
            case "#feather" -> mine.feather;
            case "#berry" -> mine.berry;
            case "#vitamin" -> mine.vitamin;
            case "#mint" -> mine.mints.isEmpty() ? null : mine.mints.get(random.nextInt(mine.mints.size()));
            case "#tera_shard" -> boss.tera.isEmpty() ? null : "mega_showdown:" + boss.tera + "_tera_shard";
            default -> e.item;
        };
        if (item == null) return;
        if (!known.test(item)) {
            item = up[random.nextInt(2)];
            into = got;
        }
        into.merge(item, e.count, Integer::sum);
    }

    private static @Nullable String drop(List<Drop> drops, Random random) {
        double total = 0;
        for (Drop each : drops) {
            total += each.weight;
        }
        if (total <= 0) return null;
        double at = random.nextDouble() * total;
        for (Drop each : drops) {
            if ((at -= each.weight) < 0) return each.item;
        }
        return drops.getLast().item;
    }

    private static int pick(List<Double> odds, Random random) {
        double total = 0;
        for (double each : odds) {
            total += each;
        }
        double at = random.nextDouble() * total;
        for (int i = 0; i < odds.size(); i++) {
            if ((at -= odds.get(i)) < 0) return i;
        }
        return 0;
    }
}
