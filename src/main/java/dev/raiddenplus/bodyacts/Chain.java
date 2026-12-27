package dev.raiddenplus.bodyacts;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Draws the chains of Pecharunt's Malignant Chain. */
public final class Chain {
    private static final ResourceLocation LINK = RaidDenPlus.id("chain/malignant_link.geo.json");
    private static final ResourceLocation SHACKLE = RaidDenPlus.id("chain/malignant_shackle.geo.json");
    private static final ResourceLocation HELD = RaidDenPlus.id("chain/malignant_chain_held.json");
    private static final ResourceLocation PICTURE = RaidDenPlus.id("textures/chain/malignant_chain.png");
    private static final MultiBufferSource.BufferSource BUFFERS = MultiBufferSource.immediate(new ByteBufferBuilder(1 << 15));

    private record Held(String act, float all, Map<String, float[][]> bones) {
    }

    private static final Map<String, Held> CLIPS = new HashMap<>();
    private static Cudgel.Face[] link = {};
    private static Cudgel.Face[] shackle = {};

    private Chain() {
    }

    static void load(ResourceManager resources) {
        CLIPS.clear();
        link = shackle = new Cudgel.Face[0];
        try {
            for (Map.Entry<String, JsonElement> e : ClipData.read(resources, HELD).entrySet()) {
                JsonObject o = e.getValue().getAsJsonObject();
                Map<String, float[][]> bones = new HashMap<>();
                for (Map.Entry<String, JsonElement> b : o.getAsJsonObject("bones").entrySet()) {
                    bones.put(b.getKey(), ClipData.rows(b.getValue().getAsJsonArray()));
                }
                CLIPS.put(e.getKey(), new Held(o.get("act").getAsString(), o.get("all").getAsFloat(), bones));
            }
            link = Cudgel.shape(resources, LINK);
            shackle = Cudgel.shape(resources, SHACKLE);
        } catch (IOException | RuntimeException ex) {
            CLIPS.clear();
            RaidDenPlus.LOGGER.warn("Couldn't read Pecharunt's chains, it goes without them", ex);
        }
    }

    public static void draw(PosableModel model, PoseStack stack, int light, int overlay, int color) {
        PosableState state = model.getCurrentState();
        MultiBufferSource buffers = model.getBufferProvider();
        if (state == null || buffers == null || link.length == 0) return;
        if (!(ClipData.playing(state) instanceof BodyClip clip)) return;
        Held held = CLIPS.get(clip.file.name);
        if (held == null || !held.act.equals(clip.clip.name())) return;
        for (Map.Entry<String, float[][]> e : held.bones.entrySet()) {
            float[] row = ClipData.rowAt(e.getValue(), clip.frame);
            row[0] *= clip.shown;
            if (row[0] < 0.5f) continue;
            ModelPart[] way = clip.way(model, e.getKey());
            if (way == null) continue;
            stack.pushPose();
            for (ModelPart part : way) {
                part.translateAndRotate(stack);
            }
            VertexConsumer out = buffers
                    .getBuffer(color >>> 24 < 255 ? RenderType.entityTranslucent(PICTURE) : RenderType.entityCutoutNoCull(PICTURE));
            for (ChainPath.Link l : ChainPath.hanging(row, held.all)) {
                link(l, 1 / 16.0, Vec3.ZERO, stack.last(), out, light, overlay, color);
            }
            stack.popPose();
        }
    }

    public static void drawThrown(double t, double hit, double[] from, double[] target, boolean lands, Vec3 camera) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || link.length == 0) return;
        List<ChainPath.Link> links = ChainPath.thrown(t, hit, from, target, lands);
        if (links.isEmpty()) return;
        PoseStack stack = new PoseStack();
        VertexConsumer out = BUFFERS.getBuffer(RenderType.entityCutoutNoCull(PICTURE));
        for (ChainPath.Link l : links) {
            double[] at = l.at();
            link(l, 1, camera, stack.last(), out, LevelRenderer.getLightColor(mc.level, BlockPos.containing(at[0], at[1], at[2])),
                    OverlayTexture.NO_OVERLAY, -1);
        }
        BUFFERS.endBatch();
    }

    private static void link(ChainPath.Link l, double unit, Vec3 less, PoseStack.Pose pose, VertexConsumer out, int light, int overlay,
            int color) {
        double[] at = l.at();
        double[] t = l.turn();
        for (Cudgel.Face f : l.shackle() ? shackle : link) {
            Vector3f n = f.normal();
            float nx = (float) (t[0] * n.x + t[3] * n.y + t[6] * n.z);
            float ny = (float) (t[1] * n.x + t[4] * n.y + t[7] * n.z);
            float nz = (float) (t[2] * n.x + t[5] * n.y + t[8] * n.z);
            for (int c = 0; c < 4; c++) {
                double x = f.corners()[3 * c] * l.size();
                double y = f.corners()[3 * c + 1] * l.size();
                double z = f.corners()[3 * c + 2] * l.size();
                out.addVertex(pose, (float) (at[0] * unit + t[0] * x + t[3] * y + t[6] * z - less.x),
                        (float) (at[1] * unit + t[1] * x + t[4] * y + t[7] * z - less.y),
                        (float) (at[2] * unit + t[2] * x + t[5] * y + t[8] * z - less.z))
                        .setColor(color)
                        .setUv(f.uv()[2 * c], f.uv()[2 * c + 1])
                        .setOverlay(overlay)
                        .setLight(light)
                        .setNormal(pose, nx, ny, nz);
            }
        }
    }
}
