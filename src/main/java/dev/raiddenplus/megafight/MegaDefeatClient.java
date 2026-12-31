package dev.raiddenplus.megafight;

import com.bedrockk.molang.runtime.value.DoubleValue;
import com.cobblemon.mod.common.api.snowstorm.BedrockParticleOptions;
import com.cobblemon.mod.common.client.particle.BedrockParticleOptionsRepository;
import com.cobblemon.mod.common.client.particle.ParticleStorm;
import com.cobblemon.mod.common.client.render.SnowstormParticle;
import com.cobblemon.mod.common.entity.PoseType;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.raiddenplus.LeftWorld;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battleanim.BattleAnims;
import dev.raiddenplus.compat.*;
import dev.raiddenplus.look.CutsceneFov;
import dev.raiddenplus.megaden.MegaStones;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import java.util.List;
import java.util.function.Supplier;

import static dev.raiddenplus.megafight.MegaEntranceClient.findPokemon;
import static dev.raiddenplus.megafight.ScenePen.toArray;

public final class MegaDefeatClient {
    private static final double OUTSIDE_TIMEOUT_SECONDS = 20;
    private static final double RENDER_TIMEOUT_SECONDS = 6;
    private static final double REWARDS_TIMEOUT_FRAMES = 300;
    private static final double MEASURE_INTERVAL_FRAMES = 1.4;
    private static final double HIDE_SELF_DISTANCE = 0.62;
    private static final double BUILDUP_END_FRAME = 101;
    private static final int RENDERED_TICKS_NEEDED = 3;
    private static final int CHUNK_RADIUS = 2;

    private enum Stage {
        NONE, ARENA, CATCH, FADE, BLACK, OUTSIDE, BACK
    }

    private static Stage stage = Stage.NONE;
    private static @Nullable ClientLevel sceneLevel;
    private static long startedAtNanos;
    private static int timesStarted;
    private static double lastFrame;
    private static boolean sceneFailed;
    private static @Nullable CameraType previousCameraType;
    private static @Nullable Vec3 lastCameraPos;

    private static MegaWin.@Nullable WinScenePacket scene;
    private static DefeatScene.@Nullable Spot bossSpot;
    private static DefeatScene.StandSpot standSpot = new DefeatScene.StandSpot(0, 0);
    private static int normalFormId = -1;
    private static DefeatScene.@Nullable Body megaBody;
    private static DefeatScene.@Nullable Body normalBody;
    private static DefeatScene.@Nullable Body measuredMegaBody;
    private static DefeatScene.@Nullable Body measuredNormalBody;
    private static double lastMeasuredFrame;
    private static double lastEasedFrame;
    private static boolean hasBeatenAnimation;
    private static @Nullable ParticleStorm buildupEffect;

