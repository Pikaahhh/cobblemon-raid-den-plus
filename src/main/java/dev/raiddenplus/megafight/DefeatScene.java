package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import static dev.raiddenplus.megafight.EntranceScene.*;

// Runs at 30 frames a second. The arena and what comes after it both start from 0
final class DefeatScene {
    static final int BAR_GONE = 20;
    static final int TUNE_STARTS = 30;
    static final int DIM_STARTS = 30;
    static final int DIM_ENDS = 64;
    static final int CHARGE_STARTS = 70;
    static final int LIGHT_STARTS = 99;
    static final int BURST = 104;
    static final int CHANGE = 109;
    static final int CAMERA_TURNS = 150;
    static final int CLEAR = 170;
    static final int ASKED = 178;
    static final int SOUND_LEAD = 33;
    static final int BLACK_STARTS = 12;
    static final int BLACK_ENDS = 30;
    static final int FADE_IN_ENDS = 10;
    static final int FLASH = 81;
    static final int TRAINER_SHOWN = 129;
    static final int STONE_IN_PALM = 186;
    static final int FIST_CLOSED = 201;
    static final int STONE_HELD = 225;
    static final int ARM_LOWERED = 250;
    static final int RETURN_FRAMES = 28;
    static final int DIP_FRAMES = 7;

    static final double MAX_CAMERA_DROP = 2.4;
    static final double EYE_HEIGHT = 1.62;
    private static final double FOV = 60;
    private static final double STONE_FOV = 50;
    private static final double TRAINER_FOV = 40;
    private static final double ASKED_FOV = 40;
    private static final double MAX_CAMERA_DISTANCE = 22;
    private static final double FALLING_ANGLE = Math.toRadians(10);
    private static final double HALF_FOV_TAN = Math.tan(Math.toRadians(FOV / 2));

    record Body(double ahead, double back, double left, double right, double height) {
        // The camera would jump if the size changed all at once
        Body easeTo(Body current, double frames) {
            double share = 1 - Math.exp(-Math.max(0, frames) / 6);
            return new Body(mix(ahead, current.ahead, share), mix(back, current.back, share), mix(left, current.left, share),
                    mix(right, current.right, share), mix(height, current.height, share));
        }

        double getWidth() { return left + right; }
        double getDepth() { return ahead + back; }
        double getViewSize() { return Math.max(height, Math.max(getWidth(), 0.7 * getDepth()) / 1.9); }
    }

    record Spot(Vec3 pos, double facingX, double facingZ) {
        Vec3 pointAt(double ahead, double right, double up) {
            return pos.add(facingX * ahead - facingZ * right, up, facingZ * ahead + facingX * right);
        }

        Vec3 getMiddle(Body body, double up) {
            return pointAt((body.ahead - body.back) / 2, (body.right - body.left) / 2, up);
        }

        private SceneCamera getCameraAround(Vec3 centre, double angle, double wantedDistance, double cameraY, double lookUp) {
            double distance = Math.min(wantedDistance, MAX_CAMERA_DISTANCE);
            double dx = facingX * Math.cos(angle) - facingZ * Math.sin(angle);
            double dz = facingZ * Math.cos(angle) + facingX * Math.sin(angle);
            return SceneCamera.lookAt(new Vec3(centre.x + dx * distance, cameraY, centre.z + dz * distance), centre.add(0, lookUp, 0),
                    widenFov(FOV, wantedDistance / distance, 88));
        }
    }

    // Where the player stands in the arena, measured from the boss
    record StandSpot(double ahead, double up) {}

    // Where the trainer stands outside the den to get the Mega Stone. With no room the stone spots are null and cameraDistance is 0
    record TrainerSpot(Vec3 feet, double facingX, double facingZ, @Nullable Vec3 stonePoint, @Nullable Vec3 stoneCamera,
            double cameraAngle, double cameraDistance, double cameraDrop, double stoneFall) {
        Vec3 pointAt(double ahead, double right, double up) {
            return feet.add(facingX * ahead - facingZ * right, up, facingZ * ahead + facingX * right);
        }

        Vec3 pointAround(double turn, double distance, double up) {
            return pointAt(Math.cos(turn) * distance, Math.sin(turn) * distance, up);
        }

        double getStartFrame() {
            if (stonePoint != null) return 0;
            if (cameraDistance > 0) return TRAINER_SHOWN - FADE_IN_ENDS;
            return STONE_HELD;
        }

        double getEndFrame() {
            if (cameraDistance > 0) return STONE_HELD;
            if (stonePoint != null) return TRAINER_SHOWN;
            return STONE_HELD + FADE_IN_ENDS;
        }

        double getShownFrame(double frame) {
            if (cameraDistance <= 0 && stonePoint != null) return Math.min(frame, TRAINER_SHOWN - 1);
            return frame;
        }
    }

    static int toTicks(double frame) { return (int) Math.ceil(frame / FPS * 20); }

