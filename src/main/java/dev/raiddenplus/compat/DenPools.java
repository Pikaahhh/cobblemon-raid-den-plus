package dev.raiddenplus.compat;

import com.necro.raid.dens.common.registry.custom.RaidDenPoolRegistry;
import com.necro.raid.dens.common.structure.RaidDenPool;
import net.minecraft.resources.ResourceLocation;

import java.util.LinkedHashMap;
import java.util.Map;

// Raid Dens empties its pools so we hold onto the last ones and put them back
public final class DenPools {
    private static final Map<ResourceLocation, RaidDenPool> LAST_READ = new LinkedHashMap<>();

    public static synchronized void clear() { LAST_READ.clear(); }

    public static synchronized void remember(ResourceLocation id, RaidDenPool pool) {
        LAST_READ.put(id, pool);
    }

    public static synchronized void putBack(RaidDenPoolRegistry registry) {
        for (Map.Entry<ResourceLocation, RaidDenPool> entry : LAST_READ.entrySet()) {
            if (registry.getStructures(entry.getKey()).isEmpty()) registry.register(entry.getKey(), entry.getValue());
        }
    }
}
