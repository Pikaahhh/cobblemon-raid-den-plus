package dev.raiddenplus.megafight;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.raiddenplus.maxmove.MaxMoveFx.Body;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Moves a battle's target when a move squashes, tosses, spins or shakes it. */
final class TargetMoves {
    private static final String FILE = "/assets/raid_den_plus/mega_fx/target_moves.json";

    private enum What {
        SCALE, MOVE, TURN, SHAKE, HOME
    }

    private record Step(What what, double from, double to, double[] by, boolean mid) {
    }

    record Does(double at, boolean all, boolean stays, List<Step> steps, double ends) {
    }

    private static Map<String, Does> does;

    private TargetMoves() {
    }

    static Does of(String move) {
        if (does == null) {
            try (InputStream in = AddonFiles.openOurs(FILE)) {
                does = in == null ? new HashMap<>() : read(new InputStreamReader(in, StandardCharsets.UTF_8));
                read(AddonFiles.merge(FILE, new JsonObject(), false)).forEach(does::putIfAbsent);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return does.get(move);
    }

    static Does of(BattleMove m) {
        Does own = of(m.art());
        return own == null ? of(m.id()) : own;
    }

    static Map<String, Does> read(Reader in) {
        return read(JsonParser.parseReader(in).getAsJsonObject());
    }

    private static Map<String, Does> read(JsonObject all) {
        Map<String, Does> out = new HashMap<>();
        for (Map.Entry<String, JsonElement> e : all.entrySet()) {
            JsonObject o = e.getValue().getAsJsonObject();
            List<Step> steps = new ArrayList<>();
            double ends = 0;
            for (JsonElement s : o.getAsJsonArray("steps")) {
                JsonObject step = s.getAsJsonObject();
                double from = step.get("from").getAsDouble();
                double to = Math.max(from + 0.02, step.get("to").getAsDouble());
                for (What w : What.values()) {
                    JsonElement by = step.get(w.name().toLowerCase(Locale.ROOT));
                    if (by != null) {
                        steps.add(new Step(w, from, to,
                                by.isJsonArray() ? doubles(by.getAsJsonArray())
                                        : new double[]{by.isJsonPrimitive() && by.getAsJsonPrimitive().isNumber() ? by.getAsDouble() : 0},
                                step.has("mid")));
                    }
                }
                ends = Math.max(ends, to);
            }
            out.put(e.getKey(), new Does(o.has("at") ? o.get("at").getAsDouble() : 0, o.has("all"), o.has("stays"), steps, ends));
        }
        return out;
    }

    private static double[] doubles(JsonArray a) {
        double[] out = new double[a.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = a.get(i).getAsDouble();
        }
        return out;
    }

    static UserPath path(Does d, Body user, Body target, double hit) {
        return UserPath.moved(t -> at(d, t, target.h()), Math.max(0.05, hit + d.at), d.ends, user, target);
    }

    private static double[] at(Does d, double t, double high) {
        double[] on = {0, 0, 0, 0, 1, 1, 1};
        boolean mid = false;
        for (Step s : d.steps) {
            if (t < s.from) continue;
            double q = Math.min(1, (t - s.from) / (s.to - s.from));
            double k = q * q * (3 - 2 * q);
            switch (s.what) {
                case SCALE -> {
                    on[4] += (s.by[0] - on[4]) * k;
                    on[5] += (s.by[1] - on[5]) * k;
                    on[6] += (s.by[s.by.length > 2 ? 2 : 0] - on[6]) * k;
                    mid = s.mid;
                }
                case MOVE -> {
                    double y = s.by[1] > 0 ? 1 - (1 - q) * (1 - q) : q * q;
                    on[0] += s.by[0] * k;
                    on[1] += s.by[1] * y;
                    on[2] += s.by[2] * k;
                }
                case TURN -> on[3] += Math.toRadians(s.by[0]) * k;
                case SHAKE -> {
                    if (q < 1) {
                        on[s.by[2] > 0 ? 1 : 0] += (s.by[0] + (s.by[1] - s.by[0]) * q) * Math.sin(2 * Math.PI * s.by[3] * q);
                    }
                }
                case HOME -> {
                    for (int i = 0; i < 4; i++) {
                        on[i] *= 1 - k;
                    }
                }
            }
        }
        if (mid) on[1] += (1 - on[5]) * high / 2;
        return on;
    }
}
