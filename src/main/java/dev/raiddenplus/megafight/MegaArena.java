package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.pokemon.Species;
import com.google.gson.*;
import com.necro.raid.dens.common.data.dimension.RaidRegion;
import com.necro.raid.dens.common.util.RaidUtils;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class MegaArena {
    private static final String[] IDS = {"roof", "street", "lawn", "sand", "sewer", "sea", "lava", "ruins", "hollow", "core"};
    private static final String DEFAULT_ID = "street";
    public static final Map<String, String> UNIFORMS_BY_KEY = Map.of(
            "sky_dark", "SkyDark",
            "sky_warm", "SkyWarm",
            "sky_cool", "SkyCool",
            "sky_bright", "SkyBright",
            "glow_low", "GlowLow",
            "glow_mid", "GlowMid",
            "glow_high", "GlowHigh",
            "glow_line", "GlowLine",
            "haze", "Haze",
            "place", "Place");
    public static final int SPACING = 2000;
    public static final int FLOOR_Y = 2;
    private static final String DEN_PREFIX = "raid_den/mega_";

    public static final double MAX_RADIUS = 25.2;
    private static final double MIN_RADIUS = 14;
    private static final String FOLDER = "mega_arena/";
    private static final String JSON_SUFFIX = ".json";

    public static final double TRAINER_DISTANCE = 10.44;
    public static final double PARTNER_DISTANCE = 7;
    public static final double BOSS_DISTANCE = 7;
    public static final float YAW = -22.5f;
    public static final List<MegaArena> ALL = load();

    private static volatile @Nullable MegaArena currentArena;

    public final String id;
    public final String floor;
    public final float[] fog;
    public final double wetness;
    public final boolean hasOpenSky;
    public final float fogStart;
    public final float fogEnd;
    public final Map<String, float[]> colours = new HashMap<>();
    private final Set<String> bosses = new HashSet<>();
    private final Set<String> types = new HashSet<>();

    public final double radius;
    public final @Nullable Vec3 centre;
    private final JsonObject arenaJson;

    private MegaArena(String id, JsonObject json) {
        this.id = id;
        arenaJson = json;
        if (json.has("radius")) radius = Math.clamp(json.get("radius").getAsDouble(), MIN_RADIUS, MAX_RADIUS);
        else radius = MAX_RADIUS;
        JsonArray centreJson = json.getAsJsonArray("centre");
        if (centreJson == null) {
            centre = null;
        } else {
            centre = new Vec3(centreJson.get(0).getAsDouble(), centreJson.get(1).getAsDouble(), centreJson.get(2).getAsDouble());
        }

        floor = json.get("floor").getAsString();
        fog = getColour(json, "fog");
        wetness = json.has("wet") ? json.get("wet").getAsDouble() : 0;
        JsonArray range = json.getAsJsonArray("fog_range");
        if (range == null) {
            fogStart = 35;
            fogEnd = 116;
        } else {
            fogStart = range.get(0).getAsFloat();
            fogEnd = range.get(1).getAsFloat();
        }
        UNIFORMS_BY_KEY.forEach((key, uniform) -> colours.put(uniform, getColour(json, key)));
        hasOpenSky = colours.get("Place")[0] > 0.5f;
        for (JsonElement element : json.getAsJsonArray("bosses")) bosses.add(element.getAsString());
        for (JsonElement element : json.getAsJsonArray("types")) types.add(element.getAsString());
    }

    private static float[] getColour(JsonObject json, String key) {
        JsonArray array = json.getAsJsonArray(key);
        if (array == null) return new float[3];
        return new float[]{array.get(0).getAsFloat(), array.get(1).getAsFloat(), array.get(2).getAsFloat()};
    }

    private static List<MegaArena> load() {
        List<MegaArena> list = new ArrayList<>();
        for (String id : IDS) {
            try (InputStream input = MegaArena.class.getResourceAsStream("/data/raid_den_plus/mega_arena/" + id + ".json")) {
                if (input == null) throw new IOException("missing");
                list.add(new MegaArena(id, JsonParser.parseReader(new InputStreamReader(input, StandardCharsets.UTF_8)).getAsJsonObject()));
            } catch (IOException e) {
                throw new IllegalStateException("The Mega arena " + id + " can't be read", e);
            }
        }
        return List.copyOf(list);
    }

    public static @Nullable MegaArena byId(String id) {
        for (MegaArena arena : ALL) {
            if (arena.id.equals(id)) return arena;
        }
        return null;
    }

    public static MegaArena forBoss(Species species) {
        String name = species.getResourceIdentifier().getPath();
        for (MegaArena arena : ALL) {
            if (arena.bosses.contains(name)) return arena;
        }
        for (var type : species.getTypes()) {
            for (MegaArena arena : ALL) {
                if (arena.types.contains(type.getName().toLowerCase(Locale.ROOT))) return arena;
            }
        }
        return byId(DEFAULT_ID);
    }

    public ResourceLocation getDen() { return RaidDenPlus.id(DEN_PREFIX + id); }

    public static @Nullable MegaArena fromDen(@Nullable ResourceLocation den) {
        if (den != null && den.getNamespace().equals(RaidDenPlus.NAMESPACE) && den.getPath().startsWith(DEN_PREFIX)) {
            return byId(den.getPath().substring(DEN_PREFIX.length()));
        }
        return null;
    }

    public static MegaArena getForRegion(MinecraftServer server, RaidRegion region) {
        ResourceLocation den = region.structure();
        MegaArena ownArena = fromDen(den);
        if (ownArena != null) return ownArena;
        ResourceLocation file = den.withPath(FOLDER + den.getPath().substring(den.getPath().lastIndexOf('/') + 1) + JSON_SUFFIX);
        Resource found = server.getResourceManager().getResource(file).orElse(null);
        if (found != null) {
            try (Reader reader = found.openAsReader()) {
                JsonObject json = byId(DEFAULT_ID).arenaJson.deepCopy();
                JsonParser.parseReader(reader).getAsJsonObject().entrySet().forEach(entry -> json.add(entry.getKey(), entry.getValue()));
                return createSized(server, region, json);
            } catch (Exception e) {
                RaidDenPlus.LOGGER.warn("Couldn't read {}, so its arena looks like the {} one", file, DEFAULT_ID, e);
            }
        }
        return createSized(server, region, byId(DEFAULT_ID).arenaJson.deepCopy());
    }

    private static MegaArena createSized(MinecraftServer server, RaidRegion region, JsonObject json) {
        ResourceLocation den = region.structure();
        if (!json.has("radius")) {
            server.getStructureManager().get(den).ifPresent(structure ->
                    json.addProperty("radius", Math.min(structure.getSize().getX(), structure.getSize().getZ()) / 2.0 - 1));
        }
        Vec3 player = region.getPlayerPos();
        Vec3 boss = region.getBossPos();
        JsonArray centreJson = new JsonArray();
        centreJson.add((player.x + boss.x) / 2);
        centreJson.add(Math.min(player.y, boss.y));
        centreJson.add((player.z + boss.z) / 2);
        json.add("centre", centreJson);
        return new MegaArena(den.toString(), json);
    }

    String serialize() {
        if (centre == null) return id;
        return arenaJson.toString();
    }
    public Vec3 getCentre(double x, double z) {
        if (centre != null) return centre;
        return getPlotCentre(x, z);
    }

    public static @Nullable MegaArena getCurrent(@Nullable Level level) {
        MegaArena arena = currentArena;
        if (arena != null && level != null && RaidUtils.isRaidDimension(level)) return arena;
        return null;
    }

    public static boolean isInArena(@Nullable Level level) { return getCurrent(level) != null; }

    static void setCurrent(String id) {
        if (id.startsWith("{")) currentArena = new MegaArena("", JsonParser.parseString(id).getAsJsonObject());
        else currentArena = byId(id);
    }

    public static Vec3 getPlotCentre(double x, double z) {
        return new Vec3(Math.round(x / SPACING) * (double) SPACING, FLOOR_Y, Math.round(z / SPACING) * (double) SPACING);
    }

    public static Vec3 getSpot(Vec3 centre, double along, double right) {
        Vec3 forwards = Vec3.directionFromRotation(0, YAW);
        return centre.add(forwards.scale(along)).add(-forwards.z * right, 0, forwards.x * right);
    }
}
