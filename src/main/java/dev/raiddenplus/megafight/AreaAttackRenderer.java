package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.megafight.GuardPen.*;

final class AreaAttackRenderer {
    private static final int CLAY = 0xB2843E;
    private static final int CLAY_DARK = 0x5A3C1C;
    private static final int MUD = 0x6A4320;
    private static final int MUD_DARK = 0x3C2410;
    private static final int FOAM = 0xC79A62;
    private static final int SAND = 0xFFE9B8;

    private static final double WAVE_WIDTH = 81 * TEXEL;
    private static final double WAVE_HEIGHT = 38 * TEXEL;
    private static final double WAVE_SPACING = 7.5;
    private static final double FOLLOWING_WAVE_HEIGHT = 0.36;
    private static final double MIN_WAVE_GAP = 0.92;
    private static final int STRIPS_PER_WAVE = 4;
    private static final int FIRST_WAVE_COUNT = 3;

    private static final int ICE = 0xB4F2FF;
    private static final int COLD = 0x63D0FF;
    private static final int SAFE = 0x7CF0A4;
    private static final int SAFE_LIGHT = 0xD2FFDC;

    private static final double ICICLE_SIZE = 5;
    private static final double ICICLE_DEPTH = 0.9;

    private static final int POISON = 0xB04AE0;
    private static final int POISON_DARK = 0x4A1664;
    private static final int POISON_LIGHT = 0xF0A8FF;

    private static final int STEEL = 0xD8DCEC;
    private static final int STEEL_DARK = 0x3A3848;

    private static final int VOLT = 0xFFD42A;
    private static final int VOLT_LIGHT = 0xFFF7B8;
    private static final int VOLT_DARK = 0x8A5A00;

    private static final int DOME_TILES_AROUND = 112;
    private static final int DOME_TILES_UP = 28;
    private static final int ARC_COUNT = 34;
    private static final double ARC_SEGMENT_LENGTH = 1.3;

    private static final int LEAF = 0x68D838;
    private static final int LEAF_LIGHT = 0xD8FF9A;
    private static final int LEAF_DARK = 0x1E5C16;

    private static final int SMOKE = 0x4E4E56;
    private static final int[] SMOKE_GREYS = {0x6C6C76, 0x7C7C86, 0x8E8E98, 0x62626C};
    private static final double PUFF_SPACING = 1.2;

    private static final int FIRE = 0xFF4A14;
    private static final int FIRE_LIGHT = 0xFFC04A;
    private static final int FIRE_DARK = 0x7A1606;
    private AreaAttackRenderer() {}

    private static boolean isFlashing(double progress, double time) {
        return getLoopProgress(time, progress > 0.65 ? 0.2 : 0.4, 0) < 0.5;
    }

    private static void drawWarning(GuardPen pen, double dx, double dz, double radius, double progress, double time, int darkColour,
            int mainColour) {
        pen.onFloor(0).moveBy(dx, dz).drawRing(0, radius, darkColour, 0.3);
        pen.onFloor(1).moveBy(dx, dz).drawRing(0, radius * progress, mainColour, 0.45);
        pen.onFloor(2).moveBy(dx, dz).drawRing(radius - 0.2, radius, isFlashing(progress, time) ? WHITE : mainColour, 1);
    }

    static void drawRocks(GuardPen pen, Vec3 pos, double arenaRadius, double rockAngle, double progress, double dropProgress, double time) {
        pen.startFrom(pos);
        for (int i = 0; i < FieldShape.ROCK_COUNT; i++) {
            double angle = FieldShape.rockAngle(i, rockAngle);
            double distance = FieldShape.rockDistance(i, arenaRadius);
            double dx = Math.cos(angle) * distance, dz = Math.sin(angle) * distance;
            double rockDrop = clamp01(dropProgress * 1.2 - 0.2 * hash(i, 201));
            if (progress < 1) drawWarning(pen, dx, dz, FieldShape.ROCK_RADIUS + 0.4, progress, time, CLAY_DARK, CLAY);
            if (rockDrop > 0) {
                GuardFx.drawRock(pen, "moves_shared2", dx, 12 * (1 - rockDrop * rockDrop), dz, FieldShape.ROCK_RADIUS,
                        FieldShape.ROCK_HEIGHT, 0, 2 * (1 - rockDrop), 40 + i);
            }
            if (progress < 1 && progress > 0.3) {
                for (int j = i * 9; j < i * 9 + 3; j++) {
                    double phase = getLoopProgress(time, 0.5 + 0.2 * hash(j, 202), hash(j, 203));
                    pen.at(dx + 2 * hash(j, 204) - 1, 5 * (1 - phase * phase), dz + 2 * hash(j, 205) - 1)
                            .drawSprite("moves_shared2", "rock.bit", 0.35, i, j - i * 9, 1);
                }
            }
        }
    }

    static void drawRockLanding(GuardPen pen, Vec3 pos, double arenaRadius, double rockAngle, double age) {
        if (age > 0.8) return;
        pen.startFrom(pos);
        for (int i = 0; i < FieldShape.ROCK_COUNT; i++) {
            double angle = FieldShape.rockAngle(i, rockAngle);
            double distance = FieldShape.rockDistance(i, arenaRadius);
            for (int j = 0; j < 9; j++) {
                double progress = age / (0.55 + 0.25 * hash(i * 9 + j, 206));
                if (progress < 1) {
                    pen.around(TAU * j / 9, FieldShape.ROCK_RADIUS + 0.3 + 1.2 * smooth(progress), 0.5 + 0.5 * progress)
                            .moveBy(Math.cos(angle) * distance, Math.sin(angle) * distance)
                            .drawSprite("moves_shared2", "dust", 1.5, j % 4 * 4, (int) (progress * 6), 1);
                }
            }
        }
    }

