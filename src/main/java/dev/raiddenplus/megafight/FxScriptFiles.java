package dev.raiddenplus.megafight;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;

import java.util.Map;
import java.util.TreeMap;

/** Finds the scripted moves' files. */
final class FxScriptFiles {
    private static final String START = "mega_fx/moves_";
    private static final String END = ".json";

    private FxScriptFiles() {
    }

    static Map<String, Resource> groups() {
        Map<String, Resource> out = new TreeMap<>();
        for (Map.Entry<ResourceLocation, Resource> e : Minecraft.getInstance()
                .getResourceManager()
                .listResources("mega_fx",
                        id -> id.getNamespace().equals("raid_den_plus") && id.getPath().startsWith(START) && id.getPath().endsWith(END))
                .entrySet()) {
            String path = e.getKey().getPath();
            out.put(path.substring("mega_fx/".length(), path.length() - END.length()), e.getValue());
        }
        return out;
    }
}
