package dev.raiddenplus.screen;

import com.cobblemon.mod.common.client.render.models.blockbench.FloatingState;
import com.mojang.blaze3d.platform.InputConstants;
import dev.raiddenplus.compat.MaxRaids;
import dev.raiddenplus.compat.SvRaidLobby;
import dev.raiddenplus.compat.SvRaidLobbyClient;
import dev.raiddenplus.compat.SvRaidStars;
import dev.raiddenplus.megaden.MegaDens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.function.IntUnaryOperator;

/** The raid lobby card, Scarlet/Violet's "Tera Raid Battle" screen in the style of the other menus, drawn on RaidCardScreen. */
public class RaidLobbyScreen extends RaidCardScreen {
    private static final String KEY = "raid_den_plus.raid_lobby.";
    static final int SLASH_TOP = 272;
    static final int OPTIONS = 3;
    static final int OPTION_R = 150;
    static final int OPTION_H = 14;
    static final int OPTION_STEP = 16;
    static final int OPTION_PAD = 3;
    static final int BOX_PAD = 4;
    static final int BOX_X = ML - BOX_PAD;
    public static final String[] ARROW = {"#...", "##..", "###.", "####", "###.", "##..", "#..."};
    public static final int ARROW_DX = 6;
    static final int MEMBERS_Y = CONTENT_Y + OPTIONS * OPTION_STEP + GAP;
    static final int RULE_R = 164;
    static final int ROWS_Y = MEMBERS_Y + LIST_DY;
    static final int ROW_R = RULE_R;
    static final int SLOT = 16;
    static final int SLOT_R = 154;
    static final int TICK_X = 157;
    static final int FACE = 16;
    static final int NAME_DY = 5;
    static final int TICK_DY = 6;
    static final int NAME_ROOM = SLOT_R - SLOT - 4 - TEXT_X;
    static final String[] TICK = {".....#", "....##", "#..##.", "####..", ".##..."};
    static final int HINT_Y = CH - 15;
    private static final int NOTE_DY = 2;
    private static final int NOTE_STEP = 9;
    private static final int NOTE_CLEAR = 4;
    private static final int NOTE_B = HINT_Y - 2;
    static final int STAR_Y = CH - 6 - 16;
    static final int LEVEL_Y = STAR_Y - 10;
    static final int BOSS_FEET = LEVEL_Y - 3;
    static final int BOSS_H = 118;
    static final int BOSS_W = 2 * (CW - 6 - BOSS_CX);
    static final int SLOT_RIM = 0xFF4C685F;
    static final int SLOT_BG = 0xFF5F8477;
    static final int TICK_GREEN = 0xFF56DC6E;
    static final int TICK_SHADOW = 0xFF173D1E;
    private static final int SILHOUETTE = 0xFF263448;
    private static final int MAX_SILHOUETTE = 0xFF180820;

    static boolean max(SvRaidLobby.State s) {
        return MaxRaids.STELLAR.equals(s.tera());
    }

    static boolean mega(SvRaidLobby.State s) {
        return MegaDens.CARD.equals(s.tera());
    }

    static Component label(SvRaidLobby.State s, String name) {
        if (name.equals("title") && mega(s)) return Component.translatable("raid_den_plus.mega_raid.lobby.title");
        return Component.translatable((max(s) && name.equals("title") ? "raid_den_plus.max_raid.lobby." : KEY) + name);
    }

    static void card(RaidCardScreen screen, GuiGraphics graphics, SvRaidLobby.State s, IntUnaryOperator slash, IntUnaryOperator teraSlash) {
        if (max(s)) {
            screen.maxBackground(graphics, slash);
        } else if (mega(s)) {
            screen.megaBackground(graphics, teraSlash);
        } else {
            screen.background(graphics, s.stars(), teraSlash);
        }
    }

    private record Option(Component label, boolean on, Runnable action, boolean quiet) {
        Option(Component label, boolean on, Runnable action) {
            this(label, on, action, false);
        }
    }

    private final FloatingState[] seatStates = new FloatingState[SvRaidLobby.MAX];
    private @Nullable RaidModel boss;
    private final List<Option> options = new ArrayList<>();
    private int picked;
    private String lastLabels = "";
    private String hovered = "";
    private boolean drawn;
    private static @Nullable UUID sounded;

