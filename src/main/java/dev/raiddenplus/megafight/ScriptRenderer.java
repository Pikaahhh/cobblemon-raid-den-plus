package dev.raiddenplus.megafight;

import dev.raiddenplus.maxmove.MaxMoveFx.Body;

import java.util.Arrays;

import static dev.raiddenplus.maxmove.MaxMoveFx.FADE_LENGTH;
import static dev.raiddenplus.maxmove.MaxMoveFx.HIDDEN_DISTANCE;
import static dev.raiddenplus.maxmove.MaxMoveFx.clamp01;
import static dev.raiddenplus.maxmove.MaxMoveFx.mixRgb;
import static dev.raiddenplus.maxmove.MaxMoveFx.smooth;
import static dev.raiddenplus.maxmove.MaxMoveFx.toQuarters;
import static dev.raiddenplus.megafight.FxScript.*;
import static dev.raiddenplus.megafight.FxScripts.*;
import static dev.raiddenplus.megafight.PieceQuads.*;

final class ScriptRenderer {
    static final int STAND_CROSSED = 2;
    static final int STAND_OWN_WAY = 3;
    private static final double MAX_GLOW_SIZE = 0.25;
    private static final double MAX_FIT_SIZE = 0.75;
    private static final double CREST_FADE_DISTANCE = 1.6;
    static final double PASS_FADE_DISTANCE = 3.5;

    private static final double BOMB_LEAD_SECONDS = 0.18;
    private static final double BOMB_SHRINK_SECONDS = 0.1;
    private static final double CLEAR_VIEW_SIZE = 0.45;
    private static final double CLEAR_DISTANCE = 7.5;
    private static final double CLEAR_FADE_DISTANCE = 2.5;

    private static final double VIEW_FOLLOW_SECONDS = 0.12;
    private static final double WIDE_TUBE_SIZE = 6;
    static final double TURN_STEP = Math.PI / 8;
    static final double[] COS4 = {1, 0, -1, 0};
    static final double[] COS16 = new double[16];

    static final MutableVec side = new MutableVec();
    static final MutableVec top = new MutableVec();
    static final MutableVec face = new MutableVec();
    // Shared by everything in here so they're only good until the next thing that uses them
    static final MutableVec centre = new MutableVec();
    static final MutableVec to = new MutableVec();
    static final MutableVec out = new MutableVec();
    static final MutableVec scratch = new MutableVec();
    static final MutableVec start = new MutableVec();
    static final MutableVec lane = new MutableVec();
    static final MutableVec edge = new MutableVec();
    static final MutableVec[] EDGE_A = newVectors(2);
    static final MutableVec[] EDGE_B = newVectors(2);

    static int mirrorAcross = 1;
    static int mirrorFace = 1;
    static double pieceWidth;
    static double pieceHeight;

    private record ModelKey(HandFx.Use use, Layer layer, int i) {}

    static {
        for (int i = 0; i < 16; i++) COS16[i] = Math.cos(i * TURN_STEP);
    }

    private ScriptRenderer() {}

    static MutableVec[] newVectors(int count) {
        MutableVec[] vectors = new MutableVec[count];
        Arrays.setAll(vectors, i -> new MutableVec());
        return vectors;
    }

    private static double getPixelSize(Layer layer) {
        if (layer.picture == null) return TEXEL;

        if (layer.drawStyle == TUBE || layer.drawStyle == WAKE) {
            if (fullScale > BIG_SCALE && !layer.hasFinePixels || !layer.keepsSmallPixels
                    && layer.width * layer.widestScale * fullScale * getGirthScale(layer) > WIDE_TUBE_SIZE) {
                return 2 * TEXEL;
            }
            return TEXEL;
        }

        double bossScale = 1;
        if (use.isBoss) bossScale = layer.bossScale;
        double quadScale = layer.drawStyle == QUAD ? 0.5 : 1;
        double largest = layer.largestSize * fullScale * getGirthScale(layer) * bossScale * quadScale;
        double pixelSize = TEXEL / layer.pixelDensity;
        if (fullScale > BIG_SCALE && !layer.hasFinePixels || layer.drawStyle != BEAM && layer.drawStyle != BAND
                && largest / pixelSize > layer.picture.largestSize * 1.2) {
            return 2 * pixelSize;
        }
        return pixelSize;
    }

