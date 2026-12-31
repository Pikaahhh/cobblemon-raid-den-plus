package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.api.moves.MoveTemplate;
import com.cobblemon.mod.common.api.moves.Moves;
import com.cobblemon.mod.common.api.moves.animations.ActionEffectTimeline;
import com.cobblemon.mod.common.battles.MoveTarget;
import com.cobblemon.mod.common.battles.runner.ShowdownService;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.google.gson.*;
import dev.raiddenplus.RaidDenPlus;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

// Wind-up, range and size are what most Z-A moves with that power have.
// If you change a cooldown then change it in more_moves.py too
final class CustomMoves {
    // No real move is number 0 so the fight can tell it's one of these
    static final int MOVE_NUMBER = 0;
    // Cooldowns for status moves, going by how many effects they have
    private static final int[] COOLDOWN_BY_EFFECTS = {10, 10, 15, 30};
    private static final int[] SECONDS_BY_EFFECTS = {30, 30, 12, 20};
    private static final String STANDARD_MOVES = "/data/" + RaidDenPlus.NAMESPACE + "/za/standard_moves.json";
    private static final int TARGET_USER = 7;
    private static final int ORIGIN_TARGET = 1;
    private static final double MEGA_GAIN = 5.75;

    private static final List<String> STAT_NAMES = List.of("atk", "def", "spa", "spd", "spe");
    private static final Map<String, Integer> STATUSES = Map.of(
            "par", ZaDamage.PARALYSIS,
            "slp", ZaDamage.SLEEP,
            "frz", ZaDamage.FREEZE,
            "brn", ZaDamage.BURN,
            "psn", ZaDamage.POISON,
            "tox", ZaDamage.POISON);
    private static final Set<MoveTarget> FOE_TARGETS = EnumSet.of(MoveTarget.normal, MoveTarget.any, MoveTarget.adjacentFoe,
            MoveTarget.allAdjacent, MoveTarget.allAdjacentFoes, MoveTarget.randomNormal, MoveTarget.foeSide, MoveTarget.scripted);

    private static volatile Map<String, JsonObject> showdownData = Map.of();
    private static final Map<String, Optional<ZaMoves.Move>> MOVES = new ConcurrentHashMap<>();

    // How a move that isn't in Z-A should work. There are 30 frames a second
    private record Shape(int chargeFrames, int loopFrames, double minRange, double maxRange, double radius, double seconds, int origin,
            int moveType) {}

    private static final class Effects {
        final List<ZaMoves.StatChange> targetRanks = new ArrayList<>();
        final List<ZaMoves.StatChange> userRanks = new ArrayList<>();
        int status;
        int statusChance;
    }

    private CustomMoves() {}

    static void load() {
        Map<String, JsonObject> added = new HashMap<>();
        try (InputStream file = AddonFiles.openOurs(STANDARD_MOVES)) {
            for (String name : Moves.names()) added.put(name, new JsonObject());
            JsonObject standard = JsonParser.parseReader(new InputStreamReader(file, StandardCharsets.UTF_8)).getAsJsonObject();
            for (JsonElement name : standard.getAsJsonArray("moves")) added.remove(name.getAsString());
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Mega fight: added moves can't be told from the others, so none can be used", e);
            added.clear();
        }
        if (!added.isEmpty()) readShowdownData(added);
        showdownData = Map.copyOf(added);
        MOVES.clear();
    }

    private static void readShowdownData(Map<String, JsonObject> added) {
        try {
            for (JsonElement move : ShowdownService.Companion.getService().getRegistryData("move")) {
                added.computeIfPresent(move.getAsJsonObject().get("id").getAsString(), (id, empty) -> move.getAsJsonObject());
            }
        } catch (RuntimeException | LinkageError e) {
            RaidDenPlus.LOGGER.warn("Mega fight: Showdown couldn't be asked about the added moves, so they only do damage", e);
        }
    }

