package dev.raiddenplus.megafight;

import dev.raiddenplus.battleanim.ModelParts;

import java.util.*;
import java.util.function.DoubleFunction;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.megafight.EntranceScene.hash;

final class MegaEvolveScene extends EnergyPen {
    static final int RING_FRAME = 16;
    static final int HIDE_FRAME = 27;
    static final int BURST_FRAME = 32;
    static final int END_FRAME = 81;
    private static final int EDGE_FULL_FRAME = 26;
    private static final int LIGHT_START_FRAME = 26;
    private static final int LIGHT_END_FRAME = 49;
    private static final int PULL_START_FRAME = 20;
    private static final int PULL_END_FRAME = 24;
    private static final double PULLED_SCALE = 1 - 0.7 * Math.pow((PULL_END_FRAME - PULL_START_FRAME) / 7.0, 2);

    private static final int[] RAINBOW = {0xFF86C8, 0xC46CF2, 0x7A6CFF, 0x58A8FF, 0x5CE4F4, 0x6CEEA0, 0xB4F068, 0xF4E860};
    private static final int WHITE = 0xFFFFFF;
    private static final int MAGENTA = 0xFF50F0;
    private static final int MINT = 0x9CFFD0;
    private static final int TEAL = 0x48FFC8;
    private static final int[] SHARD_COLOURS = {0xF08CFF, 0xE45CF0, 0x8A2C9C, 0x34083E};
    private static final int[] HOT_COLOURS = {0xFFFFFF, 0xFFD0FF, 0xFF8CF0};
    private static final int[] GLITTER_COLOURS = {0xF25CD8, 0x54D0F4, 0xF0F460, 0xFFFFFF};
    private static final int[] SPIKE_COLOURS = {0xF4F060, 0x70F488, 0x5C94FF};
    private static final int[] DUST_COLOURS = {0xFFFFFF, 0xCC58FF, 0x74F47C, 0xFF6490};

    // The wind that wraps around a Pokemon while it Mega Evolves. All the angles are in degrees
    private record Wind(double lean, double leanDirection, double arc, double speed, double distance) {}

    private static final Wind[] WINDS = {new Wind(18, 20, 250, 0.34, 1.16), new Wind(-38, 140, 210, -0.29, 1.24),
            new Wind(64, 250, 190, 0.4, 1.32)};

    // The spirals around a Pokemon while it Mega Evolves. direction is 1 to turn one way and -1 for the other
    private record Spiral(int direction, double startFrame, double size, double startAngle) {}

    private static final Spiral[] SPIRALS = {new Spiral(-1, 0, 1, 0), new Spiral(1, 0, 0.86, 2.2), new Spiral(-1, 7.5, 0.78, 3.9),
            new Spiral(1, 9, 1.08, 5.1)};

    // sphere1 plays twice on top of itself which makes it look stronger
    static final List<StormShow.Part> EFFECT_PARTS = List.of(new StormShow.Part(RING_FRAME - 1, 29, "sphere1"),
            new StormShow.Part(RING_FRAME - 1, 29, "sphere1"), new StormShow.Part(22, BURST_FRAME + 1, "sphere2"),
            new StormShow.Part(BURST_FRAME, END_FRAME + 60, "sparkleburst"), new StormShow.Part(BURST_FRAME + 6, END_FRAME + 60, "icon"));

    record Mon(double x, double y, double z, double radius, double shellY, double shellRadius, int seed) {}

    private interface Paint {
        int getColour(double along, int row);
    }

    void draw(double frame, Mon pokemon) {
        if (frame < RING_FRAME || frame >= END_FRAME) return;
        setOrigin(pokemon.x, pokemon.y, pokemon.z, 0, getPixelSize(pokemon.radius));
        if (frame < BURST_FRAME) drawCharge(frame, pokemon);
        else drawBurst(frame - BURST_FRAME, pokemon);
    }

    private static double getPixelSize(double radius) {
        return PIXEL * Math.max(1, Math.round(radius / 1.5));
    }

    static double getLight(double frame) {
        if (frame < LIGHT_START_FRAME || frame >= LIGHT_END_FRAME) return 0;
        if (frame < 31) return (frame - LIGHT_START_FRAME) / 5;
        return Math.pow(1 - (frame - 31) / (LIGHT_END_FRAME - 31), 1.6);
    }

