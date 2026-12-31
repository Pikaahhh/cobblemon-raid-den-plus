package dev.raiddenplus.screen;

import com.cobblemon.mod.common.client.render.models.blockbench.FloatingState;
import com.mojang.blaze3d.platform.InputConstants;
import dev.raiddenplus.compat.SvRaidLobby;
import dev.raiddenplus.compat.SvRaidLobbyClient;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.stream.Collectors;

public class RaidLobbyScreen extends RaidCardScreen {
    private static final String LANG_PREFIX = "raid_den_plus.raid_lobby.";
    static final int BAND_TOP_X = 272;
    static final int RULE_RIGHT = 164;

    private static final int OPTION_RIGHT = 150;
    private static final int OPTION_HEIGHT = 14;
    private static final int OPTION_SPACING = 16;

    private static final int BOX_X = LEFT_MARGIN - BOX_PADDING;
    private static final int CLICK_X = BOX_X - ARROW_OFFSET_X;
    private static final int MEMBERS_Y = CONTENT_Y + 3 * OPTION_SPACING + GAP;
    private static final int ROWS_Y = MEMBERS_Y + LIST_OFFSET_Y;
    private static final int SLOT_SIZE = 16;
    private static final int SLOT_X = 138;

    private static final int NOTE_LINE_HEIGHT = 9;
    private static final int NOTE_MARGIN = 4;
    private static final int NOTE_BOTTOM = HINT_Y - 2;

    private static final SoundEvent OPEN_SOUND = getCobblemonSound("item.pokedex.open");

    private record Option(Component label, Runnable action, boolean quiet, boolean enabled) {}

    private final FloatingState[] seatStates = new FloatingState[SvRaidLobby.MAX_PLAYERS];
    private List<Option> options = List.of();
    private String shownLabels = "";
    private int pickedOption;
    // The lobby opens again after the invite list and the sound shouldn't play twice
    private static @Nullable UUID openedLobby;

    public RaidLobbyScreen() {
        super(Component.translatable(LANG_PREFIX + "title"));
        Arrays.setAll(seatStates, i -> new FloatingState());
    }

    static int countPlayers(SvRaidLobby.State state) {
        return (int) state.seats().stream().filter(SvRaidLobby.Seat::isHuman).count();
    }

    @Override
    protected void init() {
        super.init();
        SvRaidLobby.State state = SvRaidLobbyClient.getState();
        if (state == null || state.lobbyId().equals(openedLobby)) return;
        openedLobby = state.lobbyId();
        playSound(OPEN_SOUND);
    }

