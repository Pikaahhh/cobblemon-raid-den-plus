package dev.raiddenplus.megafight;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.Util;
import net.minecraft.client.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector4f;

final class MegaBossBar {
    static @Nullable Vec3 cameraPos;

    private static final int BOSS_NAME_Y = 3;
    private static final int BOSS_FILL_WIDTH = 360;
    private static final int BOSS_FILL_HEIGHT = 8;

    private static final int PIP_SIZE = 4;
    private static final float[] BAR_GLOW_ALPHAS = {0.45f, 0.22f, 0.10f};
    private static final float SHAKE_FRAME_MS = 1000 / 30f;
    private static final float SHAKE_SCALE = 0.273f;
    private static final int[][] SHAKE_OFFSETS = {{0, 0}, {-8, 36}, {-7, 22}, {-13, -12}, {12, -26}, {4, -18}, {13, -12}, {-1, -18}, {0, 22},
            {2, 28}, {-13, 20}, {4, -2}, {0, -12}, {0, 8}, {4, -2}, {6, 2}, {2, -2}, {0, 0}};
    static float lastBossRatio = 1;
    static float lostFrom = 1;
    static float lostTo = 1;
    static long bossHurtAt;
    static long bossShakeAt;

    private MegaBossBar() {}

    static void renderBossBar(GuiGraphics graphics, double slideAmount) {
        Minecraft mc = Minecraft.getInstance();
        if (!MegaFightClient.state.active() || mc.player == null) return;
        graphics.pose().pushPose();
        graphics.pose().translate(0, -Math.round(slideAmount * 34), 0);
        try {
            drawBossBar(graphics, mc, MegaFightClient.state);
        } finally {
            graphics.setColor(1f, 1f, 1f, 1f);
            graphics.pose().popPose();
        }
    }

    static void drawBossWarning(GuiGraphics graphics, Minecraft mc, MegaFightNet.State state, float partial) {
        boolean isCharging = state.marks().stream()
                .anyMatch(mark -> mark.kind() == MegaFightNet.MARK_RING || mark.kind() == MegaFightNet.MARK_LINE
                        || mark.kind() == MegaFightNet.MARK_BIG_RING);
        Entity boss = null;
        if (isCharging && cameraPos != null) boss = mc.level.getEntity(state.boss().entity());
        if (boss == null) return;

        Vector4f clip = MegaFightHud.toClipSpace(boss.getPosition(partial).add(0, boss.getBbHeight() / 2, 0));
        boolean inFront = clip.w > 1.0E-4f;
        float x;
        float y;
        if (inFront) {
            x = clip.x / clip.w;
            y = -clip.y / clip.w;
        } else {
            x = -clip.x;
            y = clip.y;
        }

        float length = Math.max(Math.abs(x), Math.abs(y));
        if (inFront && Math.abs(x) <= 1 && Math.abs(y) <= 1 || length < 1.0E-4f) return;
        x /= length;
        y /= length;
        float halfWidth = graphics.guiWidth() / 2f, halfHeight = graphics.guiHeight() / 2f;
        int colour = Math.round(255 * (0.65f + 0.35f * Mth.sin(Util.getMillis() / 120f))) << 24 | 0xFF3B3B;
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(halfWidth + x * (halfWidth - 14), halfHeight + y * (halfHeight - 14), 0);
        pose.mulPose(new Quaternionf().rotateZ((float) Math.atan2(y, x)));
        for (int i = 0; i < 7; i++) graphics.fill(i - 3, -(7 - i) / 2, i - 2, (7 - i) / 2 + 1, colour);
        pose.popPose();
    }

    static int drawBossBar(GuiGraphics graphics, Minecraft mc, MegaFightNet.State state) {
        return drawBossBar(graphics, mc, state.boss().name(), state.boss().maxHp() <= 0 ? 0
                : Mth.clamp(state.boss().hp() / state.boss().maxHp(), 0, 1), state.boss().phases() & 15,
                state.boss().phase() + (state.boss().phases() >> 4));
    }

