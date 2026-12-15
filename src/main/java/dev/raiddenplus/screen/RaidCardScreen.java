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

/**
 * The raid card the lobby, invite and rewards screens are drawn on (RaidLobbyScreen, RaidInviteScreen, RaidRewardsScreen).
 * <ul>
 * <li>One 320 x 186 card in the middle of the window at a whole number of window pixels per card pixel (SCALE: about two thirds of
 *     the window's width, with room under it for the rewards' prompt), so Minecraft's font is drawn 1:1 on its pixels. Behind it
 *     only vanilla's inventory dim (Screen's transparent background), no blur.</li>
 * <li>Round corners: a real quarter circle of RADIUS, the fill's own pixel curve (INSET, ui.CardShape), no outline or bevel.</li>
 * <li>Left: a slate wash (textures/gui/sv_raid/ui/card_wash.png). Right: the band from each screen's slash to the corner stripe:
 *     cream for 1 to 5 stars with a tan rim on the slash, a galaxy for 6 (pink) and 7 (blue) stars (band_six.png / band_seven.png);
 *     past the band the slate again, with the corner stripe.</li>
 * <li>The Tera type: Mega Showdown's full-colour Tera icon (mega_showdown:textures/gui/summary/tera_types), 32 x 32 at ICON_X,
 *     ICON_Y.</li>
 * </ul>
 * Everything is drawn in card pixels with (0, 0) at the card's top left (drawCard); click areas go through spot, which puts them
 * back in DesignScreen's design pixels.
 */
abstract class RaidCardScreen extends DesignScreen {
    // ------------------------------------------------------------------------------------------------ layout (card pixels)
    /** The card and its corner radius. */
    static final int CW = 320, CH = 186, RADIUS = 11;
    /** The shared grid: the left edge (title, button box, headers, heads, item icons), the text column (labels, names, reward names),
     *  the title's top, where the content starts, the gap before a header, a list row. */
    static final int ML = 12, TEXT_X = ML + 16 + 4, TITLE_Y = 7, CONTENT_Y = 30, GAP = 4, ROW_H = 18;
    /** The header's underline: 10 below its top, 1 tall; a list starts 13 below the header's top. */
    static final int RULE_DY = 10, LIST_DY = 13;
    /** The Tera icon: the same top and right margin on every card. */
    static final int ICON = 32, ICON_X = CW - 10 - ICON, ICON_Y = 8;
    /** The Pokémon's axis in the band. */
    static final int BOSS_CX = 240;
    /** The band starts on row BAND_Y0 and ends at the corner stripe, about STRIPE - y; the galaxy texture
     *  covers card x GALAXY_X to the right edge. */
    static final int BAND_Y0 = 0, STRIPE = 468, GALAXY_X = 87, GALAXY_W = CW - GALAXY_X;
    /** The card's share of the window's width, and the card pixels kept free above and below it (the rewards' prompt). */
    static final float SHARE = 0.66f;
    static final int MARGIN = 18;

    // ------------------------------------------------------------------------------------------------ colours
    static final int CREAM = 0xFF000000 | UiColours.CREAM_LIGHT, CREAM_DARK = 0xFF000000 | UiColours.CREAM_DARK, GOLD = 0xFF000000 | UiColours.GOLD;
    static final int INK_DARK = 0xFF000000 | UiColours.OUTLINE_DARK, DOTS = 0xFF000000 | UiColours.TEAL_DARK, TRACK = 0xFF000000 | UiColours.TEAL_NIGHT;
    /** The cream band's rim and corner stripe. */
    static final int RIM = 0xFF000000 | UiColours.CARD_RIM;
    static final int SIX_RIM = 0xFFB8B4E8, SIX_CORNER = 0xFF5C6497, SEVEN_RIM = 0xFFFFE08A, SEVEN_CORNER = 0xFFFFB000;
    /** The stars: gold for 1 to 5, Scarlet and Violet's pink for 6 and blue for 7. */
    static final int STARS_GOLD = 0xFFFFC83C, STARS_PINK = 0xFFF447AA, STARS_BLUE = 0xFF39A8EF;

    static final ResourceLocation WASH = CardShape.WASH, SIX = RaidDenPlus.id("textures/gui/sv_raid/ui/band_six.png"),
            SEVEN = RaidDenPlus.id("textures/gui/sv_raid/ui/band_seven.png"), MAX = RaidDenPlus.id("textures/gui/sv_raid/ui/band_max.png");
    /** The Max raid card's plum wash, and whether the card drawn last was a Max one. */
    static final ResourceLocation MAX_WASH = RaidDenPlus.id("textures/gui/sv_raid/ui/card_wash_max.png");
    static boolean plum;
    private static final int MAX_RIM = 0xFFFF9CD2, MAX_CORNER = 0xFFC83C8C;
    private static final Set<String> TERA_ICONS = Set.of("bug", "dark", "dragon", "electric", "fairy", "fighting", "fire", "flying", "ghost", "grass",
            "ground", "ice", "normal", "poison", "psychic", "rock", "steel", "stellar", "water");
    /** Each row's first pixel inside the round corners (its last is CW - 1 - INSET[y]). */
    static final int[] INSET = CardShape.insets(CH, RADIUS);

