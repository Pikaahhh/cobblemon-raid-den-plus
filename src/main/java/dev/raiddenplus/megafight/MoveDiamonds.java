package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.api.moves.MoveTemplate;
import com.cobblemon.mod.common.api.moves.Moves;
import com.cobblemon.mod.common.api.types.ElementalType;
import com.cobblemon.mod.common.api.types.ElementalTypes;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.*;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

import java.util.*;

// The four moves and the Mega gauge
final class MoveDiamonds {
    private static final int DIAMOND_SIZE = 23;
    private static final int DIAMOND_TEXTURE_SIZE = 46;
    private static final int MAX_NAME_WIDTH = 74;
    private static final int NAME_GAP = 3;
    private static final int[][] DIAMOND_OFFSETS = {{0, -1}, {-1, 0}, {1, 0}, {0, 1}};
    private static final float[] DIAMOND_GLOW_ALPHAS = {0.4f, 0.2f, 0.08f};
    private static final long POP_MS = 180;
    private static final long FLASH_MS = 260;
    private static final long DENIED_MESSAGE_MS = 1100;
    private static final float KEY_SCALE = 0.75f;
    private static final float CANT_USE_SCALE = 0.6f;
    // Same order as the DENIED constants in MegaFightNet
    private static final String[] DENIED_REASONS = {"cant", "cooldown", "far", "stopped", "none", "lost", "safe"};
    private static final long[] PRESSED_AT = new long[4];
    private static final long[] DENIED_AT = new long[4];
    private static long lastDeniedAt;
    private static int deniedReason;
    private static final int GAUGE_STEPS = 16;
    private static final int MOUSE_WIDTH = 9;
    private static final int MOUSE_HEIGHT = 11;
    private static final int KEY_EDGE_COLOUR = 0xFF3A2640;

    private MoveDiamonds() {}

    static void onMovePressed(int slot) { if (slot >= 0 && slot < 4) PRESSED_AT[slot] = Util.getMillis(); }

    static void onMoveDenied(int slot, int reason) {
        lastDeniedAt = Util.getMillis();
        MoveDiamonds.deniedReason = reason;
        if (slot >= 0 && slot < 4) DENIED_AT[slot] = lastDeniedAt;
    }

    static float getShakeOffset(long elapsed) {
        if (elapsed < MegaFightHud.SHAKE_MS) return 2.5f * Mth.sin(elapsed * 0.09f) * (1 - elapsed / (float) MegaFightHud.SHAKE_MS);
        return 0;
    }

    static void drawMoveDiamonds(GuiGraphics graphics, Font font, MegaFightNet.State state, int gaugeY) {
        long now = Util.getMillis();
        float spacing = DIAMOND_SIZE / 2f + 1;
        float centreX = graphics.guiWidth() - 6 - MAX_NAME_WIDTH - NAME_GAP - DIAMOND_SIZE / 2f - spacing;
        float centreY = gaugeY - 9;
        long deniedFor = now - lastDeniedAt;
        if (deniedFor < DENIED_MESSAGE_MS && deniedReason >= 0 && deniedReason < DENIED_REASONS.length) {
            Component message = Component.translatable("raid_den_plus.megafight.denied." + DENIED_REASONS[deniedReason]);
            int alpha = Math.max(8, Math.round(255 * Math.min(1, (DENIED_MESSAGE_MS - deniedFor) / 250f)));
            int width = font.width(message);
            graphics.drawString(font, message, Math.round(Math.min(centreX - width / 2f, graphics.guiWidth() - 4 - width)),
                    Math.round(centreY - spacing - DIAMOND_SIZE / 2f - font.lineHeight * 2.4f), alpha << 24 | 0xFF8080, true);
        }

        for (int i = 0; i < Math.min(4, state.moves().size()); i++) {
            drawMoveDiamond(graphics, font, state, i, centreX + DIAMOND_OFFSETS[i][0] * spacing,
                    centreY + DIAMOND_OFFSETS[i][1] * spacing, now);
        }
    }

