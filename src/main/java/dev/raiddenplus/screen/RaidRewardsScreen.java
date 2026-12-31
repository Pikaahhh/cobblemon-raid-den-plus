package dev.raiddenplus.screen;

import com.mojang.blaze3d.platform.InputConstants;
import dev.raiddenplus.PacketsClient;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battle.RaidMusic;
import dev.raiddenplus.compat.*;
import dev.raiddenplus.megaden.MegaDens;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public class RaidRewardsScreen extends RaidListScreen {
    private static final float TITLE_SCALE = 1.5f;
    private static final float MIN_TITLE_SCALE = TITLE_SCALE * 0.6f;
    private static final int TITLE_CENTRE_Y = ICON_Y + ICON_SIZE / 2;
    private static final int REWARDS_Y = Math.round(TITLE_CENTRE_Y + 3.5f * TITLE_SCALE) + 9;
    private static final int ROWS_Y = REWARDS_Y + LIST_OFFSET_Y;
    private static final int FEET_Y = CARD_HEIGHT - 7;
    private static final int NAME_OFFSET_X = 20;
    private static final float BLINK_MIN_ALPHA = 0.35f;
    private static final float BLINK_SECONDS = 1f;
    private static final float CLICK_DELAY_SECONDS = 0.5f;
    private static final float LEAVE_AFTER_SECONDS = 3f;

    private final int stars;
    private final String tera;
    private final String species;
    private final List<String> aspects;
    private final List<RewardItem> items;
    private final boolean preview;
    private final boolean isMaxRaid;
    private final @Nullable RaidModel pokemon;

    private int namesWidth;
    private int countX;
    private int countRight;
    private int trackX;
    private long openedAt = -1;
    private long continuedAt = -1;

    public RaidRewardsScreen(Component name, int stars, String tera, List<RewardItem> items, boolean preview, boolean caught,
            String species, List<String> aspects, boolean isMaxRaid) {
        super(Component.translatable(caught ? "raid_den_plus.sv_raid.caught" : "raid_den_plus.sv_raid.defeated", name), ROWS_Y, FEET_Y);
        this.stars = Math.max(1, Math.min(7, stars));
        this.tera = tera == null ? "normal" : tera;
        this.isMaxRaid = isMaxRaid;
        this.species = species == null ? "" : species;
        this.aspects = aspects == null ? List.of() : List.copyOf(aspects);
        this.items = List.copyOf(items);
        this.preview = preview;
        pokemon = RaidModel.create(species, aspects);
    }

    @Override int getRowCount() { return items.size(); }

    @Override
    protected void init() {
        super.init();
        int longestName = items.stream().mapToInt(item -> font.width(item.stack.getHoverName())).max().orElse(0);
        int longestCount = items.stream().mapToInt(item -> font.width(String.valueOf(item.count))).max().orElse(0);
        namesWidth = Math.clamp(longestName, 70, 116);
        countX = LEFT_MARGIN + NAME_OFFSET_X + namesWidth + 7;
        countRight = countX + font.width("×") + Math.max(longestCount, font.width("9"));
        trackX = countRight + 7;
        // init runs again when the window gets resized and the sounds shouldn't play again
        if (openedAt >= 0) return;
        openedAt = System.nanoTime();
        SvRaidIntroClient.playRaidSound("raid_reward_star");
        SvRaidWinClient.playResultMusic();
    }

    @Override public boolean shouldCloseOnEsc() { return false; }
    @Override public void onClose() {}
    private static double getSecondsSince(long startedAt) { return (System.nanoTime() - startedAt) / 1e9; }

    private void pressContinue() {
        if (continuedAt >= 0 || openedAt < 0 || getSecondsSince(openedAt) < CLICK_DELAY_SECONDS) return;
        continuedAt = System.nanoTime();
        playClickSound();
        RaidMusic.stop();
        SvRaidWinClient.leaveRewards(preview);
    }

    @Override
    public void tick() {
        super.tick();
        if (continuedAt < 0 || getSecondsSince(continuedAt) < LEAVE_AFTER_SECONDS || minecraft.screen != this) return;
        RaidDenPlus.LOGGER.warn("The raid rewards screen was still up after Next; closing it");
        minecraft.setScreen(null);
        if (PacketsClient.canSend(SvRaidWin.NextPacket.TYPE)) PacketDistributor.sendToServer(new SvRaidWin.NextPacket());
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        switch (key) {
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER, InputConstants.KEY_SPACE, InputConstants.KEY_E,
                    InputConstants.KEY_ESCAPE -> pressContinue();
            case InputConstants.KEY_UP -> scrollBy(-ROW_HEIGHT);
            case InputConstants.KEY_DOWN -> scrollBy(ROW_HEIGHT);
            default -> {
                return super.keyPressed(key, scanCode, modifiers);
            }
        }
        return true;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!super.mouseClicked(mouseX, mouseY, button)) pressContinue();
        return true;
    }

    private int getBandStart(int y) { return 293 - y * (293 - trackX - TRACK_WIDTH - 2) / FEET_Y; }

    @Override
    void drawCard(GuiGraphics graphics, int mouseX, int mouseY) {
        if (isMaxRaid) drawBackground(graphics, CardLook.MAX, stars, y -> RaidLobbyScreen.BAND_TOP_X - y);
        else drawBackground(graphics, tera.equals(MegaDens.MAP_CARD) ? CardLook.MEGA : CardLook.TERA, stars, this::getBandStart);
        drawTitle(graphics, getTitle().copy().withStyle(ChatFormatting.BOLD), ICON_X - 4 - LEFT_MARGIN - (isMaxRaid ? 26 : 0));
        drawIcon(graphics, species, aspects, tera);
        drawList(graphics);
        if (pokemon != null) drawBoss(graphics, pokemon, FEET_Y, 150, 140, 0);
        drawContinuePrompt(graphics);
    }

    private void drawTitle(GuiGraphics graphics, Component title, float maxWidth) {
        float scale = Math.min(TITLE_SCALE, maxWidth / Math.max(1, font.width(title)));
        if (scale < MIN_TITLE_SCALE) {
            scale = MIN_TITLE_SCALE;
            String shortened = font.plainSubstrByWidth(title.getString(), (int) Math.max(0, maxWidth / MIN_TITLE_SCALE - font.width("…")));
            title = Component.literal(shortened + "…");
        }
        drawText(graphics, title, LEFT_MARGIN, TITLE_CENTRE_Y - 3.5f * scale, look.textColour(), true, scale);
    }

    private void drawList(GuiGraphics graphics) {
        drawHeading(graphics, "raid_den_plus.sv_raid.rewards", REWARDS_Y, countRight);
        scroll = Math.clamp(scroll, 0, getMaxScroll());
        enableCardScissor(graphics, 0, ROWS_Y, trackX, FEET_Y);
        for (int i = 0; i < items.size(); i++) {
            int y = ROWS_Y + i * ROW_HEIGHT - scroll;
            if (y + ROW_HEIGHT <= ROWS_Y || y >= FEET_Y) continue;
            if (i < items.size() - 1) {
                for (int x = LEFT_MARGIN; x < countRight; x += 2) {
                    graphics.fill(x, y + ROW_HEIGHT - 1, x + 1, y + ROW_HEIGHT, look.dividerColour());
                }
            }
            RewardItem item = items.get(i);
            graphics.renderItem(item.stack, LEFT_MARGIN, y + 1);
            graphics.drawString(font, cutToFit(item.stack.getHoverName(), namesWidth), LEFT_MARGIN + NAME_OFFSET_X, y + NAME_OFFSET_Y,
                    look.textColour(), true);
            graphics.drawString(font, "×", countX, y + NAME_OFFSET_Y, look.textColour(), true);
            graphics.drawString(font, String.valueOf(item.count), countX + font.width("×"), y + NAME_OFFSET_Y, look.textColour(), true);
        }
        disableCardScissor(graphics);
        drawScrollBar(graphics, trackX);
    }

    private void drawContinuePrompt(GuiGraphics graphics) {
        float alpha = BLINK_MIN_ALPHA + (1 - BLINK_MIN_ALPHA)
                * (float) (0.5 + 0.5 * Math.cos(2 * Math.PI * getSecondsSince(openedAt) / BLINK_SECONDS));
        Component prompt = Component.translatable("raid_den_plus.sv_raid.continue");
        int colour = Math.round(alpha * 255) << 24 | look.textColour() & 0xFFFFFF;
        drawText(graphics, prompt, (CARD_WIDTH - font.width(prompt)) / 2f, CARD_HEIGHT + 7, colour, true, 1f);
    }
}
