package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.megafight.GuardPen.*;

final class ObstacleFx {
    private static final double RISE_SECONDS = 0.15;
    private static final double OPEN_SECONDS = 0.25;
    static final double BREAK_SECONDS = 1.2;
    private static final int DEEP_ICE = 0xA8CCF0;
    private static final int ICE = 0xF4FAFF;

    private static final int BURNT_ROCK = 0x6E809C;
    private static final int SEAM = 0xFFB070;
    private static final int EMBER = 0xFF7C3C;
    private static final double THROW_HEIGHT = 3.4;
    private static final double CRUST_THICKNESS = 0.015;

    private static final int LIGHT_PANE = 0x7DC7FF;
    private static final int LIGHT_FRAME = 0x77D2FF;
    private static final int LIGHT_DEEP = 0xF58AFF;

    private static final int REFLECT_PANE = 0xFF7699;
    private static final int REFLECT_FRAME = 0xFF9CBF;
    private static final int REFLECT_DEEP = 0xFFA36A;

    private static final int LIT = 0xFFE4FF;
    private static final int LIT_RING = 0xFF45FF;
    private static final int LIT_DEEP = 0xA000FF;
    private static final double PIXEL = 2 * TEXEL;

    private ObstacleFx() {}

    static void drawIcicle(GuardPen pen, Vec3 pos, int id, double age) {
        double growth = clamp01(age / RISE_SECONDS);
        double sunkBy = ObstacleShape.ICICLE_HEIGHT * (1 - smooth(growth));
        pen.startFrom(pos).onFloor(0).drawQuarters("moves_ice", "frost", 2.8 * Math.max(0.3, growth), 0, WHITE, 0.75);
        int i = 0;
        for (ObstacleShape.Part box : ObstacleShape.createIcicle(id)) {
            double bottom = Math.max(0, box.bottom() - sunkBy), top = box.top() - sunkBy;
            if (top - bottom > 0.05) {
                pen.at(box.x(), (bottom + top) / 2, box.z()).drawBox("moves_acts", "rock.ice", box.halfX(), (top - bottom) / 2, box.halfZ(),
                        0, 0, id * 32L + i, mixRgb(DEEP_ICE, ICE, clamp01((box.bottom() + box.top()) / 7 + 0.35 * hash(id, i))));
            }
            i++;
        }

        for (int k = 0; k < 7; k++) {
            pen.around(TAU * (k + 0.6 * hash(id, 40 + k)) / 7, 1.5, 0)
                    .drawUpright("moves_ice", "spire.ice", (0.8 + 0.8 * hash(id, 50 + k)) * growth, k);
        }
        if (age < 0.7) drawBurst(pen, 0, id, age, 1.5, 0.6);
        double sparkle = getLoopProgress(age, 1.25, hash(id, 3));
        long sparkleSeed = id + getLoopCount(age, 1.25, hash(id, 3));
        if (sparkle < 0.4) {
            pen.at(1.4 * (hash(sparkleSeed, 4) - 0.5), 1.5 + 3 * hash(sparkleSeed, 5), 1.4 * (hash(sparkleSeed, 6) - 0.5))
                    .drawSprite("moves_ice", "star", 0.9 * Math.sin(Math.PI * sparkle / 0.4), 0, 0, WHITE, 1, true);
        }
    }

    static void drawBrokenIcicle(GuardPen pen, Vec3 pos, int id, double age) {
        if (age > BREAK_SECONDS) return;
        pen.startFrom(pos);
        for (int k = 0; k < 16; k++) {
            double angle = TAU * hash(id, 60 + k);
            double height = getFallHeight(0.3 + 5.2 * k / 16.0, 1.5, age);
            double size = (0.58 - 0.025 * k) * (1 - 0.6 * age / BREAK_SECONDS);
            if (height > 0.05) {
                pen.around(angle, 0.3 + age * (1 + 1.6 * hash(id, 70 + k)), height).drawBox("moves_acts", "rock.ice", size * 0.8, size * 1.5,
                        size * 0.7, angle + 3 * age, 4 * age * (hash(id, 80 + k) - 0.5), id * 32L + k, ICE);
            }
        }
        for (int k = 0; k < 4; k++) drawBurst(pen, 1.3 * k, id + 90 + k, age, 1.4 - 0.3 * k, k == 0 ? 0.9 : 0);
    }

