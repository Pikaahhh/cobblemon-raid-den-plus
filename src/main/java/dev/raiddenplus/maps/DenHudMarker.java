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

/**
 * The marked raid den's marker in the world (DenMark), after Pokémon Legends: Z-A's objective marker: the den's own icon, LIFT
 * blocks above it, with the distance under it in metres (flat blocks, the vanilla font with its shadow, "238m") and a pulse ring, a
 * fading copy of the icon, growing out from behind it.
 * <p>
 * It is a HUD element drawn where the spot lands on the screen, so nothing in the world hides it. The spot goes through the frame's
 * own camera: its position, view rotation and projection matrix (field of view, hurt shake and walking bob included), kept from
 * the end of the level's render each frame. It draws after the whole HUD (RenderGuiEvent.Post); the faded pulse and icon go through
 * GuiGraphics' colour.
 * <p>
 * The icon's texels are whole screen pixels (n each, n = the GUI scale times BIG near to SMALL far, rounded), drawn with nearest
 * sampling at the exact sub-pixel spot every frame so it moves smoothly, the distance text with it. It fades out from CLEAR down to
 * GONE flat blocks away, so it doesn't sit in your face at the den. Within LOOK_IN degrees of the view direction (out again past
 * LOOK_OUT) the icon and its pulse go from IDLE to full opacity and the distance fades in, over LOOK_FADE ms each way; away from it,
 * and always when it's held at the screen edge, the icon is at IDLE and there's no distance.
 * <p>
 * Off the screen (outside the view, or behind the camera) it sticks to the screen edge on the line from the middle towards the spot,
 * with a chevron (DenMark.ARROW) beside it, turned smoothly towards the spot (eased over ARROW_EASE ms). Behind you it slides along
 * the side the spot is on and round to the bottom as the spot gets further behind (the line from the middle is pulled down by how
 * far behind it is), so it never jumps from one edge to the other. The edge box is sized for the largest icon so it doesn't move as
 * the icon's size steps, and the bottom edge keeps clear of the hotbar.
 * <p>
 * Hidden with the HUD hidden (F1), while any screen is open (battles, chat and menus are screens), while a battle transition
 * (BattleTransition) is up or a Cobblemon battle is on, outside the marked den's dimension, and with no den marked.
 */
public final class DenHudMarker {
    /** Blocks above the den the marker floats. */
    private static final double LIFT = 3;
    /** Flat blocks from the spot: hidden within GONE, faded in fully by CLEAR. */
    private static final double GONE = 12, CLEAR = 20;
    /** GUI pixels per texel at NEAR blocks and nearer, easing (by log distance) to SMALL at FAR and further. */
    private static final double NEAR = 24, FAR = 1000;
    private static final float BIG = 1.25f, SMALL = 0.85f;
    /** Texels from the hexagon's middle to the chevron's middle, and to the chevron's far edge. */
    private static final int ARROW_OUT = 10, ARROW_REACH = 13;
    /** Degrees from the view direction that count as looking at it (in, and out again), the opacity away from it, the fade in ms. */
    private static final double LOOK_IN = 8, LOOK_OUT = 10;
    private static final float IDLE = 0.5f, LOOK_FADE = 200;
    /** How fast the edge chevron turns to a new direction: about two thirds of the way in this many ms. */
    private static final float ARROW_EASE = 70;
    /** Texels under (px, py) the pulse ring reaches at 1.5x (rows 0-12 about 6.5, moved up half a texel: 6.5 x 1.5 - 0.5 = 9.25), and GUI pixels clear under it. */
    private static final float TEXT_BELOW = 9.25f, TEXT_GAP = 2;
    /** GUI pixels kept clear of the screen edges, and more at the bottom for the hotbar. */
    private static final int EDGE = 4, HOTBAR = 26;
    private static final long PULSE_EVERY = 1600, PULSE_FOR = 1000;
    /** This frame's camera, kept from the level's render (the end of its render): position, view rotation, projection. */
    private static Vec3 cameraPos;
    private static final Matrix4f VIEW = new Matrix4f(), PROJECTION = new Matrix4f();
    /** 0 looking away to 1 looking at it, eased over LOOK_FADE; whether it's counted as looked at now; the last frame's time. */
    private static float look;
    private static boolean looking;
    private static long lastFrame;
    /** The edge chevron's direction (radians clockwise from up) and whether it showed last frame. */
    private static double arrowAngle;
    private static boolean wasOff;

