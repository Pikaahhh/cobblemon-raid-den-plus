package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.megafight.GuardPen.*;

final class GuardFx {
    private static final int AURA = 0x2A8BE2;
    private static final int AURA_LIGHT = 0x61D1E5;
    private static final int AURA_PALE = 0xD2F4FF;
    private static final int AURA_DARK = 0x1246A0;
    private static final Strip ORB = new Strip("orb/energyorb", 32, 128, 32, 32);
    private static final Strip GLOW = new Strip("orb/largefadeorb", 143, 13, 13, 13);
    private static final Strip MOTE = new Strip("orb/xsfadeorb", 45, 5, 5, 5);
    private static final Strip WISP = new Strip("aura_white", 8, 56, 8, 8);
    private static final Strip HIT = new Strip("hit", 32, 160, 32, 32);
    private static final Strip RAYS = new Strip("dashburst", 320, 64, 64, 64);

    private static final int PHYSICAL = 0xFF7A28;
    private static final int PHYSICAL_LIGHT = 0xFFD8A8;
    private static final int SPECIAL = 0x4896FF;
    private static final int SPECIAL_LIGHT = 0xC4E4FF;
    private static final double[][][] FACETS = createFacets();

    private static final int AMBER = 0xFF9D33;
    private static final int AMBER_LIGHT = 0xFFD49A;
    private static final int EARTH = 0x663500;

    private static final int CLAY = 0xB2843E;
    private static final int CLAY_DARK = 0x5A3C1C;
    private static final int CLAY_LIGHT = 0xFFD9A0;

    private static final int MOSS = 0x1E8424;
    private static final int MOSS_DARK = 0x125018;
    private static final int SPROUT = 0x68E050;
    private static final int SAP = 0xE8FFC0;

    private static final int FIRE = 0xFF3A12;
    private static final int FIRE_LIGHT = 0xFFC04A;
    private static final int FIRE_DARK = 0x8A1408;

    private static final int ICE = 0xB4F2FF;
    private static final int COLD = 0x63D0FF;

    private GuardFx() {}

    static void drawAbsorbing(GuardPen pen, Vec3 pos, double width, double height, double radius, double charge, double sinceHit,
            double time, double age) {
        double openRadius = radius * clamp01(age / 0.3);
        double orbSize = getOrbSize(charge);
        double orbHeight = height + 0.5 + orbSize / 2;
        pen.startFrom(pos).onFloor(0).drawRing(0, openRadius, AURA, 0.16);
        for (int i = 0; i < 2; i++) {
            double progress = 1 - getLoopProgress(time, 1.3, i / 2.0);
            double ringRadius = openRadius * progress;
            if (ringRadius > width) pen.onFloor(1).drawRing(ringRadius - 0.25, ringRadius, AURA_LIGHT, progress > 0.8 ? 0.25 : 0.4);
        }

        drawRim(pen, openRadius, sinceHit < 0.2 ? WHITE : AURA);
        drawAura(pen, width, height, charge, time);
        drawOrb(pen.up(orbHeight), orbSize * (sinceHit < 0.15 ? 1.2 : 1), time);
        for (int i = 0; i < 14 + 30 * charge; i++) {
            double period = 0.7 + 0.4 * hash(i, 1);
            double progress = getLoopProgress(time, period, hash(i, 2));
            long loopSeed = getLoopCount(time, period, hash(i, 2)) * 31 + i;
            pen.around(TAU * hash(loopSeed, 3) + progress * 1.5, (1.6 + radius * 0.45 * hash(loopSeed, 4)) * (1 - progress),
                    orbHeight * (0.1 + 0.9 * progress)).drawStrip(MOTE, 5 * TEXEL, 0, (int) (progress * 8), i % 3 == 0 ? AURA_PALE
                    : AURA_LIGHT, 1, true);
        }
    }

    private static double getOrbSize(double charge) { return 0.8 + 2.4 * charge; }

    private static void drawOrb(GuardPen pen, double size, double time) {
        for (int i = 0; i < 3; i++) pen.drawDisc(size * (0.9 - 0.13 * i), 2 * TEXEL, AURA_DARK, 0.3, true);
        pen.drawStrip(ORB, size * 1.3, 0, (int) (time * 8), AURA_LIGHT, 1, false);
        pen.drawStrip(ORB, size * 1.3, 1, (int) (time * 8) + 2, AURA, 0.75, true);
        pen.drawDisc(size * 0.22 * (1 + 0.1 * Math.sin(time * 20)), TEXEL, AURA_PALE, 1, true);
    }

    private static void drawAura(GuardPen pen, double width, double height, double charge, double time) {
        for (int i = 0; i < 10 + (int) Math.round(16 * charge); i++) {
            double period = 0.6 + 0.3 * hash(i, 9);
            double progress = getLoopProgress(time, period, hash(i, 10));
            pen.around(TAU * hash(getLoopCount(time, period, hash(i, 10)) * 17 + i, 11), Math.max(0.7, width * 0.5) + 0.2,
                    height * (0.05 + 0.85 * hash(i, 12)) + 0.8 * progress).drawStrip(WISP, 0.5 + 0.5 * charge, 0, (int) (progress * 7),
                    i % 3 == 0 ? AURA_PALE : AURA_LIGHT, 1, i % 2 == 0);
        }
    }

    private static void drawRim(GuardPen pen, double radius, int rgb) {
        if (radius < 0.4) return;
        pen.onFloor(2).drawRing(radius - 0.5, radius - 0.25, AURA_DARK, 0.5);
        pen.onFloor(2 + 1 / 3.0).drawRing(radius - 0.25, radius, rgb, 1);
    }