    static double getEdgeLight(double frame) {
        if (frame < RING_FRAME || frame >= 40) return 0;
        if (frame < EDGE_FULL_FRAME) return (frame - RING_FRAME) / (EDGE_FULL_FRAME - RING_FRAME);
        if (frame < 31) return 1;
        return 1 - (frame - 31) / 9;
    }

    static double getShakeStrength(double frame) {
        if (frame < 0 || frame >= 71) return 0;
        if (frame < 20) return 0.005 * (1 + 2 * frame / 20);
        return 0.002 * 10 * (1 - (frame - 20) / 51);
    }

    private void drawCharge(double frame, Mon pokemon) {
        double age = frame - RING_FRAME;
        double pullProgress;
        if (frame <= PULL_START_FRAME) pullProgress = 0;
        else pullProgress = Math.min(1, (frame - PULL_START_FRAME) / (PULL_END_FRAME - PULL_START_FRAME));
        double radius = pokemon.radius * (1 - (1 - PULLED_SCALE) * pullProgress * pullProgress);
        drawHalo(radius * 1.9 * (1 + 0.12 * Math.sin(frame * 1.3)), 48, MAGENTA, 0.5 * Math.min(1, age / 5));
        for (int i = 0; i < WINDS.length; i++) drawWind(age, i, radius);
        for (int i = 0; i < 8; i++) drawIncomingStreak(age - 2 * i, i, pokemon.radius, radius, pokemon.seed);
    }

    private void drawWind(double age, int i, double radius) {
        Wind wind = WINDS[i];
        double lean = Math.toRadians(wind.lean);
        double leanDirection = Math.toRadians(wind.leanDirection);
        double arc = Math.toRadians(wind.arc) * Math.min(1, 0.25 + age / 6);
        double travelled = Math.abs(wind.speed * age);
        double direction = Math.signum(wind.speed);
        double distance = radius * wind.distance;
        double fade = Math.min(1, age / 3);
        double[] axis = {Math.sin(lean) * Math.cos(leanDirection), Math.cos(lean), Math.sin(lean) * Math.sin(leanDirection)};
        double[] a = normalise(cross(axis, new double[]{0.3, 0.1, 1}));
        double[] b = cross(axis, a);
        Paint paint = (along, row) -> {
            int colour;
            if (row == 0 && along > 0.45) colour = WHITE;
            else colour = getRainbowColour(0.35 + 0.65 * along + 0.12 * i);
            double rowFade = 0.5;
            if (row == 0) rowFade = 1;
            else if (row == 1) rowFade = 0.8;
            return argb(colour, roundToQuarter(fade * (0.3 + 0.8 * along) * rowFade));
        };
        drawRibbon(along -> getPointOnCircle(a, b, direction * (travelled + arc * along), distance), arc * distance,
                getRibbonWidth(5, radius), 0, 1, paint, i * 31);
    }

    private void drawIncomingStreak(double age, int i, double fullRadius, double radius, int seed) {
        double lifetime = 13;
        if (age < 0 || age >= lifetime) return;

        long id = seed * 40L + i;
        double y = 2 * ((i * 0.618 + hash(id, 1) * 0.2) % 1) - 1;
        double angle = i * 2.4 + 2 * hash(id, 2);
        double c = Math.sqrt(1 - y * y);
        double[] axis = {c * Math.cos(angle), y, c * Math.sin(angle)};
        double[] a = normalise(cross(axis, Math.abs(axis[1]) > 0.8 ? X : Y));
        double[] b = cross(axis, a);
        double sweep = Math.toRadians(150 + 80 * hash(id, 3));
        double startAngle = 6.28 * hash(id, 4);
        double lift = 0.35 * fullRadius * (hash(id, 5) - 0.5);
        double progress = age / lifetime;
        double head = Math.min(1, 0.2 + 1.25 * progress);
        double tail = Math.max(0, 1.5 * progress - 0.5);
        drawRibbon(along -> {
            double distance = fullRadius * (1.7 - 0.6 * Math.pow(along, 0.7))
                    * (0.35 + 0.65 * radius / fullRadius + 0.35 * (1 - along) * (1 - radius / fullRadius));
            return add(getPointOnCircle(a, b, startAngle + sweep * along, distance), mul(axis, lift * (1 - along)));
        }, sweep * fullRadius * 1.4, getRibbonWidth(3, fullRadius), tail, head, (along, row) -> {
            double alongShown = (along - tail) / Math.max(1e-6, head - tail);
            return argb(row == 0 && alongShown > 0.55 ? WHITE : getRainbowColour(0.12 * i + 0.9 * alongShown),
                    roundToQuarter(Math.min(1, 2.2 * alongShown) * Math.min(1, (lifetime - age) / 4)));
        }, (int) (id * 7));
    }

