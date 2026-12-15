package dev.raiddenplus.screen;

import com.cobblemon.mod.common.client.render.models.blockbench.FloatingState;
import com.mojang.blaze3d.platform.InputConstants;
import dev.raiddenplus.compat.MaxRaids;
import dev.raiddenplus.compat.SvRaidIntroClient;
import dev.raiddenplus.compat.SvRaidLobby;
import dev.raiddenplus.compat.SvRaidLobbyClient;
import dev.raiddenplus.compat.SvRaidStars;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

/**
 * The raid lobby card, Scarlet/Violet's "Tera Raid Battle" screen in the style of the other menus, drawn on RaidCardScreen. The
 * lobby itself is compat.SvRaidLobby's (the client copy is in SvRaidLobbyClient).
 * <ul>
 * <li>Left: "Tera Raid Battle" at 2x; three full-width option rows (the picked one cream with the gold arrow in the margin, the
 *     others their label alone); "Battle Members" with its rule; four 18 px member rows with dotted separators: the face, the name,
 *     the Pokémon in its slot (Cobblemon's party portrait) and the green tick once ready. First screen (the host, before choosing):
 *     Challenge As A Group, Challenge Alone, Change Pokémon, and the Esc Back cap. Second screen (everyone in the lobby): Ready (the
 *     host's becomes All Ready To Go! once everyone is ready), Change Your Pokémon, Cancel (the host's closes the lobby for
 *     everyone). Raids have no time limit, so there is no timer. On a group lobby with room, every member's screen has an Invite
 *     Others cap where the first screen's Esc Back is; it opens the Invite screen (RaidInviteScreen), as Challenge As A Group does
 *     after opening the lobby to a group.</li>
 * <li>Right: the band (cream, or the galaxy for 6 and 7 stars), the Tera icon, and the boss as a flat navy silhouette (its live
 *     model, RaidModel) standing over its stars.</li>
 * </ul>
 * Mouse, or Up, Down and Enter (or Space); Escape is Back/Cancel.
 */
public class RaidLobbyScreen extends RaidCardScreen {
    private static final String KEY = "raid_den_plus.raid_lobby.";
    // ---- layout (card pixels)
    /** The slash: 45 degrees, x 272 on the top row. */
    static final int SLASH_TOP = 272;
    /** The option rows: labels on the heads' edge ML, OPTION_PAD down; the picked one's cream box from BOX_X (BOX_PAD round the
     *  text) to OPTION_R, OPTION_H tall every OPTION_STEP. */
    static final int OPTIONS = 3, OPTION_R = 150, OPTION_H = 14, OPTION_STEP = 16, OPTION_PAD = 3, BOX_PAD = 4, BOX_X = ML - BOX_PAD;
    /** The arrow in the margin, 6 left of the box. */
    public static final String[] ARROW = {"#...", "##..", "###.", "####", "###.", "##..", "#..."};
    public static final int ARROW_DX = 6;
    /** Battle Members: its top, its rule's and the separators' right end, the first row. */
    static final int MEMBERS_Y = CONTENT_Y + OPTIONS * OPTION_STEP + GAP, RULE_R = 164, ROWS_Y = MEMBERS_Y + LIST_DY;
    /** Every member row is the same width, ending at ROW_R (the header's rule): the Pokémon's slot (16, its 14 px inside) ends at
     *  SLOT_R and the tick is at TICK_X, on the cream band lower down; face 16 at ML, name at TEXT_X 5 down, its room stopping 4
     *  short of the slot. */
    static final int ROW_R = RULE_R, SLOT = 16, SLOT_R = 154, TICK_X = 157, FACE = 16, NAME_DY = 5, TICK_DY = 6,
            NAME_ROOM = SLOT_R - SLOT - 4 - TEXT_X;
    static final String[] TICK = {".....#", "....##", "#..##.", "####..", ".##..."};
    /** The Esc Back cap on the first screen. */
    static final int HINT_Y = CH - 15;
    /** The boss: its stars' top (6 above the card's bottom with their 16 px), its feet 5 above them, at most BOSS_H tall and BOSS_W wide. */
    static final int STAR_Y = CH - 6 - 16, BOSS_FEET = STAR_Y - 5, BOSS_H = 126, BOSS_W = 2 * (CW - 6 - BOSS_CX);
    // ---- colours
    static final int SLOT_RIM = 0xFF4C685F, SLOT_BG = 0xFF5F8477, TICK_GREEN = 0xFF56DC6E, TICK_SHADOW = 0xFF173D1E;
    /** The boss's silhouette: navy 0x182840 at 94% over the cream; plum for a Max den. */
    private static final int SILHOUETTE = 0xFF263448, MAX_SILHOUETTE = 0xFF180820;

    /** Whether this is a Max den's lobby (compat.MaxRaids): Sword's words on the same card. */
    static boolean max(SvRaidLobby.State s) {
        return MaxRaids.STELLAR.equals(s.tera());
    }

