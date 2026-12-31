package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.client.gui.battle.BattleOverlay;
import com.cobblemon.mod.common.client.render.models.blockbench.FloatingState;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.Util;
import net.minecraft.client.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.*;

final class MegaFightHud {
    private static final Matrix4f VIEW_MATRIX = new Matrix4f();
    private static final Matrix4f PROJECTION_MATRIX = new Matrix4f();

    static final long SHAKE_MS = 320;

    static final int GAUGE_SIZE = 72;

    static final int LEFT_MARGIN = 12;
    static final int PARTY_ROW_HEIGHT = 49;
    static final Map<UUID, FloatingState> SLOT_STATES = new HashMap<>();

    private static final int TRAINER_BAR_WIDTH = 52;
    private static final int TRAINER_BAR_HEIGHT = 4;
    private static final int EMPTY_BAR = 0;
    private static final int LOST_HP = 1;
    private static final int HP = 2;
    private static final int LOW_HP = 3;
    private static final int LOCKED_HP = 4;
    private static final int FACE_SIZE = 8;
    private static final long HURT_MS = 350;
    // The status tags like burn and poison. Null when Cobblemon doesn't have one for it
    private static final String[] STATUS_TAGS = {"brn", "psn", null, "frz", null, null, null};

    private static final int REVIVE_BAR_WIDTH = 80;
    private static final int REVIVE_BAR_HEIGHT = 5;

    private static final long TAG_MS = 1500;
    private static final long TAG_FADE_MS = 300;

    private static final SideLog LOG = new SideLog(3, 4000, 16, 0, 5, 0.875f, 0.33f);
    private static final Map<Integer, Tag> TAGS = new HashMap<>();

    private MegaFightHud() {}

    static void render(GuiGraphics graphics, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        MegaFightNet.State state = MegaFightClient.state;
        if (MegaDuelClient.isBarShown() && !mc.options.hideGui) {
            MegaDuelClient.renderBar(graphics, mc);
            return;
        }
        if (!state.active() || mc.options.hideGui || mc.player == null || mc.level == null) return;

        RenderSystem.enableBlend();
        MindFlash.draw(graphics);
        float partial = delta.getGameTimeDeltaPartialTick(true);
        drawPartnerBars(graphics, mc, state, partial);
        drawMoveNameTags(graphics, mc, partial);
        int barBottom = MegaBossBar.drawBossBar(graphics, mc, state);
        LOG.draw(graphics, partial, graphics.guiHeight());
        MegaBossBar.drawBossWarning(graphics, mc, state, partial);
        drawReviveBar(graphics, mc, state);
        if (state.out()) {
            String message = "raid_den_plus.megafight.watching";
            if (state.trainer().hp() <= 0) message = "raid_den_plus.megafight.fell_watching";
            graphics.drawCenteredString(mc.font, Component.translatable(message), graphics.guiWidth() / 2, barBottom + 10, 0xFFFFFF);
        } else {
            int gaugeY = graphics.guiHeight() - 8 - GAUGE_SIZE / 2 - (PartyHud.isMoneyBottomRight() ? 24 : 0);
            MoveDiamonds.drawMegaGauge(graphics, mc.font, state, graphics.guiWidth() - 8 - GAUGE_SIZE / 2, gaugeY);
            MoveDiamonds.drawMoveDiamonds(graphics, mc.font, state, gaugeY);
            PartyHud.drawPartnerPanel(graphics, state, partial);
            PartyHud.drawPartyRow(graphics, mc.font, state, partial);
            drawTrainerBar(graphics, mc, state);
        }
        graphics.setColor(1f, 1f, 1f, 1f);
        RenderSystem.disableBlend();
    }

    private static long trainerHurtAt = Long.MIN_VALUE / 2;
    private static long trailStartedAt;
    private static long trailDrawnAt;
    private static float trailRatio = 1;
    private static float lastTrainerRatio = 1;

    static void onTrainerHurt() { trainerHurtAt = Util.getMillis(); }