    private void drawBurst(double burstFrame, Mon pokemon) {
        double radius = pokemon.radius;
        drawHalo(radius * 2.9, 48, burstFrame < 10 ? TEAL : mixRgb(TEAL, 0xE85CFF, Math.min(1, (burstFrame - 10) / 22)),
                Math.pow(Math.max(0, 1 - burstFrame / 46), 1.5) * 0.7);
        setOrigin(pokemon.x, pokemon.shellY, pokemon.z, 0, getPixelSize(pokemon.shellRadius));
        drawFlash(burstFrame, pokemon.shellRadius);
        drawShards(burstFrame, pokemon.shellRadius, pokemon.seed);
        setOrigin(pokemon.x, pokemon.y, pokemon.z, 0, getPixelSize(radius));
        for (int i = 0; i < 9; i++) drawSpike(burstFrame, i, radius, pokemon.seed);
        for (int i = 0; i < SPIRALS.length; i++) drawSpiral(burstFrame, i, radius);
        drawCrumbs(burstFrame, radius, pokemon.seed);
        drawGlitter(burstFrame, radius, pokemon.seed);
    }

    private void drawFlash(double burstFrame, double radius) {
        if (burstFrame >= 8.5) return;

        Ball ball = Ball.forRadius(radius, pixelSize);
        if (burstFrame < 4.5) {
            double distance = radius * ModelParts.curve(burstFrame, 0, 1.12, 1, 1.18, 3, 1.28, 4.5, 1.34);
            double a = 0.25;
            if (burstFrame < 1) a = 1;
            else if (burstFrame < 2) a = 0.75;
            else if (burstFrame < 3.2) a = 0.5;
            for (int i = 0; i < ball.pixelCount; i++) {
                putBallPixel(ball, i, distance, burstFrame > 1 && ball.getSwirl(i, 3) < 0.12 * burstFrame ? MINT : WHITE, a);
            }
            return;
        }

        double distance = radius * ModelParts.curve(burstFrame, 4, 1.32, 8.5, 1.42);
        double progress = (burstFrame - 4) / 4.5;
        for (int i = 0; i < ball.pixelCount; i++) {
            double swirl = ball.getSwirl(i, burstFrame * 0.05 + 3);
            boolean isRim = swirl < 0.45 + 0.55 * progress;
            if (swirl > 0.42 + 0.55 * progress) {
                int rgb = isRim ? WHITE : mixRgb(MINT, 0x50E8E0, progress);
                double strength = isRim ? 0.5 : 0.25;
                putBallPixel(ball, i, distance, rgb, strength);
            }
        }
    }

    private void putBallPixel(Ball ball, int i, double radius, int rgb, double a) {
        double x = ball.pixelCentres[i * 3], y = ball.pixelCentres[i * 3 + 1], z = ball.pixelCentres[i * 3 + 2];
        if (x * (originX + x * radius) + y * (originY + y * radius) + z * (originZ + z * radius) >= 0) return;
        for (int k = 0; k < 12; k++) cardCorners[k] = ball.corners[i * 12 + k] * radius;
        drawSquare(cardCorners, rgb, a);
    }

