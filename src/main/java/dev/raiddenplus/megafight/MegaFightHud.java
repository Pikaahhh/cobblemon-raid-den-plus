package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.api.moves.MoveTemplate;
import com.cobblemon.mod.common.api.moves.Moves;
import com.cobblemon.mod.common.api.pokedex.PokedexEntryProgress;
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.api.pokemon.status.Statuses;
import com.cobblemon.mod.common.api.types.ElementalType;
import com.cobblemon.mod.common.api.types.ElementalTypes;
import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.CobblemonResources;
import com.cobblemon.mod.common.client.gui.battle.BattleOverlay;
import com.cobblemon.mod.common.client.render.models.blockbench.FloatingState;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.storage.ClientParty;
import com.cobblemon.mod.common.pokemon.Gender;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.Species;
import com.cobblemon.mod.common.pokemon.status.PersistentStatus;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.raiddenplus.RaidDenPlus;
import kotlin.Triple;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector4f;

import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static com.cobblemon.mod.common.api.gui.GuiUtilsKt.drawPosablePortrait;

/** The Mega fight's HUD, from what the server last sent. */
final class MegaFightHud {
    private static final int DIAMOND = 23;
    private static final int DIAMOND_TEX = 46;
    private static final int DIAMOND_GAP = 1;
    private static final int DIAMOND_ABOVE_GAUGE = 9;
    private static final int NAME_ROOM = 74;
    private static final int NAME_GAP_PX = 3;
    private static final int NAME_EDGE = 6;
    private static final int SWEEP_RGB = 0xA0000000;
    private static final float NAME_SCALE = 0.875f;
    private static final float KEY_SCALE = 0.75f;
    private static final float COOLING_SHADE = 0.55f;
    private static final float DIAMOND_POP = 0.3f;
    private static final float FLASH_FILL = 0.7f;
    private static final float FLASH_GROW = 2f;
    private static final float SHAKE_PX = 2.5f;
    private static final float SHAKE_SPEED = 0.09f;
    private static final float[] DIAMOND_GLOW_ALPHAS = {0.4f, 0.2f, 0.08f};
    private static final long POP_MS = 180;
    private static final long FLASH_MS = 260;
    private static final long SHAKE_MS = 320;
    private static final int MARGIN = 8;
    private static final int MONEY_CLEARANCE = 24;
    private static final int GAUGE_SIZE = 72;
    private static final int CELL_BASE = 0;
    private static final int CELL_SYMBOL = 1;
    private static final int CELL_FILL = 2;
    private static final int GAUGE_STEPS = 16;
    private static final int GAUGE_CELLS = CELL_FILL + GAUGE_STEPS;
    private static final int KEY_ROOM = 15;
    private static final int KEY_CAP = 0xFFF4ECF4;
    private static final int KEY_EDGE = 0xFF3A2640;
    private static final float SYMBOL_DIM = 0.45f;
    private static final float HALO_STEP = 0.5f;
    private static final float[] HALO_ALPHAS = {0.45f, 0.24f, 0.10f};
    private static final float[] BAR_GLOW_ALPHAS = {0.45f, 0.22f, 0.10f};
    private static final int BOSS_NAME_GLOW = 0xFFB8F0;
    private static final int PLUS_RGB = 0xFF9CE6;
    private static final int PLUS_GLOW = 0xFF3FC4;
    private static final int PLUS_DIM = 0xA8648F;
    private static final int BOSS_NAME_TUCK = 5;
    private static final int BOSS_BACK_WIDTH = 460;
    private static final int BOSS_BACK_HEIGHT = 36;
    private static final int BOSS_FILL_WIDTH = 360;
    private static final int BOSS_FILL_HEIGHT = 8;
    private static final int BOSS_FILL_X = 50;
    private static final int BOSS_FILL_Y = 14;
    private static final int BOSS_TOP = 3;
    private static final int TILE_INSET_X = 12;
    private static final int TILE_INSET_Y = 10;
    private static final float[] PLAYER_HUE = {0x29 / 255f, 0x93 / 255f, 0xF9 / 255f};
    private static final int OVER_WIDTH = 30;
    private static final int OVER_HEIGHT = 3;
    private static final float SLOT_SECONDS_SCALE = 0.75f;
    private static final int SLOT = 20;
    private static final int SLOT_GAP = 3;
    private static final int ROW_SPACE = 39;
    private static final int LEVEL_BELOW = 2;
    private static final int ARROW_BELOW = 10;
    private static final float LEVEL_SCALE = 0.75f;
    private static final float ARROW_SPEED = 18f;
    private static final int SLOT_EDGE = 0x2F2F2F;
    private static final int SLOT_WINDOW = 0x3B3B3F;
    private static final int BEVEL_LIGHT = 0x9C9C9C;
    private static final int BEVEL_DARK = 0x6A6A6A;
    private static final int OUT_LIGHT = 0xF2F2F2;
    private static final int OUT_DARK = 0xB4B4B4;
    private static final int FAINTED_LIGHT = 0xD25050;
    private static final int FAINTED_DARK = 0x9E3030;
    private static float arrowAt = -1;
    private static long arrowDrawn;
    private static final ResourceLocation ARROW_UP = cobblemon("textures/gui/battle/arrow_pointer_up.png");
    private static final int LOG_LINES = 3;
    private static final int LINE_HEIGHT = 16;
    private static final int LINE_GAP = 1;
    private static final int LOG_MAX_WIDTH = 176;
    private static final int LOG_MIN_WIDTH = 120;
    private static final int LOG_PAD = 5;
    private static final long LOG_MS = 4000;
    private static final long LOG_FADE_MS = 400;
    private static final long LOG_SLIDE_MS = 180;
    private static final float LOG_TOP = 0.33f;
    private static final float LOG_TEXT = 0.875f;
    private static final int LOG_STRIP = 0x14121C;
    private static final int LOG_STRIP_ALPHA = 0xB4;
    private static final int PIP_SIZE = 4;
    private static final int PIP_GAP = 4;
    private static final int PIP_BELOW = 1;
    private static final int TRAINER_W = 52;
    private static final int TRAINER_H = 4;
    private static final int FACE = 8;
    private static final int LOCKED_RGB = 0xFF241A33;
    private static final int LOCKED_LINE_RGB = 0xFF5B4380;
    private static final int LOCKED_EDGE_RGB = 0xFF9A78C8;
    private static final int TRAINER_RGB = 0xFF7FD66B;
    private static final int TRAINER_LOW_RGB = 0xFFE5483C;
    private static final int PIP_ON = 0xFFF4F0FF;
    private static final int PIP_OFF = 0x80302838;
    private static final int WARN_SIZE = 7;
    private static final int WARN_INSET = 14;
    private static final int WARN_RGB = 0xFF3B3B;
    private static final int SIDE_PLAYER = 0x2993F9;
    private static final int SIDE_BOSS = 0xE0383E;
    private static final long TRAIL_HOLD_MS = 450;
    private static final long TRAINER_FLASH_MS = 350;
    private static final float TRAIL_DRAIN = 0.6f;
    private static final float TRAINER_SHAKE = 2;
    private static final int LOST_RGB = 0xFFCE5B4E;
    private static final long LOST_HOLD_MS = 180;
    private static final long LOST_DRAIN_MS = 130;
    private static final float SHAKE_STEP = 1000 / 30f;
    private static final float SHAKE_SCALE = 0.273f;
    private static final int[][] SHAKE = {{0, 0}, {-8, 36}, {-7, 22}, {-13, -12}, {12, -26}, {4, -18}, {13, -12}, {-1, -18}, {0, 22},
            {2, 28}, {-13, 20}, {4, -2}, {0, -12}, {0, 8}, {4, -2}, {6, 2}, {2, -2}, {0, 0}};
    private static final int TRAIL_RGB = 0xE0FFF1D0;
    private static final int TRAINER_FLASH_RGB = 0xFF3030;
    private static final long TAG_MS = 1500;
    private static final long TAG_POP_MS = 140;
    private static final long TAG_FADE_MS = 300;
    private static final double TAG_ABOVE = 0.55;
    private static FloatingState portrait;
    private static String portraitKey;
    private static boolean tileFailed;
    private static final float MIN_SCALE = 0.5f;
    private static final float SCALE_STEP = 0.05f;
    private static final float CANT_SCALE = 0.6f;
    private static Vec3 cameraPos;
    private static final Matrix4f VIEW = new Matrix4f();
    private static final Matrix4f PROJECTION = new Matrix4f();
    private static Method moneyPosition;
    private static Object moneyConfig;
    private static boolean noMoney;

