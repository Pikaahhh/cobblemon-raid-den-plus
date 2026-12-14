package dev.raiddenplus.dialogue;

import com.google.gson.JsonObject;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.List;

/**
 * How a line of dialogue is drawn, loaded from data/raid_den_plus/dialogue_style/&lt;name&gt;.json and picked by a script or node's
 * "style". Two are built in. normal is the raid card style talk box (TalkScreen): a name tab, typing three letters a tick with the
 * speaker's blips, the chevron, and the camera eased round to whoever speaks. plain is the same box without the tab, chevron, typing or
 * sounds, and leaves the camera alone (the raid's capture question). Settings: tab, chevron, letters (typed per tick;
 * 0 shows the line at once), sounds, camera (speaker or none). A missing file uses the built-in style of that name.
 */
public record DialogueStyle(String name, boolean tab, boolean chevron, int letters, boolean sounds, String camera) {
    public static final DialogueStyle NORMAL = new DialogueStyle("normal", true, true, 3, true, "speaker");
    public static final DialogueStyle PLAIN = new DialogueStyle("plain", false, false, 0, false, "none");
    private static final List<DialogueStyle> DEFAULTS = List.of(NORMAL, PLAIN);

    public static final StreamCodec<ByteBuf, DialogueStyle> CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, DialogueStyle::name,
            ByteBufCodecs.BOOL, DialogueStyle::tab,
            ByteBufCodecs.BOOL, DialogueStyle::chevron,
            ByteBufCodecs.VAR_INT, DialogueStyle::letters,
            ByteBufCodecs.BOOL, DialogueStyle::sounds,
            ByteBufCodecs.STRING_UTF8, DialogueStyle::camera,
            DialogueStyle::new);

    public static DialogueStyle defaults(String name) {
        for (DialogueStyle each : DEFAULTS) if (each.name.equals(name)) return each;
        return null;
    }

    /** A style file: any setting left out is the built-in style's of that name (or normal's). */
    public static DialogueStyle read(String name, JsonObject json) {
        DialogueStyle base = defaults(name);
        if (base == null) base = NORMAL;
        return new DialogueStyle(name, bool(json, "tab", base.tab), bool(json, "chevron", base.chevron),
                json.has("letters") ? json.get("letters").getAsInt() : base.letters, bool(json, "sounds", base.sounds), str(json, "camera", base.camera));
    }

    private static String str(JsonObject json, String key, String fallback) {
        return json.has(key) ? json.get(key).getAsString() : fallback;
    }

    private static boolean bool(JsonObject json, String key, boolean fallback) {
        return json.has(key) ? json.get(key).getAsBoolean() : fallback;
    }

    public boolean faces() {
        return camera.equals("speaker");
    }
}