    static void drawBlastWarning(GuardPen pen, Vec3 pos, double width, double height, double radius, double charge, double progress,
            double time) {
        pen.startFrom(pos).onFloor(0).drawRing(0, radius, AURA_DARK, 0.25);
        pen.onFloor(1).drawRing(0, radius * progress, AURA, 0.35);
        if (radius * progress > 0.4) pen.onFloor(1.5).drawRing(radius * progress - 0.25, radius * progress, AURA_PALE, 0.9);
        int rgb = AURA;
        if (getLoopProgress(time, progress > 0.6 ? 0.16 : 0.32, 0) < 0.5) rgb = WHITE;
        drawRim(pen, radius, rgb);
        drawAura(pen, width, height, Math.max(0.3, charge), time * 1.5);
        double sinkProgress = smooth((progress - 0.8) / 0.2);
        drawOrb(pen.up((height + 0.5 + getOrbSize(charge) / 2) * (1 - sinkProgress) + height * 0.5 * sinkProgress),
                getOrbSize(charge) * (1 + 0.08 * Math.sin(time * 30)) * (1 - 0.4 * sinkProgress), time);
    }

    static void drawBlast(GuardPen pen, Vec3 pos, double radius, double charge, double age) {
        double blastRadius = radius * smooth(age / 0.22);
        double opacity = toQuarters(1 - clamp01((age - 0.2) / 0.5));
        double progress = age / 0.4;
        pen.startFrom(pos).onFloor(0).drawRing(0, blastRadius, AURA, 0.5 * opacity);
        pen.onFloor(1).drawRing(blastRadius * 0.82, blastRadius, AURA_PALE, opacity);
        if (progress < 1) {
            pen.up(1.5).drawStrip(ORB, (3 + radius * 0.7) * smooth(progress * 1.4), 0, (int) (age * 20), AURA_LIGHT, 1 - progress, true);
            pen.drawStrip(RAYS, 5 + radius * 0.6, 0, (int) (progress * 5), AURA_PALE, 1, true);
        }

        int pieceCount = (int) (16 + radius * 11);
        for (int i = 0; i < pieceCount; i++) {
            double distance = radius * Math.sqrt((i + 0.5) / pieceCount) * 0.96;
            double since = age - 0.2 * distance / radius;
            double life = 0.45 + 0.2 * hash(i, 5);
            double size = (0.7 + 0.5 * hash(i, 6)) * (1.35 - 0.5 * distance / radius);
            double angle = i * GOLDEN_ANGLE;
            if (since < 0 || since > life) continue;
            if (i % 3 == 0) {
                pen.around(angle, distance, 0.5 + since * 1.4).drawStrip(HIT, size * 1.3, i, (int) (since / life * 5), AURA_PALE, 1, false);
            } else if (i % 3 == 1) {
                pen.around(angle, distance, 0.4 + since * 1.8).drawStrip(ORB, size * (1 + 1.6 * since / life), i, i + (int) (since * 16),
                        AURA_LIGHT, toQuarters(1 - 0.75 * since / life), true);
            } else {
                pen.around(angle, distance, 0.3 + since * (2 + 2 * hash(i, 13)))
                        .drawStrip(GLOW, size * 0.9, 0, 3 + (int) (since / life * 6), i % 2 == 0 ? AURA_LIGHT : AURA, 1, i % 4 == 0);
            }
        }

        if (age >= 1) return;
        for (int i = 0; i < 26 + 30 * charge; i++) {
            double speed = (5 + 9 * hash(i, 8)) * (0.4 + 0.6 * radius / CounterAct.MAX_RADIUS);
            double height = 0.6 + (4 + 5 * hash(i, 9)) * age - 10 * age * age;
            if (height > 0) {
                pen.around(TAU * hash(i, 7), speed * age, height)
                        .drawStrip(MOTE, 5 * TEXEL, 0, 4 + (int) (age * 4), i % 2 == 0 ? AURA_LIGHT : AURA_PALE, 1, true);
            }
        }
    }

    // The flat faces a shield is made of. Each one is its 3 corners, the middle, then the middle again pushed out to the sphere
    private static double[][][] createFacets() {
        double goldenRatio = (1 + Math.sqrt(5)) / 2;
        double[][] corners = {{-1, goldenRatio, 0}, {1, goldenRatio, 0}, {-1, -goldenRatio, 0}, {1, -goldenRatio, 0}, {0, -1, goldenRatio},
                {0, 1, goldenRatio}, {0, -1, -goldenRatio}, {0, 1, -goldenRatio}, {goldenRatio, 0, -1}, {goldenRatio, 0, 1},
                {-goldenRatio, 0, -1}, {-goldenRatio, 0, 1}};
        int[][] faces = {{0, 11, 5}, {0, 5, 1}, {0, 1, 7}, {0, 7, 10}, {0, 10, 11}, {1, 5, 9}, {5, 11, 4}, {11, 10, 2}, {10, 7, 6},
                {7, 1, 8}, {3, 9, 4}, {3, 4, 2}, {3, 2, 6}, {3, 6, 8}, {3, 8, 9}, {4, 9, 5}, {2, 4, 11}, {6, 2, 10}, {8, 6, 7}, {9, 8, 1}};
        List<double[][]> triangles = new ArrayList<>();
        for (int[] face : faces) {
            triangles.add(new double[][]{normalise(corners[face[0]]), normalise(corners[face[1]]), normalise(corners[face[2]])});
        }
        for (int round = 0; round < 2; round++) {
            List<double[][]> smaller = new ArrayList<>();
            for (double[][] triangle : triangles) {
                double[] a = normalise(add(triangle[0], triangle[1]));
                double[] b = normalise(add(triangle[1], triangle[2]));
                double[] c = normalise(add(triangle[2], triangle[0]));
                smaller.addAll(List.of(new double[][]{triangle[0], a, c}, new double[][]{a, triangle[1], b},
                        new double[][]{c, b, triangle[2]}, new double[][]{a, b, c}));
            }
            triangles = smaller;
        }

        return triangles.stream().map(triangle -> {
            double[] sum = add(add(triangle[0], triangle[1]), triangle[2]);
            return new double[][]{triangle[0], triangle[1], triangle[2], {sum[0] / 3, sum[1] / 3, sum[2] / 3}, normalise(sum)};
        }).toArray(double[][][]::new);
    }

    static int getGemColour(boolean physical, boolean isLight) {
        if (physical) {
            return isLight ? PHYSICAL_LIGHT : PHYSICAL;
        }
        return isLight ? SPECIAL_LIGHT : SPECIAL;
    }