    private static void drawTrainerBar(GuiGraphics graphics, Minecraft mc, MegaFightNet.State state) {
        float maxHp = Math.max(1, state.trainer().fullHp());
        float hpRatio = Mth.clamp(state.trainer().hp() / maxHp, 0, 1);
        if (hpRatio >= 1 && (state.ails() & ~TrainerStatuses.TRAPPED) == 0) return;

        int x = LEFT_MARGIN;
        if (state.partner().entity() >= 0) x = LEFT_MARGIN + BattleOverlay.TILE_WIDTH + 4;
        int y = graphics.guiHeight() - PARTY_ROW_HEIGHT - BattleOverlay.TILE_HEIGHT - FACE_SIZE - 2;
        int tagsX = x + FACE_SIZE + 3 + TRAINER_BAR_WIDTH + TRAINER_BAR_HEIGHT + 3;
        drawFace(graphics, mc.player, x, y);
        x += FACE_SIZE + 3;
        y += (FACE_SIZE - TRAINER_BAR_HEIGHT) / 2;
        long sinceHurt = Util.getMillis() - trainerHurtAt;
        float hurtFade = 1 - sinceHurt / (float) HURT_MS;
        if (sinceHurt < HURT_MS) x += Math.round(2 * Mth.sin(sinceHurt * 0.12f) * hurtFade);
        float shownTrail = updateTrail(hpRatio);
        drawTrainerStrip(graphics, EMPTY_BAR, x, y, 0, 1);
        drawTrainerStrip(graphics, LOST_HP, x, y, hpRatio, shownTrail);
        drawTrainerStrip(graphics, hpRatio > 0.3f ? HP : LOW_HP, x, y, 0, hpRatio);
        drawTrainerStrip(graphics, LOCKED_HP, x, y, Mth.clamp(state.trainer().maxHp() / maxHp, 0, 1), 1);
        if (sinceHurt < HURT_MS) {
            graphics.setColor(1f, 0.19f, 0.19f, hurtFade);
            drawTrainerStrip(graphics, LOST_HP, x, y, 0, 1);
            graphics.setColor(1f, 1f, 1f, 1f);
        }
        drawStatusTags(graphics, state.ails(), tagsX, y - (FACE_SIZE - TRAINER_BAR_HEIGHT) / 2);
    }

    private static float updateTrail(float hpRatio) {
        long now = Util.getMillis();
        if (hpRatio < lastTrainerRatio - 1.0E-4f) trailStartedAt = now;
        lastTrainerRatio = hpRatio;
        if (hpRatio >= trailRatio) trailRatio = hpRatio;
        else if (now - trailStartedAt > 450) trailRatio = Math.max(hpRatio, trailRatio - 0.6f * Math.min(100, now - trailDrawnAt) / 1000f);
        trailDrawnAt = now;
        return trailRatio;
    }

    private static void drawTrainerStrip(GuiGraphics graphics, int strip, int x, int y, float from, float to) {
        HudDrawing.drawBar(graphics, HudDrawing.getTexture("trainer_bar"), strip, 5, x, y, TRAINER_BAR_WIDTH, TRAINER_BAR_HEIGHT, from, to);
    }

    private static void drawStatusTags(GuiGraphics graphics, int statusFlags, int x, int y) {
        for (int i = 0; i < TrainerStatuses.KIND_COUNT; i++) {
            if ((statusFlags & 1 << i) == 0) continue;
            // Cobblemon's tag is too long so this puts its two ends together
            if (STATUS_TAGS[i] != null) {
                ResourceLocation tag = HudDrawing.getCobblemonTexture("battle_status_" + STATUS_TAGS[i]);
                graphics.blit(tag, x, y, 12, 0, 10, 7, 74, 7);
                graphics.blit(tag, x + 10, y, 52, 0, 10, 7, 74, 7);
            }
            graphics.blit(HudDrawing.getTexture("ails"), x, y, 0, i * 7, 20, 7, 20, TrainerStatuses.KIND_COUNT * 7);
            x += 21;
        }
    }

    private static void drawFace(GuiGraphics graphics, AbstractClientPlayer player, int x, int y) {
        PlayerFaceRenderer.draw(graphics, player.getSkin(), x, y, FACE_SIZE);
    }

