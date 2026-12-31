package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.api.types.ElementalType;
import com.cobblemon.mod.common.api.types.ElementalTypes;
import com.cobblemon.mod.common.pokemon.Gender;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;

import static java.util.Map.entry;

final class TraitRules {
    private static final List<String> STATUS_NAMES = List.of("none", "paralysis", "sleep", "freeze", "burn", "poison");
    private static final List<String> STAT_NAMES = List.of("any", "attack", "defence", "special_attack", "special_defence");

    static final Map<String, BiPredicate<JsonElement, Trait.Context>> CONDITIONS = Map.ofEntries(
            entry("type", (value, context) -> context.move() != null && context.move().type >= 0
                    && Trait.contains(value, ZaDamage.TYPES[context.move().type])),
            entry("flag", (value, context) -> {
                if (!value.getAsString().equals("contact")) return Trait.moveHasFlag(context.move(), value.getAsString());
                Combatant attacker = context.defending() ? context.foe() : context.self();
                return context.fight().traits.makesContact(attacker, context.move());
            }),
            entry("theirs", (value, context) -> context.foe() != null),
            entry("category", (value, context) -> context.move() != null && !context.move().isStatus()
                    && context.move().isPhysical() == value.getAsString().equals("physical")),
            entry("move", (value, context) -> context.move() != null && context.move().id.equals(value.getAsString())),
            entry("attacks", (value, context) -> context.move() != null && !context.move().isStatus()),
            entry("power", (value, context) -> context.move() != null && ZaMoves.get(context.move().id) instanceof ZaMoves.Move move
                    && move.power <= value.getAsInt()),
            entry("effect", (value, context) -> switch (value.getAsString()) {
                case "super" -> context.effectiveness() > 0;
                case "weak" -> context.effectiveness() < 0;
                default -> context.effectiveness() <= 0;
            }),
            entry("stab", (value, context) -> context.self().getTypes().stream()
                    .anyMatch(type -> ZaDamage.getTypeIndex(type.getName()) == context.move().type)),
            entry("crit", (value, context) -> context.critical()),
            entry("status", (value, context) -> hasStatus(value.getAsString(), context.self())),
            entry("foe", (value, context) -> context.foe() != null && hasStatus(value.getAsString(), context.foe())),
            entry("hurt", (value, context) -> context.self().hp < context.self().maxHp),
            entry("full", (value, context) -> context.self().hp >= context.self().maxHp),
            entry("chance", (value, context) -> context.fight().random.nextInt(100) < value.getAsInt()),
            entry("first", (value, context) -> context.fight().tick < context.self().traitState.enteredAt
                    + value.getAsInt() * Traits.TICKS_PER_TURN),
            entry("unchanged", (value, context) -> context.self().changedType == null && context.move().type >= 0
                    && !context.self().getTypes().equals(List.of(moveType(context)))),
            entry("fell", (value, context) -> value.getAsString().equals("allies") == (context.self().isBoss() == context.foe().isBoss())),
            entry("paradox", (value, context) -> context.fight().traits.getNumber(context.self(), "boosts", 0) > 0),
            entry("scares", (value, context) -> context.foe() != null && context.fight().traits.intimidates(context.foe(), context.self())),
            entry("primed", (value, context) -> context.self().traitState.primed),
            entry("species", (value, context) -> Trait.contains(value, speciesName(context.self()))),
            entry("evolves", (value, context) -> context.self().pokemon.getForm().getEvolutions().iterator().hasNext()),
            entry("is", (value, context) -> hasType(value, context.self())),
            entry("isnt", (value, context) -> !hasType(value, context.self())),
            entry("gender", (value, context) -> context.foe() != null && context.self().pokemon.getGender() != Gender.GENDERLESS
                    && context.foe().pokemon.getGender() != Gender.GENDERLESS
                    && (context.self().pokemon.getGender() == context.foe().pokemon.getGender()) == value.getAsString().equals("same")));

    static final Map<String, BiConsumer<JsonElement, Trait.Context>> EFFECTS = Map.ofEntries(
            entry("hp", (value, context) -> context.fight().traits.heal(context.self(),
                    value.getAsDouble() * context.self().pokemon.getMaxHealth())),
            entry("points", (value, context) -> context.fight().traits.heal(context.self(), value.getAsDouble())),
            entry("share", (value, context) -> context.fight().traits.heal(context.self(), value.getAsDouble() * context.damage())),
            entry("stats", (value, context) -> changeStats(value.getAsJsonObject(), context)),
            entry("gives", (value, context) -> context.fight().traits.inflictStatus(context.self(),
                    STATUS_NAMES.indexOf(value.getAsString()), FightDamage.STATUS_SECONDS, context.fromFoe() ? context.foe() : null)),
            entry("cures", (value, context) -> context.self().status = 0),
            entry("sharpens", (value, context) -> {
                context.self().critStages = value.getAsInt();
                context.self().critStagesUntil = Long.MAX_VALUE;
            }),
            entry("leaves", (value, context) -> context.fight().partners.escape(context.self())),
            entry("primes", (value, context) -> context.self().traitState.primed = true),
            entry("restores", (value, context) -> context.self().clearLoweredStages()),
            entry("turns", (value, context) -> {
                if (context.move() != null && context.move().type >= 0) context.self().changedType = moveType(context);
            }),
            entry("becomes", (value, context) -> context.fight().traits.replaceAbility(context.self(),
                    value.getAsString().equals("theirs") ? context.fight().traits.abilityId(context.foe()) : value.getAsString())),
            entry("disables", (value, context) -> context.fight().specialMoves.disable(context.move())),
            entry("boosts_best", (value, context) -> {
                context.self().traitState.boostedStat = context.self().getBestStat();
                context.self().traitState.statBoost = context.fight().traits.getNumber(context.self(), "boosts", 1);
            }),
            entry("form", (value, context) -> Forms.changeForm(context.self(), value.getAsString())));

    private TraitRules() {}

    static String speciesName(Combatant combatant) {
        return combatant.pokemon.getSpecies().getResourceIdentifier().getPath();
    }

    private static ElementalType moveType(Trait.Context context) {
        return ElementalTypes.get(ZaDamage.TYPES[context.move().type]);
    }

    private static boolean hasStatus(String status, Combatant combatant) {
        if (status.equals("any")) return combatant.status != 0;
        return combatant.status == STATUS_NAMES.indexOf(status);
    }

    private static boolean hasType(JsonElement type, Combatant combatant) {
        return combatant.getTypes().stream().anyMatch(each -> each.getName().equalsIgnoreCase(type.getAsString()));
    }

    private static void changeStats(JsonObject stats, Trait.Context context) {
        stats.asMap().forEach((name, amount) -> {
            Combatant self = context.self();
            Combatant foe = context.foe();
            int stat = switch (name) {
                case "random" -> 1 + context.fight().random.nextInt(4);
                case "best" -> self.getBestStat();
                case "weaker" -> foe != null && foe.getStat(2) < foe.getStat(4) ? 1 : 3;
                default -> STAT_NAMES.indexOf(name);
            };
            context.fight().traits.changeStage(self, stat, amount.getAsInt(), FightMoves.DEFAULT_EFFECT_SECONDS,
                    context.fromFoe() ? foe : null);
        });
    }
}
