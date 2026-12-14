package dev.raiddenplus.battleanim;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Draws a Mega Bracelet on the wrist of a trainer who Mega Evolves without wearing one, and the Key Stone's sparkle during the gesture.
 * The band uses Mega Showdown's mega_bracelet_3d and keystone_base textures on cuboids shaped like its mega_bracelet_3d model, placed
 * where Mega Showdown wears it: WORN_Y0 to WORN_Y1 down the arm, with the stone on the outer side of the wrist WORN_STONE px out from
 * the arm's centre line. Without those textures the band is drawn in plain colours (FALLBACK_*). The sparkle is a four-pointed twinkle
 * facing the viewer, SPARKLE px across, pulsing at full brightness.
 */
public final class MegaBand {
    private static final ResourceLocation BAND = ResourceLocation.fromNamespaceAndPath("mega_showdown", "textures/item/mega_bracelet_3d.png");
    private static final ResourceLocation STONE = ResourceLocation.fromNamespaceAndPath("mega_showdown", "textures/item/keystone_base.png");
    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");
    private static final float BAND_X_OUT = 0.5f, BAND_Z = 2.5f, STONE_SIZE = 1.5f, BEZEL = 0.5f;
    private static final ResourceLocation SPARKLE_TEXTURE = RaidDenPlus.id("textures/effect/sparkle.png");
    /** The sparkle's square (px; its star is three quarters of that across) and how far in front of the stone's rim it is (px). */
    static final float SPARKLE = 6f, SPARKLE_OUT = 0.3f;
    /** Where Mega Showdown wears the bracelet: its span down the arm and the stone's rim out from the arm's centre line, in px in
     *  PlayerModel.translateToHand's frame (a slim arm is shifted half a px in). */
    public static final float WORN_Y0 = 7f, WORN_Y1 = 9f, WORN_STONE = 4f;
    private static final int FALLBACK_BAND = 0xFFD6E2E4, FALLBACK_STONE = 0xFF78BEF0, FULL_BRIGHT = 0xF000F0;
    private static Boolean ours;

    private MegaBand() {
    }

    /** translateToHand's slim shift: PlayerModel moves a slim arm half a px towards the body before rotating it. */
    private static float slimShift(boolean slim, boolean left) {
        return slim ? (left ? -0.5f : 0.5f) : 0f;
    }

    /** Draws the Mega Bracelet round the wrist of the given arm, with the Key Stone on its outer side and the sparkle at the given
     *  strength (0 for none). */
    public static void band(PoseStack poseStack, MultiBufferSource buffers, int light, ModelPart arm, boolean slim, boolean left, float ageInTicks, float sparkle) {
        float x0 = left ? -1f - BAND_X_OUT : (slim ? -2f : -3f) - BAND_X_OUT, x1 = left ? (slim ? 2f : 3f) + BAND_X_OUT : 1f + BAND_X_OUT;
        boolean msd = megaShowdown();
        poseStack.pushPose();
        arm.translateAndRotate(poseStack);
        poseStack.scale(1 / 16f, 1 / 16f, 1 / 16f);
        float y0 = WORN_Y0, y1 = WORN_Y1, z0 = -BAND_Z, z1 = BAND_Z;
        int bandColour = msd ? -1 : FALLBACK_BAND, stoneColour = msd ? -1 : FALLBACK_STONE;
        ResourceLocation bandTexture = msd ? BAND : WHITE, stoneTexture = msd ? STONE : WHITE;
        PoseStack.Pose pose = poseStack.last();
        VertexConsumer consumer = buffers.getBuffer(RenderType.entityCutout(bandTexture));
        // UV layout of the band texture: sides (0..16, 8..16), ends (0..16, 0..8), end caps (16..32, 0..16)
        float[] sides = {0, 8, 16, 8}, ends = {0, 0, 16, 8}, cap = {16, 0, 16, 16};
        quad(pose, consumer, light, bandColour, new float[][]{{x0, y0, z0}, {x1, y0, z0}, {x1, y1, z0}, {x0, y1, z0}}, sides, 0, 0, -1);
        quad(pose, consumer, light, bandColour, new float[][]{{x1, y0, z1}, {x0, y0, z1}, {x0, y1, z1}, {x1, y1, z1}}, sides, 0, 0, 1);
        quad(pose, consumer, light, bandColour, new float[][]{{x0, y0, z1}, {x0, y0, z0}, {x0, y1, z0}, {x0, y1, z1}}, ends, -1, 0, 0);
        quad(pose, consumer, light, bandColour, new float[][]{{x1, y0, z0}, {x1, y0, z1}, {x1, y1, z1}, {x1, y1, z0}}, ends, 1, 0, 0);
        quad(pose, consumer, light, bandColour, new float[][]{{x0, y0, z1}, {x1, y0, z1}, {x1, y0, z0}, {x0, y0, z0}}, cap, 0, -1, 0);
        quad(pose, consumer, light, bandColour, new float[][]{{x0, y1, z0}, {x1, y1, z0}, {x1, y1, z1}, {x0, y1, z1}}, cap, 0, 1, 0);
        float cx = (x0 + x1) / 2, cy = (y0 + y1) / 2, h = STONE_SIZE / 2;
        // turn the frame a quarter round the arm so +z points out of the wrist's outer side
        poseStack.pushPose();
        poseStack.translate(cx, 0f, 0f);
        poseStack.mulPose(Axis.YP.rotationDegrees(left ? 90f : -90f));
        stone(poseStack, buffers, light, stoneColour, stoneTexture, 0f, cy, h, (x1 - x0) / 2);
        sparkle(poseStack, buffers, 0f, cy, (x1 - x0) / 2 + BEZEL + SPARKLE_OUT, ageInTicks, sparkle);
        poseStack.popPose();
        poseStack.popPose();
    }

