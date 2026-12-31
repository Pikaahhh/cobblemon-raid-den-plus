package dev.raiddenplus.screen;

import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.api.types.ElementalType;
import com.cobblemon.mod.common.pokemon.Species;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.*;
import dev.raiddenplus.megaden.MegaDens;
import dev.raiddenplus.ui.CardShape;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.*;
import java.util.function.IntUnaryOperator;

abstract class RaidCardScreen extends RaidScreen {
    static final int CARD_WIDTH = 320;
    static final int CARD_HEIGHT = 186;
    static final int LEFT_MARGIN = 12;
    static final int TEXT_X = LEFT_MARGIN + 16 + 4;
    static final int CONTENT_Y = 30;
    static final int GAP = 4;
    static final int ROW_HEIGHT = 18;
    static final int LIST_OFFSET_Y = 13;

    static final int ICON_SIZE = 32;
    static final int ICON_X = CARD_WIDTH - 10 - ICON_SIZE;
    static final int ICON_Y = 8;

    static final int NAME_OFFSET_Y = 5;
    static final int BOX_PADDING = 4;
    static final int HINT_Y = CARD_HEIGHT - 15;
    private static final int TITLE_Y = 7;
    private static final int RULE_OFFSET_Y = 10;
    private static final int STRIPE_X = 468;
    private static final int STRIPE_WIDTH = 3;
    private static final int BAND_X = 87;
    private static final int BAND_WIDTH = CARD_WIDTH - BAND_X;
    private static final int SCREEN_MARGIN = 18;
    private static final int BOSS_CENTRE_X = 240;
    private static final int STAR_Y = CARD_HEIGHT - 22;
    private static final int LEVEL_Y = STAR_Y - 10;
    private static final float WINDOW_WIDTH_SHARE = 0.66f;
    private static final int[] ROW_INSETS = CardShape.getCornerInsets(CARD_HEIGHT, 11);

    private static final ResourceLocation MEGA_GAUGE = RaidDenPlus.id("textures/gui/megafight/mega_gauge.png");
    private static final int GAUGE_CELL_SIZE = 72;
    private static final int SYMBOL_U = GAUGE_CELL_SIZE + 24;
    private static final int SYMBOL_V = 19;

    public static final String[] ARROW_PIXELS = {"#...", "##..", "###.", "####", "###.", "##..", "#..."};
    public static final int ARROW_OFFSET_X = 6;
    private static final String[] TICK_PIXELS = {".....#", "....##", "#..##.", "####..", ".##..."};

    CardLook look = CardLook.TERA;
    CardLook.BossBand band = look.band();
    int cardX, cardY;
    private @Nullable RaidModel boss;
    private String hovered = "";
    private boolean hasDrawn;

    RaidCardScreen(Component title) { super(title); }

    @Override
    protected void init() {
        Window window = minecraft.getWindow();
        int scale = Math.max(1, Math.min(Math.round(WINDOW_WIDTH_SHARE * window.getWidth() / CARD_WIDTH),
                window.getHeight() / (CARD_HEIGHT + 2 * SCREEN_MARGIN)));
        designScale = scale / (float) window.getGuiScale();
        cardX = (Math.round(width / designScale) - CARD_WIDTH) / 2;
        cardY = (Math.round(height / designScale) - CARD_HEIGHT) / 2;
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderTransparentBackground(graphics);
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        clickSpots.clear();
        graphics.pose().pushPose();
        graphics.pose().scale(designScale, designScale, 1f);
        graphics.pose().translate(cardX, cardY, 0);
        drawCard(graphics, (int) Math.floor(mouseX / designScale) - cardX, (int) Math.floor(mouseY / designScale) - cardY);
        graphics.pose().popPose();
    }

    abstract void drawCard(GuiGraphics graphics, int mouseX, int mouseY);

    void addClickSpot(float x, float y, float areaWidth, float areaHeight, boolean quiet, Runnable action) {
        clickSpots.add(new ClickSpot(cardX + x, cardY + y, areaWidth, areaHeight, action, quiet));
    }

    // If something is already under the mouse when this opens it doesn't make a sound
    void setHovered(String nowHovered) {
        if (hasDrawn && !nowHovered.isEmpty() && !nowHovered.equals(hovered)) playMoveSound();
        hovered = nowHovered;
        hasDrawn = true;
    }

    // The scissor in GuiGraphics only takes whole GUI pixels and the card doesn't line up with those
    void enableCardScissor(GuiGraphics graphics, int x0, int y0, int x1, int y1) {
        Matrix4f matrix = graphics.pose().last().pose();
        Vector3f topLeft = matrix.transformPosition(x0, y0, 0, new Vector3f());
        Vector3f bottomRight = matrix.transformPosition(x1, y1, 0, new Vector3f());
        Window window = minecraft.getWindow();
        double guiScale = window.getGuiScale();
        int left = (int) Math.round(topLeft.x * guiScale);
        int top = (int) Math.round(topLeft.y * guiScale);
        int right = (int) Math.round(bottomRight.x * guiScale);
        int bottom = (int) Math.round(bottomRight.y * guiScale);
        graphics.flush();
        RenderSystem.enableScissor(left, window.getHeight() - bottom, Math.max(0, right - left), Math.max(0, bottom - top));
    }

