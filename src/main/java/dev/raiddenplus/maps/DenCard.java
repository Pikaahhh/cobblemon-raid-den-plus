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

/** A raid den's hover card on Xaero's World Map, in the look of the raid lobby card. */
public final class DenCard {
    static final int CW = 208;
    static final int CH = 58;
    static final int RADIUS = 6;
    private static final int SLASH_TOP = 168;
    private static final int TEXT_X = 7;
    private static final int TITLE_Y = 6;
    private static final int SYMBOLS_Y = 15;
    private static final int TIMER_Y = 45;
    private static final int BOSS_CX = 176;
    private static final int BOSS_FEET = CH - 13;
    private static final int BOSS_H = 34;
    private static final int BOSS_W = 2 * (CW - BOSS_CX);
    private static final int STARS_Y = CH - 11;
    private static final int MOUSE_DX = 12;
    private static final int MOUSE_DY = -12;
    private static final int EDGE = 4;
    private static final int TERA_TEX = 32;
    private static final int GEM_X = 5;
    private static final int GEM_Y = 4;
    private static final int ORB_TEX = 36;
    private static final int ORB_GAP = 2;

    private static final int CREAM = 0xFF000000 | UiColours.CREAM_LIGHT;
    private static final int GOLD = 0xFF000000 | UiColours.GOLD;
    private static final int TEAL_LIGHT = 0xFF000000 | UiColours.TEAL_LIGHT;
    private static final int RIM = 0xFFB4A487;
    private static final int SIX_RIM = 0xFFB8B4E8;
    private static final int SEVEN_RIM = 0xFFFFE08A;
    private static final int MAX_RIM = 0xFFFF9CD2;
    private static final int SILHOUETTE = 0xFF263448;
    private static final int MAX_SILHOUETTE = 0xFF180820;
    private static final int STARS_GOLD = 0xFFFFC83C;
    private static final int STARS_PINK = 0xFFF447AA;
    private static final int STARS_BLUE = 0xFF39A8EF;
    private static final int QUESTION_SCALE = 4;
    private static final int OUT = 0x80000000 | UiColours.NIGHT;

    private static final ResourceLocation WASH = RaidDenPlus.id("textures/gui/sv_raid/ui/card_wash.png");
    private static final ResourceLocation MAX_WASH = RaidDenPlus.id("textures/gui/sv_raid/ui/card_wash_max.png");
    private static final ResourceLocation SIX = RaidDenPlus.id("textures/gui/sv_raid/ui/band_six.png");
    private static final ResourceLocation SEVEN = RaidDenPlus.id("textures/gui/sv_raid/ui/band_seven.png");
    private static final ResourceLocation MAX = RaidDenPlus.id("textures/gui/sv_raid/ui/band_max.png");
    private static final ResourceLocation MEGA_WASH = RaidDenPlus.id("textures/gui/sv_raid/ui/card_wash_mega.png");
    private static final ResourceLocation MEGA_BAND = RaidDenPlus.id("textures/gui/sv_raid/ui/band_mega.png");
    private static final ResourceLocation MEGA_RIM = RaidDenPlus.id("textures/gui/sv_raid/ui/rim_mega.png");
    private static final int MEGA_SILHOUETTE = 0xFF14040F;
    private static final int MEGA_RIM_H = 186;
    private static final ResourceLocation ORBS = ResourceLocation.fromNamespaceAndPath("cobblemon", "textures/gui/types.png");
    private static final int ORBS_W = ORB_TEX * 18;
    private static final Set<String> TERA_ICONS = Set.of("bug", "dark", "dragon", "electric", "fairy", "fighting", "fire", "flying",
            "ghost", "grass", "ground", "ice", "normal", "poison", "psychic", "rock", "steel", "stellar", "water");
    private static final String KEY = "map_dens.raid_den_plus.card.";
    private static final int[] INSET = insets();

    private static @Nullable RaidModel boss;

    private DenCard() {
    }

    static int scale(int gui) {
        return 4 * Math.max(1, (int) Math.floor(gui / 4.0 + 0.5));
    }