    public RaidLobbyScreen() {
        super(Component.translatable(KEY + "title"));
        for (int i = 0; i < seatStates.length; i++) {
            seatStates[i] = new FloatingState();
        }
    }

    @Override
    protected void init() {
        super.init();
        SvRaidLobby.State s = SvRaidLobbyClient.state();
        if (s != null && !s.lobby().equals(sounded)) {
            sounded = s.lobby();
            sound(OPEN);
        }
    }

    @Override
    public void onClose() {
        back();
        SvRaidLobbyClient.cancel();
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key == InputConstants.KEY_UP || key == InputConstants.KEY_DOWN) {
            int step = key == InputConstants.KEY_UP ? -1 : 1;
            for (int i = 1; i <= options.size(); i++) {
                int next = Math.floorMod(picked + step * i, Math.max(1, options.size()));
                if (next < options.size() && options.get(next).on()) {
                    if (next != picked) move();
                    picked = next;
                    break;
                }
            }
            return true;
        }
        if ((key == InputConstants.KEY_RETURN || key == InputConstants.KEY_SPACE) && picked < options.size() && options.get(picked).on()) {
            if (!options.get(picked).quiet()) click();
            options.get(picked).action().run();
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    static int slash(int y) {
        return SLASH_TOP - y;
    }

    @Override
    void drawCard(GuiGraphics graphics, int mx, int my, float partialTick) {
        SvRaidLobby.State s = SvRaidLobbyClient.state();
        if (s == null) return;
        card(this, graphics, s, RaidLobbyScreen::slash, RaidLobbyScreen::slash);
        cardTitle(graphics, label(s, "title").getString());
        String hover = options(graphics, s, mx, my);
        note(graphics, s, SvRaidLobbyClient.noteLine());
        boss = band(this, graphics, s, boss, partialTick);
        if (s.phase() == SvRaidLobby.CHOOSE) {
            int w = keyCap(graphics, Component.translatable("raid_den_plus.screen.key.back"),
                    Component.translatable("raid_den_plus.screen.back"), ML, HINT_Y);
            spot(ML, HINT_Y, w, 10, this::onClose);
            if (over(mx, my, ML, HINT_Y, w, 10)) hover += "back";
        } else if (inviting(s)) {
            int w = keyCap(graphics, Component.translatable(KEY + "invite_others"), Component.empty(), ML, HINT_Y) - 3;
            spot(ML, HINT_Y, w, 10, this::invite);
            if (over(mx, my, ML, HINT_Y, w, 10)) hover += "invite";
        }
        if (!hover.equals(hovered)) {
            if (drawn && !hover.isEmpty()) move();
            hovered = hover;
        }
        drawn = true;
    }

    private List<Option> optionsFor(SvRaidLobby.State s) {
        List<Option> out = new ArrayList<>();
        if (s.phase() == SvRaidLobby.CHOOSE) {
            out.add(new Option(label(s, "group"), true, () -> {
                SvRaidLobbyClient.act(SvRaidLobby.GROUP);
                if (s.blockingCap() == 0) invite();
            }));
            out.add(new Option(label(s, "alone"), true, () -> SvRaidLobbyClient.act(SvRaidLobby.ALONE), !mega(s)));
            if (s.change()) {
                out.add(new Option(label(s, "change"), true, () -> SvRaidLobbyClient.act(SvRaidLobby.CHANGE)));
            }
            return out;
        }
        SvRaidLobby.Seat me = mine(s);
        boolean ready = me != null && me.ready();
        if (s.host() && everyoneReady(s)) {
            out.add(new Option(label(s, "all_ready"), true, () -> SvRaidLobbyClient.act(SvRaidLobby.START), !mega(s)));
        } else if (!ready) {
            out.add(new Option(label(s, "ready"), true, () -> SvRaidLobbyClient.act(SvRaidLobby.READY)));
        } else {
            out.add(new Option(Component.translatable(KEY + (s.host() ? "waiting_others" : "waiting_host")), false, () -> {
            }));
        }
        if (s.change()) {
            out.add(new Option(label(s, "change_yours"), true, () -> SvRaidLobbyClient.act(SvRaidLobby.CHANGE)));
        }
        out.add(new Option(label(s, "cancel"), true, () -> {
            back();
            SvRaidLobbyClient.cancel();
        }));
        return out;
    }

    static boolean inviting(SvRaidLobby.State s) {
        return s.phase() == SvRaidLobby.OPEN && s.group() && humans(s) < SvRaidLobby.most(s.tera());
    }

    static int humans(SvRaidLobby.State s) {
        int n = 0;
        for (SvRaidLobby.Seat seat : s.seats()) {
            if (seat.human()) n++;
        }
        return n;
    }

    private void invite() {
        minecraft.setScreen(new RaidInviteScreen());
    }

    private static @Nullable SvRaidLobby.Seat mine(SvRaidLobby.State s) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return null;
        for (SvRaidLobby.Seat seat : s.seats()) {
            if (seat.human() && seat.id().equals(player.getUUID())) return seat;
        }
        return null;
    }

