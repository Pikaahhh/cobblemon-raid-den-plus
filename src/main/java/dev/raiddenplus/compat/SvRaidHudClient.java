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
import dev.raiddenplus.compat.mixin.StatBoxInvoker;
import dev.raiddenplus.dialogue.TalkScreen;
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

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Client side of the raid battle HUD in our dens (SvRaidHud).
 * <ul>
 * <li>The boss bar and timer (SvRaidHud.Boss, SvRaidHud.Timer), laid out after Scarlet and Violet's raid HUD
 *     (btl_app_target_info_raid_00 and its gauges) at Minecraft's GUI resolution: the boss's name in white, the HP bar as a
 *     rounded pill (navy slot, green gauge turning yellow at half and red at a fifth, a red trail that waits then catches up, a
 *     white flash on each hit), and under it a thinner red-orange to amber timer with a small clock at its left end. Both ease
 *     to new values. Under them go the boss's major status and stat stages. Everything fades in while this player battles in one
 *     of our dens (the timer also while their Pokémon gets back up) and hides with the HUD. Max dens draw Sword's boss gauge
 *     instead ({@link #maxBar}).</li>
 * <li>Raid Dens' own pieces stay hidden: its raid box with the Leave button and battle log (mixin.RaidOverlayMixin,
 *     {@link #hidesRaidBox}) and the health bars over raiders' Pokémon. Cobblemon's tile for the boss is hidden while ours shows
 *     (mixin.RaidBossTileMixin).</li>
 * <li>Out of time (SvRaidTimer.OutOfTime): once the battle screen has gone, a line in a talk box (TalkScreen.local, no speaker).
 *     Clicking through it plays the blast out of the den (SvRaidFxClient.lose), which ends on white. At full white the server is
 *     asked to send the player home, and the white holds until they're back in their own world and SETTLE more (at most
 *     WHITE_WAIT), then fades over FADE. The raid menu's Run uses the same white. Drawn over everything
 *     (battle.mixin.GuiTransitionMixin, {@link #drawFlash}).</li>
 * <li>Beaten crystals (SvRaidHud.Cleared) are drawn grey like an inactive Raid Dens crystal, without a beam or sparkles, for this
 *     player only (mixin.RaidCrystalGreyMixin, mixin.RaidSparkleMixin).</li>
 * </ul>
 */
public final class SvRaidHudClient {
    /** The bars in GUI pixels, a quarter of the game's 1080p sizes (480 by 36 and 480 by 26). The HP bar is 25% wider than its
     *  120 pixel textures and the timer stays at the texture width, centred under it. Textures are drawn in three slices: the
     *  TEX_END columns at each end 1:1 and the even middle stretched. */
    private static final int TEX_W = 120, GLOW_W = 134, GLOW_END = 10, TEX_END = 12, BAR_W = TEX_W * 5 / 4, TIMER_W = TEX_W, HP_TOP = 16, HP_HEIGHT = 9, TIMER_HEIGHT = 7, TIMER_BELOW = 14;
    private static final ResourceLocation GLASS_TEX = RaidDenPlus.id("textures/gui/sv_raid/hp_glass.png"), RIM_TEX = RaidDenPlus.id("textures/gui/sv_raid/timer_rim.png"),
            GLOW_TEX = RaidDenPlus.id("textures/gui/sv_raid/glow.png");
    /** The game's colours (gauge_hp_raid_00, gauge_hp_boss_00 and _01): the slot's navy, the HP gauge's green ends, the red trail,
     *  the timer's red-orange to amber, and the yellow and red of its _yellow and _red animations for a low boss. */
    private static final int NAVY = 0x182840, TRAIL = 0xCC3737, TIME_LEFT = 0xFF3000, TIME_RIGHT = 0xFFBC00;
    private static final int[] HP_GREEN = {0x3DE03D, 0x46FF65}, HP_YELLOW = {0xE0A818, 0xFFD43A}, HP_RED = {0xE0302A, 0xFF5A3C};
    private static final float FLASH_TIME = 0.3f, TRAIL_WAIT = 0.45f;
    private static final int TEXT = 0xFFFFFF;
    private static final int BOX_HEIGHT = 11, BOX_GAP = 3;
    private static final float MIN_SPEED = 0.15f, EASE_RATE = 2.5f, FADE_SPEED = 4f, MIN_ALPHA = 0.05f;
    /** Round bar ends: a quarter-circle pixel curve of CORNER, or half the bar's height if that's smaller. The backing, gauge,
     *  flash, glass and rim are all cut to it. */
    private static final int CORNER = 3;
    /** The clock inside the timer, 5 x 5 pixels (its ring and hands), CLOCK_PAD in from the bar's top, bottom and left. */
    private static final String[] CLOCK_SMALL = {".###.", "#.#.#", "#.###", "#...#", ".###."};
    private static final int CLOCK_PAD = 1;
    private static final String[] STATS = {"atk", "def", "spa", "spd", "spe", "accuracy", "evasion"};
    private static final String[] STAT_LABELS = {"ATK", "DEF", "SPA", "SPD", "SPE", "ACC", "EVA"};
    private static final Style LARGE = Style.EMPTY
            .withFont((CobblemonResources.INSTANCE.getDEFAULT_LARGE())).withBold(true);
    private static final double RUN_IN = 0.3, SETTLE = 0.35, WHITE_WAIT = 8, FADE = 0.8, TALK_WAIT = 6, STALE = 3;

    /** When this player's battle and the wait to get back up were last seen in this den (for betweenBattles; 0 for not yet). */
    private static long battleSeen, revivingSeen;
    private static final double BATTLE_OVER = 1.5, BACK_UP = 8;

    /** Out of time: WAIT, TALK, FLASH, WHITE, FADE; the raid menu's Run: RUN, WHITE, FADE. */
    private enum Phase { IDLE, WAIT, TALK, FLASH, RUN, WHITE, FADE }

    private static @Nullable SvRaidHud.Timer timer;
    private static long timerAt, lastFrame;
    private static double ranTicks;
    private static float display = 1f, visibility;
    private static @Nullable SvRaidHud.Boss bossBar;
    private static float bossVisibility, hpShown = 1f, hpTrail = 1f, trailWait, flash;

    private static @Nullable ResourceLocation clearedIn;
    private static final Set<BlockPos> CLEARED = new HashSet<>();

    private static Phase phase = Phase.IDLE;
    private static long phaseAt;
    private static @Nullable Component line;
    private static @Nullable TalkScreen talk;
    private static @Nullable ClientLevel sentFrom, outIn;
    /** Run was picked (giveUp): true until its white has faded. */
    private static boolean gaveUp;
    private static long settleAt;

    public static void register() {
        Packets.onClient(SvRaidHud.Timer.TYPE, payload -> {
            if (payload.max() <= 0) {
                if (timer != null) RaidDenPlus.LOGGER.debug("Raid timer gone");
                // the raid's over (won or left): stop its theme, as the game cuts it for the win and capture scenes
                if (timer != null && phase == Phase.IDLE && SvRaidIntroClient.keepsTheme()) RaidMusic.stop();
                timer = null;
                return;
            }
            // the game's sounds for the player's own Pokémon fainting (called back) and coming back out
            if (timer != null && payload.reviving() != timer.reviving()) SvRaidIntroClient.sfx(payload.reviving() ? "raid_pokemon_faint_return" : "raid_pokemon_resend");
            if (timer == null) RaidDenPlus.LOGGER.debug("Raid timer: {} of {} s", payload.left() / 20, payload.max() / 20);
            else if (payload.left() < predicted() - 40) RaidDenPlus.LOGGER.debug("Raid timer dropped to {} s", payload.left() / 20);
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
                // a hit: the bar flashes white and the red trail waits a moment before it catches up (the game's _damage / _eff_hp)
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
            line = SvRaidDensClient.max() && Minecraft.getInstance().player != null   // Sword's line
                    ? Component.translatable("raid_den_plus.max_raid.blown_out", Minecraft.getInstance().player.getName())
                    : Component.translatable(SvRaidTimer.LINE, payload.boss());
            // out of time: cut the theme and play the boss gathering its energy (the game's gameover scene, SvRaidFxClient)
            RaidMusic.stop();
            SvRaidFxClient.gameOver(payload.bossId(), new Vec3(payload.x(), payload.y(), payload.z()), payload.boss());
            outIn = Minecraft.getInstance().level;
            gaveUp = false;   // time ran out during a Run's white: the out of time line takes over
            phase = Phase.WAIT;
            phaseAt = System.nanoTime();
            timer = null;
            RaidDenPlus.LOGGER.debug("Raid out of time, waiting for the battle screen to close");
        });
        Packets.onClient(SvRaidTimer.RunAnswer.TYPE, payload -> {
            if (payload.go()) giveUp();
            else runRefused();
        });
        SvRaidAlliesClient.register();
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> SvRaidHudClient.tick(Minecraft.getInstance()));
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
        // after the whole HUD, with depth testing off as the HUD leaves it
        NeoForge.EVENT_BUS.addListener(RenderGuiEvent.Post.class, event -> {
            RenderSystem.disableDepthTest();
            SvRaidHudClient.render(event.getGuiGraphics(), event.getPartialTick());
            RenderSystem.enableDepthTest();
        });
    }

    private static double seconds(long since) {
        return (System.nanoTime() - since) / 1e9;
    }

    // ---- crystals ----

    /** Whether this player has beaten the crystal at pos (in the world they're in). */
    public static boolean cleared(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        return clearedIn != null && mc.level != null && mc.level.dimension().location().equals(clearedIn) && CLEARED.contains(pos);
    }

    /** Raid Dens' texture for an inactive crystal (RaidCrystalBlockModel). */
    public static final ResourceLocation INACTIVE_CRYSTAL = ResourceLocation.fromNamespaceAndPath("cobblemonraiddens", "textures/block/raid_crystal_block.png");

    /** mixin.RaidCrystalGreyMixin and RaidCrystalGreyTextureMixin: a beaten crystal is drawn as an inactive one (Raid Dens' grey
     *  texture, no beam). */
    public static boolean grey(BlockEntity crystal) {
        return cleared(crystal.getBlockPos());
    }

    // ---- what Raid Dens shows ----

    /** mixin.RaidBossTileMixin: Cobblemon's tile for the opposing side is left out while the raid's own boss bar shows. */
    public static boolean hidesBossTile() {
        SvRaidHud.Boss boss = bossBar;
        return boss != null && boss.shown() && CobblemonClient.INSTANCE.getBattle() != null && SvRaidDensClient.type() != null;
    }

    /** Raid Dens' raid box stays hidden the whole time in one of our dens. */
    public static boolean hidesRaidBox() {
        // the intro, battle, capture and rewards all have their own screens; the box's Leave is covered by the lobby's Cancel and
        // the rewards' Next
        return SvRaidDensClient.type() != null || SvRaidHandoff.hidesRaidUi();
    }

    /** Whether this player's Pokémon is knocked out while the raid goes on. Raid Dens ends their battle and starts a new one once
     *  it's back up; in between everything stays as in battle: the camera (SvRaidIntroClient.battleCamOn), the raid's bars and ally
     *  list, no hotbar or party list, and no moving or looking about. */
    public static boolean betweenBattles() {
        if (battleSeen == 0 || timer == null || phase != Phase.IDLE || gaveUp || SvRaidDensClient.type() == null || CobblemonClient.INSTANCE.getBattle() != null
                || SvRaidFxClient.holdsToasts() || bossBar != null && bossBar.hp() <= 0) return false;
        return timer.reviving() || seconds(battleSeen) < BATTLE_OVER || revivingSeen != 0 && seconds(revivingSeen) < BACK_UP;
    }

    private static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null) return;
        if (SvRaidDensClient.type() == null) battleSeen = revivingSeen = 0;
        else if (CobblemonClient.INSTANCE.getBattle() != null) {
            battleSeen = System.nanoTime();
            revivingSeen = 0;
        } else if (timer != null && timer.reviving()) revivingSeen = System.nanoTime();
        if (SvRaidDensClient.type() != null) hpBarsOff(mc);
        if (timer != null && seconds(timerAt) > STALE) {
            RaidDenPlus.LOGGER.debug("Raid timer hidden: no update for {} s", STALE);
            timer = null;
        }
        outOfTime(mc);
    }

    /** Raid Dens' health bars over the Pokémon round the player stay off in our dens. */
    private static void hpBarsOff(Minecraft mc) {
        for (PokemonEntity pokemon : mc.level.getEntitiesOfClass(PokemonEntity.class, new AABB(mc.player.blockPosition()).inflate(64))) {
            if (pokemon instanceof IRaidAccessor raid) raid.crd_setShouldRenderHpBar(false);
        }
    }

    // ---- out of time ----

    /** The raid menu's Run (SvRaidCheerClient.RUN): white, then home. Does nothing while a white or the out of time line is up. */
    public static void giveUp() {
        Minecraft mc = Minecraft.getInstance();
        if (phase != Phase.IDLE || mc.level == null || SvRaidDensClient.type() == null) return;
        gaveUp = true;
        outIn = mc.level;
        phase = Phase.RUN;
        phaseAt = System.nanoTime();
        RaidDenPlus.LOGGER.debug("Leaving the raid: fading to white");
    }

    /** Run's white is up or coming, so the raid's theme isn't held past its battle (SvRaidFxClient.raidMusicHeld). */
    public static boolean givingUp() {
        return gaveUp;
    }

    /** The server refused the Run (another player is in the raid, or it's over): the white fades and the theme comes back. */
    private static void runRefused() {
        if (!gaveUp || phase != Phase.WHITE) return;
        gaveUp = false;
        phase = Phase.FADE;
        phaseAt = System.nanoTime();
        if (CobblemonClient.INSTANCE.getBattle() != null && SvRaidDensClient.type() != null) RaidMusic.resume(SvRaidIntroClient.music());
        RaidDenPlus.LOGGER.debug("Leaving the raid refused by the server");
    }

    /** Out of time: the line about it is up, or about to be. */
    static boolean lost() {
        return line != null;
    }

    private static void outOfTime(Minecraft mc) {
        if ((phase == Phase.WAIT || phase == Phase.TALK || phase == Phase.FLASH) && mc.level != outIn) {
            // already sent back (the den's wait ran out, or it closed): no white for a world that has already changed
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
                boolean clear = CobblemonClient.INSTANCE.getBattle() == null && !BattleTransition.covering() && !(mc.screen instanceof BattleGUI);
                if (!clear && seconds(phaseAt) < TALK_WAIT) return;
                talk = TalkScreen.local(-1, Component.empty(), line == null ? Component.empty() : line, List.of(), row -> read());
                mc.setScreen(talk);
                phase = Phase.TALK;
                phaseAt = System.nanoTime();
                RaidDenPlus.LOGGER.debug("Raid out of time line shown{}", clear ? "" : " (the battle screen was still up after " + TALK_WAIT + " s)");
            }
            case TALK -> {
                if (mc.screen != talk) read();
            }
            case FLASH -> {
                // the blast (SvRaidFxClient.lose, ej_raid_lose01) ends on its own white (frames 260 to 310)
                double white = SvRaidFxClient.loseWhite();
                if (white >= 0 && white < 1 && seconds(phaseAt) < 8) return;
                sentFrom = mc.level;
                PacketDistributor.sendToServer(new SvRaidTimer.Home());
                phase = Phase.WHITE;
                phaseAt = System.nanoTime();
                settleAt = 0;
                RaidDenPlus.LOGGER.debug("Raid out of time: full white, asked the server to send the player back");
            }
            case RUN -> {
                if (mc.level != outIn) {
                    // out of the den already (it closed in that moment): nothing to ask for
                    phase = Phase.FADE;
                    phaseAt = System.nanoTime();
                    return;
                }
                if (seconds(phaseAt) < RUN_IN) return;
                // full white: stop the theme (RaidMusic only tracks it for the battle's first seconds, so end Cobblemon's too)
                RaidMusic.stop();
                BattleMusicController.INSTANCE.endMusic();
                sentFrom = mc.level;
                PacketDistributor.sendToServer(new SvRaidTimer.Run());
                timer = null;
                phase = Phase.WHITE;
                phaseAt = System.nanoTime();
                settleAt = 0;
                RaidDenPlus.LOGGER.debug("Leaving the raid: full white, asked the server");
            }
            case WHITE -> {
                boolean home = mc.level != sentFrom && !(mc.screen instanceof LevelLoadingScreen) && !(mc.screen instanceof ReceivingLevelScreen);
                if (home && settleAt == 0) settleAt = System.nanoTime();
                boolean done = home && seconds(settleAt) >= SETTLE;
                if (!done && seconds(phaseAt) < WHITE_WAIT) return;
                phase = Phase.FADE;
                phaseAt = System.nanoTime();
                RaidDenPlus.LOGGER.debug("{}: {}, fading the white", gaveUp ? "Leaving the raid" : "Raid out of time", done ? "back" : "still not moved after " + WHITE_WAIT + " s");
            }
            case FADE -> {
                if (seconds(phaseAt) < FADE) return;
                phase = Phase.IDLE;
                gaveUp = false;
                line = null;
            }
        }
    }

    /** The line was clicked through or closed: start the blast and its white. */
    private static void read() {
        if (phase != Phase.TALK) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen == talk) mc.setScreen(null);
        talk = null;
        phase = Phase.FLASH;
        SvRaidFxClient.lose();   // blown out of the cavern, ending on white
        phaseAt = System.nanoTime();
        RaidDenPlus.LOGGER.debug("Raid out of time line read");
    }

    /** The out of time white, over everything (battle.mixin.GuiTransitionMixin). */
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
        graphics.flush();   // over everything drawn before (the caller draws it in front, at z 700)
        graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), colour);
    }

    private static double ease(double x) {
        x = Math.clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }

    // ---- the boss bar and the timer ----

    /** A Max raid's storm, 0 to 1 (MaxStorm). */
    static float storm() {
        SvRaidHud.Timer now = timer;
        return now == null || now.max() <= 0 ? 0 : Mth.clamp(1 - display, 0f, 1f);
    }

    /** Ticks left now: the server's last value, counted down since (not while the game is paused). */
    private static double predicted() {
        SvRaidHud.Timer now = timer;
        if (now == null) return 0;
        if (SvRaidDensClient.max()) return now.left();   // the storm: turns, not time
        return Math.max(0, now.left() - Math.min(ranTicks, SvRaidHud.SYNC * 3));
    }

    private static int lerp(int a, int b, float t) {
        int r = Math.round((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * t);
        int g = Math.round((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * t);
        int bl = Math.round((a & 255) + ((b & 255) - (a & 255)) * t);
        return r << 16 | g << 8 | bl;
    }

    private static int shade(int rgb, float k) {
        return Math.min(255, Math.round((rgb >> 16 & 255) * k)) << 16 | Math.min(255, Math.round((rgb >> 8 & 255) * k)) << 8
                | Math.min(255, Math.round((rgb & 255) * k));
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
        boolean between = betweenBattles(), show = now != null && now.max() > 0 && inDen && (battle || now.reviving() || between);
        visibility = Mth.clamp(visibility + (show ? dt : -dt) * FADE_SPEED, 0f, 1f);
        bossVisibility = Mth.clamp(bossVisibility + (boss != null && (boss.shown() && battle || between) && inDen ? dt : -dt) * FADE_SPEED, 0f, 1f);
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
            if (trailWait <= 0 && hpTrail > hpShown) hpTrail = Math.max(hpShown, hpTrail - Math.max(MIN_SPEED, (hpTrail - hpShown) * EASE_RATE) * dt);
            flash = Math.max(0, flash - dt / FLASH_TIME);
        }
        if (!(mc.options.hideGui || SvRaidFxClient.hidesHud())) SvRaidAlliesClient.draw(g, visibility);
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
            // the name over the bar in plain white, as in the game (T_name_00)
            Component name = Component.translatable(boss.name());
            g.drawString(font, name, Math.round(centre - font.width(name) / 2f), HP_TOP - 11, withAlpha(a, TEXT), true);
            // the glow behind (btl_app_raid_glow_00), the navy slot, the red trail, the gauge, a hit's white flash, then the
            // crystal glass over it all (W_grass_00: lit along the top, with cut facets at both ends). The fills between the
            // blits go out as one batch each, as every lone fill or blit is its own draw.
            BufferBuilder glow = RaidGui.begin();
            for (int r = 0; r < 22; r++) sliced(g, glow, GLOW_W, 22, GLOW_END, left - 7, HP_TOP - 6 + r, r, 0, width + GLOW_W - TEX_W);
            RaidGui.draw(glow, GLOW_TEX, withAlpha(a, 0xFFFFFF));
            int[] low = boss.hp() <= 0.2f ? HP_RED : boss.hp() <= 0.5f ? HP_YELLOW : HP_GREEN;
            g.drawManaged(() -> {
                rounded(g, left, HP_TOP, width, HP_HEIGHT, withAlpha(a, NAVY));
                gauge(g, left, HP_TOP, width, HP_HEIGHT, hpTrail, TRAIL, TRAIL, a);
                gauge(g, left, HP_TOP, width, HP_HEIGHT, hpShown, low[0], low[1], a);
                if (flash > 0) rounded(g, left, HP_TOP, width, HP_HEIGHT, withAlpha(a * flash * 0.7f, 0xFFFFFF));
            });
            roundedBlit(g, GLASS_TEX, left, HP_TOP, width, HP_HEIGHT, withAlpha(a, 0xFFFFFF));
            // a 5 star raid's Tera shield over the bar
            SvRaidShieldClient.draw(g, left, HP_TOP, width, HP_HEIGHT, hpShown, insets(HP_HEIGHT), a);
        }
        if (max && now != null && visibility >= MIN_ALPHA) {
            // a Max raid: the boss's stat changes go right under its HP bar
            stages(g, font, now, boss != null && bossVisibility >= MIN_ALPHA ? boss.status() : "", centre, 182, timerTop, Math.round(visibility * 255f) << 24);
            return;
        }
        if (now != null && now.max() > 0 && visibility >= MIN_ALPHA) {
            float a = visibility;
            // the timer (gauge_hp_raid_00): its navy slot at 75%, the red-orange to amber gauge, the rim over it, then the small
            // clock inside its left end
            int tLeft = (g.guiWidth() - TIMER_W) / 2, top = timerTop;
            g.drawManaged(() -> {
                rounded(g, tLeft, top, TIMER_W, TIMER_HEIGHT, withAlpha(a * 0.75f, NAVY));
                gauge(g, tLeft, top, TIMER_W, TIMER_HEIGHT, display, TIME_LEFT, TIME_RIGHT, a);
            });
            roundedBlit(g, RIM_TEX, tLeft, timerTop, TIMER_W, TIMER_HEIGHT, withAlpha(a, 0xFFFFFF));
            g.drawManaged(() -> {
                for (int r = 0; r < CLOCK_SMALL.length; r++) {
                    for (int c = 0; c < CLOCK_SMALL[r].length(); c++) {
                        int x = tLeft + CLOCK_PAD + c, y = top + CLOCK_PAD + r;
                        if (CLOCK_SMALL[r].charAt(c) == '#') g.fill(x, y, x + 1, y + 1, withAlpha(a, 0xFFFFFF));
                    }
                }
            });
            stages(g, font, now, boss != null && bossVisibility >= MIN_ALPHA ? boss.status() : "", centre, 182,
                    timerTop + TIMER_HEIGHT + BOX_GAP, Math.round(a * 255f) << 24);
        }
    }

    /** Sword's Max Raid boss gauge, from its battle_genm_00 layout at 1920x1080 scaled to the screen: the name (T_bossName_00),
     *  the HP gauge (battle_gauge_hp_boss_00, 576 x 12, slanted like battle_daiGauge_01) with a grey slot at 63% (P_bg_00
     *  0x464646, alpha 0xA0), the red trail (P_body_01 0xC30000) and a gauge that is green 0x00DC00, yellow 0xFFBE00 at half and
     *  red 0xFF4A4A at a fifth (its color_* animations), and the barrier pieces under it (battle_gauge_kabe_00,
     *  SvRaidShieldClient.swordBarrier). Returns the GUI line under it all, for the stat boxes. */
    private static int maxBar(GuiGraphics g, Font font, SvRaidHud.Boss boss, float a) {
        // the bar and barrier are drawn in window pixels for a sharper edge; the name in GUI pixels
        Component name = Component.translatable(boss.name());
        // same spacing as the Tera raid bars: the name at HP_TOP - 11, the bar at HP_TOP, the barrier at HP_TOP + TIMER_BELOW
        g.drawString(font, name, Math.round(g.guiWidth() / 2f - font.width(name) / 2f), HP_TOP - 11, withAlpha(a, TEXT), true);
        float s = Math.max(1f, Minecraft.getInstance().getWindow().getWidth() / (float) Math.max(1, g.guiWidth()));
        int pw = Math.round(g.guiWidth() * s), ph = Math.round(g.guiHeight() * s);
        double k = ph / 1080.0;
        int w = (int) Math.round(576 * k), h = Math.max(3, (int) Math.round(12 * k));
        int x = (pw - w) / 2, y = Math.round(HP_TOP * s);
        int slant = Math.max(1, (int) Math.round(6 * k));
        float hp = boss.hp();
        int body = hp <= 0.2f ? 0xFF4A4A : hp <= 0.5f ? 0xFFBE00 : 0x00DC00;
        int pieceH = Math.max(3, (int) Math.round(16 * k));
        int cy = Math.round((HP_TOP + TIMER_BELOW) * s) + pieceH / 2;
        int[] barrier = new int[1];
        g.pose().pushPose();
        g.pose().scale(1 / s, 1 / s, 1);
        // all fills, so one batch
        g.drawManaged(() -> {
            slanted(g, x, y, w, h, slant, 1f, withAlpha(a * 0xA0 / 255f, 0x464646));
            slanted(g, x, y, w, h, slant, hpTrail, withAlpha(a, 0xC30000));
            slanted(g, x, y, w, h, slant, hpShown, withAlpha(a, body));
            if (flash > 0) slanted(g, x, y, w, h, slant, hpShown, withAlpha(a * flash * 0.7f, 0xFFFFFF));
            barrier[0] = SvRaidShieldClient.swordBarrier(g, pw / 2, cy, k, a);
        });
        int under = barrier[0];
        g.pose().popPose();
        // no barrier: the stat boxes go in the Tera raid's timer row
        if (under == cy) return HP_TOP + TIMER_BELOW;
        return (int) Math.ceil(Math.max(y + h, under) / s) + BOX_GAP;
    }

    /** A slanted bar (both ends cut "/", like Sword's gauges) w by h at (x, y), filled to fill of its width from the left. */
    static void slanted(GuiGraphics g, int x, int y, int w, int h, int slant, float fill, int colour) {
        int end = Math.round(Mth.clamp(fill, 0f, 1f) * (w - slant));
        if (end <= 0) return;
        for (int r = 0; r < h; r++) {
            int off = h <= 1 ? 0 : Math.round((h - 1 - r) * slant / (float) (h - 1));
            g.fill(x + off, y + r, x + off + end, y + r + 1, colour);
        }
    }

    /** A gauge filled to fill (0..1) of the bar, its colour running left to right across the bar's whole width like the game's
     *  vertex colours (flat top to bottom; the glass over it gives the shine). */
    private static void gauge(GuiGraphics g, int x, int y, int w, int h, float fill, int left, int right, float a) {
        int filled = Math.round(Mth.clamp(fill, 0f, 1f) * w);
        if (fill > 0) filled = Math.max(filled, 1);
        int[] inset = insets(h);
        // neighbouring columns of the same height and colour go out as one fill
        int runFrom = 0, runTop = 0, runColour = 0;
        for (int c = 0; c <= filled; c++) {
            int top = 0, colour = 0;
            if (c < filled) {
                // the column cut to the bar's round ends, so a short fill never pokes past the curve
                int from = c < w / 2 ? c : w - 1 - c;
                while (top < h / 2 && inset[top] > from) top++;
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

    /** Each row's first pixel inside the bar's round ends (a quarter circle of CORNER, at most half the height). Worked out once
     *  per height and shared, so don't change the array. */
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
            double yy = y + 0.5, cy = Math.clamp(yy, r, h - r);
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

    /** A bar-shaped fill with round ends. */
    private static void rounded(GuiGraphics g, int x, int y, int w, int h, int colour) {
        int[] inset = insets(h);
        for (int r = 0; r < h; r++) g.fill(x + inset[r], y + r, x + w - inset[r], y + r + 1, colour);
    }

    /** A bar texture (TEX_W x h) drawn w wide, cut to round ends. */
    private static void roundedBlit(GuiGraphics g, ResourceLocation texture, int x, int y, int w, int h, int colour) {
        int[] inset = insets(h);
        BufferBuilder quads = RaidGui.begin();
        for (int r = 0; r < h; r++) sliced(g, quads, TEX_W, h, TEX_END, x, y + r, r, inset[r], w);
        RaidGui.draw(quads, texture, colour);
    }

    /** Row r of a texture texW x texH added to a RaidGui batch, w wide at (x, y), skipping cut pixels at both ends: its first and
     *  last end columns 1:1, its even middle (column end) stretched between them. */
    private static void sliced(GuiGraphics g, BufferBuilder quads, int texW, int texH, int end, int x, int y, int r, int cut, int w) {
        int a = Math.min(end, w / 2);
        if (a > cut) RaidGui.add(g, quads, x + cut, y, cut, r, a - cut, 1, texW, texH);
        if (w - 2 * a > 0) RaidGui.add(g, quads, x + a, y, end, r, w - 2 * a, 1, 1, 1, texW, texH);
        int b0 = w - a, b1 = w - cut;
        if (b1 > b0) RaidGui.add(g, quads, x + b0, y, texW - a, r, b1 - b0, 1, texW, texH);
    }

    /** The boss's major status and stat stages under the timer, in boxes with Mega Showdown's stat labels. */
    private static void stages(GuiGraphics g, Font font, SvRaidHud.Timer now, String status, float centre, int room, int y, int alpha) {
        List<Component> boxes = new ArrayList<>();
        // the major status first (the game's L_sick_text_00 under the bars), with Cobblemon's short label
        if (!status.isEmpty()) {
            boxes.add(Component.translatableWithFallback("cobblemon.ui.status." + status, status.toUpperCase(Locale.ROOT)).setStyle(LARGE));
        }
        for (int i = 0; i < STATS.length; i++) {
            Integer stage = now.stages().get(STATS[i]);
            if (stage == null || stage == 0) continue;
            Component label = Component.translatableWithFallback("gui.battle.mega_showdown.stat." + STATS[i], STAT_LABELS[i]);
            MutableComponent text = Component.translatableWithFallback("gui.battle.mega_showdown.stat", "%s %s", label,
                    stage > 0 ? "+" + stage : String.valueOf(stage));
            boxes.add(text.setStyle(LARGE));
        }
        int from = 0;
        while (from < boxes.size()) {
            int to = from, rowWidth = 1;
            while (to < boxes.size() && (to == from || rowWidth + boxWidth(font, boxes.get(to)) - 1 <= room)) {
                rowWidth += boxWidth(font, boxes.get(to)) - 1;
                to++;
            }
            int x = Math.round(centre - rowWidth / 2f);
            for (int i = from; i < to; i++) x += box(g, boxes.get(i), x, y, alpha);
            from = to;
            y += BOX_HEIGHT - 1;
        }
    }

    private static int boxWidth(Font font, Component text) {
        return font.width(text) + 5;
    }

    /** One of Mega Showdown's stat change boxes (its own StatChangeRenderer drawing, faded by alpha); returns the step to the next box. */
    private static int box(GuiGraphics g, Component text, int x, int y, int alpha) {
        g.setColor(1f, 1f, 1f, (alpha >>> 24) / 255f);
        int step = StatBoxInvoker.raid_den_plus$renderBorderedText(g, x, y, text);
        g.setColor(1f, 1f, 1f, 1f);
        return step;
    }
}
