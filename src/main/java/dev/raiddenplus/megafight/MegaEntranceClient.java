package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import dev.raiddenplus.LeftWorld;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.RenderStages;
import dev.raiddenplus.battleanim.BattleAnims;
import dev.raiddenplus.compat.*;
import dev.raiddenplus.look.CutsceneFov;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.*;

public final class MegaEntranceClient {
    private static final SoundEvent MEGA_SHOWDOWN_SOUND = SoundEvent
            .createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath("mega_showdown", "mega"));
    private static final int RENDERED_TICKS_NEEDED = 10;
    private static final int RENDER_TIMEOUT_TICKS = 120;
    private static final int CHUNK_RADIUS = 3;
    private static final double LOADING_TIMEOUT_SECONDS = 25;
    private static final double FIGHT_TIMEOUT_SECONDS = 5;

    private enum Stage {
        NONE, LOADING, SCENE
    }

    private static Stage stage = Stage.NONE;
    private static MegaEntrance.@Nullable EntrancePacket scene;
    private static long startedAtNanos;
    private static long loadingSinceNanos;
    private static double lastFrame;
    private static double fightReadyFrame = -1;
    private static int ticksLoaded;
    private static int ticksWaited;
    private static boolean toldServerReady;
    private static boolean musicStarted;
    private static boolean hasSizes;
    private static boolean effectTried;
    private static boolean measuring;
    private static double plainHeight, plainWidth;
    private static double plainHitboxSize;
    private static double megaHeight, megaWidth;
    private static double megaHitboxSize;
    private static double effectSize;
    private static double fieldOfView = -1;
    private static @Nullable MegaShowdownEffect megaEffect;
    private static Vec3 playerStartPos = Vec3.ZERO;
    private static @Nullable CameraType previousCameraType;
    private static @Nullable Vec3 cameraPos;

    private static final EntranceFx FX = new EntranceFx();
    private static final Map<Integer, SceneActor.Cue> TRAINER_CUES = new HashMap<>();

    private static int otherTrainers;

    static void register() {
        RaidRender.init();
        Packets.setClientHandler(MegaEntrance.EntrancePacket.TYPE, payload -> Minecraft.getInstance().execute(() -> receive(payload)));
        LeftWorld.onLeave(() -> stop(false));
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> guard("tick", () -> tick(Minecraft.getInstance())));
        RenderStages.onAfterWeather(event -> guard("draw", () -> render(event)));
        CutsceneFov.register("mega entrance", CutsceneFov.BASE_ORDER - 8,
                gameFov -> isShowingScene() && fieldOfView > 0 ? fieldOfView : CutsceneFov.OFF);
    }

    private static void guard(String part, Runnable job) {
        if (stage == Stage.NONE) return;
        try {
            job.run();
        } catch (RuntimeException | LinkageError e) {
            RaidDenPlus.LOGGER.warn("The Mega entrance failed ({}), ending it here", part, e);
            stop(false);
        }
    }

    private static void receive(MegaEntrance.EntrancePacket payload) {
        switch (payload.kind()) {
            case MegaEntrance.OPEN -> {
                stop(false);
                scene = payload;
                stage = Stage.LOADING;
                loadingSinceNanos = SceneClock.nanos();
            }
            case MegaEntrance.BEGIN -> {
                if (stage == Stage.LOADING) startScene(payload);
            }
            default -> stop(true);
        }
        if (Minecraft.getInstance().player == null) stop(false);
    }

    private static void startScene(MegaEntrance.EntrancePacket payload) {
        double startFrame = payload.startTick() / 20.0 * EntranceScene.FPS;
        scene = payload;
        stage = Stage.SCENE;
        startedAtNanos = SceneClock.nanos() - (long) (startFrame / EntranceScene.FPS * 1e9);
        lastFrame = startFrame - 1;
        fightReadyFrame = -1;
        musicStarted = effectTried = false;
        cameraPos = null;
        stopTrainerAnimations();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) playerStartPos = mc.player.position();
    }

    private static double getFrame() {
        return (SceneClock.nanos() - startedAtNanos) / 1e9 * EntranceScene.FPS;
    }

    private static void stop(boolean atOnce) {
        if (stage == Stage.NONE) return;
        stage = Stage.NONE;
        scene = null;
        if (megaEffect != null) megaEffect.stop(atOnce);
        megaEffect = null;
        hasSizes = toldServerReady = false;
        ticksLoaded = ticksWaited = 0;
        fieldOfView = -1;
        cameraPos = null;
        stopTrainerAnimations();
        restoreCamera();
        if (atOnce && !MegaFightClient.isActive()) MegaFightMusic.stopSoon();
    }

    static void onFightStarted() {
        stopTrainerAnimations();
        if (stage == Stage.LOADING) stop(false);
        restoreCamera();
    }

    private static void animateTrainers(double frame, EntranceScene.Cast cast) {
        Minecraft mc = Minecraft.getInstance();
        for (Entity player : mc.level.entitiesForRendering()) {
            if (!(player instanceof Player) || player.isSpectator()
                    || player.position().distanceToSqr(cast.x(), cast.y(), cast.z()) > 40 * 40) {
                continue;
            }
            SceneActor.Cue cue = TRAINER_CUES.computeIfAbsent(player.getId(),
                    id -> new SceneActor.Cue(new EntranceActor(player == mc.player ? 0 : ++otherTrainers)));
            double[] lookAngles = EntranceScene.headTurnTowardsBoss(frame, cast, player.getX(), player.getY(), player.getZ());
            cue.update(frame, lookAngles[0], lookAngles[1], scene.yaw() + 180);
            BattleAnims.playAct(player.getId(), cue);
        }
    }

    private static void stopTrainerAnimations() {
        TRAINER_CUES.keySet().forEach(BattleAnims::endAct);
        TRAINER_CUES.clear();
        otherTrainers = 0;
    }

    private static void restoreCamera() {
        if (previousCameraType != null) Minecraft.getInstance().options.setCameraType(previousCameraType);
        previousCameraType = null;
    }

    static @Nullable PokemonEntity findPokemon(int id) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != null && id >= 0 && level.getEntity(id) instanceof PokemonEntity entity) return entity;
        return null;
    }

    static void playSound(SoundEvent sound, float pitch, float volume) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume));
    }

    static boolean areChunksLoaded(ClientLevel level, Entity centre, int chunks) {
        for (int x = -chunks; x <= chunks; x++) {
            for (int z = -chunks; z <= chunks; z++) {
                if (!level.hasChunk((centre.getBlockX() >> 4) + x, (centre.getBlockZ() >> 4) + z)) return false;
            }
        }
        return true;
    }

    private static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null || scene == null) {
            stop(true);
            return;
        }
        if (stage == Stage.LOADING) {
            tickLoading(mc);
            return;
        }

        double frame = getFrame();
        if (!MegaArena.isInArena(mc.level)) {
            stop(true);
            return;
        }
        if (!musicStarted) MegaFightMusic.start();
        musicStarted = true;
        tickEffect(mc, frame);
        if (EntranceLayers.isEnabled(EntranceLayers.SOUND) && hasJustReached(frame, EntranceScene.CRACK_1)) {
            playSound(MegaFightSounds.ENTRANCE, 1, 0.8f);
        }
        lastFrame = frame;
        if (fightReadyFrame < 0 && (MegaFightClient.isActive() || SvRaidIntroClient.isActive())) {
            fightReadyFrame = Math.max(frame, EntranceScene.WHITE_CLEARS);
        }
        if (fightReadyFrame >= 0 && frame > fightReadyFrame + EntranceScene.END - EntranceScene.WHITE_CLEARS) stop(false);
        else if (frame > EntranceScene.FIGHT_START + FIGHT_TIMEOUT_SECONDS * EntranceScene.FPS && !MegaDuelClient.isActive()) stop(true);
    }

    private static boolean hasJustReached(double frame, int targetFrame) {
        return lastFrame < targetFrame && frame >= targetFrame && frame < targetFrame + 10;
    }

    private static void tickEffect(Minecraft mc, double frame) {
        EntranceScene.Cast cast = createCast();
        if (mc.isPaused() || frame < EntranceScene.EFFECT_START || cast == null) return;

        effectSize = EntranceScene.effectSize(frame, cast);
        PokemonEntity boss = findPokemon(scene.bossId());
        if (!effectTried) {
            if (frame > EntranceScene.ICON) return;
            effectTried = true;
            megaEffect = MegaShowdownEffect.start(boss, () -> effectSize);
            if (megaEffect == null) {
                RaidDenPlus.LOGGER.warn("Mega entrance: Mega Showdown's Mega Evolution didn't start on {}", scene.name().getString());
            }
            if (hasJustReached(frame, EntranceScene.EFFECT_START)) playSound(MEGA_SHOWDOWN_SOUND, 0.55f, 1);
        } else if (megaEffect != null) {
            megaEffect.tick((frame - EntranceScene.EFFECT_START) / EntranceScene.FPS);
            if (cameraPos != null) {
                megaEffect.removeNear(cameraPos, EntranceScene.clearedDistance(Math.hypot(cameraPos.x - boss.getX(),
                        cameraPos.z - boss.getZ())));
            }
        }
    }

    private static void tickLoading(Minecraft mc) {
        if ((SceneClock.nanos() - loadingSinceNanos) / 1e9 > LOADING_TIMEOUT_SECONDS) {
            stop(true);
            return;
        }

        PokemonEntity boss = findPokemon(scene.bossId());
        if (toldServerReady || boss == null || !MegaArena.isInArena(mc.level)) return;
        ticksWaited++;
        if (mc.levelRenderer.hasRenderedAllSections() && areChunksLoaded(mc.level, boss, CHUNK_RADIUS)) {
            ticksLoaded++;
        } else {
            ticksLoaded = 0;
        }

        if (ticksLoaded < RENDERED_TICKS_NEEDED && ticksWaited < RENDER_TIMEOUT_TICKS) return;
        measureSizes(boss, findPokemon(scene.plainFormId()));
        toldServerReady = true;
        PacketDistributor.sendToServer(new MegaEntrance.Ready((float) megaHeight, (float) megaWidth));
    }

    public static boolean isActive() {
        return stage == Stage.SCENE && !MegaFightClient.isActive() || stage == Stage.LOADING;
    }

    public static boolean isCoveringScreen() { return stage == Stage.LOADING; }

    private static boolean isShowingScene() {
        return scene != null && stage == Stage.SCENE && !MegaFightClient.isActive() && getFrame() < EntranceScene.FIGHT_START
                && findPokemon(scene.bossId()) != null;
    }

    public static double getWhiteOpacity() {
        if (stage == Stage.LOADING) return 1;
        if (stage != Stage.SCENE || scene == null) return 0;
        double frame = getFrame();
        if (frame >= EntranceScene.FULLY_WHITE) {
            if (fightReadyFrame < 0) return 1;
            return 1 - EntranceScene.ease(frame, fightReadyFrame,
                    fightReadyFrame + EntranceScene.END - EntranceScene.WHITE_CLEARS);
        }
        if (findPokemon(scene.bossId()) == null) return 1;
        return EntranceScene.whiteOpacity(frame);
    }

    private static EntranceScene.@Nullable Cast createCast() {
        PokemonEntity boss = scene == null ? null : findPokemon(scene.bossId());
        if (boss == null || Minecraft.getInstance().player == null) return null;
        if (!hasSizes) measureSizes(boss, findPokemon(scene.plainFormId()));
        Vec3 pos = boss.position();
        Vec3 facing = Vec3.directionFromRotation(0, scene.yaw());
        return new EntranceScene.Cast(pos.x, pos.y, pos.z, facing.x, facing.z, plainHeight, plainWidth, megaHeight, megaWidth,
                plainHitboxSize, megaHitboxSize, playerStartPos.x, playerStartPos.y, playerStartPos.z);
    }

    public static SvRaidIntroClient.@Nullable View getView() {
        if (stage != Stage.SCENE) return null;

        SvRaidIntroClient.View[] result = new SvRaidIntroClient.View[1];
        guard("camera", () -> {
            if (!isShowingScene()) {
                cameraPos = null;
                return;
            }
            double frame = getFrame();
            EntranceScene.Cast cast = createCast();
            if (cast == null) return;
            Minecraft mc = Minecraft.getInstance();
            if (previousCameraType == null) {
                previousCameraType = mc.options.getCameraType();
                mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            }
            animateTrainers(frame, cast);
            effectSize = EntranceScene.effectSize(frame, cast);
            SceneCamera camera = EntranceScene.getCamera(frame, cast);
            fieldOfView = camera.fov();
            cameraPos = camera.pos();
            result[0] = camera.toView();
        });
        return result[0];
    }

    public static boolean shouldHide(Entity entity) {
        if (stage == Stage.NONE || scene == null || measuring) return false;
        if (stage == Stage.LOADING) return entity.getId() == scene.bossId() || entity.getId() == scene.plainFormId();

        double frame = getFrame();
        if (entity.getId() == scene.bossId()) return !EntranceScene.isMegaVisible(frame);
        if (entity.getId() == scene.plainFormId()) return !EntranceScene.isPlainVisible(frame);
        if (!(entity instanceof Player) || cameraPos == null) return false;
        double offsetX = entity.getX() - cameraPos.x, offsetZ = entity.getZ() - cameraPos.z;
        double distance = Math.hypot(offsetX, offsetZ);
        if (isShowingScene() && EntranceScene.isBlockingView(frame, distance)) return true;
        if (entity == Minecraft.getInstance().player) return false;
        PokemonEntity boss = findPokemon(scene.bossId());
        Vec3 target;
        if (frame < EntranceScene.BOSS_CUT) target = playerStartPos;
        else if (boss == null) target = null;
        else target = boss.position();
        if (target == null) return false;
        double targetX = target.x - cameraPos.x, targetZ = target.z - cameraPos.z;
        double progress = Mth.clamp((offsetX * targetX + offsetZ * targetZ) / Math.max(1e-6, targetX * targetX + targetZ * targetZ), 0, 1);
        return distance < 1.6 || Math.hypot(offsetX - targetX * progress,
                offsetZ - targetZ * progress) < (frame < EntranceScene.BOSS_CUT ? 1 : 1 + progress * 0.5 * megaWidth);
    }

    // How big the boss is as it comes out of the shell. It grows from the middle so this also says how far to move it up
    public static float @Nullable [] getGrowth(Entity entity) {
        if (stage != Stage.SCENE || scene == null || measuring || entity.getId() != scene.bossId()) return null;
        double frame = getFrame();
        EntranceScene.Cast cast = createCast();
        double scale = cast == null ? 1 : EntranceScene.megaScale(frame, cast);
        if (scale >= 1) return null;
        return new float[]{(float) scale, (float) (-entity.getBbHeight() / 2 * (1 - scale))};
    }

    public static float getLight(Entity entity) {
        if (stage != Stage.SCENE || scene == null || measuring) return 0;
        double frame = getFrame();
        if (entity.getId() == scene.bossId()) return (float) EntranceScene.megaGlow(frame);
        if (entity.getId() == scene.plainFormId()) return (float) EntranceScene.plainGlow(frame);
        return 0;
    }

    static @Nullable Entity getBoss() {
        if (stage == Stage.SCENE && scene != null) return findPokemon(scene.bossId());
        return null;
    }

    static double getHaze() {
        if (stage == Stage.SCENE) return EntranceScene.hazeOpacity(getFrame());
        return 0;
    }

    private static void measureSizes(PokemonEntity mega, @Nullable PokemonEntity plain) {
        hasSizes = true;
        double[] plainSize = plain == null ? new double[]{2.5, 1.5} : measureDrawnSize(plain);
        double[] megaSize = measureDrawnSize(mega);
        plainHeight = plainSize[0];
        plainWidth = plainSize[1];
        megaHeight = megaSize[0];
        megaWidth = megaSize[1];
        megaHitboxSize = Math.max(mega.getBbHeight(), mega.getBbWidth());
        plainHitboxSize = plain == null ? megaHitboxSize : Math.max(plain.getBbHeight(), plain.getBbWidth());
    }

    private static double[] measureDrawnSize(PokemonEntity entity) {
        double height = Math.max(0.5, entity.getBbHeight()), width = Math.max(0.5, entity.getBbWidth());
        double[] extents = measureExtents(entity, scene.yaw());
        if (extents == null) return new double[]{height, width};
        return new double[]{Mth.clamp(extents[3], height, height * 5), Mth.clamp(extents[2] * 2, width, width * 6)};
    }

    static boolean isMeasuring() { return measuring; }

    // Measures how far the model sticks out ahead, back, sideways, up, left and right. Null if it couldn't be drawn
    static double @Nullable [] measureExtents(PokemonEntity entity, float yaw) {
        Extents reader = new Extents(Vec3.directionFromRotation(0, yaw), new double[6]);
        if (drawInto(entity, 1, reader)) return reader.extents;
        return null;
    }

    static boolean drawInto(PokemonEntity entity, float partial, VertexConsumer reader) {
        MultiBufferSource buffers = type -> type.format() == DefaultVertexFormat.NEW_ENTITY && type.mode() == VertexFormat.Mode.QUADS
                ? reader : NoVertices.INSTANCE;
        measuring = true;
        RaidRender.glowOverride = buffers;
        try {
            Minecraft.getInstance().getEntityRenderDispatcher()
                    .render(entity, 0, 0, 0, entity.getViewYRot(partial), partial, new PoseStack(), buffers, LightTexture.FULL_BRIGHT);
            return true;
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't measure {}, taking its hitbox", entity.getName().getString(), e);
            return false;
        } finally {
            RaidRender.glowOverride = null;
            measuring = false;
        }
    }

    private record Extents(Vec3 ahead, double[] extents) implements VertexConsumer {
        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            double forward = x * ahead.x + z * ahead.z;
            double right = x * -ahead.z + z * ahead.x;
            extents[0] = Math.max(extents[0], forward);
            extents[1] = Math.max(extents[1], -forward);
            extents[2] = Math.max(extents[2], Math.abs(right));
            extents[3] = Math.max(extents[3], y);
            extents[4] = Math.max(extents[4], -right);
            extents[5] = Math.max(extents[5], right);
            return this;
        }

        @Override public VertexConsumer setColor(int r, int g, int b, int a) { return this; }
        @Override public VertexConsumer setUv(float u, float v) { return this; }
        @Override public VertexConsumer setUv1(int u, int v) { return this; }
        @Override public VertexConsumer setUv2(int u, int v) { return this; }
        @Override public VertexConsumer setNormal(float x, float y, float z) { return this; }
    }

    private static void render(RenderLevelStageEvent event) {
        if (!isShowingScene()) return;
        double frame = getFrame();
        EntranceScene.Cast cast = createCast();
        if (cast != null) FX.draw(frame, cast, ScenePen.toArray(event.getCamera().getPosition()));
    }

    private static final String SMALL_CAPITALS = "\u1D00\u0299\u1D04\u1D05\u1D07\uA730\u0262\u029C\u026A\u1D0A\u1D0B\u029F"
            + "\u1D0D\u0274\u1D0F\u1D18\uA7AF\u0280\uA731\u1D1B\u1D1C\u1D20\u1D21x\u028F\u1D22";
    private static final double BLUE_UNTIL = 3.5;
    private static final double PINK_UNTIL = 7.5;
    private static final double TORN_UNTIL = 12.5;
    private static final double SHAKES_UNTIL = 16.5;
    private static final double[][] FLICKERS = {{46.5, 49}, {60, 81.5}, {99, 105.5}};
    private static final int SLIP_FRAMES = 2;
    private static final double HAZE_OPACITY = 0.5;
    private static final double HAZE_HEIGHT = 5;
    private static final double HAZE_FADE_WIDTH = 7;
    private static final double HAZE_SHADES = 24;

    public static void renderTitle(GuiGraphics graphics) {
        if (stage == Stage.SCENE && scene != null) guard("title", () -> renderTitle(graphics, getFrame() - EntranceScene.TITLE));
    }

    private static void renderTitle(GuiGraphics graphics, double age) {
        if (age < 0 || age >= EntranceScene.FIGHT_START - EntranceScene.TITLE || MegaFightClient.isActive()) return;

        Minecraft mc = Minecraft.getInstance();
        int screenWidth = mc.getWindow().getWidth(), screenHeight = mc.getWindow().getHeight();
        int pixel = Math.max(1, screenHeight / 270);
        Component name = toSmallCapitals(scene.name().getString());
        int textWidth = mc.font.width(name);
        int fittedScale = 5 * pixel;
        while (fittedScale > 1 && textWidth * fittedScale > screenWidth * 0.86) fittedScale--;
        boolean isTorn = age < TORN_UNTIL;
        boolean isFlickering = false;
        boolean isSlipping = false;
        for (double[] flicker : FLICKERS) {
            if (age < flicker[0] || age >= flicker[1]) continue;
            isFlickering = true;
            isSlipping = age < flicker[0] + SLIP_FRAMES;
        }

        int shakeStep = (int) (age * 1.5);
        int x = (screenWidth - textWidth * fittedScale) / 2 + (age < SHAKES_UNTIL ? getNoise(shakeStep, 1, 3) * pixel : 0);
        int y = (int) (screenHeight * 0.81) + 28 * pixel - 7 * fittedScale + (age < SHAKES_UNTIL ? getNoise(shakeStep, 0, 5) * pixel : 0);
        int edgeOffset = (isTorn || isFlickering ? 2 : 1) * pixel;
        int colour = 0xFFFFFF;
        if (age < BLUE_UNTIL) colour = 0x18D8D8;
        else if (age < PINK_UNTIL) colour = 0xE010D0;
        int scale = fittedScale;
        graphics.drawManaged(() -> {
            boolean hasSmallCapitals = name.getString().chars().anyMatch(letter -> SMALL_CAPITALS.indexOf(letter) >= 0);
            double middle = hasSmallCapitals ? 5.1 : 4.1;
            double strength = age < PINK_UNTIL ? 0.5 : 1;
            drawHaze(graphics, x, y, scale, textWidth, middle, strength);
            if (!isTorn) drawGlow(graphics, name, x, y, scale);
        });

        if (!isTorn && !isSlipping) {
            drawColourEdges(graphics, name, x, y, scale, edgeOffset, colour);
            return;
        }
        int rowHeight = Math.max(1, scale / 2);
        for (int row = 0; row * rowHeight < 9 * scale; row++) {
            int slip;
            if (isTorn) slip = getNoise((int) (age * 2), row + 2, 7);
            else slip = getNoise((int) age, row + 2, 9) / 4;
            graphics.flush();
            RenderSystem.enableScissor(0, screenHeight - y - (row + 1) * rowHeight, screenWidth, rowHeight);
            try {
                drawColourEdges(graphics, name, x + slip * pixel, y, scale, edgeOffset, colour);
                graphics.flush();
            } finally {
                RenderSystem.disableScissor();
            }
        }
    }

    private static int getNoise(int time, int seed, int range) {
        int hash = time * 374761393 + seed * 668265263;
        hash = (hash ^ hash >>> 13) * 1274126177;
        return Math.floorMod(hash ^ hash >>> 16, range) - range / 2;
    }

    private static void drawGlow(GuiGraphics graphics, Component name, int x, int y, int scale) {
        for (int ring = 0; ring < 2; ring++) {
            int spread = scale;
            if (ring != 0) spread = Math.max(1, scale * 3 / 5);
            for (int i = 0; i < 9; i++) {
                if (i != 4) {
                    drawText(graphics, name, x + (i / 3 - 1) * spread, y + (i % 3 - 1) * spread, scale,
                            ring == 0 ? 0x1AEC34F0 : 0x21EC34F0);
                }
            }
        }
    }

    private static void drawColourEdges(GuiGraphics graphics, Component name, int x, int y, int scale, int edgeOffset, int colour) {
        drawText(graphics, name, x - edgeOffset, y, scale, 0xD846E1FF);
        drawText(graphics, name, x + edgeOffset, y, scale, 0xD8FF3C5A);
        drawText(graphics, name, x, y, scale, 0xFF000000 | colour);
    }

    private static void drawText(GuiGraphics graphics, Component name, int x, int y, int scale, int argb) {
        pushTextScale(graphics, x, y, scale);
        graphics.drawString(Minecraft.getInstance().font, name, 0, 0, argb, false);
        graphics.pose().popPose();
    }

    private static void pushTextScale(GuiGraphics graphics, int x, int y, int scale) {
        double guiScale = Minecraft.getInstance().getWindow().getGuiScale();
        graphics.pose().pushPose();
        graphics.pose().translate(x / guiScale, y / guiScale, 900);
        graphics.pose().scale((float) (scale / guiScale), (float) (scale / guiScale), 1);
    }

    private static void drawHaze(GuiGraphics graphics, int x, int y, int scale, int textWidth, double middle, double strength) {
        int fadeWidth = (int) (HAZE_FADE_WIDTH * 2.2 * 2);
        int left = 6, right = textWidth * 2 - 8;
        pushTextScale(graphics, x, y, Math.max(1, scale / 2));
        for (int row = (int) (2 * (middle - HAZE_HEIGHT * 2)); row < 2 * (middle + HAZE_HEIGHT * 2); row++) {
            double fromMiddle = ((row + 0.5) / 2 - middle) / HAZE_HEIGHT;
            double opacity = HAZE_OPACITY * strength * Math.exp(-fromMiddle * fromMiddle);
            drawHazeRow(graphics, left, right, row, Math.round(opacity * HAZE_SHADES));
            long previousShade = getHazeShade(opacity, 0);
            for (int i = 1, fadeStart = 0; i <= fadeWidth; i++) {
                long shade = -1;
                if (i != fadeWidth) shade = getHazeShade(opacity, i);
                if (shade == previousShade) continue;
                drawHazeRow(graphics, right + fadeStart, right + i, row, previousShade);
                drawHazeRow(graphics, left - i, left - fadeStart, row, previousShade);
                fadeStart = i;
                previousShade = shade;
            }
        }
        graphics.pose().popPose();
    }

    private static long getHazeShade(double opacity, int distance) {
        double k = (distance + 0.5) / 2 / HAZE_FADE_WIDTH;
        return Math.round(opacity * Math.exp(-k * k) * HAZE_SHADES);
    }

    private static void drawHazeRow(GuiGraphics graphics, int from, int to, int row, long shade) {
        int a = (int) (shade / HAZE_SHADES * 255);
        if (a > 0 && to > from) graphics.fill(from, row, to, row + 1, a << 24 | 0xBE14EB);
    }

    // If a letter doesn't have a small capital then the whole name stays big
    private static Component toSmallCapitals(String name) {
        String capitals = name.toUpperCase(Locale.ROOT);
        StringBuilder smallCapitals = new StringBuilder();
        for (char letter : capitals.toCharArray()) {
            if (letter >= 'A' && letter <= 'Z') smallCapitals.append(SMALL_CAPITALS.charAt(letter - 'A'));
            else if (Character.isLetter(letter)) return Component.literal(capitals);
            else smallCapitals.append(letter);
        }
        return Component.literal(smallCapitals.toString());
    }
}
