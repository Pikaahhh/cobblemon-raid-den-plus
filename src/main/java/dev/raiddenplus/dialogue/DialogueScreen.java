package dev.raiddenplus.dialogue;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.raiddenplus.ui.CardShape;
import dev.raiddenplus.ui.UiColours;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.FormattedCharSequence;
import org.apache.commons.lang3.mutable.MutableInt;

import java.util.List;
import java.util.function.IntConsumer;

public class DialogueScreen extends Screen {
    private static final int CREAM = 0xFF000000 | UiColours.CREAM_LIGHT;
    private static final int TAN = 0xFF000000 | UiColours.CARD_RIM;
    private static final int GOLD = 0xFF000000 | UiColours.GOLD;
    private static final int GOLD_DARK = 0xFF000000 | UiColours.GOLD_DARK;
    private static final int PARCHMENT = 0xFF000000 | UiColours.PARCHMENT_LIGHT;
    private static final int INK = 0xFF000000 | UiColours.OUTLINE_DARK;
    private static final int MIN_WIDTH = 240;
    private static final int MAX_WIDTH = 340;
    private static final int SIDE_MARGIN = 8;
    private static final int BOTTOM_MARGIN = 10;

    private static final int PADDING_LEFT = 18;
    private static final int PADDING_RIGHT = 70;
    private static final int PADDING_Y = 10;

    private static final int LINE_HEIGHT = 12;
    private static final int MIN_LINES = 2;
    private static final int CORNER_RADIUS = 6;
    private static final int SLASH_INSET = 69;
    private static final int STRIPE_INSET = 13;
    private static final int RIM_WIDTH = 2;
    private static final int STRIPE_WIDTH = 3;

    private static final int ACCENT_X = 8;
    private static final int ACCENT_WIDTH = 2;
    private static final int ACCENT_MARGIN = 12;

    private static final int WASH_TOP = 34;
    private static final int WASH_BOTTOM = 143;

    private static final int ARROW_ROWS = 5;
    private static final int ARROW_RIGHT = 22;
    private static final int ARROW_BOTTOM = 15;

    private static final int LETTERS_PER_TICK = 3;
    private static final int PAUSE_TICKS = 20;

    private final IntConsumer onAnswered;
    private final String[] pages;

    private int page;
    private int shownLetters;
    private int pauseTicksLeft;
    private int ticks;
    private List<FormattedCharSequence> lines = List.of();

    private final IntList letters = new IntArrayList();
    private final IntList lineEnds = new IntArrayList();

    private int boxX, boxY;
    private int boxWidth, boxHeight;
    private int[] corners = {};

    private DialogueScreen(Component line, IntConsumer onAnswered) {
        super(Component.empty());
        this.onAnswered = onAnswered;
        pages = line.getString().split("\\|");
    }

    public static DialogueScreen create(int entityId, Component name, Component line, List<Component> answers, IntConsumer answered) {
        return new DialogueScreen(line, answered);
    }

