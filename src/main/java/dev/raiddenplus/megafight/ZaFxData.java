package dev.raiddenplus.megafight;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.raiddenplus.RaidDenPlus;
import org.jetbrains.annotations.Nullable;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** The Mega fight's effect data. */
final class ZaFxData {
    record Emitter(String name, String tex, int divU, int divV, boolean add, int[] frames, int frameRate, int frameMode,
            boolean randomFrame, float[] uv, int billboard, @Nullable String prim, int life, int lifeRand, float[] em, float[] sh,
            float[] tr, float[] trr, float[] er, float[] v, float air, float[] grav, float[][] col, float glow, float[][] alp, float[] sc,
            float[] scr, float[][] sca, float[] rot) {
    }

    record Set(String name, List<Emitter> emitters, float footprint) {
    }

    record Phase(String set, int at, int stop, String who, String node, float[] off, float scale, float[] rot, boolean ground,
            String part) {
    }

    record MoveFx(int num, int type, Map<String, Set> sets, List<Phase> phases, int shoot, int charge) {
        @Nullable
        Set set(String name) {
            Set s = sets.get(name);
            return s != null ? s : common(name);
        }

        boolean has(String part) {
            for (Phase p : phases) {
                if (p.part.equals(part)) return true;
            }
            return false;
        }
    }

    record Prim(float[] pos, float[] uv, float @Nullable [] alpha, int[] tris) {
    }

    private static final String ROOT = "/assets/" + RaidDenPlus.NAMESPACE + "/za_fx/";
    private static final Map<Integer, MoveFx> MOVES = new ConcurrentHashMap<>();
    private static final MoveFx NONE = new MoveFx(-1, 0, Map.of(), List.of(), 20, 10);
    private static volatile Map<String, Set> common;
    private static volatile Map<String, Prim> prims;

    private ZaFxData() {
    }

    static @Nullable MoveFx move(int num) {
        MoveFx m = MOVES.computeIfAbsent(num, ZaFxData::loadMove);
        if (m == NONE && num >= 2000) m = MOVES.computeIfAbsent(num - 2000, ZaFxData::loadMove);
        return m == NONE ? null : m;
    }

    static @Nullable Set common(String name) {
        if (common == null) loadCommon();
        return common.get(name);
    }

    private static final String FLYING_LINES = "cpm_line03";
    private static final String SMOKE = "L_smoke";
    private static final String SHOCK = "shock_main01";
    private static final Map<String, Set> DASHES = new ConcurrentHashMap<>();

    static @Nullable Set dash(int type) {
        Set all = common(type == 10 || type == 12 || type == 15 ? "cmn_attack_move_main_tp" + type : "cmn_attack_move_main");
        return all == null ? null
                : DASHES.computeIfAbsent(all.name(),
                        n -> new Set(n,
                                all.emitters()
                                        .stream()
                                        .filter(e -> !FLYING_LINES.equals(e.prim()) && !SMOKE.equals(e.name()) && !e.name().endsWith(SHOCK))
                                        .toList(),
                                all.footprint()));
    }

    static @Nullable Prim prim(String name) {
        if (prims == null) loadPrims();
        return prims.get(name);
    }

