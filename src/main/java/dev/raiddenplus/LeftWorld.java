package dev.raiddenplus;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;

public final class LeftWorld {
    private static final List<Runnable> JOBS = new ArrayList<>();
    private static boolean inWorld;

    private LeftWorld() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Pre.class,
                event -> {
            if (Minecraft.getInstance().level == null) runJobs();
            else inWorld = true;
        });
        // LoggingOut doesn't get called when a proxy moves you to another server, and the tick can miss it too
        NeoForge.EVENT_BUS.addListener(LevelEvent.Load.class, event -> {
            if (event.getLevel().isClientSide() && Minecraft.getInstance().level == null) runJobs();
        });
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
