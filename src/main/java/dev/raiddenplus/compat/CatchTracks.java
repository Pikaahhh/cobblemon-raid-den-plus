package dev.raiddenplus.compat;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.Reader;
import java.util.HashMap;
import java.util.Map;

/**
 * The catch scenes' camera and ball tracks, taken from the games at 60 frames a second (max_raid/catch_cameras.json and
 * sv_raid/catch_cameras.json). Each track has a row every "step" frames, and the frames between are interpolated here.
 */
final class CatchTracks {
    record Track(int frames, double[][] rows) {
        /** The row at frame f, interpolated. */
        double[] at(double f) {
            int i = (int) Math.max(0, Math.min(frames - 1, Math.floor(f)));
            int j = Math.min(frames - 1, i + 1);
            double u = Math.max(0, Math.min(1, f - i));
            double[] out = new double[rows[i].length];
            for (int k = 0; k < out.length; k++) out[k] = rows[i][k] + (rows[j][k] - rows[i][k]) * u;
            return out;
        }
    }

    final Map<String, Track> cameras = new HashMap<>(), balls = new HashMap<>();

    static CatchTracks read(Reader in) {
        CatchTracks t = new CatchTracks();
        JsonObject json = JsonParser.parseReader(in).getAsJsonObject();
        int step = json.get("step").getAsInt();
        for (Map.Entry<String, JsonElement> e : json.getAsJsonObject("cameras").entrySet()) t.cameras.put(e.getKey(), track(e.getValue().getAsJsonObject(), step));
        for (Map.Entry<String, JsonElement> e : json.getAsJsonObject("balls").entrySet()) t.balls.put(e.getKey(), track(e.getValue().getAsJsonObject(), step));
        return t;
    }

    private static Track track(JsonObject o, int step) {
        int frames = o.get("frames").getAsInt();
        JsonArray rows = o.getAsJsonArray("rows");
        double[][] r = new double[rows.size()][];
        for (int i = 0; i < r.length; i++) {
            JsonArray a = rows.get(i).getAsJsonArray();
            r[i] = new double[a.size()];
            for (int k = 0; k < a.size(); k++) r[i][k] = a.get(k).getAsDouble();
        }
        double[][] each = new double[frames][];
        for (int f = 0; f < frames; f++) {
            double at = Math.min(r.length - 1, f / (double) step);
            int i = Math.min((int) at, Math.max(0, r.length - 2));
            int j = Math.min(r.length - 1, i + 1);
            double u = Math.max(0, Math.min(1, at - i));
            each[f] = new double[r[0].length];
            for (int k = 0; k < each[f].length; k++) each[f][k] = r[i][k] + (r[j][k] - r[i][k]) * u;
        }
        return new Track(frames, each);
    }
}