    static double getGirthScale(Layer layer) {
        if (layer.growsWithBody || layer.drawStyle == BAND || layer.drawStyle == QUAD || layer.drawStyle == FLAT
                || layer.drawStyle == TUBE) {
            return girth;
        }
        return 1;
    }

    // Draws one piece of an effect. progress is 0 to 1 over its life and fade is how much of it is left
    static void drawPiece(FxScript fx, Layer layer, int i, double age, double progress, double life, double fade, HandFx.Shot shot) {
        if (layer.showsOnlyFromBelow && eye.y >= piecePos.y) return;

        isSolid = layer.isSolid;
        double dx = piecePos.x - eye.x, dy = piecePos.y - eye.y, dz = piecePos.z - eye.z;
        if (layer.showsOnlyFromInside && !isOnFarSide(dx, dz)) return;
        double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double remaining = 1;
        if (layer.fadeSeconds > 0 && !layer.staysUntilEnd && age > life) {
            remaining = clamp01(1 - (age - life) / layer.fadeSeconds);
        }
        double alpha = fade * chargeFade * closingFade * (layer.alphaKeys == null ? 1 : keyframeValue(layer.alphaKeys, progress, 1));
        if (layer.drawStyle != BOULDER && layer.drawStyle != SPIKE) alpha *= remaining;
        alpha = toQuarters(alpha * getNearbyOpacity(layer, dx, dz, distance) - 0.02);
        if (alpha <= 0) return;

        double pixelSize = getPixelSize(layer);
        double rise = sizePiece(fx, layer, i, progress, remaining, pixelSize);
        if (pieceWidth <= 0.01 || pieceHeight <= 0.01 || rise <= 0.01) return;
        if (layer.drawStyle == MODEL) {
            if (modelDrawer != null && alpha >= 0.5) drawModel(layer, i, age);
            return;
        }
        alpha = keepViewClear(layer, i, alpha, distance);
        if (alpha <= 0) return;
        dx = piecePos.x - eye.x;
        dy = piecePos.y - eye.y;
        dz = piecePos.z - eye.z;
        if (layer.avoidsFlicker) piecePos.add(out.set(dx, dy, dz), -(0.02 * (i % 16) / distance));

        int tint = layer.colours[layer.colours.length == 1 ? 0 : (int) (random(layer, i, 10) * layer.colours.length)];
        if (tint < 0) tint = getTypeColour(tint);
        int argb = (int) Math.round(255 * alpha) << 24 | tint & 0xFFFFFF;
        Piece picture = layer.picture;
        double largest = Math.max(pieceWidth, pieceHeight);
        double frameRandom = random(layer, i, 9);
        int frame = pickFrame(layer, age, progress, frameRandom);
        double angle = layer.maxStartTurn * (random(layer, i, 11) * 2 - 1)
                + layer.spinSpeed * age * (!layer.spinsOneWay && random(layer, i, 12) < 0.5 ? -1 : 1);
        switch (layer.drawStyle) {
            case SPRITE -> SpritePieces.drawSprite(layer, picture, i, frame, largest, pixelSize,
                    Math.floorMod((int) Math.floor(angle / TURN_STEP), 16)
                    + (layer.hasRandomQuarterTurn ? 4 * (int) (4 * frameRandom) : 0) + layer.tiltSteps, argb);
            case STREAK -> SpritePieces.drawStreak(layer, picture, frame, pixelSize, argb);
            case UP -> SpritePieces.drawUpright(layer, picture, i, frame, pixelSize, dx, dz, argb);
            case FLAT -> drawFlat(layer, picture, i, frame, pixelSize, angle, argb, shot);
            case RING -> SpritePieces.drawRing(layer, picture, frame, pixelSize, out.set(dx, dy, dz).div(distance), angle, argb);
            case BAND -> SpritePieces.drawBand(layer, picture, frame, pixelSize, argb);
            case BOULDER -> {
                if (layer.standMode > 0) SolidPieces.drawLandingBoulder(picture, pieceWidth / BoulderShape.WIDTH, shot, argb);
                else {
                    SolidPieces.setBoxAxes(2 * Math.PI * random(layer, i, 13) + angle,
                            2 * Math.PI * random(layer, i, 14) + layer.spinSpeed * 0.7 * age);
                    SolidPieces.drawBoulder(picture, pieceWidth * 0.5, pixelSize, piecePos, argb, i * 8L + layer.seed);
                }
            }
            case SPIKE -> SolidPieces.drawSpike(layer, picture, i, pixelSize, rise, argb);
            case BEAM -> BeamPieces.drawBeam(fx, layer, picture, frame, i, pixelSize, age, argb, shot);
            case QUAD -> drawQuarters(layer, picture, frame, pixelSize, argb);
            case CREST -> SolidPieces.drawCrest(fx.script, layer, frame, pixelSize, progress, age, argb, shot);
            case HELD -> CardPieces.drawHeld(layer, picture, frame, progress, pixelSize, argb);
            case PLANE -> CardPieces.drawPlane(layer, picture, frame, i, progress, largest, pixelSize,
                    angle + layer.tiltSteps * TURN_STEP, argb);
            case CARD -> CardPieces.drawLooseCard(layer, picture, frame, i, progress, largest, pixelSize,
                    angle + layer.tiltSteps * TURN_STEP, argb);
            case SOLID -> CardPieces.drawSolid(layer, picture, frame, i, progress, largest, pixelSize,
                    angle + layer.tiltSteps * TURN_STEP, argb);
            case WAKE -> TubePieces.drawWake(fx, layer, picture, frame, pieceHeight * stretch, pixelSize, age, argb);
            case TUBE -> TubePieces.drawTube(fx, layer, picture, frame, i, progress, pixelSize, angle, age, argb, shot);
            case RIBBON -> CardPieces.drawRibbon(layer, picture, frame, i, progress, pixelSize, age, argb);
            case SHEET -> drawSheet(layer, picture, frame, pixelSize, argb);
            default -> {
            }
        }
    }