    static @Nullable ZaMoves.Move getMove(String name, Pokemon user) {
        String id = name.toLowerCase(Locale.ROOT);
        JsonObject data = showdownData.get(id);
        if (data == null) return null;
        String species = user.getSpecies().getResourceIdentifier().getPath().toLowerCase(Locale.ROOT);
        return MOVES.computeIfAbsent(id + " " + species, key -> {
            try {
                return Optional.ofNullable(createMove(id, species, data));
            } catch (RuntimeException | LinkageError e) {
                RaidDenPlus.LOGGER.warn("Mega fight: the added move {} couldn't be made out, so it can't be used", id, e);
                return Optional.empty();
            }
        }).orElse(null);
    }

    private static boolean hasAnimation(String id, String species) {
        ActionEffectTimeline animation = MoveFx.getSpeciesAnimation(id, species);
        if (animation != null) return !animation.getTimeline().isEmpty();
        return BattleMoveTable.get(id) != null || BattleMoveTable.hasOwnAnimation(id, species);
    }

    // Only Mega fights ask for these and none of the real moves have an id like this
    static @Nullable String getFallbackLook(ZaMoves.Move move, String species) {
        if (move.number != MOVE_NUMBER || move.isStatus() || hasAnimation(move.id, species)) return null;
        boolean spread = AreaMoves.isAreaMove(move);
        if (move.isPhysical()) {
            return spread ? "basic_slashes" : "basic_slash";
        }
        return spread ? "basic_circle" : "basic_beam";
    }

    private static @Nullable ZaMoves.Move createMove(String id, String species, JsonObject data) {
        MoveTemplate template = Moves.getByName(id);
        if (template == null) return null;
        ZaMoves.Move move;
        if (!isStatus(template)) move = createAttack(id, template, data);
        else if (hasAnimation(id, species)) move = createStatusMove(id, template, data);
        else move = null;
        if (move == null) return null;

        // The animation has to get to the hit first
        ActionEffectTimeline animation = MoveFx.getSpeciesAnimation(id, species);
        int animationFrames = 0;
        if (animation != null) animationFrames = Math.min(100, (int) Math.ceil(MoveFx.getMinWindUpSeconds(animation) * 30));
        return move.withChargeFrames(Math.max(move.chargeFrames, animationFrames));
    }

    private static @Nullable ZaMoves.Move createStatusMove(String id, MoveTemplate template, JsonObject data) {
        boolean onUser = !FOE_TARGETS.contains(template.getTarget());
        Effects effects = new Effects();
        readBoosts(data, 100, onUser, effects.targetRanks);
        if (!onUser) readStatus(data, 100, effects);
        List<ZaMoves.StatChange> userRanks = onUser ? effects.targetRanks : effects.userRanks;
        readBoosts(data.get("self"), 100, true, userRanks);
        readBoosts(data.get("selfBoost"), 100, true, userRanks);

        double heal = 0;
        if (onUser) heal = readFraction(data, "heal");
        int effectCount = Math.min(3, effects.targetRanks.size() + (effects.status > 0 ? 1 : 0));
        if (effectCount == 0 && effects.userRanks.isEmpty() && heal <= 0) return null;

        int cooldown;
        if (!onUser) {
            cooldown = effectCount > 1 ? 12 : 10;
        } else if (heal > 0) {
            cooldown = heal >= 0.5 ? 15 : 12;
        } else {
            cooldown = COOLDOWN_BY_EFFECTS[effectCount];
        }

        Shape shape;
        if (onUser) shape = new Shape(28, 20, 0, 99, 1, 0.4, 0, ZaMoves.MOVE_IN_PLACE);
        else shape = new Shape(15, 20, 0.5, 5, 1.5, 0.4, 0, ZaMoves.MOVE_RUN_IN);
        int effectSeconds = SECONDS_BY_EFFECTS[effectCount];
        return build(id, template, data, onUser ? TARGET_USER : 0, 0, cooldown, effectSeconds, heal, effects, shape);
    }

