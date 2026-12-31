package dev.raiddenplus.compat;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import static dev.raiddenplus.compat.SvRaidFxRenderer.ease;

public final class RaidCamera {
    static final double NORMAL_HEIGHT = 1.6;
    private static final double CAMERA_FOV = 40;

    // The camera shots for Tera raids. Frame, position, then which way it looks, all from the player or their Pokemon
    private static final double[][][] TERA_SHOTS = {
            {{0, -0.04, 1.37, 1.26, 0.02, -0.17, -0.99}, {73, 0.02, 0.91, 1.99, -0.07, 0.23, -0.97},
                    {145, 0.02, 0.91, 1.99, -0.07, 0.23, -0.97}},
            {{0, -0.27, 1.37, 0.97, -0.03, 0.14, -0.99}, {74, -0.27, 1.37, 0.97, -0.03, 0.14, -0.99},
                    {147, -1.76, 1.0, 0.22, 0.96, 0.03, -0.27}},
            {{0, 0, 0.03, 1.22, 0, 0.39, -0.92}, {111, 0, 0.46, 4.49, 0, 0.22, -0.98}, {221, 0, 0.44, 4.31, 0, 0.25, -0.97}},
            {{0, -1.03, 0, 0.43, 0.41, -0.46, -0.79}, {205, -0.38, 1.06, 3.29, -0.11, -0.05, -0.99}, {409, 0, 0, 4, 0, -0.17, -0.99}}};
    private static final double[] TERA_CUT_FRAMES = {0, 146, 294, 516, 907};
    private static final double[] TERA_START_FOVS = {17.6, 19.8, 20.9, 14.9};
    private static final double[] TERA_END_FOVS = {29.7, 36.0, 46.6, 42.6};
    static @Nullable SvRaidFxClient.View heldView;
    static @Nullable Vec3 lastCameraPos;
    static @Nullable Vec3 lastLookTarget;
    static @Nullable CameraType cameraBefore;
    static @Nullable CameraType cameraBeforeThrow;
    static long heldSince;

    private RaidCamera() {}

    public static void holdOutsideView(SvRaidIntroClient.@Nullable View view, @Nullable CameraType previousCamera) {
        if (cameraBefore == null) cameraBefore = previousCamera;
        heldView = view == null ? null : new SvRaidFxClient.View(view.position(), view.yaw(), view.pitch());
        heldSince = SceneClock.nanos();
        if (view == null) restoreCamera();
    }

    static void releaseView() {
        heldView = null;
        if (SvRaidFxClient.scene == null) restoreCamera();
    }