    void disableCardScissor(GuiGraphics graphics) {
        graphics.flush();
        RenderSystem.disableScissor();
    }

    void drawBackground(GuiGraphics graphics, CardLook look, int stars, IntUnaryOperator bandStart) {
        this.look = look;
        band = look.getBand(stars);
        // Drawing every row by itself is slow so each texture gets one draw instead
        BufferBuilder background = RaidGui.begin();
        for (int y = 0; y < CARD_HEIGHT; y++) {
            RaidGui.addQuad(graphics, background, ROW_INSETS[y], y, ROW_INSETS[y], y, CARD_WIDTH - 2 * ROW_INSETS[y], 1, CARD_WIDTH,
                    CARD_HEIGHT);
        }

        RaidGui.draw(background, look.background(), -1);
        graphics.drawManaged(() -> {
            BufferBuilder rows = RaidGui.begin();
            for (int y = 0; y < CARD_HEIGHT; y++) {
                int startX = Math.max(bandStart.applyAsInt(y), ROW_INSETS[y]);
                int endX = Math.min(STRIPE_X - 1 - y, CARD_WIDTH - ROW_INSETS[y]);
                if (band.texture() != null) {
                    RaidGui.addQuad(graphics, rows, startX, y, Math.max(0, startX - BAND_X), y, endX - startX, 1, BAND_WIDTH, CARD_HEIGHT);
                } else if (endX > startX) graphics.fill(startX, y, endX, y + 1, CardLook.CREAM);
            }
            RaidGui.draw(rows, band.texture(), -1);
            BufferBuilder rims = RaidGui.begin();
            for (int y = 0; y < CARD_HEIGHT; y++) {
                int right = CARD_WIDTH - ROW_INSETS[y];
                drawRim(graphics, rims, Math.max(bandStart.applyAsInt(y), ROW_INSETS[y]), Math.min(bandStart.applyAsInt(y - 1) + 1, right),
                        y, 0, band.rimColour());
                drawRim(graphics, rims, Math.max(STRIPE_X - 1 - y, ROW_INSETS[y]), Math.min(STRIPE_X - 1 - y + STRIPE_WIDTH, right), y, 1,
                        band.cornerColour());
            }
            RaidGui.draw(rims, CardLook.MEGA_RIM_TEXTURE, -1);
        });
    }

    private void drawRim(GuiGraphics graphics, BufferBuilder rims, int startX, int endX, int y, int u, int colour) {
        if (look == CardLook.MEGA) {
            for (int x = startX; x < endX; x++) RaidGui.addQuad(graphics, rims, x, y, u, y, 1, 1, 2, CARD_HEIGHT);
        } else if (endX > startX) graphics.fill(startX, y, endX, y + 1, colour);
    }

    void drawIcon(GuiGraphics graphics, String species, Collection<String> aspects, @Nullable String tera) {
        ResourceLocation teraIcon = PokemonIcons.getTeraIcon(tera);
        if (look == CardLook.MAX) drawTypeIcons(graphics, species, aspects);
        else if (look == CardLook.MEGA) {
            graphics.blit(MEGA_GAUGE, ICON_X + 4, ICON_Y, SYMBOL_U, SYMBOL_V, 24, 31, GAUGE_CELL_SIZE * 18, GAUGE_CELL_SIZE);
        } else if (teraIcon != null) graphics.blit(teraIcon, ICON_X, ICON_Y, 0f, 0f, ICON_SIZE, ICON_SIZE, ICON_SIZE, ICON_SIZE);
    }

    private static void drawTypeIcons(GuiGraphics graphics, String species, Collection<String> aspects) {
        ResourceLocation id = ResourceLocation.tryParse(species);
        Species speciesData = id == null ? null : PokemonSpecies.getByIdentifier(id);
        if (speciesData == null) return;
        List<ElementalType> types = new ArrayList<>();
        speciesData.getForm(new HashSet<>(aspects)).getTypes().forEach(types::add);
        int x = ICON_X + ICON_SIZE - 24;
        for (ElementalType type : types.reversed()) {
            PokemonIcons.drawTypeIcon(graphics, type, x, ICON_Y, 24);
            x -= 26;
        }
    }

    void drawCardTitle(GuiGraphics graphics, String text) {
        int lessSpacing = LEFT_MARGIN + CardShape.getHeadingWidth(font, text) * 2 > ICON_X - GAP ? 1 : 0;
        CardShape.drawHeading(graphics, font, text, LEFT_MARGIN, TITLE_Y, look.textColour(), 2f, lessSpacing);
    }

    void drawHeading(GuiGraphics graphics, String key, int y, int right) {
        CardShape.drawHeading(graphics, font, Component.translatable(key).getString(), LEFT_MARGIN, y, look.textColour(), 1f);
        graphics.fill(LEFT_MARGIN, y + RULE_OFFSET_Y, right, y + RULE_OFFSET_Y + 1, look.ruleColour());
    }

