package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.pokeball.PokeBalls;
import com.cobblemon.mod.common.entity.pokeball.EmptyPokeBallEntity;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokeball.PokeBall;
import com.mojang.blaze3d.platform.Window;
import dev.raiddenplus.LeftWorld;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.arena.*;
import dev.raiddenplus.battleanim.BattleBall;
import dev.raiddenplus.battleanim.SendOutFx;
import dev.raiddenplus.battleanim.gestures.DynamaxGesture;
import dev.raiddenplus.mega.DynamaxPalette;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.Reader;
import java.util.List;
import java.util.Map;

import static dev.raiddenplus.compat.MaxCatchScene.*;

public final class MaxCatchClient {
    public interface BallDraw {
        void draw(PokeBall ball, boolean isGiant, Vec3 pos, double yaw, double pitch, double roll, double scale,
                double @Nullable [] lidAngles);
    }

    private record CaptureEffect(double seconds, String id) {}

    private static final List<CaptureEffect> CAPTURE_EFFECTS = List.of(new CaptureEffect(0.0417, "capturesparks"),
            new CaptureEffect(0.0417, "capturestar"), new CaptureEffect(0.125, "afterspark"));
    private static final List<CaptureEffect> ANCIENT_CAPTURE_EFFECTS = List.of(new CaptureEffect(0.0417, "hisuisendspark"),
            new CaptureEffect(0.0833, "hisuipuff"), new CaptureEffect(0.125, "hisuitrail"), new CaptureEffect(0.4583, "hisuispark"),
            new CaptureEffect(0.4583, "hisuicapturestar"), new CaptureEffect(0.5, "hisuiafterspark"));
    private static final int[][] THROW_SOUNDS = {{442, 5}, {452, 6}, {465, 7}, {560, 8}, {708, 9}};
    private static final int[] SHAKE_SOUNDS = {14, 13, 16};
    private static final int RED = 0xFF2A60;
    private static final int PINK = 0xFF8CC8;
    private static final double OPEN_SECONDS = 0.4167;
    private static final double SHUT_SECONDS = 0.2083;
    private static final double[][] OPEN_KEYS = {{0, 0, 0, 0}, {0.0833, 15, -5, 5}, {0.1667, -10, 50, -100}, {0.2083, -1.9, 55, -105},
            {0.3333, 22.5, 43, -84}, {OPEN_SECONDS, 22.5, 35, -70}};
    private static final double[][] SHUT_KEYS = {{0, 22.5, 35, -70}, {0.0833, 7.5, 40, -80}, {0.125, 0, 17.5, -39}, {0.1667, 0, -5, 2.5},
            {SHUT_SECONDS, 0, 0, 0}};