    // Draws the boss's shield. secondsUntilChange is how soon it changes colour, -1 if it isn't about to
    static void drawShield(GuardPen pen, Vec3 pos, double floor, double radius, double facingX, double facingZ, boolean physical,
            double closed, double damage, double secondsUntilChange, double sinceChange, double time) {
        boolean showsOtherColour = secondsUntilChange >= 0
                && getLoopProgress(secondsUntilChange, secondsUntilChange < 0.5 ? 0.2 : 0.3, 0) > 0.5;
        int mainColour = getGemColour(physical != showsOtherColour, false);
        int lightColour = getGemColour(physical != showsOtherColour, true);
        double footRadius = Math.sqrt(Math.max(0.2, radius * radius - Math.pow(floor + 0.05 - pos.y, 2))) + 0.15;
        if (closed > 0.5) {
            pen.startFrom(new Vec3(pos.x, floor, pos.z)).onFloor(0).drawRing(0, footRadius, mainColour, 0.2);
            pen.onFloor(1).drawRing(footRadius - 0.2, footRadius, lightColour, 1);
        }

        pen.startFrom(pos);
        for (int i = 0; i < FACETS.length; i++) {
            double[] middle = FACETS[i][4];
            if (pos.y + middle[1] * radius < floor - 0.2) continue;
            double delay;
            if (closed >= 1) {
                delay = 0;
            } else {
                delay = Math.acos(Math.clamp((middle[0] * facingX + middle[2] * facingZ) * 0.86 - middle[1] * 0.5, -1,
                    1)) / Math.PI;
            }
            double shown = popIn((closed * 1.35 - delay) / 0.35);
            double shade = hash(i, 41);
            double crackLevel = damage * 1.25 - hash(i, 42);
            if (shown <= 0 || crackLevel > 0.85) continue;
            boolean isGleaming = sinceChange < 0.25
                    || Math.abs(getLoopProgress(time, 2.6, 0) * 3.2 - 1.6 - (middle[1] + 0.4 * middle[0])) < 0.12;
            int crackStage = 0;
            if (crackLevel > 0.5) crackStage = 2;
            else if (crackLevel > 0) crackStage = 1;
            int rgb = mainColour;
            if (isGleaming || shade > 0.9) rgb = lightColour;
            else if (shade < 0.3) rgb = mixRgb(0, mainColour, 0.75);
            double facetAlpha = isGleaming ? 1 : 0.75;
            pen.up(0).drawFacet(FACETS[i], middle, shown * 0.98, radius, crackStage, rgb, facetAlpha);
        }
    }

    static void drawStormGem(GuardPen pen, Vec3 pos, double progress, double time) {
        double launch = clamp01((progress - 0.72) / 0.28);
        double height = 4.4 + 9 * launch * launch;
        double size = 0.5 + 2 * clamp01(progress / 0.55);
        if (launch >= 1) return;
        pen.startFrom(pos).up(height).drawSprite("moves_ground", "gem.pink", size, 1);
        for (int i = 0; i < 26; i++) {
            double pullProgress = getLoopProgress(time * 1.6, 1, hash(i, 611));
            double distance = (launch > 0 ? 0.3 : 3 * (1 - pullProgress)) + 0.4 * size;
            double lift;
            if (launch > 0) lift = -3.5 * pullProgress;
            else lift = 1.6 * (hash(i, 612) - 0.5) * (1 - pullProgress);
            int rgb = i % 2 == 0 ? 0xFFB8E0 : 0xFF5AB4;
            pen.around(i * GOLDEN_ANGLE, distance, height + lift).drawDot(2 + i % 3, rgb, 1);
        }
    }

    static void drawGemLanding(GuardPen pen, Vec3 pos, int rgb, double age) {
        if (age < 0 || age > 0.6) return;
        double progress = age / 0.6;
        pen.startFrom(pos).onFloor(0).drawRing(Math.max(0, 1.6 * smooth(progress) - 0.2), 1.6 * smooth(progress) + 0.05, rgb,
                toQuarters(1 - progress));
        for (int i = 0; i < 8; i++) {
            pen.around(TAU * i / 8, 0.5 + progress, 0.2 + 0.2 * progress)
                    .drawSprite("moves_shared2", "dust", 0.8, 0, (int) (progress * 6), 1);
        }
        pen.up(1.6).drawGlow("star", 2.4 * Math.sin(Math.PI * clamp01(age / 0.35)), WHITE, 1);
    }

    static void drawShatter(GuardPen pen, Vec3 pos, double floor, double radius, boolean physical, boolean isBroken, double age) {
        double opacity = toQuarters(1 - age / (isBroken ? 1.1 : 0.7));
        double toss = 0;
        int gravity = 3;
        if (isBroken) {
            toss = 2 * age;
            gravity = 7;
        }

        double fallOffset = toss - gravity * age * age;
        if (opacity <= 0) return;
        pen.startFrom(pos);
        for (int i = 0; i < FACETS.length; i++) {
            double[] middle = FACETS[i][3];
            double facetY = pos.y + middle[1] * radius;
            double distance = (isBroken ? 3 + 5 * hash(i, 51) : 0.4) * age;
            if (facetY >= floor - 0.2 && facetY + fallOffset >= floor) {
                pen.at(middle[0] * distance, fallOffset, middle[2] * distance)
                        .drawFacet(FACETS[i], middle, opacity, radius, isBroken ? 2 : 0, getGemColour(physical, hash(i, 52) > 0.6), 1);
            }
        }
        if (isBroken) pen.up(0).drawGlow("burst", 7, getGemColour(physical, true), 1 - clamp01(age / 0.25));
    }

    static void drawGlint(GuardPen pen, Vec3 pos, int type, double progress) {
        pen.startFrom(pos).drawGlow("star", 0.8 + 1.8 * progress, WHITE, 1);
        drawBall(pen, 0.2 + 0.35 * progress, type);
    }

    private static void drawBall(GuardPen pen, double radius, int type) {
        pen.drawDisc(radius * 1.3, TEXEL, HandFx.getMainColour(type), 0.35, true);
        pen.drawDisc(radius, TEXEL, HandFx.getMainColour(type), 1, false);
        pen.drawDisc(radius * 0.62, TEXEL, HandFx.getLightColour(type), 1, false);
    }

