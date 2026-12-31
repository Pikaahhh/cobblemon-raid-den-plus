package dev.raiddenplus.megafight;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import org.jetbrains.annotations.Nullable;

import java.util.*;

final class BossBrain {
    // A tree that goes in circles would freeze the server
    private static final int MAX_STEPS_PER_TICK = 200;

    interface Body {
        boolean isBusy();
        boolean isInState(String state);
        // If the boss has this tag right now. Null means we don't know that one, then it checks the ones the tree set
        @Nullable Boolean getTag(String tag);
        double getDistance(String target);
        boolean useMove(int moveNumber, String target);
        boolean playAnimation(int animationId);
        boolean runTo(double stopDistance, double speed);
        boolean goTo(String point, double speed);
        boolean waitFor(double seconds);
        void setTag(String tag);
        double nextRandom();
        default boolean keepsToPoints() { return false; }
    }

    private record Step(@Nullable String node, @Nullable JsonArray group, String target) {}

    private final JsonArray trees;
    private final Body body;
    private final Deque<Step> pendingSteps = new ArrayDeque<>();
    private final Map<String, Long> tagExpiries = new HashMap<>();

    BossBrain(JsonArray trees, Body body) {
        this.trees = trees;
        this.body = body;
    }

    void reset() { pendingSteps.clear(); }

    void setTag(String tag, long until) {
        if (tag.endsWith("_Clear")) removeTags(tag.substring(0, tag.length() - 6), "");
        else tagExpiries.put(tag, until);
    }

    void removeTag(String tag) { tagExpiries.remove(tag); }

    void removeTags(String prefix, String exception) {
        tagExpiries.keySet().removeIf(tag -> tag.startsWith(prefix) && !tag.equals(exception));
    }

    boolean hasTag(String tag, long now) {
        Boolean known = body.getTag(tag);
        if (known != null) return known;
        return now < tagExpiries.getOrDefault(tag, Long.MIN_VALUE);
    }

    void tick(long now) {
        for (int i = 0; i < MAX_STEPS_PER_TICK && !body.isBusy(); i++) {
            if (pendingSteps.isEmpty() && (i > 0 || !startTree())) return;
            if (runStep(pendingSteps.pop(), now)) return;
        }
    }

    boolean canStart() {
        boolean started = startTree();
        pendingSteps.clear();
        return started;
    }

    private boolean startTree() {
        for (JsonElement element : trees) {
            JsonArray root = element.getAsJsonArray();
            if (!meetsNeeds(root.get(1).getAsJsonArray())) continue;
            pendingSteps.push(new Step(root.get(0).getAsString(), null, ""));
            return true;
        }
        return false;
    }

    private boolean meetsNeeds(JsonArray needs) {
        for (JsonElement element : needs) {
            String state = element.getAsString();
            boolean isNegated = state.startsWith("!");
            if (body.isInState(isNegated ? state.substring(1) : state) == isNegated) return false;
        }
        return true;
    }

    // Does one step of what the boss has planned. Returns true if it was something that takes time
    private boolean runStep(Step step, long now) {
        if (step.group != null) {
            JsonArray picked = pickRow(step.group);
            if (picked != null) push(picked.get(1), picked.get(2), step.target);
            return false;
        }

        JsonArray node = ZaBosses.getNode(step.node);
        if (node == null) return false;

        switch (node.get(0).getAsString()) {
            case "pick" -> {
                JsonArray groups = node.get(1).getAsJsonArray();
                for (int i = groups.size() - 1; i >= 0; i--) pendingSteps.push(new Step(null, groups.get(i).getAsJsonArray(), step.target));
            }
            case "if" -> {
                for (JsonElement element : node.get(1).getAsJsonArray()) {
                    JsonArray row = element.getAsJsonArray();
                    if (!isConditionMet(row.get(0).getAsJsonArray(), targetOr(row.get(1), step.target), now)) continue;
                    pushAll(row.get(2).getAsJsonArray(), row.get(3).getAsJsonArray(), step.target);
                    break;
                }
            }
            case "or" -> {
                int nodeIndex = 5;
                if (isConditionMet(node.get(1).getAsJsonArray(), targetOr(node.get(2), step.target), now)) nodeIndex = 3;
                if (nodeIndex + 1 < node.size()) push(node.get(nodeIndex), node.get(nodeIndex + 1), step.target);
            }
            case "one" -> {
                JsonArray row = pickRow(node.get(1).getAsJsonArray());
                if (row != null) pushAll(row.get(1).getAsJsonArray(), row.get(2).getAsJsonArray(), step.target);
            }
            case "drop" -> tagExpiries.remove(node.get(1).getAsString());
            case "tag" -> body.setTag(node.get(1).getAsString());
            case "waza" -> {
                return body.useMove(node.get(1).getAsInt(), step.target);
            }
            case "wait" -> {
                return body.waitFor(node.get(1).getAsDouble());
            }
            case "anim" -> {
                return body.playAnimation(node.get(1).getAsInt());
            }
            case "move" -> {
                if (step.target.startsWith("@") && body.keepsToPoints()) return body.goTo(step.target, node.get(2).getAsDouble());
                return body.runTo(node.get(1).getAsDouble(), node.get(2).getAsDouble());
            }
            case "point" -> {
                return body.goTo(step.target, node.get(1).getAsDouble());
            }
        }
        return false;
    }

    // Picks what to do next at random. Every row starts with how likely it is
    private @Nullable JsonArray pickRow(JsonArray rows) {
        double total = 0;
        for (JsonElement element : rows) total += element.getAsJsonArray().get(0).getAsDouble();
        double remaining = body.nextRandom() * total;
        for (JsonElement element : rows) {
            JsonArray row = element.getAsJsonArray();
            if ((remaining -= row.get(0).getAsDouble()) >= 0) continue;
            return row;
        }
        return null;
    }

    private void push(JsonElement node, JsonElement target, String parentTarget) {
        pendingSteps.push(new Step(node.getAsString(), null, targetOr(target, parentTarget)));
    }

    // Goes backwards because the last one in is the first one out
    private void pushAll(JsonArray nodes, JsonArray targets, String parentTarget) {
        for (int i = nodes.size() - 1; i >= 0; i--) push(nodes.get(i), targets.get(i), parentTarget);
    }

    private static String targetOr(JsonElement target, String parentTarget) {
        return target.getAsString().isEmpty() ? parentTarget : target.getAsString();
    }

    private boolean isConditionMet(JsonArray condition, String target, long now) {
        return switch (condition.get(0).getAsString()) {
            case "yes" -> true;
            case "rand" -> body.nextRandom() * 100 < condition.get(1).getAsDouble();
            case "tag" -> hasTag(condition.get(1).getAsString(), now) != (condition.get(2).getAsInt() == 1);
            case "dist" -> compare(body.getDistance(target), condition.get(1).getAsDouble(), condition.get(2).getAsInt());
            default -> false;
        };
    }

    private static boolean compare(double a, double b, int operator) {
        return switch (operator) {
            case 1 -> a != b;
            case 2 -> a > b;
            case 3 -> a >= b;
            case 4 -> a < b;
            case 5 -> a <= b;
            default -> a == b;
        };
    }
}
