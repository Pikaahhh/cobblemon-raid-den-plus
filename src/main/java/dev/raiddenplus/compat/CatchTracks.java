package dev.raiddenplus.compat;

import com.google.gson.*;

import java.io.Reader;
import java.util.HashMap;
import java.util.Map;

final class CatchTracks {
    record Track(int frames, double[][] rows) {
        double[] getRow(double frame) {
            int i = (int) Math.max(0, Math.min(frames - 1, Math.floor(frame)));
            int j = Math.min(frames - 1, i + 1);
            double progress = Math.max(0, Math.min(1, frame - i));
            double[] blended = new double[rows[i].length];
            for (int k = 0; k < blended.length; k++) blended[k] = rows[i][k] + (rows[j][k] - rows[i][k]) * progress;
            return blended;
        }
    }

    final Map<String, Track> cameras = new HashMap<>();
    final Map<String, Track> balls = new HashMap<>();

    static CatchTracks read(Reader reader) {
        CatchTracks tracks = new CatchTracks();
        JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
        double step = json.get("step").getAsInt();
        json.getAsJsonObject("cameras").asMap().forEach((name, track) ->
                tracks.cameras.put(name, readTrack(track.getAsJsonObject(), step)));
        json.getAsJsonObject("balls").asMap().forEach((name, track) -> tracks.balls.put(name, readTrack(track.getAsJsonObject(), step)));
        return tracks;
    }

    private static Track readTrack(JsonObject json, double step) {
        double[][] keyRows = new Gson().fromJson(json.get("rows"), double[][].class);
        Track keyed = new Track(keyRows.length, keyRows);
        double[][] rows = new double[json.get("frames").getAsInt()][];
        for (int frame = 0; frame < rows.length; frame++) rows[frame] = keyed.getRow(frame / step);
        return new Track(rows.length, rows);
    }
}
