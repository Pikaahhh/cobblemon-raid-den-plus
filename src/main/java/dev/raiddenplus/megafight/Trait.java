package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.battles.runner.ShowdownService;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dev.raiddenplus.RaidDenPlus;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Predicate;

record Trait(String id, boolean isItem, JsonObject json, Map<String, List<Rule>> rules) {
    private static final Set<String> TRIGGERS = Set.of("typed", "attack", "defend", "shield", "survives", "hit", "faints", "lands", "uses",
            "in", "out", "low", "turn", "sick", "lowered", "scared", "falls");
    private static final Set<String> OTHER_KEYS = Set.of("times", "step", "keen", "to", "who", "spends", "again", "fallen");
    private static final Map<String, Set<String>> MOVE_FLAGS = new HashMap<>();
    private static final Map<String, String> MEGA_ABILITIES = new HashMap<>();
    private static Map<String, Trait> abilities = Map.of();
    private static Map<String, Trait> items = Map.of();

    record Context(MegaFight fight, Combatant self, @Nullable Combatant foe, ZaMoves.@Nullable Move move, double damage, int effectiveness,
            boolean critical, boolean defending, boolean fromFoe) {
        Context withSelf(Combatant other) {
            return new Context(fight, other, foe, move, damage, effectiveness, critical, defending, fromFoe);
        }

        Context swapped() {
            return new Context(fight, foe == null ? fight.boss : foe, self, move, damage, effectiveness, critical, !defending, true);
        }
    }

    record Rule(Trait trait, JsonObject json, List<Predicate<Context>> conditions, List<Consumer<Context>> effects) {
        boolean matches(Context context) {
            return conditions.stream().allMatch(condition -> condition.test(context));
        }

        double getNumber(String key, double fallback) {
            return json.has(key) ? json.get(key).getAsDouble() : fallback;
        }

        String getText(String key) {
            return json.has(key) ? json.get(key).getAsString() : "";
        }
    }

    static @Nullable Trait getAbility(String id) { return abilities.get(id); }

    static @Nullable Trait getItem(@Nullable String id) {
        if (id == null) return null;
        return items.get(id);
    }

    static @Nullable String getMegaAbility(String species) { return MEGA_ABILITIES.get(species); }

    static boolean moveHasFlag(ZaMoves.@Nullable Move move, String name) {
        return move != null && MOVE_FLAGS.getOrDefault(move.id, Set.of()).contains(name);
    }

    boolean hasFlag(String key) { return json.has(key) && json.get(key).getAsBoolean(); }

    boolean listContains(String key, String value) {
        return json.has(key) && contains(json.get(key), value);
    }

    static boolean contains(JsonElement element, String name) {
        return element instanceof JsonArray list && list.contains(new JsonPrimitive(name));
    }

    double getFormNumber(String key, double fallback) {
        if (json.get("form") instanceof JsonObject form && form.has(key)) return form.get(key).getAsDouble();
        return fallback;
    }

    static void load() {
        MEGA_ABILITIES.clear();
        abilities = BattleMoveFiles.readWithAddons("/data/raid_den_plus/za/abilities.json", (id, json) -> parse(id, json, false));
        items = BattleMoveFiles.readWithAddons("/data/raid_den_plus/za/items.json", (id, json) -> parse(id, json, true));
        MOVE_FLAGS.clear();
        try {
            for (JsonElement move : ShowdownService.Companion.getService().getRegistryData("move")) readMoveFlags(move.getAsJsonObject());
        } catch (RuntimeException | LinkageError e) {
            RaidDenPlus.LOGGER.warn("Couldn't ask Showdown which moves make contact and so on, so some abilities won't do anything", e);
        }
    }

    private static void readMoveFlags(JsonObject move) {
        Set<String> flags = new HashSet<>(move.has("flags") ? move.getAsJsonObject("flags").keySet() : Set.of());
        if (move.has("recoil") || move.has("hasCrashDamage")) flags.add("recoil");
        if (move.get("secondaries") instanceof JsonArray) flags.add("secondary");
        MOVE_FLAGS.put(move.get("id").getAsString(), flags);
    }

    static Trait parse(String id, JsonObject json, boolean isItem) {
        Trait trait = new Trait(id, isItem, json, new HashMap<>());
        for (String trigger : TRIGGERS) {
            if (!json.has(trigger)) continue;
            trait.rules.put(trigger, json.getAsJsonArray(trigger).asList().stream()
                    .map(rule -> parseRule(trait, rule.getAsJsonObject())).toList());
        }
        if (json.has("mega")) MEGA_ABILITIES.put(json.get("mega").getAsString(), id);
        return trait;
    }

    private static Rule parseRule(Trait trait, JsonObject json) {
        List<Predicate<Context>> conditions = new ArrayList<>();
        List<Consumer<Context>> effects = new ArrayList<>();
        json.asMap().forEach((key, value) -> {
            BiPredicate<JsonElement, Context> condition;
            if (key.equals("below")) condition = (element, context) -> isBelow(trait, element.getAsDouble(), context);
            else condition = TraitRules.CONDITIONS.get(key);
            BiConsumer<JsonElement, Context> effect = TraitRules.EFFECTS.get(key);
            if (condition != null) conditions.add(context -> condition.test(value, context));
            else if (effect != null) effects.add(context -> effect.accept(value, context));
            else if (!OTHER_KEYS.contains(key)) throw new IllegalArgumentException("nothing here is called " + key);
        });
        return new Rule(trait, json, conditions, effects);
    }

    // On a move or item this counts any time HP is under the line. For anything else it's only when it drops past it
    private static boolean isBelow(Trait trait, double threshold, Context context) {
        if (trait.hasFlag("berry")) threshold = Math.max(threshold, context.fight.traits.getNumber(context.self, "berry_below", 0));
        threshold *= context.self.maxHp;
        return context.self.hp <= threshold && (trait.isItem || context.move != null || context.self.hp + context.damage > threshold);
    }
}