    static void drawRocksCrumbling(GuardPen pen, Vec3 pos, double arenaRadius, double rockAngle, double age) {
        pen.startFrom(pos);
        for (int i = 0; i < FieldShape.ROCK_COUNT; i++) {
            double angle = FieldShape.rockAngle(i, rockAngle);
            double distance = FieldShape.rockDistance(i, arenaRadius);
            for (int j = 0; j < 3; j++) {
                double pieceAngle = TAU * j / 3 + i;
                GuardFx.drawRockCrumbling(pen, Math.cos(angle) * distance + 0.75 * Math.cos(pieceAngle),
                        Math.sin(angle) * distance + 0.75 * Math.sin(pieceAngle), 0.75, FieldShape.ROCK_HEIGHT, age, 40 + i * 3L + j);
            }
        }
    }

    private static Hole[] createDryAreas(Vec3 pos, double arenaRadius, double rockAngle, boolean onlyEdges) {
        Hole[] areas = new Hole[FieldShape.ROCK_COUNT * (onlyEdges ? 3 : 1)];
        double dryEnd = FieldShape.ROCK_RADIUS + FieldShape.DRY_LENGTH;
        double startHalf = FieldShape.dryHalfWidth(0);
        double endHalf = FieldShape.dryHalfWidth(dryEnd);
        for (int i = 0, next = 0; i < FieldShape.ROCK_COUNT; i++) {
            double angle = FieldShape.rockAngle(i, rockAngle);
            double cos = Math.cos(angle), sin = Math.sin(angle);
            double distance = FieldShape.rockDistance(i, arenaRadius);
            double[] corners = {pos.x + cos * distance - sin * startHalf, pos.z + sin * distance + cos * startHalf,
                    pos.x + cos * (distance + dryEnd) - sin * endHalf, pos.z + sin * (distance + dryEnd) + cos * endHalf,
                    pos.x + cos * (distance + dryEnd) + sin * endHalf, pos.z + sin * (distance + dryEnd) - cos * endHalf,
                    pos.x + cos * distance + sin * startHalf, pos.z + sin * distance - cos * startHalf};
            if (!onlyEdges) areas[next++] = createPatchHole(corners);
            if (onlyEdges) {
                for (int j = 0; j < 6; j += 2) {
                    areas[next++] = createStripHole(corners[j], corners[j + 1], corners[j + 2], corners[j + 3], 0.25);
                }
            }
        }
        return areas;
    }

    static void drawWaterWarning(GuardPen pen, Vec3 pos, double arenaRadius, double rockAngle, double bossWidth, double progress,
            double time) {
        Hole[] dryAreas = createDryAreas(pos, arenaRadius, rockAngle, false);
        double radius = bossWidth * 0.6 + 0.6 + 1.6 * progress;
        pen.startFrom(pos).onFloor(0).drawGround(0, arenaRadius, dryAreas, false, MUD_DARK, 0.35);
        pen.onFloor(1).drawGround(0, arenaRadius * progress, dryAreas, false, MUD, 0.45);
        pen.drawGround(0, arenaRadius, dryAreas, true, SAND, 0.3);
        pen.onFloor(2).drawGround(0, arenaRadius, createDryAreas(pos, arenaRadius, rockAngle, true), true,
                isFlashing(progress, time) ? WHITE : SAND, 1);
        pen.onFloor(3).drawRing(0, radius, MUD, 0.75);
        pen.onFloor(4).drawRing(radius - 0.25, radius, FOAM, 1);
        for (int i = 0; i < 14; i++) {
            double delay = hash(i, 211);
            pen.around(TAU * hash(getLoopCount(time, 0.5, delay) * 31 + i, 212), radius, 0.5)
                    .drawSprite("moves_water", "splash.mud", 0.8 + 0.8 * progress, 0, (int) (getLoopProgress(time, 0.5, delay) * 8), 1);
        }
    }

    private static void drawWaveRing(GuardPen pen, double arenaRadius, double rockAngle, double distance, double time, double heightScale) {
        int waveCount = FIRST_WAVE_COUNT;
        int doublings = 0;
        double gap = TAU * distance / waveCount;
        double stripWidth = WAVE_WIDTH / STRIPS_PER_WAVE;
        for (; gap > WAVE_WIDTH * MIN_WAVE_GAP; gap /= 2, doublings++) waveCount *= 2;
        double newWaveHeight = 1;
        if (doublings != 0) newWaveHeight = Math.min(1, (2 * gap - WAVE_WIDTH * MIN_WAVE_GAP) / (WAVE_WIDTH * 0.3));
        double startHeight = Math.min(1, (distance - 1.5) / 2);
        for (int i = 0; i < waveCount; i++) {
            int level = 0;
            if (i != 0) level = Math.max(0, doublings - Integer.numberOfTrailingZeros(i));
            int frameOffset = (int) (Math.round(1000.0 * i / waveCount) % 7);
            double waveDistance = distance + 0.12 * level;
            double height = heightScale * Math.min(startHeight, level == doublings ? newWaveHeight : 1);
            for (int j = 0; j < STRIPS_PER_WAVE; j++) {
                double angle = TAU * i / waveCount + (j + 0.5 - STRIPS_PER_WAVE / 2.0) * stripWidth / waveDistance;
                double cos = Math.cos(angle), sin = Math.sin(angle);
                if (FieldShape.isDry(cos * waveDistance, sin * waveDistance, arenaRadius, rockAngle, 0.1)) continue;
                pen.at(cos * waveDistance, -WAVE_HEIGHT * (1 - height), sin * waveDistance);
                boolean facesCamera = pen.isCameraAhead(cos, sin);
                double halfWidth = stripWidth / 2 * 1.02 * (facesCamera ? 1 : -1);
                int strip = facesCamera ? STRIPS_PER_WAVE - 1 - j : j;
                pen.drawAcross("moves_water", facesCamera ? "mud.front" : "mud.back", sin * halfWidth, -cos * halfWidth,
                        strip / (double) STRIPS_PER_WAVE, (strip + 1.0) / STRIPS_PER_WAVE, WAVE_HEIGHT, (int) (time * 8) + frameOffset);
            }
        }
    }

