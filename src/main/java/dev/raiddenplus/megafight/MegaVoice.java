package dev.raiddenplus.megafight;

import dev.raiddenplus.RaidDenPlus;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Every Mega's and Primal's own cry. */
final class MegaVoice {
    private static final Map<String, Boolean> THERE = new ConcurrentHashMap<>();

    private MegaVoice() {
    }

    static @Nullable ResourceLocation of(String species, Set<String> aspects) {
        String form = null;
        for (String aspect : aspects) {
            String a = aspect.substring(aspect.indexOf('=') + 1);
            if ((a.startsWith("mega") || a.equals("primal")) && (form == null || a.length() > form.length())) form = a;
        }
        if (form == null) return null;
        String name = species + "_" + form;
        boolean there = THERE.computeIfAbsent(name,
                n -> MegaVoice.class.getResource("/assets/raid_den_plus/sounds/megafight/cry/" + n + ".ogg") != null);
        return there ? RaidDenPlus.id("cry." + name) : null;
    }
}