    private void drawShards(double burstFrame, double radius, int seed) {
        if (burstFrame >= 21) return;

        Ball ball = Ball.forRadius(radius, pixelSize);
        double spread = radius * (1 + 1.1 * (1 - Math.exp(-(burstFrame + 0.5) / 6.5)));
        double size = ModelParts.curve(burstFrame, 0, 1, 1.5, 0.5, 6, 0.3, 14, 0.16, 21, 0);
        double glowWidth = 0.09 - 0.007 * burstFrame;
        double[][] rotations = new double[Ball.PLATE_COUNT][];
        double[] lightDirection = normalise(add(add(mul(right, 0.4), mul(up, 0.6)), mul(toCamera, 0.7)));
        for (int plate = 0; plate < Ball.PLATE_COUNT; plate++) {
            double[] axis = normalise(cross(Ball.PLATE_CENTRES[plate],
                    new double[]{hash(plate, 11) - 0.5, hash(plate, 12) + 0.2, hash(plate, 13) - 0.5}));
            rotations[plate] = createRotation(axis, (0.09 + 0.12 * hash(plate, 14)) * burstFrame * (plate % 2 == 0 ? 1 : -1));
        }

        double[] corners = new double[12];
        double[] offset = new double[3];
        double[] normal = new double[3];
        for (int i = 0; i < ball.pixelCount; i++) {
            if (ball.crackDistances[i] < 0.012 + 0.006 * burstFrame * ball.randomness[i]) continue;
            int plate = ball.nearestPlates[i];
            double[] plateCentre = Ball.PLATE_CENTRES[plate];
            double[] rotation = rotations[plate];
            double facingCamera = Math.max(0, dot(plateCentre, toCamera));
            double pieceSize = size * (1 - 0.65 * facingCamera * Math.min(1, burstFrame / 4));
            double distance = spread * (0.8 + 0.4 * hash(plate, 15 + seed % 7)) * (1 - 0.2 * facingCamera);
            for (int corner = 0; corner < 12; corner += 3) {
                for (int axis = 0; axis < 3; axis++) {
                    offset[axis] = (ball.corners[i * 12 + corner + axis] - plateCentre[axis]) * pieceSize * radius;
                }
                for (int axis = 0; axis < 3; axis++) {
                    corners[corner + axis] = plateCentre[axis] * distance + rotation[axis * 3] * offset[0]
                            + rotation[axis * 3 + 1] * offset[1] + rotation[axis * 3 + 2] * offset[2];
                }
            }
            for (int axis = 0; axis < 3; axis++) {
                normal[axis] = rotation[axis * 3] * ball.pixelCentres[i * 3] + rotation[axis * 3 + 1] * ball.pixelCentres[i * 3 + 1]
                        + rotation[axis * 3 + 2] * ball.pixelCentres[i * 3 + 2];
            }
            boolean isInside = normal[0] * (originX + corners[0]) + normal[1] * (originY + corners[1])
                    + normal[2] * (originZ + corners[2]) > 0;
            int colour = getShardColour(dot(normal, lightDirection), isInside);
            if (ball.crackDistances[i] < glowWidth) {
                colour = getHotColour(ball.crackDistances[i] < glowWidth * 0.4, burstFrame);
            }
            drawSquare(corners, colour, 1);
        }
    }

    private static int getShardColour(double brightness, boolean isInside) {
        if (isInside) return SHARD_COLOURS[brightness < -0.5 ? 2 : 3];
        if (brightness > 0.7) return SHARD_COLOURS[0];
        return SHARD_COLOURS[brightness > 0.3 ? 1 : 2];
    }

    // The edges start off white hot and cool down after a few frames
    private static int getHotColour(boolean isAtEdge, double burstFrame) {
        int colour = 0;
        if (!isAtEdge) colour++;
        if (burstFrame >= 4) colour++;
        return HOT_COLOURS[colour];
    }

    private void drawSpike(double burstFrame, int i, double radius, int seed) {
        double age = burstFrame - (i % 3) * 2.2;
        double progress = age / 8;
        if (age < 0 || age >= 8) return;
        double angle = 2 * Math.PI * (i + 0.6 * hash(i, 21 + seed % 5)) / 9;
        double length = radius * (0.7 + 0.9 * hash(i, 23)) * Math.sin(Math.PI * Math.min(1, 0.3 + 0.8 * progress));
        drawRay(normalise(add(getPointOnCircle(right, up, angle, 1), mul(toCamera, 0.5 * (hash(i, 22) - 0.5)))),
                radius * (0.9 + 0.9 * progress), length * 1.15, 3, 0.4, SPIKE_COLOURS[i % 3], roundToQuarter(1.1 - progress));
    }