    private static double getNearbyOpacity(Layer layer, double dx, double dz, double distance) {
        return switch (layer.drawStyle) {
            case FLAT, BEAM, QUAD, SHEET, RIBBON, TUBE, WAKE -> 1;
            case CREST -> clamp01((Math.abs(dx * forward.x + dz * forward.z) / Math.max(1e-6, Math.hypot(forward.x, forward.z))
                    + Math.max(0, Math.abs(dx * right.x + dz * right.z) - layer.width * scale * 0.5)
                    - HIDDEN_DISTANCE) / CREST_FADE_DISTANCE);
            default -> clamp01((distance - HIDDEN_DISTANCE) / FADE_LENGTH);
        };
    }

    // Returns how far a spike has come up or 0 if there's nothing to draw
    private static double sizePiece(FxScript fx, Layer layer, int i, double progress, double remaining, double pixelSize) {
        double baseScale = scale;
        if (layer.anchor == STRUCK && layer.wornAt == null && scale > 1) baseScale = Math.sqrt(scale);
        double sizeScale = baseScale * (use.isBoss ? layer.bossScale : 1) * (1 - layer.sizeRandomness * random(layer, i, 8));
        boolean isSpike = layer.drawStyle == SPIKE;
        double rise = 1;
        pieceWidth = layer.width * sizeScale * getGirthScale(layer);
        pieceHeight = layer.height * sizeScale * (layer.growsWithBody ? girth : 1);
        if (layer.scaleKeys != null) {
            pieceWidth *= keyframeValue(layer.scaleKeys, progress, 1);
            if (isSpike) rise = keyframeValue(layer.scaleKeys, progress, 2);
            else pieceHeight *= keyframeValue(layer.scaleKeys, progress, 2);
        }

        if (isSpike) rise *= remaining;
        else if (layer.drawStyle == BOULDER) resize(remaining);
        if (layer.maxHeightInFront > 0) {
            resize(1 - getUserCoverage(pieceWidth) * (1
                    - clamp01((basePos.y + layer.maxHeightInFront * scale * fx.script.height - piecePos.y) / pieceHeight)));
            if (pieceHeight < 1.5 * pixelSize) return 0;
        }
        return rise;
    }