    public static void show(GuiGraphics graphics, MapDens.Den den, int mouseX, int mouseY) {
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        Window window = mc.getWindow();
        int gui = Math.max(1, (int) window.getGuiScale());
        int k = scale(gui);
        int w = CW * k;
        int h = CH * k;
        int edge = EDGE * gui;
        int ww = window.getWidth();
        int wh = window.getHeight();
        int x = (mouseX + MOUSE_DX) * gui;
        int y = (mouseY + MOUSE_DY) * gui;
        if (x + w > ww - edge) x = (mouseX - MOUSE_DX) * gui - w;
        x = Math.max(0, Math.min(Math.max(edge, x), ww - w));
        y = Math.max(0, Math.min(Math.max(edge, y), wh - h - edge));
        boolean max = DenIcons.isMax(den);
        boolean mega = DenIcons.isMega(den);
        boolean out = !den.active();
        int stars = DenIcons.stars(den);
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 400);
        graphics.pose().scale(1f / gui, 1f / gui, 1f);
        graphics.pose().translate(x, y, 0);
        graphics.pose().scale(k, k, 1f);
        try {
            background(graphics, max, mega, out ? 1 : stars);
            graphics.drawString(font, Component.translatable(KEY + (mega ? "mega" : max ? "max" : "tera")).withStyle(ChatFormatting.BOLD),
                    TEXT_X, TITLE_Y, CREAM, true);
            if (!out) symbols(graphics, den, max || mega, k);
            Component timer = timer(mc, den, out);
            if (timer != null) graphics.drawString(font, timer, TEXT_X, TIMER_Y, out ? GOLD : TEAL_LIGHT, true);
            if (!out) {
                silhouette(graphics, font, den, max, mega, mc.getTimer().getGameTimeDeltaPartialTick(false), x, y, w, h, wh);
            }
            if (!out) {
                String row = "★".repeat(stars);
                graphics.drawString(font, Component.literal(row), BOSS_CX - (font.width(row) - 1) / 2, STARS_Y,
                        mega ? STARS_GOLD : stars >= 7 ? STARS_BLUE : stars == 6 ? STARS_PINK : STARS_GOLD, true);
            }
            if (out) {
                graphics.flush();
                graphics.pose().translate(0, 0, 1);
                for (int r = 0; r < CH; r++) {
                    graphics.fill(INSET[r], r, CW - INSET[r], r + 1, OUT);
                }
            }
        } finally {
            graphics.pose().popPose();
        }
    }

    private static void background(GuiGraphics graphics, boolean max, boolean mega, int stars) {
        ResourceLocation wash = mega ? MEGA_WASH : max ? MAX_WASH : WASH;
        ResourceLocation band = mega ? MEGA_BAND : stars >= 7 ? SEVEN : stars == 6 ? SIX : max ? MAX : null;
        int rim = stars >= 7 ? SEVEN_RIM : stars == 6 ? SIX_RIM : max ? MAX_RIM : RIM;
        for (int y = 0; y < CH; y++) {
            int lo = INSET[y];
            int hi = CW - INSET[y];
            int s = SLASH_TOP - y;
            graphics.blit(wash, lo, y, hi - lo, 1, lo, y, hi - lo, 1, CW, CH);
            int x0 = Math.max(s, lo);
            if (hi > x0) {
                if (band != null) {
                    graphics.blit(band, x0, y, hi - x0, 1, x0, y, hi - x0, 1, CW, CH);
                } else {
                    graphics.fill(x0, y, hi, y + 1, CREAM);
                }
            }
            if (s >= lo && s < hi) {
                if (mega) {
                    graphics.blit(MEGA_RIM, s, y, 1, 1, 0, y * MEGA_RIM_H / CH, 1, 1, 2, MEGA_RIM_H);
                } else {
                    graphics.fill(s, y, s + 1, y + 1, rim);
                }
            }
        }
    }

    private static void symbols(GuiGraphics graphics, MapDens.Den den, boolean max, int k) {
        List<ElementalType> orbs = new ArrayList<>();
        String tera = null;
        if (max) {
            for (String name : den.bossTypes()) {
                ElementalType type = ElementalTypes.get(name);
                if (type != null) orbs.add(type);
            }
        } else if (TERA_ICONS.contains(den.type())) {
            tera = SvRaidStars.shownTera(den.type(), den.stars(), false);
        }
        if (tera == null && orbs.isEmpty()) return;
        int teraK = 3 * k / 4;
        int orbK = k / 2;
        int left = TEXT_X * k;
        int top = SYMBOLS_Y * k;
        graphics.pose().pushPose();
        graphics.pose().scale(1f / k, 1f / k, 1f);
        if (tera != null) {
            ResourceLocation icon = ResourceLocation.fromNamespaceAndPath("mega_showdown",
                    "textures/gui/summary/tera_types/" + tera + ".png");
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

    private static @Nullable Component timer(Minecraft mc, MapDens.Den den, boolean out) {
        if (den.changes() <= 0 || mc.level == null) {
            if (out) return Component.translatable(KEY + "out");
            return den.boss().isEmpty() ? Component.translatable(KEY + "unknown") : null;
        }
        long ticks = den.changes() - mc.level.getGameTime();
        if (ticks <= 0) return Component.translatable(KEY + (out ? "back_soon" : "due"));
        long seconds = Math.max(0, (ticks + 19) / 20);
        long h = seconds / 3600;
        long m = seconds / 60 % 60;
        long s = seconds % 60;
        String time = h > 0 ? String.format("%d:%02d:%02d", h, m, s) : String.format("%d:%02d", m, s);
        return Component.translatable(KEY + (out ? "back" : "new_boss"), time);
    }

    private static void silhouette(GuiGraphics graphics, Font font, MapDens.Den den, boolean max, boolean mega, float partialTick, int x,
            int y, int w, int h, int wh) {
        int colour = mega ? MEGA_SILHOUETTE : max ? MAX_SILHOUETTE : SILHOUETTE;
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
        int drawn = seen(den.boss()) ? 0 : colour;
        graphics.flush();
        RenderSystem.enableScissor(x, wh - y - h, w, h);
        boss.draw(graphics, BOSS_CX, BOSS_FEET, BOSS_W, BOSS_H, drawn, partialTick);
        graphics.flush();
        RenderSystem.disableScissor();
    }

    private static boolean seen(String species) {
        ResourceLocation id = ResourceLocation.tryParse(species);
        return id != null
                && CobblemonClient.INSTANCE.getClientPokedexData().getHighestKnowledgeForSpecies(id) != PokedexEntryProgress.UNREGISTERED;
    }

    private static int[] insets() {
        int[] out = new int[CH];
        for (int y = 0; y < CH; y++) {
            double yy = y + 0.5;
            double cy = Math.clamp(yy, RADIUS, CH - RADIUS);
            int x = 0;
            while (x < CW / 2) {
                double xx = x + 0.5;
                double cx = Math.clamp(xx, RADIUS, CW - RADIUS);
                if ((xx - cx) * (xx - cx) + (yy - cy) * (yy - cy) <= RADIUS * RADIUS + 0.25) break;
                x++;
            }
            out[y] = x;
        }
        return out;
    }
}
