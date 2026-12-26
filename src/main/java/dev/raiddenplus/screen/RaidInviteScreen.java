package dev.raiddenplus.screen;

import com.mojang.blaze3d.platform.InputConstants;
import dev.raiddenplus.PacketsClient;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.SvRaidLobby;
import dev.raiddenplus.compat.SvRaidLobbyClient;
import dev.raiddenplus.ui.ScrollDrag;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Group invites: the raid lobby's group button opens this list of the other online players, each with an Invite button. */
public class RaidInviteScreen extends RaidCardScreen {
    private static final String KEY = "raid_den_plus.raid_invite.";
    private static final int HEADER_Y = CONTENT_Y;
    private static final int ROWS_Y = HEADER_Y + LIST_DY;
    private static final int ROW_R = RaidLobbyScreen.ROW_R;
    private static final int VIEW_ROWS = 6;
    private static final int VIEW_H = VIEW_ROWS * ROW_H;
    private static final int LIST_B = ROWS_Y + VIEW_H;
    private static final int BOX_PAD = RaidLobbyScreen.BOX_PAD;
    private static final int BTN_DY = 3;
    private static final int BTN_H = 12;
    private static final int TICK_DX = 9;
    private static final int TRACK_GAP = 4;
    private static final int TRACK_W = 2;
    private static final int THUMB_MIN = 6;
    private static final int TRACK_X = ROW_R + TRACK_GAP;
    private static final int SLASH_TOP = 293;
    private static final int SLASH_CLEAR = 2;
    private static final int SLASH_BOTTOM = TRACK_X + TRACK_W + SLASH_CLEAR;

    private static @Nullable UUID invitedLobby;
    private static final Set<UUID> INVITED = new HashSet<>();

    private record Row(UUID id, String name, PlayerInfo info) {
    }

    private final List<Row> rows = new ArrayList<>();
    private @Nullable RaidModel boss;
    private int picked = -1;
    private int scroll;
    private String hovered = "";
    private boolean drawn;
    private final ScrollDrag listBar = scrollDrag(() -> scroll, value -> scroll = value);

    public RaidInviteScreen() {
        super(Component.translatable(KEY + "players"));
    }

    private void refresh(SvRaidLobby.State s) {
        if (!s.lobby().equals(invitedLobby)) {
            invitedLobby = s.lobby();
            INVITED.clear();
        }
        rows.clear();
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        var player = Minecraft.getInstance().player;
        if (connection == null || player == null) return;
        Set<UUID> inLobby = new HashSet<>();
        for (SvRaidLobby.Seat seat : s.seats()) {
            if (seat.human()) inLobby.add(seat.id());
        }
        for (PlayerInfo info : connection.getOnlinePlayers()) {
            UUID id = info.getProfile().getId();
            if (id.equals(player.getUUID()) || inLobby.contains(id)) continue;
            rows.add(new Row(id, info.getProfile().getName(), info));
        }
        rows.sort(Comparator.comparing(Row::name, String.CASE_INSENSITIVE_ORDER));
    }

    private static boolean full(SvRaidLobby.State s) {
        return RaidLobbyScreen.humans(s) >= SvRaidLobby.most(s.tera());
    }

    private boolean invitable(SvRaidLobby.State s, int i) {
        return i >= 0 && i < rows.size() && !INVITED.contains(rows.get(i).id()) && !full(s);
    }

    private void invite(SvRaidLobby.State s, Row row) {
        if (INVITED.contains(row.id()) || full(s)) return;
        if (!PacketsClient.canSend(SvRaidLobby.Invite.TYPE)) return;
        PacketDistributor.sendToServer(new SvRaidLobby.Invite(s.lobby(), row.name()));
        INVITED.add(row.id());
        RaidDenPlus.LOGGER.debug("Invited {} to the raid lobby", row.name());
    }