    private MegaFightHud() {
    }

    static void render(GuiGraphics graphics, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        MegaFightNet.State s = MegaFightClient.state;
        if (MegaDuelClient.barShown() && !mc.options.hideGui) {
            MegaDuelClient.bar(graphics, mc);
            return;
        }
        if (!s.active() || mc.options.hideGui || mc.player == null || mc.level == null) return;
        RenderSystem.enableBlend();
        MindFlash.draw(graphics);
        float partial = delta.getGameTimeDeltaPartialTick(true);
        partnerBars(graphics, mc, s, partial);
        nameTags(graphics, mc, partial);
        int barBottom = bossBar(graphics, mc, s);
        battleLog(graphics, mc, partial);
        warnings(graphics, mc, s, partial);
        reviveBar(graphics, mc, s);
        if (s.out()) {
            Component line = Component
                    .translatable(s.trainerHp() <= 0 ? "raid_den_plus.megafight.fell_watching" : "raid_den_plus.megafight.watching");
            graphics.drawCenteredString(mc.font, line, graphics.guiWidth() / 2, barBottom + 10, 0xFFFFFF);
        } else {
            int gaugeLeft = megaGauge(graphics, mc, s);
            moveDiamonds(graphics, mc, s, gaugeLeft, gaugeTop(graphics));
            partnerPanel(graphics, mc, s, partial);
            partyRow(graphics, mc, s, partial);
            trainerBar(graphics, mc, s);
        }
        graphics.setColor(1f, 1f, 1f, 1f);
        RenderSystem.disableBlend();
    }

    static void bossOnly(GuiGraphics graphics, double off) {
        Minecraft mc = Minecraft.getInstance();
        if (!MegaFightClient.state.active() || mc.player == null) return;
        graphics.pose().pushPose();
        graphics.pose().translate(0, -Math.round(off * 34), 0);
        try {
            bossBar(graphics, mc, MegaFightClient.state);
        } finally {
            graphics.setColor(1f, 1f, 1f, 1f);
            graphics.pose().popPose();
        }
    }

    private static boolean ready(MegaFightNet.State s, MegaFightNet.Slot slot) {
        return slot.usable() && slot.cooldown() <= 0 && !s.busy() && s.partner() >= 0;
    }

    private static final long[] PRESSED = new long[4];
    private static final long[] DENIED = new long[4];

    static void pressed(int slot) {
        if (slot >= 0 && slot < 4) PRESSED[slot] = Util.getMillis();
    }

    static void denied(int slot, int why) {
        long now = Util.getMillis();
        if (slot >= 0 && slot < 4) DENIED[slot] = now;
        whyAt = now;
        MegaFightHud.why = why;
    }

    private static long whyAt;
    private static int why;
    private static final long WHY_MS = 1100;
    private static final long WHY_FADE_MS = 250;
    private static final String[] WHY = {"cant", "cooldown", "far", "stopped", "none", "lost", "safe"};
    private static final float QUEUED_BEAT = 420;

    private static final int[][] DIAMOND_AT = {{0, -1}, {-1, 0}, {1, 0}, {0, 1}};

    static void moveDiamonds(GuiGraphics graphics, Minecraft mc, MegaFightNet.State s, int gaugeLeft, int gaugeTop) {
        Font font = mc.font;
        long now = Util.getMillis();
        float step = DIAMOND / 2f + DIAMOND_GAP;
        float cx = graphics.guiWidth() - NAME_EDGE - NAME_ROOM - NAME_GAP_PX - DIAMOND / 2f - step;
        float cy = gaugeTop - DIAMOND_ABOVE_GAUGE;
        long told = now - whyAt;
        if (told < WHY_MS && why >= 0 && why < WHY.length) {
            Component line = Component.translatable("raid_den_plus.megafight.denied." + WHY[why]);
            int alpha = Math.max(8, Math.round(255 * Math.min(1, (WHY_MS - told) / (float) WHY_FADE_MS)));
            int w = font.width(line);
            graphics.drawString(font, line, Math.round(Math.min(cx - w / 2f, graphics.guiWidth() - 4 - w)),
                    Math.round(cy - step - DIAMOND / 2f - font.lineHeight * 2.4f), alpha << 24 | 0xFF8080, true);
        }
        List<MegaFightNet.Slot> slots = s.moves();
        for (int i = 0; i < Math.min(4, slots.size()); i++) {
            MegaFightNet.Slot slot = slots.get(i);
            float x = cx + DIAMOND_AT[i][0] * step;
            float y = cy + DIAMOND_AT[i][1] * step;
            long denied = now - DENIED[i];
            long pressed = now - PRESSED[i];
            if (denied < SHAKE_MS) x += SHAKE_PX * Mth.sin(denied * SHAKE_SPEED) * (1 - denied / (float) SHAKE_MS);
            float scale = 1;
            if (pressed < POP_MS) {
                float t = pressed / (float) POP_MS;
                scale += DIAMOND_POP * Mth.sin(t * Mth.PI) * (1 - t * 0.3f);
            }
            boolean empty = slot.move().isEmpty();
            MoveTemplate move = empty ? null : Moves.getByName(slot.move());
            ElementalType type = empty ? null : type(slot.type(), move);
            boolean usable = !empty && slot.usable();
            boolean isReady = !empty && ready(s, slot);
            boolean cooling = usable && slot.cooldown() > 0;
            ResourceLocation tex = usable && type != null ? gui("diamond_" + type.getName().toLowerCase(Locale.ROOT))
                    : gui("diamond_empty");
            float half = DIAMOND * scale / 2f;
            if (isReady && type != null) {
                glowQuad(graphics, tex, x - half, y - half, half * 2, half * 2, 0, 0, DIAMOND_TEX, DIAMOND_TEX, DIAMOND_TEX, DIAMOND_TEX,
                        type.getHue(), DIAMOND_GLOW_ALPHAS, 1f);
            }
            boolean next = usable && s.queued() == i;
            float shade = empty ? 0.45f : !next && (cooling || !isReady && usable) ? COOLING_SHADE : 1f;
            graphics.setColor(shade, shade, shade, empty ? 0.6f : 1f);
            scaled(graphics, tex, x - half, y - half, half * 2, half * 2, 0, 0, DIAMOND_TEX, DIAMOND_TEX, DIAMOND_TEX, DIAMOND_TEX);
            graphics.setColor(1f, 1f, 1f, 1f);
            if (cooling && slot.cooldownMax() > 0) sweep(graphics, x, y, half, Mth.clamp(slot.cooldown() / slot.cooldownMax(), 0, 1));
            float flash = pressed < FLASH_MS ? 1 - pressed / (float) FLASH_MS
                    : next ? 0.45f + 0.3f * Mth.sin(now / QUEUED_BEAT * Mth.TWO_PI) : 0;
            float red = denied < FLASH_MS ? 1 - denied / (float) FLASH_MS : 0;
            if (flash > 0 || red > 0) {
                RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
                if (flash > 0) {
                    graphics.setColor(1f, 1f, 1f, flash * FLASH_FILL);
                    scaled(graphics, tex, x - half, y - half, half * 2, half * 2, 0, 0, DIAMOND_TEX, DIAMOND_TEX, DIAMOND_TEX, DIAMOND_TEX);
                }
                graphics.setColor(1f, red > flash ? 0.25f : 1f, red > flash ? 0.25f : 1f, Math.max(flash, red));
                float o = half + FLASH_GROW * Math.max(flash, red);
                scaled(graphics, gui("diamond_flash"), x - o, y - o, o * 2, o * 2, 0, 0, DIAMOND_TEX, DIAMOND_TEX, DIAMOND_TEX,
                        DIAMOND_TEX);
                graphics.setColor(1f, 1f, 1f, 1f);
                RenderSystem.defaultBlendFunc();
            }
            if (empty) continue;
            PoseStack pose = graphics.pose();
            KeyMapping bound = MegaFightClient.MOVE_KEYS[i];
            if (!cooling && mouseButton(bound) >= 0) {
                mouse(graphics, x - MOUSE_W / 2f, y - MOUSE_H / 2f, mouseButton(bound));
            } else {
                Component mid = cooling ? Component.literal(String.valueOf((int) Math.ceil(slot.cooldown()))).withStyle(ChatFormatting.RED)
                        : keyName(bound);
                float keyScale = Math.min(KEY_SCALE, KEY_ROOM / (float) Math.max(1, font.width(mid)));
                pose.pushPose();
                pose.translate(x, y - font.lineHeight * keyScale / 2f + 0.5f, 0);
                pose.scale(keyScale, keyScale, 1f);
                graphics.drawString(font, mid, -font.width(mid) / 2, 0, 0xFFFFFF, true);
                pose.popPose();
            }
            Component name = move != null ? move.getDisplayName() : Component.translatable("cobblemon.move." + slot.move());
            Component plain = name;
            if (s.isMega()) name = name.copy().append(" +");
            int colour = usable ? (isReady || next ? 0xFFFFFF : 0xB8B8B8) : 0x8A8A8A;
            float w = font.width(name);
            float nameScale = Math.min(NAME_SCALE, NAME_ROOM / Math.max(1f, w));
            float nw = w * nameScale;
            float nh = (font.lineHeight - 1) * nameScale;
            float outer = DIAMOND / 2f;
            float nx = i == 1 ? x - outer - NAME_GAP_PX - nw : i == 2 ? x + outer + NAME_GAP_PX : x - nw / 2f;
            float ny = i == 0 ? y - outer - 2 - nh : i == 3 ? y + outer + 2 : y - nh / 2f;
            pose.pushPose();
            pose.translate(nx, ny, 0);
            pose.scale(nameScale, nameScale, 1f);
            graphics.drawString(font, plain, 0, 0, colour, true);
            if (s.isMega()) {
                int at = font.width(name) - font.width("+");
                if (usable && (isReady || next)) {
                    glowText(graphics, font, Component.literal("+"), at, 0, PLUS_RGB, PLUS_GLOW);
                } else {
                    graphics.drawString(font, "+", at, 0, PLUS_DIM, true);
                }
            }
            pose.popPose();
            if (!usable) {
                Component cant = Component.translatable("raid_den_plus.megafight.cant_use");
                pose.pushPose();
                pose.translate(nx, i == 0 ? ny - font.lineHeight * CANT_SCALE : ny + font.lineHeight * nameScale, 0);
                pose.scale(CANT_SCALE, CANT_SCALE, 1f);
                graphics.drawString(font, cant, 0, 0, 0xFFD0D0, true);
                pose.popPose();
            }
        }
    }

