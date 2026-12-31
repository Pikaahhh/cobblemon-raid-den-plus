package dev.raiddenplus.megafight;

import com.google.gson.*;
import dev.raiddenplus.maxmove.MaxMoveFx.Body;

import java.io.Reader;
import java.util.*;
import java.util.function.BiConsumer;

// All the times are in seconds from the start
final class BattleMove {
    enum EffectPath {
        CONTACT, THROWN, WAVE, LINE, FALLS, RISES, AROUND, SELF, ON, ALLY, BETWEEN, FIELD
    }

    enum UserMovement {
        NONE, FLY, LEAP, DIG, SINK, VANISH, RUSH, DASH, HOP, SPIN, BOUND, STEP, ROLL, CHARGE, HOVER, LUNGE, BOLT, PRESS, HOLE, SHROUD,
        DIVES, BORE, CLEAVE;

        boolean leavesField() { return this == FLY || this == DIG || this == SINK || this == SHROUD; }

        boolean feetStay() {
            return switch (this) {
                case NONE, RUSH, DASH, HOP, SPIN, ROLL, CHARGE, BORE -> false;
                default -> true;
            };
        }

        boolean needsBodyAnimation() {
            return switch (this) {
                case STEP, LUNGE, ROLL, CHARGE, PRESS, DIVES, BORE, CLEAVE -> true;
                default -> false;
            };
        }
    }

    final String id;
    final String effectName;
    final int moveNumber;
    final int type;
    final EffectPath effectPath;
    final double radius;
    final double speed;
    final double dropHeight;
    final double arcHeight;
    final double effectSeconds;
    final double hitTime;
    final double releaseTime;
    final double secondHitTime;
    final double outwardDelay;
    final int hitCount;
    final double hitInterval;
    final double spreadRadius;
    final String origin;
    final String direction;
    final String fieldSide;
    final String follows;
    final boolean growsWithSize;
    final boolean fallsStraightDown;

    final UserMovement userMovement;
    final double riseHeight;
    final double hangTime;
    final double spinTurns;
    final double leanScale;
    final int flipCount;
    final String feet;
    final boolean staysAway;
    final boolean carriesTarget;
    final boolean hitsFromBehind;
    final double gatherTime;
    final double strikeTime;
    final double liftHeight;
    final boolean twirlsTarget;

    // Only some looks of this move have an effect, the plain move doesn't
    final boolean onlyLooks;
    final Map<String, BattleMove> looks;

    static final double DEFAULT_HIT_TIME = 1.2;
    static final double MAX_HIT_TIME = 3;
    static final double MIN_CHARGE_TIME = 0.35;
    static final double BEAM_TIME = 0.3;
    static final double MAX_FLIGHT_TIME = 0.6;
    static final double RISE_TIME = 0.1;
    static final double CONTACT_TIME = 0.05;
    private static final double SELF_RELEASE_TIME = 0.5;
    private static final double MIN_SCALE = 0.75;
    private static final double MAX_SCALE = 2.5;
    private static final double NORMAL_WIDTH = 1.2;
    private static final double MAX_SIZE = 5;
    private static final double CLEARANCE = 0.4;
    private static final double COVERED_WIDTH = 4;
    private static final Set<String> JSON_KEYS = Set.of("num", "name", "type", "goes", "r", "v", "high", "bow", "plumb", "life", "hit",
            "release", "n", "every", "spread", "from", "way", "side", "follow", "grow", "user", "up", "hangs", "spin", "flip", "lean",
            "feet", "waits", "carry", "behind", "gather", "down", "second", "lift", "twirls", "later", "only", "art", "looks");

    static Map<String, BattleMove> readAll(Reader reader, BiConsumer<String, String> onError) {
        Map<String, BattleMove> moves = new LinkedHashMap<>();
        JsonParser.parseReader(reader).getAsJsonObject().asMap().forEach((id, element) -> {
            try {
                moves.put(id, new BattleMove(id, element.getAsJsonObject()));
            } catch (RuntimeException e) {
                onError.accept(id, e.getMessage());
            }
        });
        return moves;
    }