    private static double keepViewClear(Layer layer, int i, double alpha, double distance) {
        if (layer.isGlowing && layer.drawStyle == SPRITE) {
            resize(Math.min(1, 2 * MAX_GLOW_SIZE * distance / Math.max(pieceWidth, pieceHeight)));
        }
        if (layer.fitsView) resize(Math.min(1, MAX_FIT_SIZE * distance / Math.max(pieceWidth, pieceHeight)));
        double share = 1;
        if (layer.maxViewShare > 0) share = layer.maxViewShare * scale * distance / Math.max(pieceWidth, pieceHeight);
        if (share < 1) {
            alpha = toQuarters(alpha * clamp01((share - 0.5) / 0.3) - 0.02);
            resize(share);
        }

        if (alpha <= 0 || !use.isBoss) return alpha;
        double largest = Math.max(pieceWidth, pieceHeight);
        double dx = piecePos.x - eye.x, dy = piecePos.y - eye.y, dz = piecePos.z - eye.z;
        alpha = toQuarters(alpha * getCloseUpOpacity(layer, largest, dx, dz, distance) * ribbonOpacity(layer, dx, dz) - 0.02);
        if (alpha > 0 && layer.clearsView && distance < CLEAR_DISTANCE) {
            alpha = toQuarters(alpha * clearView(layer, i, largest, dx, dy, dz, distance) - 0.02);
        }
        return alpha;
    }

    private static int pickFrame(Layer layer, double age, double progress, double frameRandom) {
        Piece picture = layer.picture;
        if (picture.frameCount <= 1) return 0;
        if (picture.fps > 0) {
            return Math.floorMod((int) Math.floor(age * picture.fps + frameRandom * picture.frameCount), picture.frameCount);
        }
        double played = layer.animationSeconds > 0 ? age / layer.animationSeconds : progress;
        return Math.min(picture.frameCount - 1, (int) (played * picture.frameCount));
    }

    private static void drawFlat(Layer layer, Piece picture, int i, int frame, double pixelSize, double angle, int argb,
            HandFx.Shot shot) {
        int step = Math.floorMod((int) Math.floor(angle / (Math.PI / 2)), 4);
        double cos = COS4[step], sin = COS4[step + 3 & 3];
        double height = piecePos.y + 0.004 * (i % 8) + (use.isBoss && shot != null ? 0.006 * (shot.id & 7) : 0);
        centre.set(Math.round(piecePos.x / pixelSize) * pixelSize, height, Math.round(piecePos.z / pixelSize) * pixelSize);
        int sizeIndex = picture.closestSize(pieceWidth / pixelSize);
        double halfSize = picture.widths[sizeIndex] * pixelSize * 0.5;
        setPicture(picture, sizeIndex, frame);
        drawQuad(centre, side.set(cos, 0, sin), halfSize, top.set(-sin, 0, cos), halfSize, argb, layer.isGlowing);
    }

    private static void drawSheet(Layer layer, Piece picture, int frame, double pixelSize, int argb) {
        double length = Math.max(1e-6, Math.hypot(forward.x, forward.z));
        double x = forward.x / length, z = forward.z / length;
        drawWhole(picture, picture.closestSize(pieceHeight / pixelSize), frame, pixelSize,
                centre.set(piecePos.x, piecePos.y + 0.01, piecePos.z), side.set(-z, 0, x), top.set(x, 0, z), argb, layer.isGlowing);
    }

    private static void resize(double factor) {
        pieceWidth *= factor;
        pieceHeight *= factor;
    }