    private static void sweep(GuiGraphics graphics, float x, float y, float half, float left) {
        if (left <= 0) return;
        int h = Math.round(half);
        double limit = left * Math.PI * 2;
        for (int row = -h; row < h; row++) {
            int runStart = Integer.MIN_VALUE;
            for (int col = -h; col <= h; col++) {
                boolean in = col < h && Math.abs(col + 0.5f) + Math.abs(row + 0.5f) <= half - 1;
                if (in) {
                    double a = Math.atan2(col + 0.5, -(row + 0.5));
                    if (a < 0) a += Math.PI * 2;
                    in = a <= limit;
                }
                if (in && runStart == Integer.MIN_VALUE) runStart = col;
                if (!in && runStart != Integer.MIN_VALUE) {
                    graphics.fill(Math.round(x) + runStart, Math.round(y) + row, Math.round(x) + col, Math.round(y) + row + 1, SWEEP_RGB);
                    runStart = Integer.MIN_VALUE;
                }
            }
        }
    }

    static int megaGauge(GuiGraphics graphics, Minecraft mc, MegaFightNet.State s) {
        float x = graphics.guiWidth() - MARGIN - GAUGE_SIZE / 2f;
        float y = graphics.guiHeight() - MARGIN - GAUGE_SIZE / 2f - (moneyBottomRight() ? MONEY_CLEARANCE : 0);
        float value = Mth.clamp(s.mega(), 0, 100);
        boolean mega = s.isMega();
        boolean ready = !mega && s.canMega();
        float steps = value / 100f * GAUGE_STEPS;
        int filled = Mth.clamp(mega ? (int) Math.ceil(steps - 1.0E-3f) : (int) Math.floor(steps + 1.0E-3f), 0, GAUGE_STEPS);
        boolean lit = mega || ready;
        RenderSystem.enableBlend();
        gaugeCell(graphics, x, y, CELL_BASE);
        if (!lit) graphics.setColor(0.8f, 0.62f, 0.78f, SYMBOL_DIM);
        gaugeCell(graphics, x, y, CELL_SYMBOL);
        graphics.setColor(1f, 1f, 1f, 1f);
        if (filled > 0) gaugeCell(graphics, x, y, CELL_FILL + filled - 1);
        if (ready) megaKey(graphics, mc, x, y);
        return Math.round(x);
    }

    private static void gaugeCell(GuiGraphics graphics, float x, float y, int cell) {
        half(graphics, gui("mega_gauge"), x, y, cell * GAUGE_SIZE, 0, GAUGE_SIZE, GAUGE_SIZE, GAUGE_SIZE * GAUGE_CELLS, GAUGE_SIZE);
    }

    private static void megaKey(GuiGraphics graphics, Minecraft mc, float x, float y) {
        if (MegaFightClient.mega.isUnbound()) return;
        int cx = Math.round(x + GAUGE_SIZE / 4f);
        int b = Math.round(y + GAUGE_SIZE / 2f) + 1;
        int button = mouseButton(MegaFightClient.mega);
        if (button >= 0) {
            mouse(graphics, cx - MOUSE_W / 2f, b - MOUSE_H, button);
            return;
        }
        Component name = keyName(MegaFightClient.mega);
        float scale = Math.min(KEY_SCALE, (GAUGE_SIZE / 2f - 4) / Math.max(1f, mc.font.width(name)));
        float w = mc.font.width(name) * scale;
        int half = Math.max(5, Math.round(w / 2) + 2);
        graphics.fill(cx - half + 1, b - 10, cx + half - 1, b, KEY_EDGE);
        graphics.fill(cx - half, b - 9, cx + half, b - 1, KEY_EDGE);
        graphics.fill(cx - half + 1, b - 9, cx + half - 1, b - 2, KEY_CAP);
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(cx - w / 2f + 0.5f, b - 5.5f - (mc.font.lineHeight - 2) * scale / 2f, 0);
        pose.scale(scale, scale, 1f);
        graphics.drawString(mc.font, name, 0, 0, KEY_EDGE, false);
        pose.popPose();
    }

    private static final ResourceLocation MOUSE = ResourceLocation.fromNamespaceAndPath("raid_den_plus",
            "textures/gui/megafight/mouse.png");
    private static final int MOUSE_W = 9;
    private static final int MOUSE_H = 11;

    private static int mouseButton(KeyMapping mapping) {
        InputConstants.Key key = KeyBindingHelper.getBoundKeyOf(mapping);
        return key.getType() == InputConstants.Type.MOUSE && key.getValue() <= 2 ? key.getValue() : -1;
    }

    private static void mouse(GuiGraphics graphics, float x, float y, int button) {
        RenderSystem.enableBlend();
        scaled(graphics, MOUSE, x, y, MOUSE_W, MOUSE_H, button * MOUSE_W, 0, MOUSE_W, MOUSE_H, MOUSE_W * 3, MOUSE_H);
    }

    private static Component keyName(KeyMapping mapping) {
        if (mapping.isUnbound()) return Component.empty();
        String brief = "raid_den_plus.key_short." + KeyBindingHelper.getBoundKeyOf(mapping).getName();
        return I18n.exists(brief) ? Component.translatable(brief) : mapping.getTranslatedKeyMessage();
    }

