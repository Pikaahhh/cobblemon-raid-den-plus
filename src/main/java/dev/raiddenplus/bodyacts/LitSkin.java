package dev.raiddenplus.bodyacts;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.repository.RenderContext;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/** Lights up the glowing parts of a model during its attack. */
public final class LitSkin {
    private static final ResourceLocation TIMES = RaidDenPlus.id("body_acts/lit.json");
    private static final int SHADES = 5;

    private record Lit(String act, ResourceLocation texture, float[] strength) {
    }

    private static final Map<String, Lit> ALL = new HashMap<>();
    private static boolean drawing;

    private LitSkin() {
    }

    static void load(ResourceManager resources) {
        ALL.clear();
        try {
            for (Map.Entry<String, JsonElement> e : ClipData.read(resources, TIMES).entrySet()) {
                JsonObject o = e.getValue().getAsJsonObject();
                ResourceLocation texture = ResourceLocation.parse(o.get("texture").getAsString());
                if (resources.getResource(texture).isEmpty()) continue;
                ALL.put(e.getKey(), new Lit(o.get("act").getAsString(), texture, ClipData.floats(o.getAsJsonArray("much"))));
            }
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read what lights up on bodies in their own moves, it stays dark", e);
        }
    }

    public static void draw(PosableModel model, RenderContext context, PoseStack stack, int color) {
        if (drawing || ALL.isEmpty() || color >>> 24 < 255) return;
        PosableState state = model.getCurrentState();
        MultiBufferSource buffers = model.getBufferProvider();
        if (state == null || buffers == null || !(ClipData.playing(state) instanceof BodyClip clip)) return;
        Lit lit = ALL.get(clip.file.name);
        if (lit == null || !clip.clip.name().equals(lit.act)) return;
        int i = Math.max(0, (int) clip.frame);
        if (i + 1 >= lit.strength.length) return;
        int shade = Math.min(SHADES, Math.round(Mth.lerp(clip.frame - i, lit.strength[i], lit.strength[i + 1]) * clip.shown * SHADES));
        if (shade <= 0) return;
        drawing = true;
        try {
            model.getRootPart()
                    .render(context, stack, buffers.getBuffer(model.getLayer(lit.texture, true, true, false)), LightTexture.FULL_BRIGHT,
                            OverlayTexture.NO_OVERLAY, 255 * shade / SHADES << 24 | 0xFFFFFF);
        } finally {
            drawing = false;
        }
    }
}