    @Override
    public void onClose() {
        back();
        minecraft.setScreen(SvRaidLobbyClient.state() == null ? null : new RaidLobbyScreen());
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        SvRaidLobby.State s = SvRaidLobbyClient.state();
        if (s != null && (key == InputConstants.KEY_UP || key == InputConstants.KEY_DOWN)) {
            int step = key == InputConstants.KEY_UP ? -1 : 1;
            int start = picked < 0 ? (step > 0 ? -1 : rows.size()) : picked;
            for (int i = start + step; i >= 0 && i < rows.size(); i += step) {
                if (!invitable(s, i)) continue;
                if (i != picked) move();
                picked = i;
                int top = i * ROW_H;
                int bottom = top + ROW_H;
                if (top < scroll) {
                    scroll = top;
                } else if (bottom > scroll + VIEW_H) {
                    scroll = bottom - VIEW_H;
                }
                break;
            }
            return true;
        }
        if (s != null && (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER || key == InputConstants.KEY_SPACE)
                && invitable(s, picked)) {
            click();
            invite(s, rows.get(picked));
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY != 0) scrollBy(scrollY > 0 ? -ROW_H : ROW_H);
        return true;
    }

    private int maxScroll() {
        return Math.max(0, rows.size() * ROW_H - VIEW_H);
    }

    private void scrollBy(int pixels) {
        int before = scroll;
        scroll = Math.clamp(scroll + pixels, 0, maxScroll());
        if (scroll != before) move();
    }

    private static int slash(int y) {
        return SLASH_TOP - y * (SLASH_TOP - SLASH_BOTTOM) / LIST_B;
    }

    @Override
    void drawCard(GuiGraphics graphics, int mx, int my, float partialTick) {
        SvRaidLobby.State s = SvRaidLobbyClient.state();
        if (s == null) return;
        refresh(s);
        RaidLobbyScreen.card(this, graphics, s, RaidLobbyScreen::slash, RaidInviteScreen::slash);
        cardTitle(graphics, RaidLobbyScreen.label(s, "title").getString());
        boss = RaidLobbyScreen.band(this, graphics, s, boss, partialTick);
        String hover = list(graphics, s, mx, my);
        int w = keyCap(graphics, Component.translatable("raid_den_plus.screen.key.back"),
                Component.translatable("raid_den_plus.screen.back"), ML, RaidLobbyScreen.HINT_Y);
        spot(ML, RaidLobbyScreen.HINT_Y, w, 10, this::onClose);
        if (over(mx, my, ML, RaidLobbyScreen.HINT_Y, w, 10)) hover += "back";
        if (!hover.equals(hovered)) {
            if (drawn && !hover.isEmpty()) move();
            hovered = hover;
        }
        drawn = true;
    }

