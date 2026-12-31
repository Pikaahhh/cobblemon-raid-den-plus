package dev.raiddenplus.compat;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.battle.ClientBattle;
import com.cobblemon.mod.common.client.gui.battle.BattleGUI;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.necro.raid.dens.common.client.gui.screens.ClickHandler;
import dev.raiddenplus.LeftWorld;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.arena.ArenaCamera;
import dev.raiddenplus.battle.RaidMusic;
import dev.raiddenplus.battleanim.BattleAnims;
import dev.raiddenplus.battleanim.ModelParts;
import dev.raiddenplus.helper.HelperNpc;
import dev.raiddenplus.look.CutsceneFov;
import dev.raiddenplus.look.CutsceneHud;
import dev.raiddenplus.megafight.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.stream.Stream;

// Also does the camera for the battle once the intro is over
public final class SvRaidIntroClient {
    public record View(Vec3 position, float yaw, float pitch) {}
    public record Glow(ResourceLocation texture, int rgb, float[] outlineWidths, float[] layerStrengths) {}

    record Rig(Vec3 camera, Vec3 look) {}
    record FinalRig(Vec3 camera, Vec3 look, double lens, boolean canCreep) {}
    record Ally(Vec3 pos, double height, double width) {}

    // At 60 frames a second
    static final double BOSS_REVEAL_FRAME = 152;
    private static final double EYE_FRAME = 2;
    private static final double ROAR_FRAME = 332;
    static final double PULLED_BACK_FRAME = 341;
    private static final double LINE_SHOT_FRAME = 402;
    private static final double START_BATTLE_FRAME = 500;
    private static final double POKEMON_FRAME = 612;
    private static final double FINAL_SHOT_FRAME = 722;
    private static final double LANDED_FRAME = 740;
    private static final double TO_BATTLE_FRAME = 852;
    private static final double BOSS_RETURN_FRAME = 882;
    public static final int END_FRAME = 912;

    private static final int[][] CLOSE_UP_ORDERS = {{0, 0, 0, 0}, {1, 1, 0, 0}, {1, 1, 0, 2}, {3, 1, 0, 2}};
    private static final double[][] CLOSE_UP_FRAMES = {{612, 612, 612, 612}, {612, 612, 668, 668}, {612, 612, 648, 684},
            {612, 640, 668, 694}};
    private static final double[] CLOSE_UP_SIDES = {-1.0, -0.5, 0.5, 1.0};

    private static final double EYE_SHOT_DISTANCE = 2.1;
    private static final double CLOSE_UP_DISTANCE = 3.0;
    private static final double DROP_HEIGHT = 1.0;
    private static final double NORMAL_BOSS_HEIGHT = 1.5;
    private static final double LINE_SHOT_SCALE = 1.3;
    private static final double LINE_SHOT_HEIGHT_SCALE = 1.15;
    private static final double MIN_LINE_SHOT_DISTANCE = 3.9;
    private static final double SV_LINE_DISTANCE = 12.0;
    private static final double REVEAL_START_DISTANCE = 2.9;
    private static final double REVEAL_END_DISTANCE = 3.3;
    private static final double PULL_BACK_DISTANCE = 3.9;
    private static final double PULL_BACK_LOOK_HEIGHT = 1.02;
    private static final double CROWN_HEIGHT_SCALE = 1.6;
    // The camera moving along the line of trainers in the intro. A row every 5 frames, how far right and back, then where it faces
    private static final double[][] LINE_SHOT_PATH = {{2.488, 10.031, -0.715, 0.695}, {2.487, 10.028, -0.714, 0.696},
            {2.487, 10.026, -0.713, 0.697}, {2.486, 10.022, -0.712, 0.698}, {2.484, 10.017, -0.711, 0.699}, {2.483, 10.012, -0.71, 0.7},
            {2.481, 10.006, -0.708, 0.702}, {2.479, 9.999, -0.707, 0.704}, {2.477, 9.991, -0.705, 0.705}, {2.475, 9.982, -0.703, 0.707},
            {2.472, 9.973, -0.701, 0.709}, {2.469, 9.962, -0.698, 0.712}, {2.465, 9.95, -0.696, 0.714}, {2.462, 9.938, -0.693, 0.717},
            {2.457, 9.924, -0.69, 0.72}, {2.453, 9.91, -0.687, 0.723}, {2.448, 9.894, -0.684, 0.726}, {2.442, 9.877, -0.68, 0.729},
            {2.436, 9.859, -0.676, 0.733}, {2.429, 9.84, -0.672, 0.736}, {2.422, 9.82, -0.668, 0.74}, {2.413, 9.799, -0.663, 0.744},
            {2.405, 9.777, -0.658, 0.749}, {2.395, 9.753, -0.653, 0.753}, {2.385, 9.728, -0.648, 0.758}, {2.373, 9.702, -0.642, 0.763},
            {2.361, 9.675, -0.636, 0.768}, {2.348, 9.647, -0.629, 0.773}, {2.334, 9.617, -0.623, 0.779}, {2.318, 9.586, -0.615, 0.785},
            {2.259, 9.491, -0.595, 0.8}, {2.114, 9.273, -0.549, 0.832}, {1.892, 8.967, -0.482, 0.873}, {1.606, 8.606, -0.4, 0.913},
            {1.28, 8.214, -0.313, 0.947}, {0.954, 7.802, -0.229, 0.97}, {0.693, 7.364, -0.162, 0.984}, {0.504, 6.834, -0.11, 0.991},
            {0.337, 6.194, -0.068, 0.995}, {0.191, 5.502, -0.036, 0.996}, {0.077, 4.818, -0.014, 0.997}, {0.011, 4.201, -0.002, 0.997},
            {0, 3.697, 0, 0.997}};

