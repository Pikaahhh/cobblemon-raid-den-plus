package dev.raiddenplus.compat;

import com.mojang.blaze3d.vertex.BufferBuilder;
import dev.raiddenplus.LeftWorld;
import dev.raiddenplus.RaidDenPlus;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

public final class SvRaidShieldClient {
    private static final ResourceLocation OPAL_TEXTURE = RaidDenPlus.id("textures/sv_shield/opal.png");
    private static final int OPAL_WIDTH = 64;
    private static final int OPAL_HEIGHT = 16;
    private static final String[] CAP_PIXELS = {"...##", "..##.", "..##.", ".##..", ".##..", "##...", "###..", "##...", ".##..", ".##..",
            "..##.", "..##.", "...##"};
    // The sound for everything the shield does, in the same order as the FX_ numbers in SvRaidShield
    private static final String[] EFFECT_SOUNDS = {"raid_shield_up", "raid_shield_hit_ui", "raid_shield_hit_last_ui", "raid_shield_break",
            "raid_boss_action_1", "raid_boss_action_2", "raid_boss_action_3",
            "tera_orb_full"};
    private static final int CAP_TOP_COLOUR = 0x2FE0D8;
    private static final int CAP_MIDDLE_COLOUR = 0xF0FFFF;
    private static final int CAP_BOTTOM_COLOUR = 0xE0E8B8;
    private static final float EASE_SPEED = 6f;
    private static final float FLASH_SECONDS = 0.5f;

    record ActiveShield(int kind, int bossId, long startedAt) {
        double getSeconds() { return (System.nanoTime() - startedAt) / 1e9; }
    }

