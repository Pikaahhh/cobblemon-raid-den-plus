package dev.raiddenplus.maps;

import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.function.Function;

public final class XaeroWorldMapDens {
    private static final float ICON_SCALE = 1.125f;
    private static final float HOVERED_SCALE = 1.25f;
    private static final double MOUSE_REACH = 10;
    private static final double SCREEN_MARGIN = 32;

    public static void render(GuiGraphics graphics, int mouseX, int mouseY, double cameraX, double cameraZ, double scale,
            double screenScale, ResourceKey<Level> dimension) {
        List<MapDens.Den> dens = DenIcons.getDens();
        MapDens.Den marked = DenMark.getMarkedDen();
        if (dimension == null || dens.isEmpty() && marked == null) return;

        Function<BlockPos, double[]> toScreen = createToScreen(cameraX, cameraZ, scale, screenScale);
        MapDens.Den hovered = DenIcons.findNearestDen(mouseX, mouseY, MOUSE_REACH, dimension, toScreen);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        for (MapDens.Den den : dens) {
            if (den.isIn(dimension)) {
                renderIcon(graphics, toScreen.apply(den.pos()), DenIcons.getTexture(den),
                        den == hovered ? ICON_SCALE * HOVERED_SCALE : ICON_SCALE);
            }
        }

        double[] screenPos = marked == null ? null : toScreen.apply(marked.pos());
        if (marked != null && marked.isIn(dimension) && isOnScreen(graphics, screenPos)) {
            float iconScale = ICON_SCALE * HOVERED_SCALE;
            float[] pulse = DenHudMarker.getPulse();
            if (pulse != null) {
                graphics.setColor(1f, 1f, 1f, pulse[1]);
                renderIcon(graphics, screenPos, DenIcons.getMarkedTexture(marked), iconScale * pulse[0] * 1.15f);
                graphics.setColor(1f, 1f, 1f, 1f);
            }
            renderIcon(graphics, screenPos, DenIcons.getMarkedTexture(marked), marked == hovered ? iconScale * HOVERED_SCALE : iconScale);
        }
        if (hovered != null) DenCard.render(graphics, hovered, mouseX, mouseY);
    }

    public static boolean toggleDenAt(double mouseX, double mouseY, double cameraX, double cameraZ, double scale, double screenScale,
            ResourceKey<Level> dimension) {
        MapDens.Den den = DenIcons.findNearestDen(mouseX, mouseY, MOUSE_REACH, dimension,
                createToScreen(cameraX, cameraZ, scale, screenScale));
        if (den == null) return false;
        DenMark.toggle(den);
        return true;
    }

    private static boolean isOnScreen(GuiGraphics graphics, double[] screenPos) {
        return screenPos[0] >= -SCREEN_MARGIN && screenPos[1] >= -SCREEN_MARGIN && screenPos[0] <= graphics.guiWidth() + SCREEN_MARGIN
                && screenPos[1] <= graphics.guiHeight() + SCREEN_MARGIN;
    }

    private static void renderIcon(GuiGraphics graphics, double[] screenPos, ResourceLocation icon, float iconScale) {
        if (!isOnScreen(graphics, screenPos)) return;
        graphics.pose().pushPose();
        graphics.pose().translate((float) screenPos[0], (float) screenPos[1], 0);
        graphics.pose().scale(iconScale, iconScale, 1);
        graphics.blit(icon, -8, -8, 0, 0, 16, 16, 16, 16);
        graphics.pose().popPose();
    }

    private static Function<BlockPos, double[]> createToScreen(double cameraX, double cameraZ, double scale, double screenScale) {
        Window window = Minecraft.getInstance().getWindow();
        double guiScale = screenScale > 0 ? screenScale : window.getGuiScale();
        return pos -> new double[]{(window.getWidth() / 2 + (pos.getX() + 0.5 - cameraX) * scale) / guiScale,
                (window.getHeight() / 2 + (pos.getZ() + 0.5 - cameraZ) * scale) / guiScale};
    }
}
