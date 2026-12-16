package dev.raiddenplus.screen;

import com.mojang.blaze3d.platform.InputConstants;
import dev.raiddenplus.PacketsClient;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battle.RaidMusic;
import dev.raiddenplus.compat.RewardItem;
import dev.raiddenplus.compat.SvRaidIntroClient;
import dev.raiddenplus.compat.SvRaidWin;
import dev.raiddenplus.compat.SvRaidWinClient;
import dev.raiddenplus.ui.ScrollDrag;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * A won raid's rewards (compat.SvRaidWin), drawn on RaidCardScreen.
 * <ul>
 * <li>Left: "You Caught &lt;Name&gt;!" or "You Defeated &lt;Name&gt;!" at 1.5x, its capitals centred on the Tera icon's middle;
 *     "Rewards" with its rule; the list (each item's 16 x 16 icon, its name, the "×" column and the count), dotted separators, its
 *     bottom on the Pokémon's feet line so the last row shows cut; a 2 px slate track with a cream thumb sized to the visible share,
 *     7 px right of the counts. It scrolls by the wheel, the thumb (ScrollDrag) or Up and Down, a row at a time, in pixels.</li>
 * <li>Right: the band from a slanted slash (x SLASH_TOP on the top row to 2 px right of the scroll bar on the feet line), the Tera
 *     icon, and the caught or beaten Pokémon in full colour, its live model standing on the feet line (RaidModel).</li>
 * <li>Under the card: "Click Anywhere To Continue..." in cream, fading between full and BLINK_LOW once a BLINK_SECONDS. A click
 *     anywhere, Enter, Space, E or Escape continues (compat.SvRaidWinClient.next: the white flash, the screen staying under it until
 *     the white). Nothing happens for the first CLICK_DELAY seconds, so the click that threw the ball can't skip it. If the
 *     screen is still up LEAVE_AFTER seconds after continuing (the flash never took it), it closes itself and tells the server.</li>
 * </ul>
 */
public class RaidRewardsScreen extends RaidCardScreen {
    // ---- layout (card pixels)
    /** The title: bold at 1.5x, its capitals centred on the Tera icon's middle. */
    private static final float TITLE_SCALE = 1.5f;
    private static final int TITLE_MID = ICON_Y + ICON / 2;
    /** "Rewards" 9 below the title's capitals (the lobby's rhythm), the rows LIST_DY under it, down to the feet line. */
    private static final int REWARDS_Y = Math.round(TITLE_MID + 3.5f * TITLE_SCALE) + 9, ROWS_Y = REWARDS_Y + LIST_DY, FEET_Y = CH - 7, VIEW_H = FEET_Y - ROWS_Y;
    /** A row: icon at ML 1 down, the name NAME_DX in and NAME_DY down; the "×" COUNT_GAP after the longest name; the track
     *  TRACK_GAP after the counts, TRACK_W wide, its thumb at least THUMB_MIN. */
    private static final int ICON_DY = 1, NAME_DX = 20, NAME_DY = 5, COUNT_GAP = 7, TRACK_GAP = 7, TRACK_W = 2, THUMB_MIN = 6;
    /** The names' column is as wide as the longest name, kept within these (a longer one is cut), so the slash stays clear of the
     *  Pokémon (Electric Tera Shard, the longest, fits). */
    private static final int NAMES_MIN = 70, NAMES_MAX = 116;
    /** The slash: x SLASH_TOP on the top row, SLASH_CLEAR right of the scroll bar on the feet line. */
    private static final int SLASH_TOP = 293, SLASH_CLEAR = 2, LOBBY_SLASH_TOP = 272;
    /** The Pokémon: on the feet line, centred on BOSS_CX, at most this tall and wide. */
    private static final int POKEMON_H = 140, POKEMON_W = 150;
    /** "Click Anywhere To Continue...": its top under the card, its fade and its cycle. */
    private static final int PROMPT_Y = CH + 7;
    private static final float BLINK_LOW = 0.35f, BLINK_SECONDS = 1f, CLICK_DELAY = 0.5f;
    /** Seconds after continuing before the screen closes itself; the flash normally takes it well before. */
    private static final float LEAVE_AFTER = 3f;

    private final int stars;
    private final String tera, species;
    /** A Max raid's card (SvRaidWinClient: told by the den, since a 6 star Tera raid's boss is Tera Stellar too). */
    private final boolean max;
    private final List<String> aspects;
    private final List<RewardItem> items;
    private final boolean preview;
    private final @Nullable RaidModel pokemon;
    /** The list's layout from its names (init): the names' width, the "×" column, the counts' end, the track. */
    private int namesW, countX, countEnd, trackX, slashBottom;
    /** How far the list is scrolled, in pixels. */
    private int scroll;
    private long openedAt = -1, nextAt = -1;
    private boolean opened, done;
    private final ScrollDrag listBar = scrollDrag(() -> scroll, value -> scroll = value);

    public RaidRewardsScreen(Component name, int stars, String tera, List<RewardItem> items, boolean preview, boolean caught, String species,
                             List<String> aspects, boolean max) {
        super(Component.translatable(caught ? "raid_den_plus.sv_raid.caught" : "raid_den_plus.sv_raid.defeated", name));
        this.stars = Math.max(1, Math.min(7, stars));
        this.tera = tera == null ? "normal" : tera;
        this.max = max;
        this.species = species == null ? "" : species;
        this.aspects = aspects == null ? List.of() : List.copyOf(aspects);
        this.items = List.copyOf(items);
        this.preview = preview;
        this.pokemon = RaidModel.of(species, aspects, RaidModel.YAW_LEFT);   // facing the rewards
    }

    @Override
    protected void init() {
        super.init();
        int longest = 0;
        for (RewardItem entry : items) longest = Math.max(longest, font.width(entry.stack.getHoverName()));
        int counts = 0;
        for (RewardItem entry : items) counts = Math.max(counts, font.width(String.valueOf(entry.count)));
        namesW = Math.clamp(longest, NAMES_MIN, NAMES_MAX);
        countX = ML + NAME_DX + namesW + COUNT_GAP;
        countEnd = countX + font.width("×") + Math.max(counts, font.width("9"));
        trackX = countEnd + TRACK_GAP;
        slashBottom = trackX + TRACK_W + SLASH_CLEAR;
        if (!opened) {
            openedAt = System.nanoTime();
            // the game's rewards screen: its pop-in and its music (the fanfare, then its loop)
            SvRaidIntroClient.sfx("raid_reward_star");
            SvRaidWinClient.resultMusic();   // once through then a fade (SvRaidWinClient.RESULT_LOOPS)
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

    /** Continued, but the flash never closed this (one was already running): closes it and sends Next itself. A second Next is
     *  ignored by the server. */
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
        if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER || key == InputConstants.KEY_SPACE || key == InputConstants.KEY_E
                || key == InputConstants.KEY_ESCAPE) {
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

    /** A click on the scroll bar scrolls; anywhere else continues. */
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

    /** The slanted slash: x on row y. */
    private int slash(int y) {
        return SLASH_TOP - y * (SLASH_TOP - slashBottom) / FEET_Y;
    }

    @Override
    void drawCard(GuiGraphics graphics, int mx, int my, float partialTick) {
        // a Max card keeps the lobby's 45 degree slash (RaidLobbyScreen.SLASH_TOP) so the two match, even where it crosses the list
        if (max) maxBackground(graphics, y -> LOBBY_SLASH_TOP - y);
        else background(graphics, stars, this::slash);
        // the title, bold at 1.5x (a long name shrinks it to stay clear of the Tera icon)
        Component title = getTitle().copy().withStyle(ChatFormatting.BOLD);
        Fitted fitted = shrink(title, ICON_X - 4 - ML - (max ? 26 : 0), TITLE_SCALE);
        text(graphics, fitted.text(), ML, capsTop(TITLE_MID, fitted.scale()), CREAM, true, fitted.scale());
        if (max) typeIcons(graphics, species, aspects);
        else teraIcon(graphics, tera);
        list(graphics);
        if (pokemon != null) {
            scissor(graphics, 0, 0, CW, CH);
            pokemon.draw(graphics, BOSS_CX, FEET_Y, POKEMON_W, POKEMON_H, 0, partialTick);
            endScissor(graphics);
        }
        prompt(graphics);
    }

    /** "Rewards", its rule, the rows cut to the view, the scroll bar. */
    private void list(GuiGraphics graphics) {
        heading(graphics, Component.translatable("raid_den_plus.sv_raid.rewards").getString(), ML, REWARDS_Y, CREAM, 1f);
        graphics.fill(ML, REWARDS_Y + RULE_DY, countEnd, REWARDS_Y + RULE_DY + 1, CREAM_DARK);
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
            graphics.drawString(font, cut(entry.stack.getHoverName(), namesW), ML + NAME_DX, y + NAME_DY, CREAM, true);
            graphics.drawString(font, "×", countX, y + NAME_DY, CREAM, true);
            graphics.drawString(font, String.valueOf(entry.count), countX + times, y + NAME_DY, CREAM, true);
        }
        endScissor(graphics);
        int max = maxScroll();
        if (max > 0) {
            int content = items.size() * ROW_H;
            int thumb = Math.max(THUMB_MIN, Math.round(VIEW_H * VIEW_H / (float) content));
            int at = ROWS_Y + Math.round((VIEW_H - thumb) * scroll / (float) max);
            graphics.fill(trackX, ROWS_Y, trackX + TRACK_W, FEET_Y, plum ? 0xFF2A0F34 : TRACK);
            graphics.fill(trackX, at, trackX + TRACK_W, at + thumb, CREAM);
            listBar.bar(ox + trackX, ox + trackX + TRACK_W, oy + ROWS_Y, oy + FEET_Y, thumb, max);
        }
    }

    /** "Click Anywhere To Continue..." under the card, centred on it, fading in and out. */
    private void prompt(GuiGraphics graphics) {
        double t = openedAt < 0 ? 0 : (System.nanoTime() - openedAt) / 1e9;
        float alpha = BLINK_LOW + (1 - BLINK_LOW) * (float) (0.5 + 0.5 * Math.cos(2 * Math.PI * t / BLINK_SECONDS));
        Component prompt = Component.translatable("raid_den_plus.sv_raid.continue");
        int colour = Math.round(alpha * 255) << 24 | (CREAM & 0xFFFFFF);
        text(graphics, prompt, (CW - font.width(prompt)) / 2f, PROMPT_Y, colour, true, 1f);
    }

    @Override
    public void onClose() {
        // only continuing leaves (the flash closes this at its white); a screen opened over it (chat) brings it back when closed
        // (compat.SvRaidWinClient)
    }
}