    /** The Key Stone in its rim on the band's +z face (at z1), centred at cx, cy, h its half size. */
    private static void stone(PoseStack poseStack, MultiBufferSource buffers, int light, int stoneColour, ResourceLocation stoneTexture, float cx, float cy, float h, float z1) {
        float sx0 = cx - h, sx1 = cx + h, sy0 = cy - h, sy1 = cy + h;
        float face = z1 + BEZEL - 0.01f, out = z1 + BEZEL;
        PoseStack.Pose pose = poseStack.last();
        VertexConsumer consumer = buffers.getBuffer(RenderType.entityCutout(stoneTexture));
        // keystone_base UVs: the stone face is (4..12, 4..12), turned half round; the rim's sides use the arms of the cross around it
        quad(pose, consumer, light, stoneColour, new float[][]{{sx0, sy1, face}, {sx1, sy1, face}, {sx1, sy0, face}, {sx0, sy0, face}}, new float[]{4, 4, 8, 8}, 0, 0, 1);
        quad(pose, consumer, light, stoneColour, new float[][]{{sx1, sy0, z1}, {sx0, sy0, z1}, {sx0, sy0, out}, {sx1, sy0, out}}, new float[]{4, 0, 8, 4}, 0, -1, 0);
        quad(pose, consumer, light, stoneColour, new float[][]{{sx0, sy1, z1}, {sx1, sy1, z1}, {sx1, sy1, out}, {sx0, sy1, out}}, new float[]{4, 12, 8, 4}, 0, 1, 0);
        quad(pose, consumer, light, stoneColour, new float[][]{{sx0, sy0, z1}, {sx0, sy1, z1}, {sx0, sy1, out}, {sx0, sy0, out}}, new float[]{0, 4, 4, 8}, -1, 0, 0);
        quad(pose, consumer, light, stoneColour, new float[][]{{sx1, sy1, z1}, {sx1, sy0, z1}, {sx1, sy0, out}, {sx1, sy1, out}}, new float[]{12, 4, 4, 8}, 1, 0, 0);
    }