    private static void drawModel(Layer layer, int i, double age) {
        if (!layer.model.equals("raid_den_plus:flower_bomb")) {
            Body target = use.target;
            double x;
            double z;
            if (target == null) {
                x = forward.x;
                z = forward.z;
            } else {
                x = target.x() - piecePos.x;
                z = target.z() - piecePos.z;
            }
            modelDrawer.draw(new ModelKey(use, layer, i), layer.model, piecePos.x, piecePos.y, piecePos.z, x, z, pieceWidth,
                    pieceHeight, age);
            return;
        }

        HandFx.Shot shot = use.shots.isEmpty() ? null : use.shots.getFirst();
        double fallProgress = 0;
        if (use.stopTime >= 0) pieceWidth *= 1 - clamp01((now - use.stopTime) / BOMB_SHRINK_SECONDS);
        else if (shot != null) {
            double fallSeconds = shot.life;
            if (shot.hitTime >= 0) fallSeconds = shot.hitTime - shot.startTime;
            if (now >= shot.startTime + fallSeconds) return;
            fallProgress = clamp01((now - shot.startTime + BOMB_LEAD_SECONDS) / (fallSeconds + BOMB_LEAD_SECONDS));
            centre.set(shot.from).add(shot.velocity, fallSeconds).add(piecePos, -1);
            piecePos.set(piecePos.x + centre.x * fallProgress * fallProgress, piecePos.y + centre.y * fallProgress * fallProgress,
                    piecePos.z + centre.z * fallProgress * fallProgress);
        }

        if (pieceWidth > 0.02) {
            modelDrawer.drawFlowerBomb(piecePos.x, piecePos.y, piecePos.z, pieceWidth, now, age, smooth((fallProgress - 0.35) / 0.4));
        }
    }

    private static int getTypeColour(int which) {
        return switch (which) {
            case TYPE_MAIN -> HandFx.getMainColour(use.type);
            case TYPE_LIGHT -> HandFx.getLightColour(use.type);
            case TYPE_DARK -> HandFx.getDarkColour(use.type);
            default -> mixRgb(HandFx.getDarkColour(use.type), 0, 0.6);
        };
    }

    private static boolean isOnFarSide(double dx, double dz) {
        double outX = piecePos.x - basePos.x, outZ = piecePos.z - basePos.z;
        double forwards = outX * forward.x + outZ * forward.z;
        double sideways = outX * forward.z - outZ * forward.x;
        if (Math.abs(forwards) > Math.abs(sideways)) return (dx * forward.x + dz * forward.z) * forwards > 0;
        return (dx * forward.z - dz * forward.x) * sideways > 0;
    }

    private static double getUserCoverage(double width) {
        Body body = use.ownBody == null ? use.user : use.ownBody;
        double angle = Math.atan2(eye.z - body.z(), eye.x - body.x());
        if (use.viewUpdatedAt < 0 || now < use.viewUpdatedAt) use.viewYaw = angle;
        else if (now > use.viewUpdatedAt) {
            use.viewYaw += Math.IEEEremainder(angle - use.viewYaw, 2 * Math.PI)
                    * (1 - Math.exp((use.viewUpdatedAt - now) / VIEW_FOLLOW_SECONDS));
        }
        use.viewUpdatedAt = now;
        double cos = Math.cos(use.viewYaw), sin = Math.sin(use.viewYaw);
        double outX = piecePos.x - body.x(), outZ = piecePos.z - body.z();
        double nearness = outX * cos + outZ * sin;
        double sideways = Math.abs(outX * sin - outZ * cos);
        return smooth((nearness + 0.22 * scale) / (0.3 * scale))
                * (1 - smooth((sideways - body.width() * 0.65 - width * 0.2) / (width * 0.4)));
    }

    private static double ribbonOpacity(Layer layer, double dx, double dz) {
        if (layer.drawStyle != RIBBON || layer.trigger != SHOT || pieceWidth < 2) return 1;
        double bossX = use.user.x() - eye.x, bossZ = use.user.z() - eye.z;
        double bossDistance = Math.hypot(bossX, bossZ);
        double nearOpacity = 0.25 + 0.75 * clamp01((Math.hypot(dx, dz) - pieceWidth * 0.4 - 1) / 2.5);
        if (bossDistance < 1 || Math.hypot(dx, dz) > bossDistance) return nearOpacity;
        return Math.min(nearOpacity, 0.5 + 0.5 * clamp01((Math.abs(dx * bossZ - dz * bossX) / bossDistance - pieceWidth * 0.4) / 2));
    }