    static void drawFlood(GuardPen pen, Vec3 pos, double arenaRadius, double rockAngle, double waveFront, double remaining, double time) {
        double radius = Math.min(waveFront, arenaRadius);
        double alpha = toQuarters(remaining);
        Hole[] dryAreas = createDryAreas(pos, arenaRadius, rockAngle, false);
        pen.startFrom(pos).onFloor(0).drawGround(0, radius, dryAreas, false, MUD, 0.85 * alpha);
        for (int i = 0; i < 9; i++) {
            double distance = arenaRadius * getLoopProgress(time, arenaRadius / (MuddyWaterAct.WATER_SPEED * 20), i / 9.0);
            if (distance < radius && distance > 0.6) {
                pen.onFloor(1).drawGround(distance - 0.6, distance, dryAreas, false, i % 3 == 0 ? FOAM : MUD_DARK, 0.5 * alpha);
            }
        }

        pen.onFloor(2).drawGround(0, radius, createDryAreas(pos, arenaRadius, rockAngle, true), true, FOAM, alpha);
        if (remaining < 1) return;
        for (double distance = waveFront; distance > 2.5; distance -= WAVE_SPACING) {
            if (distance <= arenaRadius) {
                drawWaveRing(pen, arenaRadius, rockAngle, distance, time, distance == waveFront ? 1 : FOLLOWING_WAVE_HEIGHT);
            }
        }

        for (int i = 0; i < FieldShape.ROCK_COUNT; i++) {
            double angle = FieldShape.rockAngle(i, rockAngle);
            double distance = FieldShape.rockDistance(i, arenaRadius) - FieldShape.ROCK_RADIUS - 0.2;
            if (distance <= waveFront) {
                for (int j = 0; j < 4; j++) {
                    double phase = getLoopProgress(time, 0.55, j * 0.25);
                    pen.along(Math.cos(angle), Math.sin(angle), distance,
                            3 * hash(getLoopCount(time, 0.55, j * 0.25) * 31 + i * 7L + j, 213) - 1.5, 0.7 + phase)
                            .drawSprite("moves_water", "splash.mud", 1.7, 0, (int) (phase * 8), 1);
                }
            }
        }
    }

    static void drawBlizzard(GuardPen pen, Vec3 centre, double arenaRadius, Vec3 safeCentre, double safeRadius, Vec3 nextCentre,
            double nextProgress, double strength, double time) {
        Hole[] safeArea = {createDiscHole(safeCentre.x, safeCentre.z, safeRadius)};
        double alpha = toQuarters(strength);
        double safeX = safeCentre.x - centre.x, safeZ = safeCentre.z - centre.z;
        pen.startFrom(centre).onFloor(0).drawGround(0, arenaRadius, safeArea, false, COLD, 0.3 * alpha);
        for (int i = 0; i < 6; i++) {
            double distance = arenaRadius * getLoopProgress(time, 3.4, i / 6.0);
            if (distance > 0.8) pen.onFloor(1).drawGround(distance - 0.8, distance, safeArea, false, ICE, 0.35 * alpha);
        }

        pen.startFrom(safeCentre).onFloor(2).drawRing(safeRadius - 0.3, safeRadius, SAFE, 1);
        if (nextProgress >= 0) {
            if (nextProgress < 1 && safeRadius * nextProgress > 0.3) {
                pen.startFrom(nextCentre).onFloor(3).drawRing(safeRadius * nextProgress - 0.19, safeRadius * nextProgress, SAFE_LIGHT, 1);
            }
            pen.startFrom(nextCentre).onFloor(4).drawRing(safeRadius - 0.4, safeRadius,
                    isFlashing(nextProgress, time) ? SAFE_LIGHT : SAFE, 1);
        }

        if (strength <= 0) return;
        pen.startFrom(centre);
        int puffCount = (int) (TAU * safeRadius / 1.1);
        for (int i = 0; i < puffCount; i++) {
            double angle = TAU * i / puffCount + 0.15 * Math.sin(time * 2 + i);
            double distance = safeRadius + 0.6 + 0.5 * hash(i, 221);
            double dx = safeX + Math.cos(angle) * distance, dz = safeZ + Math.sin(angle) * distance;
            if (Math.hypot(dx, dz) < arenaRadius) {
                pen.at(dx, 0.4 + 0.5 * hash(i, 222), dz).drawSprite("moves_ice", "mist.ice", 1.5, i % 4 * 4, i % 2, 0.75 * strength);
            }
        }

        double windX = 0.8, windZ = -0.6;
        for (int i = 0; i < 640 * strength; i++) {
            boolean isStreak = i % 5 < 2;
            double period = 2 * arenaRadius / (isStreak ? 16 + 6 * hash(i, 223) : 9 + 5 * hash(i, 223));
            double phase = getLoopProgress(time, period, hash(i, 224));
            long pieceSeed = getLoopCount(time, period, hash(i, 224)) * 31 + i;
            double aside = (2 * hash(pieceSeed, 225) - 1) * arenaRadius * 0.98;
            double along = -arenaRadius + 2 * arenaRadius * phase;
            double dx = windX * along - windZ * aside, dz = windZ * along + windX * aside;
            if (Math.abs(along) > Math.sqrt(arenaRadius * arenaRadius - aside * aside)
                    || Math.hypot(dx - safeX, dz - safeZ) < safeRadius + 0.3) {
                continue;
            }
            pen.at(dx, 0.15 + 4.6 * hash(pieceSeed, 226) * (isStreak ? hash(pieceSeed, 227) : 1), dz);
            if (isStreak && pen.isCameraWithin(5)) continue;
            if (isStreak) pen.drawStreak(windX, 0, windZ, 1 + hash(pieceSeed, 228), TEXEL * (2 + i % 2), i % 3 == 0 ? WHITE : ICE, 1);
            else if (i % 6 == 0) pen.drawSprite("moves_ice", "chip.ice", 0.45, (int) (time * 8 + i) * 4, i, 1);
            else pen.drawSprite("moves", "grain", TEXEL * (3 + i % 3), i % 4 * 4, i, i % 3 == 0 ? ICE : WHITE, 1, false);
        }

        for (int i = 0; i < 90 * strength; i++) {
            double period = 2 + hash(i, 229);
            double phase = getLoopProgress(time, period, hash(i, 230));
            long pieceSeed = getLoopCount(time, period, hash(i, 230)) * 31 + i;
            double angle = TAU * hash(pieceSeed, 231);
            double distance = arenaRadius * 0.95 * Math.sqrt(hash(pieceSeed, 232));
            double dx = Math.cos(angle) * distance + windX * 5 * (phase - 0.5);
            double dz = Math.sin(angle) * distance + windZ * 5 * (phase - 0.5);
            if (Math.hypot(dx - safeX, dz - safeZ) > safeRadius + 0.8 && Math.hypot(dx, dz) < arenaRadius) {
                GuardFx.drawMist(pen.at(dx, 0.4, dz), 1.7, i, phase);
            }
        }
    }