    private static boolean everyoneReady(SvRaidLobby.State s) {
        for (SvRaidLobby.Seat seat : s.seats()) {
            if (seat.human() && !seat.ready()) return false;
        }
        return true;
    }

    private String options(GuiGraphics graphics, SvRaidLobby.State s, int mx, int my) {
        List<Option> fresh = optionsFor(s);
        String labels = fresh.stream().map(o -> o.label().getString()).reduce("", String::concat);
        if (!labels.equals(lastLabels)) {
            lastLabels = labels;
            picked = 0;
        }
        options.clear();
        options.addAll(fresh);
        if (picked >= options.size() || !options.get(picked).on()) {
            picked = 0;
            while (picked < options.size() - 1 && !options.get(picked).on()) {
                picked++;
            }
        }
        int clickX = BOX_X - ARROW_DX;
        for (int i = 0; i < options.size(); i++) {
            int y = CONTENT_Y + i * OPTION_STEP;
            if (options.get(i).on() && over(mx, my, clickX, y, OPTION_R - clickX, OPTION_STEP)) picked = i;
        }
        String hover = "";
        for (int i = 0; i < options.size(); i++) {
            Option option = options.get(i);
            int y0 = CONTENT_Y + i * OPTION_STEP;
            int y1 = y0 + OPTION_H;
            boolean on = option.on() && i == picked;
            Component label = cut(option.label(), OPTION_R - BOX_PAD - ML);
            if (on) {
                box(graphics, BOX_X, y0, OPTION_R, y1, boxColour(), 1);
                graphics.fill(BOX_X + 1, y1 - 1, OPTION_R - 1, y1, boxDark());
                marker(graphics, BOX_X - ARROW_DX, y0 + OPTION_PAD, ARROW);
                graphics.drawString(font, label, ML, y0 + OPTION_PAD, ink(), false);
                hover = "option" + i;
            } else {
                graphics.drawString(font, label, ML, y0 + OPTION_PAD, option.on() ? cream() : dim(), true);
            }
            if (option.on()) {
                spots.add(new Spot(ox + clickX, oy + y0, OPTION_R - clickX, OPTION_STEP, option.action(), option.quiet()));
            }
        }
        return hover;
    }

    private void note(GuiGraphics graphics, SvRaidLobby.State s, @Nullable Component line) {
        int rows = Math.min(SvRaidLobby.most(s.tera()), s.seats().size());
        if (line == null) {
            members(graphics, s, rows);
            return;
        }
        List<String> lines = wrap(line.getString(), rows);
        while (rows > 1 && noteY(rows, lines.size()) > NOTE_B) {
            lines = wrap(line.getString(), --rows);
        }
        members(graphics, s, rows);
        for (int i = 0; i < lines.size() && noteY(rows, i + 1) <= NOTE_B; i++) {
            graphics.drawString(font, lines.get(i), ML, noteY(rows, i), cream(), true);
        }
    }

    private static int noteY(int rows, int line) {
        return ROWS_Y + rows * ROW_H + NOTE_DY + line * NOTE_STEP;
    }

