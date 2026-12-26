package dev.raiddenplus.screen;

import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.api.types.ElementalType;
import com.cobblemon.mod.common.pokemon.Species;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.ui.CardShape;
import dev.raiddenplus.ui.UiColours;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.IntUnaryOperator;

/** The raid card the lobby, invite and rewards screens are drawn on. */
abstract class RaidCardScreen extends DesignScreen {
    static final int CW = 320;
    static final int CH = 186;
    static final int RADIUS = 11;
    static final int ML = 12;
    static final int TEXT_X = ML + 16 + 4;
    static final int TITLE_Y = 7;
    static final int CONTENT_Y = 30;
    static final int GAP = 4;
    static final int ROW_H = 18;
    static final int RULE_DY = 10;
    static final int LIST_DY = 13;
    static final int ICON = 32;
    static final int ICON_X = CW - 10 - ICON;
    static final int ICON_Y = 8;
    static final int BOSS_CX = 240;
    static final int BAND_Y0 = 0;
    static final int STRIPE = 468;
    static final int GALAXY_X = 87;
    static final int GALAXY_W = CW - GALAXY_X;
    static final float SHARE = 0.66f;
    static final int MARGIN = 18;

    static final int CREAM = 0xFF000000 | UiColours.CREAM_LIGHT;
    static final int CREAM_DARK = 0xFF000000 | UiColours.CREAM_DARK;
    static final int GOLD = 0xFF000000 | UiColours.GOLD;
    static final int INK_DARK = 0xFF000000 | UiColours.OUTLINE_DARK;
    static final int DOTS = 0xFF000000 | UiColours.TEAL_DARK;
    static final int TRACK = 0xFF000000 | UiColours.TEAL_NIGHT;
    static final int RIM = 0xFF000000 | UiColours.CARD_RIM;
    static final int SIX_RIM = 0xFFB8B4E8;
    static final int SIX_CORNER = 0xFF5C6497;
    static final int SEVEN_RIM = 0xFFFFE08A;
    static final int SEVEN_CORNER = 0xFFFFB000;
    static final int STARS_GOLD = 0xFFFFC83C;
    static final int STARS_PINK = 0xFFF447AA;
    static final int STARS_BLUE = 0xFF39A8EF;

    static final ResourceLocation WASH = CardShape.WASH;
    static final ResourceLocation SIX = RaidDenPlus.id("textures/gui/sv_raid/ui/band_six.png");
    static final ResourceLocation SEVEN = RaidDenPlus.id("textures/gui/sv_raid/ui/band_seven.png");
    static final ResourceLocation MAX = RaidDenPlus.id("textures/gui/sv_raid/ui/band_max.png");
    static final ResourceLocation MAX_WASH = RaidDenPlus.id("textures/gui/sv_raid/ui/card_wash_max.png");
    static boolean plum;
    static final ResourceLocation MEGA_WASH = RaidDenPlus.id("textures/gui/sv_raid/ui/card_wash_mega.png");
    static final ResourceLocation MEGA_BAND = RaidDenPlus.id("textures/gui/sv_raid/ui/band_mega.png");
    static final ResourceLocation MEGA_RIM = RaidDenPlus.id("textures/gui/sv_raid/ui/rim_mega.png");
    static boolean mega;
    static final ResourceLocation MEGA_GAUGE = RaidDenPlus.id("textures/gui/megafight/mega_gauge.png");
    private static final int GAUGE_CELL = 72;
    private static final int GAUGE_CELLS = 18;
    private static final int CELL_SYMBOL = 1;
    private static final int SYMBOL_U = 24;
    private static final int SYMBOL_V = 19;
    private static final int SYMBOL_W = 24;
    private static final int SYMBOL_H = 31;
    static final int MEGA_CREAM = 0xFFFCEAF6;
    static final int MEGA_CREAM_DARK = 0xFFE2BED6;
    static final int MEGA_DIM = 0xFFC59CBF;
    static final int MEGA_INK = 0xFF3A0F33;
    static final int MEGA_BOX = 0xFFFADCEC;
    static final int MEGA_BOX_DARK = 0xFFE0B0CF;
    static final int MEGA_SLOT_RIM = 0xFF2E0E36;
    static final int MEGA_SLOT_BG = 0xFF5A1E62;
    static final int MEGA_DOTS = 0xFF6A2A72;
    static final int MEGA_TRACK = 0xFF1A0620;
    static final int MEGA_SILHOUETTE = 0xFF14040F;
    private static final int MAX_RIM = 0xFFFF9CD2;
    private static final int MAX_CORNER = 0xFFC83C8C;
    private static final Set<String> TERA_ICONS = Set.of("bug", "dark", "dragon", "electric", "fairy", "fighting", "fire", "flying",
            "ghost", "grass", "ground", "ice", "normal", "poison", "psychic", "rock", "steel", "stellar", "water");
    static final int[] INSET = CardShape.insets(CH, RADIUS);

