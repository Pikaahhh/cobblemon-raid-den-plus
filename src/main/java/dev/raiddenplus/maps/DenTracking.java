package dev.raiddenplus.maps;

import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Which raid den the player tracks, like Z-A's tracked quest. Marking a den on the map (maps.DenMark, JourneyMapDens,
 * XaeroWorldMapDens) toggles it. A tracked den gets an in-world marker (maps.DenHudMarker); the map pins show either way, as Z-A keeps
 * quest pins on its map.
 *
 * <p>Nothing is tracked by default. The one key this player tracks in this world or on this server (a marked den's key from
 * maps.DenMark) is saved in config/raid_den_plus_objective_tracking.properties under "tracked|" + profile id +
 * "|world:&lt;save folder&gt;" or "|server:&lt;address&gt;". A new world therefore starts untracked. Lines without the "tracked|"
 * prefix are dropped on the next save. Client only: nothing goes to the server.
 */
public final class DenTracking {
    private static final Path FILE = FMLPaths.CONFIGDIR.get().resolve("raid_den_plus_objective_tracking.properties");
    private static final String PREFIX = "tracked|";
    private static final Properties saved = new Properties();
    private static boolean loaded;
    private static String place;

    private DenTracking() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingIn.class, event -> place = place(Minecraft.getInstance()));
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> place = null);
    }

    private static String place(Minecraft minecraft) {
        return PREFIX + placeId(minecraft);
    }

    /** This player in this world: profile id + "|world:&lt;save folder&gt;" or "|server:&lt;address&gt;". */
    private static String placeId(Minecraft minecraft) {
        String who = String.valueOf(minecraft.getUser().getProfileId());
        if (minecraft.getSingleplayerServer() != null) {
            Path folder = minecraft.getSingleplayerServer().getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().getFileName();
            return who + "|world:" + (folder == null ? "?" : folder.toString());
        }
        ServerData server = minecraft.getCurrentServer();
        return who + "|server:" + (server == null ? "?" : server.ip);
    }

    /** Whether the player tracks this key here. A null or empty key is never tracked. */
    public static boolean tracked(String den) {
        String key = place;
        return key != null && den != null && !den.isEmpty() && den.equals(load().getProperty(key));
    }

    /** The key the player tracks here (a marked den's from maps.DenMark), or null. */
    public static String now() {
        String key = place;
        return key == null ? null : load().getProperty(key);
    }

    /** Tracks or untracks this key here and saves it. Returns whether it's tracked now. */
    public static boolean toggle(String den) {
        String key = place;
        if (key == null || den == null || den.isEmpty()) return false;
        Properties all = load();
        boolean now = !tracked(den);
        if (now) all.setProperty(key, den);
        else all.remove(key);
        all.stringPropertyNames().stream().filter(name -> !name.startsWith(PREFIX)).forEach(all::remove);
        try (Writer out = Files.newBufferedWriter(FILE)) {
            all.store(out, "Raid Den Plus: the den each player tracks, per world (world:<save folder>) or server (server:<address>)");
        } catch (IOException e) {
            RaidDenPlus.LOGGER.warn("Couldn't save objective tracking to {}", FILE, e);
        }
        return now;
    }

    private static Properties load() {
        if (!loaded) {
            loaded = true;
            if (Files.exists(FILE)) {
                try (Reader in = Files.newBufferedReader(FILE)) {
                    saved.load(in);
                } catch (IOException | IllegalArgumentException e) {
                    RaidDenPlus.LOGGER.warn("Couldn't read objective tracking from {}; nothing is tracked", FILE, e);
                }
            }
        }
        return saved;
    }
}