    private static int gaugeTop(GuiGraphics graphics) {
        return Math.round(graphics.guiHeight() - MARGIN - GAUGE_SIZE / 2f - (moneyBottomRight() ? MONEY_CLEARANCE : 0));
    }

    private static ResourceLocation gui(String name) {
        return RaidDenPlus.id("textures/gui/megafight/" + name + ".png");
    }

    private static void glowText(GuiGraphics graphics, Font font, Component text, float x, float y, int colour, int tint) {
        PoseStack pose = graphics.pose();
        for (int ring = 0; ring < HALO_ALPHAS.length; ring++) {
            float d = HALO_STEP * (ring + 1);
            int argb = Math.round(HALO_ALPHAS[ring] * 255) << 24 | (tint & 0xFFFFFF);
            for (int k = 0; k < 8; k++) {
                double a = Math.PI / 4 * k;
                pose.pushPose();
                pose.translate(x + (float) Math.cos(a) * d, y + (float) Math.sin(a) * d, 0);
                graphics.drawString(font, text, 0, 0, argb, false);
                pose.popPose();
            }
        }
        pose.pushPose();
        pose.translate(x, y, 0);
        graphics.drawString(font, text, 0, 0, colour, true);
        pose.popPose();
    }

    private static void glowQuad(GuiGraphics graphics, ResourceLocation texture, float x, float y, float w, float h, int u, int v, int uw,
            int vh, int tw, int th, int tint, float[] alphas, float strength) {
        float r = (tint >> 16 & 255) / 255f;
        float g = (tint >> 8 & 255) / 255f;
        float bl = (tint & 255) / 255f;
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        for (int ring = 0; ring < alphas.length; ring++) {
            float d = HALO_STEP * 2 * (ring + 1);
            graphics.setColor(r, g, bl, alphas[ring] * strength);
            scaled(graphics, texture, x - d, y - d, w + 2 * d, h + 2 * d, u, v, uw, vh, tw, th);
        }
        graphics.setColor(1f, 1f, 1f, 1f);
        RenderSystem.defaultBlendFunc();
    }

    private static void half(GuiGraphics graphics, ResourceLocation texture, float x, float y, int u, int v, int w, int h) {
        half(graphics, texture, x, y, u, v, w, h, w, h);
    }

    private static void half(GuiGraphics graphics, ResourceLocation texture, float x, float y, int u, int v, int w, int h, int textureWidth,
            int textureHeight) {
        if (w <= 0 || h <= 0) return;
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(x, y, 0);
        pose.scale(0.5f, 0.5f, 1f);
        graphics.blit(texture, 0, 0, u, v, w, h, textureWidth, textureHeight);
        pose.popPose();
    }

    private static ElementalType type(int index, MoveTemplate move) {
        if (index >= 0 && index < ZaDamage.TYPES.length) {
            ElementalType t = ElementalTypes.get(ZaDamage.TYPES[index]);
            if (t != null) return t;
        }
        return move == null ? null : move.getElementalType();
    }

    private static MutableComponent large(MutableComponent text) {
        return text.withStyle(st -> st.withFont(CobblemonResources.INSTANCE.getDEFAULT_LARGE()));
    }

    private static void fitName(GuiGraphics graphics, Font font, Component name, float x, float y, int room, int secondRoom, int colour) {
        for (float scale = 1f; scale >= MIN_SCALE; scale -= SCALE_STEP) {
            List<FormattedCharSequence> lines = font.split(name, (int) (room / scale));
            boolean fits = lines.size() == 1 || lines.size() == 2 && font.width(lines.get(1)) * scale <= secondRoom;
            if (!fits && scale - SCALE_STEP >= MIN_SCALE) continue;
            graphics.pose().pushPose();
            graphics.pose().translate(x, y, 0);
            graphics.pose().scale(scale, scale, 1f);
            for (int i = 0; i < Math.min(2, lines.size()); i++) {
                graphics.drawString(font, lines.get(i), 0, i * (font.lineHeight - 1), colour, true);
            }
            graphics.pose().popPose();
            return;
        }
    }

    private static boolean moneyBottomRight() {
        if (noMoney) return false;
        try {
            if (moneyPosition == null) {
                Class<?> client = Class.forName("fr.harmex.cobbledollars.common.client.CobbleDollarsClient");
                Object instance = client.getField("INSTANCE").get(null);
                Object config = client.getMethod("getConfig").invoke(instance);
                moneyPosition = config.getClass().getMethod("getOverlayPosition");
                moneyConfig = config;
            }
            return String.valueOf(moneyPosition.invoke(moneyConfig)).equalsIgnoreCase("BOTTOM_RIGHT");
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            noMoney = true;
            return false;
        }
    }

    private static int hpColour(float ratio) {
        return ratio > 0.5f ? 0xFF4FD164 : ratio > 0.2f ? 0xFFF2C53D : 0xFFE5483C;
    }

    static void partnerPanel(GuiGraphics graphics, Minecraft mc, MegaFightNet.State s, float partial) {
        int x = TILE_INSET_X;
        int y = graphics.guiHeight() - TILE_INSET_Y - ROW_SPACE - BattleOverlay.TILE_HEIGHT;
        if (s.recalled() || s.partner() < 0) return;
        Species species = PokemonSpecies.getByIdentifier(ResourceLocation.tryParse(s.partnerSpecies()));
        if (species != null) {
            try {
                CobblemonClient.INSTANCE.getBattleOverlay()
                        .drawBattleTile(graphics, x, y, partial, false, species, s.partnerLevel(), s.partnerName().copy(),
                                gender(s.partnerGender()), status(s.status()), portrait(s.partnerSpecies(), s.partnerAspects()),
                                new Triple<>(PLAYER_HUE[0], PLAYER_HUE[1], PLAYER_HUE[2]), 1f, null, Math.max(1, s.maxHp()), (float) s.hp(),
                                false, false, false, null, true, PokedexEntryProgress.OWNED);
            } catch (RuntimeException | LinkageError e) {
                if (!tileFailed) RaidDenPlus.LOGGER.warn("Mega fight: Cobblemon's battle tile couldn't be drawn", e);
                tileFailed = true;
            }
        }
    }

    static float switchWait(MegaFightNet.State s) {
        return s.recalled() || recallPicked(s) ? s.recallWait() : s.switching();
    }

    private static float switchWaitMax(MegaFightNet.State s) {
        return (s.recalled() ? MegaFight.RECALL_BACK : recallPicked(s) ? MegaFight.RECALL_COOLDOWN : MegaFight.SWITCH_COOLDOWN) / 20f;
    }

    private static long switchDeniedAt;

    static void switchDenied() {
        switchDeniedAt = Util.getMillis();
    }

    private static boolean recallPicked(MegaFightNet.State s) {
        if (s.partner() < 0) return false;
        List<MegaFightNet.Member> party = s.party();
        int pick = MegaFightClient.pick;
        int healthy = 0;
        for (MegaFightNet.Member m : party) {
            if (m.maxHp() > 0 && !m.fainted()) healthy++;
        }
        return healthy <= 1 || pick < 0 || pick >= party.size() || party.get(pick).current() || party.get(pick).fainted();
    }

