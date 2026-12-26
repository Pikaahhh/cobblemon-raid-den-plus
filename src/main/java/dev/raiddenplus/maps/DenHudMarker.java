package dev.raiddenplus.maps;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.raiddenplus.RenderStages;
import dev.raiddenplus.battle.BattleTransition;
import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/** The marked raid den's marker in the world, after Pokémon Legends. */
public final class DenHudMarker {
    private static final double LIFT = 3;
    private static final double GONE = 12;
    private static final double CLEAR = 20;
    private static final double NEAR = 24;
    private static final double FAR = 1000;
    private static final float BIG = 1.25f;
    private static final float SMALL = 0.85f;
    private static final int ARROW_OUT = 10;
    private static final int ARROW_REACH = 13;
    private static final double LOOK_IN = 8;
    private static final double LOOK_OUT = 10;
    private static final float IDLE = 0.5f;
    private static final float LOOK_FADE = 200;
    private static final float ARROW_EASE = 70;
    private static final float TEXT_BELOW = 9.25f;
    private static final float TEXT_GAP = 2;
    private static final int EDGE = 4;
    private static final int HOTBAR = 26;
    private static final long PULSE_EVERY = 1600;
    private static final long PULSE_FOR = 1000;
    private static Vec3 cameraPos;
    private static final Matrix4f VIEW = new Matrix4f();
    private static final Matrix4f PROJECTION = new Matrix4f();
    private static float look;
    private static boolean looking;
    private static long lastFrame;
    private static double arrowAngle;
    private static boolean wasOff;

    private DenHudMarker() {
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(RenderGuiEvent.Post.class, event -> {
            RenderSystem.disableDepthTest();
            DenHudMarker.render(event.getGuiGraphics(), event.getPartialTick());
            RenderSystem.enableDepthTest();
        });
        RenderStages.end(context -> {
            cameraPos = context.getCamera().getPosition();
            VIEW.set(context.getModelViewMatrix());
            PROJECTION.set(context.getProjectionMatrix());
        });
    }

    public static float[] pulse() {
        long into = Util.getMillis() % PULSE_EVERY;
        if (into >= PULSE_FOR) return null;
        float t = into / (float) PULSE_FOR;
        float eased = 1 - (1 - t) * (1 - t);
        return new float[]{1 + 0.5f * eased, 0.9f * (1 - t)};
    }

    private static boolean hidden(Minecraft minecraft) {
        return minecraft.level == null || minecraft.player == null || minecraft.options.hideGui || minecraft.screen != null
                || !DenMark.in(minecraft.level.dimension()) || BattleTransition.covering() || CobblemonClient.INSTANCE.getBattle() != null;
    }