    static Component label(SvRaidLobby.State s, String name) {
        // a Max den's lobby has the Tera raid's options, with only its own title
        return Component.translatable((max(s) && name.equals("title") ? "raid_den_plus.max_raid.lobby." : KEY) + name);
    }

    /** The start button's sound: each game's own. */
    private static void startSound(SvRaidLobby.State s) {
        if (max(s)) SvRaidIntroClient.maxSfx("start");
        else SvRaidIntroClient.sfx("lobby_all_ready_start");
    }

    /** An option; a quiet one plays its own sound instead of the menus' pick (All Ready To Go! plays the start sound). */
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
        for (int i = 0; i < seatStates.length; i++) seatStates[i] = new FloatingState();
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

    // ------------------------------------------------------------------------------------------------ drawing

    static int slash(int y) {
        return SLASH_TOP - y;
    }

    @Override
    void drawCard(GuiGraphics graphics, int mx, int my, float partialTick) {
        SvRaidLobby.State s = SvRaidLobbyClient.state();
        if (s == null) return;
        if (max(s)) maxBackground(graphics, RaidLobbyScreen::slash);
        else background(graphics, s.stars(), RaidLobbyScreen::slash);
        heading(graphics, label(s, "title").getString(), ML, TITLE_Y, CREAM, 2f);
        String hover = options(graphics, s, mx, my);
        members(graphics, s);
        boss = band(this, graphics, s, boss, partialTick);
        if (s.phase() == SvRaidLobby.CHOOSE) {
            int w = keyCap(graphics, Component.translatable("raid_den_plus.screen.key.back"), Component.translatable("raid_den_plus.screen.back"), ML, HINT_Y);
            spot(ML, HINT_Y, w, 10, this::onClose);
            if (over(mx, my, ML, HINT_Y, w, 10)) hover += "back";
        } else if (inviting(s)) {
            // the members screen's way back to the Invite screen: a cap of the Esc Back's look in its place, the label on the cap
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
            // opens the lobby to a group, then the Invite screen
            out.add(new Option(label(s, "group"), true, () -> {
                SvRaidLobbyClient.act(SvRaidLobby.GROUP);
                invite();
            }));
            // starts the raid, so it plays the start button's sound
            out.add(new Option(label(s, "alone"), true, () -> {
                startSound(s);
                SvRaidLobbyClient.act(SvRaidLobby.ALONE);
            }, true));
            out.add(new Option(label(s, "change"), true, () -> SvRaidLobbyClient.act(SvRaidLobby.CHANGE)));
            return out;
        }
        SvRaidLobby.Seat me = mine(s);
        boolean ready = me != null && me.ready();
        if (s.host() && everyoneReady(s)) {
            out.add(new Option(label(s, "all_ready"), true, () -> {
                startSound(s);
                SvRaidLobbyClient.act(SvRaidLobby.START);
            }, true));
        } else if (!ready) {
            out.add(new Option(label(s, "ready"), true, () -> SvRaidLobbyClient.act(SvRaidLobby.READY)));
        } else {
            out.add(new Option(Component.translatable(KEY + (s.host() ? "waiting_others" : "waiting_host")), false, () -> {
            }));
        }
        out.add(new Option(label(s, "change_yours"), true, () -> SvRaidLobbyClient.act(SvRaidLobby.CHANGE)));
        out.add(new Option(label(s, "cancel"), true, () -> {
            back();
            SvRaidLobbyClient.cancel();
        }));
        return out;
    }

    /** Whether the members screen offers Invite Others: a group lobby open for joining with room for another person. */
    static boolean inviting(SvRaidLobby.State s) {
        return s.phase() == SvRaidLobby.OPEN && s.group() && humans(s) < SvRaidLobby.MAX;
    }

    static int humans(SvRaidLobby.State s) {
        int n = 0;
        for (SvRaidLobby.Seat seat : s.seats()) if (seat.human()) n++;
        return n;
    }

    /** The Invite screen over this lobby (back from it comes here again). */
    private void invite() {
        minecraft.setScreen(new RaidInviteScreen());
    }