    private static final double LOAD_TIMEOUT_SECONDS = 14;
    private static final double RENDER_TIMEOUT_SECONDS = 8;
    private static final int LOADED_TICKS_NEEDED = 10;
    private static final int CHUNK_RADIUS = 5;
    static final double FOLLOW_AFTER_SECONDS = 1;
    private static final double EASE_SECONDS = 0.8;
    static final double SETTLE_SECONDS = 1.5;

    public static final ResourceLocation MUSIC = RaidDenPlus.id("battle.sv_raid");
    public static final ResourceLocation MAX_MUSIC = RaidDenPlus.id("battle.max_raid");
    public static final ResourceLocation RESULT_MUSIC = RaidDenPlus.id("battle.sv_raid_result");
    public static final ResourceLocation MAX_GET_MUSIC = RaidDenPlus.id("battle.max_raid_get");
    public static final ResourceLocation MAX_WIN_MUSIC = RaidDenPlus.id("battle.max_raid_win");

    static @Nullable SvRaidIntro.Intro intro;
    private static long receivedAt;
    private static long startedAt = -1;
    private static long renderWaitSince = -1;
    private static int loadedTicks;
    private static boolean hasMaxOpening;
    private static final Set<String> SENT_STEPS = new HashSet<>();
    private static double lastTeamScan = -100;
    private static int @Nullable [] teamIds;
    static final Map<Integer, Double> ROCK_REACHES = new HashMap<>();
    private static @Nullable Screen heldScreen;
    private static @Nullable Screen pendingScreen;
    static Vec3 arcForward = new Vec3(0, 0, -1);
    static double arcScale = 14 / 12.0;
    static double extraDistance;
    private static long sceneChangedAt;
    private static long easeStartedAt;
    private static String framingKey = "";
    private static String sceneKey = "";