    private static void drawBurst(GuardPen pen, double baseHeight, int id, double age, double radius, double mistSeconds) {
        for (int k = 0; k < 9; k++) {
            double height = getFallHeight(0.5, 3 + 2 * hash(id, 120 + k), age);
            if (height > 0 && age < Math.max(0.9, mistSeconds + 0.3)) {
                String sheet = "moves_ice";
                String name = "chip.ice";
                double size = 0.4;
                if (k % 3 == 0) {
                    sheet = "moves_acts";
                    name = "shard.ice";
                    size = 0.8;
                }
                pen.around(TAU * (k + hash(id, 100 + k)) / 9, radius * 0.8 + age * (2 + 2.5 * hash(id, 110 + k)), baseHeight + height)
                        .drawSprite(sheet, name, size, (int) (age * 16) + k, k, 1);
            }
        }

        if (age >= mistSeconds) return;
        for (int k = 0; k < 5; k++) {
            double mistProgress = age / mistSeconds;
            pen.around(TAU * (k + hash(id, 130)) / 5, radius + mistProgress, baseHeight + 0.4 + 0.3 * mistProgress)
                    .drawSprite("moves_ice", "mist.ice", 1.5, 4 * k, (int) (mistProgress * 6), 0.75);
        }
    }

    private static double getFallHeight(double startHeight, double upSpeed, double age) {
        return startHeight + upSpeed * age - 10 * age * age;
    }

    static void drawRock(GuardPen pen, Vec3 pos, int id, double age, double t) {
        pen.startFrom(pos);
        drawBoulder(pen, 0, ObstacleShape.ROCK_HEIGHT / 2, 0, 1, 0, 0, id, t);
        pen.onFloor(0).drawFlat("moves_shared2", "shade", 4, id, 0, 0.75);
        for (int k = 0; k < 4; k++) {
            double delay = k / 4.0 + hash(id, 5);
            double emberProgress = getLoopProgress(t * 0.7, 1, delay);
            pen.around(TAU * hash(id, getLoopCount(t * 0.7, 1, delay) * 4 + k), 1.5, 1 + 2.4 * emberProgress)
                    .drawSprite("moves", "ember", 0.45, 0, (int) (emberProgress * 16), emberProgress > 0.7 ? 0.5 : 1);
        }
        drawDust(pen, id, age, 1);
    }

    static void drawThrownRock(GuardPen pen, Vec3 from, Vec3 pos, double progress, int id, double t) {
        progress = clamp01(progress);
        double size = 0.4 + 0.6 * smooth(progress / 0.4);
        double middleHeight = size * ObstacleShape.ROCK_HEIGHT / 2;
        double spin = Math.PI * 3 * (1 - progress);
        Vec3 path = pos.subtract(from);
        pen.startFrom(from);
        drawBoulder(pen, path.x * progress, path.y * progress + 4 * THROW_HEIGHT * progress * (1 - progress) + middleHeight,
                path.z * progress, size, spin * 0.4, spin, id, t);
        for (int i = 1; i <= 5; i++) {
            double pastProgress = progress - 0.035 * i;
            double height = path.y * pastProgress + 4 * THROW_HEIGHT * pastProgress * (1 - pastProgress) + middleHeight;
            if (pastProgress < 0) break;
            pen.at(path.x * pastProgress, height, path.z * pastProgress).drawSprite("moves_beams", "smoke.burn", 1.7, 5 * i, i, 0.75);
            pen.at(path.x * pastProgress + hash(id, i) - 0.5, height + hash(id, i + 9) - 0.5, path.z * pastProgress)
                    .drawSprite("moves", "ember", 0.5, 0, i * 3, 1);
        }

        double shadowStrength = clamp01((progress - 0.35) / 0.65);
        if (shadowStrength > 0) {
            pen.startFrom(pos).onFloor(0).drawFlat("moves_shared2", "shade", 1.5 + 2.5 * shadowStrength, id, 0,
                    0.25 + 0.5 * shadowStrength);
        }
    }