    int ox, oy;

    RaidCardScreen(Component title) {
        super(title);
    }

    @Override
    protected void init() {
        super.init();
        Window window = minecraft.getWindow();
        int scale = Math.max(1, Math.min(Math.round(SHARE * window.getWidth() / CW), window.getHeight() / (CH + 2 * MARGIN)));
        fit = scale / (float) window.getGuiScale();
        designW = Math.round(width / fit);
        designH = Math.round(height / fit);
        ox = (designW - CW) / 2;
        oy = (designH - CH) / 2;
    }

    @Override
    boolean card() {
        return true;
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderTransparentBackground(graphics);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    final void draw(GuiGraphics graphics, int mx, int my, float partialTick) {
        graphics.pose().pushPose();
        graphics.pose().translate(ox, oy, 0);
        drawCard(graphics, mx - ox, my - oy, partialTick);
        graphics.pose().popPose();
    }

    abstract void drawCard(GuiGraphics graphics, int mx, int my, float partialTick);

    void spot(float x, float y, float w, float h, Runnable action) {
        spots.add(new Spot(ox + x, oy + y, w, h, action));
    }

    void scissor(GuiGraphics graphics, int x0, int y0, int x1, int y1) {
        Matrix4f m = graphics.pose().last().pose();
        Vector3f a = m.transformPosition(x0, y0, 0, new Vector3f());
        Vector3f b = m.transformPosition(x1, y1, 0, new Vector3f());
        Window window = minecraft.getWindow();
        double gui = window.getGuiScale();
        int left = (int) Math.round(a.x * gui);
        int top = (int) Math.round(a.y * gui);
        int right = (int) Math.round(b.x * gui);
        int bottom = (int) Math.round(b.y * gui);
        graphics.flush();
        RenderSystem.enableScissor(left, window.getHeight() - bottom, Math.max(0, right - left), Math.max(0, bottom - top));
    }

    void endScissor(GuiGraphics graphics) {
        graphics.flush();
        RenderSystem.disableScissor();
    }

    private static final int STEP = 1;
    private static final int RIM_W = 1;
    private static final int STRIPE_W = 3;

    private static int step(IntUnaryOperator slash, int y) {
        return Math.floorDiv(slash.applyAsInt(Math.floorDiv(y, STEP) * STEP + STEP / 2), STEP) * STEP;
    }

    private static int stripe(int y) {
        return STRIPE - STEP - Math.floorDiv(y, STEP) * STEP;
    }

    private static void rim(GuiGraphics graphics, IntUnaryOperator slash, int y, int colour) {
        int[] span = rimSpan(slash, y);
        if (span[1] > span[0]) graphics.fill(span[0], y, span[1], y + 1, colour);
    }

    private static int[] rimSpan(IntUnaryOperator slash, int y) {
        int s = step(slash, y);
        int w = RIM_W;
        int end = s + w;
        if (Math.floorMod(y, STEP) < w) end = Math.max(end, step(slash, y - STEP) + w);
        return new int[]{Math.max(s, INSET[y]), Math.min(end, CW - INSET[y])};
    }

    void background(GuiGraphics graphics, int stars, IntUnaryOperator slash) {
        plum = false;
        mega = false;
        for (int y = 0; y < CH; y++) {
            int a = INSET[y];
            graphics.blit(WASH, a, y, a, y, CW - 2 * a, 1, CW, CH);
        }
        ResourceLocation galaxy = stars >= 7 ? SEVEN : stars == 6 ? SIX : null;
        int rim = stars >= 7 ? SEVEN_RIM : stars == 6 ? SIX_RIM : RIM;
        int corner = stars >= 7 ? SEVEN_CORNER : stars == 6 ? SIX_CORNER : RIM;
        for (int y = BAND_Y0; y < CH; y++) {
            int lo = INSET[y];
            int hi = CW - INSET[y];
            int s = step(slash, y);
            int x0 = Math.max(s, lo);
            int x1 = Math.min(stripe(y), hi);
            if (x1 > x0) {
                if (galaxy != null) {
                    graphics.blit(galaxy, x0, y, Math.max(0, x0 - GALAXY_X), y, x1 - x0, 1, GALAXY_W, CH);
                } else {
                    graphics.fill(x0, y, x1, y + 1, CREAM);
                }
            }
            rim(graphics, slash, y, rim);
        }
        for (int y = 0; y < CH; y++) {
            int x0 = Math.max(stripe(y), INSET[y]);
            int x1 = Math.min(stripe(y) + STRIPE_W, CW - INSET[y]);
            if (x1 > x0) graphics.fill(x0, y, x1, y + 1, corner);
        }
    }

    void maxBackground(GuiGraphics graphics, IntUnaryOperator slash) {
        plum = true;
        mega = false;
        for (int y = 0; y < CH; y++) {
            int a = INSET[y];
            graphics.blit(MAX_WASH, a, y, a, y, CW - 2 * a, 1, CW, CH);
        }
        for (int y = 0; y < CH; y++) {
            int lo = INSET[y];
            int hi = CW - INSET[y];
            int s = step(slash, y);
            int x0 = Math.max(s, lo);
            int x1 = Math.min(stripe(y), hi);
            if (x1 > x0) graphics.blit(MAX, x0, y, Math.max(0, x0 - GALAXY_X), y, x1 - x0, 1, GALAXY_W, CH);
            rim(graphics, slash, y, MAX_RIM);
        }
        for (int y = 0; y < CH; y++) {
            int x0 = Math.max(stripe(y), INSET[y]);
            int x1 = Math.min(stripe(y) + STRIPE_W, CW - INSET[y]);
            if (x1 > x0) graphics.fill(x0, y, x1, y + 1, MAX_CORNER);
        }
    }

    void megaBackground(GuiGraphics graphics, IntUnaryOperator slash) {
        plum = false;
        mega = true;
        for (int y = 0; y < CH; y++) {
            int a = INSET[y];
            graphics.blit(MEGA_WASH, a, y, a, y, CW - 2 * a, 1, CW, CH);
        }
        for (int y = 0; y < CH; y++) {
            int lo = INSET[y];
            int hi = CW - INSET[y];
            int s = step(slash, y);
            int x0 = Math.max(s, lo);
            int x1 = Math.min(stripe(y), hi);
            if (x1 > x0) graphics.blit(MEGA_BAND, x0, y, Math.max(0, x0 - GALAXY_X), y, x1 - x0, 1, GALAXY_W, CH);
            int[] span = rimSpan(slash, y);
            if (span[1] > span[0]) graphics.blit(MEGA_RIM, span[0], y, span[1] - span[0], 1, 0, y, 1, 1, 2, CH);
        }
        for (int y = 0; y < CH; y++) {
            int x0 = Math.max(stripe(y), INSET[y]);
            int x1 = Math.min(stripe(y) + STRIPE_W, CW - INSET[y]);
            if (x1 > x0) graphics.blit(MEGA_RIM, x0, y, x1 - x0, 1, 1, y, 1, 1, 2, CH);
        }
    }

    static void megaSymbol(GuiGraphics graphics) {
        graphics.blit(MEGA_GAUGE, ICON_X + (ICON - SYMBOL_W) / 2, ICON_Y + (ICON - SYMBOL_H) / 2, CELL_SYMBOL * GAUGE_CELL + SYMBOL_U,
                SYMBOL_V, SYMBOL_W, SYMBOL_H, GAUGE_CELL * GAUGE_CELLS, GAUGE_CELL);
    }

    static int cream() {
        return mega ? MEGA_CREAM : CREAM;
    }

    static int creamDark() {
        return mega ? MEGA_CREAM_DARK : CREAM_DARK;
    }

    static int dim() {
        return mega ? MEGA_DIM : DIM;
    }

    static int ink() {
        return mega ? MEGA_INK : INK_DARK;
    }

    static int boxColour() {
        return mega ? MEGA_BOX : CREAM;
    }

    static int boxDark() {
        return mega ? MEGA_BOX_DARK : CREAM_DARK;
    }

    static void marker(GuiGraphics graphics, int x, int y, String[] arrow) {
        sprite(graphics, arrow, x, y, 1, GOLD);
    }

    static void typeIcons(GuiGraphics graphics, String species, Collection<String> aspects) {
        ResourceLocation id = ResourceLocation.tryParse(species);
        Species kind = id == null ? null : PokemonSpecies.getByIdentifier(id);
        if (kind == null) return;
        int right = ICON_X + ICON;
        int size = 24;
        int i = 0;
        List<ElementalType> types = new ArrayList<>();
        for (ElementalType type : kind.getForm(new HashSet<>(aspects)).getTypes()) {
            types.add(type);
        }
        for (int k = types.size() - 1; k >= 0; k--) {
            PokemonDrawing.typeIcon(graphics, types.get(k), right - size - (size + 2) * i++, ICON_Y, size);
        }
    }

    static void teraIcon(GuiGraphics graphics, String tera) {
        if (tera == null || !TERA_ICONS.contains(tera)) return;
        ResourceLocation icon = ResourceLocation.fromNamespaceAndPath("mega_showdown", "textures/gui/summary/tera_types/" + tera + ".png");
        graphics.blit(icon, ICON_X, ICON_Y, 0f, 0f, ICON, ICON, ICON, ICON);
    }

    void level(GuiGraphics graphics, int level, int cx, int y, boolean dark) {
        Component text = Component.translatable("cobblemon.label.lv", level);
        text(graphics, text, cx - font.width(text) / 2, y, dark ? cream() : INK_DARK, dark, 1f);
    }

    void stars(GuiGraphics graphics, int stars, int cx, int y) {
        stars(graphics, stars, cx, y, false);
    }

    void stars(GuiGraphics graphics, int stars, int cx, int y, boolean max) {
        String row = STAR.repeat(Math.max(1, stars));
        int w = font.width(row) * 2 - 2;
        text(graphics, Component.literal(row), cx - w / 2, y,
                max ? STARS_GOLD : stars >= 7 ? STARS_BLUE : stars == 6 ? STARS_PINK : STARS_GOLD, true, 2f);
    }

    float heading(GuiGraphics graphics, String text, float x, float y, int colour, float scale) {
        return CardShape.heading(graphics, font, text, x, y, colour, scale);
    }

    void cardTitle(GuiGraphics graphics, String text) {
        int tighter = ML + CardShape.headingWidth(font, text) * 2 > ICON_X - GAP ? 1 : 0;
        CardShape.heading(graphics, font, text, ML, TITLE_Y, cream(), 2f, tighter);
    }

    Component cut(Component text, int room) {
        if (font.width(text) <= room) return text;
        return Component.literal(font.plainSubstrByWidth(text.getString(), Math.max(0, room - font.width("…"))).stripTrailing() + "…");
    }

    static void dotted(GuiGraphics graphics, int x0, int x1, int y) {
        for (int x = x0; x < x1; x += 2) {
            graphics.fill(x, y, x + 1, y + 1, mega ? MEGA_DOTS : plum ? 0xFF8A4C92 : DOTS);
        }
    }

    int keyCap(GuiGraphics graphics, Component key, Component label, int x, int y) {
        int kw = font.width(key) + 3;
        graphics.fill(x, y, x + kw, y + 10, cream());
        graphics.fill(x, y + 9, x + kw, y + 10, creamDark());
        graphics.drawString(font, key, x + 2, y + 1, ink(), false);
        graphics.drawString(font, label, x + kw + 3, y + 1, cream(), true);
        return kw + 3 + font.width(label);
    }
}
