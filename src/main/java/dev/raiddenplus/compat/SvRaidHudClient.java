package dev.raiddenplus.compat;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.CobblemonResources;
import com.cobblemon.mod.common.client.gui.battle.BattleGUI;
import com.cobblemon.mod.common.client.sound.BattleMusicController;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.necro.raid.dens.common.util.IRaidAccessor;
import dev.raiddenplus.LeftWorld;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battle.BattleTransition;
import dev.raiddenplus.battle.RaidMusic;
import dev.raiddenplus.battleextras.BattleExtrasLayout;
import dev.raiddenplus.compat.mixin.StatBoxInvoker;
import dev.raiddenplus.dialogue.DialogueScreen;
import dev.raiddenplus.megafight.MegaArena;
import dev.raiddenplus.megafight.MegaDuelClient;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.util.*;
import java.util.function.IntUnaryOperator;

import static dev.raiddenplus.compat.SvRaidFxRenderer.ease;

public final class SvRaidHudClient {
    private static final int BAR_TEXTURE_WIDTH = 120;

    private static final int GLOW_WIDTH = 134;
    private static final int GLOW_HEIGHT = 22;
    private static final int GLOW_END_WIDTH = 10;

    private static final int BAR_END_WIDTH = 12;

    private static final int HP_BAR_WIDTH = BAR_TEXTURE_WIDTH * 5 / 4;
    private static final int HP_TOP = 16;
    private static final int HP_HEIGHT = 9;

    private static final int TIMER_HEIGHT = 7;
    private static final int TIMER_TOP = HP_TOP + 14;
    private static final int[] HP_ROW_INSETS = {1, 0, 0, 0, 0, 0, 0, 0, 1};
    private static final int[] TIMER_ROW_INSETS = {1, 0, 0, 0, 0, 0, 1};
    private static final ResourceLocation GLASS_TEXTURE = RaidDenPlus.id("textures/gui/sv_raid/hp_glass.png");
    private static final ResourceLocation RIM_TEXTURE = RaidDenPlus.id("textures/gui/sv_raid/timer_rim.png");
    private static final ResourceLocation GLOW_TEXTURE = RaidDenPlus.id("textures/gui/sv_raid/glow.png");

    private static final int WHITE = 0xFFFFFF;
    private static final int NAVY = 0x182840;
    private static final int TRAIL_COLOUR = 0xCC3737;
    private static final int TIMER_LEFT_COLOUR = 0xFF3000;
    private static final int TIMER_RIGHT_COLOUR = 0xFFBC00;

    private static final int[][] HP_COLOURS = {{0xE0302A, 0xFF5A3C}, {0xE0A818, 0xFFD43A}, {0x3DE03D, 0x46FF65}};
    private static final int[] MAX_RAID_HP_COLOURS = {0xFF4A4A, 0xFFBE00, 0x00DC00};
    private static final float FLASH_SECONDS = 0.3f;
    private static final float TRAIL_WAIT_SECONDS = 0.45f;

    private static final float MIN_SPEED = 0.15f;
    private static final float EASE_RATE = 2.5f;
    private static final float FADE_SPEED = 4f;
    private static final float MIN_ALPHA = 0.05f;

    private static final int BOX_HEIGHT = 11;
    private static final int BOX_GAP = 3;
    private static final int MAX_BOX_ROW_WIDTH = 182;

    private static final String[] CLOCK_PIXELS = {".###.", "#.#.#", "#.###", "#...#", ".###."};
    private static final String[] STATS = {"atk", "def", "spa", "spd", "spe", "accuracy", "evasion"};
    private static final String[] STAT_LABELS = {"ATK", "DEF", "SPA", "SPD", "SPE", "ACC", "EVA"};
    private static final Style LARGE_FONT = Style.EMPTY.withFont(CobblemonResources.INSTANCE.getDEFAULT_LARGE()).withBold(true);

