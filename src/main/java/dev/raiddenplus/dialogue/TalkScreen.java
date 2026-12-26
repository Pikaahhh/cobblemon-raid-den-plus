package dev.raiddenplus.dialogue;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.battle.ClientBattle;
import com.cobblemon.mod.common.client.gui.battle.BattleGUI;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.raiddenplus.Packets;
import dev.raiddenplus.PacketsClient;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.helper.HelperNpc;
import dev.raiddenplus.look.CutsceneHud;
import dev.raiddenplus.screen.DesignScreen;
import dev.raiddenplus.screen.RaidLobbyScreen;
import dev.raiddenplus.ui.CardShape;
import dev.raiddenplus.ui.ScrollDrag;
import dev.raiddenplus.ui.UiColours;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.apache.commons.lang3.mutable.MutableInt;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.IntConsumer;

/** The talk box, a small raid card in whole GUI pixels with the vanilla font. */
public class TalkScreen extends Screen {
    private static final int CREAM = 0xFF000000 | UiColours.CREAM_LIGHT;
    private static final int CREAM_DARK = 0xFF000000 | UiColours.CREAM_DARK;
    private static final int TAN = 0xFF000000 | UiColours.CARD_RIM;
    private static final int GOLD = 0xFF000000 | UiColours.GOLD;
    private static final int GOLD_DARK = 0xFF000000 | UiColours.GOLD_DARK;
    private static final int PARCH = 0xFF000000 | UiColours.PARCH_LIGHT;
    private static final int INK = 0xFF000000 | UiColours.OUTLINE_DARK;
    private static final int LEAST_W = 240;
    private static final int MOST_W = 340;
    private static final int GUTTER = 8;
    private static final int FLOOR = 10;
    private static final int PAD_LEFT = 18;
    private static final int PAD_RIGHT = 70;
    private static final int PAD_Y = 10;
    private static final int LINE_H = 12;
    private static final int MOST_LINES = 2;
    private static final int TAB_H = 13;
    private static final int TAB_PAD = 8;
    private static final int TAB_SHARE = 30;
    private static final int ROW_H = 15;
    private static final int ROW_PAD = 3;
    private static final int ROW_LEAST = 76;
    private static final int ROW_TEXT = 7;
    private static final int CHOICE_OUT = 28;
    private static final int CHOICE_GAP = 5;
    private static final int MOST_ROWS = 4;
    private static final int BAR_W = 2;
    private static final int BAR_LEAST = 8;
    private static final int RADIUS = 6;
    private static final int SLASH_IN = 69;
    private static final int STRIPE_IN = 13;
    private static final int RIM_W = 2;
    private static final int STRIPE_W = 3;
    private static final int ACCENT_X = 8;
    private static final int ACCENT_W = 2;
    private static final int ACCENT_MARGIN = 12;
    private static final int WASH_TOP = 34;
    private static final int WASH_BOTTOM = 143;
    private static final float WASH_ALPHA = 0.94f;
    private static final int[] ARROW_ROWS = {9, 7, 5, 3, 1};
    private static final int ARROW_IN = 22;
    private static final int ARROW_UP = 15;
    private static final SoundEvent BLIP = sound("entity.npc.gibber.generic");
    private static final SoundEvent OPEN = sound("item.pokedex.open");
    private static final SoundEvent NEXT = sound("gui.click");
    private static final SoundEvent MOVE = sound("item.pokedex.click_short");
    private static final SoundEvent PICK = sound("gui.click");
    private static final int BLIP_EVERY = 2;
    private static final float GIRL_BLIP = 1.15f;
    private static final float BOY_BLIP = 0.82f;
    private static final float BLIP_SPREAD = 0.04f;
    private static final int PAUSE_TICKS = 20;
    private static final int REPLY_WAIT = 10;
    private static final float FACE_RATE = 6f;