    static void drawIcicleWarning(GuardPen pen, Vec3 pos, double radius, double progress, double dropProgress, long seed, double time) {
        drawWarning(pen.startFrom(pos), 0, 0, radius, progress, time, 0x1E4A78, COLD);
        for (int i = 0; i < 3; i++) {
            long pieceSeed = seed * 7 + i;
            double phase = getLoopProgress(time, 0.45, hash(pieceSeed, 241));
            pen.at(1.6 * hash(pieceSeed, 242) - 0.8, 6 * (1 - phase * phase), 1.6 * hash(pieceSeed, 243) - 0.8)
                    .drawSprite("moves_ice", "chip.ice", 0.35, i * 4, i, 1);
        }
        if (dropProgress > 0) {
            pen.up(14 * (1 - dropProgress) - ICICLE_DEPTH).drawHanging("moves_ice", "icicle", ICICLE_SIZE, (int) (seed & 1));
        }
    }

    static void drawIcicleLanding(GuardPen pen, Vec3 pos, double age, long seed) {
        double progress = age / 0.6;
        double ringRadius = IcicleAct.HIT_RADIUS * smooth(progress * 2);
        pen.startFrom(pos).up(-ICICLE_DEPTH).drawHanging("moves_ice", "icicle", ICICLE_SIZE, (int) (seed & 1));
        for (int i = 0; i < 9; i++) {
            long pieceSeed = seed * 9 + i;
            double distance = 0.95;
            double spireSize = 0.9;
            if (i % 3 == 0) {
                distance = 0.75;
                spireSize = 1.3;
            }
            pen.around(TAU * (i + 0.6 * hash(pieceSeed, 255)) / 9, distance, 0)
                    .drawUpright("moves_ice", "spire.ice", spireSize * (0.8 + 0.4 * hash(pieceSeed, 256)) * popIn(age * 6), i);
        }

        if (progress > 1) return;
        pen.onFloor(0).drawRing(Math.max(0, ringRadius - 0.4), ringRadius, WHITE, toQuarters(1 - progress));
        pen.up(1).drawGlow("burst", 4, COLD, 1 - clamp01(age / 0.25));
        for (int i = 0; i < 10; i++) {
            pen.around(TAU * i / 10, 1 + 1.6 * smooth(progress), i % 2 == 0 ? 0.4 : 0.4 + 3 * progress - 4 * progress * progress);
            if (i % 2 == 0) pen.drawSprite("moves_ice", "mist.ice", 1.4, i * 4, (int) (progress * 6), 1);
            else if (progress < 0.8) pen.drawSprite("moves_acts", "shard.ice", 0.5, (int) (age * 16) + i, i, 1);
        }
    }

    static void drawIcicleBreaking(GuardPen pen, Vec3 pos, double age, long seed) {
        if (age > 0.8) return;
        pen.startFrom(pos);
        for (int i = 0; i < 12; i++) {
            long pieceSeed = seed * 13 + i;
            double height = 3.4 * hash(pieceSeed, 259) + 1.5 * age - 11 * age * age;
            if (height > -0.3) {
                pen.around(TAU * hash(pieceSeed, 257), 0.4 + age * (1 + 1.5 * hash(pieceSeed, 258)), Math.max(0.2, height))
                        .drawSprite("moves_acts", "shard.ice", 0.6 + 0.5 * hash(pieceSeed, 260), (int) (age * 14) + i, i, 1);
            }
        }
        if (age >= 0.5) return;
        for (int i = 0; i < 4; i++) {
            pen.at(hash(seed + i, 261) - 0.5, 0.5 + i * 0.8, hash(seed + i, 262) - 0.5)
                    .drawSprite("moves_ice", "mist.ice", 1.6, i * 4, (int) (age * 12), 1);
        }
    }