    static DefeatFx.Boss createLitBoss(Spot spot, Body mega, Body normal) {
        Vec3 centre = spot.pointAt(0, (mega.right - mega.left) / 2, 0);
        return new DefeatFx.Boss(centre.x, centre.y, centre.z, spot.facingX, spot.facingZ, mega.ahead, mega.back, mega.getWidth() / 2,
                mega.height, normal.height, normal.getWidth() / 2);
    }

    static Vec3 toFacing(double x, double z) {
        double length = Math.hypot(x, z);
        if (length < 0.05) return new Vec3(0, 0, 1);
        return new Vec3(x / length, 0, z / length);
    }

    static double getTrainerDistance(double halfWidth, double height, double frontLength) {
        return Math.max(halfWidth + Math.max(7, 0.95 * height), Math.max(frontLength + 6, 1.7 * height));
    }

    static boolean isMegaShown(double frame) { return frame < CHANGE; }

    static double getLight(double frame) {
        if (frame < CHANGE) return ease(frame, LIGHT_STARTS, BURST);
        return 1 - ease(frame, CHANGE + 2, CHANGE + 7);
    }

    static double getEdgeLight(double frame) {
        if (frame < CHANGE) return 0.9 * ease(frame, 50, CHANGE - 2);
        return 0.6 * (1 - ease(frame, CHANGE + 8, CHANGE + 32));
    }

    static double getHaze(double frame) {
        if (frame < CHANGE) return 0.9 - 0.78 * ease(frame, DIM_STARTS, DIM_ENDS) + ease(frame, CHARGE_STARTS, BURST);
        return (0.95 - 0.35 * ease(frame, CHANGE + 10, CAMERA_TURNS)) * getEffectsLeft(frame);
    }

    static double getEffectsLeft(double frame) { return 1 - ease(frame, CAMERA_TURNS, CLEAR - 1); }

    static double getDarkness(double frame) {
        return ease(frame, DIM_STARTS, DIM_ENDS) * (1 - ease(frame, CAMERA_TURNS, CLEAR));
    }

    static double getBlackness(double frame) { return ease(frame, BLACK_STARTS, BLACK_ENDS - 1); }
    static double getFadeIn(double frame) { return 1 - ease(frame, 0, FADE_IN_ENDS); }

    static SceneCamera getArenaCamera(double frame, Spot spot, Body mega, Body normal, StandSpot standSpot, double aspect) {
        double wantedDistance;
        SceneCamera camera;
        if (frame < CHANGE) {
            wantedDistance = getFallingDistance(frame, mega, aspect);
            camera = getFallingCamera(frame, spot, mega, wantedDistance);
        } else {
            wantedDistance = getLyingDistance(frame, normal);
            camera = getLyingCamera(frame, spot, normal, wantedDistance);
        }

        if (frame > CAMERA_TURNS) camera = camera.moveTo(getAskedCamera(spot, normal, standSpot), ease(frame, CAMERA_TURNS, ASKED - 1));
        double shake = 0;
        if (frame < 10) shake = 0.03 * (1 - 0.5 * frame / 10);
        else if (frame < 36) shake = 0.009 * (1 - (frame - 10) / 26);
        else if (frame >= 60 && frame < 80) shake = 0.006 * Math.sin(Math.PI * (frame - 60) / 20);
        else if (frame >= BURST && frame < CHANGE + 12) shake = 0.012 * (1 - (frame - BURST) / (CHANGE + 12 - BURST));
        return camera.shake(frame, shake * Math.min(wantedDistance, MAX_CAMERA_DISTANCE));
    }

    private static double getFallingDistance(double frame, Body body, double aspect) {
        double progress = ease(frame, 1, 80);
        double visibleWidth = body.getWidth() * Math.cos(FALLING_ANGLE) + body.getDepth() * Math.sin(FALLING_ANGLE);
        double fitDistance = Math.max(body.height / (2 * HALF_FOV_TAN * mix(0.72, 0.6, progress)),
                visibleWidth / (2 * HALF_FOV_TAN * aspect * mix(0.62, 0.55, progress)));
        return Math.max(1.6, (0.4 + 0.45 * ease(frame, BURST - 4, CHANGE))
                * (body.getDepth() / 2 * Math.cos(FALLING_ANGLE) + body.getWidth() / 2 * Math.sin(FALLING_ANGLE)) + fitDistance);
    }

    private static SceneCamera getFallingCamera(double frame, Spot spot, Body body, double wantedDistance) {
        Vec3 middle = spot.getMiddle(body, 0.5 * body.height);
        double startY = middle.y + Math.min(wantedDistance, MAX_CAMERA_DISTANCE) * Math.sin(Math.toRadians(5));
        double endY = spot.pos.y + 0.45 + 0.25 * body.height;
        return spot.getCameraAround(middle, FALLING_ANGLE, wantedDistance, mix(startY, endY, ease(frame, 1, 80)), 0);
    }

