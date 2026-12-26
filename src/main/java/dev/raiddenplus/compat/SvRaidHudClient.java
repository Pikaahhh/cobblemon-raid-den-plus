package dev.raiddenplus.compat;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.CobblemonResources;
import com.cobblemon.mod.common.client.gui.battle.BattleGUI;
import com.cobblemon.mod.common.client.sound.BattleMusicController;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.necro.raid.dens.common.util.IRaidAccessor;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battle.BattleTransition;
import dev.raiddenplus.battle.RaidMusic;
import dev.raiddenplus.battleextras.BattleExtrasLayout;
import dev.raiddenplus.compat.mixin.StatBoxInvoker;
import dev.raiddenplus.dialogue.TalkScreen;
import dev.raiddenplus.megafight.MegaArena;
import dev.raiddenplus.megafight.MegaDuelClient;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Client side of the raid battle HUD in our dens. */
public final class SvRaidHudClient {
    private static final int TEX_W = 120;
    private static final int GLOW_W = 134;
    private static final int GLOW_END = 10;
    private static final int TEX_END = 12;
    private static final int BAR_W = TEX_W * 5 / 4;
    private static final int TIMER_W = TEX_W;
    private static final int HP_TOP = 16;
    private static final int HP_HEIGHT = 9;
    private static final int TIMER_HEIGHT = 7;
    private static final int TIMER_BELOW = 14;
    private static final ResourceLocation GLASS_TEX = RaidDenPlus.id("textures/gui/sv_raid/hp_glass.png");
    private static final ResourceLocation RIM_TEX = RaidDenPlus.id("textures/gui/sv_raid/timer_rim.png");
    private static final ResourceLocation GLOW_TEX = RaidDenPlus.id("textures/gui/sv_raid/glow.png");
    private static final int NAVY = 0x182840;
    private static final int TRAIL = 0xCC3737;
    private static final int TIME_LEFT = 0xFF3000;
    private static final int TIME_RIGHT = 0xFFBC00;
    private static final int[] HP_GREEN = {0x3DE03D, 0x46FF65};
    private static final int[] HP_YELLOW = {0xE0A818, 0xFFD43A};
    private static final int[] HP_RED = {0xE0302A, 0xFF5A3C};
    private static final float FLASH_TIME = 0.3f;
    private static final float TRAIL_WAIT = 0.45f;
    private static final int TEXT = 0xFFFFFF;
    private static final int BOX_HEIGHT = 11;
    private static final int BOX_GAP = 3;
    private static final float MIN_SPEED = 0.15f;
    private static final float EASE_RATE = 2.5f;
    private static final float FADE_SPEED = 4f;
    private static final float MIN_ALPHA = 0.05f;
    private static final int CORNER = 3;
    private static final String[] CLOCK_SMALL = {".###.", "#.#.#", "#.###", "#...#", ".###."};
    private static final int CLOCK_PAD = 1;
    private static final String[] STATS = {"atk", "def", "spa", "spd", "spe", "accuracy", "evasion"};
    private static final String[] STAT_LABELS = {"ATK", "DEF", "SPA", "SPD", "SPE", "ACC", "EVA"};
    private static final Style LARGE = Style.EMPTY.withFont((CobblemonResources.INSTANCE.getDEFAULT_LARGE())).withBold(true);
    private static final double RUN_IN = 0.3;
    private static final double SETTLE = 0.35;
    private static final double WHITE_WAIT = 8;
    private static final double FADE = 0.8;
    private static final double TALK_WAIT = 6;
    private static final double STALE = 3;

    private static long battleSeen, revivingSeen;
    private static final double BATTLE_OVER = 1.5;
    private static final double BACK_UP = 8;

    private enum Phase {
        IDLE, WAIT, TALK, FLASH, RUN, WHITE, FADE
    }

    private static @Nullable SvRaidHud.Timer timer;
    private static long timerAt, lastFrame;
    private static double ranTicks;
    private static float display = 1f;
    private static float visibility;
    private static @Nullable SvRaidHud.Boss bossBar;
    private static float bossVisibility;
    private static float hpShown = 1f;
    private static float hpTrail = 1f;
    private static float trailWait;
    private static float flash;