    private static void drawMoveDiamond(GuiGraphics graphics, Font font, MegaFightNet.State state, int index, float x, float y, long now) {
        MegaFightNet.Slot slot = state.moves().get(index);
        long sinceDenied = now - DENIED_AT[index];
        long sincePressed = now - PRESSED_AT[index];
        x += getShakeOffset(sinceDenied);
        float popProgress = sincePressed / (float) POP_MS;
        float popScale = 1;
        if (sincePressed < POP_MS) popScale = 1 + 0.3f * Mth.sin(popProgress * Mth.PI) * (1 - popProgress * 0.3f);
        float halfSize = DIAMOND_SIZE * popScale / 2f;
        boolean empty = slot.move().isEmpty();
        boolean usable = !empty && slot.usable();
        boolean ready = usable && slot.cooldown() <= 0 && !state.partner().busy() && state.partner().entity() >= 0;
        boolean onCooldown = usable && slot.cooldown() > 0;
        boolean isQueued = usable && state.partner().queued() == index;
        MoveTemplate move = null;
        if (!empty) move = Moves.getByName(slot.move());
        ElementalType type = null;
        if (usable) type = getMoveType(slot.type(), move);
        ResourceLocation texture = HudDrawing.getTexture(type != null ? "diamond_" + type.getName().toLowerCase(Locale.ROOT)
                : "diamond_empty");
        if (ready && type != null) {
            HudDrawing.drawGlow(graphics, texture, x - halfSize, y - halfSize, halfSize * 2, halfSize * 2, DIAMOND_TEXTURE_SIZE,
                    DIAMOND_TEXTURE_SIZE, DIAMOND_TEXTURE_SIZE, type.getHue(), DIAMOND_GLOW_ALPHAS);
        }

        float brightness = 1f;
        if (empty) brightness = 0.45f;
        else if (usable && !ready && !isQueued) brightness = 0.55f;
        graphics.setColor(brightness, brightness, brightness, empty ? 0.6f : 1f);
        drawDiamond(graphics, texture, x, y, halfSize);
        graphics.setColor(1f, 1f, 1f, 1f);
        if (onCooldown && slot.cooldownMax() > 0) {
            drawCooldown(graphics, Math.round(x), Math.round(y), Math.round(halfSize),
                    Mth.clamp(slot.cooldown() / slot.cooldownMax(), 0, 1), halfSize - 1);
        }

        float flash = 0;
        if (sincePressed < FLASH_MS) flash = 1 - sincePressed / (float) FLASH_MS;
        else if (isQueued) flash = 0.45f + 0.3f * Mth.sin(now / 420f * Mth.TWO_PI);
        float deniedFlash = 0;
        if (sinceDenied < FLASH_MS) deniedFlash = 1 - sinceDenied / (float) FLASH_MS;
        if (flash > 0 || deniedFlash > 0) {
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
            if (flash > 0) {
                graphics.setColor(1f, 1f, 1f, flash * 0.7f);
                drawDiamond(graphics, texture, x, y, halfSize);
            }
            float strongest = Math.max(flash, deniedFlash);
            float greenAndBlue = deniedFlash > flash ? 0.25f : 1f;
            graphics.setColor(1f, greenAndBlue, greenAndBlue, strongest);
            drawDiamond(graphics, HudDrawing.getTexture("diamond_flash"), x, y, halfSize + 2 * strongest);
            graphics.setColor(1f, 1f, 1f, 1f);
            RenderSystem.defaultBlendFunc();
        }

        if (empty) return;
        KeyMapping key = MegaFightClient.MOVE_KEYS[index];
        if (!onCooldown && getMouseButton(key) >= 0) {
            drawMouse(graphics, x - MOUSE_WIDTH / 2f, y - MOUSE_HEIGHT / 2f, getMouseButton(key));
        } else {
            Component label;
            if (onCooldown) label = HudDrawing.formatSeconds(slot.cooldown()).withStyle(ChatFormatting.RED);
            else label = getKeyName(key);
            float scale = Math.min(KEY_SCALE, 15 / (float) Math.max(1, font.width(label)));
            HudDrawing.drawText(graphics, font, label, x, y - font.lineHeight * scale / 2f + 0.5f, scale, -font.width(label) / 2,
                    0xFFFFFF, true);
        }
        drawMoveName(graphics, font, state.partner().isMega(), index, x, y, getMoveName(slot.move()), usable, ready || isQueued);
    }

