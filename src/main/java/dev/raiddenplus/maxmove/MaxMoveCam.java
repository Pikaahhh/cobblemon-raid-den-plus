package dev.raiddenplus.maxmove;

import dev.raiddenplus.compat.RaidCamFrame;
import dev.raiddenplus.compat.RaidCamFrame.Vec;

import java.util.List;
import java.util.stream.Stream;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;

final class MaxMoveCam {
    static double aspectRatio = 16.0 / 9.0;

    record View(double[] eye, double[] lookAt, double fov) {}

    private MaxMoveCam() {}

    static View getView(Shot[] shots, Scene scene, double t) {
        Shot shot = shots[0];
        for (Shot next : shots) if (t >= next.start()) shot = next;
        View view = fitGiant(shot, scene, getShotView(shot, scene, t));
        return new View(moveOutOfBodies(view.eye, view.lookAt, scene, true), view.lookAt, view.fov);
    }

    private static View getShotView(Shot shot, Scene scene, double t) {
        double progress = smootherStep((t - shot.start()) / Math.max(1e-3, shot.end() - shot.start()));
        Pose from = shot.from(), to = shot.to();
        Body body = shot.onUser() ? scene.user : scene.getTarget();
        double bodySize = shot.onUser() ? scene.getUserSize() : scene.getTargetSize(body);
        double distanceFromBody = lerp(from.distance(), to.distance(), progress) * bodySize;
        double yawDegrees = lerp(from.yaw(), to.yaw(), progress);
        double yaw = Math.toRadians(yawDegrees);
        // Go further to the side when they're close or the camera ends up behind the user
        if (!shot.onUser() && scene.distance > 0) {
            double maxForward = Math.max(0.3 * scene.distance, 0.6 * scene.distance - scene.user.width() / 2);
            if (distanceFromBody * Math.cos(yaw) > maxForward) {
                yaw = Math.copySign(Math.acos(Math.min(1, maxForward / distanceFromBody)), yawDegrees == 0 ? 1 : yawDegrees);
            }
        }

        double[] forward = shot.onUser() ? scene.forward : mul(scene.forward, -1);
        double[] direction = add(mul(forward, Math.cos(yaw)), mul(scene.sideways, Math.sin(yaw)));
        double cameraDistance = distanceFromBody + (body.getHalfWidth() - body.width() * 0.5);
        double lookShift = Math.min(scene.distance, 4 * bodySize) * lerp(from.towardOther(), to.towardOther(), progress);
        double[] eye = add(body.feet(lerp(from.height(), to.height(), progress) * bodySize), mul(direction, cameraDistance));
        double[] lookAt = add(body.feet(lerp(from.lookHeight(), to.lookHeight(), progress) * bodySize), mul(forward, lookShift));
        return new View(eye, lookAt, lerp(from.fov(), to.fov(), progress));
    }

    // Moves back until a really big one fits on the screen, but never more than 1.8 times as far
    private static View fitGiant(Shot shot, Scene scene, View view) {
        Body giant = shot.onUser() ? scene.user : scene.getTarget();
        if (giant.height() < 4) return view;

        RaidCamFrame.Body body = new RaidCamFrame.Body(new Vec(giant.x(), giant.y(), giant.z()), giant.height(), giant.getHalfWidth() * 2);
        Vec lookAt = new Vec(view.lookAt[0], view.lookAt[1], view.lookAt[2]);
        Vec eye = new Vec(view.eye[0], view.eye[1], view.eye[2]);
        int pointsOnScreen = 0;
        for (int i = 0; i <= 20; i++) {
            double[] screenPos = RaidCamFrame.toScreen(eye, lookAt, view.fov, aspectRatio, body.getPointAt(i / 20.0));
            if (screenPos[0] >= 0 && screenPos[0] <= 1 && screenPos[1] >= 0 && screenPos[1] <= 1) pointsOnScreen++;
        }

        boolean closeUp = pointsOnScreen / 21.0 < 0.7;
        if (closeUp || RaidCamFrame.fits(eye, lookAt, view.fov, List.of(body), aspectRatio)) return view;
        double lowestY = getLowestCameraY(scene);
        for (double distanceScale = 1.04; distanceScale <= 1.8 + 1e-9; distanceScale *= 1.04) {
            Vec movedEye = lookAt.add(eye.subtract(lookAt).scale(distanceScale));
            if (movedEye.y() < lowestY) movedEye = movedEye.withY(lowestY);
            if (RaidCamFrame.fits(movedEye, lookAt, view.fov, List.of(body), aspectRatio)) {
                return new View(new double[]{movedEye.x(), movedEye.y(), movedEye.z()}, view.lookAt, view.fov);
            }
        }
        return view;
    }

