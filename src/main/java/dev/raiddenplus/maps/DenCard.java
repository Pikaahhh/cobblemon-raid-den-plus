package dev.raiddenplus.maps;

import com.cobblemon.mod.common.api.pokedex.PokedexEntryProgress;
import com.cobblemon.mod.common.api.types.ElementalType;
import com.cobblemon.mod.common.api.types.ElementalTypes;
import com.cobblemon.mod.common.client.CobblemonClient;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.SvRaidStars;
import dev.raiddenplus.screen.RaidModel;
import dev.raiddenplus.ui.UiColours;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * A raid den's hover card on Xaero's World Map (XaeroWorldMapDens), in the look of the raid lobby card. It replaces the den's tooltip
 * lines and is drawn where a tooltip would be: beside the mouse, over everything, kept inside the window. It is drawn at the end of
 * the map screen's render (mixin.XaeroWorldMapDensMixin), in front at a tooltip's depth.
 * <p>
 * The whole card, text and symbols included, is drawn at its own K window pixels per card pixel instead of the GUI scale's. K is
 * the GUI scale rounded to the nearest multiple of 4, ties up, at least 4 (GUI 1 to 5 gives 4, 6 to 9 gives 8, 10 to 13 gives 12);
 * at that scale the Tera gem at 3K/4 and the orbs at K/2 window pixels a texel are both whole and exactly the same height.
 * <ul>
 * <li>CW x CH with real quarter-circle corners of RADIUS, done the same way as screen.RaidCardScreen's INSET.</li>
 * <li>Left: the wash (card_wash.png, card_wash_max.png for a Max den); "Tera Raid Den" or "Max Raid Den" in bold cream; the type
 *     symbols under it; at the bottom the countdown, "New Boss In m:ss" (h:mm:ss from an hour) in teal for an active den or
 *     "Back In m:ss" in gold for one that's out (MapDens.Den.changes, counted down on the client's world clock).</li>
 * <li>Right: the band past a 45 degree slash (x = SLASH_TOP - y) with a 1 px rim: cream with a tan rim for 1 to 5 stars,
 *     band_six.png / band_seven.png for 6 and 7, band_max.png for a Max den. Over it the boss as a flat silhouette (its live model,
 *     screen.RaidModel, as the lobby draws it; scissored in window pixels), BOSS_H tall with its feet on BOSS_FEET, centred on
 *     BOSS_CX and kept to the card, with its stars under it on the same axis. A boss the player has seen in their Pokédex is drawn
 *     in its own colours instead.</li>
 * <li>Type symbols only: Mega Showdown's Tera icon for a Tera den, each boss type's orb from Cobblemon's types.png for a Max den,
 *     drawn in window pixels at whole window pixels a texel with no filtering (3K/4 and K/2), so they stay sharp and matched at any
 *     GUI scale. Their ink starts on the header's and the countdown's first letter.</li>
 * <li>A den that's out: the whole card mixed halfway to the UI's night colour, with no silhouette, type symbols or stars and the
 *     band of a 1 to 5 star den (its next boss isn't picked yet); a Max den keeps its Max look, which is planned.</li>
 * <li>What isn't known is shown as not known rather than left blank (the server fills far dens, MapDens, so this is for what it
 *     can't know): an active den whose boss isn't known has a "?" in the silhouette's place and size and, with no countdown either,
 *     "Boss Unknown" where the countdown goes; one that's out with no known return "Inactive Den"; a countdown that has run out (the
 *     den gets its new boss, or comes back, once the server next looks at it) "New Boss Soon..." / "Den Beaten" rather than 0:00.</li>
 * </ul>
 */
public final class DenCard {
    // ------------------------------------------------------------------------------------------------ layout (card pixels)
    /** The card and its corner radius. */
    static final int CW = 208, CH = 58, RADIUS = 6;
    /** The slash: 45 degrees, x 168 on the top row. */
    private static final int SLASH_TOP = 168;
    /** The header, the type symbols' top and the countdown, all on TEXT_X. */
    private static final int TEXT_X = 7, TITLE_Y = 6, SYMBOLS_Y = 15, TIMER_Y = 45;
    /** The boss: its axis, its feet, its height; never wider than reaches the card's right edge. Its stars' top on the same axis. */
    private static final int BOSS_CX = 176, BOSS_FEET = CH - 13, BOSS_H = 34, BOSS_W = 2 * (CW - BOSS_CX), STARS_Y = CH - 11;
    /** Away from the mouse, as vanilla's tooltips are, and from the window's edge (GUI pixels). */
    private static final int MOUSE_DX = 12, MOUSE_DY = -12, EDGE = 4;
    // ---- the type symbols, in texture pixels: Mega Showdown's Tera icon (32 px, its gem 22 x 24 starting 5 in and 4 down) and
    // Cobblemon's type orbs (36 px tiles); the orbs ORB_GAP card pixels apart
    private static final int TERA_TEX = 32, GEM_X = 5, GEM_Y = 4, ORB_TEX = 36, ORB_GAP = 2;