    private static void drawBoulder(GuardPen pen, double x, double y, double z, double size, double yaw, double lean, int id, double t) {
        double cosYaw = Math.cos(yaw), sinYaw = Math.sin(yaw);
        double cosLean = Math.cos(lean), sinLean = Math.sin(lean);
        int crackColour = mixRgb(SEAM, WHITE, Math.round((0.5 + 0.5 * Math.sin(t * 3 + id)) * 3) / 3.0);
        int i = 0;
        for (ObstacleShape.Part box : ObstacleShape.createRock(id)) {
            double localX = box.x() * size;
            double localY = ((box.bottom() + box.top()) / 2 - ObstacleShape.ROCK_HEIGHT / 2) * size;
            double localZ = box.z() * size;
            pen.at(x + cosYaw * cosLean * localX - cosYaw * sinLean * localY - sinYaw * localZ, y + sinLean * localX + cosLean * localY,
                    z + sinYaw * cosLean * localX - sinYaw * sinLean * localY + cosYaw * localZ);
            double halfX = box.halfX() * size, halfY = (box.top() - box.bottom()) / 2 * size, halfZ = box.halfZ() * size;
            pen.drawBox("moves_shared2", "rock", halfX, halfY, halfZ, yaw, lean, id * 16L + i, BURNT_ROCK);
            pen.drawBox("moves_acts", "crust.magma", halfX + CRUST_THICKNESS, halfY + CRUST_THICKNESS, halfZ + CRUST_THICKNESS, yaw, lean,
                    id * 16L + i++ + 77, crackColour);
        }
    }

    static void drawBrokenRock(GuardPen pen, Vec3 pos, int id, double age, boolean blown) {
        if (age > BREAK_SECONDS) return;

        double force = blown ? 2.4 : 1;
        pen.startFrom(pos);
        for (int k = 0; k < 10; k++) {
            double angle = TAU * (k + hash(id, 20 + k)) / 10;
            double size = (0.3 + 0.28 * hash(id, 60 + k)) * (1 - 0.5 * age / BREAK_SECONDS);
            double height = getFallHeight(0.4 + 2.2 * hash(id, 40 + k), force * (2 + 2 * hash(id, 50 + k)), age);
            if (height < 0.05) continue;
            double lean = 7 * age * (hash(id, 70 + k) - 0.5);
            pen.around(angle, 0.7 + age * force * (1.4 + 2 * hash(id, 30 + k)), height);
            pen.drawBox("moves_shared2", "rock", size, size * 0.9, size, angle + 4 * age, lean, id * 16L + k, BURNT_ROCK);
            if (k % 2 == 0) {
                pen.drawBox("moves_acts", "crust.magma", size + CRUST_THICKNESS, size * 0.9 + CRUST_THICKNESS, size + CRUST_THICKNESS,
                        angle + 4 * age, lean, id * 16L + k, WHITE);
            }
        }

        for (int k = 0; k < 12; k++) {
            double height = getFallHeight(1.4, force * (2.5 + 2 * hash(id, 100 + k)), age);
            if (height > 0) {
                pen.around(TAU * hash(id, 80 + k), 0.8 + age * force * (2 + 2.5 * hash(id, 90 + k)), height)
                        .drawSprite("moves_shared2", "rock.hot", 0.6, 0, (int) (age * 12) + k, 1);
            }
        }
        drawDust(pen, id, age, force);
    }