    private static final double GIVE_UP_FADE_SECONDS = 0.3;
    private static final double HOME_WAIT_SECONDS = 0.35;
    private static final double MAX_WHITE_SECONDS = 8;
    private static final double FADE_SECONDS = 0.8;
    private static final double MAX_TALK_WAIT_SECONDS = 6;
    private static final double TIMER_STALE_SECONDS = 3;
    private static final double BATTLE_OVER_SECONDS = 1.5;
    private static final double REVIVED_SECONDS = 8;
    public static final ResourceLocation INACTIVE_CRYSTAL = ResourceLocation.fromNamespaceAndPath("cobblemonraiddens",
            "textures/block/raid_crystal_block.png");

    private enum Phase {
        IDLE, WAIT, TALK, FLASH, RUN, WHITE, FADE
    }

    private static @Nullable SvRaidHud.Timer timer;
    private static @Nullable SvRaidHud.Boss bossBar;
    private static long timerReceivedAt;
    private static long lastFrameAt;
    private static long battleSeenAt;
    private static long revivingSeenAt;
    private static double ticksSinceTimer;
    private static float timeShown = 1f;
    private static float visibility;
    private static float bossVisibility;
    private static float hpShown = 1f;
    private static float hpTrail = 1f;
    private static float trailWaitLeft;
    private static float flash;
    private static int statBoxesBottom;

    private static @Nullable ResourceLocation clearedDimension;
    private static final Set<BlockPos> CLEARED_CRYSTALS = new HashSet<>();

    private static Phase phase = Phase.IDLE;
    private static long phaseStartedAt;
    private static long homeSince;
    private static @Nullable Component lossMessage;
    private static @Nullable DialogueScreen lossScreen;
    private static WeakReference<ClientLevel> levelBeingLeft = new WeakReference<>(null);
    private static WeakReference<ClientLevel> levelLostIn = new WeakReference<>(null);
    private static boolean gaveUp;

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(SvRaidHud.Timer.TYPE, (payload, context) -> {
            if (payload.maxTicks() <= 0) {
                if (timer != null && phase == Phase.IDLE && SvRaidIntroClient.shouldKeepTheme()) RaidMusic.stop();
                timer = null;
                return;
            }
            if (timer != null && payload.reviving() != timer.reviving()) {
                SvRaidIntroClient.playRaidSound(payload.reviving() ? "raid_pokemon_faint_return" : "raid_pokemon_resend");
            }
            timer = payload;
            timerReceivedAt = System.nanoTime();
            ticksSinceTimer = 0;
        });

        ClientPlayNetworking.registerGlobalReceiver(SvRaidHud.Boss.TYPE, (payload, context) -> {
            SvRaidHud.Boss last = bossBar;
            if (!payload.visible()) {
                if (last != null) bossBar = new SvRaidHud.Boss(last.name(), last.level(), last.healthShare(), last.status(), false);
                return;
            }
            if (last == null || !last.visible() && bossVisibility <= 0f) {
                hpShown = hpTrail = Mth.clamp(payload.healthShare(), 0f, 1f);
            } else if (payload.healthShare() < last.healthShare() - 1e-4f) {
                flash = 1f;
                trailWaitLeft = TRAIL_WAIT_SECONDS;
            }
            bossBar = payload;
        });

        ClientPlayNetworking.registerGlobalReceiver(SvRaidHud.Cleared.TYPE, (payload, context) -> {
            clearedDimension = payload.dimension();
            CLEARED_CRYSTALS.clear();
            CLEARED_CRYSTALS.addAll(payload.crystals());
        });
        ClientPlayNetworking.registerGlobalReceiver(SvRaidTimer.OutOfTime.TYPE, (payload, context) -> {
            Minecraft mc = Minecraft.getInstance();
            if (SvRaidDensClient.isMax() && mc.player != null) {
                lossMessage = Component.translatable("raid_den_plus.max_raid.blown_out",
                    mc.player.getName());
            } else {
                lossMessage = Component.translatable(SvRaidTimer.OUT_OF_TIME_KEY, payload.boss());
            }
            RaidMusic.stop();
            SvRaidFxClient.playGameOver(payload.bossId(), new Vec3(payload.x(), payload.y(), payload.z()), payload.boss());
            levelLostIn = new WeakReference<>(mc.level);
            gaveUp = false;
            startPhase(Phase.WAIT);
            timer = null;
        });

