package dev.raiddenplus.bodyacts;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.*;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.*;

public final class Chain {
    private static final ResourceLocation TEXTURE = RaidDenPlus.id("textures/chain/malignant_chain.png");
    private static final MultiBufferSource.BufferSource BUFFERS = MultiBufferSource.immediate(new ByteBufferBuilder(1 << 15));

    private record HeldChain(String act, float length, Map<String, float[][]> bones) {}

    private static final Map<String, HeldChain> CLIPS = new HashMap<>();
    private static PropSide[] linkSides = {};
    private static PropSide[] shackleSides = {};

    private Chain() {}

    static void load(ResourceManager resources) {
        CLIPS.clear();
        linkSides = shackleSides = new PropSide[0];
        ClipData.load(resources, "chain/malignant_chain_held.json", "Couldn't read Pecharunt's chains, it goes without them", json -> {
            Map<String, HeldChain> clips = new HashMap<>();
            for (Map.Entry<String, JsonElement> file : json.entrySet()) {
                JsonObject held = file.getValue().getAsJsonObject();
                Map<String, float[][]> bones = new HashMap<>();
                for (Map.Entry<String, JsonElement> bone : held.getAsJsonObject("bones").entrySet()) {
                    bones.put(bone.getKey(), ClipData.toRows(bone.getValue().getAsJsonArray()));
                }
                clips.put(file.getKey(), new HeldChain(held.get("act").getAsString(), held.get("all").getAsFloat(), bones));
            }
            linkSides = PropSide.read(resources, "chain/malignant_link.geo.json");
            shackleSides = PropSide.read(resources, "chain/malignant_shackle.geo.json");
            CLIPS.putAll(clips);
        });
    }

    public static void draw(PosableModel model, PoseStack stack, int light, int overlay, int color) {
        MultiBufferSource buffers = model.getBufferProvider();
        if (buffers == null || linkSides.length == 0 || !(ClipData.getPlayingClip(model.getCurrentState()) instanceof BodyClip clip)) {
            return;
        }

        HeldChain held = CLIPS.get(clip.file.name);
        if (held == null || !held.act.equals(clip.clip.name())) return;
        held.bones.forEach((bone, rows) -> {
            float[] row = ClipData.getRowAt(rows, clip.frame);
            row[0] *= clip.shownStrength;
            List<ModelPart> path = row[0] < 0.5f ? null : clip.getBonePath(model, bone);
            if (path == null) return;
            stack.pushPose();
            path.forEach(part -> part.translateAndRotate(stack));
            VertexConsumer consumer = buffers.getBuffer(PropSide.getRenderType(TEXTURE, color));
            for (ChainPath.Link link : ChainPath.getHangingLinks(row, held.length)) {
                drawLink(link, 1 / 16.0, Vec3.ZERO, stack.last(), consumer, light, overlay, color);
            }
            stack.popPose();
        });
    }

    public static void drawThrown(double time, double hit, double[] from, double[] target, boolean lands, Vec3 camera) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || linkSides.length == 0) return;
        List<ChainPath.Link> links = ChainPath.getThrownLinks(time, hit, from, target, lands);
        if (links.isEmpty()) return;
        VertexConsumer consumer = BUFFERS.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        PoseStack.Pose pose = new PoseStack().last();
        for (ChainPath.Link link : links) {
            int light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(link.pos()));
            drawLink(link, 1, camera, pose, consumer, light, OverlayTexture.NO_OVERLAY, -1);
        }
        BUFFERS.endBatch();
    }

    private static void drawLink(ChainPath.Link link, double unit, Vec3 camera, PoseStack.Pose pose, VertexConsumer consumer, int light,
            int overlay, int colour) {
        Vec3 pos = link.pos();
        Vec3 x = link.x(), y = link.y(), z = link.z();
        for (PropSide side : link.isShackle() ? shackleSides : linkSides) {
            Vector3f normal = side.normal();
            float nx = (float) (x.x * normal.x + y.x * normal.y + z.x * normal.z);
            float ny = (float) (x.y * normal.x + y.y * normal.y + z.y * normal.z);
            float nz = (float) (x.z * normal.x + y.z * normal.y + z.z * normal.z);
            for (int corner = 0; corner < 4; corner++) {
                double a = side.corners()[3 * corner] * link.size();
                double b = side.corners()[3 * corner + 1] * link.size();
                double d = side.corners()[3 * corner + 2] * link.size();
                consumer.addVertex(pose, (float) (pos.x * unit + x.x * a + y.x * b + z.x * d - camera.x),
                        (float) (pos.y * unit + x.y * a + y.y * b + z.y * d - camera.y),
                        (float) (pos.z * unit + x.z * a + y.z * b + z.z * d - camera.z)).setColor(colour)
                        .setUv(side.uv()[2 * corner], side.uv()[2 * corner + 1]).setOverlay(overlay).setLight(light)
                        .setNormal(pose, nx, ny, nz);
            }
        }
    }
}