    private static ZaMoves.Move createAttack(String id, MoveTemplate template, JsonObject data) {
        Effects effects = new Effects();
        if (data.get("secondaries") instanceof JsonArray secondaries) {
            for (JsonElement element : secondaries) {
                JsonObject secondary = element.getAsJsonObject();
                int chance = 100;
                if (secondary.has("chance")) chance = secondary.get("chance").getAsInt();
                readBoosts(secondary, chance, false, effects.targetRanks);
                readStatus(secondary, chance, effects);
                readBoosts(secondary.get("self"), chance, true, effects.userRanks);
            }
        }

        readBoosts(data.get("self"), 100, true, effects.userRanks);
        readBoosts(data.get("selfBoost"), 100, true, effects.userRanks);

        boolean hitsEveryone = template.getTarget() == MoveTarget.allAdjacent;
        boolean spread = hitsEveryone || template.getTarget() == MoveTarget.allAdjacentFoes;
        boolean priority = template.getPriority() > 0;
        int power = getPower(template, data, priority);
        int cooldown = priority ? 3 : getCooldown(power);
        boolean twoTurns = data.get("flags") instanceof JsonObject flags && flags.has("charge");
        if (twoTurns || spread && power >= 110) cooldown = Math.max(cooldown, 12);

        boolean alwaysHappens = Stream.concat(effects.targetRanks.stream(), effects.userRanks.stream())
                .allMatch(rank -> rank.chance() == 100);
        boolean lowersUser = effects.userRanks.stream().anyMatch(rank -> rank.value() < 0);
        int effectSeconds = 15;
        if (alwaysHappens && !lowersUser) effectSeconds = 8;
        int target = AreaMoves.TARGET_ALL_FOES;
        if (!spread) target = 0;
        else if (hitsEveryone) target = AreaMoves.TARGET_ALL_AROUND;
        Shape shape = getAttackShape(power, spread, isPhysical(template));
        return build(id, template, data, target, power, cooldown, effectSeconds, 0, effects, shape);
    }

    private static Shape getAttackShape(int power, boolean spread, boolean physical) {
        if (spread) {
            // About the same as Bulldoze and Earthquake
            double radius = power < 100 ? 3.2 : 4;
            return new Shape(power < 100 ? 12 : 35, 30, 0.5, 2, radius, 0.8, AreaMoves.ORIGIN_GROUND_AT_USER,
                    ZaMoves.MOVE_RUN_IN);
        }

        if (physical) {
            double radius = 1.5;
            int chargeFrames = 15;
            if (power < 80) {
                radius = 1.2;
                chargeFrames = 10;
            }
            if (power >= 140) chargeFrames = 20;
            return new Shape(chargeFrames, 20, 0.5, 2, radius, 0.4, 0, ZaMoves.MOVE_RUN_IN);
        }

        double radius = power < 100 ? 1.5 : 2;
        int chargeFrames = power < 80 ? 15 : 20;
        if (power >= 140) chargeFrames = 35;
        else if (power >= 100) chargeFrames = 30;
        return new Shape(chargeFrames, power < 80 ? 20 : 30, 1, 99, radius, 0.6, ORIGIN_TARGET, ZaMoves.MOVE_RANGED);
    }

