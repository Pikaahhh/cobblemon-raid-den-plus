package dev.raiddenplus.maps;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.util.List;

/** Draws the raid dens on Xaero's Minimap without making waypoints. */
public final class XaeroMinimapDens {
    private static final String OVER_MAP = "xaero.hud.minimap.element.render.over.MinimapElementOverMapRendererHandler";
    private static final float ICON = 0.6f;
    private static boolean failed;
    private static Class<?> overMap;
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
    private static MethodHandle translate;
    private static int shownSpecW, shownSpecH, shownHalfW, shownHalfH;
    private static double shownPs, shownPc, shownZoom;
    private static boolean shownCircle;
    private static double[] shownPartial;

    private XaeroMinimapDens() {
    }

    public static void render(Object handler, GuiGraphics graphics, Vec3 renderPos, ResourceKey<Level> shown) {
        List<MapDens.Den> dens = DenIcons.dens();
        MapDens.Den markedDen = DenMark.den();
        if (failed || (dens.isEmpty() && markedDen == null)) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || shown == null || !minecraft.level.dimension().equals(shown)) return;
        try {
            if (overMap == null) lookUp();
            if (!overMap.isInstance(handler)) return;
            PoseStack stack = graphics.pose();
            float scale = optionalScale.getFloat(handler) * ICON;
            shownPartial = (double[]) partialTranslate.get(handler);
            shownSpecW = specW.getInt(handler);
            shownSpecH = specH.getInt(handler);
            shownHalfW = halfViewW.getInt(handler);
            shownHalfH = halfViewH.getInt(handler);
            shownPs = ps.getDouble(handler);
            shownPc = pc.getDouble(handler);
            shownZoom = zoom.getDouble(handler);
            shownCircle = circle.getBoolean(handler);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            for (MapDens.Den den : dens) {
                if (den.in(shown)) draw(graphics, stack, DenIcons.icon(den), den.pos(), renderPos, scale);
            }
            if (markedDen != null && markedDen.in(shown)) {
                draw(graphics, stack, DenIcons.marked(markedDen), markedDen.pos(), renderPos, scale * 1.5f);
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            failed = true;
            RaidDenPlus.LOGGER.warn("Couldn't draw raid dens on Xaero's Minimap; leaving them off", e);
        }
    }

    private static void draw(GuiGraphics graphics, PoseStack stack, ResourceLocation icon, BlockPos pos, Vec3 renderPos, float scale) {
        double[] partial = shownPartial;
        stack.pushPose();
        try {
            if (outside(stack, pos.getX() + 0.5 - renderPos.x, pos.getZ() + 0.5 - renderPos.z, partial)) return;
            stack.translate(partial[0], partial[1], 0);
            stack.scale(scale, scale, 1);
            graphics.blit(icon, -8, -8, 0, 0, 16, 16, 16, 16);
        } finally {
            stack.popPose();
        }
    }

    private static boolean outside(PoseStack stack, double dx, double dz, double[] partial) {
        try {
            return (boolean) translate.invokeExact(stack, shownSpecW, shownSpecH, shownHalfW, shownHalfH, shownPs, shownPc, dx, dz,
                    shownZoom, shownCircle, partial);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException(e);
        }
    }

    private static void lookUp() throws ReflectiveOperationException {
        overMap = Class.forName(OVER_MAP);
        ps = field("ps");
        pc = field("pc");
        zoom = field("zoom");
        halfViewW = field("halfViewW");
        halfViewH = field("halfViewH");
        specW = field("specW");
        specH = field("specH");
        circle = field("circle");
        optionalScale = field("optionalScale");
        partialTranslate = field("partialTranslate");
        translate = MethodHandles.lookup()
                .unreflect(overMap.getMethod("translatePosition", PoseStack.class, int.class, int.class, int.class, int.class, double.class,
                        double.class, double.class, double.class, double.class, boolean.class, double[].class));
    }

    private static Field field(String name) throws NoSuchFieldException {
        Field field = overMap.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }
}
