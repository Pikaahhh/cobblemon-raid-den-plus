package dev.raiddenplus.compat;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.function.UnaryOperator;

// Works out where the camera goes in battle. A camera is x, y, z, yaw, pitch with your Pokemon at 0 and the boss at -gap on z
final class BattleFraming {
    static final double FOV = 40;
    static final double MAX_RAID_FOV = 50;
    static final double GIANT_HEIGHT = 5;
    private static final double HALF_FOV_TAN = Math.tan(Math.toRadians(FOV / 2));
    private static final double MAX_RAID_HALF_FOV_TAN = Math.tan(Math.toRadians(MAX_RAID_FOV / 2));

    private static final double BOSS_SCREEN_X = 0.72;
    private static final double FEET_SCREEN_X = 0.27;
    private static final double FEET_SCREEN_Y = 0.845;
    private static final double EDGE_MARGIN = 0.07;
    private static final double TOP_MARGIN = 0.06;

    private static final double OWN_LEFT = 0.18;
    private static final double OWN_RIGHT = 0.29;
    private static final double OWN_MAX_HEIGHT = 0.5;

    private static final double BOSS_LEFT = 0.62;
    private static final double BOSS_RIGHT = 0.78;
    private static final double ALLY_MAX_SIZE_RATIO = 0.6;
    private static final double ALLY_MAX_HEIGHT = 0.3;
    private static final double OWN_TRAINER_WIDTH = 0.8;
    private static final double OWN_TRAINER_MARGIN = 0.03;
    private static final double HEAD_WEIGHT = 0.6;
    private static final double HEAD_SOFTENING = 0.7;
    private static final double OWN_POSITION_WEIGHT = 2.5;
    private static final double OWN_IN_FRAME_WEIGHT = 10;
    private static final double BOSS_RANGE_WEIGHT = 8;
    private static final double FRAME_WEIGHT = 1.5;
    private static final double BOSS_SIZE_WEIGHT = 1.6;
    private static final double OWN_TRAINER_WEIGHT = 5;
    private static final double OVERLAP_WEIGHT = 6;
    private static final double ALLY_SIZE_WEIGHT = 2;
    private static final double ALLY_TOO_CLOSE_WEIGHT = 2;

    private static final double MIN_CAMERA_HEIGHT = 1.2;
    private static final double LOOK_UP_LIMIT = Math.toRadians(-3);
    private static final double LOOK_DOWN_LIMIT = Math.toRadians(8);
    private static final double MAX_PITCH = 0.35;
    private static final double BOSS_MIN_DISTANCE = 1.0;
    private static final double OWN_MAX_DISTANCE_RATIO = 0.8;
    private static final double SLOPE_STEP = 1e-5;
    private static final double[] START_TURNS = {0, 0.35, -0.35, 0.7, -0.7};
    private static final double[] START_DISTANCES = {0.7, 1, 1.4};

    private static final double MAX_RAID_BOSS_SIZE = 0.5;
    private static final double MAX_RAID_OWN_SIZE = 0.62;
    private static final double MAX_RAID_BOSS_TOP = 0.56;
    private static final double MAX_RAID_OWN_TOP = 0.8;
    private static final double MAX_RAID_BOSS_SCREEN_X = 0.59;
    private static final double MAX_RAID_OWN_SCREEN_X = 0.34;

    private static String solvedKey = "";
    private static @Nullable Camera solvedCamera;

    record Camera(double x, double y, double z, double yaw, double pitch) {}

    enum Kind { POKEMON, TRAINER, YOU }

    record Person(double x, double z, double height, double width, Kind kind) {}

    private record ScreenPos(double x, double y) {}

    record Scene(double ownHeight, double gap, double bossY, double aspect, List<Person> others, double bossTop, double bossWidth) {
        // Rounded or it'd get worked out again for every tiny movement
        String getCacheKey() {
            long[] sizes = {Math.round(ownHeight * 20), Math.round(gap * 4), Math.round(bossY * 10), Math.round(aspect * 20),
                    Math.round(bossTop * 4), Math.round(bossWidth * 4)};
            return Arrays.toString(sizes) + others.stream()
                    .map(other -> Math.round(other.x * 2) + "," + Math.round(other.z * 2) + "," + Math.round(other.height * 4)).toList();
        }

        Camera getCamera() {
            String key = getCacheKey();
            if (solvedCamera == null || !key.equals(solvedKey)) {
                double[] found = findCamera();
                solvedCamera = new Camera(found[0], found[1], found[2], found[3], found[4]);
            }
            solvedKey = key;
            return solvedCamera;
        }