    private Talks.Talk talk;
    private String[] pages;
    private List<Talks.Option> options;
    private final float blip;
    private int page;
    private List<FormattedCharSequence> lines = List.of();
    private int[] lengths = {};
    private int letters, shown, ticks, picked, firstRow, rows;
    private int[] pauses = {};
    private int paused;
    private final ScrollDrag answersBar = new ScrollDrag(() -> firstRow, value -> {
        firstRow = value;
        picked = Math.clamp(picked, firstRow, firstRow + rows - 1);
    }, 0, 1);
    private long lastFace;
    private int boxX, boxY, boxW, boxH, tabW, choiceX, choiceY, choiceW;
    private int[] corners = {};
    private int[] tabCorners = {};
    private int[] choiceCorners = {};
    private boolean hudHidden;
    private int waiting;
    private final @Nullable IntConsumer local;
    private @Nullable ClientLevel openLevel;
    private String closeAs = Talks.LEFT;

    TalkScreen(Talks.Talk talk) {
        this(talk, null);
    }

    private TalkScreen(Talks.Talk talk, @Nullable IntConsumer local) {
        super(talk.name());
        this.local = local;
        boolean girl = Minecraft.getInstance().level != null
                && Minecraft.getInstance().level.getEntity(talk.entity()) instanceof HelperNpc speaker && speaker.look().slim();
        blip = (girl ? GIRL_BLIP : BOY_BLIP) + Math.floorMod(talk.name().getString().hashCode(), 3) * BLIP_SPREAD;
        show(talk);
    }

    public static TalkScreen local(int entity, Component name, Component line, List<Component> answers, IntConsumer answered) {
        List<Talks.Option> options = new ArrayList<>();
        for (int i = 0; i < answers.size(); i++) {
            options.add(new Talks.Option(String.valueOf(i), answers.get(i)));
        }
        return new TalkScreen(new Talks.Talk(entity, name, line, options), answered);
    }

    public static Talks.@Nullable Talk open() {
        return Minecraft.getInstance().screen instanceof TalkScreen screen ? screen.talk : null;
    }

    public static void register() {
        Packets.onClient(Talks.Talk.TYPE, payload -> {
            if (reply(payload)) return;
            Minecraft.getInstance().setScreen(new TalkScreen(payload));
        });
    }

    static boolean reply(Talks.Talk talk) {
        if (!(Minecraft.getInstance().screen instanceof TalkScreen screen) || screen.local != null) return false;
        if (screen.talk.entity() != talk.entity() && !screen.passing()) return false;
        screen.show(talk);
        screen.tabW = screen.tabWidth();
        screen.waiting = 0;
        screen.page = screen.firstRow = screen.shown = screen.paused = 0;
        screen.picked = 0;
        if (talk.style().sounds()) play(NEXT, 1f, 0.45f);
        screen.choiceWidth();
        screen.lay();
        return true;
    }

    private void show(Talks.Talk talk) {
        this.talk = talk;
        pages = talk.line().getString().split("\\|");
        options = talk.options();
    }