    private void drawSpiral(double burstFrame, int i, double radius) {
        Spiral spiral = SPIRALS[i];
        double age = burstFrame - spiral.startFrame;
        double lifetime = spiral.direction < 0 ? 37 : 29;
        double progress = age / lifetime;
        if (age < 0 || age >= lifetime) return;
        double growth = ModelParts.curve(progress, 0, 0.1, 0.11, 0.65, 0.19, 0.78, 0.45, 0.9, 1, 1) * spiral.size * 0.9;
        double height = 2.7 * radius * growth;
        double spiralRadius = 0.98 * radius * growth;
        double rise = radius * 0.25 * progress;
        double startAngle = spiral.direction * (0.17 * age) + spiral.startAngle;
        double totalAngle = 1.35 * 2 * Math.PI * spiral.direction;
        DoubleFunction<double[]> path = along -> {
            double distance = spiralRadius * (0.72 + 0.28 * Math.sin(Math.PI * along));
            return new double[]{Math.cos(startAngle + totalAngle * along) * distance, (along - 0.5) * height + rise,
                    Math.sin(startAngle + totalAngle * along) * distance};
        };
        Paint paint = (along, row) -> {
            double rowAlpha = 0.6;
            if (row < 2) rowAlpha = 1;
            else if (row < 4) rowAlpha = 0.85;
            double dimming = 1;
            if (burstFrame > 6 && burstFrame < 20) dimming = 0.6;
            double opacity = Math.min(1, (lifetime - age) / 9) * rowAlpha * dimming;
            return argb(row == 0 || age < 3 ? WHITE : getRainbowColour(1 - along), roundToQuarter(opacity));
        };
        drawRibbon(path, Math.hypot(totalAngle * spiralRadius, height), getRibbonWidth(5, radius),
                Math.max(0, (progress - 0.45) / 0.55), Math.min(1, 0.35 + age / 5), paint, 400 + i * 17);
    }

    private void drawCrumbs(double burstFrame, double radius, int seed) {
        for (int i = 0; i < 40; i++) {
            long id = seed * 50L + i;
            double lifetime = 14 + 12 * hash(id, 31);
            if (burstFrame >= lifetime) continue;
            double[] direction = getRandomDirection(id, 32);
            double[] a = normalise(cross(direction, new double[]{0.2, 1, 0.3}));
            double[] b = cross(direction, a);
            double distance = radius * (0.75 + (1.2 + 2.2 * hash(id, 34)) * (1 - Math.exp(-(burstFrame + 0.5) / 6)));
            int pixels = hash(id, 35) < 0.35 ? 2 : 1;
            double shrink = burstFrame > lifetime * 0.6 ? 0.6 : 1;
            double size = pixelSize * pixels * shrink;
            int stretch = i % 3 == 0 ? 2 : 1;
            int rgb;
            if (i % 5 == 0 && burstFrame < 9) rgb = HOT_COLOURS[1];
            else rgb = SHARD_COLOURS[i % 4];
            drawCard(mul(direction, distance), getPointOnCircle(a, direction, burstFrame * (0.2 + 0.3 * hash(id, 36)), 1), b, size,
                    size * stretch, rgb, 1);
        }
    }

    private void drawGlitter(double burstFrame, double radius, int seed) {
        for (int i = 0; i < 64; i++) {
            long id = 9000 + seed * 70L + i;
            double age = burstFrame - 9 * hash(id, 41);
            double lifetime = 16 + 18 * hash(id, 42);
            if (age < 0 || age >= lifetime || age > 4 && hash(id, 700 + (int) (burstFrame / 3)) < 0.25) continue;
            double[] pos = mul(getRandomDirection(id, 43), radius * (0.8 + (1 + 1.5 * hash(id, 45)) * (1 - Math.exp(-age / 8))));
            double size = pixelSize * (i % 6 == 0 ? 2 : 1);
            drawCard(pos, right, up, size, size, GLITTER_COLOURS[i % GLITTER_COLOURS.length], roundToQuarter((lifetime - age) / 7));
            if (i % 6 != 0) continue;
            for (int arm = 0; arm < 4; arm++) {
                double[] armAxis = arm < 2 ? right : up;
                double armLength = arm % 2 == 0 ? 1.5 * pixelSize : -1.5 * pixelSize;
                drawCard(add(pos, mul(armAxis, armLength)), right, up, pixelSize, pixelSize, GLITTER_COLOURS[i / 6 % 3],
                        roundToQuarter((lifetime - age) / 9));
            }
        }
    }