    private static @Nullable SvRaidShield.State state;
    private static @Nullable ActiveShield currentEffect;
    private static long hitAt;
    private static long lastDrawAt;
    private static long raisedAt;
    private static float shieldShown;
    private static float visibility;

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(SvRaidShield.State.TYPE, (payload, context) -> {
            SvRaidShield.State last = state;
            if (last != null && payload.shieldLeft() > 0 && payload.shieldLeft() < last.shieldLeft() - 1e-5f) hitAt = System.nanoTime();
            state = payload.maxOrbCharge() > 0 ? payload : null;
        });
        ClientPlayNetworking.registerGlobalReceiver(SvRaidShield.Fx.TYPE, (payload, context) -> onEffect(payload));
        LeftWorld.onLeave(() -> {
            state = null;
            currentEffect = null;
            visibility = 0;
        });
        RaidRender.addCollector(false, SvRaidShieldRenderer::submit);
    }

    private static void onEffect(SvRaidShield.Fx payload) {
        int kind = payload.kind();
        if (kind >= 0 && kind < EFFECT_SOUNDS.length) SvRaidIntroClient.playRaidSound(EFFECT_SOUNDS[kind]);
        switch (kind) {
            case SvRaidShield.FX_HIT, SvRaidShield.FX_HIT_LAST -> hitAt = System.nanoTime();
            case SvRaidShield.FX_ORB_FULL -> {
            }
            case SvRaidShield.FX_STOP -> currentEffect = null;
            default -> currentEffect = new ActiveShield(kind, payload.bossId(), System.nanoTime());
        }
        if (kind == SvRaidShield.FX_RAISE) {
            raisedAt = currentEffect.startedAt();
            SvRaidShieldSize.resetSphere(findEntity(payload.bossId()));
        }
    }

    static @Nullable ActiveShield getCurrentEffect() { return currentEffect; }

    static @Nullable Entity getShieldedBoss() {
        if (state == null || state.shieldLeft() <= 0) return null;
        return findEntity(state.bossId());
    }

    static boolean isShieldBoss(int id) {
        return state != null && state.bossId() == id || currentEffect != null && currentEffect.bossId() == id;
    }

    static @Nullable Entity findEntity(int id) {
        Minecraft mc = Minecraft.getInstance();
        Entity entity;
        if (mc.level == null || id < 0) entity = null;
        else entity = mc.level.getEntity(id);
        if (entity == null || entity.isRemoved()) return null;
        return entity;
    }

    static long getLastHitTime() { return hitAt; }

    static double getHitFlash() {
        if (hitAt == 0) return 0;
        return Math.max(0, 1 - (System.nanoTime() - hitAt) / 1e9 / 0.35);
    }

    static void draw(GuiGraphics graphics, int x, int y, int width, int height, float hp, int[] rowInsets, float a) {
        long now = System.nanoTime();
        float seconds = 0;
        if (lastDrawAt != 0) seconds = (float) Math.min(0.1, (now - lastDrawAt) / 1e9);
        lastDrawAt = now;
        if (SvRaidDensClient.isMax()) {
            drawMaxBarrier(graphics, x, y + height + 1, width, state, a);
            return;
        }
        float shieldLeft = 0;
        if (state != null) shieldLeft = state.shieldLeft();
        visibility = Mth.clamp(visibility + (shieldLeft > 0 ? seconds : -seconds) * 4, 0f, 1f);
        if (visibility <= 0.01f) shieldShown = shieldLeft;
        else shieldShown += (shieldLeft - shieldShown) * Math.min(1, seconds * EASE_SPEED);
        if (visibility > 0.01f) drawShield(graphics, x, y, width, height, hp, rowInsets, a * visibility);
    }

    static int drawSwordBarrier(GuiGraphics graphics, int centreX, int centreY, double screenScale, float a) {
        int barriersLeft = state == null ? 0 : Math.round(state.shieldLeft());
        if (barriersLeft <= 0) return centreY;
        int pieceWidth = Math.max(5, (int) Math.round(52 * screenScale));
        int pieceHeight = Math.max(3, (int) Math.round(16 * screenScale));
        int pieceSpacing = Math.max(pieceWidth + 2, (int) Math.round(60 * screenScale));
        int slant = Math.max(1, (int) Math.round(6 * screenScale));
        int x0 = centreX - ((barriersLeft - 1) * pieceSpacing + pieceWidth) / 2;
        int y = centreY - pieceHeight / 2;
        int colour = withAlpha(a, mixColours(0xFF007B, 0xFFFFFF, (float) getHitFlash()));
        for (int i = 0; i < barriersLeft; i++) {
            SvRaidHudClient.drawSlanted(graphics, x0 + i * pieceSpacing, y, pieceWidth, pieceHeight, slant, 1f, colour);
        }
        return y + pieceHeight;
    }

    private static void drawMaxBarrier(GuiGraphics graphics, int x, int y, int width, SvRaidShield.State state, float a) {
        // Shows how many barriers a Max boss has left, in the spot where the orb goes in Tera raids
        int maxBarriers;
        int barriersLeft;
        if (state == null) {
            maxBarriers = 0;
            barriersLeft = 0;
        } else {
            maxBarriers = state.orbCharge();
            barriersLeft = Math.round(state.shieldLeft());
        }

        if (barriersLeft <= 0 || maxBarriers <= 0) return;

        int pieceWidth = Math.min(16, (width - 8) / maxBarriers);
        int x0 = x + (width - pieceWidth * maxBarriers + 1) / 2;
        float hitFlash = (float) getHitFlash();
        graphics.drawManaged(() -> {
            for (int i = 0; i < maxBarriers; i++) {
                int pieceX = x0 + i * pieceWidth;
                graphics.fill(pieceX, y, pieceX + pieceWidth - 1, y + 4, withAlpha(a, 0x2A0E2C));
                if (i >= barriersLeft) continue;
                graphics.fill(pieceX + 1, y + 1, pieceX + pieceWidth - 2, y + 3, withAlpha(a, mixColours(0xFF3C96, 0xFFFFFF, hitFlash)));
                graphics.fill(pieceX + 1, y + 1, pieceX + pieceWidth - 2, y + 2, withAlpha(a, mixColours(0xFF9CD2, 0xFFFFFF, hitFlash)));
            }
        });
    }

    private static void drawShield(GuiGraphics graphics, int x, int y, int width, int height, float hp, int[] rowInsets, float a) {
        int hpEnd = Math.round(Mth.clamp(hp, 0f, 1f) * width);
        int shieldStart = Math.max(0, Math.round((hp - shieldShown) * width));
        if (hpEnd > shieldStart) {
            BufferBuilder quads = RaidGui.begin();
            for (int row = 0; row < height; row++) {
                int startColumn = Math.max(shieldStart, rowInsets[row]);
                int endColumn = Math.min(hpEnd, width - rowInsets[row]);
                for (int column = startColumn; column < endColumn; column += OPAL_WIDTH) {
                    RaidGui.addQuad(graphics, quads, x + column, y + row, 0, (row + 3) % OPAL_HEIGHT,
                            Math.min(OPAL_WIDTH, endColumn - column), 1, OPAL_WIDTH, OPAL_HEIGHT);
                }
            }
            RaidGui.draw(quads, OPAL_TEXTURE, withAlpha(a * 0.6f, 0xFFFFFF));
        }
        graphics.drawManaged(() -> drawShieldFills(graphics, x, y, width, height, hpEnd, shieldStart, rowInsets, a));
    }

    private static void drawShieldFills(GuiGraphics graphics, int x, int y, int width, int height, int hpEnd, int shieldStart,
            int[] rowInsets, float a) {
        if (hpEnd > shieldStart) {
            for (int row = 0; row < Math.min(2, height); row++) {
                int startColumn = Math.max(shieldStart, rowInsets[row]);
                int endColumn = Math.min(hpEnd, width - rowInsets[row]);
                if (endColumn > startColumn) {
                    graphics.fill(x + startColumn, y + row, x + endColumn, y + row + 1, withAlpha(a * (row == 0 ? 0.7f : 0.4f), 0xFFFFFF));
                }
            }
            graphics.fill(x + shieldStart, y - 2, x + shieldStart + 1, y + height + 2, withAlpha(a, 0xFFFFFF));
            float flash = Math.max((float) Math.max(0, 1 - (System.nanoTime() - raisedAt) / 1e9 / FLASH_SECONDS),
                    (float) getHitFlash() * 0.6f);
            if (flash > 0) {
                for (int row = 0; row < height; row++) {
                    graphics.fill(x + Math.max(shieldStart, rowInsets[row]), y + row, x + Math.min(hpEnd, width - rowInsets[row]),
                            y + row + 1, withAlpha(a * flash, 0xFFFFFF));
                }
            }
        }

        int top = y + height / 2 - CAP_PIXELS.length / 2;
        int capWidth = CAP_PIXELS[0].length();
        for (int row = 0; row < CAP_PIXELS.length; row++) {
            float t = row / (float) (CAP_PIXELS.length - 1);
            int rgb;
            if (t < 0.5f) rgb = mixColours(CAP_TOP_COLOUR, CAP_MIDDLE_COLOUR, t * 2);
            else rgb = mixColours(CAP_MIDDLE_COLOUR, CAP_BOTTOM_COLOUR, t * 2 - 1);
            for (int column = 0; column < capWidth; column++) {
                if (CAP_PIXELS[row].charAt(column) != '#') continue;
                for (int pixelX : new int[]{x - 1 - capWidth + column, x + width + capWidth - column}) {
                    graphics.fill(pixelX, top + row, pixelX + 1, top + row + 1, withAlpha(a, rgb));
                }
            }
        }
    }

    private static int withAlpha(float a, int rgb) {
        return Mth.clamp(Math.round(a * 255f), 0, 255) << 24 | rgb;
    }

    static int mixColours(int from, int to, float t) {
        int red = Math.round((from >> 16 & 255) + ((to >> 16 & 255) - (from >> 16 & 255)) * t);
        int green = Math.round((from >> 8 & 255) + ((to >> 8 & 255) - (from >> 8 & 255)) * t);
        int blue = Math.round((from & 255) + ((to & 255) - (from & 255)) * t);
        return red << 16 | green << 8 | blue;
    }
}
