package dev.raiddenplus.compat;

import dev.raiddenplus.compat.RaidCamFrame.Body;
import dev.raiddenplus.compat.RaidCamFrame.Style;
import dev.raiddenplus.compat.RaidCamFrame.Vec;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;

final class RaidCamShots {
    private static final double LENS_CALL = 42;
    private static final double LENS_ATTACK = 48;
    private static final double LENS_WIND = 55;
    private static final double LENS_HIT = 45;
    private static final double LENS_SHRINK = 52;
    private static final double PUSH_IN = 0.08;

    private static List<Style> createShots(int firstSide, BiFunction<Double, Integer, Style> shot, double... distances) {
        List<Style> shots = new ArrayList<>();
        for (double scale : distances) for (int side : new int[]{firstSide, -firstSide}) shots.add(shot.apply(scale, side));
        return shots;
    }

    static List<Style> getAttackShots(Body user, Body target, Vec facing, int firstSide) {
        Vec userFeet = user.feet();
        double userHeight = user.height(), userWidth = user.width();
        Vec forward = target == null ? facing.flat() : target.feet().subtract(userFeet).flat();
        double eyeHeight;
        if (userHeight > 5) eyeHeight = userHeight * 0.4;
        else eyeHeight = Math.min(4, Math.max(0.8, userHeight * 0.55 + 0.5));
        Vec userMiddle = user.getPointAt(0.55);
        Vec targetMiddle;
        if (target == null) targetMiddle = userFeet.add(forward.scale(10)).add(0, userHeight * 0.5, 0);
        else targetMiddle = target.getPointAt(0.45);
        List<Body> subjects = target == null ? List.of(user) : List.of(user, target);
        return createShots(firstSide, (scale, side) -> {
            double back = Math.max(1.6 + userWidth * 0.5, (userHeight * 1.5 + userWidth * 0.5 + 2.6) * scale);
            double sideways = (userWidth * 0.5 + 1.2 + userHeight * 0.35) * scale;
            Vec eye = userFeet.subtract(forward.scale(back)).add(forward.right().scale(side * sideways)).add(0, eyeHeight, 0);
            return new Style(eye, lookBetween(eye, userMiddle, targetMiddle, 0.42), userMiddle, PUSH_IN, LENS_ATTACK, subjects, userFeet);
        }, 1.0, 0.8, 0.62, 0.48, 1.3);
    }

    static List<Style> getShrinkShots(Body pokemon, Vec toBoss, int firstSide) {
        Vec feet = pokemon.feet();
        Vec forward = toBoss.flat();
        double height = pokemon.height(), width = pokemon.width();
        Vec look = feet.add(0, height * 0.42, 0);
        return createShots(firstSide, (scale, side) -> {
            double distance = (height * 0.95 + width * 0.5 + 3) * scale;
            Vec eye = feet.add(forward.scale(distance)).add(forward.right().scale(side * distance * 0.45)).add(0, 1.4 + height * 0.08, 0);
            return new Style(eye, look, look, PUSH_IN * 2, LENS_SHRINK, List.of(pokemon), feet);
        }, 1.0, 0.85, 1.2, 0.7);
    }

    static List<Style> getCallShots(Body trainer, Body user, int firstSide) {
        Vec forward = user.feet().subtract(trainer.feet()).flat();
        double apart = Math.hypot(user.feet().x() - trainer.feet().x(), user.feet().z() - trainer.feet().z());
        Vec middle = trainer.feet().lerp(user.feet(), 0.5);
        double userHeight = user.height();
        Vec look = middle.add(0, Math.max(1.0, userHeight * 0.45), 0);
        return createShots(firstSide, (scale, side) -> {
            double distance = Math.max(4, apart * 0.75 + userHeight * 0.8 + 1.5) * scale;
            Vec eye = middle.add(forward.right().scale(side * distance)).add(forward.scale(distance * 0.45)).add(0, 1.5, 0);
            return new Style(eye, look, look, PUSH_IN * 0.75, LENS_CALL, List.of(trainer, user), middle);
        }, 1.0, 0.8, 1.25, 0.65);
    }

    static List<Style> getWindUpShots(Body boss, Vec targetsCentre, int firstSide) {
        Vec feet = boss.feet();
        Vec forward = feet.subtract(targetsCentre).flat();
        double gap = Math.hypot(feet.x() - targetsCentre.x(), feet.z() - targetsCentre.z());
        double bossWidth = boss.width();
        Vec look = boss.getPointAt(0.6);
        return createShots(firstSide, (scale, side) -> {
            double distance = Math.max(bossWidth * 0.5 + 3, gap * scale);
            Vec eye = feet.subtract(forward.scale(distance)).add(forward.right().scale(side * (bossWidth * 0.3 + 2 + gap * 0.15)))
                    .add(0, 1.2, 0);
            return new Style(eye, look, look, PUSH_IN * 0.5, LENS_WIND, List.of(boss), feet);
        }, 0.7, 0.85, 1.0, 0.55);
    }

    static List<Style> getHitShots(Body boss, List<Body> targets, int firstSide) {
        if (targets.isEmpty()) return List.of();

        Vec targetsCentre = getCentre(targets);
        Vec forward = boss.feet().subtract(targetsCentre).flat();
        double tallest = 0, spread = 0;
        for (Body target : targets) {
            tallest = Math.max(tallest, target.height());
            spread = Math.max(spread, Math.hypot(target.feet().x() - targetsCentre.x(), target.feet().z() - targetsCentre.z())
                    + target.width() * 0.5);
        }

        Vec look = targetsCentre.add(0, tallest * 0.5, 0);
        double baseHeight = tallest * 0.55 + 0.7;
        double eyeHeight = baseHeight > 5 ? 5 + (baseHeight - 5) * 0.55 : baseHeight;
        double baseDistance = tallest * 1.3 + spread + 2.5;
        return createShots(firstSide, (scale, side) -> {
            double distance = baseDistance * scale;
            Vec eye = targetsCentre.add(forward.scale(distance)).add(forward.right().scale(side * distance * 0.7)).add(0, eyeHeight, 0);
            return new Style(eye, look, look, PUSH_IN, LENS_HIT, targets, targetsCentre);
        }, 1.0, 0.8, 1.25, 0.62);
    }

    private static Vec lookBetween(Vec eye, Vec first, Vec second, double firstWeight) {
        Vec direction = first.subtract(eye).normalize().scale(firstWeight).add(second.subtract(eye).normalize().scale(1 - firstWeight));
        return eye.add((direction.lengthSqr() < 1e-6 ? second.subtract(eye) : direction).normalize().scale(10));
    }

    static Vec getCentre(List<Body> bodies) {
        Vec sum = Vec.ZERO;
        for (Body body : bodies) sum = sum.add(body.feet());
        return sum.scale(1.0 / bodies.size());
    }
}