    void drawRing(double frame, double x, double y, double z, double[] toPokemon, int seed) {
        double age = frame - RING_FRAME;
        if (age < 0 || age >= 40) return;

        setOrigin(x, y, z, 0, PIXEL);
        drawHalo(ModelParts.curve(age, 0, 0.5, 3, 1.5, 20, 1.1, 34, 0.6) * (1 + 0.1 * Math.sin(age * 1.7)), 48,
                age < 6 ? 0xC8E0FF : 0xE070FF, 0.75 * Math.pow(Math.max(0, 1 - age / 34), 1.3));
        double[] direction = normalise(toPokemon);
        double[] a = normalise(cross(direction, new double[]{0, 1, 0.001}));
        double[] b = cross(a, direction);
        drawHoop(age / 9, a, b, 0.3, 0.8, 3, 0, age);
        drawHoop(age / 12, a, b, 0.25, 1.35, 2, 0.4, age);
        drawHoop((age - 2) / 14, a, b, 0.2, 1.0, 1, 0.7, age);
        double crossSize = ModelParts.curve(age, 0, 0.45, 3, 0.85, 6, 0.8, 17, 0);
        double rayLength = ModelParts.curve(age, 0, 0.3, 3, 1.6, 7, 1.4, 18, 0);
        for (int i = 0; i < 4; i++) {
            drawRay(getPointOnCircle(right, up, 0.35 + 0.02 * age + Math.PI / 4 + i * Math.PI / 2, 1), 0,
                    crossSize * (i % 2 == 0 ? 1.25 : 0.95), 7, 0, getRainbowColour(0.05 + 0.22 * i), roundToQuarter(1.3 - age / 17));
        }

        for (int i = 0; i < 4; i++) {
            int degrees = 118;
            double lengthShare = 0.7;
            if (i < 2) {
                degrees = 21;
                lengthShare = 1;
            }
            int maxWidth = age < 7 ? 3 : 1;
            int rgb = i % 2 == 0 ? 0xFFB0F0 : 0xA8E4FF;
            drawRay(getPointOnCircle(right, up, Math.toRadians(degrees) + 0.008 * age + i % 2 * Math.PI, 1), 0, rayLength * lengthShare,
                    maxWidth, 0, rgb, roundToQuarter(1.25 - age / 18));
        }

        if (age < 5) drawCard(new double[3], right, up, 5 * PIXEL, 5 * PIXEL, WHITE, 1);
        for (int i = 0; i < 4; i++) drawCurl(age - 2.5 * i, i, seed * 60L + i + 500);
        for (int i = 0; i < 46; i++) {
            long id = seed * 80L + i + 7000;
            double dustAge = age - 14 * hash(id, 1);
            double lifetime = 9 + 12 * hash(id, 2);
            if (dustAge < 0 || dustAge >= lifetime || dustAge > 3 && hash(id, 800 + (int) (age / 2)) < 0.3) continue;
            drawCard(mul(getRandomDirection(id, 3), 0.15 + (0.5 + 1.1 * hash(id, 5)) * (1 - Math.exp(-dustAge / 6))), right, up, pixelSize,
                    pixelSize, DUST_COLOURS[i % 4], roundToQuarter((lifetime - dustAge) / 5));
        }
    }

    private void drawCurl(double age, int i, long id) {
        double lifetime = 15;
        double progress = age / lifetime;
        double startAngle = 6.28 * hash(id, 3);
        if (age < 0 || age >= lifetime) return;
        double[] axis = getRandomDirection(id, 1);
        double[] a = normalise(cross(axis, new double[]{0.3, 0.2, 1}));
        double[] b = cross(axis, a);
        drawRibbon(along -> getPointOnCircle(a, b, startAngle + 3.4 * along, 0.25 + 0.55 * along), 1.9, 3, Math.max(0, 1.4 * progress - 0.4),
                Math.min(1, 0.35 + 1.1 * progress), (along, row) -> argb(row == 0 ? WHITE : getRainbowColour(along + 0.25 * i),
                roundToQuarter((lifetime - age) / 6)), (int) id);
    }

    private void drawHoop(double progress, double[] a, double[] b, double startRadius, double endRadius, int pixelsWide, double colourOffset,
            double age) {
        if (progress < 0 || progress >= 1) return;

        double radius = startRadius + (endRadius - startRadius) * (1 - Math.pow(1 - progress, 2.2));
        double width = Math.max(1, Math.round(pixelsWide * (1 - 0.6 * progress))) * pixelSize;
        int segments = Math.max(24, (int) Math.round(2 * Math.PI * radius / pixelSize / 2));
        double[] corners = new double[12];
        for (int i = 0; i < segments; i++) {
            if (hash(i / 3, 61 + pixelsWide) < (progress - 0.35) * 1.5) continue;
            for (int corner = 0; corner < 4; corner++) {
                double angle = 2 * Math.PI * (corner < 2 ? i : i + 1) / segments;
                double distance;
                if (corner == 0 || corner == 3) distance = radius - width / 2;
                else distance = radius + width / 2;
                for (int axis = 0; axis < 3; axis++) {
                    corners[corner * 3 + axis] = (a[axis] * Math.cos(angle) + b[axis] * Math.sin(angle)) * distance;
                }
            }
            drawSquare(corners, progress < 0.25 && pixelsWide > 2 ? WHITE
                    : getRainbowColour((double) i / segments * 2 + colourOffset + age * 0.02), roundToQuarter(1.2 - progress));
        }
    }