    static int drawBossBar(GuiGraphics graphics, Minecraft mc, Component bossName, float hpRatio, int phaseCount, int phasesBeaten) {
        float lostRatio = updateLostHp(hpRatio);
        PoseStack pose = graphics.pose();
        pose.pushPose();
        applyBossShake(pose);
        int y = mc.font.lineHeight - 1;
        float x = (graphics.guiWidth() - 230) / 2f;
        RenderSystem.enableBlend();
        HudDrawing.drawTexture(graphics, HudDrawing.getTexture("boss_bar_back"), x, y, 230, 18, 0, 460, 36, 460);
        String name = "boss_bar_red";
        if (hpRatio > 0.5f) name = "boss_bar_green";
        else if (hpRatio > 0.2f) name = "boss_bar_yellow";
        ResourceLocation fill = HudDrawing.getTexture(name);
        int width = hpRatio <= 0 ? 0 : Math.max(2, Math.round(BOSS_FILL_WIDTH * hpRatio));
        float fillX = x + 25, fillY = y + 7;
        if (width > 0) {
            int glowColour = 0xF27070;
            if (hpRatio > 0.5f) glowColour = 0x6CF29A;
            else if (hpRatio > 0.2f) glowColour = 0xF2D46C;
            HudDrawing.drawGlow(graphics, fill, fillX, fillY, width / 2f, BOSS_FILL_HEIGHT / 2f, width, BOSS_FILL_HEIGHT, BOSS_FILL_WIDTH,
                    glowColour, BAR_GLOW_ALPHAS);
            HudDrawing.drawTexture(graphics, fill, fillX, fillY, width / 2f, BOSS_FILL_HEIGHT / 2f, 0, width, BOSS_FILL_HEIGHT,
                    BOSS_FILL_WIDTH);
        }

        float lostWidth = BOSS_FILL_WIDTH * lostRatio - width;
        if (lostRatio > hpRatio && lostWidth > 0) {
            pose.pushPose();
            pose.translate(fillX + width / 2f, fillY, 0);
            pose.scale(lostWidth / 2f, BOSS_FILL_HEIGHT / 2f, 1f);
            graphics.fill(0, 0, 1, 1, 0xFFCE5B4E);
            pose.popPose();
        }

        HudDrawing.drawGlowingText(graphics, mc.font, bossName, graphics.guiWidth() / 2f - mc.font.width(bossName) / 2f, BOSS_NAME_Y,
                0xFFFFFF, 0xFFB8F0);
        int pipY = y + 19;
        int pipX = graphics.guiWidth() / 2 - (phaseCount * PIP_SIZE + (phaseCount - 1) * PIP_SIZE) / 2;
        for (int i = 0; i < phaseCount; i++) {
            int pipLeft = pipX + i * 2 * PIP_SIZE;
            int colour = i < phaseCount - phasesBeaten ? 0xFFF4F0FF : 0x80302838;
            graphics.fill(pipLeft, pipY + 1, pipLeft + PIP_SIZE, pipY + PIP_SIZE - 1, colour);
            graphics.fill(pipLeft + 1, pipY, pipLeft + PIP_SIZE - 1, pipY + PIP_SIZE, colour);
        }
        pose.popPose();
        return pipY + (phaseCount > 0 ? PIP_SIZE : 0);
    }

    private static float updateLostHp(float hpRatio) {
        long now = Util.getMillis();
        if (hpRatio < lastBossRatio - 1.0E-4f) {
            lostFrom = lostTo;
            bossHurtAt = now;
            if (now - bossShakeAt > SHAKE_FRAME_MS * (SHAKE_OFFSETS.length - 1)) bossShakeAt = now;
        }
        lastBossRatio = hpRatio;
        return lostTo = Math.max(hpRatio, Mth.lerp(Mth.clamp((now - bossHurtAt - 180) / 130f, 0, 1), lostFrom, hpRatio));
    }

    private static void applyBossShake(PoseStack pose) {
        float frame = (Util.getMillis() - bossShakeAt) / SHAKE_FRAME_MS;
        int index = (int) frame;
        if (frame < 0 || index >= SHAKE_OFFSETS.length - 1) return;
        pose.translate(Mth.lerp(frame - index, SHAKE_OFFSETS[index][0], SHAKE_OFFSETS[index + 1][0]) * SHAKE_SCALE,
                Math.max(1 - BOSS_NAME_Y, Mth.lerp(frame - index, SHAKE_OFFSETS[index][1], SHAKE_OFFSETS[index + 1][1]) * SHAKE_SCALE), 0);
    }
}