    private static @Nullable ResourceLocation clearedIn;
    private static final Set<BlockPos> CLEARED = new HashSet<>();

    private static Phase phase = Phase.IDLE;
    private static long phaseAt;
    private static @Nullable Component line;
    private static @Nullable TalkScreen talk;
    private static WeakReference<ClientLevel> sentFrom = new WeakReference<>(null);
    private static WeakReference<ClientLevel> outIn = new WeakReference<>(null);
    private static boolean gaveUp;
    private static long settleAt;

    public static void register() {
        Packets.onClient(SvRaidHud.Timer.TYPE, payload -> {
            if (payload.max() <= 0) {
                if (timer != null) RaidDenPlus.LOGGER.debug("Raid timer gone");
                if (timer != null && phase == Phase.IDLE && SvRaidIntroClient.keepsTheme()) RaidMusic.stop();
                timer = null;
                return;
            }
            if (timer != null && payload.reviving() != timer.reviving()) {
                SvRaidIntroClient.sfx(payload.reviving() ? "raid_pokemon_faint_return" : "raid_pokemon_resend");
            }
            if (timer == null) {
                RaidDenPlus.LOGGER.debug("Raid timer: {} of {} s", payload.left() / 20, payload.max() / 20);
            } else if (payload.left() < predicted() - 40) {
                RaidDenPlus.LOGGER.debug("Raid timer dropped to {} s", payload.left() / 20);
            }
            timer = payload;
            timerAt = System.nanoTime();
            ranTicks = 0;
        });
        Packets.onClient(SvRaidHud.Boss.TYPE, payload -> {
            SvRaidHud.Boss last = bossBar;
            if (!payload.shown()) {
                if (last != null) bossBar = new SvRaidHud.Boss(last.name(), last.level(), last.hp(), last.status(), false);
                return;
            }
            if (last == null || !last.shown() && bossVisibility <= 0f) {
                hpShown = hpTrail = Mth.clamp(payload.hp(), 0f, 1f);
            } else if (payload.hp() < last.hp() - 1e-4f) {
                flash = 1f;
                trailWait = TRAIL_WAIT;
            }
            bossBar = payload;
        });
        Packets.onClient(SvRaidHud.Cleared.TYPE, payload -> {
            clearedIn = payload.dimension();
            CLEARED.clear();
            CLEARED.addAll(payload.crystals());
        });
        Packets.onClient(SvRaidTimer.OutOfTime.TYPE, payload -> {
            line = SvRaidDensClient.max() && Minecraft.getInstance().player != null
                    ? Component.translatable("raid_den_plus.max_raid.blown_out", Minecraft.getInstance().player.getName())
                    : Component.translatable(SvRaidTimer.LINE, payload.boss());
            RaidMusic.stop();
            SvRaidFxClient.gameOver(payload.bossId(), new Vec3(payload.x(), payload.y(), payload.z()), payload.boss());
            outIn = new WeakReference<>(Minecraft.getInstance().level);
            gaveUp = false;
            phase = Phase.WAIT;
            phaseAt = System.nanoTime();
            timer = null;
            RaidDenPlus.LOGGER.debug("Raid out of time, waiting for the battle screen to close");
        });
        Packets.onClient(SvRaidTimer.RunAnswer.TYPE, payload -> {
            if (payload.go()) {
                giveUp();
            } else {
                runRefused();
            }
        });
        RaidKeptBattle.register();
        RaidMaxCheerClient.register();
        SvRaidAlliesClient.register();
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> tick(Minecraft.getInstance()));
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> {
            timer = null;
            bossBar = null;
            visibility = 0;
            bossVisibility = 0;
            CLEARED.clear();
            clearedIn = null;
            phase = Phase.IDLE;
            gaveUp = false;
            talk = null;
        });
        NeoForge.EVENT_BUS.addListener(RenderGuiEvent.Post.class, event -> {
            RenderSystem.disableDepthTest();
            SvRaidHudClient.render(event.getGuiGraphics(), event.getPartialTick());
            RenderSystem.enableDepthTest();
        });
    }

    private static double seconds(long since) {
        return (System.nanoTime() - since) / 1e9;
    }

    public static boolean cleared(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        return clearedIn != null && mc.level != null && mc.level.dimension().location().equals(clearedIn) && CLEARED.contains(pos);
    }

    public static final ResourceLocation INACTIVE_CRYSTAL = ResourceLocation.fromNamespaceAndPath("cobblemonraiddens",
            "textures/block/raid_crystal_block.png");

    public static boolean grey(BlockEntity crystal) {
        return cleared(crystal.getBlockPos()) && !StandardDens.is(crystal);
    }

    public static boolean hidesBossTile() {
        if (MegaDuelClient.barShown()) return true;
        SvRaidHud.Boss boss = bossBar;
        return boss != null && boss.shown() && CobblemonClient.INSTANCE.getBattle() != null && SvRaidDensClient.type() != null;
    }

    public static boolean hidesRaidBox() {
        return SvRaidDensClient.type() != null || SvRaidHandoff.hidesRaidUi() || MegaArena.in(Minecraft.getInstance().level);
    }

    public static boolean betweenBattles() {
        if (battleSeen == 0 || timer == null || phase != Phase.IDLE || gaveUp || SvRaidDensClient.type() == null
                || RaidKeptBattle.live() != null || SvRaidFxClient.holdsToasts() || bossBar != null && bossBar.hp() <= 0)
            return false;
        return timer.reviving() || seconds(battleSeen) < BATTLE_OVER || revivingSeen != 0 && seconds(revivingSeen) < BACK_UP;
    }

    static @Nullable String endsKept() {
        if (MegaDuelClient.on()) return null;
        if (betweenBattles() || gaveUp && SvRaidDensClient.type() != null) return null;
        if (SvRaidDensClient.type() == null) return "out of the den";
        if (phase != Phase.IDLE) return "out of time";
        if (SvRaidFxClient.holdsToasts() || bossBar != null && bossBar.hp() <= 0) return "the raid is won or lost";
        return timer == null ? "no raid timer" : "not getting back up";
    }

    private static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null) return;
        if (SvRaidDensClient.type() == null) {
            battleSeen = revivingSeen = 0;
        } else if (RaidKeptBattle.live() != null) {
            battleSeen = System.nanoTime();
            revivingSeen = 0;
        } else if (timer != null && timer.reviving()) {
            revivingSeen = System.nanoTime();
        }
        if (SvRaidDensClient.type() != null || MegaDuelClient.on()) hpBarsOff(mc);
        if (timer != null && seconds(timerAt) > STALE) {
            RaidDenPlus.LOGGER.debug("Raid timer hidden: no update for {} s", STALE);
            timer = null;
        }
        outOfTime(mc);
    }

    private static void hpBarsOff(Minecraft mc) {
        for (PokemonEntity pokemon : mc.level.getEntitiesOfClass(PokemonEntity.class, new AABB(mc.player.blockPosition()).inflate(64))) {
            if (pokemon instanceof IRaidAccessor raid) raid.crd_setShouldRenderHpBar(false);
        }
    }

    public static void giveUp() {
        Minecraft mc = Minecraft.getInstance();
        if (phase != Phase.IDLE || mc.level == null || SvRaidDensClient.type() == null && !MegaDuelClient.on()) return;
        gaveUp = true;
        outIn = new WeakReference<>(mc.level);
        phase = Phase.RUN;
        phaseAt = System.nanoTime();
        RaidDenPlus.LOGGER.debug("Leaving the raid: fading to white");
    }

    public static boolean givingUp() {
        return gaveUp;
    }

    private static void runRefused() {
        if (!gaveUp || phase != Phase.WHITE) return;
        gaveUp = false;
        phase = Phase.FADE;
        phaseAt = System.nanoTime();
        if (CobblemonClient.INSTANCE.getBattle() != null && SvRaidDensClient.type() != null) RaidMusic.resume(SvRaidIntroClient.music());
        RaidDenPlus.LOGGER.debug("Leaving the raid refused by the server");
    }

    static boolean lost() {
        return line != null;
    }

    private static void outOfTime(Minecraft mc) {
        if ((phase == Phase.WAIT || phase == Phase.TALK || phase == Phase.FLASH) && mc.level != outIn.get()) {
            if (talk != null && mc.screen == talk) mc.setScreen(null);
            talk = null;
            phase = Phase.IDLE;
            RaidDenPlus.LOGGER.debug("Raid out of time: already sent back before the line was read");
            return;
        }
        switch (phase) {
            case IDLE -> {
            }
            case WAIT -> {
                boolean clear = CobblemonClient.INSTANCE.getBattle() == null && !BattleTransition.covering()
                        && !(mc.screen instanceof BattleGUI);
                if (!clear && seconds(phaseAt) < TALK_WAIT) return;
                talk = TalkScreen.local(-1, Component.empty(), line == null ? Component.empty() : line, List.of(), row -> read());
                mc.setScreen(talk);
                phase = Phase.TALK;
                phaseAt = System.nanoTime();
                RaidDenPlus.LOGGER.debug("Raid out of time line shown{}",
                        clear ? "" : " (the battle screen was still up after " + TALK_WAIT + " s)");
            }
            case TALK -> {
                if (mc.screen != talk) read();
            }
            case FLASH -> {
                double white = SvRaidFxClient.loseWhite();
                if (white >= 0 && white < 1 && seconds(phaseAt) < 8) return;
                sentFrom = new WeakReference<>(mc.level);
                PacketDistributor.sendToServer(new SvRaidTimer.Home());
                phase = Phase.WHITE;
                phaseAt = System.nanoTime();
                settleAt = 0;
                RaidDenPlus.LOGGER.debug("Raid out of time: full white, asked the server to send the player back");
            }
            case RUN -> {
                if (mc.level != outIn.get()) {
                    phase = Phase.FADE;
                    phaseAt = System.nanoTime();
                    return;
                }
                if (seconds(phaseAt) < RUN_IN) return;
                RaidMusic.stop();
                BattleMusicController.INSTANCE.endMusic();
                sentFrom = new WeakReference<>(mc.level);
                PacketDistributor.sendToServer(new SvRaidTimer.Run());
                timer = null;
                phase = Phase.WHITE;
                phaseAt = System.nanoTime();
                settleAt = 0;
                RaidDenPlus.LOGGER.debug("Leaving the raid: full white, asked the server");
            }
            case WHITE -> {
                boolean home = mc.level != sentFrom.get() && !(mc.screen instanceof LevelLoadingScreen)
                        && !(mc.screen instanceof ReceivingLevelScreen);
                if (home && settleAt == 0) settleAt = System.nanoTime();
                boolean done = home && seconds(settleAt) >= SETTLE;
                if (!done && seconds(phaseAt) < WHITE_WAIT) return;
                phase = Phase.FADE;
                phaseAt = System.nanoTime();
                RaidDenPlus.LOGGER.debug("{}: {}, fading the white", gaveUp ? "Leaving the raid" : "Raid out of time",
                        done ? "back" : "still not moved after " + WHITE_WAIT + " s");
            }
            case FADE -> {
                if (seconds(phaseAt) < FADE) return;
                phase = Phase.IDLE;
                gaveUp = false;
                line = null;
            }
        }
    }

    private static void read() {
        if (phase != Phase.TALK) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen == talk) mc.setScreen(null);
        talk = null;
        phase = Phase.FLASH;
        SvRaidFxClient.lose();
        phaseAt = System.nanoTime();
        RaidDenPlus.LOGGER.debug("Raid out of time line read");
    }

    public static void drawFlash(GuiGraphics graphics) {
        int colour;
        double t = seconds(phaseAt);
        switch (phase) {
            case FLASH -> {
                double white = SvRaidFxClient.loseWhite();
                colour = Mth.clamp((int) Math.round(255 * (white < 0 ? 1 : white)), 0, 255) << 24 | 0xFFFFFF;
            }
            case RUN -> colour = Mth.clamp((int) Math.round(255 * ease(t / RUN_IN)), 0, 255) << 24 | 0xFFFFFF;
            case WHITE -> colour = 0xFFFFFFFF;
            case FADE -> colour = Mth.clamp((int) Math.round(255 * (1 - ease(t / FADE))), 0, 255) << 24 | 0xFFFFFF;
            default -> {
                return;
            }
        }
        if ((colour >>> 24) == 0) return;
        graphics.flush();
        graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), colour);
    }

    private static double ease(double x) {
        x = Math.clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }

    static float storm() {
        SvRaidHud.Timer now = timer;
        return now == null || now.max() <= 0 ? 0 : Mth.clamp(1 - display, 0f, 1f);
    }

    private static double predicted() {
        SvRaidHud.Timer now = timer;
        if (now == null) return 0;
        if (SvRaidDensClient.max()) return now.left();
        return Math.max(0, now.left() - Math.min(ranTicks, SvRaidHud.SYNC * 3));
    }

    private static int lerp(int a, int b, float t) {
        int r = Math.round((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * t);
        int g = Math.round((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * t);
        int bl = Math.round((a & 255) + ((b & 255) - (a & 255)) * t);
        return r << 16 | g << 8 | bl;
    }

    private static int withAlpha(float a, int rgb) {
        return Mth.clamp(Math.round(a * 255f), 0, 255) << 24 | rgb;
    }

    private static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        long frame = System.nanoTime();
        double dtSeconds = lastFrame == 0 ? 0 : Math.min(0.25, (frame - lastFrame) / 1e9);
        lastFrame = frame;
        if (!mc.isPaused()) ranTicks += dtSeconds * 20;
        float dt = mc.isPaused() ? 0f : delta.getRealtimeDeltaTicks() / 20f;
        SvRaidHud.Timer now = timer;
        SvRaidHud.Boss boss = bossBar;
        boolean battle = CobblemonClient.INSTANCE.getBattle() != null;
        boolean inDen = SvRaidDensClient.type() != null && phase == Phase.IDLE;
        boolean between = betweenBattles();
        boolean show = now != null && now.max() > 0 && inDen && (battle || now.reviving() || between);
        visibility = Mth.clamp(visibility + (show ? dt : -dt) * FADE_SPEED, 0f, 1f);
        bossVisibility = Mth.clamp(bossVisibility + (boss != null && (boss.shown() && battle || between) && inDen ? dt : -dt) * FADE_SPEED,
                0f, 1f);
        if (now != null && now.max() > 0) {
            float target = Mth.clamp((float) (predicted() / now.max()), 0f, 1f);
            float gap = target - display;
            float step = Math.max(MIN_SPEED, Math.abs(gap) * EASE_RATE) * dt;
            display = Math.abs(gap) <= step ? target : display + Math.signum(gap) * step;
        }
        if (boss != null) {
            float target = Mth.clamp(boss.hp(), 0f, 1f);
            float gap = target - hpShown;
            float step = Math.max(MIN_SPEED * 2, Math.abs(gap) * EASE_RATE * 3) * dt;
            hpShown = Math.abs(gap) <= step ? target : hpShown + Math.signum(gap) * step;
            if (hpTrail < hpShown) hpTrail = hpShown;
            trailWait = Math.max(0, trailWait - dt);
            if (trailWait <= 0 && hpTrail > hpShown) {
                hpTrail = Math.max(hpShown, hpTrail - Math.max(MIN_SPEED, (hpTrail - hpShown) * EASE_RATE) * dt);
            }
            flash = Math.max(0, flash - dt / FLASH_TIME);
        }
        if (!(mc.options.hideGui || SvRaidFxClient.hidesHud())) SvRaidAlliesClient.draw(g, MegaDuelClient.barShown() ? 1f : visibility);
        if ((visibility < MIN_ALPHA && bossVisibility < MIN_ALPHA) || (mc.options.hideGui || SvRaidFxClient.hidesHud())) return;

        Font font = mc.font;
        int width = BAR_W;
        int left = (g.guiWidth() - width) / 2;
        float centre = left + width / 2f;
        int timerTop = HP_TOP + TIMER_BELOW;
        boolean max = SvRaidDensClient.max();
        if (max && boss != null && bossVisibility >= MIN_ALPHA) timerTop = maxBar(g, font, boss, bossVisibility);
        if (!max && boss != null && bossVisibility >= MIN_ALPHA) {
            float a = bossVisibility;
            Component name = Component.translatable(boss.name());
            g.drawString(font, name, Math.round(centre - font.width(name) / 2f), HP_TOP - 11, withAlpha(a, TEXT), true);
            BufferBuilder glow = RaidGui.begin();
            for (int r = 0; r < 22; r++) {
                sliced(g, glow, GLOW_W, 22, GLOW_END, left - 7, HP_TOP - 6 + r, r, 0, width + GLOW_W - TEX_W);
            }
            RaidGui.draw(glow, GLOW_TEX, withAlpha(a, 0xFFFFFF));
            int[] low = boss.hp() <= 0.2f ? HP_RED : boss.hp() <= 0.5f ? HP_YELLOW : HP_GREEN;
            g.drawManaged(() -> {
                rounded(g, left, HP_TOP, width, HP_HEIGHT, withAlpha(a, NAVY));
                gauge(g, left, HP_TOP, width, HP_HEIGHT, hpTrail, TRAIL, TRAIL, a);
                gauge(g, left, HP_TOP, width, HP_HEIGHT, hpShown, low[0], low[1], a);
                if (flash > 0) rounded(g, left, HP_TOP, width, HP_HEIGHT, withAlpha(a * flash * 0.7f, 0xFFFFFF));
            });
            roundedBlit(g, GLASS_TEX, left, HP_TOP, width, HP_HEIGHT, withAlpha(a, 0xFFFFFF));
            SvRaidShieldClient.draw(g, left, HP_TOP, width, HP_HEIGHT, hpShown, insets(HP_HEIGHT), a);
        }
        if (max && now != null && visibility >= MIN_ALPHA) {
            stages(g, font, now, boss != null && bossVisibility >= MIN_ALPHA ? boss.status() : "", centre, 182, timerTop,
                    Math.round(visibility * 255f) << 24);
            return;
        }
        if (now != null && now.max() > 0 && visibility >= MIN_ALPHA) {
            float a = visibility;
            int tLeft = (g.guiWidth() - TIMER_W) / 2;
            int top = timerTop;
            g.drawManaged(() -> {
                rounded(g, tLeft, top, TIMER_W, TIMER_HEIGHT, withAlpha(a * 0.75f, NAVY));
                gauge(g, tLeft, top, TIMER_W, TIMER_HEIGHT, display, TIME_LEFT, TIME_RIGHT, a);
            });
            roundedBlit(g, RIM_TEX, tLeft, timerTop, TIMER_W, TIMER_HEIGHT, withAlpha(a, 0xFFFFFF));
            g.drawManaged(() -> {
                for (int r = 0; r < CLOCK_SMALL.length; r++) {
                    for (int c = 0; c < CLOCK_SMALL[r].length(); c++) {
                        int x = tLeft + CLOCK_PAD + c;
                        int y = top + CLOCK_PAD + r;
                        if (CLOCK_SMALL[r].charAt(c) == '#') g.fill(x, y, x + 1, y + 1, withAlpha(a, 0xFFFFFF));
                    }
                }
            });
            stages(g, font, now, boss != null && bossVisibility >= MIN_ALPHA ? boss.status() : "", centre, 182,
                    timerTop + TIMER_HEIGHT + BOX_GAP, Math.round(a * 255f) << 24);
        }
    }

    private static int maxBar(GuiGraphics g, Font font, SvRaidHud.Boss boss, float a) {
        Component name = Component.translatable(boss.name());
        g.drawString(font, name, Math.round(g.guiWidth() / 2f - font.width(name) / 2f), HP_TOP - 11, withAlpha(a, TEXT), true);
        float s = Math.max(1f, Minecraft.getInstance().getWindow().getWidth() / (float) Math.max(1, g.guiWidth()));
        int pw = Math.round(g.guiWidth() * s);
        int ph = Math.round(g.guiHeight() * s);
        double k = ph / 1080.0;
        int w = (int) Math.round(576 * k);
        int h = Math.max(3, (int) Math.round(12 * k));
        int x = (pw - w) / 2;
        int y = Math.round(HP_TOP * s);
        int slant = Math.max(1, (int) Math.round(6 * k));
        float hp = boss.hp();
        int body = hp <= 0.2f ? 0xFF4A4A : hp <= 0.5f ? 0xFFBE00 : 0x00DC00;
        int pieceH = Math.max(3, (int) Math.round(16 * k));
        int cy = Math.round((HP_TOP + TIMER_BELOW) * s) + pieceH / 2;
        int[] barrier = new int[1];
        g.pose().pushPose();
        g.pose().scale(1 / s, 1 / s, 1);
        g.drawManaged(() -> {
            slanted(g, x, y, w, h, slant, 1f, withAlpha(a * 0xA0 / 255f, 0x464646));
            slanted(g, x, y, w, h, slant, hpTrail, withAlpha(a, 0xC30000));
            slanted(g, x, y, w, h, slant, hpShown, withAlpha(a, body));
            if (flash > 0) slanted(g, x, y, w, h, slant, hpShown, withAlpha(a * flash * 0.7f, 0xFFFFFF));
            barrier[0] = SvRaidShieldClient.swordBarrier(g, pw / 2, cy, k, a);
        });
        int under = barrier[0];
        g.pose().popPose();
        if (under == cy) return HP_TOP + TIMER_BELOW;
        return (int) Math.ceil(Math.max(y + h, under) / s) + BOX_GAP;
    }

    static void slanted(GuiGraphics g, int x, int y, int w, int h, int slant, float fill, int colour) {
        int end = Math.round(Mth.clamp(fill, 0f, 1f) * (w - slant));
        if (end <= 0) return;
        for (int r = 0; r < h; r++) {
            int off = h <= 1 ? 0 : Math.round((h - 1 - r) * slant / (float) (h - 1));
            g.fill(x + off, y + r, x + off + end, y + r + 1, colour);
        }
    }

    private static void gauge(GuiGraphics g, int x, int y, int w, int h, float fill, int left, int right, float a) {
        int filled = Math.round(Mth.clamp(fill, 0f, 1f) * w);
        if (fill > 0) filled = Math.max(filled, 1);
        int[] inset = insets(h);
        int runFrom = 0;
        int runTop = 0;
        int runColour = 0;
        for (int c = 0; c <= filled; c++) {
            int top = 0;
            int colour = 0;
            if (c < filled) {
                int from = c < w / 2 ? c : w - 1 - c;
                while (top < h / 2 && inset[top] > from) {
                    top++;
                }
                colour = withAlpha(a, lerp(left, right, c / (float) Math.max(1, w - 1)));
                if (c > runFrom && top == runTop && colour == runColour) continue;
            }
            if (c > runFrom) g.fill(x + runFrom, y + runTop, x + c, y + h - runTop, runColour);
            runFrom = c;
            runTop = top;
            runColour = colour;
        }
    }

    private static final int[][] INSETS = new int[32][];

    private static int[] insets(int h) {
        if (h >= INSETS.length) return roundEnds(h);
        int[] cut = INSETS[h];
        if (cut == null) INSETS[h] = cut = roundEnds(h);
        return cut;
    }

    private static int[] roundEnds(int h) {
        int r = Math.min(CORNER, h / 2);
        int[] out = new int[h];
        for (int y = 0; y < h; y++) {
            double yy = y + 0.5;
            double cy = Math.clamp(yy, r, h - r);
            int x = 0;
            while (x < r) {
                double xx = x + 0.5;
                if ((xx - r) * (xx - r) + (yy - cy) * (yy - cy) <= r * r + 0.25) break;
                x++;
            }
            out[y] = x;
        }
        return out;
    }

    private static void rounded(GuiGraphics g, int x, int y, int w, int h, int colour) {
        int[] inset = insets(h);
        for (int r = 0; r < h; r++) {
            g.fill(x + inset[r], y + r, x + w - inset[r], y + r + 1, colour);
        }
    }

    private static void roundedBlit(GuiGraphics g, ResourceLocation texture, int x, int y, int w, int h, int colour) {
        int[] inset = insets(h);
        BufferBuilder quads = RaidGui.begin();
        for (int r = 0; r < h; r++) {
            sliced(g, quads, TEX_W, h, TEX_END, x, y + r, r, inset[r], w);
        }
        RaidGui.draw(quads, texture, colour);
    }

    private static void sliced(GuiGraphics g, BufferBuilder quads, int texW, int texH, int end, int x, int y, int r, int cut, int w) {
        int a = Math.min(end, w / 2);
        if (a > cut) RaidGui.add(g, quads, x + cut, y, cut, r, a - cut, 1, texW, texH);
        if (w - 2 * a > 0) RaidGui.add(g, quads, x + a, y, end, r, w - 2 * a, 1, 1, 1, texW, texH);
        int b0 = w - a;
        int b1 = w - cut;
        if (b1 > b0) RaidGui.add(g, quads, x + b0, y, texW - a, r, b1 - b0, 1, texW, texH);
    }

    private static int under;

    public static int under() {
        return under;
    }

    public static void stages(GuiGraphics g, Map<String, Integer> stages, String status, int y) {
        stages(g, Minecraft.getInstance().font, new SvRaidHud.Timer(0, 0, false, stages), status, g.guiWidth() / 2f, 182, y, 0xFF000000);
    }

    private static void stages(GuiGraphics g, Font font, SvRaidHud.Timer now, String status, float centre, int room, int y, int alpha) {
        List<Component> boxes = new ArrayList<>();
        if (!status.isEmpty()) {
            boxes.add(Component.translatableWithFallback("cobblemon.ui.status." + status, status.toUpperCase(Locale.ROOT)).setStyle(LARGE));
        }
        for (int i = 0; i < STATS.length && !BattleExtrasLayout.showsBossStats(); i++) {
            Integer stage = now.stages().get(STATS[i]);
            if (stage == null || stage == 0) continue;
            Component label = Component.translatableWithFallback("gui.battle.mega_showdown.stat." + STATS[i], STAT_LABELS[i]);
            MutableComponent text = Component.translatableWithFallback("gui.battle.mega_showdown.stat", "%s %s", label,
                    stage > 0 ? "+" + stage : String.valueOf(stage));
            boxes.add(text.setStyle(LARGE));
        }
        int from = 0;
        while (from < boxes.size()) {
            int to = from;
            int rowWidth = 1;
            while (to < boxes.size() && (to == from || rowWidth + boxWidth(font, boxes.get(to)) - 1 <= room)) {
                rowWidth += boxWidth(font, boxes.get(to)) - 1;
                to++;
            }
            int x = Math.round(centre - rowWidth / 2f);
            for (int i = from; i < to; i++) {
                x += box(g, boxes.get(i), x, y, alpha);
            }
            from = to;
            y += BOX_HEIGHT - 1;
        }
        under = y;
    }

    private static int boxWidth(Font font, Component text) {
        return font.width(text) + 5;
    }

    private static int box(GuiGraphics g, Component text, int x, int y, int alpha) {
        g.setColor(1f, 1f, 1f, (alpha >>> 24) / 255f);
        int step = StatBoxInvoker.raid_den_plus$renderBorderedText(g, x, y, text);
        g.setColor(1f, 1f, 1f, 1f);
        return step;
    }
}