    static void drawReturnedShot(GuardPen pen, Vec3 pos, Vec3 velocity, double radius, int type, double time) {
        double speed = Math.max(1e-6, velocity.length());
        pen.startFrom(pos);
        for (int i = 6; i > 0; i--) {
            double trailTime = -i * 0.32 / speed;
            pen.at(velocity.x * trailTime, velocity.y * trailTime, velocity.z * trailTime)
                    .drawDisc(radius * (1 - i * 0.12), TEXEL, i % 2 == 0 ? HandFx.getMainColour(type) : HandFx.getLightColour(type),
                    0.5 - 0.0625 * i, true);
        }
        drawBall(pen.up(0), radius, type);
        for (int i = 0; i < 6; i++) pen.aroundFacingCamera(time * 9 + i * Math.PI / 3, radius * 1.35).drawDot(3, WHITE, 1);
    }

    static void drawWave(GuardPen pen, Vec3 pos, Vec3 direction, double distance, double secondsLeft, int type, double time) {
        int mainColour = HandFx.getMainColour(type);
        int segments = 24;
        double halfAngle = Math.toRadians(ProtectAct.WAVE_HALF_ANGLE);
        double startAngle = Math.atan2(direction.z, direction.x) - halfAngle;
        double opacity = toQuarters(clamp01(secondsLeft / 0.2));
        pen.startFrom(pos);
        for (int i = 0; i < segments; i++) {
            double segmentStart = startAngle + 2 * halfAngle * i / segments;
            double segmentEnd = startAngle + 2 * halfAngle * (i + 1) / segments;
            double backRadius = distance - 0.45;
            double height = ProtectAct.WAVE_HEIGHT * (0.75 + 0.25 * hash(i, (long) (time * 12)))
                    * Math.min(1, 1.3 - Math.abs(i + 0.5 - segments / 2.0) / (segments / 2.0));
            height = Math.round(height / TEXEL) * TEXEL;
            pen.drawArc(segmentStart, segmentEnd, distance, 0, height, mainColour, 0.75 * opacity);
            pen.drawArc(segmentStart, segmentEnd, distance, height - 0.1875, 0.1875, HandFx.getLightColour(type), opacity);
            pen.drawArc(segmentStart, segmentEnd, backRadius, 0, height * 0.5, mainColour, 0.5 * opacity);
            if (i % 3 == 0) {
                pen.around((segmentStart + segmentEnd) / 2, backRadius, 0.2)
                        .drawSprite("moves_shared2", "dust", 0.7, 0, (int) (getLoopProgress(time, 0.4, hash(i, 3)) * 6), 0.75 * opacity);
            }
        }
    }

    static void drawQuakeWarning(GuardPen pen, Vec3 pos, Vec3 direction, double radius, double progress, double time) {
        int edgeColour = AMBER;
        if (getLoopProgress(time, progress > 0.75 ? 0.2 : 0.5, 0) < 0.5) edgeColour = WHITE;
        pen.startFrom(pos).onFloor(0).drawArea(0, radius, direction.x, direction.z, 0, 1e9, EARTH,
                0.35 * toQuarters(clamp01(progress * 12)));
        pen.onFloor(1).drawArea(0, radius, direction.x, direction.z, radius * (1 - progress), 1e9, AMBER, 0.3);
        for (int i = 0; i < 6; i++) {
            double lineDistance = radius * (1 - getLoopProgress(time, 2.4, i / 6.0));
            pen.onFloor(2).drawArea(0, radius, direction.x, direction.z, Math.max(0, lineDistance - 0.6), lineDistance, AMBER, 0.35);
        }

        pen.onFloor(3).drawArea(0, radius, direction.x, direction.z, 0, 0.375, edgeColour, 1);
        pen.drawArea(radius - 0.375, radius, direction.x, direction.z, 0, 1e9, edgeColour, 1);
        for (int i = 0; i < 40; i++) {
            double[] spot = getQuakeSpot(i, radius, direction);
            double crackProgress = clamp01(progress * 1.3 - 0.5 * hash(i, 21));
            double hop = getLoopProgress(time, 0.45, hash(i, 23));
            if (i < 22 && crackProgress > 0) drawCrack(pen, i, spot, 4, (int) Math.min(3, crackProgress * 4), 1);
            if (progress > 0.15) {
                pen.at(spot[0] + hash(i, 24), 0.12 + (0.2 + 0.9 * progress) * 4 * hop * (1 - hop), spot[1] + hash(i, 25))
                        .drawSprite("moves_shared2", "rock.bit", 0.35, i, i, 1);
            }
        }
    }

    private static void drawCrack(GuardPen pen, int i, double[] spot, double layer, int frame, double a) {
        pen.onFloor(layer + i / 6.0).moveBy(spot[0], spot[1])
                .drawFlat("moves_ground", "cracks.fissure", 3.4 + 2 * hash(i, 22), i, frame, a);
    }

    private static double[] getQuakeSpot(int i, double radius, Vec3 direction) {
        double distance = radius * 0.95 * Math.sqrt(hash(i, 31));
        double angle = Math.PI * (hash(i, 32) - 0.5) * 0.96;
        double forwards = Math.cos(angle) * distance;
        double sideways = Math.sin(angle) * distance;
        return new double[]{direction.x * forwards - direction.z * sideways, direction.z * forwards + direction.x * sideways};
    }