    Component cutToFit(Component text, int maxWidth) {
        if (font.width(text) <= maxWidth) return text;
        return Component.literal(font.plainSubstrByWidth(text.getString(), Math.max(0, maxWidth - font.width("…"))).stripTrailing() + "…");
    }

    void drawPickedBox(GuiGraphics graphics, Component label, int textX, int x0, int x1, int y0, int y1, int textY) {
        drawBox(graphics, x0, y0, x1, y1, look.pickedColour(), 1);
        graphics.fill(x0 + 1, y1 - 1, x1 - 1, y1, look.pickedEdgeColour());
        drawPixels(graphics, ARROW_PIXELS, x0 - ARROW_OFFSET_X, textY, 1, CardLook.GOLD);
        graphics.drawString(font, label, textX, textY, look.darkTextColour(), false);
    }

    static void drawTick(GuiGraphics graphics, int x, int y) {
        drawPixels(graphics, TICK_PIXELS, x + 1, y + 1, 1, 0xFF173D1E);
        drawPixels(graphics, TICK_PIXELS, x, y, 1, 0xFF56DC6E);
    }

    boolean drawKeyHint(GuiGraphics graphics, int mouseX, int mouseY, String key, @Nullable String label, Runnable action) {
        Component keyText = Component.translatable(key);
        int hintWidth = font.width(keyText) + 3;
        graphics.fill(LEFT_MARGIN, HINT_Y, LEFT_MARGIN + hintWidth, HINT_Y + 10, look.textColour());
        graphics.fill(LEFT_MARGIN, HINT_Y + 9, LEFT_MARGIN + hintWidth, HINT_Y + 10, look.ruleColour());
        graphics.drawString(font, keyText, LEFT_MARGIN + 2, HINT_Y + 1, look.darkTextColour(), false);
        if (label != null) {
            Component labelText = Component.translatable(label);
            graphics.drawString(font, labelText, LEFT_MARGIN + hintWidth + 3, HINT_Y + 1, look.textColour(), true);
            hintWidth += 3 + font.width(labelText);
        }
        addClickSpot(LEFT_MARGIN, HINT_Y, hintWidth, 10, false, action);
        return isOver(mouseX, mouseY, LEFT_MARGIN, HINT_Y, hintWidth, 10);
    }

    boolean drawBackHint(GuiGraphics graphics, int mouseX, int mouseY) {
        return drawKeyHint(graphics, mouseX, mouseY, "raid_den_plus.screen.key.back", "raid_den_plus.screen.back", this::onClose);
    }

    void drawLobbyCard(GuiGraphics graphics, SvRaidLobby.State state, IntUnaryOperator bandStart) {
        String title = "raid_lobby.title";
        if (state.raidType().equals(MaxRaids.STELLAR)) {
            drawBackground(graphics, CardLook.MAX, 0, y -> RaidLobbyScreen.BAND_TOP_X - y);
            title = "max_raid.lobby.title";
        } else if (state.raidType().equals(MegaDens.MAP_CARD)) {
            drawBackground(graphics, CardLook.MEGA, 0, bandStart);
            title = "mega_raid.lobby.title";
        } else {
            drawBackground(graphics, CardLook.TERA, state.stars(), bandStart);
        }
        drawCardTitle(graphics, Component.translatable("raid_den_plus." + title).getString());
    }

    void drawLobbyBoss(GuiGraphics graphics, SvRaidLobby.State state) {
        drawIcon(graphics, state.bossSpecies(), state.bossAspects(), SvRaidStars.getShownTera(state.raidType(), state.stars(), false));
        if (boss == null || !boss.matches(state.bossSpecies(), state.bossAspects())) {
            boss = RaidModel.create(state.bossSpecies(), state.bossAspects());
        }
        if (boss != null) drawBoss(graphics, boss, LEVEL_Y - 3, 2 * (CARD_WIDTH - 6 - BOSS_CENTRE_X), 118, look.silhouetteColour());
        if (state.bossLevel() > 0) {
            Component level = Component.translatable("cobblemon.label.lv", state.bossLevel());
            boolean dark = look != CardLook.TERA || state.stars() == 6;
            drawText(graphics, level, BOSS_CENTRE_X - font.width(level) / 2, LEVEL_Y,
                    dark ? look.textColour() : look.darkTextColour(), dark, 1f);
        }
        String stars = "★".repeat(Math.max(1, state.stars()));
        drawText(graphics, Component.literal(stars), BOSS_CENTRE_X - (font.width(stars) * 2 - 2) / 2, STAR_Y, band.starColour(), true, 2f);
    }

    void drawBoss(GuiGraphics graphics, RaidModel model, int feetY, int maxWidth, int maxHeight, int silhouetteColour) {
        enableCardScissor(graphics, 0, 0, CARD_WIDTH, CARD_HEIGHT);
        model.draw(graphics, BOSS_CENTRE_X, feetY, maxWidth, maxHeight, silhouetteColour);
        disableCardScissor(graphics);
    }
}