    static void drawFlyingSpikes(GuardPen pen, Vec3 from, Vec3 to, double radius, boolean toxic, double progress, long seed, double time) {
        int darkColour = STEEL_DARK;
        int mainColour = STEEL;
        if (toxic) {
            darkColour = POISON_DARK;
            mainColour = POISON;
        }

        drawWarning(pen.startFrom(to), 0, 0, radius, progress, time, darkColour, mainColour);
        for (int i = 0; i < 9; i++) {
            double angle = i * GOLDEN_ANGLE + seed;
            double distance = radius * 0.9 * Math.sqrt((i + 0.5) / 9);
            double flight = clamp01(progress * 1.12 - 0.12 * hash(i + seed * 31, 271));
            String name = toxic ? "spike.toxic" : "spike.iron";
            int turnStep = flight < 1 ? (int) (time * 14) + i : 0;
            pen.at((from.x - to.x) * (1 - flight) + Math.cos(angle) * distance * flight,
                    (from.y - to.y) * (1 - flight) + 20 * flight * (1 - flight),
                    (from.z - to.z) * (1 - flight) + Math.sin(angle) * distance * flight)
                    .drawSprite("moves_ground", name, 0.9, turnStep, 0, 1);
        }
    }

    static void drawSpikes(GuardPen pen, Vec3 pos, double fullRadius, boolean toxic, double growth, double fade, long seed, double time) {
        double radius = fullRadius * (0.6 + 0.4 * clamp01(growth * 3)) * (1 - 0.6 * fade);
        pen.startFrom(pos).onFloor(0).drawRing(0, radius, toxic ? POISON_DARK : STEEL_DARK, 0.6);
        pen.onFloor(1).drawRing(radius - 0.3, radius, toxic ? POISON : STEEL, 1);
        if (toxic) {
            for (int i = 0; i < 3; i++) {
                double distance = radius * getLoopProgress(time, 2.6, i / 3.0);
                if (distance > 0.4) pen.onFloor(0.5).drawRing(distance - 0.25, distance, POISON, 0.4);
            }
        }

        int spikeCount = (int) Math.round(fullRadius * fullRadius * 3.6);
        for (int i = 0; i < spikeCount; i++) {
            double size = (toxic ? 0.85 : 1.05) * (0.8 + 0.4 * hash(i + seed * 31, 272)) * popIn(growth * 1.5) * (1 - fade);
            if (size > 0.2) {
                pen.around(i * GOLDEN_ANGLE + seed, radius * 0.93 * Math.sqrt((i + 0.5) / spikeCount), 0)
                        .drawUpright("moves_ground", toxic ? "spike.toxic" : "spike.iron", size, 0);
            }
        }

        for (int i = 0; i < (toxic ? 14 : 5); i++) {
            double period = 1 + 0.5 * hash(i, 273);
            double phase = getLoopProgress(time, period, hash(i, 274));
            long pieceSeed = getLoopCount(time, period, hash(i, 274)) * 31 + i + seed * 977;
            pen.around(TAU * hash(pieceSeed, 275), radius * Math.sqrt(hash(pieceSeed, 276)), toxic ? 0.2 + 1.3 * phase : 0.7);
            if (toxic) {
                int rgb = i % 2 == 0 ? POISON : POISON_LIGHT;
                double bubbleAlpha = phase < 0.8 ? 0.75 : 0.5;
                pen.drawDisc(0.1 + 0.08 * hash(pieceSeed, 277), TEXEL, rgb, bubbleAlpha, false);
            } else if (phase < 0.25) pen.drawGlow("star", 0.9 * Math.sin(Math.PI * phase * 4), WHITE, 1);
        }
    }

    static void drawPoisoned(GuardPen pen, Vec3 pos, double height, double time) {
        pen.startFrom(pos);
        for (int i = 0; i < 9; i++) {
            double phase = getLoopProgress(time, 1.2, i / 9.0);
            long pieceSeed = getLoopCount(time, 1.2, i / 9.0) * 31 + i;
            int rgb = i % 3 == 0 ? POISON_LIGHT : POISON;
            double bubbleAlpha = phase < 0.8 ? 1 : 0.5;
            pen.around(TAU * hash(pieceSeed, 281), 0.5, 0.2 + height * phase).drawDisc(0.07 + 0.06 * hash(pieceSeed, 282), TEXEL, rgb,
                    bubbleAlpha, false);
        }
    }

    static void drawElectricCharging(GuardPen pen, Vec3 pos, double radius, double height, double progress, double time) {
        drawWarning(pen.startFrom(pos), 0, 0, radius, progress, time, VOLT_DARK, VOLT);
        for (int i = 0; i < 40; i++) {
            double period = 0.5 + 0.3 * hash(i, 291);
            double phase = getLoopProgress(time, period, hash(i, 292));
            long pieceSeed = getLoopCount(time, period, hash(i, 292)) * 31 + i;
            pen.around(TAU * hash(pieceSeed, 293), (1 + radius * 0.6 * hash(pieceSeed, 294)) * (1 - phase),
                    height * (0.2 + 0.6 * hash(pieceSeed, 295)));
            drawVolt(pen, 2 + i % 2, i);
        }
        drawBolts(pen, 1.6, (int) (2 + 5 * progress), 1.8, time);
    }