    private static MegaWin.@Nullable OutsidePacket outsideInfo;
    private static DefeatScene.@Nullable TrainerSpot outsideStage;
    private static ItemStack megaStone = ItemStack.EMPTY;
    private static @Nullable DefeatActor trainerActor;
    private static SceneActor.@Nullable Cue trainerCue;
    private static int ticksRendered;
    private static int turnDirection;
    private static boolean stoneTaken;
    private static boolean toldServerOver;
    private static boolean rewardsShown;
    private static final DefeatFx FX = new DefeatFx();

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(MegaWin.WinScenePacket.TYPE,
                (payload, context) -> context.client().execute(() -> begin(payload)));
        ClientPlayNetworking.registerGlobalReceiver(MegaWin.Leave.TYPE,
                (payload, context) -> context.client().execute(MegaDefeatClient::startFade));
        ClientPlayNetworking.registerGlobalReceiver(MegaWin.OutsidePacket.TYPE,
                (payload, context) -> context.client().execute(() -> arriveOutside(payload)));
        LeftWorld.onLeave(MegaDefeatClient::reset);
        ClientTickEvents.END_CLIENT_TICK.register(mc -> guard("tick", () -> tick(mc)));
        WorldRenderEvents.AFTER_ENTITIES.register(context -> guard("stone", () -> renderStone(context)));
        WorldRenderEvents.LAST.register(context -> guard("light", () -> renderLight(context)));
        CutsceneFov.register("mega defeat", CutsceneFov.BASE_ORDER - 9, gameFov -> {
            SceneCamera camera = guard("lens", MegaDefeatClient::getCamera);
            if (camera == null) return CutsceneFov.OFF;
            return camera.fov();
        });
    }

    private static <T> @Nullable T guard(String part, Supplier<T> job) {
        if (stage == Stage.NONE) return null;
        try {
            return job.get();
        } catch (RuntimeException | LinkageError e) {
            RaidDenPlus.LOGGER.warn("The Mega raid's defeat scene failed ({}), going on without it", part, e);
            sceneFailed = true;
            switch (stage) {
                case ARENA -> askToCatch(null);
                case FADE -> startBlackScreen();
                case CATCH -> {}
                default -> finish();
            }
            return null;
        }
    }

    private static void guard(String part, Runnable job) {
        guard(part, () -> {
            job.run();
            return null;
        });
    }

    private static void begin(MegaWin.WinScenePacket payload) {
        Minecraft mc = Minecraft.getInstance();
        reset();
        if (payload.bossId() < 0) {
            SvRaidFxClient.clearAll();
            return;
        }
        if (mc.level == null || mc.player == null) return;

        scene = payload;
        sceneLevel = mc.level;
        stage = Stage.ARENA;
        start(0);
        guard("start", () -> {
            Vec3 bossPos = payload.bossPos();
            Vec3 toPlayer = payload.standPos().subtract(bossPos);
            Vec3 facing = DefeatScene.toFacing(toPlayer.x, toPlayer.z);
            standSpot = new DefeatScene.StandSpot(Math.hypot(toPlayer.x, toPlayer.z), toPlayer.y);
            bossSpot = new DefeatScene.Spot(bossPos, facing.x, facing.z);
            SvRaidFxClient.onWonOutside(bossPos, facing);
            useThirdPerson();
            playSound(MegaFightSounds.BOSS_DOWN);
            PokemonEntity boss = findPokemon(payload.bossId());
            if (boss != null) {
                HitStop.clear();
                // The boss would also die the normal way in the middle of the scene
                if (boss.getHealth() <= 0) boss.setHealth(1);
                boss.deathTime = 0;
                boss.setInvisible(false);
                boss.getEntityData().set(PokemonEntity.getMOVING(), false);
                boss.getEntityData().set(PokemonEntity.getPOSE_TYPE(), PoseType.STAND);
                holdInPlace(boss);
                megaBody = measureBody(boss, boss.yBodyRot);
                hasBeatenAnimation = MegaFightAnims.playFaint(boss);
            }
            if (megaBody == null) megaBody = new DefeatScene.Body(1.5, 1.5, 1.5, 1.5, 3);
            measuredMegaBody = megaBody;
        });
    }

    private static void start(double startFrame) {
        timesStarted++;
        startedAtNanos = SceneClock.nanos() - (long) (startFrame / EntranceScene.FPS * 1e9);
        lastFrame = startFrame - 1;
        lastMeasuredFrame = lastEasedFrame = startFrame;
    }

    private static double getFrame() {
        return (SceneClock.nanos() - startedAtNanos) / 1e9 * EntranceScene.FPS;
    }

    private static void askToCatch(@Nullable SceneCamera camera) {
        stopBuildup();
        MegaFightMusic.startWinTheme();
        CameraType previousCamera = previousCameraType;
        previousCameraType = null;
        stage = Stage.CATCH;
        RaidCamera.holdOutsideView(camera == null ? null : camera.toView(), previousCamera);
        sendStep(MegaWin.STEP_ASKED);
    }

    private static void startFade() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || stage == Stage.FADE || stage == Stage.BLACK) return;
        CameraType previousCamera = previousCameraType;
        if (stage != Stage.CATCH) reset();
        previousCameraType = previousCamera;
        sceneLevel = mc.level;
        stage = Stage.FADE;
        start(0);
    }

    private static void startBlackScreen() {
        stage = Stage.BLACK;
        start(0);
        SvRaidFxClient.clearAll();
        useThirdPerson();
        sendStep(MegaWin.STEP_BLACK);
    }

    private static void sendStep(int step) {
        if (ClientPlayNetworking.canSend(MegaWin.Step.TYPE)) ClientPlayNetworking.send(new MegaWin.Step(step));
    }

    private static void arriveOutside(MegaWin.OutsidePacket payload) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        if (stage != Stage.BLACK) {
            reset();
            SvRaidFxClient.clearAll();
            sceneFailed = true;
            stage = Stage.BLACK;
            useThirdPerson();
        }
        start(0);
        outsideInfo = payload;
        sceneLevel = mc.level;
        normalFormId = -1;
        ticksRendered = 0;
        guard("home", () -> megaStone = MegaStones.deserialize(payload.stone(), mc.level.registryAccess()));
    }

    private static float getYawTowards(double x, double z) {
        return (float) Math.toDegrees(Math.atan2(-x, z));
    }

    // The old angles get set too or it would take a tick to turn there
    private static void faceYaw(LivingEntity entity, float yaw) {
        entity.setYRot(yaw);
        entity.yRotO = yaw;
        entity.setXRot(0);
        entity.xRotO = 0;
        entity.setYHeadRot(yaw);
        entity.yHeadRotO = yaw;
        entity.setYBodyRot(yaw);
        entity.yBodyRotO = yaw;
    }

    private static void holdInPlace(@Nullable PokemonEntity entity) {
        if (entity == null) return;
        entity.setPos(bossSpot.pos());
        entity.xo = entity.xOld = bossSpot.pos().x;
        entity.yo = entity.yOld = bossSpot.pos().y;
        entity.zo = entity.zOld = bossSpot.pos().z;
        faceYaw(entity, getYawTowards(bossSpot.facingX(), bossSpot.facingZ()));
    }

    private static void reset() {
        stage = Stage.NONE;
        MegaFightMusic.stopSoon();
        scene = null;
        bossSpot = null;
        sceneLevel = null;
        normalFormId = -1;
        sceneFailed = hasBeatenAnimation = toldServerOver = stoneTaken = rewardsShown = false;
        turnDirection = 0;
        standSpot = new DefeatScene.StandSpot(0, 0);
        megaBody = normalBody = measuredMegaBody = measuredNormalBody = null;
        outsideInfo = null;
        outsideStage = null;
        megaStone = ItemStack.EMPTY;
        lastCameraPos = null;
        stopTrainerAnimation();
        trainerActor = null;
        stopBuildup();
        restoreCamera();
    }

    private static void restoreCamera() {
        if (previousCameraType != null) Minecraft.getInstance().options.setCameraType(previousCameraType);
        previousCameraType = null;
    }

    private static void stopTrainerAnimation() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (trainerCue != null && player != null) BattleAnims.endAct(player.getId());
        trainerCue = null;
    }

    private static void stopBuildup() {
        if (buildupEffect != null) buildupEffect.setStopped(true);
        buildupEffect = null;
    }

    private static void finish() {
        sendStep(MegaWin.STEP_BLACK);
        sendStep(MegaWin.STEP_OVER);
        reset();
    }

    public static double getStoneTuneSeconds() {
        if (stage == Stage.OUTSIDE && !megaStone.isEmpty()) return MegaFightMusic.STONE_TUNE_SECONDS;
        return 0;
    }

    private static void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null || mc.level != sceneLevel && (stage != Stage.BLACK || outsideInfo != null)) {
            reset();
            return;
        }

        useThirdPerson();
        double frame = getFrame();
        int startsBefore = timesStarted;
        switch (stage) {
            case ARENA -> {
                tickArena(mc, frame);
                if (frame >= DefeatScene.ASKED) {
                    askToCatch(bossSpot == null || megaBody == null ? null
                            : DefeatScene.getAskedCamera(bossSpot, getNormalBody(), standSpot));
                }
            }
            case CATCH -> putNormalFormToSleep(mc);
            case FADE -> {
                putNormalFormToSleep(mc);
                if (frame >= DefeatScene.BLACK_ENDS) startBlackScreen();
            }
            case BLACK -> tickBlackScreen(mc, frame / EntranceScene.FPS);
            case OUTSIDE -> tickOutside(mc, frame);
            case BACK -> {
                if (frame >= (turnDirection == 0 ? 2 * DefeatScene.DIP_FRAMES : DefeatScene.RETURN_FRAMES)) finish();
            }
            default -> {}
        }
        if (startsBefore == timesStarted) lastFrame = frame;
    }

    private static void tickArena(Minecraft mc, double frame) {
        PokemonEntity boss = findPokemon(scene.bossId());
        if (boss != null && hasBeatenAnimation) MegaFightAnims.stayDown(boss);
        else if (boss != null && frame >= 30) MegaFightAnims.playAsleep(boss);
        if (frame > DefeatScene.LIGHT_STARTS - 20) putNormalFormToSleep(mc);
        if (hasJustReached(frame, DefeatScene.CHANGE - DefeatScene.SOUND_LEAD)) playSound(MegaFightSounds.BOSS_DEFEAT);
        if (hasJustReached(frame, DefeatScene.TUNE_STARTS)) MegaFightMusic.startWinTheme();
        if (buildupEffect == null && frame >= DefeatScene.CHARGE_STARTS && frame < BUILDUP_END_FRAME) startBuildup(mc);
        else if (buildupEffect != null && frame >= BUILDUP_END_FRAME) buildupEffect.setStopped(true);
    }

    private static void putNormalFormToSleep(Minecraft mc) {
        if (sceneFailed || scene == null) return;
        if (findPokemon(normalFormId) == null) {
            for (PokemonEntity entity : mc.level.getEntitiesOfClass(PokemonEntity.class,
                    new AABB(scene.bossPos(), scene.bossPos()).inflate(2.5))) {
                if (entity.getId() == scene.bossId() || entity.getOwnerUUID() != null || entity.isRemoved()) continue;
                normalFormId = entity.getId();
                break;
            }
        }
        PokemonEntity entity = findPokemon(normalFormId);
        if (entity != null) MegaFightAnims.playAsleep(entity);
    }

    private static void tickBlackScreen(Minecraft mc, double seconds) {
        if (outsideInfo == null) {
            if (seconds > OUTSIDE_TIMEOUT_SECONDS) finish();
            return;
        }
        if (outsideStage == null) {
            if (seconds > RENDER_TIMEOUT_SECONDS || MegaEntranceClient.areChunksLoaded(mc.level, mc.player, CHUNK_RADIUS)) {
                findOutsideStage(mc);
            }
            return;
        }
        if (mc.levelRenderer.hasRenderedAllSections()) ticksRendered++;
        else ticksRendered = 0;
        if (ticksRendered < RENDERED_TICKS_NEEDED && seconds < RENDER_TIMEOUT_SECONDS) return;
        stage = Stage.OUTSIDE;
        start(outsideStage.getStartFrame());
    }

    private static void findOutsideStage(Minecraft mc) {
        Vec3 denPos = outsideInfo.denPos();
        boolean isRightHanded = mc.player.getMainArm() == HumanoidArm.RIGHT;
        outsideStage = new DefeatPlace(mc.level).createStage(mc.player.position(), denPos,
                isRightHanded);
        if (megaStone.isEmpty() || sceneFailed) {
            outsideStage = new DefeatScene.TrainerSpot(outsideStage.feet(), outsideStage.facingX(), outsideStage.facingZ(), null, null,
                    0, 0, 0, 0);
        } else {
            faceYaw(mc.player, getYawTowards(outsideStage.facingX(), outsideStage.facingZ()));
        }
        trainerActor = new DefeatActor(mc.player.getSkin().model() == PlayerSkin.Model.SLIM, isRightHanded);
        FX.stoneFall = outsideStage.stoneFall();
    }

    private static void tickOutside(Minecraft mc, double frame) {
        if (frame >= DefeatScene.ARM_LOWERED) stopTrainerAnimation();
        if (!megaStone.isEmpty()) {
            if (outsideStage.stonePoint() != null) {
                if (hasJustReached(frame, Math.max(0, outsideStage.getStartFrame()))) {
                    playSound(MegaFightSounds.STONE_LIGHT);
                    MegaFightMusic.playStoneFormsTune();
                }
                if (hasJustReached(frame, DefeatScene.FLASH - 1)) playSound(MegaFightSounds.STONE_FORMS);
            }
            if (outsideStage.cameraDistance() > 0 && hasJustReached(frame, DefeatScene.TRAINER_SHOWN - 9)) {
                playSound(MegaFightSounds.STONE_COMES);
            }
            if (hasJustReached(frame, Math.min(DefeatScene.STONE_HELD, outsideStage.getEndFrame()))) MegaFightMusic.playStoneTune();
            if (!stoneTaken && frame >= Math.min(DefeatScene.FIST_CLOSED, outsideStage.getEndFrame())) {
                stoneTaken = true;
                sendStep(MegaWin.STEP_TAKEN);
            }
        }

        if (frame < outsideStage.getEndFrame()) return;

        if (!toldServerOver) {
            toldServerOver = true;
            sendStep(MegaWin.STEP_OVER);
        }
        if (SvRaidWinClient.isShowing()) {
            rewardsShown = true;
        } else if (rewardsShown || frame > outsideStage.getEndFrame() + REWARDS_TIMEOUT_FRAMES) {
            stopTrainerAnimation();
            SceneCamera ownCamera = getOwnCamera(mc);
            if (ownCamera == null) turnDirection = 0;
            else turnDirection = new DefeatPlace(mc.level).findWayBack(outsideStage, ownCamera);
            stage = Stage.BACK;
            start(0);
            if (DefeatScene.getOutsideCamera(frame, outsideStage) == null) finish();
        }
    }

    private static @Nullable SceneCamera getOwnCamera(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (previousCameraType == CameraType.THIRD_PERSON_FRONT) return null;
        Vec3 pos = player.getEyePosition();
        if (previousCameraType != CameraType.FIRST_PERSON) {
            Vec3 posBehind = pos.subtract(player.getViewVector(1).scale(4 * player.getScale()));
            double clearFraction = new DefeatPlace(mc.level).getClearAmount(pos, posBehind);
            pos = pos.lerp(posBehind, clearFraction < 1 ? Math.max(0, clearFraction - 0.03) : 1);
        }
        return new SceneCamera(pos, player.getYRot(), player.getXRot(), mc.options.fov().get());
    }

    private static boolean hasJustReached(double frame, double targetFrame) {
        return lastFrame < targetFrame && frame >= targetFrame;
    }

    private static void playSound(SoundEvent sound) { MegaEntranceClient.playSound(sound, 1, 1); }

    private static DefeatScene.@Nullable Body measureBody(PokemonEntity entity, float yaw) {
        double[] extents = MegaEntranceClient.measureExtents(entity, yaw);
        if (extents == null) return null;
        double height = Math.max(0.3, entity.getBbHeight());
        double limit = 5 * height + Math.max(0.3, entity.getBbWidth());
        return new DefeatScene.Body(Mth.clamp(extents[0], 0.1, limit), Mth.clamp(extents[1], 0.1, limit), Mth.clamp(extents[4], 0.1, limit),
                Mth.clamp(extents[5], 0.1, limit), Mth.clamp(extents[3], 0.2, 5 * height));
    }

    private static void updateBodies(double frame) {
        boolean isMega = DefeatScene.isMegaShown(frame);
        PokemonEntity entity = findPokemon(isMega ? scene.bossId() : normalFormId);
        if (entity != null && frame - lastMeasuredFrame >= MEASURE_INTERVAL_FRAMES) {
            lastMeasuredFrame = frame;
            DefeatScene.Body body = measureBody(entity, getYawTowards(bossSpot.facingX(), bossSpot.facingZ()));
            if (body != null && isMega) {
                measuredMegaBody = body;
            } else if (body != null) {
                if (normalBody == null || frame < DefeatScene.CHANGE + 4) normalBody = body;
                measuredNormalBody = body;
            }
        }
        megaBody = megaBody.easeTo(measuredMegaBody, frame - lastEasedFrame);
        if (normalBody != null) normalBody = normalBody.easeTo(measuredNormalBody, frame - lastEasedFrame);
        lastEasedFrame = frame;
    }

    private static DefeatScene.Body getNormalBody() {
        if (normalBody == null) return megaBody;
        return normalBody;
    }
    public static boolean isActive() { return stage != Stage.NONE && stage != Stage.CATCH; }
    public static boolean isCoveringScreen() { return stage == Stage.BLACK; }

    public static double getBlackOpacity() {
        return switch (stage) {
            case NONE, ARENA, CATCH -> 0;
            case FADE -> DefeatScene.getBlackness(getFrame());
            case BLACK -> 1;
            case OUTSIDE -> DefeatScene.getFadeIn(getFrame() - outsideStage.getStartFrame());
            case BACK -> turnDirection != 0 ? 0 : 1 - EntranceScene.ease(Math.abs(getFrame() - DefeatScene.DIP_FRAMES), 0.5,
                    DefeatScene.DIP_FRAMES);
        };
    }

    public static void renderBossBar(GuiGraphics graphics) {
        if (stage != Stage.ARENA) return;
        double frame = getFrame();
        if (frame < DefeatScene.BAR_GONE) {
            guard("bar", () -> MegaBossBar.renderBossBar(graphics,
                    EntranceScene.ease(frame, DefeatScene.BAR_GONE - 6, DefeatScene.BAR_GONE)));
        }
    }

    public static float getDarkness() {
        if (stage == Stage.ARENA) return (float) DefeatScene.getDarkness(getFrame());
        return 0;
    }

    static void useThirdPerson() {
        if (stage == Stage.NONE || stage == Stage.CATCH || stage == Stage.FADE || stage == Stage.BACK && getCamera() == null) return;
        Minecraft mc = Minecraft.getInstance();
        CameraType cameraType = mc.options.getCameraType();
        if (cameraType == CameraType.THIRD_PERSON_BACK) return;
        if (previousCameraType == null) previousCameraType = cameraType;
        mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
    }

    private static @Nullable SceneCamera getCamera() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.level != sceneLevel) return null;

        double frame = getFrame();
        return switch (stage) {
            case ARENA -> bossSpot == null || megaBody == null ? null
                    : DefeatScene.getArenaCamera(frame, bossSpot, megaBody, getNormalBody(), standSpot,
                    mc.getWindow().getWidth() / (double) Math.max(1, mc.getWindow().getHeight()));
            case BLACK, OUTSIDE -> outsideStage == null ? null
                    : DefeatScene.getOutsideCamera(stage == Stage.OUTSIDE ? frame : outsideStage.getStartFrame(), outsideStage);
            case BACK -> {
                SceneCamera ownCamera = turnDirection == 0 ? null : getOwnCamera(mc);
                if (ownCamera != null) {
                    yield DefeatScene.getReturnCamera(Math.min(1, frame / DefeatScene.RETURN_FRAMES), outsideStage, ownCamera,
                            turnDirection);
                }
                yield frame < DefeatScene.DIP_FRAMES ? DefeatScene.getOutsideCamera(DefeatScene.STONE_HELD, outsideStage) : null;
            }
            default -> null;
        };
    }

    public static SvRaidIntroClient.@Nullable View getView() {
        return guard("camera", () -> {
            boolean isInArena = stage == Stage.ARENA && Minecraft.getInstance().level == sceneLevel && bossSpot != null && megaBody != null;
            if (isInArena) {
                holdInPlace(findPokemon(scene.bossId()));
                holdInPlace(findPokemon(normalFormId));
                updateBodies(getFrame());
            }
            SceneCamera camera = getCamera();
            SvRaidIntroClient.View view = camera == null ? null : camera.toView();
            lastCameraPos = view == null ? null : view.position();
            if (isInArena && lastCameraPos != null && buildupEffect != null) moveBuildup();
            if (stage == Stage.OUTSIDE) animateTrainer(getFrame());
            if (stage == Stage.BACK && view == null) restoreCamera();
            return view;
        });
    }

    public static boolean shouldHide(Entity entity) {
        if (stage == Stage.NONE || MegaEntranceClient.isMeasuring()) return false;

        if (outsideInfo == null) {
            if (scene == null) return false;
            double frame = stage == Stage.ARENA ? getFrame() : DefeatScene.ASKED;
            if (entity.getId() == scene.bossId()) return !DefeatScene.isMegaShown(frame);
            if (stage != Stage.ARENA) return false;
            if (entity.getId() == normalFormId) return DefeatScene.isMegaShown(frame);
            return entity instanceof PokemonEntity || entity instanceof Player && frame < DefeatScene.CAMERA_TURNS;
        }

        if (outsideStage == null || lastCameraPos == null) return false;
        boolean isSelf = entity == Minecraft.getInstance().player;
        if (stage == Stage.BACK && isSelf) {
            return lastCameraPos.distanceToSqr(entity.getEyePosition()) < HIDE_SELF_DISTANCE * HIDE_SELF_DISTANCE;
        }
        double sceneFrame;
        if (stage == Stage.OUTSIDE) sceneFrame = getFrame();
        else if (stage == Stage.BACK) sceneFrame = DefeatScene.STONE_HELD;
        else sceneFrame = outsideStage.getStartFrame();
        double frame = outsideStage.getShownFrame(sceneFrame);
        boolean showsOnlyStone = frame < DefeatScene.TRAINER_SHOWN && outsideStage.stonePoint() != null;
        if (isSelf) return showsOnlyStone;
        Vec3 target = showsOnlyStone ? outsideStage.stonePoint() : outsideStage.pointAt(0, 0, 1.2);
        Vec3 toTarget = target.subtract(lastCameraPos);
        Vec3 pos = entity.position().add(0, entity.getBbHeight() / 2, 0).subtract(lastCameraPos);
        double progress = Mth.clamp(pos.dot(toTarget) / Math.max(1e-6, toTarget.lengthSqr()), 0, 1);
        return pos.subtract(toTarget.scale(progress)).length() < 0.5 + 0.6 * Math.max(entity.getBbWidth(), entity.getBbHeight());
    }

    private static boolean isBeatenBoss(Entity entity) {
        return stage == Stage.ARENA && !MegaEntranceClient.isMeasuring() && scene != null
                && (entity.getId() == scene.bossId() || entity.getId() == normalFormId);
    }

    public static float getLight(Entity entity) {
        if (isBeatenBoss(entity)) return (float) DefeatScene.getLight(getFrame());
        return 0;
    }

    public static float getEdgeLight(Entity entity) {
        if (isBeatenBoss(entity)) return (float) DefeatScene.getEdgeLight(getFrame());
        return 0;
    }

    static @Nullable Entity getHazedEntity() {
        if (stage != Stage.ARENA || scene == null) return null;
        PokemonEntity entity = findPokemon(scene.bossId());
        if (entity != null) return entity;
        return findPokemon(normalFormId);
    }

    static double getHaze() {
        if (stage == Stage.ARENA) return DefeatScene.getHaze(getFrame());
        return 0;
    }

    private static void animateTrainer(double frame) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (trainerActor == null || player == null || outsideStage.cameraDistance() <= 0 || frame < DefeatScene.TRAINER_SHOWN - 8
                || frame >= DefeatScene.ARM_LOWERED) {
            return;
        }
        if (trainerCue == null) trainerCue = new SceneActor.Cue(trainerActor);
        Vec3 toStone = getStone(frame).pos().subtract(outsideStage.feet());
        double ahead = toStone.x * outsideStage.facingX() + toStone.z * outsideStage.facingZ();
        double right = toStone.z * outsideStage.facingX() - toStone.x * outsideStage.facingZ();
        double up = toStone.y - DefeatScene.EYE_HEIGHT;
        float facing = getYawTowards(outsideStage.facingX(), outsideStage.facingZ());
        trainerCue.update(Math.max(DefeatScene.TRAINER_SHOWN, frame), Math.toDegrees(Math.atan2(right, Math.max(0.1, ahead))),
                -Math.toDegrees(Math.atan2(up, Math.max(0.1, Math.hypot(ahead, right)))), facing);
        faceYaw(player, facing);
        BattleAnims.playAct(player.getId(), trainerCue);
    }

    private static Vec3 getPalmPos(double frame) {
        Vec3 palm = trainerActor.getStoneTarget(Math.max(DefeatScene.TRAINER_SHOWN, frame));
        return outsideStage.pointAt(palm.z, palm.x, palm.y);
    }

    private static DefeatFx.Stone getStone(double frame) {
        Vec3 palm = getPalmPos(frame);
        return DefeatFx.getStone(frame, outsideStage.stonePoint() == null ? palm : outsideStage.stonePoint(), palm,
                outsideStage.stoneFall());
    }

    private static boolean isStoneVisible(double frame) {
        return stage == Stage.OUTSIDE && trainerActor != null && !megaStone.isEmpty()
                && (frame < DefeatScene.TRAINER_SHOWN ? outsideStage.stonePoint() != null : outsideStage.cameraDistance() > 0);
    }

    private static void renderStone(WorldRenderContext context) {
        if (stage != Stage.OUTSIDE || context.consumers() == null || context.matrixStack() == null) return;

        Minecraft mc = Minecraft.getInstance();
        double frame = outsideStage.getShownFrame(getFrame());
        if (!isStoneVisible(frame) || frame >= DefeatScene.ARM_LOWERED || mc.player == null || hasStoneInHand(mc.player)) return;
        DefeatFx.Stone stone = getStone(frame);
        if (stone.opacity() <= 0) return;
        Vec3 cameraPos = context.camera().getPosition();
        Vec3 offset = stone.pos().subtract(cameraPos);
        Matrix3f rotation = trainerActor.getStoneRotation(frame, outsideStage, stone.pos(), cameraPos);
        PoseStack pose = context.matrixStack();
        pose.pushPose();
        pose.translate(offset.x, offset.y, offset.z);
        pose.mulPose(new Quaternionf().setFromNormalized(rotation));
        pose.scale((float) stone.size(), (float) stone.size(), (float) stone.size());
        mc.getItemRenderer().renderStatic(megaStone, ItemDisplayContext.NONE, getStoneLight(mc, frame), OverlayTexture.NO_OVERLAY, pose,
                context.consumers(), mc.level, 0);
        pose.popPose();
    }

    private static int getStoneLight(Minecraft mc, double frame) {
        BlockPos eyePos = BlockPos.containing(mc.player.getEyePosition());
        float fade = (float) EntranceScene.ease(frame, DefeatScene.FIST_CLOSED - 6, DefeatScene.FIST_CLOSED);
        return LightTexture.pack(Math.round(Mth.lerp(fade, 15, mc.level.getBrightness(LightLayer.BLOCK, eyePos))),
                Math.round(Mth.lerp(fade, 15, mc.level.getBrightness(LightLayer.SKY, eyePos))));
    }

    public static boolean hasEmptyHand(Entity entity) {
        return stage == Stage.OUTSIDE && !megaStone.isEmpty() && entity == Minecraft.getInstance().player && !hasStoneInHand(entity);
    }

    public static boolean hasStoneInHand(Entity entity) {
        LocalPlayer player = Minecraft.getInstance().player;
        return (stage == Stage.OUTSIDE || stage == Stage.BACK) && stoneTaken && !megaStone.isEmpty() && entity == player
                && player.getMainHandItem().is(megaStone.getItem());
    }

    private static void renderLight(WorldRenderContext context) {
        if (stage != Stage.ARENA && stage != Stage.OUTSIDE) return;

        double[] cameraPos = toArray(context.camera().getPosition());
        double frame = getFrame();
        double strength = 1;
        if (stage == Stage.ARENA) {
            if (bossSpot == null || megaBody == null || frame < DefeatScene.CHARGE_STARTS) return;
            FX.drawArena(frame, DefeatScene.createLitBoss(bossSpot, megaBody, getNormalBody()), cameraPos);
            strength = DefeatScene.getEffectsLeft(frame);
        } else {
            frame = outsideStage.getShownFrame(frame);
            if (!isStoneVisible(frame)) return;
            Vec3 palm = getPalmPos(frame);
            FX.drawStoneLight(frame, outsideStage.stonePoint() == null ? palm : outsideStage.stonePoint(), palm, outsideStage.facingX(),
                    outsideStage.facingZ(), cameraPos);
        }

        FX.smokeBatch.draw("mega_defeat_light", ScenePen.TEXTURE, RaidRender.Blend.TRANSLUCENT, strength);
        FX.glow.draw("mega_defeat_light", ScenePen.TEXTURE, RaidRender.Blend.LIGHTNING, strength);
        FX.pixels.draw("mega_defeat_light", ScenePen.TEXTURE, RaidRender.Blend.TRANSLUCENT, strength);
    }

    private static void startBuildup(Minecraft mc) {
        BedrockParticleOptions effect = BedrockParticleOptionsRepository.INSTANCE.getEffect(MegaEvolveFx.getEffectId("buildup"));
        if (effect == null) return;
        double size = Math.max(1, 0.6 * Math.max(megaBody.height(), Math.max(megaBody.getWidth(), megaBody.getDepth())));
        buildupEffect = ParticleStorm.Companion.createAtPosition(mc.level, effect, getBossMiddle());
        buildupEffect.getRuntime().getEnvironment().query.addFunction("entity_size", params -> new DoubleValue(size));
        buildupEffect.getEmitterSpaceMatrix().updateMatrix(new Matrix4f());
        buildupEffect.getEmitterSpaceMatrix().updatePosition(getBossMiddle());
        buildupEffect.spawn();
    }

    private static Vec3 getBossMiddle() {
        return bossSpot.getMiddle(megaBody, 0.5 * megaBody.height() - 1);
    }

    private static void moveBuildup() {
        buildupEffect.getEmitterSpaceMatrix().updatePosition(getBossMiddle());
        for (SnowstormParticle particle : List.copyOf(buildupEffect.getParticles())) {
            if (lastCameraPos.distanceToSqr(particle.getX(), particle.getY(), particle.getZ()) < 9) particle.remove();
        }
    }
}
