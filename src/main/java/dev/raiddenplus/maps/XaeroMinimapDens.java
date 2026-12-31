package dev.raiddenplus.maps;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.util.List;

// Draws the dens on the minimap itself to keep them out of your waypoints
public final class XaeroMinimapDens {
    private static final String HANDLER_CLASS = "xaero.hud.minimap.element.render.over.MinimapElementOverMapRendererHandler";
    private static final float ICON_SCALE = 0.6f;

    static boolean failed;
    private static Class<?> handlerClass;
    private static Field ps;
    private static Field pc;
    private static Field zoom;
    private static Field halfViewW;
    private static Field halfViewH;
    private static Field specW;
    private static Field specH;
    private static Field circle;
    private static Field optionalScale;
    private static Field partialTranslate;
    // Runs for every den every frame and a MethodHandle is quicker than a Method
    private static MethodHandle translatePosition;
    private static @Nullable Area lastArea;
    private static List<MapDens.Den> nearbyDens = List.of();

    private record View(int specW, int specH, int halfW, int halfH, double ps, double pc, double zoom, boolean circle,
            double[] partialTranslate) {}
    private record Area(List<MapDens.Den> dens, ResourceKey<Level> dimension, ChunkPos centre, int reach) {}

    public static void render(Object handler, GuiGraphics graphics, Vec3 renderPos, ResourceKey<Level> dimension) {
        List<MapDens.Den> dens = DenIcons.getDens();
        MapDens.Den marked = DenMark.getMarkedDen();
        if (failed || dens.isEmpty() && marked == null) return;

        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || dimension == null || !minecraft.level.dimension().equals(dimension)) return;
        try {
            if (handlerClass == null) findFields();
            if (!handlerClass.isInstance(handler)) return;
            float scale = optionalScale.getFloat(handler) * ICON_SCALE;
            View view = new View(specW.getInt(handler), specH.getInt(handler), halfViewW.getInt(handler), halfViewH.getInt(handler),
                    ps.getDouble(handler), pc.getDouble(handler), zoom.getDouble(handler), circle.getBoolean(handler),
                    (double[]) partialTranslate.get(handler));
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            updateNearbyDens(dens, view, renderPos, dimension);
            for (MapDens.Den den : nearbyDens) renderDen(graphics, view, DenIcons.getTexture(den), den, renderPos, scale);
            if (marked != null && marked.isIn(dimension)) {
                renderDen(graphics, view, DenIcons.getMarkedTexture(marked), marked, renderPos, scale * 1.5f);
            }
        } catch (Error error) {
            throw error;
        } catch (Throwable e) {
            failed = true;
            handlerClass = null;
            RaidDenPlus.LOGGER.warn("Couldn't draw raid dens on Xaero's Minimap; leaving them off", e);
        }
    }

    // Only the dens close enough to be on the minimap. Going through every den each frame gets really slow once you've found a lot.
    // It checks again when you walk into another chunk, so it looks 16 blocks further than the minimap shows
    private static void updateNearbyDens(List<MapDens.Den> dens, View view, Vec3 renderPos, ResourceKey<Level> dimension) {
        ChunkPos centre = new ChunkPos(BlockPos.containing(renderPos));
        int reach = (int) (Math.hypot(view.specW, view.specH) / view.zoom) + 16;
        Area area = new Area(dens, dimension, centre, reach);
        if (area.equals(lastArea)) return;
        lastArea = area;
        nearbyDens = dens.stream().filter(den -> den.isIn(dimension) && Math.abs(den.pos().getX() - centre.getMiddleBlockX()) <= reach
                && Math.abs(den.pos().getZ() - centre.getMiddleBlockZ()) <= reach).toList();
    }

    private static void renderDen(GuiGraphics graphics, View view, ResourceLocation icon, MapDens.Den den, Vec3 renderPos, float scale)
            throws Throwable {
        PoseStack poseStack = graphics.pose();
        double dx = den.pos().getX() + 0.5 - renderPos.x;
        double dz = den.pos().getZ() + 0.5 - renderPos.z;
        poseStack.pushPose();
        try {
            boolean isOutside = (boolean) translatePosition.invokeExact(poseStack, view.specW, view.specH, view.halfW, view.halfH, view.ps,
                    view.pc, dx, dz, view.zoom, view.circle, view.partialTranslate);
            if (isOutside) return;
            poseStack.translate(view.partialTranslate[0], view.partialTranslate[1], 0);
            poseStack.scale(scale, scale, 1);
            graphics.blit(icon, -8, -8, 0, 0, 16, 16, 16, 16);
        } finally {
            poseStack.popPose();
        }
    }

    private static void findFields() throws ReflectiveOperationException {
        handlerClass = Class.forName(HANDLER_CLASS);
        ps = getField("ps");
        pc = getField("pc");
        zoom = getField("zoom");
        halfViewW = getField("halfViewW");
        halfViewH = getField("halfViewH");
        specW = getField("specW");
        specH = getField("specH");
        circle = getField("circle");
        optionalScale = getField("optionalScale");
        partialTranslate = getField("partialTranslate");
        translatePosition = MethodHandles.lookup()
                .unreflect(handlerClass.getMethod("translatePosition", PoseStack.class, int.class, int.class, int.class, int.class,
                double.class, double.class, double.class, double.class, double.class, boolean.class, double[].class));
    }

    private static Field getField(String name) throws NoSuchFieldException {
        Field field = handlerClass.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }
}