    private BattleMove(String id, JsonObject json) {
        for (String key : json.keySet()) if (!JSON_KEYS.contains(key)) throw new IllegalArgumentException("no such field: " + key);
        this.id = id;
        moveNumber = (int) getNumber(json, "num", 0);
        type = List.of(ZaDamage.TYPES).indexOf(getText(json, "type", ""));
        if (type < 0) throw new IllegalArgumentException("no such type: " + getText(json, "type", ""));

        effectName = getText(json, "art", id);
        effectPath = EffectPath.valueOf(getText(json, "goes", "").toUpperCase(Locale.ROOT));
        radius = getNumber(json, "r", 0);
        double defaultSpeed = switch (effectPath) {
            case WAVE -> 5;
            case FALLS -> 15;
            case BETWEEN -> 9;
            default -> 13;
        };
        speed = Math.max(0.5, getNumber(json, "v", defaultSpeed));
        dropHeight = getNumber(json, "high", 6);
        arcHeight = Math.max(0, getNumber(json, "bow", 0));
        effectSeconds = getNumber(json, "life", effectPath == EffectPath.FIELD ? 2 : 0.4);
        fallsStraightDown = getBoolean(json, "plumb", false);
        growsWithSize = getBoolean(json, "grow", true);
        spreadRadius = getNumber(json, "spread", 0);
        origin = getChoice(json, "from", "", "eyes", "mouth", "jaws", "bird", "maw", "bowl", "moon", "chest", "core", "palm", "finger",
                "hand", "prism", "barrel", "crown", "palms", "bow", "beak", "shell", "cannons", "over", "above", "aloft");
        direction = getChoice(json, "way", "there", "back", "both");
        fieldSide = getChoice(json, "side", "all", "own", "foe");
        follows = getChoice(json, "follow", "", "user", "target");

        hitTime = Math.clamp(getNumber(json, "hit", DEFAULT_HIT_TIME), DEFAULT_HIT_TIME, MAX_HIT_TIME);
        releaseTime = getNumber(json, "release", -1);
        hitCount = Math.max(1, (int) getNumber(json, "n", 1));
        hitInterval = getNumber(json, "every", 0.14);
        gatherTime = getNumber(json, "gather", 0);
        strikeTime = Math.clamp(getNumber(json, "down", BattleParts.DEFAULT_STRIKE_TIME), BattleParts.DEFAULT_STRIKE_TIME, MAX_HIT_TIME);
        secondHitTime = Math.clamp(getNumber(json, "second", DEFAULT_HIT_TIME), DEFAULT_HIT_TIME, MAX_HIT_TIME);
        outwardDelay = direction.equals("both") ? Math.clamp(getNumber(json, "later", 0), 0, 1.5) : 0;

        userMovement = UserMovement.valueOf(getText(json, "user", "none").toUpperCase(Locale.ROOT));
        riseHeight = getNumber(json, "up", 0);
        hangTime = Math.clamp(getNumber(json, "hangs", 0), 0, 3);
        // How many times it spins during the move. Rounded to half turns or it'd stop side on
        spinTurns = Math.round(2 * getNumber(json, "spin", userMovement == UserMovement.SPIN ? 3 : 0)) / 2.0;
        flipCount = (int) getNumber(json, "flip", 0);
        leanScale = getNumber(json, "lean", userMovement == UserMovement.LEAP ? 0 : 1);
        feet = getChoice(json, "feet", userMovement.feetStay() ? "stay" : "go", "stay", "go");
        staysAway = getBoolean(json, "waits", true);
        carriesTarget = getBoolean(json, "carry", false);
        hitsFromBehind = userMovement == UserMovement.VANISH && getBoolean(json, "behind", false);
        liftHeight = Math.clamp(getNumber(json, "lift", 0), 0, 3);
        twirlsTarget = getBoolean(json, "twirls", false);

        onlyLooks = getBoolean(json, "only", false);
        looks = readLooks(id, json);
    }

    private static boolean getBoolean(JsonObject json, String key, boolean fallback) {
        return json.has(key) ? json.get(key).getAsBoolean() : fallback;
    }

    private static double getNumber(JsonObject json, String key, double fallback) {
        return json.has(key) ? json.get(key).getAsDouble() : fallback;
    }

    private static String getText(JsonObject json, String key, String fallback) {
        return json.has(key) ? json.get(key).getAsString() : fallback;
    }

    private static String getChoice(JsonObject json, String key, String... choices) {
        String choice = getText(json, key, choices[0]);
        if (!List.of(choices).contains(choice)) throw new IllegalArgumentException("no such " + key + ": " + choice);
        return choice;
    }

