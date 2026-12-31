package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.client.render.models.blockbench.FloatingState;
import com.cobblemon.mod.common.pokemon.Species;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;

import java.util.*;

public final class SideLog {
    public static final int OUR_COLOUR = 0x2993F9;
    public static final int BOSS_COLOUR = 0xE0383E;
    private static final long FADE_MS = 400;

    private record Line(List<FormattedCharSequence> rows, int textWidth, float scale, String species, String aspects, int colour,
            long addedAt) {}

    private final Deque<Line> lines = new ArrayDeque<>();
    private final Map<String, FloatingState> states = new HashMap<>();
    private final int maxLines;
    private final int lineHeight;
    private final int fixedWidth;
    private final int padding;
    private final long stayMs;
    private final float textScale;
    private final float topShare;

    public SideLog(int maxLines, long stayMs, int lineHeight, int fixedWidth, int padding, float textScale, float topShare) {
        this.maxLines = maxLines;
        this.stayMs = stayMs;
        this.lineHeight = lineHeight;
        this.fixedWidth = fixedWidth;
        this.padding = padding;
        this.textScale = textScale;
        this.topShare = topShare;
    }

    public void add(Component text, String species, String aspects, int colour) {
        Font font = Minecraft.getInstance().font;
        float scale = this.textScale;
        int textWidth = fixedWidth - lineHeight - 2 * padding;
        List<FormattedCharSequence> rows;
        if (fixedWidth == 0) rows = List.of(text.getVisualOrderText());
        else rows = font.split(text, Math.round(textWidth / scale));
        while (rows.size() > 2 && scale > this.textScale - 0.2f) rows = font.split(text, Math.round(textWidth / (scale -= 0.05f)));
        lines.addLast(new Line(rows, font.width(text), scale, species, aspects, colour, Util.getMillis()));
        while (lines.size() > maxLines) lines.removeFirst();
    }

    public void clear() {
        lines.clear();
        states.clear();
    }

    public void draw(GuiGraphics graphics, float partial, int bottom) {
        long now = Util.getMillis();
        lines.removeIf(line -> now - line.addedAt > stayMs + FADE_MS);
        if (lines.isEmpty()) return;

        Font font = Minecraft.getInstance().font;
        int widest = lines.stream().mapToInt(Line::textWidth).max().getAsInt();
        int boxWidth = fixedWidth;
        if (fixedWidth <= 0) boxWidth = Mth.clamp(Math.round(widest * textScale) + lineHeight + 2 * padding, 120, 176);
        int textWidth = boxWidth - lineHeight - 2 * padding;
        int y = Math.min(Math.round(graphics.guiHeight() * topShare), bottom + 1 - lines.size() * (lineHeight + 1));
        RenderSystem.enableBlend();
        for (Line line : lines) {
            float scale;
            if (fixedWidth > 0) scale = line.scale;
            else scale = Math.min(textScale, textWidth / Math.max(1f, line.textWidth));
            int rowCount = Math.min(line.rows.size(), 2);
            long age = now - line.addedAt;
            float alpha = 1f;
            if (age > stayMs) alpha = 1f - (age - stayMs) / (float) FADE_MS;
            float slideOut = 1f - Math.min(1f, age / 180f);
            int x = graphics.guiWidth() - boxWidth + Math.round(slideOut * slideOut * boxWidth);
            int textX = x + lineHeight;
            graphics.fill(textX, y, graphics.guiWidth(), y + lineHeight, Math.round(alpha * 0xB4) << 24 | 0x14121C);
            graphics.fill(line.species.isEmpty() ? textX - 2 : x, y, textX, y + lineHeight, Math.round(alpha * 255) << 24 | line.colour);
            Species species = null;
            if (alpha > 0.1f && ResourceLocation.tryParse(line.species) instanceof ResourceLocation id) {
                species = PokemonSpecies.getByIdentifier(id);
            }
            if (species != null) {
                FloatingState state = states.computeIfAbsent(line.species + "|" + line.aspects,
                        k -> PartyHud.createPortraitState(line.aspects));
                PartyHud.drawPortrait(graphics, species, species.getStandardForm(), state, x, y, lineHeight, partial, 1f);
            }
            PoseStack poseStack = graphics.pose();
            poseStack.pushPose();
            poseStack.translate(textX + padding, y + (lineHeight - (rowCount * font.lineHeight - 1) * scale) / 2f, 0);
            poseStack.scale(scale, scale, 1f);
            int colour = Math.max(8, Math.round(alpha * 255)) << 24 | 0xFFFFFF;
            for (int i = 0; i < rowCount; i++) graphics.drawString(font, line.rows.get(i), 0, i * font.lineHeight, colour, true);
            poseStack.popPose();
            y += lineHeight + 1;
        }
    }
}