    private static void play(String sound, float pitch, float volume) {
        SoundEvent event = SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath("cobblemon", sound));
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(event, pitch, volume));
    }

    @Override public void added() { play("item.pokedex.open", 1f, 0.5f); }
    @Override public void onClose() { onAnswered.accept(-1); }
    @Override public boolean isPauseScreen() { return false; }
    @Override public boolean shouldCloseOnEsc() { return false; }

    @Override
    protected void init() {
        boxWidth = Math.min(width - SIDE_MARGIN * 2, Math.clamp(width * 62 / 100, MIN_WIDTH, MAX_WIDTH));
        boxX = (width - boxWidth) / 2;
        updateLayout();
    }

    private void updateLayout() {
        lines = font.split(parseItalics(pages[page]), boxWidth - PADDING_LEFT - PADDING_RIGHT);
        letters.clear();
        lineEnds.clear();
        for (FormattedCharSequence line : lines) {
            line.accept((index, style, letter) -> letters.add(letter));
            lineEnds.add(letters.size());
        }
        boxHeight = Math.max(lines.size(), MIN_LINES) * LINE_HEIGHT + PADDING_Y * 2;
        boxY = height - boxHeight - BOTTOM_MARGIN;
        corners = CardShape.getCornerInsets(boxHeight, CORNER_RADIUS);
    }

    private static Component parseItalics(String page) {
        String[] parts = page.split("[*]", -1);
        if (parts.length < 3 || parts.length % 2 == 0) return Component.literal(page);
        MutableComponent result = Component.empty();
        for (int i = 0; i < parts.length; i++) {
            if (parts[i].isEmpty()) continue;
            MutableComponent part = Component.literal(parts[i]);
            result.append(i % 2 == 1 ? part.withStyle(ChatFormatting.ITALIC) : part);
        }
        return result;
    }

    @Override
    public void tick() {
        ticks++;
        if (shownLetters >= letters.size()) {
            shownLetters = letters.size(); // Resizing the window can leave fewer of them
            pauseTicksLeft = 0;
            return;
        }

        if (pauseTicksLeft > 0) {
            pauseTicksLeft--;
            return;
        }

        if (ticks % 2 == 0) play("entity.npc.gibber.generic", 0.82f, 0.28f);
        int next = Math.min(letters.size(), shownLetters + LETTERS_PER_TICK);
        while (shownLetters < next && pauseTicksLeft == 0) {
            shownLetters++;
            if (shouldPauseAfter(shownLetters)) pauseTicksLeft = PAUSE_TICKS;
        }
    }

    private boolean shouldPauseAfter(int letterCount) {
        if (letterCount == letters.size()) return false;
        int before = letters.getInt(letterCount - 1);
        int after = letters.getInt(letterCount);
        boolean isEllipsis = before == '…' || letterCount >= 3 && before == '.' && letters.getInt(letterCount - 2) == '.'
                && letters.getInt(letterCount - 3) == '.';
        return isEllipsis && after != '.' && after != '…' && (lineEnds.contains(letterCount) || Character.isWhitespace(after))
                && letters.subList(letterCount, letters.size()).intStream().anyMatch(letter -> !Character.isWhitespace(letter));
    }

    private void advance() {
        if (shownLetters < letters.size()) {
            shownLetters = letters.size();
        } else if (page < pages.length - 1) {
            page++;
            shownLetters = pauseTicksLeft = 0;
            play("gui.click", 1f, 0.45f);
            updateLayout();
        } else {
            play("gui.click", 1f, 0.5f);
            onAnswered.accept(0);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        advance();
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key != InputConstants.KEY_RETURN && key != InputConstants.KEY_NUMPADENTER) return super.keyPressed(key, scanCode, modifiers);
        advance();
        return true;
    }

    @Override public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {}

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        renderCard(graphics);
        int y = boxY + (boxHeight - lines.size() * LINE_HEIGHT) / 2 + 2;
        int lineStart = 0;
        for (int i = 0; i < lines.size() && lineStart < shownLetters; i++) {
            FormattedCharSequence line;
            if (shownLetters >= lineEnds.getInt(i)) line = lines.get(i);
            else line = getFirstLetters(lines.get(i), shownLetters - lineStart);
            graphics.drawString(font, line, boxX + PADDING_LEFT, y + i * LINE_HEIGHT, CREAM, true);
            lineStart = lineEnds.getInt(i);
        }

        if (shownLetters >= letters.size()) renderArrow(graphics);
    }

    private static FormattedCharSequence getFirstLetters(FormattedCharSequence line, int maxLetters) {
        return sink -> {
            MutableInt lettersSeen = new MutableInt();
            return line.accept((index, style, letter) -> lettersSeen.getAndIncrement() < maxLetters && sink.accept(index, style, letter));
        };
    }

    private void renderCard(GuiGraphics graphics) {
        graphics.setColor(1f, 1f, 1f, 0.94f);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        float washRowsPerPixel = (WASH_BOTTOM - WASH_TOP) / (float) Math.max(1, boxHeight - 1);
        float washScale = Math.min(1f, CardShape.BACKGROUND_WIDTH / (float) boxWidth);
        for (int y = 0; y < boxHeight; y++) {
            int rowWidth = boxWidth - corners[y] * 2;
            if (rowWidth <= 0) continue;
            int washRow = Math.clamp((int) Math.floor(WASH_TOP + y * washRowsPerPixel), 0, CardShape.BACKGROUND_HEIGHT - 1);
            graphics.blit(CardShape.TERA_BACKGROUND, boxX + corners[y], boxY + y, rowWidth, 1, corners[y] * washScale, washRow,
                    Math.max(1, Math.round(rowWidth * washScale)), 1, CardShape.BACKGROUND_WIDTH, CardShape.BACKGROUND_HEIGHT);
        }

        graphics.setColor(1f, 1f, 1f, 1f);
        RenderSystem.disableBlend();
        for (int y = 0; y < boxHeight; y++) {
            int slashX = boxWidth - SLASH_INSET + boxHeight - 1 - y;
            int stripeX = boxWidth - STRIPE_INSET + boxHeight - 1 - y;
            fillRow(graphics, slashX, stripeX, y, CREAM);
            fillRow(graphics, slashX, slashX + RIM_WIDTH, y, TAN);
            fillRow(graphics, stripeX, stripeX + STRIPE_WIDTH, y, TAN);
        }

        int x = boxX + ACCENT_X;
        int bottom = boxY + boxHeight - ACCENT_MARGIN - 1;
        graphics.fill(x, boxY + ACCENT_MARGIN, x + ACCENT_WIDTH, bottom, GOLD);
        graphics.fill(x, bottom, x + ACCENT_WIDTH, bottom + 1, GOLD_DARK);
    }

    private void fillRow(GuiGraphics graphics, int startX, int endX, int y, int colour) {
        startX = Math.max(startX, corners[y]);
        endX = Math.min(endX, boxWidth - corners[y]);
        if (endX > startX) graphics.fill(boxX + startX, boxY + y, boxX + endX, boxY + y + 1, colour);
    }

    private void renderArrow(GuiGraphics graphics) {
        int x = boxX + boxWidth - ARROW_RIGHT;
        int top = boxY + boxHeight - ARROW_BOTTOM + (ticks / 8 & 1);
        for (int i = 0; i < ARROW_ROWS; i++) {
            int halfWidth = ARROW_ROWS - 1 - i;
            graphics.fill(x - halfWidth - 1, top + i - 1, x + halfWidth + 2, top + i + 2, INK);
        }
        for (int i = 0; i < ARROW_ROWS; i++) {
            int halfWidth = ARROW_ROWS - 1 - i;
            graphics.fill(x - halfWidth, top + i, x + halfWidth + 1, top + i + 1, i == 0 ? PARCHMENT : GOLD);
        }
    }
}