        private double[] findCamera() {
            double[] start = {0.6 + 0.3 * ownHeight, Math.max(MIN_CAMERA_HEIGHT, 0.4 + 0.3 * ownHeight), 3 + 2 * ownHeight, 0, 0};
            start[3] = Math.atan2(-start[0] * 0.5, -(-gap * 0.5 - start[2]));
            start = lineUp(start);
            double[] best = null;
            double lowestError = Double.MAX_VALUE;
            boolean bestHasBoss = false;
            for (double turn : START_TURNS) {
                for (double distance : START_DISTANCES) {
                    double cos = Math.cos(turn), sin = Math.sin(turn);
                    double[] camera = keepInFrame(limitCamera(new double[]{(start[0] * cos - start[2] * sin) * distance, start[1] * distance,
                            (start[0] * sin + start[2] * cos) * distance, start[3] + turn, start[4]}));
                    double error = sumOfSquares(getAllErrors(camera)) + (sumOfSquares(getOwnFrameErrors(camera)) > 1e-5 ? 1e6 : 0);
                    if (Math.abs(camera[4]) > MAX_PITCH || Double.isNaN(error)) continue;
                    boolean hasBoss = isBossInFrame(camera);
                    if (hasBoss == bestHasBoss ? error >= lowestError - 1e-9 : bestHasBoss) continue;
                    best = camera;
                    lowestError = error;
                    bestHasBoss = hasBoss;
                }
            }

            if (best == null) best = keepInFrame(start);
            if (isBossInFrame(best)) return best;
            double[] turned = best.clone();
            turned[3] = Math.atan2(-best[0], gap + best[2]) - Math.atan((BOSS_SCREEN_X - 0.5) * 2 * HALF_FOV_TAN * aspect);
            return turned;
        }

        private double[] lineUp(double[] camera) {
            double[] errors = getPositionErrors(camera);
            for (int i = 0; i < 60 && sumOfSquares(errors) > 1e-12; i++) {
                double[] step = solveEquations(computeSlopes(camera, errors, this::getPositionErrors), errors);
                if (step == null) return camera;
                double[] next = null;
                double scale = 1;
                for (int tries = 0; tries < 10 && next == null; tries++, scale *= 0.5) {
                    double[] moved = stepCamera(camera, step, scale);
                    if (sumOfSquares(getPositionErrors(moved)) < sumOfSquares(errors)) next = moved;
                }
                if (next == null) return camera;
                camera = next;
                errors = getPositionErrors(camera);
            }
            return camera;
        }

        private double[] keepInFrame(double[] camera) {
            double damping = 1e-3;
            double[] errors = getAllErrors(camera);
            for (int i = 0; i < 120 && sumOfSquares(errors) > 1e-12; i++) {
                double[][] slopes = computeSlopes(camera, errors, this::getAllErrors);
                double[][] squares = new double[5][5];
                double[] gradient = new double[5];
                for (int row = 0; row < errors.length; row++) {
                    for (int x = 0; x < 5; x++) {
                        gradient[x] += slopes[row][x] * errors[row];
                        for (int y = 0; y < 5; y++) squares[x][y] += slopes[row][x] * slopes[row][y];
                    }
                }
                double[] next = null;
                for (int tries = 0; tries < 12 && next == null; tries++) {
                    double[][] damped = new double[5][];
                    for (int x = 0; x < 5; x++) {
                        damped[x] = squares[x].clone();
                        damped[x][x] += damping * Math.max(1e-9, squares[x][x]);
                    }
                    double[] step = solveEquations(damped, gradient);
                    double[] moved = step == null ? null : stepCamera(camera, step, 1);
                    if (moved != null && sumOfSquares(getAllErrors(moved)) < sumOfSquares(errors)) next = moved;
                    damping *= next == null ? 10 : 0.3;
                }
                if (next == null) return camera;
                camera = next;
                errors = getAllErrors(camera);
            }
            return camera;
        }

        private double getBossMiddle() { return bossY + (bossTop - bossY) * 0.3; }
        private double getOwnWidth() { return Math.max(0.8, ownHeight * 0.8); }

        private boolean isBossInFrame(double[] camera) {
            double bossDistance = getDepth(camera, 0, getBossMiddle(), -gap);
            if (bossDistance < BOSS_MIN_DISTANCE || getDepth(camera, 0, ownHeight * 0.5, 0) > OWN_MAX_DISTANCE_RATIO * bossDistance) {
                return false;
            }
            double screenX = toScreen(camera, 0, getBossMiddle(), -gap).x;
            return screenX >= EDGE_MARGIN && screenX <= 1 - EDGE_MARGIN;
        }