    private static void drawVolt(GuardPen pen, int pixels, int i) {
        pen.drawSpark(pixels, i % 2 == 0 ? VOLT : VOLT_LIGHT, 1);
    }

    private static void drawBolts(GuardPen pen, double radius, int count, double height, double time) {
        int frame = (int) Math.floor(time * 11);
        for (int i = 0; i < count; i++) {
            long pieceSeed = frame * 31L + i;
            pen.around(TAU * hash(pieceSeed, 296), radius * Math.sqrt(hash(pieceSeed, 297)), 0)
                    .drawUpright("moves_balls", "bolt.zap", height * (0.7 + 0.5 * hash(pieceSeed, 298)), frame + i);
        }
    }

    private static void drawDome(GuardPen pen, double radius, double alpha, double time) {
        long flickerSeed = (long) Math.floor(time * 7);
        double tileHeight = radius * Math.PI / 4 / DOME_TILES_UP;
        for (int j = 0; j < DOME_TILES_UP; j++) {
            double elevation = Math.PI / 2 * (j + 0.5) / DOME_TILES_UP;
            double cosUp = Math.cos(elevation), sinUp = Math.sin(elevation);
            int tileCount = Math.max(8, (int) Math.round(DOME_TILES_AROUND * cosUp / 4) * 4);
            double halfWidth = Math.PI * radius * cosUp / tileCount;
            for (int i = 0; i < tileCount; i++) {
                double brightness = hash(i * 131L + j * 17L + flickerSeed * 7919, 321);
                if (brightness <= 0.92) continue;
                double angle = TAU * (i + 0.5) / tileCount;
                double cos = Math.cos(angle), sin = Math.sin(angle);
                int rgb = brightness > 0.97 ? VOLT_LIGHT : VOLT;
                double glow = brightness > 0.98 ? 0.75 : 0.5;
                pen.at(cos * radius * cosUp, radius * sinUp, sin * radius * cosUp)
                        .drawTile(-sin * halfWidth, 0, cos * halfWidth, -cos * sinUp * tileHeight, cosUp * tileHeight,
                        -sin * sinUp * tileHeight, rgb, glow * alpha, false);
            }
        }

        for (int i = 0; i < ARC_COUNT; i++) {
            drawArc(pen, radius + 0.05, i, getLoopCount(time, 0.35 + 0.25 * hash(i, 322), hash(i, 323)) * 31 + i,
                    ARC_SEGMENT_LENGTH / radius, alpha);
        }
    }

    private static void drawArc(GuardPen pen, double radius, int i, long pieceSeed, double segmentAngle, double alpha) {
        boolean isFalling = i % 3 != 0;
        double angle = TAU * hash(pieceSeed, 324);
        double elevation = 0.02;
        if (isFalling) elevation = 1.45 - 0.5 * hash(pieceSeed, 325);
        int dotCount = (int) Math.ceil(ARC_SEGMENT_LENGTH * 1.3 / (TEXEL * 5));
        for (int segment = 0; segment < 6 + (int) (8 * hash(pieceSeed, 326)); segment++) {
            double nextAngle = angle + (hash(pieceSeed * 13 + segment, 327) - 0.5) * 2.2 * segmentAngle
                    / Math.max(0.25, Math.cos(elevation));
            double nextElevation = elevation + (isFalling ? -1 : 1) * segmentAngle * (0.5 + 0.7 * hash(pieceSeed * 13 + segment, 328));
            if (nextElevation < 0 || nextElevation > 1.5) return;
            for (int dot = 0; dot < dotCount; dot++) {
                double fraction = dot / (double) dotCount;
                double dotElevation = elevation + (nextElevation - elevation) * fraction;
                double pixels = segment < 2 ? 6 : 5;
                int rgb = dot % 5 == 0 ? VOLT : VOLT_LIGHT;
                pen.around(angle + (nextAngle - angle) * fraction, radius * Math.cos(dotElevation), radius * Math.sin(dotElevation))
                        .drawDot(pixels, rgb, alpha);
            }
            angle = nextAngle;
            elevation = nextElevation;
        }
    }

    static void drawElectricField(GuardPen pen, Vec3 pos, double radius, double remaining, double time) {
        double alpha = toQuarters(remaining);
        drawDome(pen.startFrom(pos), radius * (0.9 + 0.1 * remaining), alpha, time);
        pen.onFloor(0).drawRing(0, radius, VOLT_DARK, 0.35 * alpha);
        for (int i = 0; i < 3; i++) {
            double distance = radius * getLoopProgress(time, 0.9, i / 3.0);
            if (distance > 0.6) pen.onFloor(1).drawRing(distance - 0.4, distance, VOLT, 0.45 * alpha);
        }

        pen.onFloor(2).drawRing(radius - 0.3, radius, getLoopProgress(time, 0.24, 0) < 0.5 ? VOLT_LIGHT : VOLT, alpha);
        Hole[] lines = new Hole[9 * 6];
        for (int i = 0, next = 0; i < 9; i++) {
            long boltSeed = (long) Math.floor(time * 8 + hash(i, 301)) * 31 + i;
            double boltAngle = TAU * (i + hash(boltSeed, 302)) / 9;
            double fromX = pos.x, fromZ = pos.z;
            for (int j = 1; j <= 6; j++) {
                double bendAngle = boltAngle + 0.5 * (hash(boltSeed * 7 + j, 303) - 0.5);
                double toX = pos.x + Math.cos(bendAngle) * radius * j / 6;
                double toZ = pos.z + Math.sin(bendAngle) * radius * j / 6;
                lines[next++] = createStripHole(fromX, fromZ, toX, toZ, 0.28);
                fromX = toX;
                fromZ = toZ;
            }
        }

        pen.onFloor(3).drawGround(0, radius, lines, true, VOLT_LIGHT, alpha);
        if (remaining >= 1) drawBolts(pen, radius * 0.95, (int) (radius * 3.2), 2, time);
        for (int i = 0; i < 40 * remaining; i++) {
            long pieceSeed = getLoopCount(time, 0.6, hash(i, 304)) * 31 + i;
            pen.around(TAU * hash(pieceSeed, 305), radius * Math.sqrt(hash(pieceSeed, 306)),
                    0.2 + 1.8 * getLoopProgress(time, 0.6, hash(i, 304)));
            drawVolt(pen, 2 + i % 2, i);
        }
    }

