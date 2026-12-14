package dev.raiddenplus.dialogue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.helper.HelperNpc;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Data-driven dialogue for the raids' lines. Each conversation's script is data/raid_den_plus/dialogue/&lt;scene&gt;.json (the raids
 * use sv_raid.json for the capture question and energy lines), loaded as datapack data and reloaded with /reload. start sends a node as
 * the talk box's line (Talks: the speaker, the words, the answers, and the style from data/raid_den_plus/dialogue_style or the
 * built-in normal and plain).
 *
 * <p>A node's "say" is a lang key, or several for one box each; a key starting with "." is prefixed with the script's "lang". Args can
 * be "player" (the player's name), "$name" (a value registered from code with value), "@key" (another lang key), "keybind:&lt;key&gt;"
 * or "=text" (as written). A node's "options" are the answers (id and label), which go back to the code that handles them (Talks).
 * Speakers are roles the caller fills (Roles: a HelperNpc, or a fixed entity id and name, as the raids' "nobody").
 */
public final class Dialogue {
    public interface Val {
        Object get(Ctx ctx);
    }

    /** Who says a role's lines: a HelperNpc, or a fixed entity id and name (nobody). */
    public record Speaker(HelperNpc person, int entity, Component name) {
        int id() {
            return person != null ? person.getId() : entity;
        }

        Component shown() {
            return person != null ? person.shownName() : name;
        }
    }

    public static final class Roles {
        final Map<String, Speaker> map = new HashMap<>();

        public static Roles of(HelperNpc self) {
            return new Roles().with("self", self);
        }

        public Roles with(String role, HelperNpc person) {
            if (person != null) map.put(role, new Speaker(person, 0, Component.empty()));
            return this;
        }

        public Roles with(String role, int entity, Component name) {
            map.put(role, new Speaker(null, entity, name));
            return this;
        }

        public HelperNpc person(String role) {
            Speaker s = map.get(role);
            return s == null ? null : s.person();
        }
    }

    /** What a value is given: the player, the scene, the roles and the scene's own object (data). */
    public static final class Ctx {
        public final ServerPlayer player;
        public final String scene;
        public final Roles roles;
        public final Object data;
        public final String node;

        Ctx(ServerPlayer player, String scene, Roles roles, Object data, String node) {
            this.player = player;
            this.scene = scene;
            this.roles = roles;
            this.data = data;
            this.node = node;
        }
    }

    private record Say(String key, List<String> args) {
    }

    private record Opt(String id, Say label) {
    }

    private record Node(String id, List<Say> say, String speaker, String style, List<Opt> options) {
    }

    private record Script(String id, String lang, String style, String speaker, Map<String, Node> nodes) {
        String key(String raw) {
            return raw.startsWith(".") ? lang + raw.substring(1) : raw;
        }
    }

    private record Session(String scene, String node, Roles roles, Object data) {
    }

    private static final Map<String, Val> VALUES = new ConcurrentHashMap<>();
    private static volatile Map<String, Script> scripts = Map.of();
    private static volatile Map<String, DialogueStyle> styles = Map.of();
    private static final Map<UUID, Session> SESSIONS = new ConcurrentHashMap<>();

    private Dialogue() {
    }

    /** A value a script can name ("$name" in args). */
    public static void value(String name, Val val) {
        VALUES.put(name, val);
    }

    /** Registers the scripts and styles as datapack data, and the talk box's payloads. */
    public static void register() {
        Talks.register();
        ResourceManagerHelper.get(PackType.SERVER_DATA).registerReloadListener(new SimpleSynchronousResourceReloadListener() {
            @Override
            public ResourceLocation getFabricId() {
                return RaidDenPlus.id("dialogue");
            }

            @Override
            public void onResourceManagerReload(ResourceManager manager) {
                load(manager);
            }
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> SESSIONS.remove(handler.getPlayer().getUUID()));
    }

    private static void load(ResourceManager manager) {
        Map<String, Script> loaded = new HashMap<>();
        Map<String, DialogueStyle> loadedStyles = new HashMap<>();
        for (Map.Entry<ResourceLocation, Resource> e : manager.listResources("dialogue_style", id -> id.getNamespace().equals(RaidDenPlus.NAMESPACE) && id.getPath().endsWith(".json")).entrySet()) {
            String name = name(e.getKey(), "dialogue_style");
            try (Reader in = e.getValue().openAsReader()) {
                loadedStyles.put(name, DialogueStyle.read(name, JsonParser.parseReader(in).getAsJsonObject()));
            } catch (IOException | RuntimeException ex) {
                RaidDenPlus.LOGGER.error("Couldn't read dialogue style {}", e.getKey(), ex);
            }
        }
        for (Map.Entry<ResourceLocation, Resource> e : manager.listResources("dialogue", id -> id.getNamespace().equals(RaidDenPlus.NAMESPACE) && id.getPath().endsWith(".json")).entrySet()) {
            String name = name(e.getKey(), "dialogue");
            try (Reader in = e.getValue().openAsReader()) {
                Script script = read(name, JsonParser.parseReader(in).getAsJsonObject());
                loaded.put(script.id(), script);
            } catch (IOException | RuntimeException ex) {
                RaidDenPlus.LOGGER.error("Couldn't read dialogue script {}", e.getKey(), ex);
            }
        }
        scripts = Map.copyOf(loaded);
        styles = Map.copyOf(loadedStyles);
        RaidDenPlus.LOGGER.debug("Loaded {} dialogue scripts and {} styles", loaded.size(), loadedStyles.size());
    }

    private static String name(ResourceLocation id, String folder) {
        String path = id.getPath().substring(folder.length() + 1);
        return path.substring(0, path.length() - ".json".length());
    }

    private static Script read(String file, JsonObject json) {
        String id = str(json, "scene", file);
        Map<String, Node> nodes = new HashMap<>();
        if (json.has("nodes")) {
            for (Map.Entry<String, JsonElement> e : json.getAsJsonObject("nodes").entrySet()) {
                JsonObject n = e.getValue().getAsJsonObject();
                List<Say> say = n.has("say") ? says(n.get("say"), n.has("args") ? strings(n.get("args")) : List.of()) : List.of();
                List<Opt> options = new ArrayList<>();
                if (n.has("options") && n.get("options").isJsonArray()) {
                    for (JsonElement each : n.getAsJsonArray("options")) {
                        if (!each.isJsonObject() || !each.getAsJsonObject().has("id")) continue;
                        JsonObject o = each.getAsJsonObject();
                        Say label = !o.has("label") ? null : says(o.get("label"), List.of()).getFirst();
                        options.add(new Opt(o.get("id").getAsString(), label));
                    }
                }
                nodes.put(e.getKey(), new Node(e.getKey(), say, str(n, "speaker", null), str(n, "style", null), options));
            }
        }
        return new Script(id, str(json, "lang", ""), str(json, "style", "normal"), str(json, "speaker", "self"), Map.copyOf(nodes));
    }

    private static List<Say> says(JsonElement json, List<String> args) {
        List<Say> out = new ArrayList<>();
        if (json.isJsonPrimitive()) out.add(new Say(json.getAsString(), args));
        else if (json.isJsonObject()) out.add(say(json.getAsJsonObject()));
        else for (JsonElement each : json.getAsJsonArray()) out.add(each.isJsonPrimitive() ? new Say(each.getAsString(), List.of()) : say(each.getAsJsonObject()));
        return out;
    }

    private static Say say(JsonObject json) {
        return new Say(json.get("key").getAsString(), json.has("args") ? strings(json.get("args")) : List.of());
    }

    private static List<String> strings(JsonElement json) {
        List<String> out = new ArrayList<>();
        if (json.isJsonPrimitive()) out.add(json.getAsString());
        else for (JsonElement each : json.getAsJsonArray()) out.add(each.getAsString());
        return out;
    }

    private static String str(JsonObject json, String key, String fallback) {
        return json.has(key) && json.get(key).isJsonPrimitive() ? json.get(key).getAsString() : fallback;
    }

    private static DialogueStyle style(String name) {
        DialogueStyle style = styles.get(name);
        if (style == null) style = DialogueStyle.defaults(name);
        return style != null ? style : DialogueStyle.NORMAL;
    }

    public static void start(ServerPlayer player, String scene, String node, Roles roles) {
        start(player, scene, node, roles, null);
    }

    /** Sends this node of the scene's script to the player as a talk box line. */
    public static void start(ServerPlayer player, String scene, String node, Roles roles, Object data) {
        Script script = scripts.get(scene);
        if (script == null) {
            RaidDenPlus.LOGGER.error("No dialogue script {} (node {} for {})", scene, node, player.getName().getString());
            return;
        }
        Node n = script.nodes().get(node);
        if (n == null) {
            RaidDenPlus.LOGGER.error("Dialogue {} has no node {} (for {})", scene, node, player.getName().getString());
            return;
        }
        Ctx ctx = new Ctx(player, scene, roles, data, node);
        String role = n.speaker() != null ? n.speaker() : script.speaker();
        Speaker speaker = roles.map.get(role);
        if (speaker == null) {
            RaidDenPlus.LOGGER.error("Dialogue {} node {}: nobody plays role {} (for {})", scene, node, role, player.getName().getString());
            return;
        }
        if (n.say().isEmpty()) return;
        MutableComponent line = Component.empty();
        for (int i = 0; i < n.say().size(); i++) {
            if (i > 0) line.append("|");
            line.append(component(ctx, script, n.say().get(i)));
        }
        List<Talks.Option> options = new ArrayList<>();
        for (Opt o : n.options()) options.add(new Talks.Option(o.id(), o.label() == null ? Component.empty() : component(ctx, script, o.label())));
        Talks.line(player, speaker.id(), speaker.shown(), n.say().size() == 1 ? component(ctx, script, n.say().getFirst()) : line, options,
                style(n.style() != null ? n.style() : script.style()));
        if (!options.isEmpty()) SESSIONS.put(player.getUUID(), new Session(scene, node, roles, data));
        else SESSIONS.remove(player.getUUID());
    }

    /** The node the player's open talk is on in this scene, or null. */
    public static String current(ServerPlayer player, String scene) {
        Session session = SESSIONS.get(player.getUUID());
        return session != null && session.scene().equals(scene) ? session.node() : null;
    }

    public static void forget(ServerPlayer player) {
        SESSIONS.remove(player.getUUID());
    }

    private static MutableComponent component(Ctx ctx, Script script, Say say) {
        Object[] args = new Object[say.args().size()];
        for (int i = 0; i < args.length; i++) args[i] = arg(ctx, script, say.args().get(i));
        return Component.translatable(script.key(say.key()), args);
    }

    private static Object arg(Ctx ctx, Script script, String a) {
        if (a.equals("player")) return ctx.player.getName();
        if (a.startsWith("$")) {
            Val val = VALUES.get(a.substring(1));
            if (val == null) {
                RaidDenPlus.LOGGER.error("Dialogue {}: no value {}", script.id(), a);
                return "";
            }
            return val.get(ctx);
        }
        if (a.startsWith("@")) return Component.translatable(script.key(a.substring(1)));
        if (a.startsWith("keybind:")) return Component.keybind(a.substring("keybind:".length()));
        if (a.startsWith("=")) return a.substring(1);
        RaidDenPlus.LOGGER.error("Dialogue {}: unknown argument {}", script.id(), a);
        return a;
    }
}
