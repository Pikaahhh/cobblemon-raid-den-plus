package dev.raiddenplus.megafight;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

/** Runs a Rogue Mega's decision tree. */
final class BossBrain {
    private static final int STEPS = 200;

    interface Body {
        boolean busy();

        boolean state(String what);

        @Nullable
        Boolean tag(String tag);

        double distance(String to);

        boolean move(int waza, String at);

        boolean anim(int id);

        boolean run(double keep, double speed);

        boolean goTo(String point, double speed);

        boolean pause(double seconds);

        void set(String tag);

        double random();

        default boolean keepsToPoints() {
            return false;
        }
    }

    private record Step(@Nullable String node, @Nullable JsonArray group, String on) {
    }

    private final JsonArray trees;
    private final Body body;
    private final Deque<Step> todo = new ArrayDeque<>();
    private final Map<String, Long> tags = new HashMap<>();

    BossBrain(JsonArray trees, Body body) {
        this.trees = trees;
        this.body = body;
    }

    void reset() {
        todo.clear();
    }

    void set(String tag, long until) {
        if (tag.endsWith("_Clear")) {
            String group = tag.substring(0, tag.length() - 6);
            tags.keySet().removeIf(t -> t.startsWith(group));
        } else {
            tags.put(tag, until);
        }
    }

    void unset(String tag) {
        tags.remove(tag);
    }

    void unsetAll(String begins, String but) {
        tags.keySet().removeIf(t -> t.startsWith(begins) && !t.equals(but));
    }

    boolean has(String tag, long now) {
        Boolean known = body.tag(tag);
        if (known != null) return known;
        Long until = tags.get(tag);
        return until != null && now < until;
    }

    void tick(long now) {
        for (int i = 0; i < STEPS && !body.busy(); i++) {
            if (todo.isEmpty()) {
                if (i > 0 || !start()) return;
            }
            if (step(todo.pop(), now)) return;
        }
    }

    boolean fits() {
        boolean any = start();
        todo.clear();
        return any;
    }

    private boolean start() {
        for (JsonElement e : trees) {
            JsonArray root = e.getAsJsonArray();
            boolean fits = true;
            for (JsonElement s : root.get(1).getAsJsonArray()) {
                String want = s.getAsString();
                boolean not = want.startsWith("!");
                if (body.state(not ? want.substring(1) : want) == not) fits = false;
            }
            if (!fits) continue;
            todo.push(new Step(root.get(0).getAsString(), null, ""));
            return true;
        }
        return false;
    }

    private boolean step(Step s, long now) {
        if (s.group != null) {
            double total = 0;
            for (JsonElement e : s.group) {
                total += e.getAsJsonArray().get(0).getAsDouble();
            }
            double pick = body.random() * total;
            for (JsonElement e : s.group) {
                JsonArray one = e.getAsJsonArray();
                if ((pick -= one.get(0).getAsDouble()) >= 0) continue;
                todo.push(new Step(one.get(1).getAsString(), null, on(one.get(2).getAsString(), s.on)));
                return false;
            }
            return false;
        }
        JsonArray n = ZaBosses.node(s.node);
        if (n == null) return false;
        switch (n.get(0).getAsString()) {
            case "pick" -> {
                JsonArray groups = n.get(1).getAsJsonArray();
                for (int i = groups.size() - 1; i >= 0; i--) {
                    todo.push(new Step(null, groups.get(i).getAsJsonArray(), s.on));
                }
            }
            case "if" -> {
                for (JsonElement e : n.get(1).getAsJsonArray()) {
                    JsonArray row = e.getAsJsonArray();
                    if (!check(row.get(0).getAsJsonArray(), on(row.get(1).getAsString(), s.on), now)) continue;
                    JsonArray then = row.get(2).getAsJsonArray();
                    JsonArray who = row.get(3).getAsJsonArray();
                    for (int i = then.size() - 1; i >= 0; i--) {
                        todo.push(new Step(then.get(i).getAsString(), null, on(who.get(i).getAsString(), s.on)));
                    }
                    break;
                }
            }
            case "or" -> {
                int at = check(n.get(1).getAsJsonArray(), on(n.get(2).getAsString(), s.on), now) ? 3 : 5;
                if (at + 1 < n.size()) todo.push(new Step(n.get(at).getAsString(), null, on(n.get(at + 1).getAsString(), s.on)));
            }
            case "one" -> {
                JsonArray rows = n.get(1).getAsJsonArray();
                double total = 0;
                for (JsonElement e : rows) {
                    total += e.getAsJsonArray().get(0).getAsDouble();
                }
                double pick = body.random() * total;
                for (JsonElement e : rows) {
                    JsonArray row = e.getAsJsonArray();
                    if ((pick -= row.get(0).getAsDouble()) >= 0) continue;
                    JsonArray then = row.get(1).getAsJsonArray();
                    JsonArray who = row.get(2).getAsJsonArray();
                    for (int i = then.size() - 1; i >= 0; i--) {
                        todo.push(new Step(then.get(i).getAsString(), null, on(who.get(i).getAsString(), s.on)));
                    }
                    break;
                }
            }
            case "drop" -> tags.remove(n.get(1).getAsString());
            case "waza" -> {
                return body.move(n.get(1).getAsInt(), s.on);
            }
            case "tag" -> {
                body.set(n.get(1).getAsString());
            }
            case "wait" -> {
                return body.pause(n.get(1).getAsDouble());
            }
            case "anim" -> {
                return body.anim(n.get(1).getAsInt());
            }
            case "move" -> {
                if (s.on.startsWith("@") && body.keepsToPoints()) return body.goTo(s.on, n.get(2).getAsDouble());
                return body.run(n.get(1).getAsDouble(), n.get(2).getAsDouble());
            }
            case "point" -> {
                return body.goTo(s.on, n.get(1).getAsDouble());
            }
            default -> {
            }
        }
        return false;
    }

    private static String on(String own, String above) {
        return own.isEmpty() ? above : own;
    }

    private boolean check(JsonArray c, String on, long now) {
        return switch (c.get(0).getAsString()) {
            case "yes" -> true;
            case "rand" -> body.random() * 100 < c.get(1).getAsDouble();
            case "tag" -> has(c.get(1).getAsString(), now) != (c.get(2).getAsInt() == 1);
            case "dist" -> compare(body.distance(on), c.get(1).getAsDouble(), c.get(2).getAsInt());
            default -> false;
        };
    }

    private static boolean compare(double a, double b, int op) {
        return switch (op) {
            case 1 -> a != b;
            case 2 -> a > b;
            case 3 -> a >= b;
            case 4 -> a < b;
            case 5 -> a <= b;
            default -> a == b;
        };
    }
}
