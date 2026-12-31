package dev.raiddenplus.maps;

import dev.raiddenplus.LeftWorld;
import dev.raiddenplus.RaidDenPlus;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.world.level.storage.LevelResource;
import org.jetbrains.annotations.Nullable;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

public final class DenTracking {
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("raid_den_plus_objective_tracking.properties");
    private static final String PREFIX = "tracked|";
    private static @Nullable Properties trackedDens;
    private static @Nullable String worldKey;

    public static void register() {
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> worldKey = createWorldKey(client));
        LeftWorld.onLeave(() -> worldKey = null);
    }

    private static String createWorldKey(Minecraft minecraft) {
        String playerKey = PREFIX + minecraft.getUser().getProfileId();
        if (minecraft.getSingleplayerServer() != null) {
            Path folder = minecraft.getSingleplayerServer().getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().getFileName();
            return playerKey + "|world:" + (folder == null ? "?" : folder);
        }
        ServerData server = minecraft.getCurrentServer();
        return playerKey + "|server:" + (server == null ? "?" : server.ip);
    }

    public static boolean isTracked(@Nullable String denKey) {
        return denKey != null && !denKey.isEmpty() && denKey.equals(getTrackedDen());
    }

    public static @Nullable String getTrackedDen() {
        if (worldKey == null) return null;
        return load().getProperty(worldKey);
    }

    public static boolean toggle(@Nullable String denKey) {
        if (worldKey == null || denKey == null || denKey.isEmpty()) return false;
        Properties properties = load();
        boolean isTracked = !denKey.equals(properties.getProperty(worldKey));
        if (isTracked) properties.setProperty(worldKey, denKey);
        else properties.remove(worldKey);
        properties.keySet().removeIf(name -> !name.toString().startsWith(PREFIX));
        try (Writer writer = Files.newBufferedWriter(FILE)) {
            properties.store(writer,
                    "Raid Den Plus: the den each player tracks, per world (world:<save folder>) or server (server:<address>)");
        } catch (IOException e) {
            RaidDenPlus.LOGGER.warn("Couldn't save objective tracking to {}", FILE, e);
        }
        return isTracked;
    }

    private static Properties load() {
        if (trackedDens != null) return trackedDens;
        trackedDens = new Properties();
        if (Files.exists(FILE)) {
            try (Reader reader = Files.newBufferedReader(FILE)) {
                trackedDens.load(reader);
            } catch (IOException | IllegalArgumentException e) {
                RaidDenPlus.LOGGER.warn("Couldn't read objective tracking from {}; nothing is tracked", FILE, e);
            }
        }
        return trackedDens;
    }
}