    private static final class Ball {
        static final int PLATE_COUNT = 15;
        static final double[][] PLATE_CENTRES = new double[PLATE_COUNT][];
        private static final Map<Integer, Ball> CACHE = new HashMap<>();

        static {
            for (int i = 0; i < PLATE_COUNT; i++) {
                double y = 1 - 2 * (i + 0.5) / PLATE_COUNT;
                double angle = i * 2.39996 + 0.5 * hash(i, 5);
                double c = Math.sqrt(1 - y * y);
                PLATE_CENTRES[i] = normalise(new double[]{c * Math.cos(angle) + 0.3 * (hash(i, 6) - 0.5), y + 0.3 * (hash(i, 7) - 0.5),
                        c * Math.sin(angle) + 0.3 * (hash(i, 8) - 0.5)});
            }
        }

        final int faceSize;
        final int pixelCount;
        final float[] pixelCentres;
        final float[] corners;
        final float[] crackDistances;
        final float[] randomness;
        final byte[] nearestPlates;

        static Ball forRadius(double radius, double pixelSize) {
            return CACHE.computeIfAbsent(Math.max(12, Math.min(44, 4 * (int) Math.round(Math.PI / 8 * radius / pixelSize))), Ball::new);
        }

        Ball(int faceSize) {
            this.faceSize = faceSize;
            pixelCount = 6 * faceSize * faceSize;
            pixelCentres = new float[pixelCount * 3];
            corners = new float[pixelCount * 12];
            crackDistances = new float[pixelCount];
            randomness = new float[pixelCount];
            nearestPlates = new byte[pixelCount];
            for (int i = 0; i < pixelCount; i++) {
                int face = i / faceSize / faceSize;
                int v = i / faceSize % faceSize, u = i % faceSize;
                for (int corner = 0; corner < 4; corner++) {
                    int cornerU = 0;
                    if (corner == 1 || corner == 2) cornerU = 1;
                    int cornerV = corner >= 2 ? 1 : 0;
                    store(corners, i * 12 + corner * 3, getPointOnBall(face, u + cornerU, v + cornerV));
                }
                double[] centre = getPointOnBall(face, u + 0.5, v + 0.5);
                store(pixelCentres, i * 3, centre);
                double[] warped = normalise(new double[]{centre[0] + 0.05 * Math.sin(9 * centre[1] + 4 * centre[2]),
                        centre[1] + 0.05 * Math.sin(8 * centre[2] + 5 * centre[0]),
                        centre[2] + 0.05 * Math.sin(10 * centre[0] + 3 * centre[1])});
                double nearest = -2, secondNearest = -2;
                for (int plate = 0; plate < PLATE_COUNT; plate++) {
                    double closeness = dot(warped, PLATE_CENTRES[plate]);
                    if (closeness > nearest) {
                        secondNearest = nearest;
                        nearest = closeness;
                        nearestPlates[i] = (byte) plate;
                    } else if (closeness > secondNearest) secondNearest = closeness;
                }
                crackDistances[i] = (float) (Math.acos(Math.max(-1, secondNearest)) - Math.acos(Math.min(1, nearest)));
                randomness[i] = (float) hash(i, 71);
            }
        }

        private double[] getPointOnBall(int face, double u, double v) {
            double a = Math.tan((u / faceSize - 0.5) * Math.PI / 2);
            double b = Math.tan((v / faceSize - 0.5) * Math.PI / 2);
            double s = face % 2 == 0 ? 1 : -1;
            double[] point;
            if (face < 2) point = new double[]{s, b, a};
            else if (face < 4) point = new double[]{a, s, b};
            else point = new double[]{a, b, s};
            return normalise(point);
        }

        private static void store(float[] target, int i, double[] point) {
            for (int k = 0; k < 3; k++) target[i + k] = (float) point[k];
        }