    private static float shownReviveProgress;
    private static long reviveDrawnAt;

    private static void drawReviveBar(GuiGraphics graphics, Minecraft mc, MegaFightNet.State state) {
        MegaFightNet.Mark mark = state.marks().stream()
                .filter(candidate -> candidate.kind() == MegaFightNet.MARK_REVIVE && candidate.age() > 0)
                .max(Comparator.comparingInt(MegaFightNet.Mark::age)).orElse(null);
        long now = Util.getMillis();
        long elapsed = Math.min(100, now - reviveDrawnAt);
        reviveDrawnAt = now;
        if (mark == null || !(mc.level.getEntity(-1 - mark.id()) instanceof AbstractClientPlayer downedPlayer)) {
            shownReviveProgress = 0;
            return;
        }
        int duration = Math.max(1, mark.duration());
        float progress = mark.age() / (float) duration;
        // The server only sends this every other tick so keep it moving in between
        if (shownReviveProgress <= 0 || Math.abs(progress - shownReviveProgress) > 0.1f) shownReviveProgress = progress;
        else shownReviveProgress = Mth.approach(shownReviveProgress, progress, elapsed / 50f / duration * 1.5f);
        Component text;
        if (downedPlayer == mc.player) text = Component.translatable("raid_den_plus.megafight.revived_by");
        else text = Component.translatable("raid_den_plus.megafight.reviving", downedPlayer.getName());
        int x = graphics.guiWidth() / 2 - (REVIVE_BAR_WIDTH + REVIVE_BAR_HEIGHT - 1) / 2;
        int y = graphics.guiHeight() - 58;
        int textX = graphics.guiWidth() / 2 - (mc.font.width(text) + FACE_SIZE + 3) / 2;
        drawFace(graphics, downedPlayer, textX, y - FACE_SIZE - 4);
        graphics.drawString(mc.font, text, textX + FACE_SIZE + 3, y - FACE_SIZE - 4, 0xFFFFFF, true);
        ResourceLocation texture = HudDrawing.getTexture("revive_bar");
        HudDrawing.drawBar(graphics, texture, 0, 2, x, y, REVIVE_BAR_WIDTH, REVIVE_BAR_HEIGHT, 0, 1);
        HudDrawing.drawBar(graphics, texture, 1, 2, x, y, REVIVE_BAR_WIDTH, REVIVE_BAR_HEIGHT, 0, Mth.clamp(shownReviveProgress, 0, 1));
    }

    private record Tag(Component moveName, boolean isBoss, long shownAt) {}

    static void addLogLine(MegaFightNet.Log line) {
        LOG.add(line.text(), line.species(), line.aspects(), line.boss() ? SideLog.BOSS_COLOUR : SideLog.OUR_COLOUR);
        if (line.entity() >= 0 && !line.move().getString().isEmpty()) showMoveName(line.entity(), line.move(), line.boss());
    }

    static void showMoveName(int entityId, Component moveName, boolean isBoss) {
        long now = Util.getMillis();
        Tag oldTag = TAGS.get(entityId);
        if (oldTag != null && oldTag.moveName.getString().equals(moveName.getString()) && now - oldTag.shownAt < TAG_MS - TAG_FADE_MS) {
            return;
        }
        TAGS.put(entityId, new Tag(moveName, isBoss, now));
    }

    static void clear() {
        trailRatio = lastTrainerRatio = 1;
        MegaBossBar.lastBossRatio = MegaBossBar.lostFrom = MegaBossBar.lostTo = 1;
        MegaBossBar.bossHurtAt = MegaBossBar.bossShakeAt = 0;
        LOG.clear();
        TAGS.clear();
        SLOT_STATES.clear();
    }

