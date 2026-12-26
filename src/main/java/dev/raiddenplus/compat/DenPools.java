package dev.raiddenplus.compat;

import com.necro.raid.dens.common.registry.custom.RaidDenPoolRegistry;
import com.necro.raid.dens.common.structure.RaidDenPool;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.resources.ResourceLocation;

import java.util.LinkedHashMap;
import java.util.Map;

/** Raid Dens' den pools as they were last read, to put back after it has emptied their registry. */
public final class DenPools {
    private static final Map<ResourceLocation, RaidDenPool> READ = new LinkedHashMap<>();

    private DenPools() {
    }

    public static synchronized void forget() {
        READ.clear();
    }

    public static synchronized void read(ResourceLocation id, RaidDenPool pool) {
        READ.put(id, pool);
    }

    public static synchronized void putBack(RaidDenPoolRegistry registry) {
        int back = 0;
        for (Map.Entry<ResourceLocation, RaidDenPool> each : READ.entrySet()) {
            if (!registry.getStructures(each.getKey()).isEmpty()) continue;
            registry.register(each.getKey(), each.getValue());
            back++;
        }
        RaidDenPlus.LOGGER.debug("{} of {} den pools put back", back, READ.size());
    }
}