        private double[] getPositionErrors(double[] camera) {
            ScreenPos boss = toScreen(camera, 0, bossY, -gap);
            ScreenPos feet = toScreen(camera, 0, 0, 0);
            ScreenPos head = toScreen(camera, 0, ownHeight, 0);
            double bossScreenY = Math.clamp(0.75 - 0.09 * (bossY - 1), 0.6, 0.8);
            double headScreenY = FEET_SCREEN_Y - Math.clamp(0.22 + 0.145 * (ownHeight / 1.167 - 0.6), 0.15, OWN_MAX_HEIGHT - 0.02);
            return new double[]{boss.x - BOSS_SCREEN_X, boss.y - bossScreenY, feet.x - FEET_SCREEN_X, feet.y - FEET_SCREEN_Y,
                    HEAD_WEIGHT * (head.y - headScreenY)};
        }

        private double[] getOwnFrameErrors(double[] camera) {
            double distance = getDepth(camera, 0, ownHeight * 0.5, 0);
            if (distance < 0.3) return new double[]{1, 1, 1, 1, 1, 1};
            double halfWidth = 0.5 * getOwnWidth() / distance / (2 * HALF_FOV_TAN * aspect);
            double screenX = toScreen(camera, 0, ownHeight * 0.5, 0).x;
            double top = toScreen(camera, 0, ownHeight, 0).y;
            double feet = toScreen(camera, 0, 0, 0).y;
            return new double[]{Math.min(0, screenX - halfWidth - 0.02), Math.max(0, screenX + halfWidth - 0.98), Math.min(0, top - 0.05),
                    Math.max(0, feet - 0.97), distanceOutside(screenX, OWN_LEFT, OWN_RIGHT), Math.max(0, (feet - top) - OWN_MAX_HEIGHT)};
        }

        private double[] getAllErrors(double[] camera) {
            double[] positionErrors = getPositionErrors(camera);
            double[] frameErrors = getOwnFrameErrors(camera);
            positionErrors[4] *= HEAD_SOFTENING;
            for (int i = 2; i <= 4; i++) positionErrors[i] *= OWN_POSITION_WEIGHT;
            double[] errors = Arrays.copyOf(positionErrors, 14 + 6 * others.size());
            double viewWidth = 2 * HALF_FOV_TAN * aspect;
            double bossTopY = toScreen(camera, 0, bossTop, -gap).y;
            double bossFeetY = toScreen(camera, 0, 0, -gap).y;
            double bossScreenX = toScreen(camera, 0, getBossMiddle(), -gap).x;
            double bossDistance = getDepth(camera, 0, getBossMiddle(), -gap);
            double bossHalfWidth = 0.5 * bossWidth / Math.max(0.3, bossDistance) / viewWidth;
            double ownScreenX = toScreen(camera, 0, ownHeight * 0.5, 0).x;
            double ownDistance = getDepth(camera, 0, ownHeight * 0.5, 0);
            double ownScreenHeight = toScreen(camera, 0, 0, 0).y - toScreen(camera, 0, ownHeight, 0).y;
            errors[5] = FRAME_WEIGHT * Math.min(0, bossTopY - TOP_MARGIN);
            errors[6] = BOSS_SIZE_WEIGHT * ((bossFeetY - bossTopY) - Math.clamp(0.35 * Math.sqrt(bossTop / 5.0), 0.24, 0.48));
            for (int i = 0; i < 6; i++) errors[7 + i] = OWN_IN_FRAME_WEIGHT * frameErrors[i];
            errors[13] = BOSS_RANGE_WEIGHT * distanceOutside(bossScreenX, BOSS_LEFT, BOSS_RIGHT);
            for (int i = 0; i < others.size(); i++) {
                Person other = others.get(i);
                int firstError = 14 + 6 * i;
                ScreenPos middle = toScreen(camera, other.x, other.height * 0.5, other.z);
                double distance = getDepth(camera, other.x, other.height * 0.5, other.z);
                if (other.kind == Kind.YOU) {
                    if (distance <= 0.3) continue;
                    double halfWidth = 0.5 * OWN_TRAINER_WIDTH / distance / viewWidth;
                    double overlapLeft = middle.x + halfWidth + OWN_TRAINER_MARGIN;
                    double overlapRight = 1 + OWN_TRAINER_MARGIN - (middle.x - halfWidth);
                    if (overlapLeft > 0 && overlapRight > 0) {
                        errors[firstError + 2] = OWN_TRAINER_WEIGHT * Math.min(overlapLeft, overlapRight);
                    }
                    continue;
                }
                double halfWidth = 0.5 * other.width / Math.max(0.3, distance) / viewWidth;
                double feetY = toScreen(camera, other.x, 0, other.z).y;
                double topY = toScreen(camera, other.x, other.height, other.z).y;
                if (distance > 0.3 && distance < bossDistance) {
                    double overlapX = Math.min(middle.x + halfWidth, bossScreenX + bossHalfWidth)
                            - Math.max(middle.x - halfWidth, bossScreenX - bossHalfWidth);
                    double overlapY = Math.min(feetY, bossFeetY) - Math.max(topY, bossTopY);
                    if (overlapX > 0 && overlapY > 0) errors[firstError + 2] = OVERLAP_WEIGHT * (Math.min(overlapX, overlapY) + 0.02);
                }
                if (other.kind != Kind.POKEMON) continue;
                errors[firstError] = FRAME_WEIGHT * distanceOutside(middle.x, EDGE_MARGIN, 1 - EDGE_MARGIN);
                errors[firstError + 1] = FRAME_WEIGHT * distanceOutside(middle.y, EDGE_MARGIN, 1 - EDGE_MARGIN);
                if (distance > ownDistance) {
                    double neededGap = 0.5 * getOwnWidth() / ownDistance / viewWidth + halfWidth;
                    errors[firstError + 3] = 0.6 * FRAME_WEIGHT * Math.max(0, neededGap - Math.abs(middle.x - ownScreenX));
                }
                errors[firstError + 4] = ALLY_SIZE_WEIGHT * (distance > 0.3
                        ? Math.max(0, (feetY - topY) - Math.max(ALLY_MAX_SIZE_RATIO * ownScreenHeight, ALLY_MAX_HEIGHT)) : 1);
                errors[firstError + 5] = ALLY_TOO_CLOSE_WEIGHT * Math.max(0, ownDistance - distance) / Math.max(0.5, ownDistance);
            }
            return errors;
        }