    static Component getMoveName(String id) {
        MoveTemplate move = Moves.getByName(id);
        if (move != null) return move.getDisplayName();
        return Component.translatable("cobblemon.move." + id);
    }

    private static void drawMoveName(GuiGraphics graphics, Font font, boolean isMega, int index, float x, float y, Component name,
            boolean usable, boolean isLit) {
        float width = font.width(isMega ? name.copy().append(" +") : name);
        float scale = Math.min(0.875f, MAX_NAME_WIDTH / Math.max(1f, width));
        float scaledWidth = width * scale, scaledHeight = (font.lineHeight - 1) * scale;
        float halfDiamond = DIAMOND_SIZE / 2f;
        float nameX;
        if (index == 1) nameX = x - halfDiamond - NAME_GAP - scaledWidth;
        else if (index == 2) nameX = x + halfDiamond + NAME_GAP;
        else nameX = x - scaledWidth / 2f;
        float nameY;
        if (index == 0) nameY = y - halfDiamond - 2 - scaledHeight;
        else if (index == 3) nameY = y + halfDiamond + 2;
        else nameY = y - scaledHeight / 2f;
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(nameX, nameY, 0);
        pose.scale(scale, scale, 1f);
        int textColour = 0xB8B8B8;
        if (!usable) textColour = 0x8A8A8A;
        else if (isLit) textColour = 0xFFFFFF;
        graphics.drawString(font, name, 0, 0, textColour, true);
        if (isMega) {
            int plusX = (int) width - font.width("+");
            if (isLit) HudDrawing.drawGlowingText(graphics, font, Component.literal("+"), plusX, 0, 0xFF9CE6, 0xFF3FC4);
            else graphics.drawString(font, "+", plusX, 0, 0xA8648F, true);
        }

        pose.popPose();
        if (usable) return;
        HudDrawing.drawText(graphics, font, Component.translatable("raid_den_plus.megafight.cant_use"), nameX,
                index == 0 ? nameY - font.lineHeight * CANT_USE_SCALE : nameY + font.lineHeight * scale, CANT_USE_SCALE, 0, 0xFFD0D0, true);
    }

    private static @Nullable ElementalType getMoveType(int index, @Nullable MoveTemplate move) {
        ElementalType type = null;
        if (index >= 0 && index < ZaDamage.TYPES.length) type = ElementalTypes.get(ZaDamage.TYPES[index]);
        if (type != null || move == null) return type;
        return move.getElementalType();
    }

    private static void drawDiamond(GuiGraphics graphics, ResourceLocation texture, float x, float y, float halfSize) {
        HudDrawing.drawTexture(graphics, texture, x - halfSize, y - halfSize, halfSize * 2, halfSize * 2, 0, DIAMOND_TEXTURE_SIZE,
                DIAMOND_TEXTURE_SIZE, DIAMOND_TEXTURE_SIZE);
    }

    static void drawCooldown(GuiGraphics graphics, int x, int y, int halfSize, float fractionLeft, float maxDistance) {
        if (fractionLeft <= 0) return;
        for (int row = -halfSize; row < halfSize; row++) {
            int startCol = -halfSize;
            for (int col = -halfSize; col <= halfSize; col++) {
                if (col < halfSize && Math.abs(col + 0.5) + Math.abs(row + 0.5) <= maxDistance) {
                    double angle = Math.atan2(col + 0.5, -(row + 0.5));
                    if ((angle < 0 ? angle + Math.PI * 2 : angle) <= fractionLeft * Math.PI * 2) continue;
                }
                if (col > startCol) graphics.fill(x + startCol, y + row, x + col, y + row + 1, 0xA0000000);
                startCol = col + 1;
            }
        }
    }