    static void drawQuake(GuardPen pen, Vec3 pos, Vec3 direction, double radius, double age) {
        if (age > 0.9) return;

        double opacity = toQuarters(1 - clamp01((age - 0.45) / 0.45));
        double waveDistance = radius * smooth(age / 0.3);
        pen.startFrom(pos).onFloor(0).drawArea(0, radius, direction.x, direction.z, 0, 1e9, AMBER, (age < 0.12 ? 0.75 : 0.35) * opacity);
        pen.onFloor(1).drawArea(0, radius, direction.x, direction.z, Math.max(0, waveDistance - 1.2), waveDistance, AMBER_LIGHT, opacity);
        for (int i = 0; i < 16; i++) {
            double[] spot = getQuakeSpot(i + 200, radius, direction);
            double height = 1 + 0.7 * hash(i, 37);
            double raised = Math.min(1, clamp01((age - 0.12 * hash(i, 38)) / 0.1) * 1.1) * (1 - clamp01((age - 0.55) / 0.35));
            if (raised > 0) {
                drawRock(pen, "moves_shared2", spot[0], -height * (1.1 - raised), spot[1], 0.5 + 0.35 * hash(i, 36), height,
                        TAU * hash(i, 39), 0.25 * (hash(i, 40) - 0.5), 300 + i);
            }
        }

        for (int i = 0; i < 150; i++) {
            double[] spot = getQuakeSpot(i, radius, direction);
            double since = age - 0.15 * hash(i, 33);
            double height = (4 + 5 * hash(i, 34)) * since - 11 * since * since;
            double size = 0.4 + 0.7 * hash(i, 35);
            if (i < 22) drawCrack(pen, i, spot, 2, 3, opacity);
            if (since < 0) continue;
            if (height > -0.2) {
                pen.at(spot[0], height + size / 2, spot[1]).drawSprite("moves_ground", "stone.tomb", size,
                        (int) (since * 20) * (i % 2 == 0 ? 1 : -1), i, 1);
            }
            if (i < 70 && since < 0.75) {
                pen.at(spot[0] + 0.4, 0.5 + since, spot[1]).drawSprite("moves_shared2", "dust", 1.5, i % 4 * 4,
                        (int) (since / 0.75 * 6), 1);
            }
            if (i < 36 && since < 0.35) {
                pen.at(spot[0], 0, spot[1]).drawUpright("moves", "crown", 2.4 * Math.sin(Math.PI * since / 0.35), 0,
                        i % 2 == 0 ? AMBER : AMBER_LIGHT, 0.75);
            }
        }
    }

    static void drawTombWarning(GuardPen pen, Vec3 pos, double progress, double time) {
        double innerRadius = RockTombAct.RING_RADIUS - RockTombAct.ROCK_HALF_WIDTH;
        double outerRadius = RockTombAct.RING_RADIUS + RockTombAct.ROCK_HALF_WIDTH;
        double openRadius = outerRadius * clamp01(progress * 8);
        int edgeColour = CLAY_LIGHT;
        if (getLoopProgress(time, progress > 0.6 ? 0.2 : 0.4, 0) < 0.5) edgeColour = WHITE;
        pen.startFrom(pos).onFloor(0).drawRing(innerRadius, openRadius, CLAY, 0.4);
        pen.onFloor(1).drawRing(innerRadius, innerRadius + (outerRadius - innerRadius) * progress, CLAY_DARK, 0.6);
        pen.onFloor(2).drawRing(openRadius - 0.19, openRadius, edgeColour, 1);
        pen.drawRing(innerRadius, innerRadius + 0.19, edgeColour, 1);
        for (int i = 0; i < 26; i++) {
            double period = 0.5 + 0.3 * hash(i, 61);
            double fallProgress = getLoopProgress(time, period, hash(i, 62));
            pen.around(TAU * hash(getLoopCount(time, period, hash(i, 62)) * 31 + i, 63), (innerRadius + outerRadius) / 2,
                    5 * (1 - fallProgress * fallProgress)).drawSprite("moves_shared2", "rock.bit", 0.25 + 0.2 * hash(i, 64), i, i, 1);
        }
    }

    static void drawTombRocks(GuardPen pen, Vec3 pos, double dropProgress) {
        pen.startFrom(pos);
        for (int i = 0; i < RockTombAct.ROCK_COUNT; i++) {
            double rockDrop = clamp01(dropProgress * 1.25 - 0.25 * hash(i, 66));
            double angle = GuardShape.getRockAngle(i);
            if (rockDrop > 0) {
                drawRock(pen, "moves_shared2", Math.cos(angle) * RockTombAct.RING_RADIUS, 9 * (1 - rockDrop * rockDrop),
                        Math.sin(angle) * RockTombAct.RING_RADIUS, RockTombAct.ROCK_HALF_WIDTH, GuardShape.getRockHeight(i), angle,
                        2.5 * (1 - rockDrop), i);
            }
        }
    }

    static void drawTombCrumbling(GuardPen pen, Vec3 pos, double age) {
        pen.startFrom(pos);
        for (int i = 0; i < RockTombAct.ROCK_COUNT; i++) {
            double angle = GuardShape.getRockAngle(i);
            drawRockCrumbling(pen, Math.cos(angle) * RockTombAct.RING_RADIUS, Math.sin(angle) * RockTombAct.RING_RADIUS,
                    RockTombAct.ROCK_HALF_WIDTH, GuardShape.getRockHeight(i), age, i);
        }
    }

    static void drawRock(GuardPen pen, String sheet, double x, double y, double z, double halfWidth, double height, double yaw, double turn,
            long seed) {
        double lowerHeight = height * 0.56;
        double topShare = halfWidth > 1 ? 0.74 : 0.88;
        double angle = TAU * hash(seed, 5);
        double secondAngle = angle + 2.4;
        pen.at(x, y + lowerHeight / 2, z).drawBox(sheet, "rock", halfWidth, lowerHeight / 2 + 0.06, halfWidth,
                yaw + 0.3 * (hash(seed, 1) - 0.5) + turn, 0.12 * (hash(seed, 3) - 0.5) + turn, seed * 4, WHITE);
        pen.at(x, y + (lowerHeight + height) / 2, z).drawBox(sheet, "rock", halfWidth * topShare, (height - lowerHeight) / 2 + 0.03,
                halfWidth * (topShare + 0.04), yaw + 0.7 * (hash(seed, 2) - 0.5) - turn, 0.16 * (hash(seed, 4) - 0.5) - turn,
                seed * 4 + 1, 0xF0E4D8);
        if (halfWidth > 1) {
            pen.at(x + Math.cos(secondAngle) * halfWidth * 0.6, y + height * 0.34, z + Math.sin(secondAngle) * halfWidth * 0.6)
                    .drawBox(sheet, "rock", halfWidth * 0.48, height * 0.36, halfWidth * 0.44, secondAngle, -0.15, seed * 4 + 3, 0xE8DACA);
            pen.at(x + Math.cos(angle + 1) * halfWidth * 0.2, y + height + 0.1, z + Math.sin(angle + 1) * halfWidth * 0.2)
                    .drawBox(sheet, "rock", halfWidth * 0.45, 0.35, halfWidth * 0.5, angle + 0.4, 0.2, seed * 4 + 5, WHITE);
        }
        pen.at(x + Math.cos(angle) * halfWidth * 0.62, y + height * 0.2, z + Math.sin(angle) * halfWidth * 0.62)
                .drawBox(sheet, "rock", halfWidth * 0.5, height * 0.22, halfWidth * 0.5, angle + 0.6, 0.2, seed * 4 + 2, 0xDCCBB8);
    }