    public static void register() {
        Packets.setClientHandler(SvRaidIntro.Intro.TYPE, payload -> {
            intro = payload;
            receivedAt = System.nanoTime();
            startedAt = renderWaitSince = -1;
            loadedTicks = 0;
            hasMaxOpening = false;
            teamIds = null;
            SENT_STEPS.clear();
            if (!payload.isPreview() || payload.firstFrame() == 0) SvRaidHandoff.coverNow();
        });

        Packets.setClientHandler(SvRaidIntro.LineupPacket.TYPE, payload -> {
            if (getOpeningFrame() >= 0) MaxRaidOpening.lineUpTrainers(payload.entityIds(), getFirstTrainerSpot(intro));
            else BattleAnims.startIntroStance(payload.entityIds());
        });
        SvRaidCheerShow.register();
        MaxSignalShow.register();
        RaidTurnsClient.register();
        RaidCamClient.register();
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> tick(Minecraft.getInstance()));
        RaidRender.addCollector(false, context -> SvRaidStageFx.drawIntro(context, createScene()));
        LeftWorld.onLeave(() -> IntroTextures.forgetTextures(Minecraft.getInstance()));
        CutsceneFov.register("sv raid intro", CutsceneFov.BASE_ORDER - 5, gameFov -> isActive() ? IntroCamera.lens : CutsceneFov.OFF);
        CutsceneFov.register("sv raid battle", CutsceneFov.BASE_ORDER - 6,
                gameFov -> RaidBattleCamera.isFilming && isBattleCameraOn() ? RaidBattleCamera.getBattleLens() : CutsceneFov.OFF);
    }

    public static boolean isActive() { return intro != null && startedAt >= 0; }
    static boolean isCovering() { return intro != null && startedAt < 0 && !intro.isPreview(); }
    public static float getRoll() { return IntroCamera.roll; }
    private static double secondsSince(long startedAt) { return (System.nanoTime() - startedAt) / 1e9; }
    private static double getFramesPlayed() { return (SceneClock.nanos() - startedAt) / 1e9 * 60; }

    static double getFrame() {
        if (intro == null) return 0;
        if (startedAt < 0) return intro.firstFrame();
        double framesPlayed = getFramesPlayed();
        if (!hasMaxOpening) return intro.firstFrame() + framesPlayed;
        if (framesPlayed < MaxRaidOpening.LENGTH) return LINE_SHOT_FRAME - 1;
        return LINE_SHOT_FRAME + framesPlayed - MaxRaidOpening.LENGTH;
    }

    static double getOpeningFrame() {
        double framesPlayed = -1;
        if (hasMaxOpening && isActive()) framesPlayed = getFramesPlayed();
        return framesPlayed < MaxRaidOpening.LENGTH ? framesPlayed : -1;
    }

    private static Vec3 getFirstTrainerSpot(SvRaidIntro.Intro currentIntro) {
        return SvRaidIntro.getTrainerSpot(currentIntro.lineSpot(), SvRaidIntro.directionTo(currentIntro.lineSpot(), currentIntro.bossPos()),
                currentIntro.bossPos(), 0);
    }

    static double getScreenWhiteness() {
        if (intro == null || intro.firstFrame() > 0) return 0;
        if (startedAt < 0) {
            return intro.isPreview() ? 0 : 1;
        }
        double openingFrame = getOpeningFrame();
        return 1 - ModelParts.smooth(openingFrame >= 0 ? openingFrame / MaxRaidOpening.FADE_FRAMES : (getFrame() - 8) / 49);
    }

    public static boolean holdBattleScreen(Screen battle) {
        if (!isActive() || intro.isPreview()) return false;
        heldScreen = battle;
        return true;
    }

    private static int getCloseUpSet() {
        if (MegaDuelClient.isActive()) return Math.min(MegaDuelClient.getPlayerCount(), 4) - 1;
        return 3;
    }

    private static int[] getCloseUpOrder() { return CLOSE_UP_ORDERS[getCloseUpSet()]; }
    private static double[] getCloseUpFrames() { return CLOSE_UP_FRAMES[getCloseUpSet()]; }

    private static @Nullable SvRaidStageFx.Scene createScene() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || !isActive() || IntroCamera.lens <= 0) return null;

        float partialTick = mc.getTimer().getGameTimeDeltaPartialTick(false);
        Entity boss = mc.level.getEntity(intro.bossId());
        double frame = getFrame();
        int[] order = getCloseUpOrder();
        double[] closeUpFrames = getCloseUpFrames();
        List<SvRaidStageFx.BallPop> pops = new ArrayList<>();
        for (int i = 0; i < order.length && frame >= POKEMON_FRAME - 2; i++) {
            PokemonEntity entity;
            if (i > 0 && closeUpFrames[i] == closeUpFrames[i - 1]) entity = null;
            else entity = getTeamMember(mc, order[i]);
            if (entity == null) continue;
            double height = Math.max(0.5, getDrawnHeight(entity));
            Vec3 middle = entity.getPosition(partialTick).add(0, height * 0.5 + getDropHeight(frame, closeUpFrames[i]) * getLineScale(), 0);
            pops.add(new SvRaidStageFx.BallPop(middle, Math.max(0.7, height), closeUpFrames[i], getBallColour(entity)));
        }

        return new SvRaidStageFx.Scene(frame, mc.player.getEyePosition(partialTick), boss != null ? boss.getPosition(partialTick)
                : intro.bossPos(), Math.max(0.8, getDrawnHeight(boss)), Math.max(0.6, getDrawnWidth(boss)),
                IntroTextures.getTeraColour(boss), pops, IntroCamera.lens, getOpeningFrame());
    }

    private static double getLineScale() {
        return Math.max(0.5, SvRaidIntro.getLineScale(SvRaidIntro.horizontalDistance(intro.bossPos(), intro.lineSpot())));
    }

    private static double getDropHeight(double frame, double closeUpFrame) {
        if (frame < closeUpFrame) return 0;
        if (frame < FINAL_SHOT_FRAME) return DROP_HEIGHT;
        double progress = Math.min(1, (frame - FINAL_SHOT_FRAME) / (LANDED_FRAME - FINAL_SHOT_FRAME));
        return DROP_HEIGHT * (1 - progress * progress);
    }

    private static int getBallColour(PokemonEntity entity) {
        String ball = entity.getPokemon().getCaughtBall().getName().getPath();
        if (containsAny(ball, "ultra", "quick", "fast", "level", "sport")) return 0xFFE060;
        if (containsAny(ball, "dusk", "moon", "dream", "master", "beast")) return 0xC07CFF;
        if (containsAny(ball, "love", "heal", "cherish", "luxury")) return 0xFF8CC8;
        if (containsAny(ball, "friend", "nest", "safari", "park")) return 0x7CFF96;
        return containsAny(ball, "poke", "premier", "heavy") ? 0xFFF0B4 : 0x5CDCFF;
    }

    private static boolean containsAny(String ball, String... names) {
        return Stream.of(names).anyMatch(ball::contains);
    }

    static @Nullable PokemonEntity getTeamMember(Minecraft mc, int order) {
        if (intro == null) return null;
        double frame = getFrame();
        boolean missing = teamIds != null && teamIds[order] < 0 && frame < getCloseUpFrame(order) + 4 && frame - lastTeamScan > 6;
        if (teamIds == null || missing) {
            lastTeamScan = frame;
            if (teamIds == null) teamIds = new int[]{-1, -1, -1, -1};
            findTeam(mc, missing);
        }
        if (mc.level.getEntity(teamIds[order]) instanceof PokemonEntity pokemon) return pokemon;
        return null;
    }

    private static void findTeam(Minecraft mc, boolean missing) {
        Vec3 boss = intro.bossPos();
        Vec3 forward = new Vec3(boss.x - intro.lineSpot().x, 0, boss.z - intro.lineSpot().z);
        double gap = forward.length();
        if (gap < 1e-6) return;

        forward = forward.scale(1 / gap);
        double arcRadius = SvRaidIntro.ARC_RADIUS * SvRaidIntro.getLineScale(gap) + SvRaidIntro.getExtraDistance(gap);
        double[] closestMisses = {13, 13, 13, 13};
        for (PokemonEntity entity : mc.level.getEntitiesOfClass(PokemonEntity.class,
                new AABB(boss, boss).inflate(arcRadius * 2, 6, arcRadius * 2))) {
            Vec3 offset = new Vec3(entity.getX() - boss.x, 0, entity.getZ() - boss.z);
            if (entity.getId() == intro.bossId() || entity.isRemoved() || offset.length() < arcRadius * 0.4
                    || offset.length() > arcRadius * 1.8) {
                continue;
            }
            double degrees = Math.toDegrees(Math.atan2(offset.dot(SvRaidIntro.rightOf(forward)), -offset.dot(forward)));
            for (int order = 0; order < 4; order++) {
                double missedBy = Math.abs(degrees - SvRaidIntro.ARC_DEGREES[order]);
                if (missedBy >= closestMisses[order] || missing && teamIds[order] >= 0) continue;
                closestMisses[order] = missedBy;
                teamIds[order] = entity.getId();
            }
        }
    }

    private static double getCloseUpFrame(int order) {
        for (int i = 0; i < 4; i++) if (getCloseUpOrder()[i] == order) return getCloseUpFrames()[i];
        return CLOSE_UP_FRAMES[3][3];
    }

    public static boolean shouldHide(Entity entity) {
        if (RaidClearView.isHidden(entity) || MegaEntranceClient.shouldHide(entity) || MegaDefeatClient.shouldHide(entity)
                || MegaEvolveFx.shouldHide(entity)) {
            return true;
        }
        if (!isActive()) return false;
        double frame = getFrame();
        if (entity.getId() == intro.bossId()) return frame >= 712 && frame < BOSS_RETURN_FRAME;
        return frame < LINE_SHOT_FRAME && getOpeningFrame() < 0
                && (entity instanceof Player && entity != Minecraft.getInstance().player || entity instanceof HelperNpc);
    }

    public static float @Nullable [] getPopTransform(Entity entity) {
        float[] mega = MegaEntranceClient.getGrowth(entity);
        if (mega != null || !isActive() || !(entity instanceof PokemonEntity) || teamIds == null) return mega;
        double frame = getFrame();
        for (int i = 0; i < 4; i++) {
            if (teamIds[getCloseUpOrder()[i]] != entity.getId()) continue;
            double closeUpFrame = getCloseUpFrames()[i];
            if (frame < closeUpFrame || frame >= LANDED_FRAME + 2) return null;
            return new float[]{1f, (float) (getDropHeight(frame, closeUpFrame) * getLineScale())};
        }
        return null;
    }

    private static void tick(Minecraft mc) {
        RaidBattleCamera.restoreCamera(mc);
        openPendingScreen(mc);
        if (!isBattleCameraOn()) ArenaCamera.stopRaidCamera();
        RaidBattleCamera.turnToCamera(mc);
        SvRaidIntro.Intro currentIntro = intro;
        if (currentIntro == null) return;
        if (mc.level == null || mc.player == null) {
            stop();
            return;
        }
        if (startedAt < 0 && !isReady(mc, currentIntro)) {
            if (secondsSince(receivedAt) <= LOAD_TIMEOUT_SECONDS) return;
            RaidDenPlus.LOGGER.warn("Raid den or boss didn't load within {} s, starting the battle without the intro",
                    LOAD_TIMEOUT_SECONDS);
            if (!currentIntro.isPreview()) sendStep(SvRaidIntro.START_BATTLE);
            stop();
            return;
        }

        if (startedAt < 0) begin(mc, currentIntro);
        double openingFrame = getOpeningFrame();
        double frame = getFrame();
        if (frame < BOSS_REVEAL_FRAME || openingFrame >= 0) faceBoss(mc, currentIntro);
        if (openingFrame >= 0) {
            if (SENT_STEPS.add("opening line")) sendStep(SvRaidIntro.SHOW_LINE);
            MaxRaidOpening.tick(openingFrame, currentIntro.bossId());
        }

        if (!currentIntro.isPreview()) {
            if (SENT_STEPS.add("break")) {
                sendStep(SvRaidIntro.SHOW_RAID_LOOK);
                if (SvRaidDensClient.isMax() && !hasMaxOpening) {
                    playSound(ResourceLocation.fromNamespaceAndPath("mega_showdown", "dynamaxing"));
                }
            }
            if (frame >= START_BATTLE_FRAME && SENT_STEPS.add("go")) sendStep(SvRaidIntro.START_BATTLE);
            if (frame >= POKEMON_FRAME && SENT_STEPS.add("pokes")) sendStep(SvRaidIntro.SHOW_POKEMON);
        }
        if (frame >= LINE_SHOT_FRAME && SENT_STEPS.add("line")) sendStep(SvRaidIntro.SHOW_LINE);
        if (frame >= currentIntro.lastFrame() && openingFrame < 0) stop();
    }

    private static void sendStep(int step) { PacketDistributor.sendToServer(new SvRaidIntro.Step(step)); }

    private static boolean isReady(Minecraft mc, SvRaidIntro.Intro currentIntro) {
        Entity boss = mc.level.getEntity(currentIntro.bossId());
        boolean isLoaded = boss != null && !(mc.screen instanceof LevelLoadingScreen) && !(mc.screen instanceof ReceivingLevelScreen)
                && mc.level.isLoaded(BlockPos.containing(boss.position())) && mc.getConnection() != null;
        if (isLoaded && !isRendered(mc, boss)) {
            if (renderWaitSince < 0) renderWaitSince = System.nanoTime();
            isLoaded = secondsSince(renderWaitSince) >= RENDER_TIMEOUT_SECONDS;
        }
        if (isLoaded) loadedTicks++;
        else loadedTicks = 0;
        return loadedTicks >= LOADED_TICKS_NEEDED
                && (currentIntro.isPreview() && currentIntro.firstFrame() > 0 || SvRaidHandoff.isFullyWhite());
    }

    private static boolean isRendered(Minecraft mc, Entity boss) {
        for (int dx = -CHUNK_RADIUS; dx <= CHUNK_RADIUS; dx++) {
            for (int dz = -CHUNK_RADIUS; dz <= CHUNK_RADIUS; dz++) {
                if (dx * dx + dz * dz <= CHUNK_RADIUS * CHUNK_RADIUS
                        && !mc.level.hasChunk((boss.getBlockX() >> 4) + dx, (boss.getBlockZ() >> 4) + dz)) {
                    return false;
                }
            }
        }
        return mc.levelRenderer.hasRenderedAllSections();
    }

    private static void begin(Minecraft mc, SvRaidIntro.Intro currentIntro) {
        renderWaitSince = -1;
        startedAt = SceneClock.nanos();
        RaidBattleCamera.lastBossId = currentIntro.bossId();
        teamIds = null;
        lastTeamScan = -100;
        IntroCamera.finalRig = null;
        ROCK_REACHES.clear();
        SvRaidHandoff.finish();
        SvRaidDensClient.updateNow(mc);
        hasMaxOpening = currentIntro.firstFrame() < LINE_SHOT_FRAME && SvRaidDensClient.isMax() && MaxRaidOpening.loadTrack();
        MaxRaidOpening.reset();
        if (!currentIntro.isPreview()) sendStep(SvRaidIntro.INTRO_BEGAN);
        if (currentIntro.firstFrame() != 0) return;
        RaidMusic.playScene(getMusic());
        RaidMusic.setSceneBattleStart(END_FRAME / 60.0 + (hasMaxOpening ? SvRaidIntro.MAX_EXTRA_SECONDS : 0));
        if (!SvRaidDensClient.isMax()) playRaidSound("raid_intro_sequence");
    }

    private static void faceBoss(Minecraft mc, SvRaidIntro.Intro currentIntro) {
        double dx = currentIntro.bossPos().x - mc.player.getX();
        double dz = currentIntro.bossPos().z - mc.player.getZ();
        if (dx * dx + dz * dz < 1e-6) return;
        mc.player.setXRot(0);
        mc.player.xRotO = 0;
        RaidBattleCamera.turnTo(mc.player, (float) (Mth.atan2(-dx, dz) * Mth.RAD_TO_DEG));
    }

    public static void leave() {
        if (intro != null) stop();
        pendingScreen = null;
        RaidBattleCamera.lastBossId = -1;
        RaidBattleCamera.restoreCamera(Minecraft.getInstance());
    }

    private static void stop() {
        intro = null;
        startedAt = -1;
        IntroCamera.lens = -1;
        IntroCamera.roll = 0;
        hasMaxOpening = false;
        Minecraft mc = Minecraft.getInstance();
        if (heldScreen != null) {
            pendingScreen = heldScreen;
            heldScreen = null;
            openPendingScreen(mc);
        }
        RaidBattleCamera.restoreCamera(mc);
    }

    private static void openPendingScreen(Minecraft mc) {
        Screen heldScreen = pendingScreen;
        if (heldScreen == null) return;
        ClientBattle battle = mc.level == null ? null : CobblemonClient.INSTANCE.getBattle();
        boolean isTooLate = battle == null || mc.screen instanceof BattleGUI;
        if (!isTooLate && mc.screen != null && !(mc.screen instanceof ClickHandler)) return;
        pendingScreen = null;
        if (isTooLate) return;
        battle.setMinimised(false);
        mc.setScreen(heldScreen);
    }

    // Everything a shot needs to know about this frame. Every shot also has to set the lens unless it's 40
    record Scene(Minecraft mc, float partialTick, @Nullable Entity bossEntity, Vec3 boss, double bossHeight, Vec3 line,
            Vec3 forward, Vec3 right, double scale, double frame) {
        Rig getShot() {
            if (frame < BOSS_REVEAL_FRAME) return getEyeShot();
            if (frame < ROAR_FRAME) return getRevealShot();
            if (frame < LINE_SHOT_FRAME) return getRoarShot();
            if (frame < POKEMON_FRAME) return getLineShot();
            return frame < FINAL_SHOT_FRAME ? getCloseUp() : getFinalShot();
        }

        Rig getOpeningShot(double openingFrame) {
            MaxRaidOpening.Shot shot = MaxRaidOpening.getShot(openingFrame, boss, bossHeight, line.y, getFirstTrainerSpot(intro), forward);
            IntroCamera.lens = shot.fov();
            IntroCamera.roll = shot.roll();
            return new Rig(shot.camera(), shot.lookAt());
        }

        private Rig getEyeShot() {
            Vec3 eye = mc.player.getEyePosition(partialTick);
            Vec3 camera = eye.add(right.scale(0.53).add(forward.scale(0.53)).normalize().scale(EYE_SHOT_DISTANCE));
            IntroCamera.lens = Mth.lerp(IntroCamera.clampToOne((frame - EYE_FRAME) / 150), 10.37, 10.75);
            double width = 2 * EYE_SHOT_DISTANCE * Math.tan(Math.toRadians(IntroCamera.lens) / 2) * 16 / 9.0;
            Vec3 screenRight = eye.subtract(camera).normalize().cross(new Vec3(0, 1, 0)).normalize();
            return new Rig(camera, eye.add(forward.scale(0.234)).add(screenRight.scale(0.02 * width)));
        }

        private Rig getRevealShot() {
            double progress = ModelParts.smooth((frame - BOSS_REVEAL_FRAME) / 120);
            Vec3 look = boss.add(0, bossHeight, 0);
            return new Rig(IntroCamera.avoidWalls(mc, look,
                    standBack(Mth.lerp(progress, REVEAL_START_DISTANCE, REVEAL_END_DISTANCE))), look);
        }

        private Rig getRoarShot() {
            double progress = ModelParts.smooth((frame - ROAR_FRAME) / (PULLED_BACK_FRAME - ROAR_FRAME));
            Vec3 look = boss.add(0, bossHeight, 0).lerp(boss.add(0, bossHeight * PULL_BACK_LOOK_HEIGHT, 0), progress)
                    .add(IntroCamera.getShake(frame, ROAR_FRAME, 400, 0.012 * getBossSize(), right));
            IntroCamera.lens = Mth.lerp(IntroCamera.clampToOne((frame - 333) / 8), 40, 42.1);
            return new Rig(IntroCamera.avoidWalls(mc, look, standBack(Mth.lerp(progress, REVEAL_END_DISTANCE, PULL_BACK_DISTANCE))), look);
        }

        private double getBossSize() { return Math.max(0.6, bossHeight / NORMAL_BOSS_HEIGHT); }

        private Vec3 standBack(double distance) {
            return boss.add(0, bossHeight * 0.8, 0).add(forward.scale(-distance * getBossSize()));
        }

        private Rig getLineShot() {
            double pathPosition = (frame - LINE_SHOT_FRAME) / 5;
            int i = Math.min((int) pathPosition, LINE_SHOT_PATH.length - 1);
            double[] a = LINE_SHOT_PATH[i];
            double[] b = LINE_SHOT_PATH[Math.min(i + 1, LINE_SHOT_PATH.length - 1)];
            double[] pathPoint = new double[4];
            for (int j = 0; j < 4; j++) pathPoint[j] = Mth.lerp(pathPosition - i, a[j], b[j]);
            double nearest = Math.max(MIN_LINE_SHOT_DISTANCE, getClearDistance() / scale);
            double distanceBehind = Math.max(nearest, SV_LINE_DISTANCE + (pathPoint[1] - SV_LINE_DISTANCE) * LINE_SHOT_SCALE);
            Vec3 camera = getBossFloor().add(right.scale(pathPoint[0] * LINE_SHOT_SCALE * scale))
                    .add(forward.scale(-distanceBehind * scale - extraDistance)).add(0, 0.792 * LINE_SHOT_HEIGHT_SCALE * scale, 0);
            IntroCamera.lens = 28.5;
            return new Rig(camera, camera.add(right.scale(pathPoint[2]).add(forward.scale(-pathPoint[3])).add(0, 0.076, 0).scale(8)));
        }

        private Vec3 getBossFloor() { return new Vec3(boss.x, line.y, boss.z); }

        private double getClearDistance() {
            return IntroCamera.getRockReach(mc, boss, forward.scale(-1), line.y) + 1.5;
        }

        private Rig getCloseUp() {
            int closeUp = 3;
            while (closeUp > 0 && frame < getCloseUpFrames()[closeUp]) closeUp--;
            PokemonEntity entity = getTeamMember(mc, getCloseUpOrder()[closeUp]);
            Rig rig = entity == null ? getEmptyLineShot() : getPokemonShot(entity, closeUp);
            return new Rig(IntroCamera.avoidWalls(mc, rig.look, rig.camera), rig.look);
        }

        private Rig getEmptyLineShot() {
            double distanceBehind = Math.max(3.7 * scale, getClearDistance());
            IntroCamera.lens = 28.5;
            return new Rig(getBossFloor().add(forward.scale(-distanceBehind - extraDistance)).add(0, 0.79 * scale, 0), line.add(0, 1.2, 0));
        }

        private Rig getPokemonShot(PokemonEntity entity, int closeUp) {
            Vec3 pos = entity.getPosition(partialTick);
            double height = Math.max(0.5, getDrawnHeight(entity));
            double dropHeight = getDropHeight(frame, getCloseUpFrames()[closeUp]) * scale;
            Vec3 towardsBoss = new Vec3(boss.x - pos.x, 0, boss.z - pos.z);
            towardsBoss = towardsBoss.lengthSqr() < 1e-6 ? forward : towardsBoss.normalize();
            double spaceToBoss = SvRaidIntro.horizontalDistance(boss, pos)
                    - Math.max(getDrawnWidth(bossEntity) * 0.5, IntroCamera.getRockReach(mc, boss, towardsBoss.scale(-1), line.y));
            double distance = Math.max(1.5, Math.min(CLOSE_UP_DISTANCE * (Math.max(0.95, height / scale) * scale), spaceToBoss - 1.2));
            Vec3 camera = pos.add(0, height * 0.85 + dropHeight, 0).add(towardsBoss.scale(distance))
                    .add(SvRaidIntro.rightOf(towardsBoss).scale(-CLOSE_UP_SIDES[closeUp] * distance * 0.5)).add(0, -0.05 * distance, 0);
            return new Rig(camera, pos.add(0, height * 0.5 + dropHeight, 0));
        }

        private Rig getFinalShot() {
            FinalRig rig = IntroCamera.getFinalRig(mc, boss, line, forward, scale);
            Vec3 creepOffset = Vec3.ZERO;
            if (rig.canCreep) {
                creepOffset = forward.scale(0.5 * scale
                    * IntroCamera.clampToOne((frame - FINAL_SHOT_FRAME - 1) / (TO_BATTLE_FRAME - FINAL_SHOT_FRAME - 1)));
            }

            Vec3 camera = rig.camera.add(creepOffset);
            Vec3 look = rig.look.add(creepOffset);
            IntroCamera.lens = rig.lens;
            if (frame < 755 || frame >= 794 && frame < 851) {
                double shakeStrength = 0.01;
                if (frame < 747) shakeStrength = 0.05;
                else if (frame < 755) shakeStrength = 0.025;
                look = look.add(IntroCamera.getShake(frame, 737, TO_BATTLE_FRAME, shakeStrength * scale, right));
            }

            Rig battleRig = null;
            if (frame >= TO_BATTLE_FRAME && !intro.isPreview()) battleRig = RaidBattleCamera.updateBattleRig(mc, partialTick);
            if (battleRig == null) return new Rig(camera, look);
            double progress = ModelParts.smooth((frame - TO_BATTLE_FRAME) / (END_FRAME - TO_BATTLE_FRAME));
            IntroCamera.lens = Mth.lerp(progress, IntroCamera.lens, RaidBattleCamera.getBattleLens());
            return new Rig(camera.lerp(battleRig.camera, progress), look.lerp(battleRig.look, progress));
        }
    }

    public static double getDrawnHeight(@Nullable Entity entity) {
        if (!(entity instanceof PokemonEntity pokemonEntity)) {
            if (entity == null) return 2;
            return entity.getBbHeight();
        }
        Pokemon pokemon = pokemonEntity.getPokemon();
        return pokemon.getForm().getHitbox().height() * pokemon.getForm().getBaseScale() * pokemon.getScaleModifier();
    }

    static double getDrawnWidth(@Nullable Entity entity) {
        if (entity == null) return 1.5;
        return SvRaidIntro.getDrawnHalfWidth(entity) * 2;
    }

    public static boolean isBattleCameraOn() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || SvRaidDensClient.getDenType() == null && !MegaDuelClient.isActive() || isActive()) {
            return false;
        }
        ClientBattle battle = CobblemonClient.INSTANCE.getBattle();
        boolean isOurBattle;
        if (battle == null) isOurBattle = SvRaidHudClient.isBetweenBattles();
        else isOurBattle = !battle.getSpectating() && battle.getParticipatingActor(mc.player.getUUID()) != null;
        return isOurBattle && CutsceneHud.getPlayingFilm() == null;
    }

    public static ResourceLocation getMusic() {
        return SvRaidDensClient.isMax() ? MAX_MUSIC : MUSIC;
    }
    public static void playMaxRaidSound(String name) { playSound(RaidDenPlus.id("max_raid." + name)); }
    public static void playRaidSound(String name) { playSound(RaidDenPlus.id("sv_raid." + name)); }

    static void playSound(ResourceLocation sound) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvent.createVariableRangeEvent(sound), 1f));
    }

    public static boolean shouldKeepTheme() {
        return MegaDuelClient.shouldKeepTheme() || SvRaidDensClient.getDenType() != null
                && (RaidMusic.shouldKeep(MUSIC) || RaidMusic.shouldKeep(MAX_MUSIC));
    }

    record BattleScene(Minecraft mc, PokemonEntity own, @Nullable PokemonEntity boss, Vec3 ownPos, Vec3 bossPos, Vec3 forward,
            Vec3 right, double gap, double ownHeight, double bossHeight) {
        void updateFraming(boolean hasMoved, long now) {
            boolean isDuel = MegaDuelClient.isActive();
            boolean isMaxRaid = SvRaidDensClient.isMax();
            double bossWidth = boss == null ? 1.5 : Math.max(1.0, getDrawnWidth(boss));
            double bossY = bossPos.y - ownPos.y;
            double top = bossY + bossHeight * CROWN_HEIGHT_SCALE;
            double framedHeight = ownHeight;
            if (isMaxRaid) {
                top = bossY + Math.ceil((MaxGlow.getTopHeight(boss, bossHeight * 1.25) + bossHeight * 0.25) * 2) / 2;
                if (ownHeight >= BattleFraming.GIANT_HEIGHT) {
                    framedHeight = Math.ceil((MaxGlow.getTopHeight(own, ownHeight * 1.25) + ownHeight * 0.15) / 2) * 2;
                }
            }

            List<BattleFraming.Person> obstacles = RaidBattleCamera.findObstacles(mc, bossPos, ownPos, forward, right, boss, own);
            BattleFraming.Scene scene = new BattleFraming.Scene(framedHeight, gap, bossY, IntroCamera.getAspectRatio(mc), obstacles, top,
                    bossWidth);
            double[] ownSize = isDuel ? MegaDuelClient.getDrawnSize(own) : null;
            double[] bossSize = null;
            if (isDuel && boss != null) bossSize = MegaDuelClient.getDrawnSize(boss);
            String newKey = Arrays.toString(ownSize) + Arrays.toString(bossSize) + scene.getCacheKey();
            if (!newKey.equals(sceneKey)) {
                sceneKey = newKey;
                sceneChangedAt = now;
            }

            if (RaidBattleCamera.framing == null || hasMoved || !newKey.equals(framingKey)
                    && (now - RaidBattleCamera.ownSince < SETTLE_SECONDS * 1e9 || now - sceneChangedAt > FOLLOW_AFTER_SECONDS * 1e9)) {
                RaidBattleCamera.easeFrom = RaidBattleCamera.framing == null ? null : RaidBattleCamera.lastRig;
                easeStartedAt = now;
                if (isDuel) {
                    RaidBattleCamera.framing = BattleFraming.findDuelCamera(ownSize, gap, bossY, IntroCamera.getAspectRatio(mc), obstacles,
                            bossSize == null ? new double[]{bossHeight, bossWidth} : bossSize);
                } else if (isMaxRaid) {
                    RaidBattleCamera.framing = BattleFraming.findMaxRaidCamera(framedHeight, gap, top, IntroCamera.getAspectRatio(mc),
                        RaidBattleCamera.findTrainers(mc, ownPos, forward, right));
                } else {
                    RaidBattleCamera.framing = scene.getCamera();
                }
                framingKey = newKey;
            }
        }

        Rig placeCamera(long now) {
            boolean isMaxRaid = SvRaidDensClient.isMax();
            double seconds = now / 1e9 % 10_000;
            double sway = 0.02 * Math.sin(seconds * 0.17);
            double rise = 0.02 * Math.sin(seconds * 0.23 + 0.7);
            Vec3 camera = ownPos.add(right.scale(RaidBattleCamera.framing.x() * (1 + sway)))
                    .add(0, RaidBattleCamera.framing.y() * (1 + rise), 0).add(forward.scale(-RaidBattleCamera.framing.z() * (1 - sway)));
            double yaw = RaidBattleCamera.framing.yaw(), pitch = RaidBattleCamera.framing.pitch();
            Vec3 look = camera.add(right.scale(Math.sin(yaw) * Math.cos(pitch)).add(forward.scale(Math.cos(yaw) * Math.cos(pitch)))
                    .add(0, -Math.sin(pitch), 0).scale(10));
            camera = IntroCamera.moveOutOfBlocks(mc, IntroCamera.avoidWalls(mc, ownPos.add(0, ownHeight * 0.6, 0), camera), look);
            double easeProgress = (now - easeStartedAt) / 1e9 / EASE_SECONDS;
            if (RaidBattleCamera.easeFrom != null && easeProgress < 1) {
                camera = RaidBattleCamera.easeFrom.camera.lerp(camera, ModelParts.smooth(easeProgress));
                look = RaidBattleCamera.easeFrom.look.lerp(look, ModelParts.smooth(easeProgress));
            }

            RaidClearView.hideBlockers(mc, List.of(new RaidClearView.Spot(camera, look.subtract(camera).normalize(),
                    isMaxRaid ? BattleFraming.MAX_RAID_FOV : BattleFraming.FOV, !isMaxRaid)), false, bossPos, bossHeight, boss, own);
            return RaidBattleCamera.lastRig = new Rig(camera, look);
        }
    }
}