    private DenHudMarker() {}

    public static void register() {
        // after the whole HUD, with depth testing off as the HUD leaves it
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

    /** The pulse ring, also used on the world map: {scale, alpha} while a ring is going out, null between rings. */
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
        double x = pos.getX() + 0.5, y = pos.getY() + LIFT, z = pos.getZ() + 0.5;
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
        int width = graphics.guiWidth(), height = graphics.guiHeight();
        double middleX = width / 2.0, middleY = height / 2.0;
        float most = Math.max(1, Math.round(guiScale * BIG)) / (float) guiScale;
        double side = ARROW_REACH * most + EDGE, top = side, bottom = side + HOTBAR;

        boolean behind = clip.w <= 1.0E-4f;
        double sx, sy, dx, dy;
        if (behind) {
            // dividing by a negative w would mirror it: the clip x and y alone still say which side it's on
            dx = clip.x;
            dy = -clip.y - 0.5 * clip.w;   // w is negative here: the further behind, the more it leans to the bottom edge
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
            // along the line from the middle of the screen until it meets the edge box
            double reach = Double.MAX_VALUE;
            if (dx > 0) reach = Math.min(reach, (width - side - middleX) / dx);
            if (dx < 0) reach = Math.min(reach, (side - middleX) / dx);
            if (dy > 0) reach = Math.min(reach, (height - bottom - middleY) / dy);
            if (dy < 0) reach = Math.min(reach, (top - middleY) / dy);
            if (reach == Double.MAX_VALUE) reach = 0;
            sx = middleX + dx * reach;
            sy = middleY + dy * reach;
        }
        float px = (float) sx, py = (float) sy;
        // the angle between the view direction (the camera looks down -z) and the spot
        double away = Math.toDegrees(Math.acos(Math.clamp(-view.z / Math.max(1.0E-6, Math.sqrt(view.x * view.x + view.y * view.y + view.z * view.z)), -1, 1)));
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
            pose.scale(pulse[0], pulse[0], 1);   // the den's own icon, centred
            pose.translate(-8, -8, 0);
            graphics.setColor(1f, 1f, 1f, pulse[1] * icon);
            graphics.blit(DenMark.icon(), 0, 0, 0, 0, 16, 16, 16, 16);
            pose.popPose();
        }
        graphics.setColor(1f, 1f, 1f, icon);
        graphics.blit(DenMark.icon(), -8, -8, 0, 0, 16, 16, 16, 16);
        if (off) {
            double target = Math.atan2(dx, -dy);   // clockwise from straight up
            if (!wasOff) arrowAngle = target;
            else arrowAngle += Math.IEEEremainder(target - arrowAngle, 2 * Math.PI) * (1 - Math.exp(-elapsed / ARROW_EASE));
            pose.pushPose();
            pose.translate((float) (Math.sin(arrowAngle) * ARROW_OUT), (float) (-Math.cos(arrowAngle) * ARROW_OUT), 0);
            pose.mulPose(Axis.ZP.rotation((float) arrowAngle));   // clockwise on the screen
            graphics.blit(DenMark.ARROW, -4, -4, 0, 0, 8, 8, 8, 8);
            pose.popPose();
        }
        graphics.setColor(1f, 1f, 1f, 1f);
        wasOff = off;
        pose.popPose();

        // the distance only while looking at it, and never with the edge chevron (it goes as soon as the marker reaches the edge,
        // even mid-fade)
        float words = off ? 0 : alpha * look;
        if (words < 0.03f) return;
        String distance = Math.round(flat) + "m";
        pose.pushPose();
        // under everything the icon draws: the pulse ring at its largest reaches TEXT_BELOW texels under (px, py) (the hexagon
        // itself 6), then a TEXT_GAP GUI pixel gap, so the number never sits on the hexagon or its ring at any size or GUI scale
        pose.translate(px - font.width(distance) / 2f, py + TEXT_BELOW * texel + TEXT_GAP, 0);
        graphics.drawString(font, distance, 0, 0, ((int) (words * 255) << 24) | 0xFFFFFF, true);
        pose.popPose();
    }

    /** The spot in clip space through this frame's camera (and in view space into view), or null before the first frame. */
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