    static void trainerBar(GuiGraphics graphics, Minecraft mc, MegaFightNet.State s) {
        float max = Math.max(1, s.trainerMax());
        float ratio = Mth.clamp(s.trainerHp() / max, 0, 1);
        if (ratio >= 1 && s.ails() == 0 || mc.player == null) return;
        int x = TILE_INSET_X + BattleOverlay.TILE_WIDTH + 4;
        int y = graphics.guiHeight() - TILE_INSET_Y - ROW_SPACE - BattleOverlay.TILE_HEIGHT - FACE - 2;
        if (s.partner() < 0) x = TILE_INSET_X;
        try {
            PlayerFaceRenderer.draw(graphics, mc.player.getSkin(), x, y, FACE);
        } catch (RuntimeException | LinkageError ignored) {
        }
        int bx = x + FACE + 3;
        int by = y + (FACE - TRAINER_H) / 2;
        long since = Util.getMillis() - trainerHurtAt;
        if (since < TRAINER_FLASH_MS) {
            bx += Math.round(TRAINER_SHAKE * Mth.sin(since * 0.12f) * (1 - since / (float) TRAINER_FLASH_MS));
        }
        float trail = trail(ratio);
        graphics.fill(bx - 1, by - 1, bx + TRAINER_W + 1, by + TRAINER_H + 1, 0xB0000000);
        if (trail > ratio) {
            graphics.fill(bx + Math.round(TRAINER_W * ratio), by, bx + Math.round(TRAINER_W * trail), by + TRAINER_H, TRAIL_RGB);
        }
        graphics.fill(bx, by, bx + Math.round(TRAINER_W * ratio), by + TRAINER_H, ratio > 0.3f ? TRAINER_RGB : TRAINER_LOW_RGB);
        locked(graphics, bx, by, s.trainerMost() / max);
        if (since < TRAINER_FLASH_MS) {
            int a = Math.round(255 * (1 - since / (float) TRAINER_FLASH_MS));
            graphics.fill(bx - 2, by - 2, bx + TRAINER_W + 2, by + TRAINER_H + 2, a << 24 | TRAINER_FLASH_RGB);
        }
        ailTags(graphics, s.ails(), x + FACE + 3 + TRAINER_W + 4, y);
    }

    private static final int REVIVE_W = 80;
    private static final int REVIVE_H = 5;
    private static final int REVIVE_UP = 58;
    private static final int REVIVE_FRAME = 0xFF2F2F2F;
    private static final int REVIVE_EMPTY = 0xFF4A4A4F;
    private static final int[] REVIVE_FILL = {0xFFA8F5AE, 0xFF4FD36A, 0xFF2C9A48};
    private static float reviveShown;
    private static long reviveDrawn;

    private static void reviveBar(GuiGraphics graphics, Minecraft mc, MegaFightNet.State s) {
        MegaFightNet.Mark mark = null;
        for (MegaFightNet.Mark m : s.marks()) {
            if (m.kind() == MegaFightNet.MARK_REVIVE && m.age() > 0 && (mark == null || m.age() > mark.age())) mark = m;
        }
        long now = Util.getMillis();
        long passed = Math.min(100, now - reviveDrawn);
        reviveDrawn = now;
        if (mark == null || !(mc.level.getEntity(-1 - mark.id()) instanceof AbstractClientPlayer down)) {
            reviveShown = 0;
            return;
        }
        float full = mark.age() / (float) Math.max(1, mark.duration());
        float step = passed / 50f / Math.max(1, mark.duration());
        reviveShown = reviveShown <= 0 || Math.abs(full - reviveShown) > 0.1f ? full : Mth.approach(reviveShown, full, step * 1.5f);
        Font font = mc.font;
        Component text = down == mc.player ? Component.translatable("raid_den_plus.megafight.revived_by")
                : Component.translatable("raid_den_plus.megafight.reviving", down.getName());
        int x = graphics.guiWidth() / 2 - REVIVE_W / 2;
        int y = graphics.guiHeight() - REVIVE_UP;
        int w = font.width(text) + FACE + 3;
        int left = graphics.guiWidth() / 2 - w / 2;
        try {
            PlayerFaceRenderer.draw(graphics, down.getSkin(), left, y - FACE - 4, FACE);
        } catch (RuntimeException | LinkageError ignored) {
        }
        graphics.drawString(font, text, left + FACE + 3, y - FACE - 4, 0xFFFFFF, true);
        RenderSystem.enableBlend();
        graphics.fill(x - 1, y - 2, x + REVIVE_W + 1, y + REVIVE_H + 2, REVIVE_FRAME);
        graphics.fill(x - 2, y - 1, x + REVIVE_W + 2, y + REVIVE_H + 1, REVIVE_FRAME);
        graphics.fill(x, y, x + REVIVE_W, y + REVIVE_H, REVIVE_EMPTY);
        int to = Math.round(REVIVE_W * Mth.clamp(reviveShown, 0, 1));
        graphics.fill(x, y, x + to, y + REVIVE_H, REVIVE_FILL[1]);
        graphics.fill(x, y, x + to, y + 1, REVIVE_FILL[0]);
        graphics.fill(x, y + REVIVE_H - 1, x + to, y + REVIVE_H, REVIVE_FILL[2]);
    }

    private static final int TAG_HALF = 10;
    private static final int TAG_H = 7;
    private static final int TAG_LEFT = 12;
    private static final int TAG_RIGHT = 52;
    private static final int STATUS_W = 74;
    private static final String[] TAG_OF = {"brn", "psn", null, "frz", null, null, null};

    private static void ailTags(GuiGraphics graphics, int ails, int x, int y) {
        for (int i = 0; i < TrainerAils.KINDS; i++) {
            if ((ails & 1 << i) == 0) continue;
            if (TAG_OF[i] != null) {
                ResourceLocation own = cobblemon("textures/gui/battle/battle_status_" + TAG_OF[i] + ".png");
                graphics.blit(own, x, y, TAG_LEFT, 0, TAG_HALF, TAG_H, STATUS_W, TAG_H);
                graphics.blit(own, x + TAG_HALF, y, TAG_RIGHT, 0, TAG_HALF, TAG_H, STATUS_W, TAG_H);
            }
            graphics.blit(gui("ails"), x, y, 0, i * TAG_H, 2 * TAG_HALF, TAG_H, 2 * TAG_HALF, TrainerAils.KINDS * TAG_H);
            x += 2 * TAG_HALF + 1;
        }
    }

    private static void locked(GuiGraphics graphics, int x, int y, float most) {
        int from = Math.round(TRAINER_W * most);
        if (from >= TRAINER_W) return;
        graphics.fill(x + from, y, x + TRAINER_W, y + TRAINER_H, LOCKED_RGB);
        for (int i = from; i < TRAINER_W; i++) {
            for (int j = 0; j < TRAINER_H; j++) {
                if ((i + j) % 4 == 0) graphics.fill(x + i, y + j, x + i + 1, y + j + 1, LOCKED_LINE_RGB);
            }
        }
        graphics.fill(x + from, y - 1, x + from + 1, y + TRAINER_H + 1, LOCKED_EDGE_RGB);
    }

    private static long trainerHurtAt = Long.MIN_VALUE / 2;
    private static float trail = 1;
    private static float trailSeen = 1;
    private static long trailAt, trailDrawn;

    static void trainerHurt() {
        trainerHurtAt = Util.getMillis();
    }

    private static float trail(float ratio) {
        long now = Util.getMillis();
        if (ratio < trailSeen - 1.0E-4f) trailAt = now;
        trailSeen = ratio;
        if (ratio >= trail) {
            trail = ratio;
        } else if (now - trailAt > TRAIL_HOLD_MS) {
            trail = Math.max(ratio, trail - TRAIL_DRAIN * Math.min(100, now - trailDrawn) / 1000f);
        }
        trailDrawn = now;
        return trail;
    }

    private static float bossHp = 1;
    private static float lostFrom = 1;
    private static float lostTo = 1;
    private static long lostAt, shakeAt;

    private static float bossLost(float ratio) {
        long now = Util.getMillis();
        if (ratio < bossHp - 1.0E-4f) {
            lostFrom = lostTo;
            lostAt = now;
            if (now - shakeAt > SHAKE_STEP * (SHAKE.length - 1)) shakeAt = now;
        }
        bossHp = ratio;
        float gone = Mth.clamp((now - lostAt - LOST_HOLD_MS) / (float) LOST_DRAIN_MS, 0, 1);
        return lostTo = Math.max(ratio, Mth.lerp(gone, lostFrom, ratio));
    }

    private static float[] bossShake() {
        float at = (Util.getMillis() - shakeAt) / SHAKE_STEP;
        int i = (int) at;
        if (at < 0 || i >= SHAKE.length - 1) return new float[]{0, 0};
        return new float[]{Mth.lerp(at - i, SHAKE[i][0], SHAKE[i + 1][0]) * SHAKE_SCALE,
                Math.max(1 - BOSS_TOP, Mth.lerp(at - i, SHAKE[i][1], SHAKE[i + 1][1]) * SHAKE_SCALE)};
    }