    private static ZaMoves.Move build(String id, MoveTemplate template, JsonObject data, int target, int power, int cooldown,
            int effectSeconds, double heal, Effects effects, Shape shape) {
        boolean status = isStatus(template);
        boolean onUser = target == TARGET_USER;
        boolean alwaysCrits = data.has("willCrit") && data.get("willCrit").getAsBoolean();
        int critRank = 6;
        if (!alwaysCrits) critRank = (int) Math.max(0, template.getCritRatio() - 1);
        int type = Math.max(0, ZaDamage.getTypeIndex(template.getElementalType()
                .getName())); // Some types aren't in Z-A and count as Normal
        int damageType = 2;
        if (status) damageType = 0;
        else if (isPhysical(template)) damageType = 1;
        int statusTurns = effects.status == ZaDamage.SLEEP ? 2 : 1;
        ZaMoves.Bullet bullet = new ZaMoves.Bullet(0, shape.seconds, 0, 0, 0, shape.radius, 0, true);
        ZaMoves.Attack attack = new ZaMoves.Attack(10, false, List.of(bullet), false, 0, 0);
        ZaMoves.MoveExtras more = new ZaMoves.MoveExtras(heal, readFraction(data, "drain"), readFraction(data, "recoil"), 0, false,
                status && !onUser, List.copyOf(effects.userRanks));
        ZaMoves.Move move = new ZaMoves.Move(id);
        move.number = MOVE_NUMBER;
        move.category = getCategory(template);
        move.target = target;
        move.type = type;
        move.damageType = damageType;
        move.power = power;
        move.critRank = critRank;
        move.hitChance = 100;
        move.statusId = effects.status;
        move.statusChance = effects.statusChance;
        move.statusTurns = statusTurns;
        move.statChanges = List.copyOf(effects.targetRanks);
        move.affectsUser = onUser;
        move.extras = more;

        move.chargeFrames = shape.chargeFrames;
        move.loopFrames = shape.loopFrames;
        move.cooldownSeconds = cooldown;
        move.megaGain = MEGA_GAIN;
        move.effectSeconds = effectSeconds;
        move.rangeMin = shape.minRange;
        move.rangeMax = shape.maxRange;
        move.approach = shape.moveType;
        move.shotsMin = 1;
        move.shotsMax = 1;
        move.origin = shape.origin;
        move.attacks = List.of(attack);
        return move;
    }

    private static String getCategory(MoveTemplate template) {
        return template.getDamageCategory().getName().toLowerCase(Locale.ROOT);
    }

    private static boolean isStatus(MoveTemplate template) {
        return getCategory(template).equals("status");
    }

    private static boolean isPhysical(MoveTemplate template) {
        return getCategory(template).equals("physical");
    }

    private static int getCooldown(int power) {
        if (power < 70) return 6;
        if (power < 80) return 7;
        if (power < 100) return 8;
        if (power < 140) return 10;
        if (power < 150) return 12;
        return power < 160 ? 20 : 30;
    }

    // Moves that hit 2 to 5 times count as 3 hits. 160 is as strong as moves get in Z-A
    private static int getPower(MoveTemplate template, JsonObject data, boolean priority) {
        double hits = 1;
        if (data.get("multihit") instanceof JsonArray range) {
            hits = Math.floor((range.get(0).getAsDouble() + range.get(range.size() - 1).getAsDouble()) / 2);
        } else if (data.has("multihit")) {
            hits = data.get("multihit").getAsDouble();
        }
        double power = template.getPower() > 0 ? template.getPower() * Math.max(1, hits) : 80;
        if (priority && power >= 40) power -= 10;
        return Math.clamp(Math.round(power), 1, 160);
    }

    // Each one is a single stage since that's all Z-A has
    private static void readBoosts(@Nullable JsonElement source, int chance, boolean onUser, List<ZaMoves.StatChange> ranks) {
        if (!(source instanceof JsonObject json) || !(json.get("boosts") instanceof JsonObject boosts)) return;
        boosts.asMap().forEach((name, stages) -> {
            int stat = STAT_NAMES.indexOf(name) + 1;
            int direction = Integer.signum(stages.getAsInt());
            if (stat > 0 && direction != 0 && (onUser || direction < 0)) ranks.add(new ZaMoves.StatChange(stat, direction, chance));
        });
    }

    private static void readStatus(JsonObject source, int chance, Effects effects) {
        Integer status = null;
        if (source.get("status") instanceof JsonPrimitive name) status = STATUSES.get(name.getAsString());
        if (status == null || effects.status > 0) return;
        effects.status = status;
        effects.statusChance = chance;
    }

    // Showdown writes these as fractions, like [1, 2] for half
    private static double readFraction(JsonObject data, String key) {
        if (!(data.get(key) instanceof JsonArray fraction) || fraction.size() != 2 || !(fraction.get(1).getAsDouble() > 0)) return 0;
        return fraction.get(0).getAsDouble() / fraction.get(1).getAsDouble();
    }
}
