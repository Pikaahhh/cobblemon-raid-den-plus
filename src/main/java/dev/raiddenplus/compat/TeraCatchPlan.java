package dev.raiddenplus.compat;

import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.function.DoubleFunction;

import static dev.raiddenplus.compat.SvRaidFxRenderer.pseudoRandom;

// Every frame number in here is from Scarlet and Violet at 60 a second
final class TeraCatchPlan {
    static final double FPS = 60;
    static final int SCENE_START = 2;
    static final int BALL_RELEASE = 284;

    static final int FLIGHT_START = 294;
    static final int GATHER_START = 330;
    static final int RINGS_SPEED_UP = 372;
    static final int GALAXY_START = 432;
    static final int GALAXY_SHRINKS = 548;

    static final int LIGHT_START = 622;
    static final int CRYSTAL_START = 643;
    static final int DASH_START = 668;

    static final int BALL_ARRIVES = 728;
    static final int PULL_START = 732;
    static final int BALL_OPENS = 736;

    static final int BEAM_START = 766;
    static final int SHRINK_START = 778;
    static final int SHRINK_END = 802;
    static final int BEAM_END = 814;

    static final int BALL_SHUTS = 818;
    static final int HOVER_START = 826;
    static final int SWELL_START = 847;
    static final int ZOOM_START = 892;
    static final int CRYSTAL_BURSTS = 918;
    static final int ZOOM_OUT_END = 978;

    static final int BALL_DROPS = 1047;
    static final int BALL_BOUNCES = 1064;
    static final int BALL_LANDS = 1094;

    static final int SHAKE_START = 1190;

    static final int SPACE_OPENS = 284;
    static final int SPACE_CLOSED = 300;
    static final int SPACE_FALLS_AWAY = 680;
    static final int SPACE_GONE = 702;

    static final int DARK_STRIPS = 144;
    static final double THROWN_BALL_RADIUS = 0.16;
    static final double BALL_RADIUS = 0.175;
    static final double BALL_SCALE = BALL_RADIUS / 0.038;

    static final Vec3 UP = new Vec3(0, 1, 0);
    private static final double[][] THROW_SHOT_SCALES = {{1.05, 1.10, 1.92}, {1.0, 1.2, 1.36}, {1.05, 1.16, 1.5}};
    private static final int[] THROW_SHOT_STARTS = {2, 132, 253};
    private static final double THROW_CAMERA_OFFSET = 0.42;

    private static final double FOV = 40;
    private static final double THROW_FOV = 45.89;
    private static final double MIN_GLIDE_LENGTH = 3.4;
    private static final double MAX_STEEPNESS = 1;
    private static final double BOUNCE_SCALE = 0.4;

    private static final int GLIDE_START = 408;
    private static final int CAMERA_BLEND_FRAMES = 14;
    private static final double SLOW_GLIDE_SHARE = 0.14;
    private static final double MAX_STAGE_SCALE = 3.4;
    private static final double LANDING_OFFSET = -0.35;
    private static final double[] POSSIBLE_TURNS = {64, 50, 78, 38, 92, -64, -50, -78, -38, -92, 110, -110, 135, -135, 22, -22, 180};
    private static final double[][] PASSING_BALL_KEYS = {{284, 0.10, 0, 0.17}, {287, 0.48, 0, 0.20}, {291, 0.52, 0.02, 0.24},
            {296, 0.48, 0.10, 0.28}};
    // The camera while it follows the ball through space. Frame, yaw, pitch, then how far right, up and back from the ball
    private static final double[][] RIDE_CAMERA_KEYS = {{294, 141, 5, 0, 0, 0}, {308, 116, 13, 0.16, 0.06, 2.78},
            {325, 98, 12, 0.02, -0.04, 2.70}, {344, 80, 3, 0.04, -0.06, 2.94}, {364, 68, -7, 0.05, -0.06, 3.33},
            {378, 60, -12, 0.02, -0.05, 4.35}, {392, 54, -15, -0.06, -0.02, 5.9}, {404, 50, -17, -0.14, 0, 7.6},
            {418, 47, -18, -0.23, 0.01, 10.2}, {432, 45, -18, -0.30, 0.02, 13.0}, {446, 44, -18, -0.33, 0.02, 14.2},
            {540, 48, -16, -0.28, 0.02, 11.4}, {600, 56, -12, -0.18, 0.02, 9.2}, {643, 68, -8, -0.07, 0.02, 6.6},
            {664, 75, -6, -0.02, 0.01, 4.9}, {677, 69, -6, 0.04, 0.01, 3.1}, {688, 54, -11, 0.21, 0.01, 2.25},
            {704, 42, -24, -0.08, 0.06, 6.6}, {BALL_ARRIVES, 0, 0, 0, 0, 0}};
    private static final double[] SPACE_DRIFT = new double[BALL_ARRIVES - FLIGHT_START + 1];

    static {
        for (int i = 1; i < SPACE_DRIFT.length; i++) {
            double frame = FLIGHT_START + i - 0.5;
            double slowdown = 1 - progress(frame, FLIGHT_START, 430);
            SPACE_DRIFT[i] = SPACE_DRIFT[i - 1] + (2.6 + 10 * slowdown * slowdown + 9 * smooth(progress(frame, 662, 686))) / FPS;
        }
    }