    private static void drawDust(GuardPen pen, int id, double age, double force) {
        double progress = age / 0.6;
        if (progress >= 1) return;
        for (int k = 0; k < 9; k++) {
            pen.around(TAU * (k + hash(id, 110 + k)) / 9, 1.4 + force * 1.2 * smooth(progress), 0.5 + 0.5 * progress)
                    .drawSprite("moves_beams", "smoke.burn", 1.6, 3 * k, (int) (progress * 6), 0.75);
        }
        pen.up(1).drawGlow("glow", 4.5, EMBER, 0.5 * (1 - progress));
    }

    record Wall(Vec3 centre, double alongX, double alongZ, double halfLength, double height, boolean isReflect, boolean hasLitPane) {
        int getColumns() { return ObstacleShape.getPaneColumns(2 * halfLength); }
        int getRows() { return ObstacleShape.getPaneRows(height); }
        int getPaneColour() {
            return isReflect ? REFLECT_PANE : LIGHT_PANE;
        }
        int getFrameColour() {
            return isReflect ? REFLECT_FRAME : LIGHT_FRAME;
        }
        boolean isLit(int column, int row) { return hasLitPane && column == getColumns() / 2 && row == 0; }
    }

    static void drawWall(GuardPen pen, Wall wall, double wear, double sinceHit, double age, double t) {
        double openAmount = smooth(age / OPEN_SECONDS);
        double height = wall.height;
        double alongX = wall.alongX, alongZ = wall.alongZ;
        double halfThickness = ObstacleShape.WALL_HALF_THICKNESS;
        int nearSide = pen.startFrom(wall.centre).isCameraAhead(-alongZ, alongX) ? 1 : -1;
        drawWallSide(pen, wall, -nearSide, false, openAmount, wear, sinceHit, t);
        drawWallSide(pen, wall, nearSide, true, openAmount, wear, sinceHit, t);
        if (openAmount >= 1) {
            for (int end = -1; end <= 1; end += 2) {
                double endX = alongX * wall.halfLength * end, endZ = alongZ * wall.halfLength * end;
                pen.drawPanel(endX + alongZ * halfThickness, endZ - alongX * halfThickness, endX - alongZ * halfThickness,
                        endZ + alongX * halfThickness, 0, height, wall.getFrameColour(), 0.5);
            }
        }

        for (int k = 0; k < 7; k++) {
            double sparkleProgress = getLoopProgress(t * 0.5, 1, hash(k, 7));
            long sparkleSeed = getLoopCount(t * 0.5, 1, hash(k, 7));
            pen.along(alongX, alongZ, 2 * wall.halfLength * (hash(k, sparkleSeed) - 0.5), 0,
                    height * openAmount * (0.15 + 0.7 * hash(k + 9L, sparkleSeed) + 0.15 * sparkleProgress))
                    .drawGlow("star", 0.8 * Math.sin(Math.PI * sparkleProgress), wall.getFrameColour(), 1);
        }
    }

    private static void drawWallSide(GuardPen pen, Wall wall, int side, boolean isNear, double openAmount, double wear, double sinceHit,
            double t) {
        int columns = wall.getColumns();
        int rows = wall.getRows();
        int frame = wall.getFrameColour();
        int pale = mixRgb(frame, WHITE, 0.65);
        double paneWidth = 2 * wall.halfLength / columns, paneHeight = wall.height / rows;
        double inset = 2 * PIXEL;
        double gleamClock = t / 0.16 - (wall.isReflect ? 3 : 0);
        for (int column = 0; column < columns; column++) {
            for (int row = 0; row < rows; row++) {
                double shownHeight = Math.min(paneHeight, wall.height * openAmount - row * paneHeight);
                if (shownHeight < 4 * PIXEL) continue;
                boolean isLit = wall.isLit(column, row);
                double start = -wall.halfLength + column * paneWidth;
                double bottom = row * paneHeight;
                Pane pane = new Pane(pen, wall, side, start + inset, start + paneWidth - inset, bottom + inset,
                        bottom + shownHeight - inset);
                int colour = isLit ? LIT : wall.getPaneColour();
                double glow = isLit ? 0.5 : 0.25;
                double nearGlow = isNear ? 0.25 : 0;
                pane.fill(0, colour, glow + nearGlow);
                pane.drawFrame(-inset, -inset, 0, pale, isNear ? 0.75 : 0.5);
                int frameColour = isLit ? LIT_RING : frame;
                double alpha = isNear ? 1 : 0.5;
                pane.drawFrame(-PIXEL, -PIXEL, 0, frameColour, alpha);
                if (!isNear) continue;
                if (isLit) {
                    pane.drawPulses(t);
                    if (sinceHit < 0.2) pane.fill(3, WHITE, 0.75);
                    pane.drawCracks(wear);
                    continue;
                }
                for (int k = 0; k < 2; k++) {
                    int ringColour = wall.isReflect ? REFLECT_DEEP : LIGHT_DEEP;
                    double ringAlpha = k == 0 ? 0.5 : 0.25;
                    pane.drawFrame(k * PIXEL, k * PIXEL, 0.5, ringColour, ringAlpha);
                }
                double gleamTime = (gleamClock - (column + row * 2 + side)) % 24;
                if (gleamTime < 0) gleamTime += 24;
                if (gleamTime < 6) pane.drawGleam(gleamTime / 6);
            }
        }
    }