    static void drawLightningCall(GuardPen pen, Vec3 pos, double height, double progress, double time) {
        int frame = (int) Math.floor(time * 12);
        drawBolts(pen.startFrom(pos), 0.9, (int) (2 + 4 * progress), 1.5, time);
        for (int i = 0; i < 3 && progress * 3 > i; i++) {
            pen.at(0.4 * (hash(frame + i, 317) - 0.5), height + 3.9 * i, 0.4 * (hash(frame + i, 318) - 0.5))
                    .drawUpright("moves_beams", "bolt.charge", 4, frame + i);
        }
    }

    static void drawBoltWarning(GuardPen pen, Vec3 pos, double radius, double progress, long seed, double time) {
        drawWarning(pen.startFrom(pos), 0, 0, radius, progress, time, VOLT_DARK, VOLT);
        for (int i = 0; i < 4; i++) {
            pen.around(TAU * hash(getLoopCount(time, 0.4, i / 4.0) * 31 + i + seed * 17, 311), radius * 0.7,
                    0.1 + (0.5 + progress) * getLoopProgress(time, 0.4, i / 4.0));
            drawVolt(pen, 2, i);
        }
    }

    static void drawLeafStormWarning(GuardPen pen, Vec3 pos, double radius, double progress, long seed, double time) {
        drawWarning(pen.startFrom(pos), 0, 0, radius, progress, time, LEAF_DARK, LEAF);
        for (int i = 0; i < 10 + 26 * progress; i++) {
            pen.around(TAU * hash(i + seed * 77, 321) + time * (1.5 + 2 * progress), radius * (0.9 + 0.08 * Math.sin(time * 2 + i)),
                    0.2 + 0.5 * progress * hash(i, 322)).drawSprite("moves_shots", "leaf.bullet", 0.55, (int) (time * 10) + i, 0, 1);
        }
    }

    static void drawLeafStorm(GuardPen pen, Vec3 pos, double radius, double remaining, long seed, double time) {
        double alpha = toQuarters(remaining);
        pen.startFrom(pos).onFloor(0).drawRing(0, radius, LEAF_DARK, 0.5 * alpha);
        pen.onFloor(2).drawRing(radius - 0.3, radius, LEAF_LIGHT, alpha);
        pen.onFloor(1).drawQuarters("moves_wind", "whirl.hurricane", radius * 0.96, (int) (time * 14), LEAF, alpha);
        pen.up(1.3).drawQuarters("moves_wind", "whirl.hurricane", radius * 0.72, (int) (time * 14) + 2, LEAF_LIGHT, 0.5 * alpha);
        for (int i = 0; i < 150 * remaining; i++) {
            double distance = radius * (0.12 + 0.86 * Math.sqrt(hash(i + seed * 77, 323)));
            double rise = getLoopProgress(time, 1.4 + hash(i, 324), hash(i, 325));
            double angle = TAU * hash(i + seed * 77, 326) + time * (5.5 - 2.6 * distance / radius);
            double cos = Math.cos(angle), sin = Math.sin(angle);
            int leafFrame = pen.getTurnStep(-sin, 0.2, cos);
            pen.at(cos * distance, 0.15 + 4.4 * rise * (0.5 + 0.5 * distance / radius), sin * distance);
            if (i % 4 == 0) pen.drawSprite("moves", "leafstreak", 1.5, leafFrame, 0, 1);
            else pen.drawSprite("moves_shots", "leaf.bullet", 0.6 + 0.25 * hash(i, 327), leafFrame + (int) (time * 9 + i) % 3, 0, 1);
        }
    }

    static void drawSmokeBreath(GuardPen pen, Vec3 pos, Vec3 direction, double progress, double time) {
        pen.startFrom(pos);
        for (int i = 0; i < 26; i++) {
            double age = getLoopProgress(time, 0.5, hash(i, 331));
            if (age < progress * 1.5) {
                pen.along(direction.x, direction.z, 2.5 * age, 0.8 * age * (2 * hash(i, 332) - 1), -1.2 * age)
                        .drawSprite("moves_beams", "smoke.burn", 0.7 + 1.1 * age, i % 4 * 4, i % 2, 1);
            }
        }
    }