    private static SoundEvent sound(String name) {
        return SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath("cobblemon", name));
    }

    private static void play(SoundEvent sound, float pitch, float volume) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume));
    }

    private void choiceWidth() {
        int right = Math.min(width - GUTTER, boxX + boxW + CHOICE_OUT);
        choiceW = ROW_LEAST;
        for (Talks.Option option : options) {
            choiceW = Math.max(choiceW, font.width(option.label()) + (ROW_PAD + ROW_TEXT) * 2);
        }
        choiceX = right - choiceW;
    }

    @Override
    public void added() {
        if (talk.style().sounds()) play(OPEN, 1f, 0.5f);
        if (local != null) return;
        Minecraft minecraft = Minecraft.getInstance();
        hudHidden = CutsceneHud.rawHidden();
        CutsceneHud.rawHidden(true);
        openLevel = minecraft.level;
    }

    @Override
    public void onClose() {
        if (local != null) {
            local.accept(-1);
            return;
        }
        if (PacketsClient.canSend(Talks.Answer.TYPE)) PacketDistributor.sendToServer(new Talks.Answer(talk.entity(), closeAs));
        super.onClose();
        ClientBattle fight = CobblemonClient.INSTANCE.getBattle();
        if (fight != null && !fight.getSpectating() && minecraft != null && minecraft.screen == null) {
            fight.setMinimised(false);
            minecraft.setScreen(new BattleGUI());
        }
    }

    @Override
    public void removed() {
        if (local != null) return;
        CutsceneHud.rawHidden(hudHidden);
    }

    @Override
    protected void init() {
        boxW = plainWidth(width);
        boxX = (width - boxW) / 2;
        tabW = tabWidth();
        choiceWidth();
        lay();
    }

    private int tabWidth() {
        return Math.max(boxW * TAB_SHARE / 100, CardShape.headingWidth(font, talk.name().getString()) + TAB_PAD + 6);
    }

    private boolean named() {
        return !talk.name().getString().isEmpty() && talk.style().tab();
    }

    private void lay() {
        lines = font.split(styled(pages[page]), boxW - PAD_LEFT - PAD_RIGHT);
        lengths = lines.stream().mapToInt(TalkScreen::length).toArray();
        letters = 0;
        for (int length : lengths) {
            letters += length;
        }
        pauses = pauses(lines, letters);
        boxH = Math.max(lines.size(), MOST_LINES) * LINE_H + PAD_Y * 2;
        boxY = height - boxH - FLOOR;
        int room = Math.max(1, (boxY - CHOICE_GAP - ROW_PAD * 2 - GUTTER) / ROW_H);
        rows = Math.min(options.size(), Math.min(MOST_ROWS, room));
        choiceY = boxY - CHOICE_GAP - rows * ROW_H - ROW_PAD * 2;
        corners = CardShape.insets(boxH, RADIUS);
        tabCorners = CardShape.insets(TAB_H + boxH, RADIUS);
        choiceCorners = CardShape.insets(rows * ROW_H + ROW_PAD * 2, RADIUS);
        follow();
    }

    private boolean scrolls() {
        return rows < options.size();
    }

    private void follow() {
        if (picked < firstRow) firstRow = picked;
        if (picked >= firstRow + rows) firstRow = picked - rows + 1;
    }

    private boolean lastPage() {
        return page == pages.length - 1;
    }

    private void nextPage() {
        page++;
        shown = paused = 0;
        if (talk.style().sounds()) play(NEXT, 1f, 0.45f);
        lay();
    }

    @Override
    public void tick() {
        ticks++;
        if (waiting > 0 && --waiting == 0) onClose();
        if (local == null && openLevel != null && Minecraft.getInstance().level != openLevel) {
            RaidDenPlus.LOGGER.debug("Talk box from {} closed as stale (world changed)", talk.name().getString());
            closeAs = Talks.STALE;
            onClose();
            return;
        }
        if (shown >= letters || talk.style().letters() <= 0) {
            paused = 0;
        } else if (paused > 0) {
            paused--;
            return;
        }
        if (shown < letters && ticks % BLIP_EVERY == 0 && talk.style().sounds()) play(BLIP, blip, 0.28f);
        if (talk.style().letters() <= 0) {
            shown = letters;
            return;
        }
        int next = Math.min(letters, shown + talk.style().letters());
        for (int at : pauses) {
            if (at > shown && at <= next) {
                next = at;
                paused = PAUSE_TICKS;
                break;
            }
        }
        shown = next;
    }

    private static int[] pauses(List<FormattedCharSequence> lines, int letters) {
        int[] cps = new int[letters];
        boolean[] lineEnd = new boolean[letters];
        MutableInt at = new MutableInt();
        for (FormattedCharSequence line : lines) {
            line.accept((index, style, codepoint) -> {
                if (at.intValue() < cps.length) cps[at.getAndIncrement()] = codepoint;
                return true;
            });
            if (at.intValue() > 0) lineEnd[at.intValue() - 1] = true;
        }
        int[] out = new int[letters];
        int count = 0;
        for (int p = 1; p < letters; p++) {
            int last = cps[p - 1];
            boolean ellipsis = last == '…' || (p >= 3 && last == '.' && cps[p - 2] == '.' && cps[p - 3] == '.');
            if (!ellipsis || cps[p] == '.' || cps[p] == '…') continue;
            if (!lineEnd[p - 1] && !Character.isWhitespace(cps[p])) continue;
            boolean more = false;
            for (int q = p; q < letters && !more; q++) {
                more = !Character.isWhitespace(cps[q]);
            }
            if (more) out[count++] = p;
        }
        return Arrays.copyOf(out, count);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        face(partialTick);
        answersBar.hide();
        super.render(graphics, mouseX, mouseY, partialTick);
        card(graphics);
        int y = boxY + (boxH - lines.size() * LINE_H) / 2 + 2;
        int left = shown;
        for (int i = 0; i < lines.size() && left > 0; i++) {
            graphics.drawString(font, left >= lengths[i] ? lines.get(i) : first(lines.get(i), left), boxX + PAD_LEFT, y + i * LINE_H, CREAM,
                    true);
            left -= lengths[i];
        }
        if (shown < letters) return;
        if (lastPage() && choosing() && waiting == 0) {
            choices(graphics);
        } else if (talk.style().chevron()) {
            chevron(graphics, boxX, boxY, boxW, boxH, ticks);
        }
    }

    private static int plainWidth(int width) {
        return Math.min(width - GUTTER * 2, Math.clamp(width * 62 / 100, LEAST_W, MOST_W));
    }

    private void card(GuiGraphics graphics) {
        boolean named = named();
        float rate = (WASH_BOTTOM - WASH_TOP) / (float) Math.max(1, boxH - 1);
        washOn(graphics);
        if (named) {
            for (int row = 0; row < TAB_H; row++) {
                int y = row - TAB_H;
                wash(graphics, boxX, boxW, boxX + tabCorners[row], boxX + tabW + row, boxY + y, WASH_TOP + y * rate);
            }
        }
        for (int y = 0; y < boxH; y++) {
            int left = named ? tabCorners[TAB_H + y] : corners[y];
            wash(graphics, boxX, boxW, boxX + left, boxX + boxW - corners[y], boxY + y, WASH_TOP + y * rate);
        }
        washOff(graphics);
        for (int y = 0; y < boxH; y++) {
            int lo = corners[y];
            int hi = boxW - corners[y];
            int up = boxH - 1 - y;
            int slash = boxW - SLASH_IN + up;
            int stripe = boxW - STRIPE_IN + up;
            span(graphics, slash, stripe, lo, hi, y, CREAM);
            span(graphics, slash, slash + RIM_W, lo, hi, y, TAN);
            span(graphics, stripe, stripe + STRIPE_W, lo, hi, y, TAN);
        }
        int accentX = boxX + ACCENT_X;
        int foot = boxY + boxH - ACCENT_MARGIN - 1;
        graphics.fill(accentX, boxY + ACCENT_MARGIN, accentX + ACCENT_W, foot, GOLD);
        graphics.fill(accentX, foot, accentX + ACCENT_W, foot + 1, GOLD_DARK);
        if (named) {
            CardShape.heading(graphics, font, talk.name().getString(), boxX + TAB_PAD, boxY - TAB_H + 3, CREAM, 1f);
        }
    }

    private void span(GuiGraphics graphics, int x0, int x1, int lo, int hi, int y, int colour) {
        int a = Math.max(x0, lo);
        int b = Math.min(x1, hi);
        if (b > a) graphics.fill(boxX + a, boxY + y, boxX + b, boxY + y + 1, colour);
    }

    private static void washOn(GuiGraphics graphics) {
        graphics.setColor(1f, 1f, 1f, WASH_ALPHA);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
    }

    private static void washOff(GuiGraphics graphics) {
        graphics.setColor(1f, 1f, 1f, 1f);
        RenderSystem.disableBlend();
    }

    private static void wash(GuiGraphics graphics, int left, int w, int x0, int x1, int y, float v) {
        if (x1 <= x0) return;
        float k = Math.min(1f, CardShape.WASH_W / (float) w);
        int row = Math.clamp((int) Math.floor(v), 0, CardShape.WASH_H - 1);
        graphics.blit(CardShape.WASH, x0, y, x1 - x0, 1, (x0 - left) * k, row, Math.max(1, Math.round((x1 - x0) * k)), 1, CardShape.WASH_W,
                CardShape.WASH_H);
    }

    private void choices(GuiGraphics graphics) {
        int h = rows * ROW_H + ROW_PAD * 2;
        float rate = (WASH_BOTTOM - WASH_TOP) / (float) Math.max(1, h - 1);
        washOn(graphics);
        for (int y = 0; y < h; y++) {
            wash(graphics, choiceX, choiceW, choiceX + choiceCorners[y], choiceX + choiceW - choiceCorners[y], choiceY + y,
                    WASH_TOP + y * rate);
        }
        washOff(graphics);
        for (int i = firstRow; i < firstRow + rows; i++) {
            int y = rowY(i);
            int x0 = choiceX + ROW_PAD;
            int x1 = choiceX + choiceW - ROW_PAD;
            if (i == picked) {
                DesignScreen.box(graphics, x0, y, x1, y + ROW_H, CREAM, 1);
                graphics.fill(x0 + 1, y + ROW_H - 1, x1 - 1, y + ROW_H, CREAM_DARK);
            }
            graphics.drawString(font, options.get(i).label().getVisualOrderText(), x0 + ROW_TEXT, y + 4, i == picked ? INK : CREAM,
                    i != picked);
        }
        if (scrolls()) bar(graphics);
        outlined(graphics, RaidLobbyScreen.ARROW, choiceX - RaidLobbyScreen.ARROW_DX,
                rowY(picked) + (ROW_H - RaidLobbyScreen.ARROW.length) / 2);
    }

    private void bar(GuiGraphics graphics) {
        int all = options.size();
        int track = rows * ROW_H;
        int high = Math.max(BAR_LEAST, track * rows / all);
        int top = choiceY + ROW_PAD + (track - high) * firstRow / (all - rows);
        int x = choiceX + choiceW - ROW_PAD;
        graphics.fill(x, top, x + BAR_W, top + high, GOLD);
        answersBar.bar(x, x + BAR_W, choiceY + ROW_PAD, choiceY + ROW_PAD + track, high, all - rows);
    }

    private static void outlined(GuiGraphics graphics, String[] sprite, int x, int y) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                if (dx != 0 || dy != 0) DesignScreen.sprite(graphics, sprite, x + dx, y + dy, 1, INK);
            }
        }
        DesignScreen.sprite(graphics, sprite, x, y, 1, GOLD);
    }

    private static void chevron(GuiGraphics graphics, int boxX, int boxY, int boxW, int boxH, int ticks) {
        int cx = boxX + boxW - ARROW_IN;
        int top = boxY + boxH - ARROW_UP + (ticks / 8 & 1);
        for (int i = 0; i < ARROW_ROWS.length; i++) {
            int half = ARROW_ROWS[i] / 2;
            graphics.fill(cx - half - 1, top + i - 1, cx + half + 2, top + i + 2, INK);
        }
        for (int i = 0; i < ARROW_ROWS.length; i++) {
            int half = ARROW_ROWS[i] / 2;
            graphics.fill(cx - half, top + i, cx + half + 1, top + i + 1, i == 0 ? PARCH : GOLD);
        }
    }

    private static int length(FormattedCharSequence line) {
        MutableInt seen = new MutableInt();
        line.accept((index, style, codepoint) -> {
            seen.increment();
            return true;
        });
        return seen.intValue();
    }

    static Component styled(String page) {
        String[] parts = page.split("[*]", -1);
        if (parts.length < 3 || parts.length % 2 == 0) return Component.literal(page);
        MutableComponent out = Component.empty();
        for (int i = 0; i < parts.length; i++) {
            if (parts[i].isEmpty()) continue;
            out.append(i % 2 == 1 ? Component.literal(parts[i]).withStyle(ChatFormatting.ITALIC) : Component.literal(parts[i]));
        }
        return out;
    }

    private void face(float partialTick) {
        Minecraft minecraft = Minecraft.getInstance();
        if (local != null || minecraft.player == null || minecraft.level == null || !talk.style().faces()) return;
        Entity speaker = minecraft.level.getEntity(talk.entity());
        if (speaker == null) return;
        Vec3 eye = minecraft.player.getEyePosition(partialTick);
        Vec3 at = speaker.getEyePosition(partialTick).subtract(eye);
        float yaw = (float) (Mth.atan2(at.z, at.x) * Mth.RAD_TO_DEG) - 90f;
        float pitch = (float) -(Mth.atan2(at.y, Math.sqrt(at.x * at.x + at.z * at.z)) * Mth.RAD_TO_DEG);
        long now = System.nanoTime();
        float ease = lastFace == 0 ? 1f : Math.min(1f, (now - lastFace) / 1e9f * FACE_RATE);
        lastFace = now;
        float turnedYaw = minecraft.player.getYRot() + Mth.wrapDegrees(yaw - minecraft.player.getYRot()) * ease;
        float turnedPitch = minecraft.player.getXRot() + (pitch - minecraft.player.getXRot()) * ease;
        minecraft.player.setYRot(turnedYaw);
        minecraft.player.setXRot(turnedPitch);
        minecraft.player.yRotO = turnedYaw;
        minecraft.player.xRotO = turnedPitch;
        minecraft.player.setYHeadRot(turnedYaw);
    }

    private static FormattedCharSequence first(FormattedCharSequence line, int most) {
        return sink -> {
            MutableInt seen = new MutableInt();
            return line.accept((index, style, codepoint) -> seen.getAndIncrement() < most && sink.accept(index, style, codepoint));
        };
    }

    private int rowY(int row) {
        return choiceY + ROW_PAD + (row - firstRow) * ROW_H;
    }

    private int rowAt(double mouseX, double mouseY) {
        if (!choosing() || mouseX < choiceX || mouseX >= choiceX + choiceW || mouseY < rowY(firstRow)) return -1;
        int row = firstRow + (int) (mouseY - rowY(firstRow)) / ROW_H;
        return row < firstRow + rows ? row : -1;
    }

    private boolean choosing() {
        return options.size() > 1 || options.size() == 1 && !options.getFirst().id().equals(Talks.CLOSE) && !passing();
    }

    private boolean passing() {
        return talk.options().size() == 1 && !talk.options().getFirst().id().equals(Talks.CLOSE)
                && talk.options().getFirst().label().getString().isEmpty();
    }

    private void answer(int row) {
        if (waiting > 0) return;
        if (talk.style().sounds()) play(PICK, 1f, 0.5f);
        if (local != null) {
            local.accept(row);
            return;
        }
        if (talk.options().isEmpty()) {
            onClose();
            return;
        }
        if (PacketsClient.canSend(Talks.Answer.TYPE)) {
            PacketDistributor.sendToServer(new Talks.Answer(talk.entity(), talk.options().get(row).id()));
        }
        if (talk.options().get(row).id().equals(Talks.CLOSE)) {
            onClose();
        } else {
            waiting = REPLY_WAIT;
        }
    }

    @Override
    public void mouseMoved(double mouseX, double mouseY) {
        if (answersBar.held()) return;
        int row = rowAt(mouseX, mouseY);
        if (row < 0 || row == picked || !lastPage() || shown < letters) return;
        picked = row;
        if (talk.style().sounds()) play(MOVE, 1f, 0.35f);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (shown < letters) {
            shown = letters;
            return true;
        }
        if (!lastPage()) {
            nextPage();
            return true;
        }
        if (!choosing()) {
            answer(0);
            return true;
        }
        if (button == InputConstants.MOUSE_BUTTON_LEFT && answersBar.press(mouseX, mouseY)) return true;
        int row = rowAt(mouseX, mouseY);
        if (row < 0) return super.mouseClicked(mouseX, mouseY, button);
        answer(row);
        return true;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return answersBar.drag(mouseY) || super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == InputConstants.MOUSE_BUTTON_LEFT && answersBar.release()) return true;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (!scrolls()) return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
        firstRow = (int) Math.clamp(firstRow - (long) Math.signum(scrollY), 0, options.size() - rows);
        picked = Math.clamp(picked, firstRow, firstRow + rows - 1);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
            if (shown < letters) {
                shown = letters;
            } else if (!lastPage()) {
                nextPage();
            } else {
                answer(picked);
            }
            return true;
        }
        int step = key == InputConstants.KEY_UP ? -1 : key == InputConstants.KEY_DOWN ? 1 : 0;
        if (step == 0 || !choosing()) return super.keyPressed(key, scanCode, modifiers);
        picked = Math.floorMod(picked + step, options.size());
        if (talk.style().sounds()) play(MOVE, 1f, 0.35f);
        follow();
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }
}