    private static void render(GuiGraphics graphics, DeltaTracker delta) {
        Minecraft minecraft = Minecraft.getInstance();
        MapDens.Den den = DenMark.den();
        if (den == null || hidden(minecraft)) return;
        BlockPos pos = den.pos();
        double x = pos.getX() + 0.5;
        double y = pos.getY() + LIFT;
        double z = pos.getZ() + 0.5;
        Vec3 me = minecraft.player.getPosition(delta.getGameTimeDeltaPartialTick(true));
        double flat = Math.hypot(x - me.x, z - me.z);
        float alpha = (float) Math.clamp((flat - GONE) / (CLEAR - GONE), 0, 1);
        if (alpha < 0.02f) return;
        Vector4f view = new Vector4f();
        Vector4f clip = project(minecraft, x, y, z, view);
        if (clip == null) return;

        int guiScale = Math.max(1, (int) minecraft.getWindow().getGuiScale());
        double t = Math.clamp(Math.log(Math.max(flat, NEAR) / NEAR) / Math.log(FAR / NEAR), 0, 1);
        int pixels = Math.max(1, Math.round(guiScale * (float) (BIG + (SMALL - BIG) * t)));
        float texel = pixels / (float) guiScale;
        Font font = minecraft.font;
        int width = graphics.guiWidth();
        int height = graphics.guiHeight();
        double middleX = width / 2.0;
        double middleY = height / 2.0;
        float most = Math.max(1, Math.round(guiScale * BIG)) / (float) guiScale;
        double side = ARROW_REACH * most + EDGE;
        double top = side;
        double bottom = side + HOTBAR;

        boolean behind = clip.w <= 1.0E-4f;
        double sx, sy, dx, dy;
        if (behind) {
            dx = clip.x;
            dy = -clip.y - 0.5 * clip.w;
            if (Math.abs(dx) < 1.0E-3 && Math.abs(dy) < 1.0E-3) dy = 1;
            sx = middleX;
            sy = middleY;
        } else {
            sx = (clip.x / clip.w + 1) / 2 * width;
            sy = (1 - clip.y / clip.w) / 2 * height;
            dx = sx - middleX;
            dy = sy - middleY;
        }
        boolean off = behind || sx < side || sx > width - side || sy < top || sy > height - bottom;
        if (off) {
            double reach = Double.MAX_VALUE;
            if (dx > 0) reach = Math.min(reach, (width - side - middleX) / dx);
            if (dx < 0) reach = Math.min(reach, (side - middleX) / dx);
            if (dy > 0) reach = Math.min(reach, (height - bottom - middleY) / dy);
            if (dy < 0) reach = Math.min(reach, (top - middleY) / dy);
            if (reach == Double.MAX_VALUE) reach = 0;
            sx = middleX + dx * reach;
            sy = middleY + dy * reach;
        }
        float px = (float) sx;
        float py = (float) sy;
        double away = Math.toDegrees(
                Math.acos(Math.clamp(-view.z / Math.max(1.0E-6, Math.sqrt(view.x * view.x + view.y * view.y + view.z * view.z)), -1, 1)));
        looking = !off && away <= (looking ? LOOK_OUT : LOOK_IN);
        long now = Util.getMillis();
        float elapsed = lastFrame == 0 ? 1000 : Math.min(now - lastFrame, 100);
        float step = elapsed / LOOK_FADE;
        lastFrame = now;
        look = looking ? Math.min(1, look + step) : Math.max(0, look - step);
        float icon = alpha * (IDLE + (1 - IDLE) * look);

        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(px, py, 0);
        pose.scale(texel, texel, 1);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        float[] pulse = pulse();
        if (pulse != null) {
            pose.pushPose();
            pose.scale(pulse[0], pulse[0], 1);
            pose.translate(-8, -8, 0);
            graphics.setColor(1f, 1f, 1f, pulse[1] * icon);
            graphics.blit(DenMark.icon(), 0, 0, 0, 0, 16, 16, 16, 16);
            pose.popPose();
        }
        graphics.setColor(1f, 1f, 1f, icon);
        graphics.blit(DenMark.icon(), -8, -8, 0, 0, 16, 16, 16, 16);
        if (off) {
            double target = Math.atan2(dx, -dy);
            if (!wasOff) {
                arrowAngle = target;
            } else {
                arrowAngle += Math.IEEEremainder(target - arrowAngle, 2 * Math.PI) * (1 - Math.exp(-elapsed / ARROW_EASE));
            }
            pose.pushPose();
            pose.translate((float) (Math.sin(arrowAngle) * ARROW_OUT), (float) (-Math.cos(arrowAngle) * ARROW_OUT), 0);
            pose.mulPose(Axis.ZP.rotation((float) arrowAngle));
            graphics.blit(DenMark.ARROW, -4, -4, 0, 0, 8, 8, 8, 8);
            pose.popPose();
        }
        graphics.setColor(1f, 1f, 1f, 1f);
        wasOff = off;
        pose.popPose();

        float words = off ? 0 : alpha * look;
        if (words < 0.03f) return;
        String distance = Math.round(flat) + "m";
        pose.pushPose();
        pose.translate(px - font.width(distance) / 2f, py + TEXT_BELOW * texel + TEXT_GAP, 0);
        graphics.drawString(font, distance, 0, 0, ((int) (words * 255) << 24) | 0xFFFFFF, true);
        pose.popPose();
    }

    private static Vector4f project(Minecraft minecraft, double x, double y, double z, Vector4f view) {
        Vec3 camera = cameraPos;
        if (camera == null) return null;
        Vector4f clip = new Vector4f((float) (x - camera.x), (float) (y - camera.y), (float) (z - camera.z), 1);
        VIEW.transform(clip);
        view.set(clip);
        PROJECTION.transform(clip);
        return clip;
    }
}