    @Override
    public void onClose() {
        playBackSound();
        SvRaidLobbyClient.cancelLobby();
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key == InputConstants.KEY_UP || key == InputConstants.KEY_DOWN) {
            pickNext(key == InputConstants.KEY_UP ? -1 : 1);
            return true;
        }
        boolean isPickKey = key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER || key == InputConstants.KEY_SPACE;
        if (isPickKey && pickedOption < options.size() && options.get(pickedOption).enabled) {
            if (!options.get(pickedOption).quiet) playClickSound();
            options.get(pickedOption).action.run();
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    private void pickNext(int step) {
        for (int distance = 1; distance <= options.size(); distance++) {
            int next = Math.floorMod(pickedOption + step * distance, options.size());
            if (!options.get(next).enabled) continue;
            if (next != pickedOption) playMoveSound();
            pickedOption = next;
            return;
        }
    }

    private static int getBandStart(int y) { return BAND_TOP_X - y; }

    @Override
    void drawCard(GuiGraphics graphics, int mouseX, int mouseY) {
        SvRaidLobby.State state = SvRaidLobbyClient.getState();
        if (state == null) return;
        drawLobbyCard(graphics, state, RaidLobbyScreen::getBandStart);
        String hoveredPart = drawOptions(graphics, state, mouseX, mouseY);
        drawMembers(graphics, state, SvRaidLobbyClient.getNote());
        drawLobbyBoss(graphics, state);
        if (state.phase() == SvRaidLobby.PHASE_CHOOSING) {
            if (drawBackHint(graphics, mouseX, mouseY)) hoveredPart += "back";
        } else if (state.phase() == SvRaidLobby.PHASE_OPEN && state.isGroup()
                && countPlayers(state) < SvRaidLobby.getMaxPlayers(state.raidType())) {
            if (drawKeyHint(graphics, mouseX, mouseY, LANG_PREFIX + "invite_others", null, this::openInviteScreen)) hoveredPart += "invite";
        }
        setHovered(hoveredPart);
    }

    private void openInviteScreen() { minecraft.setScreen(new RaidInviteScreen()); }
    private static Component getLabel(String name) { return Component.translatable(LANG_PREFIX + name); }

    private static Option createOption(String label, int action, boolean quiet) {
        return new Option(getLabel(label), () -> SvRaidLobbyClient.sendAction(action), quiet, true);
    }

    private List<Option> createOptions(SvRaidLobby.State state) {
        List<Option> newOptions = new ArrayList<>();
        if (state.phase() == SvRaidLobby.PHASE_CHOOSING) {
            newOptions.add(new Option(getLabel("group"), () -> {
                SvRaidLobbyClient.sendAction(SvRaidLobby.ACTION_GROUP);
                if (state.blockingCap() == 0) openInviteScreen();
            }, false, true));
            newOptions.add(createOption("alone", SvRaidLobby.ACTION_ALONE, look != CardLook.MEGA));
            if (state.canChangePokemon()) newOptions.add(createOption("change", SvRaidLobby.ACTION_CHANGE_POKEMON, false));
            return newOptions;
        }

        List<SvRaidLobby.Seat> players = state.seats().stream().filter(SvRaidLobby.Seat::isHuman).toList();
        UUID playerId = minecraft.player == null ? null : minecraft.player.getUUID();
        boolean isReady = players.stream().filter(seat -> seat.id().equals(playerId)).findFirst().map(SvRaidLobby.Seat::isReady)
                .orElse(false);
        if (state.isHost() && players.stream().allMatch(SvRaidLobby.Seat::isReady)) {
            newOptions.add(createOption("all_ready", SvRaidLobby.ACTION_START, look != CardLook.MEGA));
        } else if (!isReady) newOptions.add(createOption("ready", SvRaidLobby.ACTION_READY, false));
        else newOptions.add(new Option(getLabel(state.isHost() ? "waiting_others" : "waiting_host"), () -> {}, false, false));

        if (state.canChangePokemon()) newOptions.add(createOption("change_yours", SvRaidLobby.ACTION_CHANGE_POKEMON, false));
        newOptions.add(new Option(getLabel("cancel"), this::onClose, false, true));
        return newOptions;
    }

    private String drawOptions(GuiGraphics graphics, SvRaidLobby.State state, int mouseX, int mouseY) {
        options = createOptions(state);
        String newLabels = options.stream().map(option -> option.label.getString()).collect(Collectors.joining());
        if (!newLabels.equals(shownLabels) || pickedOption >= options.size() || !options.get(pickedOption).enabled) pickedOption = 0;
        shownLabels = newLabels;
        while (pickedOption < options.size() - 1 && !options.get(pickedOption).enabled) pickedOption++;
        int hoveredOption = Math.floorDiv(mouseY - CONTENT_Y, OPTION_SPACING);
        if (mouseX >= CLICK_X && mouseX < OPTION_RIGHT && hoveredOption >= 0 && hoveredOption < options.size()
                && options.get(hoveredOption).enabled) {
            pickedOption = hoveredOption;
        }

        for (int i = 0; i < options.size(); i++) {
            Option option = options.get(i);
            int y = CONTENT_Y + i * OPTION_SPACING;
            Component label = cutToFit(option.label, OPTION_RIGHT - BOX_PADDING - LEFT_MARGIN);
            if (option.enabled && i == pickedOption) {
                drawPickedBox(graphics, label, LEFT_MARGIN, BOX_X, OPTION_RIGHT, y, y + OPTION_HEIGHT, y + 3);
            } else {
                graphics.drawString(font, label, LEFT_MARGIN, y + 3, option.enabled ? look.textColour() : look.dimTextColour(), true);
            }
            if (option.enabled) addClickSpot(CLICK_X, y, OPTION_RIGHT - CLICK_X, OPTION_SPACING, option.quiet, option.action);
        }
        if (options.get(pickedOption).enabled) return "option" + pickedOption;
        return "";
    }

    private static int getNoteY(int rows, int line) {
        return ROWS_Y + rows * ROW_HEIGHT + 2 + line * NOTE_LINE_HEIGHT;
    }

    private void drawMembers(GuiGraphics graphics, SvRaidLobby.State state, @Nullable Component note) {
        int rows = Math.min(SvRaidLobby.getMaxPlayers(state.raidType()), state.seats().size());
        List<String> lines = wrapNote(note, rows);
        while (rows > 1 && getNoteY(rows, lines.size()) > NOTE_BOTTOM) lines = wrapNote(note, --rows);
        drawHeading(graphics, LANG_PREFIX + "members", MEMBERS_Y, RULE_RIGHT);
        for (int i = 0; i < rows; i++) drawMember(graphics, state.seats().get(i), seatStates[i], ROWS_Y + i * ROW_HEIGHT);
        for (int i = 0; i < lines.size() && getNoteY(rows, i + 1) <= NOTE_BOTTOM; i++) {
            graphics.drawString(font, lines.get(i), LEFT_MARGIN, getNoteY(rows, i), look.textColour(), true);
        }
    }

    // The band on the card is slanted so each line is a bit shorter than the last
    private List<String> wrapNote(@Nullable Component note, int rows) {
        List<String> lines = new ArrayList<>();
        String text = note == null ? "" : note.getString();
        while (!text.isEmpty()) {
            int lineWidth = Math.max(NOTE_LINE_HEIGHT, getBandStart(getNoteY(rows, lines.size() + 1)) - NOTE_MARGIN - LEFT_MARGIN);
            int end = Math.max(1, font.getSplitter().findLineBreak(text, lineWidth, Style.EMPTY));
            lines.add(text.substring(0, end).stripTrailing());
            text = text.substring(end).stripLeading();
        }
        return lines;
    }

    private void drawMember(GuiGraphics graphics, SvRaidLobby.Seat seat, FloatingState state, int y) {
        PlayerFaceRenderer.draw(graphics, getSkin(seat), LEFT_MARGIN, y + 1, 16);
        graphics.fill(SLOT_X, y + 1, SLOT_X + SLOT_SIZE, y + 1 + SLOT_SIZE, look.slotRimColour());
        graphics.fill(SLOT_X + 1, y + 2, SLOT_X + SLOT_SIZE - 1, y + SLOT_SIZE, look.slotColour());
        ResourceLocation species = null;
        if (!seat.species().isEmpty()) species = ResourceLocation.tryParse(seat.species());
        if (species != null) {
            PokemonIcons.drawPortrait(graphics, species, new HashSet<>(seat.aspects()), state, SLOT_X + 1, y + 2, SLOT_SIZE - 2,
                    SLOT_SIZE - 2);
        }
        if (seat.isReady()) drawTick(graphics, SLOT_X + SLOT_SIZE + 3, y + 6);
        graphics.drawString(font, cutToFit(Component.literal(seat.name()), SLOT_X - 4 - TEXT_X), TEXT_X, y + NAME_OFFSET_Y,
                look.textColour(), true);
    }

    private PlayerSkin getSkin(SvRaidLobby.Seat seat) {
        PlayerInfo info;
        if (!seat.isHuman() || minecraft.getConnection() == null) info = null;
        else info = minecraft.getConnection().getPlayerInfo(seat.id());
        if (info == null) return DefaultPlayerSkin.get(seat.id());
        return info.getSkin();
    }
}