    private static Gender gender(String name) {
        try {
            return Gender.valueOf(name);
        } catch (IllegalArgumentException e) {
            return Gender.GENDERLESS;
        }
    }

    private static PersistentStatus status(int id) {
        return switch (id) {
            case ZaDamage.PARALYSIS -> Statuses.PARALYSIS;
            case ZaDamage.SLEEP -> Statuses.SLEEP;
            case ZaDamage.FREEZE -> Statuses.FROZEN;
            case ZaDamage.BURN -> Statuses.BURN;
            case ZaDamage.POISON -> Statuses.POISON;
            default -> null;
        };
    }

    private static PosableState portrait(String species, String aspects) {
        String key = species + "|" + aspects;
        if (portrait == null || !key.equals(portraitKey)) {
            portrait = new FloatingState();
            portrait.setCurrentAspects(aspects.isEmpty() ? Set.of() : new HashSet<>(Arrays.asList(aspects.split(","))));
            portraitKey = key;
        }
        return portrait;
    }

    static void partyRow(GuiGraphics graphics, Minecraft mc, MegaFightNet.State s, float partial) {
        List<MegaFightNet.Member> party = s.party();
        if (party.isEmpty()) return;
        long now = Util.getMillis();
        long sinceDenied = now - switchDeniedAt;
        int y = graphics.guiHeight() - TILE_INSET_Y - ROW_SPACE + 4;
        int x0 = TILE_INSET_X
                + (sinceDenied < SHAKE_MS ? Math.round(SHAKE_PX * (1 - sinceDenied / (float) SHAKE_MS) * Mth.sin(sinceDenied * SHAKE_SPEED))
                        : 0);
        float wait = switchWait(s);
        float waitMax = switchWaitMax(s);
        ClientParty client = clientParty();
        RenderSystem.enableBlend();
        PoseStack pose = graphics.pose();
        float levelScale = Math.min(LEVEL_SCALE,
                SLOT / (float) mc.font.width(Component.translatable("raid_den_plus.megafight.level", 100)));
        for (int i = 0; i < 6; i++) {
            MegaFightNet.Member m = i < party.size() ? party.get(i) : null;
            boolean empty = m == null || m.maxHp() <= 0;
            int x = x0 + i * (SLOT + SLOT_GAP);
            if (empty) {
                slotFrame(graphics, x, y, 0x50, BEVEL_LIGHT, BEVEL_DARK);
                continue;
            }
            slotFrame(graphics, x, y, 0xFF, m.fainted() ? FAINTED_LIGHT : m.current() ? OUT_LIGHT : BEVEL_LIGHT,
                    m.fainted() ? FAINTED_DARK : m.current() ? OUT_DARK : BEVEL_DARK);
            Pokemon pokemon = client == null ? null : client.get(i);
            if (pokemon != null) {
                slotPortrait(graphics, pokemon, x + 2, y + 2, SLOT - 4, partial, m.fainted());
                Component level = Component.translatable("raid_den_plus.megafight.level", pokemon.getLevel());
                float w = mc.font.width(level);
                float scale = levelScale;
                pose.pushPose();
                pose.translate(x + SLOT / 2f - w * scale / 2f, y + SLOT + LEVEL_BELOW, 0);
                pose.scale(scale, scale, 1f);
                graphics.drawString(mc.font, level, 0, 0, m.fainted() ? 0xA0A0A0 : 0xFFFFFF, true);
                pose.popPose();
            }
            if (i != MegaFightClient.pick) continue;
            if (wait > 0) {
                rectSweep(graphics, x + 2, y + 2, SLOT - 4, SLOT - 4, Mth.clamp(wait / waitMax, 0, 1));
                Component left = Component.literal(String.valueOf((int) Math.ceil(wait)));
                pose.pushPose();
                pose.translate(x + SLOT / 2f, y + SLOT / 2f - mc.font.lineHeight * SLOT_SECONDS_SCALE / 2f + 0.5f, 0);
                pose.scale(SLOT_SECONDS_SCALE, SLOT_SECONDS_SCALE, 1f);
                graphics.drawString(mc.font, left, -mc.font.width(left) / 2, 0, 0xFFFFFF, true);
                pose.popPose();
            }
            if (sinceDenied < SHAKE_MS) {
                graphics.fill(x + 2, y + 2, x + SLOT - 2, y + SLOT - 2,
                        Math.round(0x90 * (1 - sinceDenied / (float) SHAKE_MS)) << 24 | 0xE0383E);
            }
        }
        int pick = MegaFightClient.pick;
        if (pick < 0 || pick >= 6) return;
        float step = Math.min(1f, (now - arrowDrawn) / 1000f * ARROW_SPEED);
        arrowAt = arrowAt < 0 ? pick : arrowAt + (pick - arrowAt) * step;
        arrowDrawn = now;
        half(graphics, ARROW_UP, x0 + arrowAt * (SLOT + SLOT_GAP) + SLOT / 2f - 4.25f, y + SLOT + ARROW_BELOW, 0, 0, 17, 10);
    }

    private static void slotFrame(GuiGraphics graphics, int x, int y, int alpha, int light, int dark) {
        int a = alpha << 24;
        int e = x + SLOT;
        int b = y + SLOT;
        graphics.fill(x + 1, y, e - 1, y + 1, a | SLOT_EDGE);
        graphics.fill(x + 1, b - 1, e - 1, b, a | SLOT_EDGE);
        graphics.fill(x, y + 1, x + 1, b - 1, a | SLOT_EDGE);
        graphics.fill(e - 1, y + 1, e, b - 1, a | SLOT_EDGE);
        graphics.fill(x + 1, y + 1, e - 1, y + 2, a | light);
        graphics.fill(x + 1, y + 2, x + 2, b - 1, a | light);
        graphics.fill(x + 2, b - 2, e - 1, b - 1, a | dark);
        graphics.fill(e - 2, y + 2, e - 1, b - 2, a | dark);
        graphics.fill(x + 2, y + 2, e - 2, b - 2, a | SLOT_WINDOW);
    }

    private static void rectSweep(GuiGraphics graphics, float x, float y, float w, float h, float left) {
        if (left <= 0) return;
        int x0 = Math.round(x);
        int y0 = Math.round(y);
        int x1 = Math.round(x + w);
        int y1 = Math.round(y + h);
        double cx = (x0 + x1) / 2.0;
        double cy = (y0 + y1) / 2.0;
        double limit = left * Math.PI * 2;
        for (int row = y0; row < y1; row++) {
            int runStart = Integer.MIN_VALUE;
            for (int col = x0; col <= x1; col++) {
                boolean in = false;
                if (col < x1) {
                    double a = Math.atan2(col + 0.5 - cx, -(row + 0.5 - cy));
                    if (a < 0) a += Math.PI * 2;
                    in = a <= limit;
                }
                if (in && runStart == Integer.MIN_VALUE) runStart = col;
                if (!in && runStart != Integer.MIN_VALUE) {
                    graphics.fill(runStart, row, col, row + 1, SWEEP_RGB);
                    runStart = Integer.MIN_VALUE;
                }
            }
        }
    }

    private static void slotPortrait(GuiGraphics graphics, Pokemon pokemon, int x, int y, int size, float partial, boolean fainted) {
        float scale = size / 21f;
        float tint = fainted ? 0.35f : 1f;
        PoseStack pose = graphics.pose();
        graphics.enableScissor(x, y, x + size, y + size);
        pose.pushPose();
        pose.translate(x + size / 2f - 0.5f, y - 12 * scale, 0);
        pose.scale(scale, scale, 1f);
        try {
            drawPosablePortrait(pokemon.getSpecies().getResourceIdentifier(), pose, 13f, pokemon.getForm().getBaseScale(), false,
                    slotState(pokemon), partial, 0f, 0f, 0f, 0f, 0f, false, tint, tint, tint, 1f);
        } catch (RuntimeException | LinkageError e) {
            if (!tileFailed) RaidDenPlus.LOGGER.warn("Mega fight: a party portrait couldn't be drawn", e);
            tileFailed = true;
        }
        pose.popPose();
        graphics.disableScissor();
    }