    /** Draws only the sparkle, for a bracelet the trainer already wears (Mega Showdown draws the bracelet). strength is 0 to 1. */
    public static void sparkle(PoseStack poseStack, MultiBufferSource buffers, ModelPart arm, boolean slim, boolean left, float ageInTicks, float strength) {
        poseStack.pushPose();
        poseStack.translate(slimShift(slim, left) / 16f, 0f, 0f);
        arm.translateAndRotate(poseStack);
        poseStack.scale(1 / 16f, 1 / 16f, 1 / 16f);
        // same quarter turn as in band, so the sparkle sits just out from the stone's face
        poseStack.mulPose(Axis.YP.rotationDegrees(left ? 90f : -90f));
        sparkle(poseStack, buffers, 0f, (WORN_Y0 + WORN_Y1) / 2, WORN_STONE + SPARKLE_OUT, ageInTicks, strength);
        poseStack.popPose();
    }

    /** The sparkle, facing the viewer, at cx, cy, z in the arm's px space. */
    private static void sparkle(PoseStack poseStack, MultiBufferSource buffers, float cx, float cy, float z, float ageInTicks, float strength) {
        if (strength <= 0.02f) return;
        // the pose has no view rotation (that is applied in the shader), so face the camera using its own rotation
        Quaternionf world = new Quaternionf(Minecraft.getInstance().gameRenderer.getMainCamera().rotation());
        float pulse = pulse(ageInTicks), half = SPARKLE / 2 * (0.85f + 0.15f * pulse);
        int alpha = Math.round(255 * Mth.clamp(Math.min(1f, strength) * (0.6f + 0.4f * pulse), 0f, 1f));
        int tint = alpha << 24 | 0xFFFFFF;
        PoseStack.Pose pose = poseStack.last();
        VertexConsumer consumer = buffers.getBuffer(RenderType.text(SPARKLE_TEXTURE));
        Vector3f place = new Vector3f(), middle = new Vector3f();
        pose.pose().transformPosition(cx, cy, z, middle);
        float r = half * pose.pose().transformDirection(1, 0, 0, place).length();
        float[][] corners = {{-r, -r, 0, 0}, {-r, r, 0, 1}, {r, r, 1, 1}, {r, -r, 1, 0}};
        for (int side = 0; side < 2; side++) {
            for (int corner = 0; corner < 4; corner++) {
                float[] k = corners[side == 0 ? corner : 3 - corner];
                Vector3f off = world.transform(new Vector3f(k[0], k[1], 0));
                consumer.addVertex(middle.x + off.x, middle.y + off.y, middle.z + off.z).setColor(tint).setUv(k[2], k[3]).setLight(FULL_BRIGHT);
            }
        }
    }

    /** The sparkle's pulse at that many ticks, 0.4 to 1. */
    static float pulse(float ticks) {
        return 0.7f + 0.3f * Mth.sin(ticks * 0.35f) * Mth.sin(ticks * 0.17f);
    }

    /** Whether Mega Showdown's bracelet textures exist. Checked once, with a warning if not. */
    private static boolean megaShowdown() {
        if (ours == null) {
            var resources = Minecraft.getInstance().getResourceManager();
            ours = resources.getResource(BAND).isPresent() && resources.getResource(STONE).isPresent();
            if (!ours) RaidDenPlus.LOGGER.warn("Mega Showdown's bracelet textures are missing, so the Mega Bracelet is drawn in plain colours");
        }
        return ours;
    }

    /** One textured face: corners TL, TR, BR, BL, its UV rectangle (u, v, w, h in texels of a 32 px texture) and its normal. */
    private static void quad(PoseStack.Pose pose, VertexConsumer consumer, int light, int colour, float[][] corners, float[] rect, float nx, float ny, float nz) {
        float u0 = rect[0] / 32f, v0 = rect[1] / 32f, u1 = (rect[0] + rect[2]) / 32f, v1 = (rect[1] + rect[3]) / 32f;
        float[][] uv = {{u0, v0}, {u1, v0}, {u1, v1}, {u0, v1}};
        Vector3f place = new Vector3f(), normal = new Vector3f();
        pose.transformNormal(nx, ny, nz, normal);
        for (int i = 0; i < 4; i++) {
            pose.pose().transformPosition(corners[i][0], corners[i][1], corners[i][2], place);
            consumer.addVertex(place.x, place.y, place.z, colour, uv[i][0], uv[i][1], OverlayTexture.NO_OVERLAY, light, normal.x, normal.y, normal.z);
        }
    }
}