        ClientPlayNetworking.registerGlobalReceiver(SvRaidTimer.RunAnswer.TYPE, (payload, context) -> {
            if (payload.accepted()) giveUp();
            else cancelGiveUp();
        });
        RaidKeptBattle.register();
        RaidMaxCheerClient.register();
        SvRaidAlliesClient.register();
        ClientTickEvents.END_CLIENT_TICK.register(SvRaidHudClient::tick);
        LeftWorld.onLeave(() -> {
            timer = null;
            bossBar = null;
            visibility = bossVisibility = 0;
            CLEARED_CRYSTALS.clear();
            clearedDimension = null;
            phase = Phase.IDLE;
            gaveUp = false;
            lossScreen = null;
        });
        HudRenderCallback.EVENT.register(SvRaidHudClient::render);
    }

    private static double secondsSince(long startedAt) { return (System.nanoTime() - startedAt) / 1e9; }

    private static void startPhase(Phase next) {
        phase = next;
        phaseStartedAt = System.nanoTime();
    }

    public static boolean isCleared(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        return clearedDimension != null && mc.level != null && mc.level.dimension().location().equals(clearedDimension)
                && CLEARED_CRYSTALS.contains(pos);
    }

    public static boolean isGrey(BlockEntity crystal) {
        return isCleared(crystal.getBlockPos()) && !StandardDens.isStandard(crystal);
    }

    public static boolean hidesBossTile() {
        SvRaidHud.Boss boss = bossBar;
        return MegaDuelClient.isBarShown() || boss != null && boss.visible() && CobblemonClient.INSTANCE.getBattle() != null
                && SvRaidDensClient.getDenType() != null;
    }

    public static boolean hidesRaidBox() {
        return SvRaidDensClient.getDenType() != null || SvRaidHandoff.shouldHideRaidUi()
                || MegaArena.isInArena(Minecraft.getInstance().level);
    }

    public static boolean isBetweenBattles() {
        if (battleSeenAt == 0 || timer == null || phase != Phase.IDLE || gaveUp || SvRaidDensClient.getDenType() == null
                || RaidKeptBattle.getLiveBattle() != null || SvRaidFxClient.shouldHoldToasts() || bossBar != null
                && bossBar.healthShare() <= 0) {
            return false;
        }
        return timer.reviving() || secondsSince(battleSeenAt) < BATTLE_OVER_SECONDS
                || revivingSeenAt != 0 && secondsSince(revivingSeenAt) < REVIVED_SECONDS;
    }

    static @Nullable String getKeptBattleEnd() {
        if (MegaDuelClient.isActive() || isBetweenBattles() || gaveUp && SvRaidDensClient.getDenType() != null) return null;
        return "";
    }

    private static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null) return;
        if (SvRaidDensClient.getDenType() == null) {
            battleSeenAt = revivingSeenAt = 0;
        } else if (RaidKeptBattle.getLiveBattle() != null) {
            battleSeenAt = System.nanoTime();
            revivingSeenAt = 0;
        } else if (timer != null && timer.reviving()) revivingSeenAt = System.nanoTime();
        if (SvRaidDensClient.getDenType() != null || MegaDuelClient.isActive()) {
            for (PokemonEntity pokemon : mc.level.getEntitiesOfClass(PokemonEntity.class,
                    new AABB(mc.player.blockPosition()).inflate(64))) {
                if (pokemon instanceof IRaidAccessor raid) raid.crd_setShouldRenderHpBar(false);
            }
        }
        if (timer != null && secondsSince(timerReceivedAt) > TIMER_STALE_SECONDS) timer = null;
        tickLoss(mc);
    }

    public static void giveUp() {
        Minecraft mc = Minecraft.getInstance();
        if (phase != Phase.IDLE || mc.level == null || SvRaidDensClient.getDenType() == null && !MegaDuelClient.isActive()) return;
        gaveUp = true;
        levelLostIn = new WeakReference<>(mc.level);
        startPhase(Phase.RUN);
    }

    public static boolean isGivingUp() { return gaveUp; }

    private static void cancelGiveUp() {
        if (!gaveUp || phase != Phase.WHITE) return;
        gaveUp = false;
        startPhase(Phase.FADE);
        if (CobblemonClient.INSTANCE.getBattle() != null && SvRaidDensClient.getDenType() != null) {
            RaidMusic.resume(SvRaidIntroClient.getMusic());
        }
    }

    static boolean hasLost() { return lossMessage != null; }

    private static void tickLoss(Minecraft mc) {
        if ((phase == Phase.WAIT || phase == Phase.TALK || phase == Phase.FLASH) && mc.level != levelLostIn.get()) {
            if (lossScreen != null && mc.screen == lossScreen) mc.setScreen(null);
            lossScreen = null;
            phase = Phase.IDLE;
            return;
        }

        switch (phase) {
            case WAIT -> {
                boolean isBattleGone = CobblemonClient.INSTANCE.getBattle() == null && !BattleTransition.isCovering()
                        && !(mc.screen instanceof BattleGUI);
                if (!isBattleGone && secondsSince(phaseStartedAt) < MAX_TALK_WAIT_SECONDS) return;
                lossScreen = DialogueScreen.create(-1, Component.empty(), lossMessage == null ? Component.empty() : lossMessage, List.of(),
                        row -> closeLossScreen());
                mc.setScreen(lossScreen);
                startPhase(Phase.TALK);
            }
            case TALK -> {
                if (mc.screen != lossScreen) closeLossScreen();
            }
            case FLASH -> {
                double white = SvRaidFxClient.getLoseWhiteness();
                if (white < 0 || white >= 1 || secondsSince(phaseStartedAt) >= 8) leaveRaid(mc, new SvRaidTimer.HomePacket());
            }
            case RUN -> {
                if (mc.level != levelLostIn.get()) {
                    startPhase(Phase.FADE);
                } else if (secondsSince(phaseStartedAt) >= GIVE_UP_FADE_SECONDS) {
                    RaidMusic.stop();
                    BattleMusicController.INSTANCE.endMusic();
                    leaveRaid(mc, new SvRaidTimer.RunPacket());
                    timer = null;
                }
            }
            case WHITE -> {
                boolean isHome = mc.level != levelBeingLeft.get() && !(mc.screen instanceof LevelLoadingScreen)
                        && !(mc.screen instanceof ReceivingLevelScreen);
                if (isHome && homeSince == 0) homeSince = System.nanoTime();
                if (isHome && secondsSince(homeSince) >= HOME_WAIT_SECONDS || secondsSince(phaseStartedAt) >= MAX_WHITE_SECONDS) {
                    startPhase(Phase.FADE);
                }
            }
            case FADE -> {
                if (secondsSince(phaseStartedAt) < FADE_SECONDS) return;
                phase = Phase.IDLE;
                gaveUp = false;
                lossMessage = null;
            }
        }
    }

    private static void leaveRaid(Minecraft mc, CustomPacketPayload packet) {
        levelBeingLeft = new WeakReference<>(mc.level);
        ClientPlayNetworking.send(packet);
        startPhase(Phase.WHITE);
        homeSince = 0;
    }

    private static void closeLossScreen() {
        if (phase != Phase.TALK) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen == lossScreen) mc.setScreen(null);
        lossScreen = null;
        phase = Phase.FLASH;
        SvRaidFxClient.playLose();
        phaseStartedAt = System.nanoTime();
    }

    public static void drawWhiteScreen(GuiGraphics graphics) {
        double white = switch (phase) {
            // getLoseWhiteness() goes to -1 once the scene is over but the screen is still fully white then
            case FLASH -> Math.abs(SvRaidFxClient.getLoseWhiteness());
            case RUN -> ease(secondsSince(phaseStartedAt) / GIVE_UP_FADE_SECONDS);
            case WHITE -> 1;
            case FADE -> 1 - ease(secondsSince(phaseStartedAt) / FADE_SECONDS);
            default -> 0;
        };
        int alpha = Mth.clamp((int) Math.round(255 * white), 0, 255);
        if (alpha == 0) return;
        graphics.flush();
        graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), alpha << 24 | WHITE);
    }

    static float getStormStrength() {
        if (timer == null) return 0;
        return Mth.clamp(1 - timeShown, 0f, 1f);
    }

    private static int withAlpha(float a, int rgb) {
        return Mth.clamp(Math.round(a * 255f), 0, 255) << 24 | rgb;
    }

    static float moveTowards(float current, float target, float minSpeed, float rate, float seconds) {
        float gap = target - current;
        float step = Math.max(minSpeed, Math.abs(gap) * rate) * seconds;
        if (Math.abs(gap) <= step) return target;
        return current + Math.signum(gap) * step;
    }

    private static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft mc = Minecraft.getInstance();
        long now = System.nanoTime();
        double realFrameSeconds = 0;
        if (lastFrameAt != 0) realFrameSeconds = Math.min(0.25, (now - lastFrameAt) / 1e9);
        lastFrameAt = now;
        if (!mc.isPaused()) ticksSinceTimer += realFrameSeconds * 20;
        float frameSeconds = mc.isPaused() ? 0f : deltaTracker.getRealtimeDeltaTicks() / 20f;
        boolean isMaxRaid = SvRaidDensClient.isMax();
        boolean inBattle = CobblemonClient.INSTANCE.getBattle() != null;
        boolean inDen = SvRaidDensClient.getDenType() != null && phase == Phase.IDLE;
        boolean isBetween = isBetweenBattles();
        boolean showTimer = timer != null && inDen && (inBattle || timer.reviving() || isBetween);
        boolean showBoss = bossBar != null && inDen && (bossBar.visible() && inBattle || isBetween);
        visibility = Mth.clamp(visibility + (showTimer ? frameSeconds : -frameSeconds) * FADE_SPEED, 0f, 1f);
        bossVisibility = Mth.clamp(bossVisibility + (showBoss ? frameSeconds : -frameSeconds) * FADE_SPEED, 0f, 1f);
        // Max raids count turns and the server moves the timer for those
        if (timer != null) {
            double ticksLeft;
            if (isMaxRaid) ticksLeft = timer.ticksLeft();
            else ticksLeft = Math.max(0, timer.ticksLeft() - Math.min(ticksSinceTimer, SvRaidHud.TIMER_SYNC_TICKS * 3));
            timeShown = moveTowards(timeShown, Mth.clamp((float) (ticksLeft / timer.maxTicks()), 0f, 1f), MIN_SPEED, EASE_RATE,
                    frameSeconds);
        }

        if (bossBar != null) {
            hpShown = moveTowards(hpShown, Mth.clamp(bossBar.healthShare(), 0f, 1f), MIN_SPEED * 2, EASE_RATE * 3, frameSeconds);
            hpTrail = Math.max(hpTrail, hpShown);
            trailWaitLeft = Math.max(0, trailWaitLeft - frameSeconds);
            if (trailWaitLeft <= 0) hpTrail = moveTowards(hpTrail, hpShown, MIN_SPEED, EASE_RATE, frameSeconds);
            flash = Math.max(0, flash - frameSeconds / FLASH_SECONDS);
        }

        if (mc.options.hideGui || SvRaidFxClient.shouldHideHud()) return;
        SvRaidAlliesClient.draw(graphics, MegaDuelClient.isBarShown() ? 1f : visibility);
        RaidZaLogClient.draw(graphics, deltaTracker.getGameTimeDeltaPartialTick(false));

        int left = (graphics.guiWidth() - HP_BAR_WIDTH) / 2;
        float centre = left + HP_BAR_WIDTH / 2f;
        int boxesTop = TIMER_TOP;
        String status = "";
        if (bossBar != null && bossVisibility >= MIN_ALPHA) {
            status = bossBar.status();
            Component name = Component.translatable(bossBar.name());
            float nameCentre = isMaxRaid ? graphics.guiWidth() / 2f : centre;
            graphics.drawString(mc.font, name, Math.round(nameCentre - mc.font.width(name) / 2f), HP_TOP - 11,
                    withAlpha(bossVisibility, WHITE), true);
            int colour = 2;
            if (bossBar.healthShare() <= 0.2f) colour = 0;
            else if (bossBar.healthShare() <= 0.5f) colour = 1;
            if (isMaxRaid) boxesTop = drawMaxRaidHpBar(graphics, MAX_RAID_HP_COLOURS[colour], bossVisibility);
            else drawHpBar(graphics, left, HP_COLOURS[colour], bossVisibility);
        }

        if (timer == null || visibility < MIN_ALPHA) return;
        if (!isMaxRaid) {
            drawTimerBar(graphics, (graphics.guiWidth() - BAR_TEXTURE_WIDTH) / 2, visibility);
            boxesTop += TIMER_HEIGHT + BOX_GAP;
        }
        drawStatBoxes(graphics, timer.statStages(), status, centre, boxesTop, Math.round(visibility * 255f));
    }

    private static void drawHpBar(GuiGraphics graphics, int x, int[] colours, float a) {
        BufferBuilder glow = RaidGui.begin();
        for (int row = 0; row < GLOW_HEIGHT; row++) {
            addStretchedRow(graphics, glow, GLOW_WIDTH, GLOW_HEIGHT, GLOW_END_WIDTH, x - 7, HP_TOP - 6 + row, row, 0,
                    HP_BAR_WIDTH + GLOW_WIDTH - BAR_TEXTURE_WIDTH);
        }
        RaidGui.draw(glow, GLOW_TEXTURE, withAlpha(a, WHITE));
        graphics.drawManaged(() -> {
            fillRounded(graphics, x, HP_TOP, HP_BAR_WIDTH, HP_ROW_INSETS, withAlpha(a, NAVY));
            drawGauge(graphics, x, HP_TOP, HP_BAR_WIDTH, HP_HEIGHT, hpTrail, TRAIL_COLOUR, TRAIL_COLOUR, a);
            drawGauge(graphics, x, HP_TOP, HP_BAR_WIDTH, HP_HEIGHT, hpShown, colours[0], colours[1], a);
            if (flash > 0) fillRounded(graphics, x, HP_TOP, HP_BAR_WIDTH, HP_ROW_INSETS, withAlpha(a * flash * 0.7f, WHITE));
        });
        drawRoundedTexture(graphics, GLASS_TEXTURE, x, HP_TOP, HP_BAR_WIDTH, HP_ROW_INSETS, withAlpha(a, WHITE));
        SvRaidShieldClient.draw(graphics, x, HP_TOP, HP_BAR_WIDTH, HP_HEIGHT, hpShown, HP_ROW_INSETS, a);
    }

    private static void drawTimerBar(GuiGraphics graphics, int x, float a) {
        graphics.drawManaged(() -> {
            fillRounded(graphics, x, TIMER_TOP, BAR_TEXTURE_WIDTH, TIMER_ROW_INSETS, withAlpha(a * 0.75f, NAVY));
            drawGauge(graphics, x, TIMER_TOP, BAR_TEXTURE_WIDTH, TIMER_HEIGHT, timeShown, TIMER_LEFT_COLOUR, TIMER_RIGHT_COLOUR, a);
        });
        drawRoundedTexture(graphics, RIM_TEXTURE, x, TIMER_TOP, BAR_TEXTURE_WIDTH, TIMER_ROW_INSETS, withAlpha(a, WHITE));
        graphics.drawManaged(() -> {
            for (int row = 0; row < CLOCK_PIXELS.length; row++) {
                for (int column = 0; column < CLOCK_PIXELS[row].length(); column++) {
                    if (CLOCK_PIXELS[row].charAt(column) == '#') {
                        graphics.fill(x + 1 + column, TIMER_TOP + 1 + row, x + 2 + column, TIMER_TOP + 2 + row, withAlpha(a, WHITE));
                    }
                }
            }
        });
    }

    private static int drawMaxRaidHpBar(GuiGraphics graphics, int colour, float a) {
        float guiScale = Math.max(1f, Minecraft.getInstance().getWindow().getWidth() / (float) Math.max(1, graphics.guiWidth()));
        int screenWidth = Math.round(graphics.guiWidth() * guiScale);
        int screenHeight = Math.round(graphics.guiHeight() * guiScale);
        double screenScale = screenHeight / 1080.0;
        int barWidth = (int) Math.round(576 * screenScale);
        int barHeight = Math.max(3, (int) Math.round(12 * screenScale));
        int x = (screenWidth - barWidth) / 2, y = Math.round(HP_TOP * guiScale);
        int slant = Math.max(1, (int) Math.round(6 * screenScale));
        int barrierCentre = Math.round(TIMER_TOP * guiScale) + Math.max(3, (int) Math.round(16 * screenScale)) / 2;
        int[] barrierBottom = new int[1];
        graphics.pose().pushPose();
        graphics.pose().scale(1 / guiScale, 1 / guiScale, 1);
        graphics.drawManaged(() -> {
            drawSlanted(graphics, x, y, barWidth, barHeight, slant, 1f, withAlpha(a * 0xA0 / 255f, 0x464646));
            drawSlanted(graphics, x, y, barWidth, barHeight, slant, hpTrail, withAlpha(a, 0xC30000));
            drawSlanted(graphics, x, y, barWidth, barHeight, slant, hpShown, withAlpha(a, colour));
            if (flash > 0) drawSlanted(graphics, x, y, barWidth, barHeight, slant, hpShown, withAlpha(a * flash * 0.7f, WHITE));
            barrierBottom[0] = SvRaidShieldClient.drawSwordBarrier(graphics, screenWidth / 2, barrierCentre, screenScale, a);
        });

        graphics.pose().popPose();
        if (barrierBottom[0] == barrierCentre) return TIMER_TOP;
        return (int) Math.ceil(Math.max(y + barHeight, barrierBottom[0]) / guiScale) + BOX_GAP;
    }

    static void drawSlanted(GuiGraphics graphics, int x, int y, int width, int height, int slant, float fill, int colour) {
        int filledWidth = Math.round(Mth.clamp(fill, 0f, 1f) * (width - slant));
        if (filledWidth <= 0) return;
        for (int row = 0; row < height; row++) {
            int offset = 0;
            if (height > 1) offset = Math.round((height - 1 - row) * slant / (float) (height - 1));
            graphics.fill(x + offset, y + row, x + offset + filledWidth, y + row + 1, colour);
        }
    }

    private static void drawGauge(GuiGraphics graphics, int x, int y, int width, int height, float fill, int leftColour,
            int rightColour, float a) {
        int filledWidth = Math.round(Mth.clamp(fill, 0f, 1f) * width);
        if (fill > 0) filledWidth = Math.max(filledWidth, 1);
        IntUnaryOperator colour = column -> withAlpha(a, SvRaidFxRenderer.mixColours(leftColour, rightColour, column / (width - 1f)));
        IntUnaryOperator rowInset = column -> column == 0 || column == width - 1 ? 1 : 0;
        for (int firstColumn = 0, column = 1; column <= filledWidth; column++) {
            int inset = rowInset.applyAsInt(firstColumn);
            int rgb = colour.applyAsInt(firstColumn);
            if (column < filledWidth && rowInset.applyAsInt(column) == inset && colour.applyAsInt(column) == rgb) continue;
            graphics.fill(x + firstColumn, y + inset, x + column, y + height - inset, rgb);
            firstColumn = column;
        }
    }

    private static void fillRounded(GuiGraphics graphics, int x, int y, int width, int[] rowInsets, int colour) {
        for (int row = 0; row < rowInsets.length; row++) {
            graphics.fill(x + rowInsets[row], y + row, x + width - rowInsets[row], y + row + 1, colour);
        }
    }

    private static void drawRoundedTexture(GuiGraphics graphics, ResourceLocation texture, int x, int y, int width, int[] rowInsets,
            int colour) {
        BufferBuilder quads = RaidGui.begin();
        for (int row = 0; row < rowInsets.length; row++) {
            addStretchedRow(graphics, quads, BAR_TEXTURE_WIDTH, rowInsets.length, BAR_END_WIDTH, x, y + row, row, rowInsets[row], width);
        }
        RaidGui.draw(quads, texture, colour);
    }

    private static void addStretchedRow(GuiGraphics graphics, BufferBuilder quads, int textureWidth, int textureHeight, int endWidth, int x,
            int y, int row, int inset, int width) {
        RaidGui.addQuad(graphics, quads, x + inset, y, inset, row, endWidth - inset, 1, textureWidth, textureHeight);
        RaidGui.addQuad(graphics, quads, x + endWidth, y, endWidth, row, width - 2 * endWidth, 1, 1, textureWidth, textureHeight);
        RaidGui.addQuad(graphics, quads, x + width - endWidth, y, textureWidth - endWidth, row, endWidth - inset, 1, textureWidth,
                textureHeight);
    }

    public static int getStatBoxesBottom() { return statBoxesBottom; }

    public static void drawStatBoxes(GuiGraphics graphics, Map<String, Integer> stages, String status, int y) {
        drawStatBoxes(graphics, stages, status, graphics.guiWidth() / 2f, y, 255);
    }

    private static void drawStatBoxes(GuiGraphics graphics, Map<String, Integer> stages, String status, float centre, int y, int alpha) {
        List<Component> boxes = new ArrayList<>();
        if (!status.isEmpty()) {
            boxes.add(Component.translatableWithFallback("cobblemon.ui.status." + status, status.toUpperCase(Locale.ROOT))
                    .setStyle(LARGE_FONT));
        }

        for (int i = 0; i < STATS.length && !BattleExtrasLayout.showsBossStats(); i++) {
            int stage = stages.getOrDefault(STATS[i], 0);
            if (stage == 0) continue;
            Component label = Component.translatableWithFallback("gui.battle.mega_showdown.stat." + STATS[i], STAT_LABELS[i]);
            boxes.add(Component.translatableWithFallback("gui.battle.mega_showdown.stat", "%s %s", label, (stage > 0 ? "+" : "") + stage)
                    .setStyle(LARGE_FONT));
        }

        Font font = Minecraft.getInstance().font;
        for (int firstBox = 0, endBox; firstBox < boxes.size(); firstBox = endBox) {
            int rowWidth = 1;
            for (endBox = firstBox; endBox < boxes.size(); endBox++) {
                int boxWidth = font.width(boxes.get(endBox)) + 4;
                if (endBox > firstBox && rowWidth + boxWidth > MAX_BOX_ROW_WIDTH) break;
                rowWidth += boxWidth;
            }
            int x = Math.round(centre - rowWidth / 2f);
            for (Component box : boxes.subList(firstBox, endBox)) {
                graphics.setColor(1f, 1f, 1f, alpha / 255f);
                x += StatBoxInvoker.raid_den_plus$renderBorderedText(graphics, x, y, box);
                graphics.setColor(1f, 1f, 1f, 1f);
            }
            y += BOX_HEIGHT - 1;
        }
        statBoxesBottom = y;
    }
}