    /** The card's top left, in design pixels. */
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

    /** Vanilla's inventory dim behind the card, nothing else. */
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

    /** Draws the screen in card pixels (mx, my too). */
    abstract void drawCard(GuiGraphics graphics, int mx, int my, float partialTick);

    /** A click area in card pixels. */
    void spot(float x, float y, float w, float h, Runnable action) {
        spots.add(new Spot(ox + x, oy + y, w, h, action));
    }

    /**
     * A scissor in card pixels. GuiGraphics' scissor is in GUI pixels and ignores the pose, so the box goes through the pose's fit
     * and the card's offset to whole window pixels (exact, since the card is a whole number of window pixels per card pixel). Ends
     * with endScissor.
     */
    void scissor(GuiGraphics graphics, int x0, int y0, int x1, int y1) {
        Matrix4f m = graphics.pose().last().pose();
        Vector3f a = m.transformPosition(x0, y0, 0, new Vector3f()), b = m.transformPosition(x1, y1, 0, new Vector3f());
        Window window = minecraft.getWindow();
        double gui = window.getGuiScale();
        int left = (int) Math.round(a.x * gui), top = (int) Math.round(a.y * gui), right = (int) Math.round(b.x * gui), bottom = (int) Math.round(b.y * gui);
        graphics.flush();
        RenderSystem.enableScissor(left, window.getHeight() - bottom, Math.max(0, right - left), Math.max(0, bottom - top));
    }

    void endScissor(GuiGraphics graphics) {
        graphics.flush();
        RenderSystem.disableScissor();
    }

    // ------------------------------------------------------------------------------------------------ the card

    /** The slash, its rim and the corner stripe go in steps of the round corners' own pixel; the rim and stripe are this wide. */
    private static final int STEP = 1, RIM_W = 1, STRIPE_W = 3;

    private static int step(IntUnaryOperator slash, int y) {
        return Math.floorDiv(slash.applyAsInt(Math.floorDiv(y, STEP) * STEP + STEP / 2), STEP) * STEP;
    }

    private static int stripe(int y) {
        return STRIPE - STEP - Math.floorDiv(y, STEP) * STEP;
    }

    /** The slash's rim on row y: up the step's side and, on its first rows, along its top to the step before. */
    private static void rim(GuiGraphics graphics, IntUnaryOperator slash, int y, int colour) {
        int s = step(slash, y), w = RIM_W, end = s + w;
        if (Math.floorMod(y, STEP) < w) end = Math.max(end, step(slash, y - STEP) + w);
        int x0 = Math.max(s, INSET[y]), x1 = Math.min(end, CW - INSET[y]);
        if (x1 > x0) graphics.fill(x0, y, x1, y + 1, colour);
    }

    /** The card: the slate wash inside the round corners, the band from slash(y) with its rim, the corner stripe. */
    void background(GuiGraphics graphics, int stars, IntUnaryOperator slash) {
        plum = false;
        for (int y = 0; y < CH; y++) {
            int a = INSET[y];
            graphics.blit(WASH, a, y, a, y, CW - 2 * a, 1, CW, CH);
        }
        ResourceLocation galaxy = stars >= 7 ? SEVEN : stars == 6 ? SIX : null;
        int rim = stars >= 7 ? SEVEN_RIM : stars == 6 ? SIX_RIM : RIM, corner = stars >= 7 ? SEVEN_CORNER : stars == 6 ? SIX_CORNER : RIM;
        for (int y = BAND_Y0; y < CH; y++) {
            int lo = INSET[y], hi = CW - INSET[y], s = step(slash, y);
            int x0 = Math.max(s, lo), x1 = Math.min(stripe(y), hi);
            if (x1 > x0) {
                if (galaxy != null) graphics.blit(galaxy, x0, y, Math.max(0, x0 - GALAXY_X), y, x1 - x0, 1, GALAXY_W, CH);
                else graphics.fill(x0, y, x1, y + 1, CREAM);
            }
            rim(graphics, slash, y, rim);
        }
        for (int y = 0; y < CH; y++) {
            int x0 = Math.max(stripe(y), INSET[y]), x1 = Math.min(stripe(y) + STRIPE_W, CW - INSET[y]);
            if (x1 > x0) graphics.fill(x0, y, x1, y + 1, corner);
        }
    }