    static void drawSmokeCover(GuardPen pen, Vec3 centre, double arenaRadius, Vec3 smokeCentre, double smokeRadius, double remaining,
            double time) {
        pen.startFrom(centre).onFloor(6).drawGround(0, arenaRadius, new Hole[]{createDiscHole(smokeCentre.x, smokeCentre.z, smokeRadius)},
                true, SMOKE, remaining >= 1 ? 1 : 0.75 * toQuarters(remaining));
        int gridSize = (int) Math.ceil(arenaRadius / PUFF_SPACING);
        for (int i = -gridSize; i <= gridSize; i++) {
            for (int j = -gridSize; j <= gridSize; j++) {
                long pieceSeed = i * 7919L + j * 104729L;
                double drift = time * 0.35 + 6 * hash(pieceSeed, 333);
                double dx = (i + 0.6 * (hash(pieceSeed, 334) - 0.5) + 0.3 * Math.sin(drift)) * PUFF_SPACING;
                double dz = (j + 0.6 * (hash(pieceSeed, 335) - 0.5) + 0.3 * Math.cos(drift * 0.8)) * PUFF_SPACING;
                if (Math.hypot(dx, dz) <= arenaRadius - 0.5
                        && Math.hypot(centre.x + dx - smokeCentre.x, centre.z + dz - smokeCentre.z) <= smokeRadius
                        && hash(pieceSeed, 336) <= remaining * 1.01) {
                    pen.at(dx, 0.05 + 0.25 * hash(pieceSeed, 337), dz)
                            .drawSprite("moves_beams", "steam", 2.5 * (0.88 + 0.12 * Math.sin(drift * 1.3)), (int) (pieceSeed & 3) * 4,
                            (int) (pieceSeed >> 2 & 1), SMOKE_GREYS[(int) (hash(pieceSeed, 338) * SMOKE_GREYS.length)], 0.5, false);
                }
            }
        }
    }

    static void drawSlamWarning(GuardPen pen, Vec3 pos, double radius, double progress, double time) {
        drawWarning(pen.startFrom(pos), 0, 0, radius, progress, time, FIRE_DARK, FIRE);
    }

    static void drawSlam(GuardPen pen, Vec3 pos, double fullRadius, double age) {
        if (age > 0.7) return;

        double radius = fullRadius * smooth(age / 0.2);
        double remaining = 1 - age / 0.7;
        pen.startFrom(pos).onFloor(0).drawRing(0, radius, FIRE_DARK, 0.6 * toQuarters(remaining));
        pen.onFloor(1).drawRing(Math.max(0, radius - 0.8), radius, age < 0.25 ? WHITE : FIRE_LIGHT, toQuarters(remaining));
        pen.onFloor(2).drawFlat("moves_shared2", "cracks", 6, 0, 4, toQuarters(1.4 * remaining));
        pen.up(0.7).drawGlow("burst", 6, FIRE_LIGHT, 1 - clamp01(age / 0.25));
        int flameCount = (int) (fullRadius * 5);
        for (int i = 0; i < flameCount; i++) {
            double angle = TAU * i / flameCount + hash(i, 341);
            double distance = radius * (0.55 + 0.42 * hash(i, 342));
            double height = 0.3 + (4 + 4 * hash(i, 344)) * age - 11 * age * age;
            if (age < 0.5) {
                pen.around(angle, distance, 0).drawUpright("moves", "fire7", (0.9 + 0.8 * hash(i, 343)) * Math.sin(Math.PI * age / 0.5),
                        (int) (age * 14) + i);
            }
            if (height > 0) pen.around(angle, distance * 1.05, height).drawSprite("moves_shared2", "rock.bit", 0.4, i, i, 1);
        }
    }

    static void drawFireSpin(GuardPen pen, Vec3 pos, double progress, double time) {
        pen.startFrom(pos);
        for (int i = 0; i < 20; i++) {
            pen.around(TAU * i / 20 + time * (4 + 5 * progress), 1.6 + 0.8 * progress, 0.3 * (i % 3))
                    .drawUpright("moves", "fire7", 0.7 + 0.8 * progress, (int) (time * 12) + i);
        }
    }

    static void drawHoop(GuardPen pen, Vec3 pos, Vec3 direction, double distance, double remaining, double time) {
        double radius = FireSpinAct.HOOP_RADIUS * (0.5 + 0.5 * remaining);
        pen.startFrom(pos).onFloor(0);
        for (int i = 0; i < 3; i++) {
            drawGroundLine(pen, pos, direction, radius + i * 0.9, radius + 0.55 + i * 0.9, 0.9 - 0.2 * i, FIRE_LIGHT, 0.75 - 0.2 * i);
        }
        drawGroundLine(pen, pos, direction, -4.5, radius * 0.5, 0.7, FIRE_DARK, 0.6);
        for (int i = 1; i < 5; i++) {
            pen.along(direction.x, direction.z, -i * 1.05, 0, 0).drawUpright("moves", "fire7", 0.95 - 0.15 * i, (int) (time * 12) + i * 3);
        }
        pen.up(radius).drawPlane("moves", "ring.fire", direction.x, direction.z, 2 * radius, (int) (time * 10));
        for (int i = 0; i < 16; i++) {
            double angle = TAU * i / 16 - distance / FireSpinAct.HOOP_RADIUS;
            double forward = Math.cos(angle) * radius * 0.94;
            double height = Math.sin(angle) * radius * 0.94;
            pen.at(direction.x * forward, radius + height + 0.1, direction.z * forward)
                    .drawSprite("moves", "fire7", 0.85 + 0.25 * hash(i, 351), 0, (int) (time * 12) + i * 3, 1);
            if (i % 2 == 0) {
                pen.at(direction.x * forward * 1.2, radius + height * 1.2, direction.z * forward * 1.2).drawSpark(2, FIRE_LIGHT, 1);
            }
        }
    }

    private static void drawGroundLine(GuardPen pen, Vec3 pos, Vec3 direction, double from, double to, double width, int colour,
            double alpha) {
        Hole area = createStripHole(pos.x + direction.x * from, pos.z + direction.z * from, pos.x + direction.x * to,
                pos.z + direction.z * to, width);
        pen.drawGround(0, 6, new Hole[]{area}, true, colour, alpha);
    }
}