    private static @Nullable MaxCatchScene currentScene;
    private static @Nullable CatchTracks cameraTracks;
    private static boolean drawFailed;

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(MaxCatch.Play.TYPE, (payload, context) -> start(payload));
        ClientTickEvents.END_CLIENT_TICK.register(MaxCatchClient::tick);
        LeftWorld.onLeave(() -> {
            finish();
            MaxCatchRocks.clear();
        });
        WorldRenderEvents.AFTER_ENTITIES.register(ArenaFx::submitMaxCatch);
        ClientTickEvents.END_CLIENT_TICK.register(MaxCatchRocks::tick);
        WorldRenderEvents.AFTER_ENTITIES.register(MaxCatchRocks::submit);
    }

    private static CatchTracks loadTracks() {
        try (Reader reader = Minecraft.getInstance().getResourceManager().openAsReader(RaidDenPlus.id("max_raid/catch_cameras.json"))) {
            return CatchTracks.read(reader);
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.error("Couldn't read the Max capture cameras", e);
            return new CatchTracks();
        }
    }

    private static void start(MaxCatch.Play play) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        if (cameraTracks == null) cameraTracks = loadTracks();
        if (currentScene != null) finish();
        MaxCatchRocks.clear();
        drawFailed = false;
        currentScene = new MaxCatchScene(mc.level, mc.player, play, cameraTracks);
        ThirdPerson.hold(mc);
    }

    private static void finish() {
        currentScene = null;
        ThirdPerson.release(Minecraft.getInstance());
    }

    static void onRewardsShown() {
        if (currentScene != null && !currentScene.play.isPreview()) finish();
    }

    private static void tick(Minecraft mc) {
        MaxCatchScene scene = currentScene;
        if (scene == null) return;
        if (mc.level == null || mc.player == null || mc.level != scene.level) {
            finish();
            return;
        }

        ThirdPerson.hold(mc);
        double frame = scene.getFrame();
        if (frame < MaxCatch.SECOND_SHOT_START) turnPlayer(mc, scene.yaw);
        playSounds(scene, frame);
        MaxCatchRocks.update(frame, BALL_LANDS, scene.ground, scene.feet.y, scene.getGroundCameraPos().subtract(scene.ground),
                scene.bigBallRadius);
        if (!scene.hasEnded && scene.isOver(frame)) {
            if (scene.play.isPreview()) {
                finish();
                return;
            }
            scene.hasEnded = true;
            scene.endedAt = System.nanoTime();
        }
        if (scene.hasEnded && (System.nanoTime() - scene.endedAt) / 1e9 > 8) finish();
    }

    private static void playSounds(MaxCatchScene scene, double frame) {
        int scenePart = scene.getPart(frame);
        double partFrame = scene.getPartFrame(frame, scenePart);
        if (scenePart == 0) {
            for (Map.Entry<String, double[]> sound : ShowSounds.getDynamaxGestureSounds()) {
                double startFrame = SCENE_START + (sound.getValue()[0] - GESTURE_START_SECONDS) * FPS;
                if (sound.getValue()[0] < GESTURE_START_SECONDS - 1e-6 || frame < startFrame || !scene.playedSounds.add(sound.getKey())) {
                    continue;
                }
                if (frame - startFrame <= 0.3 * FPS) playSound(RaidDenPlus.id(sound.getKey()), (float) sound.getValue()[1]);
            }
            for (int[] sound : THROW_SOUNDS) playOnce(scene, "nage" + sound[1], "catch_nage" + sound[1], frame >= sound[0]);
        } else if (scenePart != RESULT_PART) {
            playOnce(scene, "shake" + scenePart, "catch_shake", partFrame >= SHAKE_SOUNDS[scenePart - 1]);
        } else if (scene.play.isSuccess()) {
            playCaptureEffects(scene, scene.getBall(frame), (partFrame - CAPTURE_CLICK) / FPS);
            playOnce(scene, "success", "catch_success", partFrame >= 25);
        } else {
            playOnce(scene, "failure", "catch_failure", partFrame >= 4);
        }
    }

    private static void playOnce(MaxCatchScene scene, String key, String sound, boolean isDue) {
        if (isDue && scene.playedSounds.add(key)) SvRaidIntroClient.playMaxRaidSound(sound);
    }

    private static void playSound(ResourceLocation sound, float volume) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvent.createVariableRangeEvent(sound), 1f, volume));
    }

    private static void playCaptureEffects(MaxCatchScene scene, Ball ball, double seconds) {
        if (seconds < 0) return;
        boolean isAncient = scene.ball.getName().getPath().startsWith("ancient");
        String sound = isAncient ? "poke_ball.capture_succeeded.ancient" : "poke_ball.capture_succeeded";
        if (seconds >= (isAncient ? 0 : 0.034) && scene.playedSounds.add("captured")) playSound(cobblemonId(sound), 1f);
        for (CaptureEffect effect : isAncient ? ANCIENT_CAPTURE_EFFECTS : CAPTURE_EFFECTS) {
            if (seconds >= effect.seconds && scene.playedSounds.add(effect.id)) {
                SendOutFx.playEffect(cobblemonId(effect.id), isAncient ? ball.pos().add(0, ball.radius(), 0) : ball.pos());
            }
        }
    }

    private static ResourceLocation cobblemonId(String path) {
        return ResourceLocation.fromNamespaceAndPath("cobblemon", path);
    }

    static void turnPlayer(Minecraft mc, float yaw) {
        if (mc.player == null) return;
        mc.player.setYRot(yaw);
        mc.player.yRotO = yaw;
        mc.player.setYHeadRot(yaw);
        mc.player.yHeadRotO = yaw;
        mc.player.setYBodyRot(yaw);
        mc.player.yBodyRotO = yaw;
    }

    static boolean isViewClear(Minecraft mc, Vec3 camera, Vec3 target) {
        if (mc.level == null) return true;
        BlockPos pos = BlockPos.containing(camera);
        return mc.level.getBlockState(pos).getCollisionShape(mc.level, pos).isEmpty()
                && findBlockBetween(mc.level, camera, target).getType() == HitResult.Type.MISS;
    }

    static HitResult findBlockBetween(Level level, Vec3 from, Vec3 to) {
        return level.clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty()));
    }

    static double getAspectRatio() {
        Window window = Minecraft.getInstance().getWindow();
        if (window.getScreenHeight() > 0) return (double) window.getScreenWidth() / window.getScreenHeight();
        return 16.0 / 9.0;
    }

    public static boolean isPlaying() { return currentScene != null; }
    public static boolean isDrawing() { return currentScene != null && !drawFailed; }

    static SvRaidFxClient.@Nullable View getCameraView() {
        if (currentScene == null) return null;
        double frame = currentScene.getFrame();
        Cam camera = currentScene.getCamera(frame, currentScene.getBall(frame));
        currentScene.currentCamera = camera;
        return RaidCamera.lookFrom(camera.pos(), camera.pos().add(camera.direction().scale(10)));
    }

    static double getFov() {
        if (currentScene == null || currentScene.currentCamera == null) return 40;
        return currentScene.currentCamera.fov();
    }

    private static @Nullable MaxCatchScene findScene(Entity entity) {
        if (currentScene != null && entity.getId() == currentScene.play.entityId()) return currentScene;
        return null;
    }

    static boolean isBeingCaught(Entity entity) { return findScene(entity) != null; }

    public static boolean shouldHideHands(int entity) {
        Minecraft mc = Minecraft.getInstance();
        return currentScene != null && mc.player != null && entity == mc.player.getId()
                && currentScene.getFrame() < MaxCatch.SECOND_SHOT_START;
    }

    public static boolean shouldHide(Entity entity) {
        if (currentScene == null) return false;
        if (entity.getId() == currentScene.play.entityId()) return currentScene.getFrame() >= INTO_BALL;
        if (entity instanceof EmptyPokeBallEntity thrownBall && thrownBall.getOwner() == Minecraft.getInstance().player) return true;
        if (!(entity instanceof PokemonEntity pokemon) || currentScene.currentCamera == null) return false;
        if (!currentScene.hiddenPokemon.contains(pokemon.getId()) && !isInTheWay(pokemon, currentScene.currentCamera)) return false;
        currentScene.hiddenPokemon.add(pokemon.getId());
        return true;
    }

    public static boolean mustRender(Entity entity) {
        MaxCatchScene scene = findScene(entity);
        if (scene == null) return false;
        double frame = scene.getFrame();
        return frame >= ABSORB_START && frame < INTO_BALL;
    }

    public static double @Nullable [] getPull(Entity entity, float partial) {
        MaxCatchScene scene = findScene(entity);
        if (scene == null) return null;
        double frame = scene.getFrame();
        if (frame < ABSORB_START || frame >= INTO_BALL) return null;
        Vec3 toBall = scene.getBall(frame).pos().subtract(entity.getPosition(partial));
        return new double[]{toBall.x, toBall.y, toBall.z, getPokemonScale(frame)};
    }

    static float @Nullable [] getGlow(Entity entity) {
        MaxCatchScene scene = findScene(entity);
        if (scene == null) return null;
        double frame = scene.getFrame();
        if (frame < PULL_START || frame >= INTO_BALL) return null;
        return new float[]{frame >= SHINE_START && frame < ABSORB_START ? PINK : RED,
                (float) (1 + 0.4 * easeSince(frame, PULL_START, 40) + 0.4 * easeSince(frame, SHINE_START, 16))};
    }

    public static int tintPulled(Entity entity, int colour) {
        MaxCatchScene scene = findScene(entity);
        if (scene == null) return colour;
        double frame = scene.getFrame();
        if (frame < PULL_START || frame >= INTO_BALL) return colour;
        double green = 1 - 0.12 * easeSince(frame, PULL_START, 40) - 0.1 * easeSince(frame, SHINE_START, 16)
                - 0.2 * easeSince(frame, ABSORB_START, 30);
        double blue = 1 - 0.08 * easeSince(frame, PULL_START, 40) - 0.02 * easeSince(frame, SHINE_START, 16)
                - 0.25 * easeSince(frame, ABSORB_START, 30);
        return scene.getPalette().shiftHue(colour & 0xFFFF0000 | (int) Math.round((colour >> 8 & 255) * green) << 8
                | (int) Math.round((colour & 255) * blue));
    }

    private static double @Nullable [] getLidAngles(double frame) {
        if (frame < BALL_OPENS || frame >= INTO_BALL + SHUT_SECONDS * FPS) return null;
        if (frame >= INTO_BALL) return interpolateKeys(SHUT_KEYS, (frame - INTO_BALL) / FPS);
        double seconds = (frame - BALL_OPENS) / FPS;
        if (seconds < OPEN_SECONDS) return interpolateKeys(OPEN_KEYS, seconds);
        double fast = Math.sin(Math.toRadians((seconds - OPEN_SECONDS) * 900));
        double slow = Math.sin(Math.toRadians((seconds - OPEN_SECONDS) * 90));
        return new double[]{22.5 - fast * 0.4 - slow * 2, 35, -70 + fast * 0.6 + slow * 3};
    }

    private static double[] interpolateKeys(double[][] keys, double seconds) {
        int next = 1;
        while (next < keys.length - 1 && seconds > keys[next][0]) next++;
        double[] previousKey = keys[next - 1];
        double[] nextKey = keys[next];
        double progress = (seconds - previousKey[0]) / (nextKey[0] - previousKey[0]);
        return new double[]{previousKey[1] + (nextKey[1] - previousKey[1]) * progress,
                previousKey[2] + (nextKey[2] - previousKey[2]) * progress, previousKey[3] + (nextKey[3] - previousKey[3]) * progress};
    }

    public static void draw(TransformStreaks.Sink sink, Vec3 camera, Vec3 eyeRight, Vec3 eyeUp, BallDraw drawBall) {
        MaxCatchScene scene = currentScene;
        if (scene == null) return;
        DynamaxPalette previousPalette = DynamaxPalette.use(scene.getPalette());
        try {
            draw(scene, sink, toArray(camera), toArray(eyeRight), toArray(eyeUp), drawBall);
        } catch (RuntimeException e) {
            drawFailed = true;
            RaidDenPlus.LOGGER.warn("Max catch drawing failed; the ball and its effects are off until the next one", e);
        } finally {
            DynamaxPalette.use(previousPalette);
        }
    }

    private static void draw(MaxCatchScene scene, TransformStreaks.Sink sink, double[] eye, double[] right, double[] up,
            BallDraw drawBall) {
        double frame = scene.getFrame();
        int scenePart = scene.getPart(frame);
        double partFrame = scene.getPartFrame(frame, scenePart);
        Ball ball = scene.getBall(frame);
        if (ball.isVisible()) {
            boolean isOwnBall;
            if (scenePart == 0) {
                isOwnBall = frame < MaxCatch.BALL_RELEASE
                    && DynamaxGesture.getGrowth((frame - SCENE_START) / FPS + GESTURE_START_SECONDS) < 0.04;
            } else {
                isOwnBall = scenePart == RESULT_PART
                    && scene.play.isSuccess() && partFrame >= CAPTURE_CLICK;
            }
            PokeBall shownBall = isOwnBall ? scene.ball : PokeBalls.INSTANCE.getPREMIER_BALL();
            double [] lidAngles = scenePart == 0 ? getLidAngles(frame) : null;
            drawBall.draw(shownBall, !isOwnBall, ball.pos(), ball.yaw(), ball.pitch(), ball.roll(), ball.radius() / BattleBall.CENTRE_HEIGHT,
                    lidAngles);
        }

        if (scenePart == 0 && frame >= PULL_START && frame < INTO_BALL) {
            double strength = 0.35 + 0.25 * easeSince(frame, PULL_START, 40) + 0.4 * easeSince(frame, SHINE_START, 30)
                    - easeSince(frame, INTO_BALL - 14, 14);
            MaxCatchFx.drawStreams(sink, getStreamStarts(scene, frame, ball.pos()), toArray(ball.pos()), 0.2 + 0.01 * scene.height,
                    (System.nanoTime() - scene.startTime) / 1e9, strength, scene.startTime + 3, eye, right, up);
        } else if (scenePart == RESULT_PART && !scene.play.isSuccess()) {
            MaxCatchFx.drawBreakOut(sink, toArray(ball.pos()), scene.bigBallRadius, partFrame / FPS, scene.startTime + 20, right, up);
        }
    }

    private static double[][] getStreamStarts(MaxCatchScene scene, double frame, Vec3 ball) {
        double[][] starts = new double[12][];
        Vec3 toBall = ball.subtract(scene.feet).multiply(1, 0, 1);
        for (int k = 0; k < starts.length; k++) {
            double angle = 2 * Math.PI * (k + 0.37 * hash(scene.startTime, k)) / starts.length;
            double distance = scene.width * 0.35 * (0.5 + 0.5 * hash(scene.startTime + 2, k));
            Vec3 offset = new Vec3(Math.cos(angle) * distance, 0, Math.sin(angle) * distance);
            Vec3 pos = scene.feet.add(offset).add(0, scene.height * (0.15 + 0.8 * hash(scene.startTime + 1, k)), 0);
            if (toBall.lengthSqr() > 1e-6 && offset.dot(toBall) < 0) pos = pos.add(toBall.normalize().scale(distance * 0.9));
            starts[k] = toArray(ball.add(pos.subtract(ball).scale(getPokemonScale(frame))));
        }
        return starts;
    }

    private static double hash(long first, long second) {
        long hash = first * 0x9E3779B97F4A7C15L + second * 0xC2B2AE3D27D4EB4FL;
        hash ^= hash >>> 31;
        hash *= 0x94D049BB133111EBL;
        hash ^= hash >>> 29;
        return (hash >>> 11) / (double) (1L << 53);
    }

    private static double[] toArray(Vec3 vector) { return new double[]{vector.x, vector.y, vector.z}; }
}