    /** The Max raid card: the storm's band with its pink rim (compat.MaxRaids). */
    void maxBackground(GuiGraphics graphics, IntUnaryOperator slash) {
        plum = true;
        for (int y = 0; y < CH; y++) {
            int a = INSET[y];
            graphics.blit(MAX_WASH, a, y, a, y, CW - 2 * a, 1, CW, CH);
        }
        for (int y = 0; y < CH; y++) {   // from the card's very top
            int lo = INSET[y], hi = CW - INSET[y], s = step(slash, y);
            int x0 = Math.max(s, lo), x1 = Math.min(stripe(y), hi);
            if (x1 > x0) graphics.blit(MAX, x0, y, Math.max(0, x0 - GALAXY_X), y, x1 - x0, 1, GALAXY_W, CH);
            rim(graphics, slash, y, MAX_RIM);
        }
        for (int y = 0; y < CH; y++) {
            int x0 = Math.max(stripe(y), INSET[y]), x1 = Math.min(stripe(y) + STRIPE_W, CW - INSET[y]);
            if (x1 > x0) graphics.fill(x0, y, x1, y + 1, MAX_CORNER);
        }
    }

    /** A Pokémon's own types where the Tera icon goes on a Tera raid's card. */
    static void typeIcons(GuiGraphics graphics, String species, Collection<String> aspects) {
        ResourceLocation id = ResourceLocation.tryParse(species);
        Species kind = id == null ? null : PokemonSpecies.getByIdentifier(id);
        if (kind == null) return;
        int right = ICON_X + ICON, size = 24, i = 0;
        List<ElementalType> types = new ArrayList<>();
        for (ElementalType type : kind.getForm(new HashSet<>(aspects)).getTypes()) types.add(type);
        for (int k = types.size() - 1; k >= 0; k--) PokemonDrawing.typeIcon(graphics, types.get(k), right - size - (size + 2) * i++, ICON_Y, size);
    }

    /** Mega Showdown's Tera type icon (nothing for a type it has none for). */
    static void teraIcon(GuiGraphics graphics, String tera) {
        if (tera == null || !TERA_ICONS.contains(tera)) return;
        ResourceLocation icon = ResourceLocation.fromNamespaceAndPath("mega_showdown", "textures/gui/summary/tera_types/" + tera + ".png");
        graphics.blit(icon, ICON_X, ICON_Y, 0f, 0f, ICON, ICON, ICON, ICON);
    }

    /** The stars, the ★ glyph at 2x with its drop shadow, centred on cx. */
    void stars(GuiGraphics graphics, int stars, int cx, int y) {
        stars(graphics, stars, cx, y, false);
    }

    /** The stars; on a Max card always gold, as a 5 star Max card's (a pink 6 star row would vanish into the Max card's pink panel). */
    void stars(GuiGraphics graphics, int stars, int cx, int y, boolean max) {
        String row = STAR.repeat(Math.max(1, stars));
        int w = font.width(row) * 2 - 2;
        text(graphics, Component.literal(row), cx - w / 2, y, max ? STARS_GOLD : stars >= 7 ? STARS_BLUE : stars == 6 ? STARS_PINK : STARS_GOLD, true, 2f);
    }

    /** A Z-A style spaced bold heading (each letter bold and one font pixel apart, spaces not made bold), with its shadow. Returns
     *  its width. */
    float heading(GuiGraphics graphics, String text, float x, float y, int colour, float scale) {
        return CardShape.heading(graphics, font, text, x, y, colour, scale);
    }

    /** Text cut to room pixels at 1:1 (an ellipsis at the cut), so names stay on the card's pixel grid. */
    Component cut(Component text, int room) {
        if (font.width(text) <= room) return text;
        return Component.literal(font.plainSubstrByWidth(text.getString(), Math.max(0, room - font.width("…"))).stripTrailing() + "…");
    }

    /** A dotted separator: every other pixel. */
    static void dotted(GuiGraphics graphics, int x0, int x1, int y) {
        for (int x = x0; x < x1; x += 2) graphics.fill(x, y, x + 1, y + 1, plum ? 0xFF8A4C92 : DOTS);
    }

    /** A key cap and its label (the Esc Back hint): cream cap with a darker bottom row, the key in ink, the label in cream. Returns
     *  its width. */
    int keyCap(GuiGraphics graphics, Component key, Component label, int x, int y) {
        int kw = font.width(key) + 3;
        graphics.fill(x, y, x + kw, y + 10, CREAM);
        graphics.fill(x, y + 9, x + kw, y + 10, CREAM_DARK);
        graphics.drawString(font, key, x + 2, y + 1, INK_DARK, false);
        graphics.drawString(font, label, x + kw + 3, y + 1, CREAM, true);
        return kw + 3 + font.width(label);
    }
}
