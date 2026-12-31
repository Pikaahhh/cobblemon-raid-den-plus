package dev.raiddenplus.megafight;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.*;

final class StageAct extends BossAct {
    private record StagedAttack(int moveNumber, int chargeTicks, String... tags) {}

    private static final int PAUSE_TICKS = 10;

    private static final int MAX_WALK_TICKS = 70;
    private static final int MAX_TICKS = 1400;
    private static final int MAX_BACK_OFF_TICKS = 30;
    private static final int MAX_TURN_TICKS = 30;

    private static final int WHIRLPOOL = 2250;
    private static final int WHIRLPOOL_TURN_FRAME = 60;
    private static final double WALK_SPEED = 0.42;
    private static final double ACCELERATION = 0.06;
    private static final double REACH_MARGIN = 0.5;
    private static final double LONG_REACH = 12;
    private static final double ROOM_TO_TARGET = 4;
    private static final double BACK_OFF_SPEED = 0.34;
    private static final double UNLIMITED_REACH = 1e9;
    private static final float MAX_AIM_DEGREES = 10;

    private static final String RAYQUAZA_TAG = "BosoMegaRekkuuza";
    private static final String FIRST_TAG = "BosoMega_Control_1A";
    private static final String SECOND_TAG = "BosoMega_Control_1B";
    private static final String THIRD_TAG = "BosoMega_Control_1C";
    private static final String CALM_TAG = "Heat2_Not_Performed";
    private static final String[] STAGE_TAGS = {RAYQUAZA_TAG, FIRST_TAG, SECOND_TAG, THIRD_TAG, CALM_TAG, "DPSCheck_Kai_Success",
            "DPSCheck_Kai_Fail", MegaFight.INVINCIBLE_TAG};
    private static final Set<Integer> LONG_RANGE_MOVES = new HashSet<>(Set.of(2038, 2127, 2250, 2444, 2528));

    private static final Map<String, List<StagedAttack>> ATTACKS = Map.ofEntries(repeated("bounce", 3, 2340), repeated("crunch", 3, 2242),
            repeated("darkpulse", 1, 2399, CALM_TAG), repeated("doubleedge", 2, 2038), repeated("dracometeor", 1, 2434, RAYQUAZA_TAG),
            repeated("dragonpulse", 2, 2406), repeated("dragonrush", 2, 2407), repeated("dualwingbeat", 3, 2814),
            repeated("dynamicpunch", 2, 2223), repeated("earthpower", 3, 2414), repeated("electroweb", 2, 2527),
            repeated("flashcannon", 3, 2430), Map.entry("fly", List.of(new StagedAttack(2019, 45), new StagedAttack(2407, 0))),
            repeated("focusblast", 3, 2411), inThreeParts("futuresight", 2248), repeated("hurricane", 1, 2542, CALM_TAG),
            repeated("hypervoice", 3, 2304, RAYQUAZA_TAG), repeated("ironhead", 3, 2442), repeated("meteorbeam", 2, 2800, RAYQUAZA_TAG),
            repeated("moonblast", 3, 2585), repeated("outrage", 3, 2200, RAYQUAZA_TAG), repeated("phantomforce", 3, 2566),
            repeated("poisonjab", 3, 2398), repeated("poweruppunch", 4, 2612), repeated("reflect", 1, 115), repeated("rockslide", 3, 2157),
            inThreeParts("sandtomb", 2328), repeated("shadowsneak", 3, 2425), repeated("sludgewave", 2, 2482),
            repeated("solarbeam", 1, 2076, CALM_TAG), repeated("stoneedge", 1, 2444, CALM_TAG), repeated("swordsdance", 1, 2014),
            repeated("waterfall", 2, 2127), repeated("whirlpool", 1, WHIRLPOOL, CALM_TAG), repeated("wildcharge", 2, 2528, CALM_TAG));
    private static final Map<String, List<StagedAttack>> ADDON_ATTACKS = loadAddonAttacks();