    private List<String> wrap(String text, int rows) {
        List<String> out = new ArrayList<>();
        while (!text.isEmpty()) {
            int room = Math.max(NOTE_STEP, slash(noteY(rows, out.size() + 1)) - NOTE_CLEAR - ML);
            int end = Math.max(1, font.getSplitter().findLineBreak(text, room, Style.EMPTY));
            out.add(text.substring(0, end).stripTrailing());
            text = text.substring(end).stripLeading();
        }
        return out;
    }

    private void members(GuiGraphics graphics, SvRaidLobby.State s, int rows) {
        heading(graphics, Component.translatable(KEY + "members").getString(), ML, MEMBERS_Y, cream(), 1f);
        graphics.fill(ML, MEMBERS_Y + RULE_DY, RULE_R, MEMBERS_Y + RULE_DY + 1, creamDark());
        for (int i = 0; i < rows; i++) {
            int y = ROWS_Y + i * ROW_H;
            SvRaidLobby.Seat seat = s.seats().get(i);
            PlayerFaceRenderer.draw(graphics, skin(seat), ML, y + 1, FACE);
            graphics.fill(SLOT_R - SLOT, y + 1, SLOT_R, y + 1 + SLOT, mega ? MEGA_SLOT_RIM : plum ? 0xFF55265F : SLOT_RIM);
            graphics.fill(SLOT_R - SLOT + 1, y + 2, SLOT_R - 1, y + SLOT, mega ? MEGA_SLOT_BG : plum ? 0xFF7C4484 : SLOT_BG);
            ResourceLocation species = seat.species().isEmpty() ? null : ResourceLocation.tryParse(seat.species());
            if (species != null) {
                PokemonDrawing.portrait(graphics, species, new HashSet<>(seat.aspects()), seatStates[i], SLOT_R - SLOT + 1, y + 2, SLOT - 2,
                        SLOT - 2);
            }
            if (seat.ready()) {
                sprite(graphics, TICK, TICK_X + 1, y + TICK_DY + 1, 1, TICK_SHADOW);
                sprite(graphics, TICK, TICK_X, y + TICK_DY, 1, TICK_GREEN);
            }
            graphics.drawString(font, cut(Component.literal(seat.name()), NAME_ROOM), TEXT_X, y + NAME_DY, cream(), true);
        }
    }

    static PlayerSkin skin(SvRaidLobby.Seat seat) {
        if (seat.human()) {
            ClientPacketListener connection = Minecraft.getInstance().getConnection();
            PlayerInfo info = connection == null ? null : connection.getPlayerInfo(seat.id());
            if (info != null) return info.getSkin();
        }
        return DefaultPlayerSkin.get(seat.id());
    }

    static @Nullable RaidModel bossSilhouette(RaidCardScreen screen, GuiGraphics graphics, SvRaidLobby.State s, @Nullable RaidModel boss,
            float partialTick) {
        if (boss == null || !boss.is(s.boss(), s.bossAspects())) boss = RaidModel.of(s.boss(), s.bossAspects(), RaidModel.YAW_LEFT);
        if (boss == null) return null;
        screen.scissor(graphics, 0, 0, CW, CH);
        boss.draw(graphics, BOSS_CX, BOSS_FEET, BOSS_W, BOSS_H, max(s) ? MAX_SILHOUETTE : mega(s) ? MEGA_SILHOUETTE : SILHOUETTE,
                partialTick);
        screen.endScissor(graphics);
        return boss;
    }

    static @Nullable RaidModel band(RaidCardScreen screen, GuiGraphics graphics, SvRaidLobby.State s, @Nullable RaidModel boss,
            float partialTick) {
        if (max(s)) {
            typeIcons(graphics, s.boss(), s.bossAspects());
        } else if (mega(s)) {
            megaSymbol(graphics);
        } else {
            teraIcon(graphics, SvRaidStars.shownTera(s.tera(), s.stars(), false));
        }
        boss = bossSilhouette(screen, graphics, s, boss, partialTick);
        if (s.bossLevel() > 0) {
            screen.level(graphics, s.bossLevel(), BOSS_CX, LEVEL_Y, max(s) || mega(s) || s.stars() == 6);
        }
        screen.stars(graphics, s.stars(), BOSS_CX, STAR_Y, max(s) || mega(s));
        return boss;
    }
}
