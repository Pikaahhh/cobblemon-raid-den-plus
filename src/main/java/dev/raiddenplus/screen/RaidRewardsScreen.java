package dev.raiddenplus.screen;

import com.mojang.blaze3d.platform.InputConstants;
import dev.raiddenplus.PacketsClient;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battle.RaidMusic;
import dev.raiddenplus.compat.RewardItem;
import dev.raiddenplus.compat.SvRaidIntroClient;
import dev.raiddenplus.compat.SvRaidWin;
import dev.raiddenplus.compat.SvRaidWinClient;
import dev.raiddenplus.megaden.MegaDens;
import dev.raiddenplus.ui.ScrollDrag;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** A won raid's rewards, drawn on RaidCardScreen. */
public class RaidRewardsScreen extends RaidCardScreen {
    private static final float TITLE_SCALE = 1.5f;
    private static final int TITLE_MID = ICON_Y + ICON / 2;
    private static final int REWARDS_Y = Math.round(TITLE_MID + 3.5f * TITLE_SCALE) + 9;
    private static final int ROWS_Y = REWARDS_Y + LIST_DY;
    private static final int FEET_Y = CH - 7;
    private static final int VIEW_H = FEET_Y - ROWS_Y;
    private static final int ICON_DY = 1;
    private static final int NAME_DX = 20;
    private static final int NAME_DY = 5;
    private static final int COUNT_GAP = 7;
    private static final int TRACK_GAP = 7;
    private static final int TRACK_W = 2;
    private static final int THUMB_MIN = 6;
    private static final int NAMES_MIN = 70;
    private static final int NAMES_MAX = 116;
    private static final int SLASH_TOP = 293;
    private static final int SLASH_CLEAR = 2;
    private static final int LOBBY_SLASH_TOP = 272;
    private static final int POKEMON_H = 140;
    private static final int POKEMON_W = 150;
    private static final int PROMPT_Y = CH + 7;
    private static final float BLINK_LOW = 0.35f;
    private static final float BLINK_SECONDS = 1f;
    private static final float CLICK_DELAY = 0.5f;
    private static final float LEAVE_AFTER = 3f;

    private final int stars;
    private final String tera, species;
    private final boolean max;
    private final List<String> aspects;
    private final List<RewardItem> items;
    private final boolean preview;
    private final @Nullable RaidModel pokemon;
    private int namesW, countX, countEnd, trackX, slashBottom;
    private int scroll;
    private long openedAt = -1;
    private long nextAt = -1;
    private boolean opened, done;
    private final ScrollDrag listBar = scrollDrag(() -> scroll, value -> scroll = value);

    public RaidRewardsScreen(Component name, int stars, String tera, List<RewardItem> items, boolean preview, boolean caught,
            String species, List<String> aspects, boolean max) {
        super(Component.translatable(caught ? "raid_den_plus.sv_raid.caught" : "raid_den_plus.sv_raid.defeated", name));
        this.stars = Math.max(1, Math.min(7, stars));
        this.tera = tera == null ? "normal" : tera;
        this.max = max;
        this.species = species == null ? "" : species;
        this.aspects = aspects == null ? List.of() : List.copyOf(aspects);
        this.items = List.copyOf(items);
        this.preview = preview;
        this.pokemon = RaidModel.of(species, aspects, RaidModel.YAW_LEFT);
    }