    private static double getCloseUpOpacity(Layer layer, double largest, double dx, double dz, double distance) {
        if (use.move.startsWith("flamethrower")) return 1;

        boolean isUpright = layer.drawStyle == SPIKE || layer.drawStyle == UP;
        boolean isBurst = layer.trigger == SPENT || layer.trigger == HIT;
        if (largest < 1.5 && layer.anchor != HEAD) return clamp01((distance - 2.5) / 1.5);
        double edgeDistance;
        if (isUpright) edgeDistance = Math.hypot(dx, dz) - pieceWidth * 0.5;
        else edgeDistance = distance - largest * 0.5;
        if (layer.drawStyle == PLANE && pieceWidth > 1.5) return clamp01((edgeDistance - 2) / 1.5);
        boolean coversView = switch (layer.drawStyle) {
            case SPIKE, UP, SPRITE, STREAK, BOULDER, SOLID, PLANE, CARD -> true;
            default -> isBurst && layer.drawStyle == RING;
        };
        if (!coversView || layer.anchor == HEAD
                || !isBurst && (layer.isGlowing || layer.trigger != DASH && layer.life < 0.32 && layer.drawStyle != PLANE)) {
            return 1;
        }
        double opacity;
        if (layer.trigger == DASH) opacity = clamp01((edgeDistance - 3.5) / 2);
        else opacity = clamp01((edgeDistance - 1.5) / 1.5);
        if (isBurst && layer.life < 0.42 && layer.drawStyle != BOULDER && layer.drawStyle != PLANE && distance > 2.5) {
            return Math.max(0.5, opacity);
        }
        return opacity;
    }

    private static double clearView(Layer layer, int i, double largest, double dx, double dy, double dz, double distance) {
        out.set(dx, dy, dz);
        double nearness = clamp01((CLEAR_DISTANCE - distance) / CLEAR_FADE_DISTANCE);
        double screenX = out.dot(eyeRight), screenY = out.dot(eyeUp);
        double offCentre = Math.hypot(screenX, screenY);
        double openRadius = CLEAR_VIEW_SIZE * Math.sqrt(Math.max(0, distance * distance - offCentre * offCentre));
        double halfSize = largest * 0.5;
        if (layer.drawStyle == RING) {
            if (halfSize - offCentre > openRadius) return 1;
            return 1 - nearness;
        }
        if (layer.drawStyle == QUAD || layer.drawStyle == FLAT || offCentre - halfSize * 0.8 >= openRadius) return 1;
        if (layer.anchor == HEAD || layer.isGlowing) return 1 - nearness;
        double cos;
        double sin;
        if (offCentre < 1e-3) {
            cos = Math.cos(i * 2.4);
            sin = Math.sin(i * 2.4);
        } else {
            cos = screenX / offCentre;
            sin = screenY / offCentre;
        }
        piecePos.add(out.combine(eyeRight, cos, eyeUp, sin), (openRadius + halfSize * 0.8 - offCentre) * nearness);
        return 1 - 0.5 * nearness;
    }

    private static void drawQuarters(Layer layer, Piece picture, int frame, double pixelSize, int argb) {
        int sizeIndex = picture.closestSize(pieceWidth * 0.5 / pixelSize);
        double halfSize = picture.widths[sizeIndex] * pixelSize * 0.5;
        double x = Math.round(piecePos.x / pixelSize) * pixelSize;
        double z = Math.round(piecePos.z / pixelSize) * pixelSize;
        setPicture(picture, sizeIndex, frame);
        for (int i = 0; i < 4; i++) {
            double halfCos = COS4[i] * halfSize, halfSin = COS4[i + 3 & 3] * halfSize;
            drawQuad(centre.set(x + halfCos - halfSin, piecePos.y, z + halfSin + halfCos), side.set(halfCos, 0, halfSin), 1,
                    top.set(halfSin, 0, -halfCos), 1, argb, layer.isGlowing);
        }
    }
}