    static void drawRockCrumbling(GuardPen pen, double x, double z, double halfWidth, double height, double age, long seed) {
        if (age > 0.9) return;

        for (int piece = 0; piece < 7; piece++) {
            double angle = TAU * hash(seed, 11 + piece);
            double pieceHeight = height * hash(seed, 41 + piece) + 1.5 * age - 11 * age * age;
            double distance = halfWidth * (0.4 + 0.6 * hash(seed, 21 + piece)) + age * (0.6 + hash(seed, 31 + piece));
            if (pieceHeight > -0.3) {
                pen.at(x + Math.cos(angle) * distance, Math.max(0.2, pieceHeight), z + Math.sin(angle) * distance)
                        .drawSprite("moves_ground", "stone.tomb", halfWidth * (0.9 + 0.6 * hash(seed, 51 + piece)),
                        (int) (age * 14) + piece, piece, 1);
            }
        }

        for (int piece = 0; piece < 3; piece++) {
            double life = 0.5 + 0.3 * hash(seed, 61 + piece);
            if (age < life) {
                pen.at(x + 2 * halfWidth * (hash(seed, 71 + piece) - 0.5), height * (piece + 0.5) / 3,
                        z + 2 * halfWidth * (hash(seed, 81 + piece) - 0.5)).drawSprite("moves_shared2", "dust", 2 * halfWidth * (0.8 + age),
                        piece * 4, (int) (age / life * 6), 1);
            }
        }
    }

    static void drawTombLanding(GuardPen pen, Vec3 pos, double age) {
        if (age > 0.8) return;
        pen.startFrom(pos);
        for (int i = 0; i < 28; i++) {
            double progress = age / (0.55 + 0.25 * hash(i, 65));
            if (progress < 1) {
                pen.around(TAU * i / 28, RockTombAct.RING_RADIUS + 0.7 + 1.2 * smooth(progress), 0.4 + 0.4 * progress)
                        .drawSprite("moves_shared2", "dust", 1.2, i % 4 * 4, (int) (progress * 6), 1);
            }
        }
    }

    static void drawSeed(GuardPen pen, Vec3 from, Vec3 to, double radius, double progress) {
        double arcHeight = 5;
        Vec3 direction = to.subtract(from);
        pen.startFrom(to).onFloor(0).drawRing(radius - 0.19, radius, SPROUT, 0.75);
        pen.drawRing(0, radius * progress, MOSS, 0.3);
        pen.startFrom(from);
        for (int i = 1; i < 5; i++) {
            double trailProgress = Math.max(0, progress - i * 0.035);
            pen.at(direction.x * trailProgress, direction.y * trailProgress + 4 * arcHeight * trailProgress * (1 - trailProgress),
                    direction.z * trailProgress).drawSpark(5 - i, i % 2 == 0 ? SPROUT : SAP, 1);
        }
        pen.at(direction.x * progress, direction.y * progress + 4 * arcHeight * progress * (1 - progress), direction.z * progress)
                .drawSprite("moves_shots", "seed.leech", 0.95,
                pen.getTurnStep(direction.x, direction.y + 4 * arcHeight * (1 - 2 * progress), direction.z), 0, 1);
    }

    static void drawVines(GuardPen pen, Vec3 pos, double radius, double grown, double withered, boolean isFeeding, long seed, double time) {
        double vineRadius = radius * Math.min(1, popIn(grown)) * (1 - 0.35 * withered);
        double edgeRadius = radius;
        int tint = WHITE;
        if (withered > 0) {
            edgeRadius = vineRadius;
            tint = 0xC8A060;
        }

        int vineCount = (int) Math.round(radius * radius * 2.2);
        pen.startFrom(pos).onFloor(0).drawRing(0, vineRadius, withered > 0.3 ? 0x5A4420 : MOSS_DARK, 0.5);
        int rgb = SPROUT;
        if (withered > 0.3) rgb = 0x8A7038;
        else if (isFeeding) rgb = SAP;
        pen.onFloor(1).drawRing(edgeRadius - 0.25, edgeRadius, rgb, 1);
        if (withered <= 0) {
            for (int i = 0; i < 3; i++) {
                double ringRadius = vineRadius * getLoopProgress(time, 3, i / 3.0);
                if (ringRadius > 0.3) pen.onFloor(0.5).drawRing(ringRadius - 0.19, ringRadius, MOSS, 0.75);
            }
        }

        for (int i = 0; i < vineCount; i++) {
            double vineGrowth = clamp01(grown * 1.8 - 0.8 * i / vineCount);
            if (vineGrowth > 0) {
                pen.around(i * GOLDEN_ANGLE + seed, vineRadius * 0.92 * Math.sqrt((i + 0.5) / vineCount), 0)
                        .drawUpright("moves_acts", "vine.leech", (0.8 + 0.6 * hash(i + seed * 31, 71)) * (1 - 0.6 * withered),
                        (int) Math.min(vineGrowth * 4, getLoopProgress(time, 1.6, hash(i, 72)) < 0.15 ? 2 : 3), tint, 1 - 0.5 * withered);
            }
        }
        pen.up(-0.1).drawUpright("moves_shots", "seed.leech", 0.9, 0, tint, 1);
    }