    private static void drawMoveNameTags(GuiGraphics graphics, Minecraft mc, float partial) {
        long now = Util.getMillis();
        TAGS.values().removeIf(tag -> now - tag.shownAt > TAG_MS);
        TAGS.forEach((id, tag) -> {
            Entity entity = mc.level.getEntity(id);
            float[] screenPos = null;
            if (entity != null) {
                screenPos = toScreen(graphics, UserMoves.getDrawnPos(entity, partial).add(0, entity.getBbHeight() + 0.55, 0));
            }
            if (screenPos == null) return;
            long age = now - tag.shownAt;
            float popProgress = Math.min(1f, age / 140f) - 1;
            float scale = 0.6f + 0.4f * (1f + 2.2f * (float) Math.pow(popProgress, 3) + 1.2f * (float) Math.pow(popProgress, 2));
            float alpha = 1f;
            if (age > TAG_MS - TAG_FADE_MS) alpha = (TAG_MS - age) / (float) TAG_FADE_MS;
            int halfWidth = (mc.font.width(tag.moveName) + 10) / 2;
            int height = mc.font.lineHeight + 3;
            int alphaBits = Math.max(8, Math.round(alpha * 230)) << 24;
            PoseStack pose = graphics.pose();
            pose.pushPose();
            pose.translate(screenPos[0], screenPos[1], 0);
            pose.scale(scale, scale, 1f);
            graphics.fill(-halfWidth, -height, halfWidth, 0, alphaBits | (tag.isBoss ? 0xC8323C : 0x2B6FD6));
            graphics.fill(-halfWidth, -height, halfWidth, -height + 1, alphaBits | (tag.isBoss ? 0xFF8A8A : 0x8CC8FF));
            graphics.fill(-halfWidth, -1, halfWidth, 0, alphaBits | (tag.isBoss ? 0x7A1A20 : 0x163F80));
            graphics.drawCenteredString(mc.font, tag.moveName, 0, -height + 2, Math.max(8, Math.round(alpha * 255)) << 24 | 0xFFFFFF);
            pose.popPose();
        });
    }

    static void keepCamera(RenderLevelStageEvent event) {
        MegaBossBar.cameraPos = event.getCamera().getPosition();
        VIEW_MATRIX.set(event.getModelViewMatrix());
        PROJECTION_MATRIX.set(event.getProjectionMatrix());
    }

    static Vector4f toClipSpace(Vec3 pos) {
        Vector4f clip = new Vector4f((float) (pos.x - MegaBossBar.cameraPos.x), (float) (pos.y - MegaBossBar.cameraPos.y),
                (float) (pos.z - MegaBossBar.cameraPos.z), 1);
        return PROJECTION_MATRIX.transform(VIEW_MATRIX.transform(clip));
    }

    private static float @Nullable [] toScreen(GuiGraphics graphics, Vec3 pos) {
        if (MegaBossBar.cameraPos == null) return null;
        Vector4f clip = toClipSpace(pos);
        if (clip.w <= 1.0E-4f) return null;
        float x = (clip.x / clip.w + 1) / 2 * graphics.guiWidth();
        float y = (1 - clip.y / clip.w) / 2 * graphics.guiHeight();
        if (x < 0 || y < 0 || x > graphics.guiWidth() || y > graphics.guiHeight()) return null;
        return new float[]{x, y};
    }

    private static void drawPartnerBars(GuiGraphics graphics, Minecraft mc, MegaFightNet.State state, float partial) {
        for (MegaFightNet.Bar bar : state.bars()) {
            Entity entity = mc.level.getEntity(bar.entity());
            float[] screenPos = null;
            if (entity != null) {
                screenPos = toScreen(graphics, entity.getPosition(partial).add(0, entity.getBbHeight() + 0.5, 0));
            }
            if (screenPos == null) continue;
            int x = Math.round(screenPos[0]) - 15, y = Math.round(screenPos[1]);
            float hpRatio = bar.fraction();
            graphics.fill(x - 1, y - 1, x + 31, y + 4, 0xA0000000);
            int barColour = 0xFFE5483C;
            if (hpRatio > 0.5f) barColour = 0xFF4FD164;
            else if (hpRatio > 0.2f) barColour = 0xFFF2C53D;
            graphics.fill(x, y, x + Math.round(30 * hpRatio), y + 3, barColour);
        }
    }
}