        private ScreenPos toScreen(double[] camera, double x, double y, double z) {
            double yaw = camera[3], pitch = camera[4];
            double fx = Math.sin(yaw) * Math.cos(pitch), fy = -Math.sin(pitch), fz = -Math.cos(yaw) * Math.cos(pitch);
            double rx = Math.cos(yaw), rz = Math.sin(yaw);
            double ux = -rz * fy, uy = rz * fx - rx * fz, uz = rx * fy;
            double dx = x - camera[0], dy = y - camera[1], dz = z - camera[2];
            double depth = Math.max(1e-3, dx * fx + dy * fy + dz * fz);
            return new ScreenPos(0.5 + (dx * rx + dz * rz) / depth / (2 * HALF_FOV_TAN * aspect),
                    0.5 - (dx * ux + dy * uy + dz * uz) / depth / (2 * HALF_FOV_TAN));
        }
    }

    private static double[] limitCamera(double[] camera) {
        camera[1] = Math.max(MIN_CAMERA_HEIGHT, camera[1]);
        camera[4] = Math.clamp(camera[4], LOOK_UP_LIMIT, LOOK_DOWN_LIMIT);
        return camera;
    }

    private static double[] stepCamera(double[] camera, double[] step, double scale) {
        double[] moved = camera.clone();
        for (int i = 0; i < 5; i++) moved[i] -= step[i] * scale;
        return limitCamera(moved);
    }

    private static double[][] computeSlopes(double[] camera, double[] errors, UnaryOperator<double[]> getErrors) {
        double[][] slopes = new double[errors.length][5];
        for (int j = 0; j < 5; j++) {
            double[] moved = camera.clone();
            moved[j] += SLOPE_STEP;
            double[] movedErrors = getErrors.apply(moved);
            for (int i = 0; i < errors.length; i++) slopes[i][j] = (movedErrors[i] - errors[i]) / SLOPE_STEP;
        }
        return slopes;
    }

    private static double sumOfSquares(double[] values) {
        double sum = 0;
        for (double value : values) sum += value * value;
        return sum;
    }

    private static double distanceOutside(double value, double min, double max) {
        return Math.min(0, value - min) + Math.max(0, value - max);
    }

