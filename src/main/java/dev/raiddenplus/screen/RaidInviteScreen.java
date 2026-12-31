package dev.raiddenplus.screen;

import com.mojang.blaze3d.platform.InputConstants;
import dev.raiddenplus.PacketsClient;
import dev.raiddenplus.compat.SvRaidLobby;
import dev.raiddenplus.compat.SvRaidLobbyClient;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.*;

public class RaidInviteScreen extends RaidListScreen {
    private static final String LANG_PREFIX = "raid_den_plus.raid_invite.";
    private static final int ROWS_Y = CONTENT_Y + LIST_OFFSET_Y;
    private static final int LIST_HEIGHT = 6 * ROW_HEIGHT;
    private static final int LIST_BOTTOM = ROWS_Y + LIST_HEIGHT;
    private static final int ROW_RIGHT = RaidLobbyScreen.RULE_RIGHT;
    private static final int TRACK_X = ROW_RIGHT + 4;
    private static final int BAND_TOP_X = 293;
    private static final int BAND_BOTTOM_X = TRACK_X + TRACK_WIDTH + 2;

    private static @Nullable UUID invitedLobby;
    private static final Set<UUID> INVITED = new HashSet<>();

    private record Row(UUID id, String name, PlayerInfo info) {}

    private final List<Row> rows = new ArrayList<>();
    private int pickedRow = -1;

    public RaidInviteScreen() { super(Component.translatable(LANG_PREFIX + "players"), ROWS_Y, LIST_BOTTOM); }
    @Override int getRowCount() { return rows.size(); }

    private void refreshRows(SvRaidLobby.State state) {
        if (!state.lobbyId().equals(invitedLobby)) {
            invitedLobby = state.lobbyId();
            INVITED.clear();
        }
        rows.clear();
        ClientPacketListener connection = minecraft.getConnection();
        if (connection == null || minecraft.player == null) return;
        Set<UUID> inLobby = new HashSet<>(Set.of(minecraft.player.getUUID()));
        for (SvRaidLobby.Seat seat : state.seats()) if (seat.isHuman()) inLobby.add(seat.id());
        for (PlayerInfo info : connection.getOnlinePlayers()) {
            UUID id = info.getProfile().getId();
            if (!inLobby.contains(id)) rows.add(new Row(id, info.getProfile().getName(), info));
        }
        rows.sort(Comparator.comparing(Row::name, String.CASE_INSENSITIVE_ORDER));
    }

    private static boolean isFull(SvRaidLobby.State state) {
        return RaidLobbyScreen.countPlayers(state) >= SvRaidLobby.getMaxPlayers(state.raidType());
    }

    private boolean canInvite(SvRaidLobby.State state, int row) {
        return row >= 0 && row < rows.size() && !INVITED.contains(rows.get(row).id()) && !isFull(state);
    }

    private void invite(SvRaidLobby.State state, Row row) {
        if (INVITED.contains(row.id()) || isFull(state) || !PacketsClient.canSend(SvRaidLobby.Invite.TYPE)) return;
        PacketDistributor.sendToServer(new SvRaidLobby.Invite(state.lobbyId(), row.name()));
        INVITED.add(row.id());
    }

    @Override
    public void onClose() {
        playBackSound();
        minecraft.setScreen(SvRaidLobbyClient.getState() == null ? null : new RaidLobbyScreen());
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        SvRaidLobby.State state = SvRaidLobbyClient.getState();
        if (state == null) return super.keyPressed(key, scanCode, modifiers);
        switch (key) {
            case InputConstants.KEY_UP -> pickNext(state, -1);
            case InputConstants.KEY_DOWN -> pickNext(state, 1);
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER, InputConstants.KEY_SPACE -> {
                if (!canInvite(state, pickedRow)) return super.keyPressed(key, scanCode, modifiers);
                playClickSound();
                invite(state, rows.get(pickedRow));
            }
            default -> {
                return super.keyPressed(key, scanCode, modifiers);
            }
        }
        return true;
    }

    private void pickNext(SvRaidLobby.State state, int step) {
        int row = (pickedRow < 0 && step < 0 ? rows.size() : pickedRow) + step;
        while (row >= 0 && row < rows.size() && !canInvite(state, row)) row += step;
        if (row < 0 || row >= rows.size()) return;
        if (row != pickedRow) playMoveSound();
        pickedRow = row;
        scroll = Math.clamp(scroll, (row + 1) * ROW_HEIGHT - LIST_HEIGHT, row * ROW_HEIGHT);
    }

