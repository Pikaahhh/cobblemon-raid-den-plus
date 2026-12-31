package dev.raiddenplus.megafight;

import com.google.gson.*;
import dev.raiddenplus.maxmove.MaxMoveFx.Body;
import org.jetbrains.annotations.Nullable;

import java.util.*;

import static dev.raiddenplus.maxmove.MaxMoveFx.smooth;

final class TargetMoves {
    private static final List<String> KINDS = List.of("scale", "move", "turn", "shake", "home");

    private record Step(String kind, double from, double to, double[] amounts, boolean isAroundMiddle) {}

    record Reaction(double startsAfter, boolean affectsEveryone, boolean holdsEnd, List<Step> steps, double duration) {}

    private static Map<String, Reaction> reactions;

    private TargetMoves() {}

    static @Nullable Reaction getReaction(String move) {
        if (reactions == null) {
            reactions = BattleMoveFiles.readWithAddons("/assets/raid_den_plus/mega_fx/target_moves.json", TargetMoves::parseReaction);
        }
        return reactions.get(move);
    }

    static @Nullable Reaction getReaction(BattleMove move) {
        Reaction artReaction = getReaction(move.effectName);
        if (artReaction == null) return getReaction(move.id);
        return artReaction;
    }

    private static Reaction parseReaction(JsonObject json) {
        List<Step> steps = new ArrayList<>();
        double duration = 0;
        for (JsonElement element : json.getAsJsonArray("steps")) {
            JsonObject step = element.getAsJsonObject();
            double from = step.get("from").getAsDouble(), to = Math.max(from + 0.02, step.get("to").getAsDouble());
            for (String kind : KINDS) {
                if (!step.has(kind)) continue;
                double[] amounts = parseAmounts(step.get(kind));
                int amountsNeeded = 1;
                if (kind.equals("shake")) amountsNeeded = 4;
                else if (kind.equals("move")) amountsNeeded = 3;
                if (amounts.length < amountsNeeded) {
                    throw new JsonParseException(kind + " needs more numbers");
                }
                steps.add(new Step(kind, from, to, amounts, step.has("mid")));
            }
            duration = Math.max(duration, to);
        }
        return new Reaction(json.has("at") ? json.get("at").getAsDouble() : 0, json.has("all"), json.has("stays"), steps, duration);
    }

    private static double[] parseAmounts(JsonElement element) {
        if (element instanceof JsonArray array) return array.asList().stream().mapToDouble(JsonElement::getAsDouble).toArray();
        return new double[]{element.isJsonPrimitive() && element.getAsJsonPrimitive().isNumber() ? element.getAsDouble() : 0};
    }

    static UserPath createPath(Reaction reaction, Body user, Body target, double hitTime) {
        return UserPath.createMoved(time -> getMotion(reaction, time, target.height()), Math.max(0.05, hitTime + reaction.startsAfter),
                reaction.duration, user, target);
    }

    private static UserPath.Motion getMotion(Reaction reaction, double time, double targetHeight) {
        // Where the hit has moved the target to. x, y, z, turn, then three scales like in Motion
        double[] motion = {0, 0, 0, 0, 1, 1, 1};
        boolean isAroundMiddle = false;
        for (Step step : reaction.steps) {
            if (time < step.from) continue;
            double[] amounts = step.amounts;
            double progress = Math.min(1, (time - step.from) / (step.to - step.from));
            double easedProgress = smooth(progress);
            switch (step.kind) {
                case "scale" -> {
                    for (int i = 0; i < 3; i++) motion[4 + i] += (amounts[i < amounts.length ? i : 0] - motion[4 + i]) * easedProgress;
                    isAroundMiddle = step.isAroundMiddle;
                }
                case "move" -> {
                    motion[0] += amounts[0] * easedProgress;
                    motion[1] += amounts[1] * (amounts[1] > 0 ? 1 - (1 - progress) * (1 - progress) : progress * progress);
                    motion[2] += amounts[2] * easedProgress;
                }
                case "turn" -> motion[3] += Math.toRadians(amounts[0]) * easedProgress;
                case "shake" -> {
                    if (progress < 1) {
                        motion[amounts[2] > 0 ? 1 : 0] += (amounts[0] + (amounts[1] - amounts[0]) * progress)
                                * Math.sin(2 * Math.PI * amounts[3] * progress);
                    }
                }
                default -> {
                    for (int i = 0; i < 4; i++) motion[i] *= 1 - easedProgress;
                }
            }
        }
        if (isAroundMiddle) motion[1] += (1 - motion[5]) * targetHeight / 2;
        return new UserPath.Motion(motion[0], motion[1], motion[2], motion[3], motion[4], motion[5], motion[6], false);
    }
}