    private static double getDepth(double[] camera, double x, double y, double z) {
        double yaw = camera[3], pitch = camera[4];
        return (x - camera[0]) * Math.sin(yaw) * Math.cos(pitch) - (y - camera[1]) * Math.sin(pitch)
                - (z - camera[2]) * Math.cos(yaw) * Math.cos(pitch);
    }

    private static double @Nullable [] solveEquations(double[][] coefficients, double[] constants) {
        double[][] matrix = new double[5][];
        for (int i = 0; i < 5; i++) {
            matrix[i] = Arrays.copyOf(coefficients[i], 6);
            matrix[i][5] = constants[i];
        }

        for (int column = 0; column < 5; column++) {
            int pivot = column;
            for (int i = column + 1; i < 5; i++) if (Math.abs(matrix[i][column]) > Math.abs(matrix[pivot][column])) pivot = i;
            if (Math.abs(matrix[pivot][column]) < 1e-12) return null;
            Collections.swap(Arrays.asList(matrix), column, pivot);
            for (int i = 0; i < 5; i++) {
                if (i == column) continue;
                double factor = matrix[i][column] / matrix[column][column];
                for (int j = column; j <= 5; j++) matrix[i][j] -= factor * matrix[column][j];
            }
        }

        double[] solution = new double[5];
        for (int i = 0; i < 5; i++) solution[i] = matrix[i][5] / matrix[i][i];
        return solution;
    }

    // You're always the first of the four trainers
    static Camera findMaxRaidCamera(double ownHeight, double bossGap, double bossTop, double aspect, List<Vec3> trainers) {
        solvedCamera = null;
        boolean isGiant = ownHeight > GIANT_HEIGHT;
        double cameraHeight = 1.6;
        double viewWidth = 2 * MAX_RAID_HALF_FOV_TAN * aspect;
        double minBossDistance = Math.max(15, bossTop / (MAX_RAID_BOSS_SIZE * 2 * MAX_RAID_HALF_FOV_TAN));
        double minOwnDistance = Math.max(7, ownHeight / (MAX_RAID_OWN_SIZE * 2 * MAX_RAID_HALF_FOV_TAN));
        double bestRight = 8;
        double bestBack = 5;
        double bestYaw = 0;
        double bestDistance = minBossDistance;
        double lowestPenalty = Double.MAX_VALUE;
        for (double bossDistance = minBossDistance; bossDistance < minBossDistance + (isGiant ? 22 : 10); bossDistance += 0.5) {
            for (double back = -6; back < Math.min(16, bossDistance - bossGap - 0.5); back += 0.25) {
                double right = Math.sqrt(bossDistance * bossDistance - (bossGap + back) * (bossGap + back));
                double turn = Math.atan2(right, bossGap + back) + Math.atan(((isGiant ? 0.7 : MAX_RAID_BOSS_SCREEN_X) - 0.5) * viewWidth);
                double ownScreenX = toScreenX(0, 0, right, back, turn, viewWidth);
                double ownDistance = Math.hypot(right, back);
                double wantedScreenX = MAX_RAID_OWN_SCREEN_X;
                double distanceCost = 0.03;
                if (isGiant) {
                    wantedScreenX = 0.27;
                    distanceCost = 0.01;
                }
                double penalty = Math.abs(ownScreenX - wantedScreenX) + (bossDistance - minBossDistance) * distanceCost + Math.max(0,
                        minOwnDistance - ownDistance) * 0.4;
                for (int i = 0; i < trainers.size(); i++) {
                    Vec3 trainer = trainers.get(i);
                    double screenX = toScreenX(trainer.x, trainer.z, right, back, turn, viewWidth);
                    double distance = Math.hypot(trainer.x - right, trainer.z - back);
                    if (i == 0) penalty += !isGiant && screenX > -0.06 && screenX < 1.06 ? 1 + screenX : 0;
                    else if (distance < 5 && screenX > -0.1 && screenX < 1.1) penalty += 0.2 * (6 - distance);
                    else if (distance < ownDistance && Math.abs(screenX - ownScreenX) < 0.07) {
                        penalty += 0.3 - Math.abs(screenX - ownScreenX);
                    }
                }
                if (penalty >= lowestPenalty) continue;
                lowestPenalty = penalty;
                bestRight = right;
                bestBack = back;
                bestYaw = -turn;
                bestDistance = bossDistance;
            }
        }

        double pitch = Math.min(Math.atan(MAX_RAID_BOSS_TOP * MAX_RAID_HALF_FOV_TAN) - Math.atan2(bossTop - cameraHeight, bestDistance),
                Math.atan(MAX_RAID_OWN_TOP * MAX_RAID_HALF_FOV_TAN) - Math.atan2(ownHeight - cameraHeight,
                Math.hypot(bestRight, bestBack)));
        return new Camera(bestRight, cameraHeight, bestBack, bestYaw, Mth.clamp(pitch, Math.toRadians(-16), Math.toRadians(4)));
    }

