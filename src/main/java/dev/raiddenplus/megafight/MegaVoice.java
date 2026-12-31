package dev.raiddenplus.megafight;

import dev.raiddenplus.RaidDenPlus;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

final class MegaVoice {
    private static final Map<String, Boolean> CRY_EXISTS = new ConcurrentHashMap<>();

    private MegaVoice() {}

    static @Nullable ResourceLocation findCry(String species, Set<String> aspects) {
        String form = null; // The longest one wins, so mega_x beats mega
        for (String aspect : aspects) {
            String value = aspect.substring(aspect.indexOf('=') + 1);
            if ((value.startsWith("mega") || value.equals("primal")) && (form == null || value.length() > form.length())) form = value;
        }
        if (form == null) return null;
        String name = species + "_" + form;
        boolean exists = CRY_EXISTS.computeIfAbsent(name,
                key -> AddonFiles.has("/assets/raid_den_plus/sounds/megafight/cry/" + key + ".ogg"));
        if (exists) return RaidDenPlus.id("cry." + name);
        return null;
    }
}