    private static double getLyingDistance(double frame, Body body) {
        double shareOfScreen = mix(0.25, 0.33, ease(frame, CHANGE + 1, CAMERA_TURNS + 2)) + 0.01 * ((frame - CHANGE) / 61);
        return 0.25 * body.getDepth() + body.getViewSize() / (2 * HALF_FOV_TAN * shareOfScreen);
    }

    private static SceneCamera getLyingCamera(double frame, Spot spot, Body body, double wantedDistance) {
        double progress = ease(frame, CHANGE + 1, CAMERA_TURNS + 2);
        double lyingProgress = (frame - CHANGE) / 61;
        double distance = Math.min(wantedDistance, MAX_CAMERA_DISTANCE);
        Vec3 middle = spot.getMiddle(body, 0.5 * body.height);
        return spot.getCameraAround(middle, Math.toRadians(20 * progress + 1.5 * lyingProgress), wantedDistance,
                middle.y + distance * Math.tan(Math.toRadians(mix(15, 10, progress))), 0.32 * HALF_FOV_TAN * distance);
    }

    static SceneCamera getAskedCamera(Spot spot, Body body, StandSpot standSpot) {
        Vec3 eye = spot.pointAt(standSpot.ahead + 3.5, 2.3, standSpot.up + 1.5);
        Vec3 middle = spot.getMiddle(body, 0);
        Vec3 top = spot.pointAt(0.7 * body.ahead, 0, 1.02 * body.height);
        double topAngle = Math.toDegrees(Math.atan2(top.y - eye.y, Math.max(1, Math.hypot(top.x - eye.x, top.z - eye.z))));
        SceneCamera camera = SceneCamera.lookAt(eye, middle, ASKED_FOV);
        return new SceneCamera(eye, camera.yaw() + 6, Math.min(3.6, 17 - topAngle), ASKED_FOV);
    }

    static @Nullable SceneCamera getOutsideCamera(double frame, TrainerSpot stage) {
        frame = stage.getShownFrame(frame);
        if (stage.cameraDistance <= 0 && stage.stonePoint == null) return null;
        double shake = 0;
        if (frame >= FLASH && frame < FLASH + 10 && stage.stonePoint != null) shake = 0.02 * (1 - (frame - FLASH) / 10);
        SceneCamera camera;
        if (frame < TRAINER_SHOWN && stage.stonePoint != null) camera = getStoneCamera(frame, stage);
        else camera = getTrainerCamera(frame, stage);
        return camera.shake(frame, shake);
    }

    private static SceneCamera getStoneCamera(double frame, TrainerSpot stage) {
        double zoom = 0.07 * ease(frame, 0, TRAINER_SHOWN);
        return SceneCamera.lookAt(stage.stoneCamera.lerp(stage.stonePoint, zoom), stage.stonePoint, STONE_FOV);
    }

    private static SceneCamera getTrainerCamera(double frame, TrainerSpot stage) {
        double progress = Math.min(1, (frame - TRAINER_SHOWN) / 50);
        double drop = stage.cameraDrop * (1 - progress) * (1 - progress) * (1 + 2 * progress);
        Vec3 lookPos = stage.pointAt(0.24, stage.cameraAngle < 0 ? 0.22 : -0.22, 1.4);
        Vec3 eye = stage.pointAround(Math.toRadians(stage.cameraAngle),
                stage.cameraDistance * (1 - 0.05 * ease(frame, TRAINER_SHOWN, STONE_HELD)), 1.36);
        return SceneCamera.lookAt(eye.add(0, drop, 0), lookPos.add(0, drop, 0), TRAINER_FOV);
    }

    // Moves the camera from the trainer back to your own view. side is which way it goes around them
    static SceneCamera getReturnCamera(double progress, TrainerSpot stage, SceneCamera ownCamera, int side) {
        SceneCamera camera = getTrainerCamera(STONE_HELD, stage);
        double turnAround = side > 0 ? 180 - stage.cameraAngle : -180 - stage.cameraAngle;
        double startDistance = Math.hypot(camera.pos().x - stage.feet.x, camera.pos().z - stage.feet.z);
        Vec3 eye = stage.pointAround(Math.toRadians(stage.cameraAngle + turnAround * Math.min(1, ease(progress, 0, 0.86))),
                mix(startDistance, 1.75, ease(progress, 0, 0.6)), 0);
        double yawChange = Math.IEEEremainder(ownCamera.yaw() - camera.yaw(), 360);
        if (yawChange * side < 0) yawChange += side * 360;

        double moveShare = ease(progress, 0.42, 1);
        Vec3 pos = new Vec3(mix(eye.x, ownCamera.pos().x, moveShare), mix(camera.pos().y, ownCamera.pos().y, ease(progress, 0, 0.8)),
                mix(eye.z, ownCamera.pos().z, moveShare));
        return new SceneCamera(pos, camera.yaw() + yawChange * ease(progress, 0, 0.9), mix(camera.pitch(), ownCamera.pitch(), progress),
                mix(camera.fov(), ownCamera.fov(), ease(progress, 0.3, 1)));
    }
}