    // ------------------------------------------------------------------------------------------------ colours
    private static final int CREAM = 0xFF000000 | UiColours.CREAM_LIGHT, GOLD = 0xFF000000 | UiColours.GOLD,
            TEAL_LIGHT = 0xFF000000 | UiColours.TEAL_LIGHT;
    /** The bands' rims: the cream band's tan, 6 stars' lilac, 7 stars' yellow, a Max den's pink. */
    private static final int RIM = 0xFFB4A487, SIX_RIM = 0xFFB8B4E8, SEVEN_RIM = 0xFFFFE08A, MAX_RIM = 0xFFFF9CD2;
    /** The silhouette: navy 0x182840 at 94% over the cream, as on the lobby card; plum 0x180820 for a Max den. */
    private static final int SILHOUETTE = 0xFF263448, MAX_SILHOUETTE = 0xFF180820;
    /** The stars: gold for 1 to 5, Scarlet and Violet's pink for 6 and blue for 7. */
    private static final int STARS_GOLD = 0xFFFFC83C, STARS_PINK = 0xFFF447AA, STARS_BLUE = 0xFF39A8EF;
    /** The "?" for a boss not known: QUESTION_SCALE card pixels a font pixel (7 font pixels tall), on its feet on the boss's axis,
     *  about as tall as a silhouette. */
    private static final int QUESTION_SCALE = 4;
    /** A den that's out: the card mixed halfway to NIGHT (0x192320). */
    private static final int OUT = 0x80000000 | UiColours.NIGHT;

    private static final ResourceLocation WASH = RaidDenPlus.id("textures/gui/sv_raid/ui/card_wash.png"),
            MAX_WASH = RaidDenPlus.id("textures/gui/sv_raid/ui/card_wash_max.png"),
            SIX = RaidDenPlus.id("textures/gui/sv_raid/ui/band_six.png"), SEVEN = RaidDenPlus.id("textures/gui/sv_raid/ui/band_seven.png"),
            MAX = RaidDenPlus.id("textures/gui/sv_raid/ui/band_max.png");
    /** Cobblemon's 36 px type orbs, 18 in a row (ElementalType.getTextureXMultiplier). */
    private static final ResourceLocation ORBS = ResourceLocation.fromNamespaceAndPath("cobblemon", "textures/gui/types.png");
    private static final int ORBS_W = ORB_TEX * 18;
    private static final Set<String> TERA_ICONS = Set.of("bug", "dark", "dragon", "electric", "fairy", "fighting", "fire", "flying", "ghost", "grass",
            "ground", "ice", "normal", "poison", "psychic", "rock", "steel", "stellar", "water");
    private static final String KEY = "map_dens.raid_den_plus.card.";
    /** Each row's first pixel inside the round corners (its last is CW - 1 - INSET[y]). */
    private static final int[] INSET = insets();

    /** The boss drawn last (one card at a time). */
    private static @Nullable RaidModel boss;

    private DenCard() {}

    /** K: window pixels a card pixel for this GUI scale, the nearest multiple of 4 (a tie up), at least 4. */
    static int scale(int gui) {
        return 4 * Math.max(1, (int) Math.floor(gui / 4.0 + 0.5));
    }