    static void switchToFirstPerson() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.getCameraType().isFirstPerson()) return;
        cameraBeforeThrow = mc.options.getCameraType();
        mc.options.setCameraType(CameraType.FIRST_PERSON);
    }

    static void switchToThirdPerson(Minecraft mc) {
        if (!mc.options.getCameraType().isFirstPerson()) return;
        if (cameraBefore == null) cameraBefore = CameraType.FIRST_PERSON;
        mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
    }

    static void restoreCamera() {
        if (cameraBefore != null) Minecraft.getInstance().options.setCameraType(cameraBefore);
        cameraBefore = null;
    }

    public static @Nullable SvRaidFxClient.View getView(float partialTick) {
        lastCameraPos = lastLookTarget = null;
        SvRaidFxClient.View catchView = MaxCatchClient.getCameraView();
        if (catchView == null) catchView = TeraCatchClient.getView();
        if (catchView != null) return catchView;
        SvRaidFxClient.Scene currentScene = SvRaidFxClient.scene;
        SvRaidFxClient.View view = heldView;
        if (currentScene != null) view = getSceneView(currentScene, currentScene.getFrame(), partialTick);
        if (view == null) return null;
        lastCameraPos = view.position();
        Entity boss = currentScene == null ? null : SvRaidFxClient.findBoss(currentScene);
        double lookDistance = 8;
        if (boss != null) lookDistance = boss.position().add(0, currentScene.height * 0.5, 0).distanceTo(lastCameraPos);
        lastLookTarget = lastCameraPos.add(Vec3.directionFromRotation(view.pitch(), view.yaw()).scale(Math.max(1, lookDistance)));
        return view;
    }

    static @Nullable SvRaidFxClient.View getSceneView(SvRaidFxClient.Scene scene, double frame, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return null;
        double bossScale = Math.clamp(scene.height / NORMAL_HEIGHT, 0.8, 5);
        Entity boss = SvRaidFxClient.findBoss(scene);
        Vec3 feet = boss == null ? scene.bossFeet : boss.getPosition(partialTick);
        Vec3 bossFront = feet.add(scene.toPlayer.scale(scene.width * 0.5)).add(0, scene.height * 0.35, 0);
        return new SvRaidFxClient.SceneCamera(mc, scene, frame, partialTick, boss, feet, bossFront, mc.player.getPosition(partialTick),
                scene.toPlayer, scene.sideways, scene.height, bossScale).getView();
    }

    private static int getTeraShot(double frame) {
        int shot = 0;
        while (shot < 3 && frame >= TERA_CUT_FRAMES[shot + 1]) shot++;
        return shot;
    }

    static double getFov() {
        if (MaxCatchClient.isPlaying()) return MaxCatchClient.getFov();
        if (TeraCatchClient.isPlaying()) return TeraCatchClient.getFieldOfView();
        if (SvRaidFxClient.scene == null || !SvRaidFxClient.scene.isAnyOf(SvRaidFx.TERA)) return CAMERA_FOV;
        double frame = SvRaidFxClient.scene.getFrame();
        int shot = getTeraShot(frame);
        double progress = Math.min(1, (frame - TERA_CUT_FRAMES[shot]) / (TERA_CUT_FRAMES[shot + 1] - TERA_CUT_FRAMES[shot]));
        return TERA_START_FOVS[shot] + (TERA_END_FOVS[shot] - TERA_START_FOVS[shot]) * progress;
    }

    static SvRaidFxClient.View getTeraView(SvRaidFxClient.Scene scene, double frame, Vec3 player, float partialTick) {
        int shot = getTeraShot(frame);
        double shotFrame = frame - TERA_CUT_FRAMES[shot];
        double[] from = TERA_SHOTS[shot][shotFrame < TERA_SHOTS[shot][1][0] ? 0 : 1];
        double[] to = TERA_SHOTS[shot][shotFrame < TERA_SHOTS[shot][1][0] ? 1 : 2];
        double progress = ease((shotFrame - from[0]) / Math.max(1, to[0] - from[0]));
        double[] offsets = new double[7];
        for (int i = 1; i < 7; i++) offsets[i] = from[i] + (to[i] - from[i]) * progress;
        Vec3 forward = scene.toPlayer.scale(-1);
        Vec3 right = scene.sideways.scale(-1);
        Vec3 origin = player;
        double scale = 1;
        if (shot >= 2) {
            ClientLevel level = Minecraft.getInstance().level;
            Entity teraPokemon = level == null ? null : level.getEntity(scene.entityId);
            if (teraPokemon != null) origin = teraPokemon.getPosition(partialTick);
            else origin = player.add(forward.scale(3.5));
            scale = Math.clamp(scene.height / 1.2, 0.6, 4);
        }
        Vec3 cameraPos = origin.add(right.scale(offsets[1] * scale)).add(0, offsets[2] * scale, 0).add(forward.scale(offsets[3] * scale));
        return lookFrom(cameraPos, cameraPos.add(right.scale(offsets[4]).add(0, offsets[5], 0).add(forward.scale(offsets[6]))));
    }

    static SvRaidFxClient.View orbitView(Vec3 target, SvRaidFxClient.Scene scene, double length, double pitchDegrees, double yawDegrees,
            double screenAmount) {
        double yaw = Math.toRadians(yawDegrees), pitch = Math.toRadians(-pitchDegrees);
        Vec3 direction = scene.toPlayer.scale(Math.cos(yaw)).add(scene.sideways.scale(Math.sin(yaw)));
        double halfViewHeight = length * Math.tan(Math.toRadians(CAMERA_FOV) / 2);
        return lookFrom(target.add(direction.scale(Math.cos(pitch)).add(0, Math.sin(pitch), 0).scale(length)),
                target.add(0, (screenAmount - 0.5) * 2 * halfViewHeight, 0));
    }

    static Vec3 getShake(double frame, double strength) {
        return switch ((int) (frame / 2) & 3) {
            case 0 -> new Vec3(strength, 0, 0);
            case 1 -> new Vec3(0, -strength, 0);
            case 2 -> new Vec3(-strength, 0, strength * 0.5);
            default -> new Vec3(0, strength, -strength * 0.5);
        };
    }

    static SvRaidFxClient.View blendViews(Vec3 fromCamera, Vec3 fromTarget, Vec3 toCamera, Vec3 toTarget, double progress) {
        return lookFrom(fromCamera.lerp(toCamera, progress), fromTarget.lerp(toTarget, progress));
    }

    static SvRaidFxClient.View lookFrom(Vec3 cameraPos, Vec3 target) {
        Vec3 toTarget = target.subtract(cameraPos);
        double flatDistance = Math.sqrt(toTarget.x * toTarget.x + toTarget.z * toTarget.z);
        return new SvRaidFxClient.View(cameraPos, (float) Math.toDegrees(Math.atan2(-toTarget.x, toTarget.z)),
                (float) -Math.toDegrees(Math.atan2(toTarget.y, Math.max(1e-6, flatDistance))));
    }
}