    private static List<Body> getBodies(Scene scene) {
        return Stream.of(new Body[]{scene.user}, scene.targets, scene.others).flatMap(Stream::of).toList();
    }

    private static double getLowestCameraY(Scene scene) {
        return getBodies(scene).stream().mapToDouble(Body::y).min().getAsDouble() + 0.25;
    }

    private static double getClearance(Body body) {
        return 1.0 + 0.15 * Math.max(body.height(), body.width());
    }

    private static boolean isInsideBody(double[] pos, Scene scene) {
        return getBodies(scene).stream().anyMatch(body -> {
            double clearance = getClearance(body);
            double halfWidth = body.getHalfWidth() + clearance;
            return Math.abs(pos[0] - body.x()) < halfWidth && Math.abs(pos[2] - body.z()) < halfWidth && pos[1] > body.y() - clearance
                    && pos[1] < body.y() + body.height() + clearance;
        });
    }

    static double[] moveOutOfBodies(double[] eye, double[] lookAt, Scene scene, boolean canMoveBack) {
        if (!isInsideBody(eye, scene)) return eye;

        double lowestY = getLowestCameraY(scene);
        double[] cameraPos = eye;
        for (int pass = 0; pass < 4; pass++) {
            double[] direction = sub(cameraPos, lookAt);
            double distance = lengthOf(direction);
            double blockedStart = distance;
            double blockedEnd = distance;
            if (distance < 1e-6) return eye;
            direction = mul(direction, 1 / distance);
            // Works out how much of the view is blocked by Pokemon. One can overlap the next so it keeps checking until nothing changes
            boolean hasGrown = true;
            while (hasGrown) {
                hasGrown = false;
                for (Body body : getBodies(scene)) {
                    double[] blocked = getBlockedSpan(body, lookAt, direction);
                    if (blocked == null || blocked[0] >= blockedEnd || blocked[1] <= blockedStart
                            || blocked[0] >= blockedStart - 1e-9 && blocked[1] <= blockedEnd + 1e-9) {
                        continue;
                    }
                    blockedStart = Math.min(blockedStart, blocked[0]);
                    blockedEnd = Math.max(blockedEnd, blocked[1]);
                    hasGrown = true;
                }
            }
            if (blockedStart >= distance && blockedEnd <= distance) return cameraPos;
            boolean movesCloser = blockedStart > Math.max(1.0, 0.35 * distance)
                    && (!canMoveBack || distance - blockedStart < 0.6 * (blockedEnd - distance));
            if (!movesCloser && !canMoveBack) {
                if (blockedStart > 0.3) return add(lookAt, mul(direction, blockedStart - 0.02));
                return cameraPos;
            }
            cameraPos = add(lookAt, mul(direction, movesCloser ? blockedStart - 0.02 : blockedEnd + 0.02));
            cameraPos[1] = Math.max(cameraPos[1], lowestY);
            if (!isInsideBody(cameraPos, scene)) return cameraPos;
        }
        return cameraPos;
    }

    private static double[] getBlockedSpan(Body body, double[] lookAt, double[] direction) {
        double clearance = getClearance(body);
        double halfWidth = body.getHalfWidth() + clearance;
        double start = -1e9, end = 1e9;
        double[] min = {body.x() - halfWidth, body.y() - clearance, body.z() - halfWidth};
        double[] max = {body.x() + halfWidth, body.y() + body.height() + clearance, body.z() + halfWidth};
        for (int axis = 0; axis < 3; axis++) {
            double distanceToMin = (min[axis] - lookAt[axis]) / direction[axis];
            double distanceToMax = (max[axis] - lookAt[axis]) / direction[axis];
            if (Math.abs(direction[axis]) >= 1e-9) {
                start = Math.max(start, Math.min(distanceToMin, distanceToMax));
                end = Math.min(end, Math.max(distanceToMin, distanceToMax));
            } else if (lookAt[axis] <= min[axis] || lookAt[axis] >= max[axis]) return null;
        }
        if (start < end) return new double[]{start, end};
        return null;
    }

    static double[] getScreenSideways(Shot[] shots, Scene scene, Body body, double t) {
        double[] eye = getView(shots, scene, t).eye;
        double dx = body.x() - eye[0], dz = body.z() - eye[2];
        double distance = Math.sqrt(dx * dx + dz * dz);
        if (distance < 1e-3) return scene.sideways;
        return new double[]{-dz / distance, 0, dx / distance};
    }
}