    /** The den's card for this frame, beside the mouse, drawn over everything as a tooltip is. */
    public static void show(GuiGraphics graphics, MapDens.Den den, int mouseX, int mouseY) {
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        Window window = mc.getWindow();
        int gui = Math.max(1, (int) window.getGuiScale()), k = scale(gui);
        // placed in window pixels, so every card pixel lands on K whole window pixels: beside the mouse, flipped to its left at the
        // right edge, kept inside the window
        int w = CW * k, h = CH * k, edge = EDGE * gui, ww = window.getWidth(), wh = window.getHeight();
        int x = (mouseX + MOUSE_DX) * gui, y = (mouseY + MOUSE_DY) * gui;
        if (x + w > ww - edge) x = (mouseX - MOUSE_DX) * gui - w;
        x = Math.max(0, Math.min(Math.max(edge, x), ww - w));
        y = Math.max(0, Math.min(Math.max(edge, y), wh - h - edge));
        boolean max = DenIcons.isMax(den), out = !den.active();
        int stars = DenIcons.stars(den);
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 400);   // a tooltip's depth: in front of the map and its widgets
        graphics.pose().scale(1f / gui, 1f / gui, 1f);
        graphics.pose().translate(x, y, 0);
        graphics.pose().scale(k, k, 1f);
        try {
            // an inactive den's next boss isn't picked yet, so no stars or types; only whether it comes back Max, which is planned
            background(graphics, max, out ? 1 : stars);
            graphics.drawString(font, Component.translatable(KEY + (max ? "max" : "tera")).withStyle(ChatFormatting.BOLD), TEXT_X, TITLE_Y, CREAM, true);
            if (!out) symbols(graphics, den, max, k);
            Component timer = timer(mc, den, out);
            if (timer != null) graphics.drawString(font, timer, TEXT_X, TIMER_Y, out ? GOLD : TEAL_LIGHT, true);
            if (!out) silhouette(graphics, font, den, max, mc.getTimer().getGameTimeDeltaPartialTick(false), x, y, w, h, wh);
            if (!out) {
                String row = "★".repeat(stars);
                graphics.drawString(font, Component.literal(row), BOSS_CX - (font.width(row) - 1) / 2, STARS_Y,
                        stars >= 7 ? STARS_BLUE : stars == 6 ? STARS_PINK : STARS_GOLD, true);
            }
            if (out) {
                // over the text too: what's queued drawn first, then the wash a little in front
                graphics.flush();
                graphics.pose().translate(0, 0, 1);
                for (int r = 0; r < CH; r++) graphics.fill(INSET[r], r, CW - INSET[r], r + 1, OUT);
            }
        } finally {
            graphics.pose().popPose();
        }
    }

    /** The wash inside the round corners, then the band from the slash with its rim. The textures are stretched over the whole
     *  card. */
    private static void background(GuiGraphics graphics, boolean max, int stars) {
        ResourceLocation wash = max ? MAX_WASH : WASH;
        ResourceLocation band = stars >= 7 ? SEVEN : stars == 6 ? SIX : max ? MAX : null;
        int rim = stars >= 7 ? SEVEN_RIM : stars == 6 ? SIX_RIM : max ? MAX_RIM : RIM;
        for (int y = 0; y < CH; y++) {
            int lo = INSET[y], hi = CW - INSET[y], s = SLASH_TOP - y;
            graphics.blit(wash, lo, y, hi - lo, 1, lo, y, hi - lo, 1, CW, CH);
            int x0 = Math.max(s, lo);
            if (hi > x0) {
                if (band != null) graphics.blit(band, x0, y, hi - x0, 1, x0, y, hi - x0, 1, CW, CH);
                else graphics.fill(x0, y, hi, y + 1, CREAM);
            }
            if (s >= lo && s < hi) graphics.fill(s, y, s + 1, y + 1, rim);
        }
    }

    /**
     * The type symbols in window pixels: a Tera den's Tera icon at 3K/4 window pixels a texel, a Max den's boss types as orbs at K/2, so
     * the gem (24 texels) and the orbs (36) are both 18K/4 tall (72 at K 4).
     */
    private static void symbols(GuiGraphics graphics, MapDens.Den den, boolean max, int k) {
        List<ElementalType> orbs = new ArrayList<>();
        String tera = null;
        if (max) {
            for (String name : den.bossTypes()) {
                ElementalType type = ElementalTypes.get(name);
                if (type != null) orbs.add(type);
            }
        } else if (TERA_ICONS.contains(den.type())) {
            tera = SvRaidStars.shownTera(den.type(), den.stars(), false);   // a 6 star Tera den's: Stellar
        }
        if (tera == null && orbs.isEmpty()) return;
        int teraK = 3 * k / 4, orbK = k / 2, left = TEXT_X * k, top = SYMBOLS_Y * k;
        graphics.pose().pushPose();
        graphics.pose().scale(1f / k, 1f / k, 1f);
        if (tera != null) {
            ResourceLocation icon = ResourceLocation.fromNamespaceAndPath("mega_showdown", "textures/gui/summary/tera_types/" + tera + ".png");
            graphics.pose().pushPose();
            graphics.pose().translate(left - GEM_X * teraK, top, 0);
            graphics.pose().scale(teraK, teraK, 1f);
            graphics.blit(icon, 0, 0, 0f, 0f, TERA_TEX, TERA_TEX, TERA_TEX, TERA_TEX);
            graphics.pose().popPose();
        }
        int ox = left;
        for (ElementalType type : orbs) {
            graphics.pose().pushPose();
            graphics.pose().translate(ox, top + GEM_Y * teraK, 0);
            graphics.pose().scale(orbK, orbK, 1f);
            graphics.blit(ORBS, 0, 0, ORB_TEX * type.getTextureXMultiplier(), 0f, ORB_TEX, ORB_TEX, ORBS_W, ORB_TEX);
            graphics.pose().popPose();
            ox += ORB_TEX * orbK + ORB_GAP * k;
        }
        graphics.pose().popPose();
    }

    /** "New Boss In 18:42" / "Back In 6:15" (h:mm:ss from an hour); "New Boss Soon..." / "Den Beaten" once that has run out; with
     *  its next change not known, "Inactive Den" for a den that's out, "Boss Unknown" for one whose boss isn't known either, else
     *  null. */
    private static @Nullable Component timer(Minecraft mc, MapDens.Den den, boolean out) {
        if (den.changes() <= 0 || mc.level == null) {
            if (out) return Component.translatable(KEY + "out");
            return den.boss().isEmpty() ? Component.translatable(KEY + "unknown") : null;
        }
        long ticks = den.changes() - mc.level.getGameTime();
        if (ticks <= 0) return Component.translatable(KEY + (out ? "back_soon" : "due"));
        long seconds = Math.max(0, (ticks + 19) / 20);
        long h = seconds / 3600, m = seconds / 60 % 60, s = seconds % 60;
        String time = h > 0 ? String.format("%d:%02d:%02d", h, m, s) : String.format("%d:%02d", m, s);
        return Component.translatable(KEY + (out ? "back" : "new_boss"), time);
    }

    /** The boss as a flat silhouette over the band, kept to the card; a "?" in its colour while its species isn't known (or its model
     *  can't be made here). (x, y, w, h) is the card in window pixels and wh the window's height, for the scissor, which ignores the
     *  pose. */
    private static void silhouette(GuiGraphics graphics, Font font, MapDens.Den den, boolean max, float partialTick, int x, int y, int w, int h, int wh) {
        int colour = max ? MAX_SILHOUETTE : SILHOUETTE;
        if (!den.boss().isEmpty() && (boss == null || !boss.is(den.boss(), den.bossAspects()))) {
            boss = RaidModel.of(den.boss(), den.bossAspects(), RaidModel.YAW_LEFT);
        }
        if (den.boss().isEmpty() || boss == null) {
            Component question = Component.literal("?").withStyle(ChatFormatting.BOLD);
            graphics.pose().pushPose();
            graphics.pose().translate(BOSS_CX, BOSS_FEET, 0);
            graphics.pose().scale(QUESTION_SCALE, QUESTION_SCALE, 1f);
            graphics.drawString(font, question, -(font.width(question) - 1) / 2, -7, colour, false);
            graphics.pose().popPose();
            return;
        }
        // a boss the player has seen (their Pokédex) in its own colours, else the silhouette
        int drawn = seen(den.boss()) ? 0 : colour;
        graphics.flush();
        RenderSystem.enableScissor(x, wh - y - h, w, h);
        boss.draw(graphics, BOSS_CX, BOSS_FEET, BOSS_W, BOSS_H, drawn, partialTick);
        graphics.flush();
        RenderSystem.disableScissor();
    }

    /** Whether the player's Pokédex has the species at least seen. */
    private static boolean seen(String species) {
        ResourceLocation id = ResourceLocation.tryParse(species);
        return id != null && CobblemonClient.INSTANCE.getClientPokedexData().getHighestKnowledgeForSpecies(id) != PokedexEntryProgress.UNREGISTERED;
    }

    /** The round corners: for each row, the first pixel whose centre is inside the quarter circle. */
    private static int[] insets() {
        int[] out = new int[CH];
        for (int y = 0; y < CH; y++) {
            double yy = y + 0.5, cy = Math.clamp(yy, RADIUS, CH - RADIUS);
            int x = 0;
            while (x < CW / 2) {
                double xx = x + 0.5, cx = Math.clamp(xx, RADIUS, CW - RADIUS);
                if ((xx - cx) * (xx - cx) + (yy - cy) * (yy - cy) <= RADIUS * RADIUS + 0.25) break;
                x++;
            }
            out[y] = x;
        }
        return out;
    }
}
