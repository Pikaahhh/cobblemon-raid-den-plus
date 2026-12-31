package dev.raiddenplus.bodyacts;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.repository.RenderContext;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;

import java.util.HashMap;
import java.util.Map;

public final class GlowingParts {
    private static final int GLOW_STEPS = 5;

    private record Lit(String clipName, ResourceLocation texture, float[] strength) {}

    private static final Map<String, Lit> LIT_PARTS = new HashMap<>();

    private GlowingParts() {}

    static void load(ResourceManager resources) {
        LIT_PARTS.clear();
        ClipData.load(resources, "body_acts/lit.json", "Couldn't read what lights up on bodies in their own moves, it stays dark", json -> {
            for (Map.Entry<String, JsonElement> file : json.entrySet()) {
                JsonObject litJson = file.getValue().getAsJsonObject();
                ResourceLocation texture = ResourceLocation.parse(litJson.get("texture").getAsString());
                if (resources.getResource(texture).isEmpty()) continue;
                LIT_PARTS.put(file.getKey(), new Lit(litJson.get("act").getAsString(), texture,
                        ClipData.toFloats(litJson.getAsJsonArray("much"))));
            }
        });
    }

    public static void draw(PosableModel model, RenderContext context, PoseStack poseStack, int colour) {
        if (colour >>> 24 < 255 || model.getBufferProvider() == null
                || !(ClipData.getPlayingClip(model.getCurrentState()) instanceof BodyClip clip)) {
            return;
        }
        Lit lit = LIT_PARTS.get(clip.file.name);
        int frame = Math.max(0, (int) clip.frame);
        if (lit == null || !clip.clip.name().equals(lit.clipName) || frame + 1 >= lit.strength.length) return;
        int glowStep = Math.min(GLOW_STEPS, Math.round(Mth.lerp(clip.frame - frame, lit.strength[frame], lit.strength[frame + 1])
                * clip.shownStrength * GLOW_STEPS));
        if (glowStep > 0) {
            ClipData.renderGlow(model, context, poseStack, lit.texture, OverlayTexture.NO_OVERLAY,
                    255 * glowStep / GLOW_STEPS << 24 | 0xFFFFFF);
        }
    }
}