    static void drawSapDrain(GuardPen pen, Vec3 from, Vec3 to, double opacity, double time) {
        Vec3 direction = to.subtract(from);
        pen.startFrom(from);
        for (int i = 0; i < 15; i++) {
            double progress = getLoopProgress(time, 1.1, i / 15.0);
            double sideways = 0.25 * Math.sin(progress * 14 + i);
            pen.at(direction.x * progress + sideways * pen.right[0], direction.y * progress + 4 * 1.7 * progress * (1 - progress),
                    direction.z * progress + sideways * pen.right[2]);
            if (i % 3 == 0) {
                pen.drawSprite("moves_shots", "leaf.leech", 0.6, (int) (time * 12) + i, 0, opacity);
            } else {
                pen.drawDisc(0.17, TEXEL, SPROUT, 0.5 * opacity, true);
                pen.drawDot(3, i % 2 == 0 ? SAP : SPROUT, opacity);
            }
        }
        pen.startFrom(to).drawSprite("moves_shots", "ring.leech", 2.4 * (1 - getLoopProgress(time, 0.55, 0)) + 0.6, 0, (int) (time * 10),
                0.75 * opacity);
    }

    static void drawFire(GuardPen pen, Vec3 pos, double radius, double warning, double time) {
        boolean isFlashing = warning >= 0 && getLoopProgress(time, warning > 0.6 ? 0.16 : 0.32, 0) < 0.5;
        pen.startFrom(pos).onFloor(0).drawRing(0, radius, FIRE_DARK, 0.5);
        for (int i = 0; i < 4; i++) {
            double ringRadius = radius * getLoopProgress(time, 3.2, i / 4.0);
            if (ringRadius > 0.8) pen.onFloor(1).drawRing(ringRadius - 0.6, ringRadius, FIRE, 0.35);
        }

        pen.onFloor(1.5).drawRing(0, radius * warning, FIRE_LIGHT, 0.4);
        pen.onFloor(2).drawRing(radius - 0.25, radius, isFlashing ? WHITE : FIRE_LIGHT, 1);
        drawFlames(pen, pos, radius, 1 + Math.max(0, warning) * 0.6, time);
        for (int i = 0; i < (int) Math.ceil(TAU * radius / 0.65); i++) {
            pen.around(Math.PI * (3 - Math.sqrt(5)) * i, radius - 0.2, 0)
                    .drawUpright("moves", "fire7.heat", 0.8 + 0.4 * hash(i, 81), (int) (time * 12) + i * 5);
        }

        for (int i = 0; i < 10 + radius * 3; i++) {
            double period = 1.2 + hash(i, 82);
            double progress = getLoopProgress(time, period, hash(i, 83));
            long pieceSeed = getLoopCount(time, period, hash(i, 83)) * 31 + i;
            double angle = TAU * hash(pieceSeed, 84);
            double distance = radius * Math.sqrt(hash(pieceSeed, 85));
            double pixels = progress > 0.7 ? 1.5 : 2.5;
            int rgb = i % 2 == 0 ? FIRE_LIGHT : FIRE;
            pen.at(Math.cos(angle) * distance + 0.3 * Math.sin(time * 3 + i), 0.3 + 2.6 * progress, Math.sin(angle) * distance)
                    .drawSpark(pixels, rgb, 1);
        }
    }

    private static void drawFlames(GuardPen pen, Vec3 pos, double radius, double heightScale, double time) {
        double spacing = 1.35;
        int cells = (int) Math.ceil(radius / spacing);
        long gridX = Math.round(pos.x / spacing), gridZ = Math.round(pos.z / spacing);
        for (long i = gridX - cells; i <= gridX + cells; i++) {
            for (long j = gridZ - cells; j <= gridZ + cells; j++) {
                long pieceSeed = i * 7919 + j * 104729;
                double dx = (i + 0.7 * (hash(pieceSeed, 91) - 0.5)) * spacing - pos.x;
                double dz = (j + 0.7 * (hash(pieceSeed, 92) - 0.5)) * spacing - pos.z;
                double fromEdge = radius - Math.hypot(dx, dz);
                if (fromEdge < 0.3) continue;
                boolean usesOverlay = hash(pieceSeed, 94) < 0.3;
                String sheet = "moves";
                String name = "fire7.heat";
                if (usesOverlay) {
                    sheet = "moves_beams";
                    name = "fire.over";
                }
                double flameSize = fromEdge < 1.8 ? 1.15 : 0.7 + 0.4 * hash(pieceSeed, 93);
                pen.at(dx, 0, dz).drawUpright(sheet, name, flameSize * Math.min(1, fromEdge / 0.8) * heightScale,
                        (int) (time * 11) + (int) (hash(pieceSeed, 95) * 8));
            }
        }
    }

    static void drawFlare(GuardPen pen, Vec3 pos, double radius, double age, double time) {
        pen.startFrom(pos).onFloor(0).drawRing(0, radius, age < 0.25 ? FIRE_LIGHT : FIRE_DARK, 0.6 * toQuarters(1 - clamp01(age / 1.2)));
        if (age < 0.3) pen.onFloor(1).drawRing(radius - 0.6, radius, WHITE, 1);
        if (age < 0.55) drawFlames(pen, pos, radius, 1 + 2.4 * Math.sin(Math.PI * clamp01(age / 0.55)), time * 1.4);
        for (int i = 0; i < 60; i++) {
            double since = age - 0.35 - 0.2 * hash(i, 86);
            if (since > 0 && since < 0.6) {
                pen.around(i * GOLDEN_ANGLE, radius * Math.sqrt((i + 0.5) / 60), 0.6 + since * 1.5)
                        .drawSprite("moves_beams", "smoke.burn", 1.5, i % 4 * 4, (int) (since / 0.6 * 6), 1);
            }
        }
    }

    static void drawIceBreath(GuardPen pen, Vec3 pos, double progress, double time) {
        drawIceBreath(pen, pos, 26, 0.5, 3.2, 101, 2, ICE, 0.6 + 1.2 * progress, time);
    }