    private static double toScreenX(double x, double z, double right, double back, double turn, double viewWidth) {
        double angle = Math.atan2(right - x, back - z) - turn;
        while (angle > Math.PI) angle -= 2 * Math.PI;
        while (angle < -Math.PI) angle += 2 * Math.PI;
        if (Math.abs(angle) > 1.5) return -9;
        return 0.5 - Math.tan(angle) / viewWidth;
    }

    // Finds a camera spot for a duel. The sizes are height and width
    static Camera findDuelCamera(double[] ownSize, double bossGap, double bossY, double aspect, List<Person> others, double[] bossSize) {
        solvedCamera = null;
        double fov = Math.toRadians(FOV);
        double halfAcross = Math.atan(HALF_FOV_TAN * aspect);
        Camera best = new Camera(4, 2, 5, 0, 0);
        double lowestPenalty = Double.MAX_VALUE;
        for (double cameraHeight = 1.4; cameraHeight <= 3.8; cameraHeight += 0.6) {
            for (double side = -20; side <= 20; side += 0.5) {
                for (double back = 0; back <= 16; back += 0.5) {
                    double ownDistance = Math.hypot(side, back);
                    double bossDistance = Math.hypot(side, back + bossGap);
                    if (ownDistance < ownSize[1] / 2 + 2.5 || bossDistance < bossSize[1] / 2 + 3) continue;
                    double ownAngle = Math.atan2(-side, back);
                    double ownHalfAngle = Math.asin(Math.min(0.99, ownSize[1] / 2 / ownDistance));
                    double bossAngle = Math.atan2(-side, back + bossGap);
                    double bossHalfAngle = Math.asin(Math.min(0.99, bossSize[1] / 2 / bossDistance));
                    double leftEdge = Math.min(ownAngle - ownHalfAngle, bossAngle - bossHalfAngle);
                    double rightEdge = Math.max(ownAngle + ownHalfAngle, bossAngle + bossHalfAngle);
                    double yaw = (leftEdge + rightEdge) / 2;
                    double angleBetween = (bossAngle - ownAngle) * Math.signum(side) - ownHalfAngle - bossHalfAngle;
                    double topAngle = Math.max(Math.atan2(ownSize[0] - cameraHeight, ownDistance),
                            Math.atan2(bossY + bossSize[0] - cameraHeight, bossDistance));
                    double bottomAngle = Math.min(Math.atan2(-cameraHeight, ownDistance), Math.atan2(bossY - cameraHeight, bossDistance));
                    double penalty = bossDistance * 0.02 + ownDistance * 0.01 + (side < 0 ? 0.25 : 0) + cameraHeight * 0.02;
                    penalty += Math.max(0, 0.03 - angleBetween) * 12 + Math.max(0, (rightEdge - leftEdge) / 2 - halfAcross * 0.86) * 12;
                    penalty += Math.max(0, topAngle - bottomAngle - fov * 0.72) * 12;
                    for (Person other : others) {
                        double distance = Math.hypot(other.x - side, other.z - back);
                        double angle = Math.atan2(other.x - side, back - other.z);
                        double width = 0.9;
                        if (other.kind == Kind.POKEMON) width = other.width;
                        double halfAngle = Math.asin(Math.min(0.99, width / 2 / Math.max(0.5, distance)));
                        if (distance < 2) penalty += 2;
                        if (other.kind == Kind.YOU && Math.abs(angle - yaw) < halfAcross + halfAngle) penalty += 0.3;
                        if (distance < bossDistance && Math.abs(angle - bossAngle) < bossHalfAngle + halfAngle) penalty += 0.8;
                        if (distance < ownDistance && Math.abs(angle - ownAngle) < ownHalfAngle + halfAngle) penalty += 0.4;
                    }
                    if (penalty >= lowestPenalty) continue;
                    lowestPenalty = penalty;
                    best = new Camera(side, cameraHeight, back, yaw, -(topAngle + bottomAngle) / 2 + fov * 0.05);
                }
            }
        }
        return best;
    }
}
