package dev.raiddenplus.maps;

import com.cobblemon.mod.common.api.pokedex.PokedexEntryProgress;
import com.cobblemon.mod.common.api.types.ElementalType;
import com.cobblemon.mod.common.api.types.ElementalTypes;
import com.cobblemon.mod.common.client.CobblemonClient;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.raiddenplus.compat.SvRaidStars;
import dev.raiddenplus.screen.*;
import dev.raiddenplus.ui.CardShape;
import dev.raiddenplus.ui.UiColours;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

public final class DenCard {
    private static final int CARD_WIDTH = 208;
    private static final int CARD_HEIGHT = 58;
    private static final int SLASH_TOP = 168;
    private static final int TEXT_X = 7;
    private static final int BOSS_CENTRE_X = 176;
    private static final int BOSS_FEET_Y = CARD_HEIGHT - 13;
    private static final int TEAL_LIGHT = 0xFF000000 | UiColours.TEAL_LIGHT;
    private static final int INACTIVE_SHADE = 0x80000000 | UiColours.NIGHT;
    private static final int MEGA_RIM_HEIGHT = 186;
    private static final String LANG_KEY = "map_dens.raid_den_plus.card.";
    private static final int[] ROW_INSETS = CardShape.getCornerInsets(CARD_HEIGHT, 6);

    private static @Nullable RaidModel bossModel;