    private static @Nullable SvRaidLobby.Seat mine(SvRaidLobby.State s) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return null;
        for (SvRaidLobby.Seat seat : s.seats()) if (seat.human() && seat.id().equals(player.getUUID())) return seat;
        return null;
    }

    private static boolean everyoneReady(SvRaidLobby.State s) {
        for (SvRaidLobby.Seat seat : s.seats()) if (seat.human() && !seat.ready()) return false;
        return true;
    }

    /** The option rows: the one under the mouse (or picked with the keys) cream with the gold arrow and bar, the rest their label. */
    private String options(GuiGraphics graphics, SvRaidLobby.State s, int mx, int my) {
        // a new set of options (the first card to the members card, Ready to All Ready To Go!): the cursor back on the top one, as
        // in Scarlet and Violet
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
            while (picked < options.size() - 1 && !options.get(picked).on()) picked++;
        }
        int clickX = BOX_X - ARROW_DX;
        for (int i = 0; i < options.size(); i++) {
            int y = CONTENT_Y + i * OPTION_STEP;
            if (options.get(i).on() && over(mx, my, clickX, y, OPTION_R - clickX, OPTION_STEP)) picked = i;
        }
        String hover = "";
        for (int i = 0; i < options.size(); i++) {
            Option option = options.get(i);
            int y0 = CONTENT_Y + i * OPTION_STEP, y1 = y0 + OPTION_H;
            boolean on = option.on() && i == picked;
            Component label = cut(option.label(), OPTION_R - BOX_PAD - ML);
            if (on) {
                box(graphics, BOX_X, y0, OPTION_R, y1, CREAM, 1);
                graphics.fill(BOX_X + 1, y1 - 1, OPTION_R - 1, y1, CREAM_DARK);
                sprite(graphics, ARROW, BOX_X - ARROW_DX, y0 + OPTION_PAD, 1, GOLD);
                graphics.drawString(font, label, ML, y0 + OPTION_PAD, INK_DARK, false);
                hover = "option" + i;
            } else {
                graphics.drawString(font, label, ML, y0 + OPTION_PAD, option.on() ? CREAM : DIM, true);
            }
            if (option.on()) spots.add(new Spot(ox + clickX, oy + y0, OPTION_R - clickX, OPTION_STEP, option.action(), option.quiet()));
        }
        return hover;
    }

    /** Battle Members: four rows, the people first, then the helpers; an empty place draws nothing. */
    private void members(GuiGraphics graphics, SvRaidLobby.State s) {
        heading(graphics, Component.translatable(KEY + "members").getString(), ML, MEMBERS_Y, CREAM, 1f);
        graphics.fill(ML, MEMBERS_Y + RULE_DY, RULE_R, MEMBERS_Y + RULE_DY + 1, CREAM_DARK);
        for (int i = 0; i < SvRaidLobby.MAX; i++) {
            int y = ROWS_Y + i * ROW_H;
            SvRaidLobby.Seat seat = i < s.seats().size() ? s.seats().get(i) : null;
            if (seat == null) continue;
            PlayerFaceRenderer.draw(graphics, skin(seat), ML, y + 1, FACE);
            graphics.fill(SLOT_R - SLOT, y + 1, SLOT_R, y + 1 + SLOT, plum ? 0xFF55265F : SLOT_RIM);
            graphics.fill(SLOT_R - SLOT + 1, y + 2, SLOT_R - 1, y + SLOT, plum ? 0xFF7C4484 : SLOT_BG);
            ResourceLocation species = seat.species().isEmpty() ? null : ResourceLocation.tryParse(seat.species());
            // a species this client doesn't have leaves the slot empty
            if (species != null) PokemonDrawing.portrait(graphics, species, new HashSet<>(seat.aspects()), seatStates[i], SLOT_R - SLOT + 1, y + 2, SLOT - 2, SLOT - 2);
            if (seat.ready()) {
                sprite(graphics, TICK, TICK_X + 1, y + TICK_DY + 1, 1, TICK_SHADOW);
                sprite(graphics, TICK, TICK_X, y + TICK_DY, 1, TICK_GREEN);
            }
            graphics.drawString(font, cut(Component.literal(seat.name()), NAME_ROOM), TEXT_X, y + NAME_DY, CREAM, true);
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

    /** The boss as a flat navy silhouette on its feet over the stars, kept to the card (the Invite screen draws the lobby's right side
     *  too); returns the model to keep. */
    static @Nullable RaidModel bossSilhouette(RaidCardScreen screen, GuiGraphics graphics, SvRaidLobby.State s, @Nullable RaidModel boss, float partialTick) {
        if (boss == null || !boss.is(s.boss(), s.bossAspects())) boss = RaidModel.of(s.boss(), s.bossAspects(), RaidModel.YAW_LEFT);   // looking in, towards the middle of the screen
        if (boss == null) return null;
        screen.scissor(graphics, 0, 0, CW, CH);
        boss.draw(graphics, BOSS_CX, BOSS_FEET, BOSS_W, BOSS_H, max(s) ? MAX_SILHOUETTE : SILHOUETTE, partialTick);
        screen.endScissor(graphics);
        return boss;
    }

    /** The lobby card's right side: the Tera icon (a Max den's: the boss's types), the boss's silhouette and its stars. */
    static @Nullable RaidModel band(RaidCardScreen screen, GuiGraphics graphics, SvRaidLobby.State s, @Nullable RaidModel boss, float partialTick) {
        if (max(s)) typeIcons(graphics, s.boss(), s.bossAspects());
        else teraIcon(graphics, SvRaidStars.shownTera(s.tera(), s.stars(), false));
        boss = bossSilhouette(screen, graphics, s, boss, partialTick);
        screen.stars(graphics, s.stars(), BOSS_CX, STAR_Y, max(s));
        return boss;
    }
}