    record CatchResult(int shakes, boolean caught, boolean critical, boolean ancient) {
        boolean hasShakes() { return caught || shakes > 0; }
        int getResultFrame() {
            if (!hasShakes()) return SHAKE_START;
            return SHAKE_START + (ancient ? 92 : 45);
        }
        int getGotchaFrame() { return getResultFrame() + (ancient ? 78 : 42); }
        int getEndFrame() {
            if (caught) return getGotchaFrame() + 122;
            return getResultFrame() + 84;
        }
        double getSeconds() { return (getEndFrame() - SCENE_START) / FPS; }
    }

    interface Obstacles {
        boolean isClear(Vec3 cameraPos, Vec3 target);
        double getGroundHeight(Vec3 pos);
        double getAspectRatio();
    }

    record Cam(Vec3 pos, Vec3 direction, double fov) {
        Vec3 getRight() {
            Vec3 right = direction.cross(UP);
            return right.lengthSqr() < 1e-8 ? new Vec3(1, 0, 0) : right.normalize();
        }

        Vec3 getUp() { return getRight().cross(direction).normalize(); }
        double getHalfHeight() { return Math.tan(Math.toRadians(fov) / 2); }

        Cam blendTowards(Cam other, double progress) {
            return new Cam(pos.lerp(other.pos, progress), direction.lerp(other.direction, progress).normalize(), FOV);
        }

        Cam withShake(double frame, double strength) {
            return new Cam(pos.add(getShake(frame, strength)), direction, fov);
        }
    }

    record Ball(Vec3 pos, double radius, Vec3 front, boolean isVisible) {}

    private record Stage(Vec3 forward, Vec3 sideways, double scale, Vec3 cameraAnchor, Vec3 hoverPos, Vec3 landingPos) {}

    private static final class Path {
        private static final int STEPS = 120;
        private final Vec3[] points;
        private final double reach;
        private final double[] distanceAtStep = new double[STEPS + 1];
        private final double[] progressAtFrame = new double[BALL_ARRIVES - FLIGHT_START + 1];

        Path(double reach, double throwSpeed, Vec3... points) {
            this.reach = reach;
            this.points = points;
            for (int i = 1; i <= STEPS; i++) {
                distanceAtStep[i] = distanceAtStep[i - 1] + getPoint(i / (double) STEPS).distanceTo(getPoint((i - 1) / (double) STEPS));
            }
            double curveLength = distanceAtStep[STEPS / 2];
            double straightLength = distanceAtStep[STEPS] - curveLength;
            double glideSpeed = straightLength * SLOW_GLIDE_SHARE / (DASH_START - GLIDE_START);
            double curveLeft = Math.max(0.01, curveLength - glideSpeed * (GLIDE_START - FLIGHT_START));
            double easeTotal = 0;
            double boostTotal = 0;
            double dashTotal = 0;
            double easePower = Math.max(1.5, Math.min(16,
                    (GLIDE_START - FLIGHT_START) * Math.max(0.01, throwSpeed - glideSpeed) / curveLeft - 1));
            for (int frame = FLIGHT_START; frame < BALL_ARRIVES; frame++) {
                easeTotal += getThrowEase(frame + 0.5, easePower);
                boostTotal += getMidFlightBoost(frame + 0.5);
                dashTotal += getDashEase(frame + 0.5);
            }

            double easeDistance = Math.min(curveLeft, Math.max(0, throwSpeed - glideSpeed) * easeTotal);
            for (int i = 1; i < progressAtFrame.length; i++) {
                double frame = FLIGHT_START + i - 0.5;
                progressAtFrame[i] = progressAtFrame[i - 1] + glideSpeed * (1 - smooth(progress(frame, DASH_START, BALL_ARRIVES - 20)))
                        + easeDistance * getThrowEase(frame, easePower) / easeTotal
                        + (curveLeft - easeDistance) * getMidFlightBoost(frame) / boostTotal
                        + straightLength * (1 - SLOW_GLIDE_SHARE) * getDashEase(frame) / dashTotal;
            }
            for (int i = 0; i < progressAtFrame.length; i++) progressAtFrame[i] /= progressAtFrame[progressAtFrame.length - 1];
        }

        private static double getThrowEase(double frame, double easePower) {
            return Math.pow(1 - progress(frame, FLIGHT_START, GLIDE_START), easePower);
        }

        private static double getMidFlightBoost(double frame) {
            double progress = progress(frame, FLIGHT_START, GLIDE_START);
            return progress * (1 - progress) * (1 - progress);
        }

        private static double getDashEase(double frame) {
            return smooth(progress(frame, DASH_START, DASH_START + 24)) * (1 - smooth(progress(frame, DASH_START + 24, BALL_ARRIVES + 1)));
        }

        private Vec3 getPoint(double progress) {
            if (progress >= 0.5) return points[3].lerp(points[4], 2 * progress - 1);
            double t = 2 * progress;
            double remaining = 1 - t;
            return points[0].scale(remaining * remaining * remaining).add(points[1].scale(3 * remaining * remaining * t))
                    .add(points[2].scale(3 * remaining * t * t)).add(points[3].scale(t * t * t));
        }

        Vec3 getPos(double progress) {
            double distance = Math.max(0, Math.min(1, progress)) * distanceAtStep[STEPS];
            int i = 1;
            while (i < STEPS && distanceAtStep[i] < distance) i++;
            double partWay = 0;
            if (distanceAtStep[i] > distanceAtStep[i - 1]) {
                partWay = (distance - distanceAtStep[i - 1]) / (distanceAtStep[i] - distanceAtStep[i - 1]);
            }
            return getPoint((i - 1 + partWay) / STEPS);
        }