    private final List<StagedAttack> attacks;
    private int nextAttack;
    private int waitTicks = FightMoves.BOSS_MIN_CHARGE_TICKS;
    private int walkTicks;
    private int backOffTicks;
    private int turnTicks;
    private @Nullable Fighter target, lastTarget;
    private @Nullable Combatant targetPokemon;

    private static Map.Entry<String, List<StagedAttack>> repeated(String move, int times, int moveNumber, String... tags) {
        return Map.entry(move, Collections.nCopies(times, new StagedAttack(moveNumber, 0, tags)));
    }

    private static Map.Entry<String, List<StagedAttack>> inThreeParts(String move, int moveNumber) {
        return Map.entry(move, List.of(new StagedAttack(moveNumber, 0, FIRST_TAG), new StagedAttack(moveNumber, 0, SECOND_TAG),
                new StagedAttack(moveNumber, 0, THIRD_TAG)));
    }

    private static Map<String, List<StagedAttack>> loadAddonAttacks() {
        Map<String, List<StagedAttack>> loaded = new HashMap<>();
        AddonFiles.merge("/data/raid_den_plus/za/boss_attacks.json", new JsonObject(), false).entrySet().forEach(entry -> {
            try {
                JsonObject attack = entry.getValue().getAsJsonObject();
                List<StagedAttack> oneRound = new ArrayList<>();
                for (JsonElement element : attack.getAsJsonArray("goes")) {
                    JsonObject goJson = element.getAsJsonObject();
                    List<JsonElement> tags = goJson.has("tags") ? goJson.getAsJsonArray("tags").asList() : List.of();
                    String[] tagNames = tags.stream().map(JsonElement::getAsString).toArray(String[]::new);
                    oneRound.add(new StagedAttack(goJson.get("move").getAsInt(), getNumber(goJson, "charge", 0), tagNames));
                }
                List<StagedAttack> allRounds = new ArrayList<>();
                for (int i = getNumber(attack, "times", 1); i > 0; i--) allRounds.addAll(oneRound);
                if (attack.has("far") && attack.get("far").getAsBoolean()) {
                    for (StagedAttack longRangeAttack : oneRound) LONG_RANGE_MOVES.add(longRangeAttack.moveNumber);
                }
                loaded.put(entry.getKey(), allRounds);
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.warn("Couldn't read \"{}\" in an addon's boss_attacks.json, so it's left out", entry.getKey(), e);
            }
        });
        return loaded;
    }

    private static int getNumber(JsonObject json, String key, int fallback) {
        return json.has(key) ? json.get(key).getAsInt() : fallback;
    }

    static boolean hasMove(String move) {
        return ATTACKS.containsKey(move) || ADDON_ATTACKS.containsKey(move);
    }

    StageAct(MegaFight fight, ZaMoves.Move move, String name) {
        super(fight, move, MoveAction.Placement.AT_TARGET);
        attacks = ATTACKS.getOrDefault(name, ADDON_ATTACKS.getOrDefault(name, List.of(new StagedAttack(move.number, 0))));
        phase = 1;
        clearTags(STAGE_TAGS);
        startBigMove();
    }