    private record Pane(GuardPen pen, Wall wall, int side, double start, double end, double bottom, double top) {
        void fill(double lift, int colour, double alpha) {
            fill(start, end, bottom, top, lift, colour, alpha);
        }

        void fill(double start, double end, double bottom, double top, double lift, int colour, double alpha) {
            if (end - start < PIXEL / 2 || top - bottom < PIXEL / 2) return;
            double outwards = side * (ObstacleShape.WALL_HALF_THICKNESS + 0.012 * lift);
            double offsetX = -wall.alongZ * outwards, offsetZ = wall.alongX * outwards;
            pen.drawPanel(offsetX + wall.alongX * start, offsetZ + wall.alongZ * start, offsetX + wall.alongX * end,
                    offsetZ + wall.alongZ * end, bottom, top - bottom, colour, alpha);
        }

        void drawFrame(double insetAlong, double insetUp, double lift, int colour, double alpha) {
            double start = this.start + insetAlong, end = this.end - insetAlong;
            double bottom = this.bottom + insetUp, top = this.top - insetUp;
            if (end - start < 2 * PIXEL || top - bottom < 2 * PIXEL) return;
            fill(start, end, bottom, bottom + PIXEL, lift, colour, alpha);
            fill(start, end, top - PIXEL, top, lift, colour, alpha);
            fill(start, start + PIXEL, bottom + PIXEL, top - PIXEL, lift, colour, alpha);
            fill(end - PIXEL, end, bottom + PIXEL, top - PIXEL, lift, colour, alpha);
        }

        void drawPulses(double t) {
            double halfWidth = (end - start) / 2 - 2 * PIXEL, halfHeight = (top - bottom) / 2 - 2 * PIXEL;
            for (int k = 0; k < 3; k++) {
                double insetAlong = Math.round(getLoopProgress(t * 0.9, 1, k / 3.0) * halfWidth / PIXEL) * PIXEL;
                double insetUp = Math.round(insetAlong * Math.min(1, halfHeight / Math.max(PIXEL, halfWidth)) / PIXEL) * PIXEL;
                drawFrame(PIXEL + insetAlong, PIXEL + insetUp, 1, k == 0 ? LIT_DEEP : LIT_RING, 0.75);
            }
        }

        void drawGleam(double progress) {
            double startOffset = start - (top - bottom) + progress * (end - start + top - bottom);
            for (double y = bottom; y < top - PIXEL / 2; y += PIXEL) {
                double x = Math.round((startOffset + y - bottom) / PIXEL) * PIXEL;
                fill(Math.max(start, x), Math.min(end, x + 4 * PIXEL), y, y + PIXEL, 2, WHITE, 0.75);
                fill(Math.max(start, x - 2 * PIXEL), Math.min(end, x - PIXEL), y, y + PIXEL, 2, WHITE, 0.75);
            }
        }