    private static PosableState slotState(Pokemon pokemon) {
        FloatingState state = SLOT_STATES.computeIfAbsent(pokemon.getUuid(), id -> new FloatingState());
        state.setCurrentAspects(pokemon.getAspects());
        return state;
    }

    static ClientParty clientParty() {
        try {
            return CobblemonClient.INSTANCE.getStorage().getParty();
        } catch (RuntimeException | LinkageError e) {
            return null;
        }
    }

    private static ResourceLocation cobblemon(String path) {
        return ResourceLocation.fromNamespaceAndPath("cobblemon", path);
    }

    private static void scaled(GuiGraphics graphics, ResourceLocation texture, float x, float y, float w, float h, int u, int v, int uw,
            int vh, int tw, int th) {
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(x, y, 0);
        pose.scale(w / uw, h / vh, 1f);
        graphics.blit(texture, 0, 0, uw, vh, u, v, uw, vh, tw, th);
        pose.popPose();
    }

    private record LogLine(Component text, String species, String aspects, boolean boss, long at) {
    }

    private record Tag(Component move, boolean boss, long at) {
    }

    private static final ArrayDeque<LogLine> LOG = new ArrayDeque<>();
    private static final Map<Integer, Tag> TAGS = new HashMap<>();
    private static final Map<String, FloatingState> LOG_STATES = new HashMap<>();
    private static final Map<UUID, FloatingState> SLOT_STATES = new HashMap<>();

    static void log(MegaFightNet.Log line) {
        long now = Util.getMillis();
        LOG.addLast(new LogLine(line.text(), line.species(), line.aspects(), line.boss(), now));
        while (LOG.size() > LOG_LINES) {
            LOG.removeFirst();
        }
        if (line.entity() >= 0 && !line.move().getString().isEmpty()) tag(line.entity(), line.move(), line.boss());
    }

    static void tag(int entity, Component move, boolean boss) {
        long now = Util.getMillis();
        Tag old = TAGS.get(entity);
        if (old != null && old.move.getString().equals(move.getString()) && now - old.at < TAG_MS - TAG_FADE_MS) return;
        TAGS.put(entity, new Tag(move, boss, now));
    }

    static void clear() {
        trail = trailSeen = 1;
        bossHp = lostFrom = lostTo = 1;
        lostAt = shakeAt = 0;
        LOG.clear();
        TAGS.clear();
        LOG_STATES.clear();
        SLOT_STATES.clear();
    }

    static void battleLog(GuiGraphics graphics, Minecraft mc, float partial) {
        long now = Util.getMillis();
        LOG.removeIf(l -> now - l.at > LOG_MS + LOG_FADE_MS);
        if (LOG.isEmpty()) return;
        Font font = mc.font;
        float widest = 0;
        for (LogLine line : LOG) {
            widest = Math.max(widest, font.width(line.text) * LOG_TEXT);
        }
        int width = Mth.clamp(Math.round(widest) + LINE_HEIGHT + 2 * LOG_PAD, LOG_MIN_WIDTH, LOG_MAX_WIDTH);
        int y = Math.round(graphics.guiHeight() * LOG_TOP);
        float room = width - LINE_HEIGHT - 2 * LOG_PAD;
        RenderSystem.enableBlend();
        for (LogLine line : LOG) {
            long age = now - line.at;
            float alpha = age > LOG_MS ? 1f - (age - LOG_MS) / (float) LOG_FADE_MS : 1f;
            float in = 1f - Math.min(1f, age / (float) LOG_SLIDE_MS);
            int x = graphics.guiWidth() - width + Math.round(in * in * width);
            int side = line.boss ? SIDE_BOSS : SIDE_PLAYER;
            graphics.fill(x + LINE_HEIGHT, y, graphics.guiWidth(), y + LINE_HEIGHT, Math.round(alpha * LOG_STRIP_ALPHA) << 24 | LOG_STRIP);
            if (line.species.isEmpty()) {
                graphics.fill(x + LINE_HEIGHT - 2, y, x + LINE_HEIGHT, y + LINE_HEIGHT, Math.round(alpha * 255) << 24 | side);
            } else {
                graphics.fill(x, y, x + LINE_HEIGHT, y + LINE_HEIGHT, Math.round(alpha * 255) << 24 | side);
                if (alpha > 0.1f) logPortrait(graphics, line, x, y, partial);
            }
            float scale = Math.min(LOG_TEXT, room / Math.max(1f, font.width(line.text)));
            PoseStack pose = graphics.pose();
            pose.pushPose();
            pose.translate(x + LINE_HEIGHT + LOG_PAD, y + (LINE_HEIGHT - (font.lineHeight - 1) * scale) / 2f, 0);
            pose.scale(scale, scale, 1f);
            graphics.drawString(font, line.text, 0, 0, Math.max(8, Math.round(alpha * 255)) << 24 | 0xFFFFFF, true);
            pose.popPose();
            y += LINE_HEIGHT + LINE_GAP;
        }
    }

    private static void logPortrait(GuiGraphics graphics, LogLine line, float x, float y, float partial) {
        Species species = PokemonSpecies.getByIdentifier(ResourceLocation.tryParse(line.species));
        if (species == null) return;
        FloatingState state = LOG_STATES.computeIfAbsent(line.species + "|" + line.aspects, k -> {
            FloatingState f = new FloatingState();
            f.setCurrentAspects(line.aspects.isEmpty() ? Set.of() : new HashSet<>(Arrays.asList(line.aspects.split(","))));
            return f;
        });
        float scale = LINE_HEIGHT / 21f;
        PoseStack pose = graphics.pose();
        graphics.enableScissor(Mth.floor(x), Mth.floor(y), Mth.ceil(x + LINE_HEIGHT), Mth.ceil(y + LINE_HEIGHT));
        pose.pushPose();
        pose.translate(x + LINE_HEIGHT / 2f - 0.5f, y - 12 * scale, 0);
        pose.scale(scale, scale, 1f);
        try {
            drawPosablePortrait(species.getResourceIdentifier(), pose, 13f, species.getStandardForm().getBaseScale(), false, state, partial,
                    0f, 0f, 0f, 0f, 0f, false, 1f, 1f, 1f, 1f);
        } catch (RuntimeException | LinkageError e) {
            if (!tileFailed) RaidDenPlus.LOGGER.warn("Mega fight: a battle log portrait couldn't be drawn", e);
            tileFailed = true;
        }
        pose.popPose();
        graphics.disableScissor();
    }

    static void nameTags(GuiGraphics graphics, Minecraft mc, float partial) {
        long now = Util.getMillis();
        TAGS.values().removeIf(t -> now - t.at > TAG_MS);
        for (Map.Entry<Integer, Tag> e : TAGS.entrySet()) {
            Entity entity = mc.level.getEntity(e.getKey());
            if (entity == null) continue;
            float[] at = screen(graphics, UserMoves.at(entity, partial).add(0, entity.getBbHeight() + TAG_ABOVE, 0));
            if (at == null) continue;
            Tag tag = e.getValue();
            long age = now - tag.at;
            float pop = Math.min(1f, age / (float) TAG_POP_MS);
            float scale = 0.6f + 0.4f * (1f + 2.2f * (float) Math.pow(pop - 1, 3) + 1.2f * (float) Math.pow(pop - 1, 2));
            float alpha = age > TAG_MS - TAG_FADE_MS ? (TAG_MS - age) / (float) TAG_FADE_MS : 1f;
            nameTag(graphics, mc.font, tag.move, tag.boss, at[0], at[1], scale, alpha);
        }
    }