    static void drawIceBreath(GuardPen pen, Vec3 pos, int count, double period, double distance, int seed, int pixels, int iceColour,
            double size, double time) {
        pen.startFrom(pos);
        for (int i = 0; i < count; i++) {
            double currentDistance = distance * (1 - getLoopProgress(time, period + 0.2 * hash(i, seed), hash(i, seed + 1)));
            double tilt = Math.PI * (hash(i, seed + 3) - 0.5);
            int dotPixels = i % 3 == 0 ? pixels + 1 : pixels;
            int rgb = i % 2 == 0 ? iceColour : WHITE;
            pen.around(TAU * hash(i, seed + 2), Math.cos(tilt) * currentDistance, Math.sin(tilt) * currentDistance)
                    .drawDot(dotPixels, rgb, 1);
        }
        pen.up(0).drawSprite("moves_ice", "mist.ice", size, (int) (time * 6) * 4, 1, 0.75);
    }

    static void drawBlizzardWind(GuardPen pen, Vec3 middle, double radius, Vec3 from, double reach, Vec3 direction, double strength,
            double time) {
        double fromX = from.x - middle.x, fromZ = from.z - middle.z;
        pen.startFrom(middle);
        for (int i = 0; i < (int) (520 * strength); i++) {
            boolean isStreak = i % 5 < 2;
            double period = 2 * radius / (isStreak ? 15 + 6 * hash(i, 111) : 9 + 5 * hash(i, 111));
            double progress = getLoopProgress(time, period, hash(i, 112));
            long pieceSeed = getLoopCount(time, period, hash(i, 112)) * 31 + i;
            double sideways = (2 * hash(pieceSeed, 113) - 1) * radius * 0.98;
            double forwards = -radius + 2 * radius * progress;
            double dx = direction.x * forwards - direction.z * sideways;
            double dz = direction.z * forwards + direction.x * sideways;
            if (Math.abs(forwards) > Math.sqrt(radius * radius - sideways * sideways) || Math.hypot(dx - fromX, dz - fromZ) > reach) {
                continue;
            }
            double heightShare = hash(pieceSeed, 114);
            double rise;
            if (!isStreak) rise = 0.15 + 4.5 * heightShare;
            else if (i % 5 == 0) rise = 0.12 + 0.3 * heightShare;
            else rise = 0.6 + 4.2 * heightShare * hash(pieceSeed, 115);
            double sway = 0.35 * Math.sin(time * 2.2 + pieceSeed);
            if (isStreak) {
                if (!pen.at(dx, rise, dz).isCameraWithin(5)) {
                    pen.at(dx, rise + sway * 0.4, dz).drawStreak(direction.x, 0, direction.z, 1 + hash(pieceSeed, 116), TEXEL * (2 + i % 2),
                            i % 3 == 0 ? WHITE : ICE, 1);
                }
                continue;
            }
            pen.at(dx - direction.z * sway, rise, dz + direction.x * sway);
            if (i % 7 == 0) pen.drawSprite("moves_ice", "chip.ice", 0.4, (int) (time * 8 + i) * 4, i, 1);
            else pen.drawSprite("moves", "grain", TEXEL * (3 + i % 3), i % 4 * 4, i, i % 3 == 0 ? ICE : WHITE, 1, false);
        }

        for (int i = 0; i < 46 * strength; i++) {
            double period = 2.4 + hash(i, 121);
            double progress = getLoopProgress(time, period, hash(i, 122));
            long pieceSeed = getLoopCount(time, period, hash(i, 122)) * 31 + i;
            double angle = TAU * hash(pieceSeed, 123);
            double distance = radius * 0.92 * Math.sqrt(hash(pieceSeed, 124));
            double dx = Math.cos(angle) * distance + direction.x * 4 * (progress - 0.5);
            double dz = Math.sin(angle) * distance + direction.z * 4 * (progress - 0.5);
            if (Math.hypot(dx - fromX, dz - fromZ) <= reach && Math.hypot(dx, dz) <= radius) {
                drawMist(pen.at(dx, 0.35, dz), 1.5, i, progress);
            }
        }

        if (reach >= 2 * radius) return;
        for (int i = 0; i < 48; i++) {
            double dx = fromX + Math.cos(TAU * i / 48) * reach, dz = fromZ + Math.sin(TAU * i / 48) * reach;
            if (Math.hypot(dx, dz) < radius) {
                pen.at(dx, 0.5 + 0.3 * hash(i, 125), dz).drawSprite("moves_ice", "mist.ice", 1.7, i % 4 * 4, (int) (time * 8 + i) % 3, 1);
            }
        }
    }

    static void drawMist(GuardPen pen, double size, int i, double progress) {
        int frame;
        if (progress < 0.2) frame = 3;
        else if (progress < 0.75) frame = 1;
        else frame = 3 + (int) ((progress - 0.75) * 12);
        pen.drawSprite("moves_ice", "mist.ice", size, i % 4 * 4, frame, 0.5);
    }

    static void drawFrost(GuardPen pen, Vec3 pos, double grown, double opacity, long seed, double time) {
        double radius = 0.95 * popIn(grown) * (0.4 + 0.6 * opacity);
        pen.startFrom(pos).onFloor(4).drawQuarters("moves_ice", "frost", 1.25 * radius, 0, WHITE, 1);
        for (int i = 0; i < 7; i++) {
            pen.around(TAU * (i + 0.5 * hash(i, 131)) / 7, 0.42 + 0.16 * hash(i, 132), 0)
                    .drawUpright("moves_ice", "spire.ice", (0.3 + 0.28 * hash(i, 133)) * radius, i);
        }
        for (int i = 0; i < 6; i++) {
            double progress = getLoopProgress(time, 1.3, i / 6.0);
            double pixels = progress > 0.6 ? 1 : 2;
            int rgb = i % 2 == 0 ? COLD : WHITE;
            pen.around(TAU * hash(getLoopCount(time, 1.3, i / 6.0) * 31 + i + seed, 134), 0.6, 0.1 + 0.9 * progress)
                    .drawDot(pixels, rgb, opacity);
        }
    }
}