        void drawCracks(double wear) {
            double middle = (start + end) / 2;
            double middleHeight = (bottom + top) / 2;
            if (wear > 0) {
                for (int k = 0; k < 5; k++) {
                    double angle = TAU * (k + 0.4 * hash(k, 1)) / 9;
                    double along = 0;
                    double upwards = 0;
                    int length = (int) Math.round(wear * (12 + 10 * hash(k, 2)));
                    for (int i = 0; i < length; i++) {
                        if (i % 3 == 2) angle += (i % 2 == 0 ? 0.9 : -0.9) * hash(k, 10 + i);
                        along += Math.cos(angle) * PIXEL;
                        upwards += Math.sin(angle) * PIXEL;
                        if (Math.abs(along) > (end - start) / 2 - PIXEL || Math.abs(upwards) > (top - bottom) / 2 - PIXEL) break;
                        double pixelX = middle + Math.round(along / PIXEL) * PIXEL;
                        double pixelY = middleHeight + Math.round(upwards / PIXEL) * PIXEL;
                        fill(pixelX - PIXEL / 2, pixelX + PIXEL / 2, pixelY - PIXEL / 2, pixelY + PIXEL / 2, 2, LIT_DEEP, 1);
                    }
                }
            }
        }
    }

    static void drawBrokenWall(GuardPen pen, Wall wall, double age) {
        if (age > BREAK_SECONDS) return;

        double paneWidth = 2 * wall.halfLength / wall.getColumns();
        double paneHeight = wall.height / wall.getRows();
        double alpha = age < 0.6 ? 0.75 : 0.375;
        pen.startFrom(wall.centre);
        for (int column = 0; column < wall.getColumns(); column++) {
            for (int row = 0; row < wall.getRows(); row++) {
                int frame = LIT_RING;
                int pane = LIT;
                if (!wall.isLit(column, row)) {
                    frame = wall.getFrameColour();
                    pane = wall.getPaneColour();
                }
                double paneMiddle = -wall.halfLength + (column + 0.5) * paneWidth;
                double paneHeightMiddle = (row + 0.5) * paneHeight;
                for (int k = 0; k < 9; k++) {
                    long seed = column * 97L + row * 31L + k * 7L;
                    double along = paneMiddle + (k % 3 - 1) * paneWidth / 3 + 0.4 * (hash(seed, 1) - 0.5);
                    double outwards = age * 3 * (hash(seed, 2) - 0.5);
                    double angle = 6 * age * (hash(seed, 3) - 0.5) + Math.atan2(wall.alongZ, wall.alongX);
                    double height = getFallHeight(paneHeightMiddle + (k / 3 - 1) * paneHeight / 3, 2.5 * hash(seed, 4), age);
                    double size = Math.round((0.3 + 0.35 * hash(seed, 5)) / PIXEL) * PIXEL;
                    if (height < 0.1) continue;
                    double shardX = wall.alongX * along - wall.alongZ * outwards;
                    double shardZ = wall.alongZ * along + wall.alongX * outwards;
                    drawShard(pen, shardX, shardZ, height, angle, size, k % 4 == 0 ? WHITE : frame, alpha);
                    if (size > 2 * PIXEL) drawShard(pen, shardX, shardZ, height, angle, size - PIXEL, pane, alpha);
                }
                if (age < 0.35) {
                    pen.along(wall.alongX, wall.alongZ, paneMiddle, 0, paneHeightMiddle)
                            .drawGlow("star", 2 * Math.sin(Math.PI * age / 0.35), frame, 1);
                }
            }
        }
    }

    private static void drawShard(GuardPen pen, double x, double z, double height, double angle, double halfSize, int colour,
            double alpha) {
        double dx = Math.cos(angle) * halfSize, dz = Math.sin(angle) * halfSize;
        pen.drawPanel(x - dx, z - dz, x + dx, z + dz, height - halfSize, 2 * halfSize, colour, alpha);
    }
}
