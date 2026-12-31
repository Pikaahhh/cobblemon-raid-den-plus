package dev.raiddenplus.helper;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import dev.raiddenplus.RaidDenPlus;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.IOException;
import java.io.Reader;
import java.util.HashMap;
import java.util.Map;

public final class TrainerSkins implements SimpleSynchronousResourceReloadListener {
    private static final ResourceLocation SKIN_LIST = RaidDenPlus.id("trainer_skins.json");
    private static final Map<String, HelperNpc.Look> LOOKS = new HashMap<>();

    public static void register() {
        ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(new TrainerSkins());
    }

    public static HelperNpc.Look getLook(HelperNpc npc) {
        return LOOKS.getOrDefault(npc.getShownName().getString(), npc.getLook());
    }

    @Override public ResourceLocation getFabricId() { return RaidDenPlus.id("trainer_skins"); }

    @Override
    public void onResourceManagerReload(ResourceManager manager) {
        LOOKS.clear();
        try (Reader reader = manager.openAsReader(SKIN_LIST)) {
            Map<String, String> skins = new Gson().fromJson(reader, new TypeToken<Map<String, String>>() {});
            skins.forEach((name, path) -> {
                ResourceLocation texture = ResourceLocation.parse(path);
                // Raid helpers only wear skins from the RCT Trainer Textures Plus resource pack.
                // The RCT mod has files with the same names but they're just random clothes
                boolean isFromPack = manager.getResource(texture).filter(skin -> !skin.sourcePackId().contains("rctmod")).isPresent();
                if (isFromPack) LOOKS.put(name, new HelperNpc.Look(texture, false));
            });
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read which skins raid helpers wear", e);
        }
    }
}