    @Override
    protected void init() {
        super.init();
        int longest = 0;
        for (RewardItem entry : items) {
            longest = Math.max(longest, font.width(entry.stack.getHoverName()));
        }
        int counts = 0;
        for (RewardItem entry : items) {
            counts = Math.max(counts, font.width(String.valueOf(entry.count)));
        }
        namesW = Math.clamp(longest, NAMES_MIN, NAMES_MAX);
        countX = ML + NAME_DX + namesW + COUNT_GAP;
        countEnd = countX + font.width("×") + Math.max(counts, font.width("9"));
        trackX = countEnd + TRACK_GAP;
        slashBottom = trackX + TRACK_W + SLASH_CLEAR;
        if (!opened) {
            openedAt = System.nanoTime();
            SvRaidIntroClient.sfx("raid_reward_star");
            SvRaidWinClient.resultMusic();
        }
        opened = true;
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    private boolean ready() {
        return openedAt >= 0 && (System.nanoTime() - openedAt) / 1e9 >= CLICK_DELAY;
    }

    private void next() {
        if (done || !ready()) return;
        done = true;
        nextAt = System.nanoTime();
        click();
        RaidMusic.stop();
        SvRaidWinClient.next(preview);
    }

    @Override
    public void tick() {
        super.tick();
        if (!done || (System.nanoTime() - nextAt) / 1e9 < LEAVE_AFTER || minecraft.screen != this) return;
        RaidDenPlus.LOGGER.warn("The raid rewards screen was still up after Next; closing it");
        minecraft.setScreen(null);
        if (PacketsClient.canSend(SvRaidWin.Next.TYPE)) PacketDistributor.sendToServer(new SvRaidWin.Next());
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER || key == InputConstants.KEY_SPACE
                || key == InputConstants.KEY_E || key == InputConstants.KEY_ESCAPE) {
            next();
            return true;
        }
        if (key == InputConstants.KEY_UP || key == InputConstants.KEY_DOWN) {
            scrollBy(key == InputConstants.KEY_UP ? -ROW_H : ROW_H);
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY != 0) scrollBy(scrollY > 0 ? -ROW_H : ROW_H);
        return true;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) return true;
        next();
        return true;
    }

    private int maxScroll() {
        return Math.max(0, items.size() * ROW_H - VIEW_H);
    }

    private void scrollBy(int pixels) {
        int before = scroll;
        scroll = Math.clamp(scroll + pixels, 0, maxScroll());
        if (scroll != before) move();
    }

    private int slash(int y) {
        return SLASH_TOP - y * (SLASH_TOP - slashBottom) / FEET_Y;
    }

    @Override
    void drawCard(GuiGraphics graphics, int mx, int my, float partialTick) {
        boolean megaCard = MegaDens.CARD.equals(tera);
        if (max) {
            maxBackground(graphics, y -> LOBBY_SLASH_TOP - y);
        } else if (megaCard) {
            megaBackground(graphics, this::slash);
        } else {
            background(graphics, stars, this::slash);
        }
        Component title = getTitle().copy().withStyle(ChatFormatting.BOLD);
        Fitted fitted = shrink(title, ICON_X - 4 - ML - (max ? 26 : 0), TITLE_SCALE);
        text(graphics, fitted.text(), ML, capsTop(TITLE_MID, fitted.scale()), cream(), true, fitted.scale());
        if (max) {
            typeIcons(graphics, species, aspects);
        } else if (megaCard) {
            megaSymbol(graphics);
        } else {
            teraIcon(graphics, tera);
        }
        list(graphics);
        if (pokemon != null) {
            scissor(graphics, 0, 0, CW, CH);
            pokemon.draw(graphics, BOSS_CX, FEET_Y, POKEMON_W, POKEMON_H, 0, partialTick);
            endScissor(graphics);
        }
        prompt(graphics);
    }

    private void list(GuiGraphics graphics) {
        heading(graphics, Component.translatable("raid_den_plus.sv_raid.rewards").getString(), ML, REWARDS_Y, cream(), 1f);
        graphics.fill(ML, REWARDS_Y + RULE_DY, countEnd, REWARDS_Y + RULE_DY + 1, creamDark());
        scroll = Math.clamp(scroll, 0, maxScroll());
        int times = font.width("×");
        scissor(graphics, 0, ROWS_Y, trackX, FEET_Y);
        int rows = items.size();
        for (int k = 0; k < rows; k++) {
            int y = ROWS_Y + k * ROW_H - scroll;
            if (y + ROW_H <= ROWS_Y || y >= FEET_Y) continue;
            if (k < rows - 1) dotted(graphics, ML, countEnd, y + ROW_H - 1);
            RewardItem entry = items.get(k);
            graphics.renderItem(entry.stack, ML, y + ICON_DY);
            graphics.drawString(font, cut(entry.stack.getHoverName(), namesW), ML + NAME_DX, y + NAME_DY, cream(), true);
            graphics.drawString(font, "×", countX, y + NAME_DY, cream(), true);
            graphics.drawString(font, String.valueOf(entry.count), countX + times, y + NAME_DY, cream(), true);
        }
        endScissor(graphics);
        int max = maxScroll();
        if (max > 0) {
            int content = items.size() * ROW_H;
            int thumb = Math.max(THUMB_MIN, Math.round(VIEW_H * VIEW_H / (float) content));
            int at = ROWS_Y + Math.round((VIEW_H - thumb) * scroll / (float) max);
            graphics.fill(trackX, ROWS_Y, trackX + TRACK_W, FEET_Y, mega ? MEGA_TRACK : plum ? 0xFF2A0F34 : TRACK);
            graphics.fill(trackX, at, trackX + TRACK_W, at + thumb, cream());
            listBar.bar(ox + trackX, ox + trackX + TRACK_W, oy + ROWS_Y, oy + FEET_Y, thumb, max);
        }
    }

    private void prompt(GuiGraphics graphics) {
        double t = openedAt < 0 ? 0 : (System.nanoTime() - openedAt) / 1e9;
        float alpha = BLINK_LOW + (1 - BLINK_LOW) * (float) (0.5 + 0.5 * Math.cos(2 * Math.PI * t / BLINK_SECONDS));
        Component prompt = Component.translatable("raid_den_plus.sv_raid.continue");
        int colour = Math.round(alpha * 255) << 24 | (cream() & 0xFFFFFF);
        text(graphics, prompt, (CW - font.width(prompt)) / 2f, PROMPT_Y, colour, true, 1f);
    }

    @Override
    public void onClose() {
    }
}