    private static int getBandStart(int y) {
        return BAND_TOP_X - y * (BAND_TOP_X - BAND_BOTTOM_X) / LIST_BOTTOM;
    }

    @Override
    void drawCard(GuiGraphics graphics, int mouseX, int mouseY) {
        listBar.hide();
        SvRaidLobby.State state = SvRaidLobbyClient.getState();
        if (state == null) return;
        refreshRows(state);
        drawLobbyCard(graphics, state, RaidInviteScreen::getBandStart);
        drawLobbyBoss(graphics, state);
        String hoveredPart = drawList(graphics, state, mouseX, mouseY);
        if (drawBackHint(graphics, mouseX, mouseY)) hoveredPart += "back";
        setHovered(hoveredPart);
    }

    private String drawList(GuiGraphics graphics, SvRaidLobby.State state, int mouseX, int mouseY) {
        drawHeading(graphics, LANG_PREFIX + "players", CONTENT_Y, ROW_RIGHT);
        if (rows.isEmpty()) {
            graphics.drawString(font, Component.translatable(LANG_PREFIX + "none"), LEFT_MARGIN, ROWS_Y + NAME_OFFSET_Y,
                    look.dimTextColour(), true);
            pickedRow = -1;
            return "";
        }

        scroll = Math.clamp(scroll, 0, getMaxScroll());
        Component inviteLabel = Component.translatable(LANG_PREFIX + "invite");
        Component invitedLabel = Component.translatable(LANG_PREFIX + "invited");
        int buttonWidth = Math.max(font.width(inviteLabel), font.width(invitedLabel)) + 2 * BOX_PADDING;
        int buttonX = ROW_RIGHT - buttonWidth;
        int clickX = buttonX - ARROW_OFFSET_X;
        int inviteX = buttonX + (buttonWidth - font.width(inviteLabel) + 1) / 2;
        int hoveredRow = -1;
        if (mouseY >= ROWS_Y && mouseY < LIST_BOTTOM && mouseX >= clickX && mouseX < ROW_RIGHT) {
            hoveredRow = (mouseY - ROWS_Y + scroll) / ROW_HEIGHT;
        }
        if (canInvite(state, hoveredRow) && !listBar.isDragging()) pickedRow = hoveredRow;
        if (!canInvite(state, pickedRow)) pickedRow = -1;
        enableCardScissor(graphics, 0, ROWS_Y, TRACK_X, LIST_BOTTOM);
        for (int i = scroll / ROW_HEIGHT; i < rows.size() && i * ROW_HEIGHT < scroll + LIST_HEIGHT; i++) {
            Row row = rows.get(i);
            int y = ROWS_Y + i * ROW_HEIGHT - scroll;
            int textY = y + NAME_OFFSET_Y;
            PlayerFaceRenderer.draw(graphics, row.info().getSkin(), LEFT_MARGIN, y + 1, 16);
            graphics.drawString(font, cutToFit(Component.literal(row.name()), clickX - 4 - TEXT_X), TEXT_X, textY, look.textColour(), true);
            if (INVITED.contains(row.id())) {
                drawTick(graphics, buttonX + BOX_PADDING - 9, textY + 1);
                graphics.drawString(font, invitedLabel, buttonX + BOX_PADDING, textY, look.dimTextColour(), true);
                continue;
            }
            if (i == pickedRow) drawPickedBox(graphics, inviteLabel, inviteX, buttonX, ROW_RIGHT, y + 3, y + 15, textY);
            else graphics.drawString(font, inviteLabel, inviteX, textY, isFull(state) ? look.dimTextColour() : look.textColour(), true);
            if (isFull(state)) continue;
            int clickY = Math.max(y, ROWS_Y);
            addClickSpot(clickX, clickY, ROW_RIGHT - clickX, Math.min(y + ROW_HEIGHT, LIST_BOTTOM) - clickY, false,
                    () -> invite(state, row));
        }

        disableCardScissor(graphics);
        drawScrollBar(graphics, TRACK_X);
        if (pickedRow >= 0 && pickedRow == hoveredRow) return "invite" + pickedRow;
        return "";
    }
}
