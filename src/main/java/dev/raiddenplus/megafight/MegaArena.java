package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.pokemon.Species;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.necro.raid.dens.common.data.dimension.RaidRegion;
import com.necro.raid.dens.common.util.RaidUtils;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** The Rogue Mega arenas: one of Z-A's battle floors each, most under the same sky and inside the same curtain of light, the legends' in
 * places of their own, with scenery of blocks and an open sky. */
public final class MegaArena {
    private static final String[] IDS = {"roof", "street", "lawn", "sand", "sewer", "sea", "lava", "ruins", "hollow", "core"};
    private static final String REST = "street";
    public static final Map<String, String> COLOURS = Map.of("sky_dark", "SkyDark", "sky_warm", "SkyWarm", "sky_cool", "SkyCool",
            "sky_bright", "SkyBright", "glow_low", "GlowLow", "glow_mid", "GlowMid", "glow_high", "GlowHigh", "glow_line", "GlowLine",
            "haze", "Haze", "place", "Place");
    public static final int SPACING = 2000;
    public static final int FLOOR = 2;
    private static final String DEN = "raid_den/mega_";
    public static final double RADIUS = 25.2;
    private static final double LEAST = 14;
    private static final String FOLDER = "mega_arena/";
    private static final String JSON = ".json";
    public static final double TRAINER = 10.44;
    public static final double PARTNER = 7;
    public static final double BOSS = 7;
    public static final float YAW = -22.5f;
    public static final List<MegaArena> ALL = load();

    private static volatile @Nullable MegaArena here;

    public final String id, floor;
    public final float[] fog;
    public final double wet;
    public final boolean open;
    public final float fogStart, fogEnd;
    public final Map<String, float[]> colours = new HashMap<>();
    private final Set<String> bosses = new HashSet<>();
    private final Set<String> types = new HashSet<>();

    public final double radius;
    public final @Nullable Vec3 centre;
    private final JsonObject said;

    private MegaArena(String id, JsonObject o) {
        this.id = id;
        said = o;
        radius = o.has("radius") ? Math.clamp(o.get("radius").getAsDouble(), LEAST, RADIUS) : RADIUS;
        centre = o.has("centre")
                ? new Vec3(o.getAsJsonArray("centre").get(0).getAsDouble(), o.getAsJsonArray("centre").get(1).getAsDouble(),
                        o.getAsJsonArray("centre").get(2).getAsDouble())
                : null;
        floor = o.get("floor").getAsString();
        fog = colour(o, "fog");
        wet = o.has("wet") ? o.get("wet").getAsDouble() : 0;
        JsonArray range = o.getAsJsonArray("fog_range");
        fogStart = range == null ? 35 : range.get(0).getAsFloat();
        fogEnd = range == null ? 116 : range.get(1).getAsFloat();
        COLOURS.forEach((key, uniform) -> colours.put(uniform, colour(o, key)));
        open = colours.get("Place")[0] > 0.5f;
        for (JsonElement e : o.getAsJsonArray("bosses")) {
            bosses.add(e.getAsString());
        }
        for (JsonElement e : o.getAsJsonArray("types")) {
            types.add(e.getAsString());
        }
    }

    private static float[] colour(JsonObject o, String key) {
        JsonArray a = o.getAsJsonArray(key);
        if (a == null) return new float[3];
        return new float[]{a.get(0).getAsFloat(), a.get(1).getAsFloat(), a.get(2).getAsFloat()};
    }

    private static List<MegaArena> load() {
        List<MegaArena> list = new ArrayList<>();
        for (String id : IDS) {
            try (InputStream in = MegaArena.class.getResourceAsStream("/data/raid_den_plus/mega_arena/" + id + ".json")) {
                if (in == null) throw new IOException("missing");
                list.add(new MegaArena(id, JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject()));
            } catch (IOException e) {
                throw new IllegalStateException("The Mega arena " + id + " can't be read", e);
            }
        }
        return List.copyOf(list);
    }

    public static @Nullable MegaArena byId(String id) {
        for (MegaArena a : ALL) {
            if (a.id.equals(id)) return a;
        }
        return null;
    }

    public static MegaArena forBoss(Species species) {
        String name = species.getResourceIdentifier().getPath();
        for (MegaArena a : ALL) {
            if (a.bosses.contains(name)) return a;
        }
        for (var type : species.getTypes()) {
            for (MegaArena a : ALL) {
                if (a.types.contains(type.getName().toLowerCase(Locale.ROOT))) return a;
            }
        }
        return byId(REST);
    }

    public ResourceLocation den() {
        return RaidDenPlus.id(DEN + id);
    }

    public static @Nullable MegaArena ofDen(@Nullable ResourceLocation den) {
        return den != null && den.getNamespace().equals(RaidDenPlus.NAMESPACE) && den.getPath().startsWith(DEN)
                ? byId(den.getPath().substring(DEN.length()))
                : null;
    }

    public static MegaArena in(MinecraftServer server, RaidRegion region) {
        ResourceLocation den = region.structure();
        MegaArena ours = ofDen(den);
        if (ours != null) return ours;
        ResourceLocation file = den.withPath(FOLDER + den.getPath().substring(den.getPath().lastIndexOf('/') + 1) + JSON);
        Resource found = server.getResourceManager().getResource(file).orElse(null);
        if (found != null) {
            try (Reader in = found.openAsReader()) {
                JsonObject o = byId(REST).said.deepCopy();
                JsonParser.parseReader(in).getAsJsonObject().entrySet().forEach(e -> o.add(e.getKey(), e.getValue()));
                return sized(server, region, o);
            } catch (Exception e) {
                RaidDenPlus.LOGGER.warn("Couldn't read {}, so its arena looks like the {} one", file, REST, e);
            }
        }
        return sized(server, region, byId(REST).said.deepCopy());
    }

    private static MegaArena sized(MinecraftServer server, RaidRegion region, JsonObject o) {
        ResourceLocation den = region.structure();
        if (!o.has("radius")) {
            server.getStructureManager()
                    .get(den)
                    .ifPresent(s -> o.addProperty("radius", Math.min(s.getSize().getX(), s.getSize().getZ()) / 2.0 - 1));
        }
        Vec3 player = region.getPlayerPos();
        Vec3 boss = region.getBossPos();
        JsonArray middle = new JsonArray();
        middle.add((player.x + boss.x) / 2);
        middle.add(Math.min(player.y, boss.y));
        middle.add((player.z + boss.z) / 2);
        o.add("centre", middle);
        return new MegaArena(den.toString(), o);
    }

    String told() {
        return centre == null ? id : said.toString();
    }

    public Vec3 middleBy(double x, double z) {
        return centre != null ? centre : middle(x, z);
    }

    public static @Nullable MegaArena here(@Nullable Level level) {
        MegaArena arena = here;
        return arena != null && level != null && RaidUtils.isRaidDimension(level) ? arena : null;
    }

    public static boolean in(@Nullable Level level) {
        return here(level) != null;
    }

    static void here(String id) {
        here = id.startsWith("{") ? new MegaArena("", JsonParser.parseString(id).getAsJsonObject()) : byId(id);
    }

    public static Vec3 middle(double x, double z) {
        return new Vec3(Math.round(x / SPACING) * (double) SPACING, FLOOR, Math.round(z / SPACING) * (double) SPACING);
    }

    public static Vec3 spot(Vec3 middle, double along, double right) {
        Vec3 ahead = Vec3.directionFromRotation(0, YAW);
        return middle.add(ahead.scale(along)).add(-ahead.z * right, 0, ahead.x * right);
    }
}
