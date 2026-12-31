package dev.raiddenplus.compat;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.*;
import java.util.function.*;

// Same as Scarlet and Violet where you get the guaranteed rewards and then a few random draws
public final class SvRaidRewardTable {
    public record Boss(String stat, String teraType, List<Drop> drops) {}
    public record Drop(String item, double weight) {}
    private record Stat(String ivUpItem, String ivDownItem, String feather, String berry, String vitamin, List<String> mints) {}
    private record StarRewards(List<Entry> guaranteed, int draws, List<Entry> pool) {}

    private record Entry(String item, int count, double weight, double chance, boolean isRare, String receiver) {
        static Entry fromJson(JsonElement json) {
            JsonObject entry = json.getAsJsonObject();
            int itemCount = entry.has("count") ? entry.get("count").getAsInt() : 1;
            double rollWeight = entry.has("weight") ? entry.get("weight").getAsDouble() : 1;
            double dropChance = entry.has("chance") ? entry.get("chance").getAsDouble() : 100;
            String receiver = entry.has("who") ? entry.get("who").getAsString() : "";
            return new Entry(entry.get("item").getAsString(), itemCount, rollWeight, dropChance,
                    entry.has("rare") && entry.get("rare").getAsBoolean(), receiver);
        }
    }

    private final Map<String, Stat> stats = new LinkedHashMap<>();
    private final List<Double> extraDrawOdds;
    private final TreeMap<Integer, StarRewards> rewardsByStars = new TreeMap<>();

    public static SvRaidRewardTable read(JsonObject json) { return new SvRaidRewardTable(json, json); }

    public static SvRaidRewardTable readMaxRaid(JsonObject json) {
        return new SvRaidRewardTable(json, json.getAsJsonObject("max"));
    }

    private SvRaidRewardTable(JsonObject json, JsonObject raidJson) {
        json.getAsJsonObject("stats").asMap().forEach((name, statJson) -> {
            JsonObject stat = statJson.getAsJsonObject();
            stats.put(name, new Stat(stat.get("iv_up").getAsString(), stat.get("iv_down").getAsString(), stat.get("feather").getAsString(),
                    stat.get("berry").getAsString(), stat.get("vitamin").getAsString(),
                    readList(stat.get("mints"), JsonElement::getAsString)));
        });

        extraDrawOdds = readList(raidJson.get("more_draws"), JsonElement::getAsDouble);
        raidJson.getAsJsonObject("stars").asMap().forEach((name, starJson) -> {
            JsonObject starObject = starJson.getAsJsonObject();
            StarRewards starRewards = new StarRewards(readList(starObject.get("always"), Entry::fromJson),
                    starObject.get("draws").getAsInt(), readList(starObject.get("pool"), Entry::fromJson));
            if (starRewards.pool.isEmpty() && starRewards.draws > 0) {
                throw new IllegalArgumentException("nothing to draw at " + name + " stars");
            }
            rewardsByStars.put(Integer.parseInt(name), starRewards);
        });

        if (rewardsByStars.isEmpty() || stats.isEmpty() || extraDrawOdds.isEmpty()) {
            throw new IllegalArgumentException("no stars, stats or draws");
        }
    }

    private static <T> List<T> readList(JsonElement json, Function<JsonElement, T> readEntry) {
        return json.getAsJsonArray().asList().stream().map(readEntry).toList();
    }

    public Map<String, Integer> roll(int stars, Boss boss, boolean isHost, Predicate<String> isKnownItem, Random random) {
        Map.Entry<Integer, StarRewards> foundEntry = rewardsByStars.floorEntry(stars);
        StarRewards starRewards = (foundEntry == null ? rewardsByStars.firstEntry() : foundEntry).getValue();
        List<Stat> allStats = List.copyOf(stats.values());
        Stat bossStat = stats.getOrDefault(boss.stat, allStats.getFirst());
        String[] ivUpItems = {bossStat.ivUpItem, allStats.get(random.nextInt(allStats.size())).ivUpItem};
        String ivDownItem = allStats.get(random.nextInt(allStats.size())).ivDownItem;
        Map<String, Integer> rareRewards = new LinkedHashMap<>();
        Map<String, Integer> otherRewards = new LinkedHashMap<>();
        for (Entry entry : starRewards.guaranteed) {
            if ((entry.receiver.isEmpty() || entry.receiver.equals("host") == isHost)
                    && (entry.chance >= 100 || random.nextDouble() * 100 < entry.chance)) {
                addReward(entry, bossStat, boss, ivUpItems, ivDownItem, isKnownItem, random, rareRewards, otherRewards);
            }
        }

        int drawCount = 0;
        if (!starRewards.pool.isEmpty()) drawCount = starRewards.draws + pickIndex(extraDrawOdds, random);
        for (int i = 0; i < drawCount; i++) {
            addReward(drawWeighted(starRewards.pool, Entry::weight, random), bossStat, boss, ivUpItems, ivDownItem, isKnownItem, random,
                    rareRewards, otherRewards);
        }
        otherRewards.forEach((item, count) -> rareRewards.merge(item, count, Integer::sum));
        return rareRewards;
    }

    private static void addReward(Entry entry, Stat bossStat, Boss boss, String[] ivUpItems, String ivDownItem,
            Predicate<String> isKnownItem, Random random, Map<String, Integer> rareRewards, Map<String, Integer> otherRewards) {
        Map<String, Integer> rewards = entry.isRare ? rareRewards : otherRewards;
        if (entry.item.equals("#material")) {
            boolean hasDrops = boss.drops.stream().mapToDouble(Drop::weight).sum() > 0;
            for (int i = 0; i < entry.count; i++) {
                rewards.merge(hasDrops ? drawWeighted(boss.drops, Drop::weight, random).item : ivUpItems[random.nextInt(2)], 1,
                        Integer::sum);
            }
            return;
        }

        String item = switch (entry.item) {
            case "#none" -> null;
            case "#iv_up" -> ivUpItems[random.nextInt(2)];
            case "#iv_down" -> ivDownItem;
            case "#feather" -> bossStat.feather;
            case "#berry" -> bossStat.berry;
            case "#vitamin" -> bossStat.vitamin;
            case "#mint" -> bossStat.mints.isEmpty() ? null : bossStat.mints.get(random.nextInt(bossStat.mints.size()));
            case "#tera_shard" -> boss.teraType.isEmpty() ? null : "mega_showdown:" + boss.teraType + "_tera_shard";
            default -> entry.item;
        };
        if (item == null) return;
        if (!isKnownItem.test(item)) {
            item = ivUpItems[random.nextInt(2)];
            rewards = otherRewards;
        }
        rewards.merge(item, entry.count, Integer::sum);
    }

    private static <T> T drawWeighted(List<T> choices, ToDoubleFunction<T> weight, Random random) {
        double total = 0;
        for (T choice : choices) total += weight.applyAsDouble(choice);
        double remaining = random.nextDouble() * total;
        for (T choice : choices) {
            remaining -= weight.applyAsDouble(choice);
            if (remaining < 0) return choice;
        }
        return choices.getLast();
    }

    private static int pickIndex(List<Double> odds, Random random) {
        double total = 0;
        for (double weight : odds) total += weight;
        double remaining = random.nextDouble() * total;
        for (int i = 0; i < odds.size(); i++) {
            remaining -= odds.get(i);
            if (remaining < 0) return i;
        }
        return 0;
    }
}
