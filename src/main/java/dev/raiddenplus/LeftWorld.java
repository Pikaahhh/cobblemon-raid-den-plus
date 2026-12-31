package dev.raiddenplus;

import java.util.ArrayList;
import java.util.List;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;

public final class LeftWorld {
    private static final List<Runnable> JOBS = new ArrayList<>();
    private static boolean inWorld;

    private LeftWorld() {}

    static void register() {
        // Proxies like Velocity can move you to another server without a disconnect, and DISCONNECT runs on the network
        // thread anyway
        ClientTickEvents.START_CLIENT_TICK.register(client -> { if (client.level == null) runJobs(); else inWorld = true; });
        ClientPlayConnectionEvents.INIT.register((handler, client) -> { if (client.level == null) runJobs(); });
    }

    public static void onLeave(Runnable job) { JOBS.add(job); }

    private static void runJobs() {
        if (!inWorld) return;
        inWorld = false;
        for (Runnable job : JOBS) {
            try {
                job.run();
            } catch (RuntimeException | LinkageError e) {
                RaidDenPlus.LOGGER.warn("Couldn't clean up after leaving a world", e);
            }
        }
    }
}