    @Override
    boolean step() {
        if (boss.action != null) {
            fight.moves.tickAction(boss);
            if (boss.action == null) waitTicks = PAUSE_TICKS;
            return false;
        }

        boolean isDone = nextAttack >= attacks.size();
        if (positionOf(target) == null) {
            target = isDone ? null : fight.turns.pickFocus();
            if (target != null && nextAttack % 2 == 1) targetPokemon = target.activePartner();
            else targetPokemon = null;
        }

        Vec3 aimPos = getAimPos();
        if (--waitTicks > 0) {
            if (!backAway(aimPos, isDone ? UNLIMITED_REACH : getReach(attacks.get(nextAttack)))) boss.stand(aimPos, 0.1, fight.tick);
            return false;
        }
        if (isDone && phaseTicks <= MAX_TICKS && backAway(positionOf(lastTarget), UNLIMITED_REACH)) return false;
        if (isDone || aimPos == null || phaseTicks > MAX_TICKS) return finish();
        StagedAttack attack = attacks.get(nextAttack);
        if (!moveIntoPlace(attack, aimPos)) return false;
        if (boss.angleTo(aimPos) > MAX_AIM_DEGREES && turnTicks++ < MAX_TURN_TICKS) {
            boss.stand(null, 0.1, fight.tick);
            boss.turnTo(aimPos, 1.6f);
            return false;
        }

        walkTicks = backOffTicks = turnTicks = 0;
        nextAttack++;
        clearTags(STAGE_TAGS);
        for (String tag : attack.tags) fight.phases.setBossTag(tag, true);
        boolean aimsAtPokemon = targetPokemon != null && targetPokemon.isAlive();
        int chargeFrames = moveFile.charge() > 0 ? moveFile.getChargeFrames() : attack.chargeTicks;
        Combatant pokemonAim = null;
        Fighter targetTrainer = target;
        if (aimsAtPokemon) {
            pokemonAim = targetPokemon;
            targetTrainer = null;
        }

        fight.turns.startStagedMove(boss, attack.moveNumber, chargeFrames, pokemonAim, targetTrainer);
        if (attack.moveNumber == WHIRLPOOL && boss.action != null && boss.action.stage != null) {
            boss.action.stage.facesAgainAt = WHIRLPOOL_TURN_FRAME;
        }
        lastTarget = target;
        target = null;
        return false;
    }

    private @Nullable Vec3 getAimPos() {
        if (targetPokemon != null && targetPokemon.isAlive()) return targetPokemon.entity.position();
        return positionOf(target);
    }

    private boolean backAway(@Nullable Vec3 targetPos, double reach) {
        if (targetPos == null || backOffTicks >= MAX_BACK_OFF_TICKS) return false;
        double room = Math.min(getFrontLength() + ROOM_TO_TARGET, reach);
        if (targetPos.subtract(bossPos()).horizontalDistance() > room - 0.7) return false;
        backOffTicks++;
        return !walkTo(findSpotAwayFrom(targetPos, room), targetPos, BACK_OFF_SPEED);
    }

    private double getReach(@Nullable ZaMoves.Move move) {
        if (move == null || move.getReach() > LONG_REACH) return UNLIMITED_REACH;
        return boss.halfWidth() + move.getReach() + REACH_MARGIN;
    }

    private double getReach(StagedAttack attack) {
        if (LONG_RANGE_MOVES.contains(attack.moveNumber)) return UNLIMITED_REACH;
        return getReach(ZaMoves.getByNumber(attack.moveNumber));
    }

    private boolean moveIntoPlace(StagedAttack attack, Vec3 targetPos) {
        ZaMoves.Move move = ZaMoves.getByNumber(attack.moveNumber);
        if (move == null) return true;
        Vec3 offset = targetPos.subtract(bossPos()).multiply(1, 0, 1);
        double reach = getReach(move);
        double room = getFrontLength() + ROOM_TO_TARGET;
        if (LONG_RANGE_MOVES.contains(attack.moveNumber)) reach = Math.max(reach, room + 1);
        room = Math.min(room, reach);
        double tooFarBy = offset.length() - reach;
        if (tooFarBy > 0 && walkTicks++ < MAX_WALK_TICKS) {
            boss.steer(offset.normalize().scale(Math.min(WALK_SPEED, tooFarBy)), ACCELERATION, targetPos, fight.tick);
            return false;
        }
        if (tooFarBy > 0 || offset.length() > room - 0.7 || backOffTicks++ >= MAX_BACK_OFF_TICKS) return true;
        return walkTo(findSpotAwayFrom(targetPos, room), targetPos, BACK_OFF_SPEED);
    }

    @Override void cleanUp() { cleanUpStage(STAGE_TAGS); }
}
