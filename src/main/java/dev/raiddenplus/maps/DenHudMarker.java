package dev.raiddenplus.maps;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.raiddenplus.battle.BattleTransition;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector4f;

public final class DenHudMarker {
    private static final double HIDDEN_DISTANCE = 12;
    private static final double OPAQUE_DISTANCE = 20;
    private static final double NEAR_DISTANCE = 24;
    private static final double FAR_DISTANCE = 1000;
    private static final float NEAR_SCALE = 1.25f;
    private static final float FAR_SCALE = 0.85f;
    private static final float IDLE_ALPHA = 0.5f;

    private static final double LOOK_START_DEGREES = 8;
    private static final double LOOK_STOP_DEGREES = 10;
    private static final float LOOK_FADE_MS = 200;

    private static final float ARROW_EASE_MS = 70;
    private static final long PULSE_INTERVAL_MS = 1600;
    private static final long PULSE_LENGTH_MS = 1000;

    private static @Nullable Vec3 cameraPos;
    private static final Matrix4f VIEW = new Matrix4f();
    private static final Matrix4f PROJECTION = new Matrix4f();
    private static float lookProgress;
    private static boolean isLookedAt;
    private static boolean wasOffScreen;
    private static long lastFrameAt;
    private static double arrowAngle;

    public static void register() {
        HudRenderCallback.EVENT.register(DenHudMarker::render);
        WorldRenderEvents.END.register(context -> {
            cameraPos = context.camera().getPosition();
            VIEW.set(context.positionMatrix());
            PROJECTION.set(context.projectionMatrix());
        });
    }

    static float @Nullable [] getPulse() {
        long elapsed = Util.getMillis() % PULSE_INTERVAL_MS;
        if (elapsed >= PULSE_LENGTH_MS) return null;
        float t = elapsed / (float) PULSE_LENGTH_MS;
        return new float[]{1 + 0.5f * (1 - (1 - t) * (1 - t)), 0.9f * (1 - t)};
    }

    private static boolean shouldHide(Minecraft minecraft, MapDens.Den den) {
        return minecraft.level == null || minecraft.player == null || minecraft.options.hideGui || minecraft.screen != null
                || !den.isIn(minecraft.level.dimension()) || BattleTransition.isCovering() || CobblemonClient.INSTANCE.getBattle() != null;
    }

    private static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        MapDens.Den den = DenMark.getMarkedDen();
        if (den == null || shouldHide(minecraft, den)) return;

        Vec3 pos = den.pos().getBottomCenter().add(0, 3, 0);
        Vec3 playerPos = minecraft.player.getPosition(deltaTracker.getGameTimeDeltaPartialTick(true));
        double horizontalDistance = Math.hypot(pos.x - playerPos.x, pos.z - playerPos.z);
        float alpha = (float) Math.clamp((horizontalDistance - HIDDEN_DISTANCE) / (OPAQUE_DISTANCE - HIDDEN_DISTANCE), 0, 1);
        if (alpha < 0.02f || cameraPos == null) return;
        Vector4f viewPos = VIEW.transform(new Vector4f(pos.subtract(cameraPos).toVector3f(), 1));
        Vector4f clipPos = PROJECTION.transform(new Vector4f(viewPos));

        int guiScale = Math.max(1, (int) minecraft.getWindow().getGuiScale());
        double farProgress = Math.clamp(Math.log(Math.max(horizontalDistance, NEAR_DISTANCE) / NEAR_DISTANCE)
                / Math.log(FAR_DISTANCE / NEAR_DISTANCE), 0, 1);
        float iconScale = Math.max(1, Math.round(guiScale * (float) (NEAR_SCALE + (FAR_SCALE - NEAR_SCALE) * farProgress)))
                / (float) guiScale;
        int width = graphics.guiWidth(), height = graphics.guiHeight();
        double middleX = width / 2.0, middleY = height / 2.0;
        double sideMargin = 13 * (Math.max(1, Math.round(guiScale * NEAR_SCALE)) / (float) guiScale) + 4;
        double bottomEdge = height - (sideMargin + 26);

        boolean isBehind = clipPos.w <= 1.0E-4f;
        double x = (clipPos.x / clipPos.w + 1) / 2 * width;
        double y = (1 - clipPos.y / clipPos.w) / 2 * height;
        double dx;
        double dy;
        if (isBehind) {
            dx = clipPos.x;
            dy = -clipPos.y - 0.5 * clipPos.w;
        } else {
            dx = x - middleX;
            dy = y - middleY;
        }