        Vec3 getDirection(double progress) {
            double centre = Math.max(0.004, Math.min(0.996, progress));
            return getPos(centre + 0.004).subtract(getPos(centre - 0.004)).normalize();
        }

        Vec3 getBallPos(double frame) { return getPos(sampleFrame(progressAtFrame, frame)); }
    }

    final Vec3 feet;
    final Vec3 playerPos;
    final Vec3 front;
    final Vec3 across;
    final double height, width;
    final double throwCameraScale;
    final CatchResult result;
    private final Stage stage;
    private final Path path;
    private final Vec3 arrivalPos;
    private final Cam aboveShot;
    private final double[] rideEndKey;
    private final CatchTracks tracks;
    private final DoubleFunction<Vec3> handPosAt;
    private final double heldRadius;
    private final boolean isInHand;

    TeraCatchPlan(CatchTracks tracks, Obstacles obstacles, CatchResult result, Vec3 feet, double height, double width, Vec3 playerPos,
            Vec3 look, @Nullable DoubleFunction<Vec3> handPosAt, double heldRadius) {
        this.tracks = tracks;
        this.result = result;
        this.feet = feet;
        this.height = Math.max(0.2, height);
        this.width = Math.max(0.2, width);
        this.playerPos = playerPos;
        this.isInHand = handPosAt != null;
        this.heldRadius = heldRadius;
        Vec3 toPokemon = feet.subtract(playerPos).multiply(1, 0, 1);
        if (toPokemon.lengthSqr() < 0.04) toPokemon = look.multiply(1, 0, 1);
        front = toPokemon.lengthSqr() < 1e-8 ? new Vec3(0, 0, 1) : toPokemon.normalize();
        across = UP.cross(front).normalize();
        Vec3 chest = playerPos.add(front.scale(0.55)).add(0, 1.25, 0);
        this.handPosAt = handPosAt != null ? handPosAt : frame -> chest;

        double cameraScale = 1;
        for (double scale : new double[]{1, 0.85, 0.7, 0.55}) {
            cameraScale = scale;
            if (isThrowClear(obstacles, scale)) break;
        }
        throwCameraScale = cameraScale;
        int fewestBlocked = Integer.MAX_VALUE;
        Path bestPath = null;
        for (double extraHeight : new double[]{0, 0.2, 0.4}) {
            Path path = createPath(extraHeight);
            int blocked = 0;
            for (int frame = FLIGHT_START + 8; frame < BALL_ARRIVES; frame += 12) {
                if (!obstacles.isClear(path.getBallPos(frame + 12), path.getBallPos(frame))) blocked++;
            }
            if (blocked < fewestBlocked) {
                fewestBlocked = blocked;
                bestPath = path;
            }
            if (blocked == 0) break;
        }

        path = bestPath;
        arrivalPos = path.points[4];
        fewestBlocked = Integer.MAX_VALUE;
        Stage bestStage = null;
        double[] bestEndKey = null;
        for (double turn : POSSIBLE_TURNS) {
            Stage stage = createStage(obstacles, rotate(front.scale(-1), turn));
            double[] endKey = createRideEndKey(stage, turn);
            int blocked = countBlocked(obstacles, stage, endKey);
            if (blocked < fewestBlocked) {
                fewestBlocked = blocked;
                bestStage = stage;
                bestEndKey = endKey;
            }
            if (blocked == 0) break;
        }

        stage = bestStage;
        rideEndKey = bestEndKey;
        aboveShot = getAboveShot(stage, 760);
    }

    private boolean isThrowClear(Obstacles obstacles, double cameraScale) {
        for (int frame = SCENE_START; frame < BALL_RELEASE; frame += 25) {
            if (!obstacles.isClear(getThrowShot(frame, cameraScale).pos, playerPos.add(0, 1.3, 0))) return false;
        }
        return true;
    }

    private int countBlocked(Obstacles obstacles, Stage stage, double[] endKey) {
        int blocked = 0;
        for (int frame = SPACE_FALLS_AWAY + 4; frame < BALL_ARRIVES; frame += 6) {
            Vec3 cameraPos = getRideShot(endKey, frame).pos;
            if (!obstacles.isClear(cameraPos, path.getBallPos(frame)) || isInsidePokemon(cameraPos)) blocked++;
        }

        for (int frame = BALL_ARRIVES; frame < HOVER_START; frame += 25) {
            Vec3 cameraPos = getAboveShot(stage, frame).pos;
            if (!obstacles.isClear(cameraPos, arrivalPos) || isInsidePokemon(cameraPos) || !isArrivalVisible(cameraPos)) blocked++;
        }
        for (int frame = 860; frame < BALL_DROPS; frame += 24) {
            if (!obstacles.isClear(getHoverShot(stage, frame).pos, stage.hoverPos)) blocked++;
        }
        for (int frame = BALL_BOUNCES; frame < SHAKE_START; frame += 30) {
            if (!obstacles.isClear(getLandingShot(stage, frame).pos, getDroppedPos(stage, frame))) blocked += 2;
        }
        return blocked;
    }