        double getSwirl(int i, double time) {
            double x = pixelCentres[i * 3], y = pixelCentres[i * 3 + 1], z = pixelCentres[i * 3 + 2];
            double a = Math.sin(3.1 * x + 1.7 * Math.sin(2.9 * y + 1.3 * time) + 1.9 * z);
            double b = Math.sin(3.7 * z - 2.2 * Math.sin(2.3 * x - time) + 2.6 * y + 0.8 * time);
            return 0.5 + 0.5 * Math.sin(1.9 * a + 1.6 * b + 1.2 * y);
        }
    }

    private int getRibbonWidth(int maxWidth, double radius) {
        return Math.max(2, Math.min(maxWidth, (int) Math.round(maxWidth * radius / pixelSize / 22)));
    }

    private void drawRibbon(DoubleFunction<double[]> path, double length, int maxWidth, double tail, double head, Paint paint, int seed) {
        drawRibbon(path, Math.max(4, (int) Math.round(length / pixelSize / 2)), tail, head,
                (direction, pos) -> normalise(cross(direction, pos)),
                (i, alongShown) -> maxWidth * Math.min(1, Math.min(alongShown * 2.2, (1 - alongShown) * 5) + 0.15)
                + (hash(i / 2 + seed * 13L, 81) - 0.5) * 1.6,
                (square, along, alongShown, row) -> {
                    int colour = paint.getColour(along, row);
                    drawSquare(square, colour & 0xFFFFFF, (colour >>> 24) / 255.0);
                });
    }

    private void drawRay(double[] direction, double from, double length, int maxWidth, double widestAt, int rgb, double a) {
        if (length < pixelSize || a <= 0) return;

        double[] side = normalise(cross(direction, add(new double[]{originX, originY, originZ}, mul(direction, from))));
        int segments = Math.max(1, (int) Math.round(length / pixelSize / 2));
        double segmentLength = length / segments;
        for (int i = 0, start = 0, lastWidth = 0; i <= segments; i++) {
            double along = (i + 0.5) / segments;
            double taper = along < widestAt ? along / widestAt : (1 - along) / (1 - widestAt);
            int width = 0;
            if (i != segments) {
                width = 1 + 2 * (int) Math.round((maxWidth - 1) / 2.0 * Math.pow(taper, widestAt > 0 ? 0.9 : 2.2));
            }
            if (width == lastWidth) continue;
            double[] pos = mul(direction, from + (start + i) / 2.0 * segmentLength);
            double height = (i - start) * segmentLength;
            if (lastWidth > 0) {
                drawCard(pos, side, direction, Math.max(pixelSize, (lastWidth - 2) * pixelSize), height, lastWidth == 1 ? rgb : WHITE, a);
            }
            if (lastWidth > 1) {
                for (int edge = -1; edge <= 1; edge += 2) {
                    drawCard(add(pos, mul(side, edge * (lastWidth - 1) / 2.0 * pixelSize)), side, direction, pixelSize, height, rgb, a);
                }
            }
            start = i;
            lastWidth = width;
        }
    }

    private static int getRainbowColour(double position) {
        return RAINBOW[Math.min(RAINBOW.length - 1, (int) ((position - Math.floor(position)) * RAINBOW.length))];
    }

    private static double[] getPointOnCircle(double[] a, double[] b, double angle, double distance) {
        return add(mul(a, Math.cos(angle) * distance), mul(b, Math.sin(angle) * distance));
    }

    private static double[] getRandomDirection(long id, int salt) {
        double y = 2 * hash(id, salt) - 1;
        double c = Math.sqrt(1 - y * y);
        double angle = 2 * Math.PI * hash(id, salt + 1);
        return new double[]{c * Math.cos(angle), y, c * Math.sin(angle)};
    }

    private static double[] createRotation(double[] a, double angle) {
        double cos = Math.cos(angle);
        double sin = Math.sin(angle);
        double d = 1 - cos;
        return new double[]{cos + a[0] * a[0] * d, a[0] * a[1] * d - a[2] * sin, a[0] * a[2] * d + a[1] * sin, a[1] * a[0] * d + a[2] * sin,
                cos + a[1] * a[1] * d, a[1] * a[2] * d - a[0] * sin, a[2] * a[0] * d - a[1] * sin, a[2] * a[1] * d + a[0] * sin,
                cos + a[2] * a[2] * d};
    }
}