    // Looks are other versions of the same move, with a few things changed or a different effect
    private static Map<String, BattleMove> readLooks(String id, JsonObject json) {
        Map<String, BattleMove> looks = new LinkedHashMap<>();
        if (!json.has("looks")) return looks;

        json.getAsJsonObject("looks").asMap().forEach((word, look) -> {
            if (!word.matches("[a-z0-9]+")) throw new IllegalArgumentException("no such look: " + word);
            JsonObject lookJson = json.deepCopy();
            lookJson.remove("looks");
            lookJson.remove("only");
            lookJson.addProperty("art", id + "_" + word);
            if (List.of(ZaDamage.TYPES).contains(word)) lookJson.addProperty("type", word);
            Map<String, JsonElement> changes;
            if (look.isJsonPrimitive()) changes = Map.of("art", look);
            else changes = look.getAsJsonObject().asMap();
            changes.forEach((key, element) -> {
                if (key.equals("num") || key.equals("looks")) throw new IllegalArgumentException("a look has no " + key + " of its own");
                lookJson.add(key, element);
            });
            looks.put(word, new BattleMove(id, lookJson));
        });
        return looks;
    }

    double getHitTime(double gap) { return getHitTime(gap, hitTime, releaseTime); }

    private double getHitTime(double gap, double hitTime, double releaseTime) {
        if (!isProjectile() || effectPath == EffectPath.FALLS || effectPath == EffectPath.BETWEEN && direction.equals("back")) {
            return hitTime;
        }
        return Math.max(hitTime, Math.min(MAX_HIT_TIME, Math.max(MIN_CHARGE_TIME, releaseTime) + gap / speed + outwardDelay));
    }

    double getTravelTime(double gap) {
        if (releaseTime >= 0) return 0;
        return switch (effectPath) {
            case THROWN, WAVE -> gap / speed;
            case BETWEEN -> direction.equals("back") ? 0 : gap / speed + outwardDelay;
            case LINE -> BEAM_TIME;
            default -> 0;
        };
    }

    double getSecondHitTime(double gap) {
        return switch (userMovement) {
            case NONE, RUSH, DASH, HOP, SPIN, SHROUD -> getHitTime(gap, secondHitTime, -1);
            default -> getHitTime(gap);
        };
    }

    double getReleaseTime(double hitTime, double gap, boolean hasNoTarget, double fileReleaseTime) {
        if (fileReleaseTime >= 0 && !isProjectile()) return fileReleaseTime;
        double releaseTime = switch (effectPath) {
            case CONTACT, ON, AROUND -> hitTime - CONTACT_TIME;
            case ALLY -> hasNoTarget ? SELF_RELEASE_TIME : hitTime - CONTACT_TIME;
            case THROWN, WAVE -> hitTime - gap / speed;
            case FALLS -> hitTime - dropHeight / speed;
            case BETWEEN -> direction.equals("back") ? hitTime - CONTACT_TIME : hitTime - gap / speed - outwardDelay;
            case LINE -> hitTime - BEAM_TIME;
            case RISES -> hitTime - RISE_TIME;
            case SELF, FIELD -> SELF_RELEASE_TIME;
        };
        return Math.max(fileReleaseTime >= 0 ? fileReleaseTime : MIN_CHARGE_TIME, releaseTime);
    }

    boolean isProjectile() {
        return effectPath == EffectPath.THROWN || effectPath == EffectPath.WAVE || effectPath == EffectPath.FALLS
                || effectPath == EffectPath.BETWEEN;
    }

    boolean isAimed() {
        return effectPath != EffectPath.SELF && effectPath != EffectPath.FIELD && effectPath != EffectPath.AROUND
                && effectPath != EffectPath.ALLY;
    }

    double getRadius(double effectRadius, Body user, Body target) {
        double scale;
        if (this.userMovement == UserMovement.HOVER) {
            scale = getScaleOverTarget(user, target);
        } else if (!growsWithSize) {
            scale = 1;
        } else {
            double targetWidth = target.width();
            if (id.equals("clamp")) targetWidth = Math.max(targetWidth, target.height() / 1.85);
            scale = switch (effectPath) {
                case FALLS, RISES, ON, ALLY -> getSizeScale(targetWidth);
                case CONTACT -> Math.sqrt(getSizeScale(user.width()) * getSizeScale(target.width()));
                default -> getSizeScale(user.width());
            };
        }
        return (radius > 0 ? radius : effectRadius) * scale;
    }

    double getScaleOverTarget(Body user, Body target) {
        return Math.clamp(Math.max((target.height() + CLEARANCE + user.height() / 2) / Math.max(1, riseHeight),
                target.width() / COVERED_WIDTH), 1, MAX_SIZE);
    }

    static double getSizeScale(double width) {
        return Math.clamp(width / NORMAL_WIDTH, MIN_SCALE, MAX_SCALE);
    }

    static double getRadiusAround(double radius, Body user, Body target) {
        double distance = Math.hypot(target.x() - user.x(), target.z() - user.z()) + target.width() / 2;
        return Math.max(radius, Math.min(Math.max(radius, MAX_SIZE), distance));
    }
}