    private double[] createRideEndKey(Stage stage, double turn) {
        Cam camera = getAboveShot(stage, BALL_ARRIVES);
        Vec3 toArrival = arrivalPos.subtract(camera.pos);
        double distance = toArrival.dot(camera.direction);
        double halfHeight = camera.getHalfHeight();
        double side = turn < 0 ? -1 : 1;
        double yaw = normaliseDegrees(getTurn(front, flatten(camera.direction)) * side);
        return new double[]{BALL_ARRIVES, yaw < -90 ? yaw + 360 : yaw, Math.toDegrees(Math.asin(camera.direction.y)),
                side * toArrival.dot(camera.getRight()) / (distance * halfHeight * 16 / 9),
                toArrival.dot(camera.getUp()) / (distance * halfHeight), distance * halfHeight / BALL_RADIUS, side};
    }

    private boolean isInsidePokemon(Vec3 pos) {
        Vec3 offset = pos.subtract(feet);
        return Math.abs(offset.x) < width * 0.75 + 0.6 && Math.abs(offset.z) < width * 0.75 + 0.6 && offset.y < height + 0.6;
    }

    Vec3 getMiddle() { return feet.add(0, height * 0.5, 0); }
    Vec3 getForward() { return stage.forward; }
    Vec3 getSideways() { return stage.sideways; }
    Vec3 getLandingPos() { return stage.landingPos; }
    Vec3 getPathPos(double frame) { return path.getBallPos(frame); }
    Vec3 getPathDirection(double progress) { return path.getDirection(progress); }
    Vec3 getHandPos(double frame) { return handPosAt.apply(frame); }
    static double getSwell(double frame) { return smooth(progress(frame, SWELL_START, CRYSTAL_BURSTS - 4)); }
    static double getDrift(double frame) { return sampleFrame(SPACE_DRIFT, frame); }

    // Where the ball was at an earlier frame, for things it left behind. Space has moved past since so that gets taken off
    Vec3 getPastPos(double pastFrame, double frame) {
        return getPathPos(frame).subtract(front.scale(getDrift(frame) - getDrift(pastFrame)));
    }

    static double @Nullable [] getDarkRange(int strip, double frame) {
        if (!isInSpace(frame)) return null;
        if (isSpaceClosed(frame)) return new double[]{0, 180};
        double patch = Math.floorMod(strip, DARK_STRIPS) / 6.0;
        double blend = smooth(patch - Math.floor(patch));
        double delay = pseudoRandom((int) patch, 231) * (1 - blend) + pseudoRandom((int) (patch + 1) % (DARK_STRIPS / 6), 231) * blend;
        if (frame < SPACE_CLOSED) {
            double edge = 180 * (frame - SPACE_OPENS - 2.4 * delay) / (SPACE_CLOSED - SPACE_OPENS - 2.4)
                    + 24 * (pseudoRandom(strip, 232) - 0.5);
            if (edge <= 0) return null;
            return new double[]{0, Math.min(180, edge)};
        }
        double progress = Math.max(0, (frame - SPACE_FALLS_AWAY - 3 * delay) / (SPACE_GONE - SPACE_FALLS_AWAY - 3));
        double edge = 180 * Math.pow(progress, 1.15) + (progress > 0 ? 16 * pseudoRandom(strip, 232) : 0);
        if (edge >= 180) return null;
        return new double[]{edge, 180};
    }

    static boolean isInSpace(double frame) { return frame > SPACE_OPENS && frame < SPACE_GONE; }
    static boolean isSpaceClosed(double frame) { return frame >= SPACE_CLOSED && frame < SPACE_FALLS_AWAY; }

    boolean isDark(Vec3 direction, double frame) {
        if (isSpaceClosed(frame)) return true;
        double[] stripAndAngle = findStrip(direction);
        double[] range = getDarkRange((int) stripAndAngle[0], frame);
        return range != null && stripAndAngle[1] > range[0] && stripAndAngle[1] < range[1];
    }