    static void drawMegaGauge(GuiGraphics graphics, Font font, MegaFightNet.State state, int x, int y) {
        float steps = Mth.clamp(state.partner().mega(), 0, 100) / 100f * GAUGE_STEPS;
        // The Mega gauge drains while Mega Evolved and gets rounded up or it looks empty too early
        int filled = Mth.clamp((int) (state.partner().isMega() ? Math.ceil(steps - 1.0E-3f) : Math.floor(steps + 1.0E-3f)), 0, GAUGE_STEPS);
        RenderSystem.enableBlend();
        drawGaugeCell(graphics, x, y, 0);
        if (!state.partner().isMega() && !state.partner().canMega()) graphics.setColor(0.8f, 0.62f, 0.78f, 0.45f);
        drawGaugeCell(graphics, x, y, 1);
        graphics.setColor(1f, 1f, 1f, 1f);
        if (filled > 0) drawGaugeCell(graphics, x, y, 1 + filled);
        if (!state.partner().isMega() && state.partner().canMega()) {
            drawMegaKey(graphics, font, x + MegaFightHud.GAUGE_SIZE / 4, y + MegaFightHud.GAUGE_SIZE / 2 + 1);
        }
    }

    private static void drawGaugeCell(GuiGraphics graphics, int x, int y, int cell) {
        HudDrawing.drawTexture(graphics, HudDrawing.getTexture("mega_gauge"), x, y, MegaFightHud.GAUGE_SIZE / 2f,
                MegaFightHud.GAUGE_SIZE / 2f, cell * MegaFightHud.GAUGE_SIZE, MegaFightHud.GAUGE_SIZE, MegaFightHud.GAUGE_SIZE,
                MegaFightHud.GAUGE_SIZE * (2 + GAUGE_STEPS));
    }

    private static void drawMegaKey(GuiGraphics graphics, Font font, int x, int bottom) {
        KeyMapping key = MegaFightClient.megaKey;
        if (key.isUnbound()) return;
        if (getMouseButton(key) >= 0) {
            drawMouse(graphics, x - MOUSE_WIDTH / 2f, bottom - MOUSE_HEIGHT, getMouseButton(key));
            return;
        }
        Component name = getKeyName(key);
        float scale = Math.min(KEY_SCALE, (MegaFightHud.GAUGE_SIZE / 2f - 4) / Math.max(1f, font.width(name)));
        float width = font.width(name) * scale;
        int halfWidth = Math.max(5, Math.round(width / 2) + 2);
        graphics.fill(x - halfWidth + 1, bottom - 10, x + halfWidth - 1, bottom, KEY_EDGE_COLOUR);
        graphics.fill(x - halfWidth, bottom - 9, x + halfWidth, bottom - 1, KEY_EDGE_COLOUR);
        graphics.fill(x - halfWidth + 1, bottom - 9, x + halfWidth - 1, bottom - 2, 0xFFF4ECF4);
        HudDrawing.drawText(graphics, font, name, x - width / 2f + 0.5f, bottom - 5.5f - (font.lineHeight - 2) * scale / 2f, scale, 0,
                KEY_EDGE_COLOUR, false);
    }

    private static int getMouseButton(KeyMapping keyMapping) {
        InputConstants.Key key = KeyBindingHelper.getBoundKeyOf(keyMapping);
        if (key.getType() == InputConstants.Type.MOUSE && key.getValue() <= 2) return key.getValue();
        return -1;
    }

    private static void drawMouse(GuiGraphics graphics, float x, float y, int button) {
        RenderSystem.enableBlend();
        HudDrawing.drawTexture(graphics, HudDrawing.getTexture("mouse"), x, y, MOUSE_WIDTH, MOUSE_HEIGHT, button * MOUSE_WIDTH, MOUSE_WIDTH,
                MOUSE_HEIGHT, MOUSE_WIDTH * 3);
    }

    private static Component getKeyName(KeyMapping keyMapping) {
        if (keyMapping.isUnbound()) return Component.empty();
        String shortKey = "raid_den_plus.key_short." + KeyBindingHelper.getBoundKeyOf(keyMapping).getName();
        if (I18n.exists(shortKey)) return Component.translatable(shortKey);
        return keyMapping.getTranslatedKeyMessage();
    }
}