    private String list(GuiGraphics graphics, SvRaidLobby.State s, int mx, int my) {
        heading(graphics, Component.translatable(KEY + "players").getString(), ML, HEADER_Y, cream(), 1f);
        graphics.fill(ML, HEADER_Y + RULE_DY, ROW_R, HEADER_Y + RULE_DY + 1, creamDark());
        if (rows.isEmpty()) {
            graphics.drawString(font, Component.translatable(KEY + "none"), ML, ROWS_Y + RaidLobbyScreen.NAME_DY, dim(), true);
            listBar.hide();
            picked = -1;
            return "";
        }
        scroll = Math.clamp(scroll, 0, maxScroll());
        Component inviteLabel = Component.translatable(KEY + "invite");
        Component invitedLabel = Component.translatable(KEY + "invited");
        int btnW = Math.max(font.width(inviteLabel), font.width(invitedLabel)) + 2 * BOX_PAD;
        int btnX = ROW_R - btnW;
        int inviteX = btnX + (btnW - font.width(inviteLabel) + 1) / 2;
        int nameRoom = btnX - RaidLobbyScreen.ARROW_DX - 4 - TEXT_X;
        boolean full = full(s);
        boolean inView = my >= ROWS_Y && my < LIST_B;
        if (inView && !listBar.held()) {
            for (int i = 0; i < rows.size(); i++) {
                int y = ROWS_Y + i * ROW_H - scroll;
                if (invitable(s, i) && over(mx, my, btnX - RaidLobbyScreen.ARROW_DX, y, ROW_R - btnX + RaidLobbyScreen.ARROW_DX, ROW_H))
                    picked = i;
            }
        }
        if (!invitable(s, picked)) picked = -1;
        String hover = "";
        scissor(graphics, 0, ROWS_Y, TRACK_X, LIST_B);
        for (int i = 0; i < rows.size(); i++) {
            int y = ROWS_Y + i * ROW_H - scroll;
            if (y + ROW_H <= ROWS_Y || y >= LIST_B) continue;
            Row row = rows.get(i);
            PlayerFaceRenderer.draw(graphics, row.info().getSkin(), ML, y + 1, RaidLobbyScreen.FACE);
            graphics.drawString(font, cut(Component.literal(row.name()), nameRoom), TEXT_X, y + RaidLobbyScreen.NAME_DY, cream(), true);
            int textY = y + RaidLobbyScreen.NAME_DY;
            if (INVITED.contains(row.id())) {
                sprite(graphics, RaidLobbyScreen.TICK, btnX + BOX_PAD - TICK_DX + 1, y + RaidLobbyScreen.TICK_DY + 1, 1,
                        RaidLobbyScreen.TICK_SHADOW);
                sprite(graphics, RaidLobbyScreen.TICK, btnX + BOX_PAD - TICK_DX, y + RaidLobbyScreen.TICK_DY, 1,
                        RaidLobbyScreen.TICK_GREEN);
                graphics.drawString(font, invitedLabel, btnX + BOX_PAD, textY, dim(), true);
            } else if (full) {
                graphics.drawString(font, inviteLabel, inviteX, textY, dim(), true);
            } else if (i == picked) {
                int y0 = y + BTN_DY;
                int y1 = y0 + BTN_H;
                box(graphics, btnX, y0, ROW_R, y1, boxColour(), 1);
                graphics.fill(btnX + 1, y1 - 1, ROW_R - 1, y1, boxDark());
                marker(graphics, btnX - RaidLobbyScreen.ARROW_DX, textY, RaidLobbyScreen.ARROW);
                graphics.drawString(font, inviteLabel, inviteX, textY, ink(), false);
                if (over(mx, my, btnX - RaidLobbyScreen.ARROW_DX, y, ROW_R - btnX + RaidLobbyScreen.ARROW_DX, ROW_H) && inView)
                    hover = "invite" + i;
            } else {
                graphics.drawString(font, inviteLabel, inviteX, textY, cream(), true);
            }
            if (invitable(s, i)) {
                int top = Math.max(y, ROWS_Y);
                int bottom = Math.min(y + ROW_H, LIST_B);
                if (bottom > top) {
                    spot(btnX - RaidLobbyScreen.ARROW_DX, top, ROW_R - btnX + RaidLobbyScreen.ARROW_DX, bottom - top, () -> invite(s, row));
                }
            }
        }
        endScissor(graphics);
        int most = maxScroll();
        if (most > 0) {
            int content = rows.size() * ROW_H;
            int thumb = Math.max(THUMB_MIN, Math.round(VIEW_H * VIEW_H / (float) content));
            int at = ROWS_Y + Math.round((VIEW_H - thumb) * scroll / (float) most);
            graphics.fill(TRACK_X, ROWS_Y, TRACK_X + TRACK_W, LIST_B, mega ? MEGA_TRACK : plum ? 0xFF2A0F34 : TRACK);
            graphics.fill(TRACK_X, at, TRACK_X + TRACK_W, at + thumb, cream());
            listBar.bar(ox + TRACK_X, ox + TRACK_X + TRACK_W, oy + ROWS_Y, oy + LIST_B, thumb, most);
        }
        return hover;
    }
}