    static void nameTag(GuiGraphics graphics, Font font, Component move, boolean boss, float x, float y, float scale, float alpha) {
        int w = font.width(move) + 10;
        int h = font.lineHeight + 3;
        int a = Math.max(8, Math.round(alpha * 230)) << 24;
        int top = boss ? 0xFF8A8A : 0x8CC8FF;
        int fill = boss ? 0xC8323C : 0x2B6FD6;
        int bottom = boss ? 0x7A1A20 : 0x163F80;
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(x, y, 0);
        pose.scale(scale, scale, 1f);
        graphics.fill(-w / 2, -h, w / 2, 0, a | fill);
        graphics.fill(-w / 2, -h, w / 2, -h + 1, a | top);
        graphics.fill(-w / 2, -1, w / 2, 0, a | bottom);
        graphics.drawCenteredString(font, move, 0, -h + 2, (Math.max(8, Math.round(alpha * 255)) << 24) | 0xFFFFFF);
        pose.popPose();
    }

    static void keepCamera(WorldRenderContext context) {
        cameraPos = context.camera().getPosition();
        VIEW.set(context.positionMatrix());
        PROJECTION.set(context.projectionMatrix());
    }

    static void partnerBars(GuiGraphics graphics, Minecraft mc, MegaFightNet.State s, float partial) {
        for (MegaFightNet.Bar bar : s.bars()) {
            Entity e = mc.level.getEntity(bar.entity());
            if (e == null) continue;
            float[] at = screen(graphics, e.getPosition(partial).add(0, e.getBbHeight() + 0.5, 0));
            if (at == null) continue;
            int x = Math.round(at[0]) - OVER_WIDTH / 2;
            int y = Math.round(at[1]);
            graphics.fill(x - 1, y - 1, x + OVER_WIDTH + 1, y + OVER_HEIGHT + 1, 0xA0000000);
            graphics.fill(x, y, x + Math.round(OVER_WIDTH * bar.fraction()), y + OVER_HEIGHT, hpColour(bar.fraction()));
        }
    }

    private static float[] screen(GuiGraphics graphics, Vec3 at) {
        if (cameraPos == null) return null;
        Vector4f clip = new Vector4f((float) (at.x - cameraPos.x), (float) (at.y - cameraPos.y), (float) (at.z - cameraPos.z), 1);
        VIEW.transform(clip);
        PROJECTION.transform(clip);
        if (clip.w <= 1.0E-4f) return null;
        float sx = (clip.x / clip.w + 1) / 2 * graphics.guiWidth();
        float sy = (1 - clip.y / clip.w) / 2 * graphics.guiHeight();
        if (sx < 0 || sy < 0 || sx > graphics.guiWidth() || sy > graphics.guiHeight()) return null;
        return new float[]{sx, sy};
    }

    static int bossBar(GuiGraphics graphics, Minecraft mc, MegaFightNet.State s) {
        return bossBar(graphics, mc, s.bossName(), s.bossMax() <= 0 ? 0 : Mth.clamp(s.bossHp() / s.bossMax(), 0, 1),
                Math.max(0, s.bossPhases() & 15), s.bossPhase() + (s.bossPhases() >> 4));
    }

    static int bossBar(GuiGraphics graphics, Minecraft mc, Component bossName, float ratio, int pips, int beaten) {
        float lost = bossLost(ratio);
        float[] shake = bossShake();
        graphics.pose().pushPose();
        graphics.pose().translate(shake[0], shake[1], 0);
        int y = BOSS_TOP + mc.font.lineHeight + 1 - BOSS_NAME_TUCK;
        float x = (graphics.guiWidth() - BOSS_BACK_WIDTH / 2f) / 2f;
        RenderSystem.enableBlend();
        half(graphics, gui("boss_bar_back"), x, y, 0, 0, BOSS_BACK_WIDTH, BOSS_BACK_HEIGHT);
        String fill = ratio > 0.5f ? "boss_bar_green" : ratio > 0.2f ? "boss_bar_yellow" : "boss_bar_red";
        int width = ratio <= 0 ? 0 : Math.max(2, Math.round(BOSS_FILL_WIDTH * ratio));
        float fx = x + BOSS_FILL_X / 2f;
        float fy = y + BOSS_FILL_Y / 2f;
        if (width > 0) {
            int fillGlow = ratio > 0.5f ? 0x6CF29A : ratio > 0.2f ? 0xF2D46C : 0xF27070;
            glowQuad(graphics, gui(fill), fx, fy, width / 2f, BOSS_FILL_HEIGHT / 2f, 0, 0, width, BOSS_FILL_HEIGHT, BOSS_FILL_WIDTH,
                    BOSS_FILL_HEIGHT, fillGlow, BAR_GLOW_ALPHAS, 1f);
        }
        half(graphics, gui(fill), fx, fy, 0, 0, width, BOSS_FILL_HEIGHT, BOSS_FILL_WIDTH, BOSS_FILL_HEIGHT);
        float lostWidth = BOSS_FILL_WIDTH * lost - width;
        if (lost > ratio && lostWidth > 0) {
            graphics.pose().pushPose();
            graphics.pose().translate(fx + width / 2f, fy, 0);
            graphics.pose().scale(lostWidth / 2f, BOSS_FILL_HEIGHT / 2f, 1f);
            graphics.fill(0, 0, 1, 1, LOST_RGB);
            graphics.pose().popPose();
        }
        glowText(graphics, mc.font, bossName, graphics.guiWidth() / 2f - mc.font.width(bossName) / 2f, BOSS_TOP, 0xFFFFFF, BOSS_NAME_GLOW);
        int py = y + BOSS_BACK_HEIGHT / 2 + PIP_BELOW;
        int px = graphics.guiWidth() / 2 - (pips * PIP_SIZE + (pips - 1) * PIP_GAP) / 2;
        for (int i = 0; i < pips; i++) {
            int left = px + i * (PIP_SIZE + PIP_GAP);
            boolean on = i < pips - beaten;
            graphics.fill(left, py + 1, left + PIP_SIZE, py + PIP_SIZE - 1, on ? PIP_ON : PIP_OFF);
            graphics.fill(left + 1, py, left + PIP_SIZE - 1, py + PIP_SIZE, on ? PIP_ON : PIP_OFF);
        }
        graphics.pose().popPose();
        return py + (pips > 0 ? PIP_SIZE : 0);
    }

    static void warnings(GuiGraphics graphics, Minecraft mc, MegaFightNet.State s, float partial) {
        boolean winding = false;
        for (MegaFightNet.Mark m : s.marks()) {
            if (m.kind() != MegaFightNet.MARK_DEST && m.kind() != MegaFightNet.MARK_BIG_FIELD) winding = true;
        }
        if (!winding || cameraPos == null) return;
        Entity boss = mc.level.getEntity(s.boss());
        if (boss == null) return;
        Vec3 at = boss.getPosition(partial).add(0, boss.getBbHeight() / 2, 0);
        Vector4f clip = new Vector4f((float) (at.x - cameraPos.x), (float) (at.y - cameraPos.y), (float) (at.z - cameraPos.z), 1);
        VIEW.transform(clip);
        PROJECTION.transform(clip);
        float w = graphics.guiWidth();
        float h = graphics.guiHeight();
        float nx, ny;
        if (clip.w > 1.0E-4f) {
            nx = clip.x / clip.w;
            ny = -clip.y / clip.w;
            if (Math.abs(nx) <= 1 && Math.abs(ny) <= 1) return;
        } else {
            nx = -clip.x;
            ny = clip.y;
        }
        float len = Math.max(Math.abs(nx), Math.abs(ny));
        if (len < 1.0E-4f) return;
        nx /= len;
        ny /= len;
        float cx = w / 2 + nx * (w / 2 - WARN_INSET);
        float cy = h / 2 + ny * (h / 2 - WARN_INSET);
        float angle = (float) Math.atan2(ny, nx);
        float pulse = 0.65f + 0.35f * Mth.sin(Util.getMillis() / 120f);
        int colour = (Math.round(255 * pulse) << 24) | WARN_RGB;
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(cx, cy, 0);
        pose.mulPose(new Quaternionf().rotateZ(angle));
        for (int i = 0; i < WARN_SIZE; i++) {
            graphics.fill(i - WARN_SIZE / 2, -(WARN_SIZE - i) / 2, i - WARN_SIZE / 2 + 1, (WARN_SIZE - i) / 2 + 1, colour);
        }
        pose.popPose();
    }
}