        if (isBehind && Math.abs(dx) < 1.0E-3 && Math.abs(dy) < 1.0E-3) dy = 1;
        boolean isOffScreen = isBehind || x < sideMargin || x > width - sideMargin || y < sideMargin || y > bottomEdge;
        if (isOffScreen) {
            double edgeScale = Math.min(getEdgeScale(dx, sideMargin - middleX, width - sideMargin - middleX),
                    getEdgeScale(dy, sideMargin - middleY, bottomEdge - middleY));
            x = middleX + dx * edgeScale;
            y = middleY + dy * edgeScale;
        }

        double viewLength = Math.sqrt(viewPos.x * viewPos.x + viewPos.y * viewPos.y + viewPos.z * viewPos.z);
        double degreesAway = Math.toDegrees(Math.acos(Math.clamp(-viewPos.z / Math.max(1.0E-6, viewLength), -1, 1)));

        isLookedAt = !isOffScreen && degreesAway <= (isLookedAt ? LOOK_STOP_DEGREES : LOOK_START_DEGREES);
        long now = Util.getMillis();
        float elapsed = 1000;
        if (lastFrameAt != 0) elapsed = Math.min(now - lastFrameAt, 100);
        lastFrameAt = now;
        lookProgress = Math.clamp(lookProgress + (isLookedAt ? elapsed : -elapsed) / LOOK_FADE_MS, 0, 1);

        PoseStack poseStack = graphics.pose();
        poseStack.pushPose();
        poseStack.translate((float) x, (float) y, 0);
        poseStack.scale(iconScale, iconScale, 1);
        renderIcon(graphics, DenIcons.getMarkedTexture(den), alpha * (IDLE_ALPHA + (1 - IDLE_ALPHA) * lookProgress));
        if (isOffScreen) renderArrow(graphics, Math.atan2(dx, -dy), elapsed);
        graphics.setColor(1f, 1f, 1f, 1f);
        wasOffScreen = isOffScreen;
        poseStack.popPose();

        float textAlpha = 0;
        if (!isOffScreen) textAlpha = alpha * lookProgress;
        if (textAlpha < 0.03f) return;
        String distanceText = Math.round(horizontalDistance) + "m";
        poseStack.pushPose();
        poseStack.translate((float) x - minecraft.font.width(distanceText) / 2f, (float) y + 9.25f * iconScale + 2, 0);
        graphics.drawString(minecraft.font, distanceText, 0, 0, (int) (textAlpha * 255) << 24 | 0xFFFFFF, true);
        poseStack.popPose();
    }

    private static double getEdgeScale(double offset, double minOffset, double maxOffset) {
        if (offset == 0) return Double.MAX_VALUE;
        return (offset < 0 ? minOffset : maxOffset) / offset;
    }

    private static void renderIcon(GuiGraphics graphics, ResourceLocation icon, float strength) {
        PoseStack poseStack = graphics.pose();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        float[] pulse = getPulse();
        if (pulse != null) {
            poseStack.pushPose();
            poseStack.scale(pulse[0], pulse[0], 1);
            poseStack.translate(-8, -8, 0);
            graphics.setColor(1f, 1f, 1f, pulse[1] * strength);
            graphics.blit(icon, 0, 0, 0, 0, 16, 16, 16, 16);
            poseStack.popPose();
        }
        graphics.setColor(1f, 1f, 1f, strength);
        graphics.blit(icon, -8, -8, 0, 0, 16, 16, 16, 16);
    }

    private static void renderArrow(GuiGraphics graphics, double targetAngle, float elapsed) {
        if (!wasOffScreen) arrowAngle = targetAngle;
        else arrowAngle += Math.IEEEremainder(targetAngle - arrowAngle, 2 * Math.PI) * (1 - Math.exp(-elapsed / ARROW_EASE_MS));
        PoseStack poseStack = graphics.pose();
        poseStack.pushPose();
        poseStack.translate((float) (Math.sin(arrowAngle) * 10), (float) (-Math.cos(arrowAngle) * 10), 0);
        poseStack.mulPose(Axis.ZP.rotation((float) arrowAngle));
        graphics.blit(DenMark.ARROW, -4, -4, 0, 0, 8, 8, 8, 8);
        poseStack.popPose();
    }
}
