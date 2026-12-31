package dev.raiddenplus.mega;

import com.github.yajatkaul.mega_showdown.config.MegaShowdownConfig;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

public final class TeraRim extends RaidGlowConsumer {
    public static final float WIDTH = 0.3f;
    public static final float WIDTH_PER_DISTANCE = 0.0018f;
    public static final float[] HALO_SCALES = {1.7f, 2.5f, 3.4f};
    public static final int[] HALO_BRIGHTNESS = {60, 35, 16};
    public static volatile boolean broken;

    private final VertexConsumer halo;
    private final float pixelSize;
    private final float offsetX, offsetY, offsetZ;

    private TeraRim(VertexConsumer base, VertexConsumer rim, VertexConsumer halo, float pixelSize, Vector3f cameraOffset) {
        super(base, rim, NO_LAYERS, NO_LAYERS, 0xFFFFFF);
        this.halo = halo;
        this.pixelSize = pixelSize;
        offsetX = cameraOffset.x;
        offsetY = cameraOffset.y;
        offsetZ = cameraOffset.z;
    }

    public static RenderType @Nullable [] getRenderTypes(ResourceLocation texture, String aspect) {
        if (broken || !TeraCrystal.isEnabled() || TeraCrystal.getRenderType(texture, aspect) == null) return null;
        RenderType rimType = TeraCrystal.getRimType(aspect);
        RenderType haloType = TeraCrystal.getHaloType(aspect);
        if (rimType == null || haloType == null) return null;
        return new RenderType[]{rimType, haloType};
    }

    // Adds the outline to a Terastallized Pokemon. The texture is null for the body
    public static VertexConsumer addRim(Entity entity, PoseStack pose, VertexConsumer base, @Nullable ResourceLocation texture) {
        try {
            String aspect;
            if (broken || !TeraCrystal.isEnabled() || ShaderPacks.isShadowPass()) aspect = null;
            else aspect = TeraCrown.getTeraAspect(entity);
            if (aspect == null || MegaShowdownConfig.legacyTeraEffect || BossGlow.getCrownWhiteness(entity) > 0.02f) return base;
            RenderType rimType;
            RenderType haloType;
            if (texture != null) {
                rimType = TeraCrystal.getLayerRimType(texture, aspect);
                haloType = TeraCrystal.getLayerHaloType(texture, aspect);
            } else {
                rimType = TeraCrystal.getRimType(aspect);
                haloType = TeraCrystal.getHaloType(aspect);
            }
            if (rimType == null || haloType == null) return base;
            Minecraft mc = Minecraft.getInstance();
            Vec3 feet = entity.getPosition(mc.getTimer().getGameTimeDeltaPartialTick(false))
                    .subtract(mc.gameRenderer.getMainCamera().getPosition());
            Vector3f posePosition = pose.last().pose().getTranslation(new Vector3f());
            // Works out if the model's being drawn from the camera or from its own feet
            boolean fromCamera = posePosition.distanceSquared((float) feet.x, (float) feet.y,
                    (float) feet.z) < posePosition.lengthSquared();
            float pixelSize = pose.last().pose().getScale(new Vector3f()).y / 16f;
            return new TeraRim(base, RaidRender.getRimBuffers().getBuffer(rimType), RaidRender.getHaloBuffers().getBuffer(haloType),
                    pixelSize, fromCamera ? new Vector3f() : feet.toVector3f());
        } catch (RuntimeException e) {
            broken = true;
            RaidDenPlus.LOGGER.warn("Couldn't draw the Tera crystal's edge, turning it off: {}", e.toString());
            return base;
        }
    }

    @Override
    protected void drawGlow(float[] quad) {
        float normalX = quad[5], normalY = quad[6], normalZ = quad[7];
        float middleX = (quad[0] + quad[8] + quad[16] + quad[24]) / 4 + offsetX;
        float middleY = (quad[1] + quad[9] + quad[17] + quad[25]) / 4 + offsetY;
        float middleZ = (quad[2] + quad[10] + quad[18] + quad[26]) / 4 + offsetZ;
        // The outline on Terastallized Pokemon. Only the far side of the model gets drawn which is what makes it an outline
        if (normalX * middleX + normalY * middleY + normalZ * middleZ <= 0) return;
        float width = Math.max(WIDTH * pixelSize,
                WIDTH_PER_DISTANCE * (float) Math.sqrt(middleX * middleX + middleY * middleY + middleZ * middleZ));
        computeEdges(quad);
        drawShell(quad, width, glow, -1);
        for (int i = 0; i < HALO_SCALES.length; i++) {
            drawShell(quad, width * HALO_SCALES[i], halo, 0xFF000000 | HALO_BRIGHTNESS[i] * 0x10101);
        }
    }

    private void drawShell(float[] quad, float width, VertexConsumer consumer, int colour) {
        growQuad(quad, width);
        for (int corner = 0; corner < 4; corner++) {
            consumer.addVertex(grownCorners[corner * 3], grownCorners[corner * 3 + 1], grownCorners[corner * 3 + 2], colour,
                    quad[corner * 8 + 3], quad[corner * 8 + 4], OverlayTexture.NO_OVERLAY, 0xF000F0, quad[5], quad[6], quad[7]);
        }
    }
}