    public static void render(GuiGraphics graphics, MapDens.Den den, int mouseX, int mouseY) {
        Minecraft mc = Minecraft.getInstance();
        Window window = mc.getWindow();
        int guiScale = Math.max(1, (int) window.getGuiScale());
        int cardScale = 4 * Math.max(1, (int) Math.floor(guiScale / 4.0 + 0.5));
        int width = CARD_WIDTH * cardScale, height = CARD_HEIGHT * cardScale;
        int margin = 4 * guiScale;
        int x = (mouseX + 12) * guiScale, y = (mouseY - 12) * guiScale;
        if (x + width > window.getWidth() - margin) x = (mouseX - 12) * guiScale - width;
        x = Math.max(0, Math.min(Math.max(margin, x), window.getWidth() - width));
        y = Math.max(0, Math.min(Math.max(margin, y), window.getHeight() - height - margin));
        boolean mega = DenIcons.isMega(den);
        boolean max = DenIcons.isMax(den);
        CardLook look = CardLook.TERA;
        if (mega) look = CardLook.MEGA;
        else if (max) look = CardLook.MAX;
        CardLook.BossBand band = den.active() ? look.getBand(den.stars()) : look.band();
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 400);
        graphics.pose().scale(1f / guiScale, 1f / guiScale, 1f);
        graphics.pose().translate(x, y, 0);
        graphics.pose().scale(cardScale, cardScale, 1f);
        try {
            renderBackground(graphics, look, band);
            String kind = "tera";
            if (mega) kind = "mega";
            else if (max) kind = "max";
            Component title = Component.translatable(LANG_KEY + kind).withStyle(ChatFormatting.BOLD);
            graphics.drawString(mc.font, title, TEXT_X, 6, CardLook.CREAM, true);
            if (den.active()) renderTypes(graphics, den, max || mega, cardScale);
            Component timer = createTimer(mc, den);
            if (timer != null) graphics.drawString(mc.font, timer, TEXT_X, 45, den.active() ? TEAL_LIGHT : CardLook.GOLD, true);
            if (den.active()) {
                RaidModel model = getModel(den);
                if (model != null) {
                    graphics.flush();
                    RenderSystem.enableScissor(x, window.getHeight() - y - height, width, height);
                    model.draw(graphics, BOSS_CENTRE_X, BOSS_FEET_Y, 2 * (CARD_WIDTH - BOSS_CENTRE_X), 34,
                            hasSeen(den.boss()) ? 0 : look.silhouetteColour());
                    graphics.flush();
                    RenderSystem.disableScissor();
                } else {
                    renderQuestionMark(graphics, mc.font, look.silhouetteColour());
                }
                String stars = "★".repeat(DenIcons.getStars(den));
                graphics.drawString(mc.font, Component.literal(stars), BOSS_CENTRE_X - (mc.font.width(stars) - 1) / 2, CARD_HEIGHT - 11,
                        band.starColour(), true);
            } else {
                graphics.flush();
                graphics.pose().translate(0, 0, 1);
                for (int row = 0; row < CARD_HEIGHT; row++) {
                    graphics.fill(ROW_INSETS[row], row, CARD_WIDTH - ROW_INSETS[row], row + 1, INACTIVE_SHADE);
                }
            }
        } finally {
            graphics.pose().popPose();
        }
    }

    private static void renderBackground(GuiGraphics graphics, CardLook look, CardLook.BossBand band) {
        for (int y = 0; y < CARD_HEIGHT; y++) {
            int left = ROW_INSETS[y], right = CARD_WIDTH - left;
            int slashX = SLASH_TOP - y;
            graphics.blit(look.background(), left, y, right - left, 1, left, y, right - left, 1, CARD_WIDTH, CARD_HEIGHT);
            if (band.texture() != null) {
                graphics.blit(band.texture(), slashX, y, right - slashX, 1, slashX, y, right - slashX, 1, CARD_WIDTH, CARD_HEIGHT);
            } else {
                graphics.fill(slashX, y, right, y + 1, CardLook.CREAM);
            }
            if (look == CardLook.MEGA) {
                graphics.blit(CardLook.MEGA_RIM_TEXTURE, slashX, y, 1, 1, 0, y * MEGA_RIM_HEIGHT / CARD_HEIGHT, 1, 1, 2, MEGA_RIM_HEIGHT);
            } else {
                graphics.fill(slashX, y, slashX + 1, y + 1, band.rimColour());
            }
        }
    }

    private static void renderTypes(GuiGraphics graphics, MapDens.Den den, boolean max, int cardScale) {
        int teraScale = 3 * cardScale / 4;
        int x = TEXT_X * cardScale, y = 15 * cardScale;
        graphics.pose().pushPose();
        graphics.pose().scale(1f / cardScale, 1f / cardScale, 1f);
        if (max) {
            for (String name : den.bossTypes()) {
                ElementalType type = ElementalTypes.get(name);
                if (type == null) continue;
                PokemonIcons.drawTypeIcon(graphics, type, x, y + 4 * teraScale, 36 * (cardScale / 2));
                x += 36 * (cardScale / 2) + 2 * cardScale;
            }
        } else if (PokemonIcons.getTeraIcon(den.type()) != null) {
            graphics.pose().translate(x - 5 * teraScale, y, 0);
            graphics.pose().scale(teraScale, teraScale, 1f);
            ResourceLocation icon = PokemonIcons.getTeraIcon(SvRaidStars.getShownTera(den.type(), den.stars(), false));
            graphics.blit(icon, 0, 0, 0f, 0f, 32, 32, 32, 32);
        }
        graphics.pose().popPose();
    }

    private static @Nullable Component createTimer(Minecraft mc, MapDens.Den den) {
        if (den.changesAt() <= 0 || mc.level == null) {
            if (!den.active()) return Component.translatable(LANG_KEY + "out");
            if (den.boss().isEmpty()) return Component.translatable(LANG_KEY + "unknown");
            return null;
        }
        long ticks = den.changesAt() - mc.level.getGameTime();
        if (ticks <= 0) return Component.translatable(LANG_KEY + (den.active() ? "due" : "back_soon"));
        long totalSeconds = (ticks + 19) / 20;
        long hours = totalSeconds / 3600;
        long minutes = totalSeconds / 60 % 60;
        long seconds = totalSeconds % 60;
        String time;
        if (hours > 0) time = String.format("%d:%02d:%02d", hours, minutes, seconds);
        else time = String.format("%d:%02d", minutes, seconds);
        return Component.translatable(LANG_KEY + (den.active() ? "new_boss" : "back"), time);
    }

    private static @Nullable RaidModel getModel(MapDens.Den den) {
        if (den.boss().isEmpty()) return null;
        if (bossModel == null || !bossModel.matches(den.boss(), den.bossAspects())) {
            bossModel = RaidModel.create(den.boss(), den.bossAspects());
        }
        return bossModel;
    }

    private static void renderQuestionMark(GuiGraphics graphics, Font font, int colour) {
        Component question = Component.literal("?").withStyle(ChatFormatting.BOLD);
        graphics.pose().pushPose();
        graphics.pose().translate(BOSS_CENTRE_X, BOSS_FEET_Y, 0);
        graphics.pose().scale(4, 4, 1f);
        graphics.drawString(font, question, -(font.width(question) - 1) / 2, -7, colour, false);
        graphics.pose().popPose();
    }

    private static boolean hasSeen(String species) {
        ResourceLocation id = ResourceLocation.tryParse(species);
        return id != null
                && CobblemonClient.INSTANCE.getClientPokedexData().getHighestKnowledgeForSpecies(id) != PokedexEntryProgress.UNREGISTERED;
    }
}
