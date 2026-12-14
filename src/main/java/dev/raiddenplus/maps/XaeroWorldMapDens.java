package dev.raiddenplus.maps;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.function.Function;

/**
 * Draws the raid dens (DenIcons) on Xaero's World Map; mixin.XaeroWorldMapDensMixin passes the map's camera, zoom, screen scale and
 * shown dimension. Each den this player has found in the shown dimension gets its icon (outline baked into the texture) at 1.125x
 * an item's size, a little bigger under the mouse; icons past OFF_SCREEN are skipped. Hovering one shows its card (DenCard), and a
 * left click marks it (DenMark: it pulses) or unmarks it. Screen positions follow the map's own projection: a block x sits
 * (x - camera x) x scale framebuffer pixels from the middle of the window, divided by the map's screen scale (the GUI scale) for
 * screen coordinates.
 */
public final class XaeroWorldMapDens {
    private static final float ICON = 1.125f;
    private static final float HOVERED = 1.25f;
    private static final double REACH = 10, OFF_SCREEN = 32;

    private XaeroWorldMapDens() {}

    public static void render(GuiGraphics graphics, int mouseX, int mouseY, double cameraX, double cameraZ, double scale,
                              double screenScale, ResourceKey<Level> shown) {
        List<MapDens.Den> dens = DenIcons.dens();
        if (shown == null || (dens.isEmpty() && DenMark.den() == null)) return;
        Function<BlockPos, double[]> screen = screen(cameraX, cameraZ, scale, screenScale);
        MapDens.Den hoveredDen = DenIcons.under(mouseX, mouseY, REACH, shown, screen);
        var window = Minecraft.getInstance().getWindow();
        int width = window.getGuiScaledWidth(), height = window.getGuiScaledHeight();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        for (MapDens.Den den : dens) {
            if (!den.in(shown)) continue;
            double[] at = screen.apply(den.pos());
            if (showing(at, width, height)) drawDen(graphics, at, DenIcons.icon(den), den == hoveredDen);
        }
        MapDens.Den markedDen = DenMark.den();
        if (markedDen != null && markedDen.in(shown)) {
            double[] at = screen.apply(markedDen.pos());
            if (showing(at, width, height)) drawMarked(graphics, at, DenIcons.marked(markedDen), markedDen == hoveredDen);
        }
        if (hoveredDen != null) DenCard.show(graphics, hoveredDen, mouseX, mouseY);   // the card replaces the tooltip lines
    }

    private static boolean showing(double[] at, int width, int height) {
        return at[0] >= -OFF_SCREEN && at[1] >= -OFF_SCREEN && at[0] <= width + OFF_SCREEN && at[1] <= height + OFF_SCREEN;
    }

    public static boolean click(double mouseX, double mouseY, double cameraX, double cameraZ, double scale, double screenScale,
                                ResourceKey<Level> shown) {
        if (shown == null) return false;
        MapDens.Den den = DenIcons.under(mouseX, mouseY, REACH, shown, screen(cameraX, cameraZ, scale, screenScale));
        if (den == null) return false;
        DenMark.toggle(den);
        return true;
    }

    private static void drawDen(GuiGraphics graphics, double[] at, ResourceLocation icon, boolean hovered) {
        float size = hovered ? ICON * HOVERED : ICON;
        graphics.pose().pushPose();
        graphics.pose().translate((float) at[0], (float) at[1], 0);
        graphics.pose().scale(size, size, 1);
        graphics.blit(icon, -8, -8, 0, 0, 16, 16, 16, 16);
        graphics.pose().popPose();
    }

    /** A marked raid den: its icon over the rest, with a fading copy of it growing out from behind (DenHudMarker.pulse). */
    private static void drawMarked(GuiGraphics graphics, double[] at, ResourceLocation icon, boolean hovered) {
        float size = ICON * HOVERED;
        float[] pulse = DenHudMarker.pulse();
        if (pulse != null) {
            graphics.pose().pushPose();
            graphics.pose().translate((float) at[0], (float) at[1], 0);
            graphics.pose().scale(size * pulse[0] * 1.15f, size * pulse[0] * 1.15f, 1);
            graphics.setColor(1f, 1f, 1f, pulse[1]);
            graphics.blit(icon, -8, -8, 0, 0, 16, 16, 16, 16);
            graphics.setColor(1f, 1f, 1f, 1f);
            graphics.pose().popPose();
        }
        graphics.pose().pushPose();
        graphics.pose().translate((float) at[0], (float) at[1], 0);
        graphics.pose().scale(hovered ? size * HOVERED : size, hovered ? size * HOVERED : size, 1);
        graphics.blit(icon, -8, -8, 0, 0, 16, 16, 16, 16);
        graphics.pose().popPose();
    }

    private static Function<BlockPos, double[]> screen(double cameraX, double cameraZ, double scale, double screenScale) {
        var window = Minecraft.getInstance().getWindow();
        double guiScale = screenScale > 0 ? screenScale : window.getGuiScale();
        return pos -> new double[]{(window.getWidth() / 2 + (pos.getX() + 0.5 - cameraX) * scale) / guiScale,
                (window.getHeight() / 2 + (pos.getZ() + 0.5 - cameraZ) * scale) / guiScale};
    }
}