    private static MoveFx loadMove(int num) {
        JsonObject o = read("moves/" + num + ".json");
        if (o == null) return NONE;
        try {
            Map<String, Set> sets = new HashMap<>();
            for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("sets").entrySet()) {
                sets.put(e.getKey(), set(e.getKey(), e.getValue().getAsJsonObject()));
            }
            List<Phase> phases = new ArrayList<>();
            for (JsonElement el : o.getAsJsonArray("phases")) {
                JsonObject p = el.getAsJsonObject();
                phases.add(
                        new Phase(p.get("set").getAsString(), p.get("at").getAsInt(), p.get("stop").getAsInt(), p.get("who").getAsString(),
                                p.get("node").getAsString(), floats(p.getAsJsonArray("off")), p.get("scale").getAsFloat(),
                                floats(p.getAsJsonArray("rot")), p.get("ground").getAsInt() != 0, p.get("phase").getAsString()));
            }
            return new MoveFx(num, o.get("type").getAsInt(), sets, List.copyOf(phases), o.get("shoot").getAsInt(),
                    o.get("charge").getAsInt());
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Mega fight: Z-A effects for move {} couldn't be read", num, e);
            return NONE;
        }
    }

    private static synchronized void loadCommon() {
        if (common != null) return;
        Map<String, Set> out = new HashMap<>();
        JsonObject o = read("cmn.json");
        if (o != null) {
            try {
                for (Map.Entry<String, JsonElement> e : o.entrySet()) {
                    out.put(e.getKey(), set(e.getKey(), e.getValue().getAsJsonObject()));
                }
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.warn("Mega fight: Z-A's common effects couldn't be read", e);
            }
        }
        common = out;
    }

    private static synchronized void loadPrims() {
        if (prims != null) return;
        Map<String, Prim> out = new HashMap<>();
        JsonObject o = read("prims.json");
        if (o != null) {
            try {
                for (Map.Entry<String, JsonElement> e : o.entrySet()) {
                    JsonObject m = e.getValue().getAsJsonObject();
                    JsonArray tris = m.getAsJsonArray("i");
                    int[] t = new int[tris.size()];
                    for (int i = 0; i < t.length; i++) {
                        t[i] = tris.get(i).getAsInt();
                    }
                    out.put(e.getKey(), new Prim(floats(m.getAsJsonArray("p")), floats(m.getAsJsonArray("uv")),
                            m.get("a").isJsonNull() ? null : floats(m.getAsJsonArray("a")), t));
                }
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.warn("Mega fight: Z-A's effect meshes couldn't be read", e);
            }
        }
        prims = out;
    }

    private static Set set(String name, JsonObject o) {
        List<Emitter> list = new ArrayList<>();
        for (JsonElement el : o.getAsJsonArray("e")) {
            list.add(emitter(el.getAsJsonObject()));
        }
        return new Set(name, List.copyOf(list), o.get("fp").getAsFloat());
    }

    private static Emitter emitter(JsonObject o) {
        JsonArray div = o.getAsJsonArray("div");
        int[] frames = new int[0];
        int rate = 1;
        int mode = 3;
        boolean random = false;
        if (o.has("fr") && !o.get("fr").isJsonNull()) {
            JsonObject fr = o.getAsJsonObject("fr");
            if (fr.has("t")) {
                JsonArray t = fr.getAsJsonArray("t");
                frames = new int[t.size()];
                for (int i = 0; i < frames.length; i++) {
                    frames[i] = t.get(i).getAsInt();
                }
                rate = fr.get("f").getAsInt();
                if (fr.has("m")) mode = fr.get("m").getAsInt();
            } else {
                random = true;
            }
        }
        return new Emitter(o.get("n").getAsString(), o.get("tex").getAsString(), div.get(0).getAsInt(), div.get(1).getAsInt(),
                o.get("add").getAsInt() != 0, frames, Math.max(1, rate), mode, random, floats(o.getAsJsonArray("uv")),
                o.get("bb").getAsInt(), o.get("prim").isJsonNull() ? null : o.get("prim").getAsString(), o.get("life").getAsInt(),
                o.get("lr").getAsInt(), floats(o.getAsJsonArray("em")), floats(o.getAsJsonArray("sh")), floats(o.getAsJsonArray("tr")),
                floats(o.getAsJsonArray("trr")), floats(o.getAsJsonArray("er")), floats(o.getAsJsonArray("v")), o.get("air").getAsFloat(),
                floats(o.getAsJsonArray("grav")), keys(o.getAsJsonArray("col")), o.get("glow").getAsFloat(), keys(o.getAsJsonArray("alp")),
                floats(o.getAsJsonArray("sc")), floats(o.getAsJsonArray("scr")), keys(o.getAsJsonArray("sca")),
                floats(o.getAsJsonArray("rot")));
    }

    private static float[] floats(JsonArray a) {
        float[] out = new float[a.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = a.get(i).getAsFloat();
        }
        return out;
    }

    private static float[][] keys(JsonArray a) {
        float[][] out = new float[a.size()][];
        for (int i = 0; i < out.length; i++) {
            out[i] = floats(a.get(i).getAsJsonArray());
        }
        return out;
    }

    private static @Nullable JsonObject read(String file) {
        try (InputStream in = ZaFxData.class.getResourceAsStream(ROOT + file)) {
            if (in == null) return null;
            try (Reader r = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                return JsonParser.parseReader(r).getAsJsonObject();
            }
        } catch (Exception e) {
            RaidDenPlus.LOGGER.warn("Mega fight: couldn't read {}", file, e);
            return null;
        }
    }
}