    double[] findStrip(Vec3 direction) {
        double turn = Math.atan2(direction.y, direction.dot(across)) / (2 * Math.PI);
        return new double[]{Math.floorMod((int) Math.floor(turn * DARK_STRIPS), DARK_STRIPS),
                Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, direction.normalize().dot(front)))))};
    }

    Vec3[] getGalaxyAxes() {
        Vec3 right = front.cross(UP);
        Vec3 normal = UP.add(front.scale(-0.05)).add(right.scale(-0.14)).normalize();
        Vec3 axis = right.subtract(normal.scale(right.dot(normal))).normalize();
        return new Vec3[]{axis, normal.cross(axis).normalize(), normal};
    }

    private Path createPath(double extraHeight) {
        Vec3 start = getPassingPos(FLIGHT_START);
        Vec3 middle = getMiddle();
        double distanceToMiddle = Math.max(1.6, middle.subtract(start).dot(front));
        double steepness = 0.14 + extraHeight;
        double glideStart, glideEnd;
        double halfWidth = width * (0.5 + 0.2 * progress(width, 3, 8));
        // Makes the ball's path steeper until there's enough room to glide in. It stops further out for big Pokemon
        while (true) {
            double flatShare = 1 / Math.sqrt(1 + steepness * steepness);
            glideEnd = Math.min(Math.min(halfWidth / flatShare, height / 2 / (flatShare * steepness)) + 0.85 + 0.12 * width,
                    (distanceToMiddle - 0.7) / flatShare);
            glideStart = Math.max(glideEnd + 0.3, (distanceToMiddle
                    - 0.30 * (distanceToMiddle - glideEnd * flatShare) * (1 - progress(steepness, 0.4, 0.7))) / flatShare);
            if (glideStart - glideEnd >= MIN_GLIDE_LENGTH) break;
            steepness += 0.03;
            if (steepness <= MAX_STEEPNESS) continue;
            if (halfWidth <= width / 2) break;
            halfWidth = width / 2;
            steepness = 0.14 + extraHeight;
        }

        Vec3 glideDirection = front.add(0, -steepness, 0).normalize();
        Vec3 glideStartPos = middle.subtract(glideDirection.scale(glideStart));
        double curveLength = glideStartPos.subtract(start).length();
        Vec3 firstStep = start.subtract(getPassingPos(FLIGHT_START - 1));
        return new Path(Math.max(halfWidth, glideEnd / Math.sqrt(1 + steepness * steepness) - 0.5), firstStep.length(), start,
                start.add(firstStep.normalize().scale(0.3 * curveLength)), glideStartPos.subtract(glideDirection.scale(0.36 * curveLength)),
                glideStartPos, middle.subtract(glideDirection.scale(glideEnd)));
    }

    private Stage createStage(Obstacles obstacles, Vec3 forward) {
        Vec3 sideways = UP.cross(forward);
        Vec3 landingSpot = feet.add(forward.scale(LANDING_OFFSET));
        double groundHeight = obstacles.getGroundHeight(landingSpot);
        double scale = Math.max(0.8, Math.min(1.1, Math.max(height, width)));
        Vec3 landingPos = new Vec3(landingSpot.x, Double.isNaN(groundHeight) ? feet.y : groundHeight, landingSpot.z);
        Vec3 hoverPos = landingPos.add(0, 1.95, 0);
        Stage stage = new Stage(forward, sideways, scale, getMiddle(), hoverPos, landingPos);
        while (scale < MAX_STAGE_SCALE && !(isEverythingInFrame(stage, BALL_ARRIVES, obstacles.getAspectRatio())
                && isEverythingInFrame(stage, 760, obstacles.getAspectRatio())
                && isEverythingInFrame(stage, BALL_SHUTS, obstacles.getAspectRatio()))) {
            scale = Math.min(MAX_STAGE_SCALE, scale * 1.07);
            stage = new Stage(forward, sideways, scale, getMiddle(), hoverPos, landingPos);
        }

        for (int i = 1; i <= 18 && !(isInFrame(getAboveShot(stage, BALL_ARRIVES), obstacles.getAspectRatio(), arrivalPos, 0.78)
                && isArrivalVisible(getAboveShot(stage, BALL_ARRIVES).pos)); i++) {
            stage = new Stage(forward, sideways, scale, getMiddle().lerp(arrivalPos, i / 10.0), hoverPos, landingPos);
        }
        return stage;
    }

    private static boolean isInFrame(Cam camera, double aspect, Vec3 pos, double margin) {
        Vec3 offset = pos.subtract(camera.pos);
        double halfHeight = offset.dot(camera.direction) * camera.getHalfHeight() * margin;
        return halfHeight > 0.02 && Math.abs(offset.dot(camera.getRight())) < halfHeight * aspect
                && Math.abs(offset.dot(camera.getUp())) < halfHeight;
    }

    private boolean isArrivalVisible(Vec3 cameraPos) {
        for (int i = 0; i < 40; i++) {
            Vec3 offset = arrivalPos.lerp(cameraPos, i / 40.0).subtract(feet);
            if (Math.abs(offset.x) < path.reach && Math.abs(offset.z) < path.reach && offset.y > 0 && offset.y < height) return false;
        }
        return true;
    }

    private boolean isEverythingInFrame(Stage stage, double frame, double aspect) {
        Cam camera = getAboveShot(stage, frame);
        for (int i = 0; i < 8; i++) {
            double sideways = (i & 1) == 0 ? -width / 2 : width / 2;
            double up = (i & 2) == 0 ? 0 : height;
            double ahead = (i & 4) == 0 ? -width / 2 : width / 2;
            Vec3 corner = feet.add(stage.sideways.scale(sideways)).add(0, up, 0).add(stage.forward.scale(ahead));
            if (!isInFrame(camera, aspect, corner, 0.94)) return false;
        }
        return isInFrame(camera, aspect, arrivalPos, 0.86);
    }

    Cam getCamera(double frame) {
        if (frame < FLIGHT_START) return getThrowShot(frame, throwCameraScale);
        if (frame < BALL_ARRIVES) return getRideShot(rideEndKey, frame);
        if (frame < HOVER_START) return getAboveShot(stage, frame);
        if (frame < BALL_BOUNCES) {
            double blend = smooth(progress(frame, HOVER_START, 846));
            if (blend >= 1) return getHoverShot(stage, frame);
            return getAboveShot(stage, frame).blendTowards(getHoverShot(stage, frame), blend);
        }
        if (result.caught || frame < result.getResultFrame()) return getLandingShot(stage, frame);
        return getLandingShot(stage, result.getResultFrame())
                .blendTowards(aboveShot, smooth(progress(frame, result.getResultFrame(), result.getResultFrame() + 26)));
    }

    private Cam getThrowShot(double frame, double cameraScale) {
        int shot = 2;
        while (shot > 0 && frame < THROW_SHOT_STARTS[shot]) shot--;
        CatchTracks.Track track = tracks.cameras.get("throw" + (shot + 1));
        if (track == null) return new Cam(playerPos.add(front.scale(2)).add(0, 1.4, 0), front.scale(-1), 46);
        double[] row = track.getRow(frame - THROW_SHOT_STARTS[shot]);
        double[] scale = THROW_SHOT_SCALES[shot];
        double sideOffset = 0;
        if (shot == 2) sideOffset = THROW_CAMERA_OFFSET * (1 - smooth(progress(frame, 283, 292)));
        Vec3 pos = playerPos.add(across.scale((row[0] * scale[0] - sideOffset) * cameraScale)).add(0, row[1] * scale[1], 0)
                .add(front.scale(row[2] * scale[2] * cameraScale));
        return new Cam(pos, across.scale(row[3]).add(0, row[4], 0).add(front.scale(row[5])).normalize(), row[6]);
    }

    private double[] createThrowKey(double frame) {
        Cam camera = getThrowShot(frame, throwCameraScale);
        double[] ballKey = getPassingKey(frame);
        return new double[]{FLIGHT_START, Math.toDegrees(Math.atan2(camera.direction.dot(across), camera.direction.dot(front))),
                Math.toDegrees(Math.asin(camera.direction.y)), ballKey[1], ballKey[2], THROWN_BALL_RADIUS / BALL_RADIUS / ballKey[3]};
    }

    private Cam getRideShot(double[] endKey, double frame) {
        double[][] keys = RIDE_CAMERA_KEYS.clone();
        keys[0] = createThrowKey(FLIGHT_START);
        keys[keys.length - 1] = endKey;
        double[] values = interpolateKeys(keys, frame);
        double framesInFlight = frame - FLIGHT_START;
        double blendLeft = 1 - framesInFlight / CAMERA_BLEND_FRAMES;
        if (blendLeft > 0) {
            double[] keyBefore = createThrowKey(FLIGHT_START - 0.5);
            double[] valuesAfter = interpolateKeys(keys, FLIGHT_START + 0.5);
            for (int i = 0; i < 5; i++) {
                double speedChange = keys[0][i + 1] - keyBefore[i + 1] - (valuesAfter[i] - keys[0][i + 1]);
                values[i] += speedChange * 2 * framesInFlight * blendLeft * blendLeft;
            }
        }

        double side = 1 + (endKey[6] - 1) * smooth(progress(frame, 320, 450));
        Vec3 toMiddle = getMiddle().subtract(path.getBallPos(frame));
        double maxPitch = Math.toDegrees(Math.atan2(toMiddle.y, toMiddle.multiply(1, 0, 1).length())) + 8;
        double lowered = Math.min(0, maxPitch - values[1]) * smooth(progress(frame, 672, 700))
                * (1 - smooth(progress(frame, 696, BALL_ARRIVES)));
        double pitch = Math.toRadians(values[1] + lowered);
        Vec3 direction = rotate(front, values[0] * side).scale(Math.cos(pitch)).add(0, Math.sin(pitch), 0);
        Cam camera = new Cam(Vec3.ZERO, direction, THROW_FOV + (FOV - THROW_FOV) * smooth(progress(frame, 404, 446)));
        double halfHeight = camera.getHalfHeight();
        double distance = BALL_RADIUS * values[4] / halfHeight;
        Vec3 pos = path.getBallPos(frame).subtract(direction.scale(distance))
                .subtract(camera.getRight().scale(values[2] * side * distance * halfHeight * 16 / 9))
                .subtract(camera.getUp().scale(values[3] * distance * halfHeight));
        return new Cam(pos, direction, camera.fov)
                .withShake(frame, frame < LIGHT_START ? 0 : 0.012 * (1 - progress(frame, LIGHT_START + 10, DASH_START - 8)));
    }

    private static double normaliseDegrees(double degrees) {
        return degrees - 360 * Math.round(degrees / 360);
    }

    private static Vec3 flatten(Vec3 vector) {
        Vec3 flattened = vector.multiply(1, 0, 1);
        return flattened.lengthSqr() < 1e-10 ? new Vec3(0, 0, 1) : flattened.normalize();
    }

    private static double getTurn(Vec3 from, Vec3 to) {
        return Math.toDegrees(Math.atan2(from.z * to.x - from.x * to.z, from.x * to.x + from.z * to.z));
    }

    private static Vec3 offsetFrom(Vec3 anchor, Stage stage, double x, double y, double z, double scale) {
        return anchor.add(stage.sideways.scale(x * scale)).add(0, y * scale, 0).add(stage.forward.scale(z * scale));
    }

    private Cam getAboveShot(Stage stage, double frame) {
        double progress = progress(frame, 704, HOVER_START);
        return lookAt(offsetFrom(stage.cameraAnchor, stage, 0.31 - 0.067 * progress, 3.0 - 0.1 * progress, 2.7 - 0.1 * progress,
                stage.scale), offsetFrom(stage.cameraAnchor, stage, 0.016, 1.1 + 0.15 * progress, 1.4 - 0.4 * progress, stage.scale));
    }

    private Cam getHoverShot(Stage stage, double frame) {
        double x, y, z;
        if (frame < ZOOM_START) {
            x = 0.2 + 0.03 * progress(frame, 843, ZOOM_START);
            y = -0.08;
            z = 0.594;
        } else if (frame < 911) {
            double zoomed = smooth(progress(frame, ZOOM_START, 911));
            x = 0.23 - 0.18 * zoomed;
            y = -0.08 + 0.042 * zoomed;
            z = 0.594 - 0.375 * zoomed;
        } else {
            double zoomed = 1 - Math.pow(1 - progress(frame, 911, ZOOM_OUT_END), 3);
            double drift = progress(frame, ZOOM_OUT_END, 1032);
            x = 0.05 + 0.4 * zoomed + 0.02 * drift;
            y = -0.038 - 0.15 * zoomed - 0.01 * drift;
            z = 0.219 + 1.25 * zoomed + 0.054 * drift;
        }

        double shakeStrength = 0;
        if (frame >= 911 && frame < 927) shakeStrength = 0.03;
        else if (frame >= 927 && frame < 974) shakeStrength = 0.02 * (1 - (frame - 927) / 47);
        return lookAt(offsetFrom(stage.hoverPos, stage, x, y, z, BALL_SCALE),
                offsetFrom(stage.hoverPos, stage, -0.004, 0.009, 0.002, BALL_SCALE)).withShake(frame, shakeStrength);
    }

    private Cam getLandingShot(Stage stage, double frame) {
        double fall = progress(frame, 1069, 1088);
        double settle = progress(frame, 1099, SHAKE_START);
        double closeUp = smooth(progress(frame, result.getResultFrame(), result.getResultFrame() + 16));
        fall *= fall;
        double distanceScale = 1;
        double extraHeight = 0;
        if (result.ancient) {
            distanceScale = 1.35;
            extraHeight = 0.06;
        }

        double x = 0.231 + 0.069 * (1 - fall) - 0.031 * settle - 0.05 * closeUp;
        double y = 0.075 + 1.185 * BOUNCE_SCALE * (1 - fall) - 0.005 * settle - 0.03 * closeUp;
        double z = (0.681 + 0.4 * (1 - fall) - 0.08 * settle) * 1.22 - 0.17 * closeUp;
        double aimHeight = 0.03 + 1.485 * BOUNCE_SCALE * (1 - fall) + 0.011 * closeUp + extraHeight;
        Vec3 ballPos = stage.landingPos.add(0, BALL_RADIUS, 0);
        double shakeStrength = 0;
        if (frame >= BALL_LANDS && frame < BALL_LANDS + 9) shakeStrength = 0.022 * (1 - (frame - BALL_LANDS) / 9);
        return lookAt(offsetFrom(ballPos, stage, x * distanceScale, y, z * distanceScale, BALL_SCALE),
                offsetFrom(ballPos, stage, -0.018 + 0.004 * closeUp, aimHeight, -0.035, BALL_SCALE)).withShake(frame, shakeStrength);
    }

    Ball getBall(double frame) {
        if (frame < BALL_RELEASE) return new Ball(getHandPos(frame), heldRadius, front, !isInHand);

        if (frame < FLIGHT_START) {
            Vec3 pos = getPassingPos(frame);
            if (frame < 288) pos = getHandPos(BALL_RELEASE - 0.01).lerp(pos, smooth(progress(frame, BALL_RELEASE, 288)));
            return new Ball(pos, heldRadius + (THROWN_BALL_RADIUS - heldRadius) * progress(frame, BALL_RELEASE, 300),
                    rotate(front, -(frame - BALL_RELEASE) * 11), true);
        }

        if (frame < BALL_ARRIVES) return new Ball(path.getBallPos(frame), BALL_RADIUS, rotate(front, getSpin(frame)), true);
        if (frame < HOVER_START + 20) {
            Vec3 pos = arrivalPos.lerp(stage.hoverPos, smooth(progress(frame, HOVER_START, HOVER_START + 20)));
            double settled = smooth(progress(frame, BALL_SHUTS + 2, HOVER_START + 20));
            double turn = getTurn(stage.forward, flatten(getMiddle().subtract(pos)));
            return new Ball(pos, BALL_RADIUS, rotate(stage.forward, turn * (1 - settled) + 12 * settled), true);
        }

        double bob = 0.03 * Math.sin((frame - HOVER_START - 20) * 0.09) * (1 - progress(frame, BALL_DROPS - 20, BALL_DROPS));
        double shakeStrength = 0;
        if (frame < CRYSTAL_BURSTS) shakeStrength = 0.0075 * progress(frame, ZOOM_START - 24, CRYSTAL_BURSTS - 6);
        Vec3 pos;
        if (frame < BALL_DROPS) pos = stage.hoverPos.add(0, bob, 0).add(getShake(frame, shakeStrength));
        else pos = getDroppedPos(stage, frame);
        return new Ball(pos, BALL_RADIUS, rotate(stage.forward, 12), true);
    }

    private double getSpin(double frame) {
        if (frame < LIGHT_START + 10) {
            return -110 - 5.5 * (Math.min(frame, GALAXY_START) - FLIGHT_START) - 3 * Math.max(0, frame - GALAXY_START);
        }
        double startTurn = getCameraTurn(684);
        double endTurn = startTurn + normaliseDegrees(getTurn(front, flatten(getMiddle().subtract(arrivalPos))) - startTurn);
        double cameraTurn = getCameraTurn(frame);
        return cameraTurn + (endTurn - cameraTurn) * smooth(progress(frame, 684, BALL_ARRIVES));
    }

    private double getCameraTurn(double frame) {
        return getTurn(front, flatten(getRideShot(rideEndKey, frame).direction)) + 204 - 48 * progress(frame, LIGHT_START + 10, DASH_START);
    }

    private static Vec3 getDroppedPos(Stage stage, double frame) {
        double restHeight = stage.landingPos.y + BALL_RADIUS;
        double fallen = progress(frame, BALL_DROPS, BALL_BOUNCES);
        double bounced = progress(frame, 1068, BALL_LANDS);
        double y;
        if (frame < BALL_BOUNCES) y = stage.hoverPos.y - (stage.hoverPos.y - restHeight) * 0.6 * fallen * fallen;
        else y = restHeight + 1.76 * BOUNCE_SCALE * BALL_SCALE * (1 - bounced * bounced);
        return new Vec3(stage.landingPos.x, y, stage.landingPos.z);
    }

    private static double[] getPassingKey(double frame) {
        int keyIndex = 0;
        while (keyIndex < PASSING_BALL_KEYS.length - 2 && frame >= PASSING_BALL_KEYS[keyIndex + 1][0]) keyIndex++;
        double progress = smooth(progress(frame, PASSING_BALL_KEYS[keyIndex][0], PASSING_BALL_KEYS[keyIndex + 1][0]));
        double[] values = new double[4];
        for (int column = 1; column < 4; column++) {
            values[column] = PASSING_BALL_KEYS[keyIndex][column]
                    + (PASSING_BALL_KEYS[keyIndex + 1][column] - PASSING_BALL_KEYS[keyIndex][column]) * progress;
        }
        return values;
    }

    private Vec3 getPassingPos(double frame) {
        double[] ballKey = getPassingKey(frame);
        Cam camera = getThrowShot(frame, throwCameraScale);
        double halfHeight = camera.getHalfHeight();
        double distance = THROWN_BALL_RADIUS / (ballKey[3] * halfHeight);
        return camera.pos.add(camera.direction.scale(distance)).add(camera.getRight().scale(ballKey[1] * distance * halfHeight * 16 / 9))
                .add(camera.getUp().scale(ballKey[2] * distance * halfHeight));
    }

    Vec3 getPulledPos(double frame) {
        return feet.add(0, height * 0.5 * (1 - progress(frame, SHRINK_START, SHRINK_END)), 0)
                .lerp(getBall(frame).pos, progress(frame, SHRINK_END, BEAM_END));
    }

    boolean isPokemonOut(double frame) {
        if (frame >= FLIGHT_START && frame < BALL_ARRIVES) {
            Vec3 cameraPos = getCamera(frame).pos;
            if (isSpaceClosed(frame) || isInsidePokemon(cameraPos) || isInSpace(frame) && isDark(getMiddle().subtract(cameraPos), frame)) {
                return false;
            }
        }
        return frame >= FLIGHT_START && frame < BALL_SHUTS || !result.caught && frame >= result.getResultFrame();
    }

    static double progress(double frame, double start, double end) {
        return Math.max(0, Math.min(1, (frame - start) / (end - start)));
    }

    static double smooth(double x) {
        x = Math.max(0, Math.min(1, x));
        return x * x * (3 - 2 * x);
    }

    private static double sampleFrame(double[] perFrame, double frame) {
        double index = Math.max(0, Math.min(perFrame.length - 1, frame - FLIGHT_START));
        int whole = (int) Math.min(perFrame.length - 2, index);
        return perFrame[whole] + (perFrame[whole + 1] - perFrame[whole]) * (index - whole);
    }

    private static double[] interpolateKeys(double[][] keys, double frame) {
        int keyIndex = 0;
        int keyCount = keys.length;
        while (keyIndex < keyCount - 2 && frame >= keys[keyIndex + 1][0]) keyIndex++;
        double[] previous = keys[Math.max(0, keyIndex - 1)];
        double[] from = keys[keyIndex], to = keys[keyIndex + 1];
        double[] next = keys[Math.min(keyCount - 1, keyIndex + 2)];
        double[] values = new double[from.length - 1];
        double duration = to[0] - from[0];
        double progress = progress(frame, from[0], to[0]);
        double remaining = 1 - progress;
        for (int column = 1; column < from.length; column++) {
            double startSlope = getSlope(previous, from, to, column) * duration;
            double endSlope = getSlope(from, to, next, column) * duration;
            values[column - 1] = from[column] * remaining * remaining * (1 + 2 * progress)
                    + to[column] * progress * progress * (1 + 2 * remaining) + startSlope * progress * remaining * remaining
                    - endSlope * progress * progress * remaining;
        }
        return values;
    }

    private static double getSlope(double[] before, double[] middle, double[] after, int column) {
        if (before == middle || middle == after) return 0;
        double slopeIn = (middle[column] - before[column]) / (middle[0] - before[0]);
        double slopeOut = (after[column] - middle[column]) / (after[0] - middle[0]);
        if (slopeIn * slopeOut <= 0) return 0;
        return 2 * slopeIn * slopeOut / (slopeIn + slopeOut);
    }

    static Vec3 rotate(Vec3 vector, double degrees) {
        double angle = Math.toRadians(degrees);
        double cos = Math.cos(angle), sin = Math.sin(angle);
        return new Vec3(vector.x * cos + vector.z * sin, vector.y, -vector.x * sin + vector.z * cos);
    }

    private static Cam lookAt(Vec3 cameraPos, Vec3 target) {
        Vec3 direction = target.subtract(cameraPos);
        return new Cam(cameraPos, direction.lengthSqr() < 1e-10 ? new Vec3(0, 0, 1) : direction.normalize(), FOV);
    }

    private static Vec3 getShake(double frame, double strength) {
        return switch ((int) (frame / 2) & 3) {
            case 0 -> new Vec3(strength, 0, 0);
            case 1 -> new Vec3(0, -strength, 0);
            case 2 -> new Vec3(-strength, 0, strength * 0.5);
            default -> new Vec3(0, strength, -strength * 0.5);
        };
    }
}
