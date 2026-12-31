package dev.raiddenplus.megafight;

import dev.raiddenplus.compat.RaidRender;
import dev.raiddenplus.maxmove.MaxMoveFx;
import dev.raiddenplus.maxmove.MaxMoveFx.Body;
import dev.raiddenplus.maxmove.MaxMoveFx.Painter;

import java.util.Objects;
import java.util.stream.Stream;

import static dev.raiddenplus.maxmove.MaxMoveFx.clamp01;
import static dev.raiddenplus.maxmove.MaxMoveFx.hash;
import static dev.raiddenplus.megafight.FxScripts.*;

final class FxScript extends HandFx.Effect {
    interface Models {
        void draw(Object key, String model, double x, double y, double z, double facingX, double facingZ, double width, double height,
                double age);

        default void drawFlowerBomb(double x, double y, double z, double size, double time, double age, double fallProgress) {}
    }

    static final double TEXEL = 0.0625;
    static final double RAY_SECONDS = 0.12;
    static final double MIN_USER_SCALE = 0.75;
    static final double BIG_SCALE = 1.7;
    static final double LINGER_SECONDS = FightShots.LINE_LINGER_TICKS / 20.0;
    private static final double MAX_USER_SCALE = 2.4;

    private static final double FINISH_SECONDS = 0.5;
    private static final double CLOSING_SECONDS = 0.3;
    private static final double LATE_SECONDS = 0.5;
    private static final double STAGED_LATE_SECONDS = 2.6;
    private static final double SWING_SECONDS = 0.5;

    private static final double NEVER = 1e8;
    private static final double FLING_SLOWDOWN = 1.35;
    private static final double HOLD_LEEWAY = 0.05;
    private static final double SMALL_BODY_HEIGHT = 1.1;
    private static final double BACK_HEIGHT = 0.75;
    private static final double WIDE_BODY = 2.6;
    private static final double MAX_WIDE_BODY_SCALE = 1.8;
    private static final double HANG_HEIGHT = 3;
    private static final double ARM_MARGIN = 0.3;
    private static final double RING_RADIUS = 1.05;
    private static final double RING_CLEARANCE = 0.3;
    private static final double MAX_GIRTH = 4;
    private static final double JOINED_LENGTH = 1.6;
    private static final double MIN_DIVE_DROP = 3;
    private static final double FIELD_RADIUS = 9;
    private static final double MAX_FIELD_CROWDING = 1.15;
    private static final double MAX_FIELD_SCALE = 1.5;
    private static final int BOSS_FLY = HandFx.FIRST_BOSS_MOVE_NUMBER + 19;
    private static final int BOSS_BOUNCE = HandFx.FIRST_BOSS_MOVE_NUMBER + 340;
    private static final double[] STAR_ARM_ANGLES = {Math.PI / 2, Math.toRadians(172), Math.toRadians(8), Math.toRadians(236),
            Math.toRadians(304)};
    private static final double[] STAR_ARM_LENGTHS = {0.85, 1, 1, 1.15, 1.15};

    // What to draw with and how. HandFxRenderer sets sink and modelDrawer, then reads the rest for every quad
    static MaxMoveFx.Sink sink;
    static int atlas;
    static boolean isOpaque;
    static boolean isThin;
    static Models modelDrawer;

    // Only one effect draws at a time and they all share these
    static HandFx.Use use;
    static double now;
    static double chargeFade = 1;
    static double closingFade = 1;
    static double girth = 1;
    static double stretch = 1;
    static double scale;
    static double fullScale;
    static double floorY;

    static final MutableVec eye = new MutableVec();
    static final MutableVec eyeRight = new MutableVec();
    static final MutableVec eyeUp = new MutableVec();
    static final MutableVec right = new MutableVec();
    static final MutableVec up = new MutableVec();
    static final MutableVec forward = new MutableVec();
    static final MutableVec basePos = new MutableVec();
    static final MutableVec piecePos = new MutableVec();
    static final MutableVec moveDirection = new MutableVec();
    private static final MutableVec toTarget = new MutableVec();
    private static final MutableVec offset = new MutableVec();
    private static final MutableVec push = new MutableVec();
    private static final MutableVec velocity = new MutableVec();

    private static boolean onlyMeasures;
    private static double lastPieceAt;

    static Layer placedLayer;
    static int placedIndex;
    static double placedBornAt;
    static double placedAge;
    static HandFx.Shot placedShot;
    static double[] placedHit;

    final Script script;
    private final boolean hasChildren;
    private final boolean throwsPiece;

    FxScript(Script script) {
        this.script = script;
        boolean anyChildren = false, fliesAsShot = false;
        for (Layer layer : script.layers) {
            anyChildren |= layer.parent >= 0;
            fliesAsShot |= layer.trigger == SHOT && layer.anchor == HEAD;
        }
        hasChildren = anyChildren;
        throwsPiece = fliesAsShot;
    }

    void loadSheets() {
        for (Layer layer : script.layers) {
            Stream.of(layer.picture, layer.edgePicture, layer.secondPicture, layer.puffPicture).filter(Objects::nonNull)
                    .forEach(piece -> RaidRender.loadTexture(HandFxClient.getSheetTexture(atlasName(piece.atlasIndex))));
        }
    }

    @Override
    double getDuration(HandFx.Use use) {
        if (use.isBoss) return use.getEndTime() + Math.max(script.tailSeconds, script.lastSeconds);
        if (use.isMegaFight && use.stopTime >= 0) return use.stopTime + CLOSING_SECONDS;
        double end = use.getEndTime() + script.tailSeconds;
        double last = findLastPieceTime(use);
        if (last > end && last <= end + FINISH_SECONDS) return last;
        return end;
    }

    private double findLastPieceTime(HandFx.Use current) {
        if (current.user == null || current.releaseTime < 0 && current.stopTime < 0) return 0;
        HandFx.Use previousUse = use;
        double previousNow = now;
        use = current;
        now = NEVER;
        lastPieceAt = 0;
        onlyMeasures = true;
        runLayers(current, NEVER);
        onlyMeasures = false;
        use = previousUse;
        now = previousNow;
        return lastPieceAt;
    }

    @Override
    void draw(HandFx.Use current, double time, Painter painter) {
        if (!script.skipsReadyEffect) HandFx.drawCharging(current, time, painter);
        if (current.user == null || sink == null) return;
        double end = current.isBoss ? NEVER : getDuration(current);
        if (end < NEVER && findLastPieceTime(current) > end + 1e-6) closingFade = clamp01((end - time) / CLOSING_SECONDS);
        else closingFade = 1;
        use = current;
        now = time;
        eye.set(painter.cameraPos);
        eyeRight.set(painter.right);
        eyeUp.set(painter.up);
        current.turnBeams(time);
        if (current.isStaged) current.moveRiders();
        runLayers(current, time);
        use = null;
    }

    private void runLayers(HandFx.Use use, double time) {
        for (int i = 0; i < script.layers.length; i++) {
            Layer layer = script.layers[i];
            if (layer.parent >= 0 || !isActive(layer, use)) continue;
            switch (layer.trigger) {
                case CHARGE -> {
                    if (!use.isReturning || layer.anchor != FEET && layer.anchor != BODY) runCharge(i, layer, time);
                }
                case RELEASE -> {
                    if (use.releaseTime >= 0) {
                        runLayer(i, layer, use.releaseTime, use.releaseTime + Math.max(0.1, use.loopSeconds),
                                use.shots.isEmpty() ? null : use.shots.getFirst(), null);
                    }
                }
                case FALL -> {
                    double landsAt = isRidingDash(layer) ? dashEndTime(use) : landTime(use);
                    if (use.stopTime < 0 && landsAt < NEVER && !(use.shots.isEmpty() && isPassingBlow(layer))) {
                        runLayer(i, layer, landsAt, landsAt, null, null);
                    }
                }
                case DASH -> {
                    if (use.dashStart >= 0) runLayer(i, layer, use.dashStart, dashEndTime(use), null, null);
                }
                case HIT -> {
                    for (int k = 0; k < use.hits.size(); k++) {
                        if (isChosen(layer, k, use.hits.size())) runLayer(i, layer, use.hits.get(k)[0], 1e9, null, use.hits.get(k));
                    }
                }
                default -> runShots(i, layer, time);
            }
        }
    }

    private static boolean isActive(Layer layer, HandFx.Use use) {
        if (layer.isMegaFightOnly && use.looksOrdinary() || layer.anchor == FIELD && !use.looksOrdinary()) return false;
        if (layer.turnPart > 0 ? layer.turnPart != use.movePart : layer.turnPart < 0 && (-layer.turnPart & use.movePart) != 0) return false;
        return !use.isSplitMove || isForOwnTurn(layer) || layer.trigger != CHARGE && layer.trigger != RELEASE;
    }

    private static boolean isForOwnTurn(Layer layer) {
        return layer.turnPart == UserPath.COME_ONLY || layer.turnPart == -UserPath.GO_ONLY;
    }

    private static boolean isChosen(Layer layer, int index, int count) {
        return layer.onlyNth == 0 || index == (layer.onlyNth > 0 ? layer.onlyNth - 1 : count + layer.onlyNth);
    }

    private void runCharge(int i, Layer layer, double time) {
        HandFx.Use current = use;
        double start = 0;
        double stop = current.chargeSeconds;
        if (current.releaseTime >= 0) stop = current.releaseTime;
        else if (current.isBoss || !current.isStaged) {
            stop = Math.max(stop, Math.min(time, stop + (current.moveNumber >= HandFx.FIRST_BOSS_MOVE_NUMBER ? STAGED_LATE_SECONDS
                    : LATE_SECONDS)));
        }

        if (current.stopTime >= 0) stop = Math.min(stop, current.stopTime);
        if (layer.staysUntilEnd && layer.builtForHeight > 0) stop -= fallLeadTime(layer);
        if (isForOwnTurn(layer)) start = current.leadSeconds;
        else {
            if (current.isBoss && current.moveNumber == BOSS_FLY) start = current.chargeSeconds + 49 / 30.0;
            else if (current.isBoss && current.moveNumber == BOSS_BOUNCE) start = current.chargeSeconds + 18 / 30.0;
            else if (current.isBoss && current.moveNumber < HandFx.FIRST_BOSS_MOVE_NUMBER && layer.poseKeys != null
                    && layer.drawStyle == HELD && layer.startDelay < 0.1 && current.chargeSeconds > SWING_SECONDS) {
                start = current.chargeSeconds - SWING_SECONDS;
            }
            if (current.leadSeconds > 0) chargeFade = clamp01((time - current.leadSeconds + 0.03) / BattleParts.FADE_IN_SECONDS);
        }
        runLayer(i, layer, start, stop, null, null);
        chargeFade = 1;
    }

    private void runShots(int i, Layer layer, double time) {
        HandFx.Use current = use;
        double leadTime = 0;
        if (layer.trigger == SHOT && layer.builtForHeight > 0) leadTime = fallLeadTime(layer);
        double dueAt = current.releaseTime >= 0 ? current.releaseTime : current.chargeSeconds;
        if (leadTime > 0 && current.shots.isEmpty() && current.stopTime < 0 && time < dueAt + 0.15) {
            runLayer(i, layer, dueAt - leadTime, 1e9, null, null);
        }
        HandFx.Shot lastDrawn = null;
        for (int k = 0; k < current.shots.size(); k++) {
            HandFx.Shot shot = current.shots.get(k);
            if (lastDrawn != null && (!current.isBoss || shot.startTime - lastDrawn.startTime < 0.2 && isSameDirection(shot, lastDrawn))) {
                continue;
            }
            if (layer.shotKind == FLYING_SHOTS && !shot.isMoving() || layer.shotKind == STILL_SHOTS && shot.isMoving()
                    || shot.radius < layer.minRadius || shot.radius > layer.maxRadius || !isChosen(layer, k, current.shots.size())) {
                continue;
            }
            boolean isLine = script.isLine && !shot.isRay;
            double end;
            if (shot.isRay && layer.trigger == SPENT) end = shot.startTime + rayDuration();
            else if (isLine) end = shot.startTime + timeToReach(shot);
            else end = shot.getEndTime();
            if (layer.trigger != SPENT) {
                runLayer(i, layer, shot.startTime - leadTime, isLine && layer.anchor != AREA
                        && (layer.drawStyle == BEAM || layer.anchor == FRONT) ? end + LINGER_SECONDS : end, shot, null);
            } else if (time >= end) runLayer(i, layer, end, 1e9, shot, null);
            if (isLine && layer.onlyNth == 0) lastDrawn = shot;
        }
    }

    private static boolean isSameDirection(HandFx.Shot a, HandFx.Shot b) {
        double aLength = MaxMoveFx.lengthOf(a.velocity);
        double bLength = MaxMoveFx.lengthOf(b.velocity);
        return aLength < 1e-6 || bLength < 1e-6 || MaxMoveFx.dot(a.velocity, b.velocity) / (aLength * bLength) > 0.985;
    }

    private static double dashEndTime(HandFx.Use use) { return use.dashStart + use.dashSeconds; }

    private static boolean isRidingDash(Layer layer) {
        return layer.ridesDash && use.isStaged && use.dashStart >= 0 && use.dashFrom != null && use.dashTo != null
                && use.dashFrom[1] > use.dashTo[1] + 1;
    }

    private static double landTime(HandFx.Use use) {
        if (use.isBoss && use.moveNumber == BOSS_FLY) return NEVER;
        if (use.isBoss && use.moveNumber < HandFx.FIRST_BOSS_MOVE_NUMBER && use.dashStart >= 0) return dashEndTime(use);
        if (!use.shots.isEmpty()) return use.shots.getFirst().startTime;
        if (use.isBoss && use.moveNumber == BOSS_BOUNCE) return use.chargeSeconds + 47 / 30.0;
        if (use.dashStart >= 0) return dashEndTime(use);
        if (use.releaseTime >= 0) return use.releaseTime;
        ZaMoves.Move move;
        if (use.target == null || use.isBoss) move = null;
        else move = ZaMoves.getByNumber(use.moveNumber);
        if (move == null || move.origin != ZaMoves.ORIGIN_RUSH || use.isOrdinaryBattle) return use.chargeSeconds;
        // The server hasn't said when it lands yet. Go by how long it takes to run there
        double gap = Math.hypot(use.target.x() - use.user.x(), use.target.z() - use.user.z())
                - (use.user.width() + use.target.width()) * 0.5 - Footwork.LUNGE_STOP_SHORT;
        return use.chargeSeconds + (gap < 0.5 ? 0 : Math.max(2, Math.min(Footwork.LUNGE_MAX_TICKS, Math.ceil(gap / Footwork.LUNGE_SPEED)))
                * 0.05);
    }

    private static double travelDistance(HandFx.Shot shot) {
        return MaxMoveFx.lengthOf(shot.velocity) * shot.life;
    }

    private static double shotLifetime(HandFx.Shot shot) {
        if (shot.hitTime >= 0) return shot.hitTime - shot.startTime;
        return shot.life;
    }

    private double reachDistance(HandFx.Shot shot) {
        double fullDistance = travelDistance(shot);
        Body body = use.target;
        if (body == null || fullDistance < 1e-3) return fullDistance;
        offset.set(body.x() - shot.from[0], body.y() + body.height() * 0.5 - shot.from[1], body.z() - shot.from[2]);
        double upwards = 0;
        if (shot.velocity[1] != 0) upwards = offset.y * shot.velocity[1];
        double distance = (offset.x * shot.velocity[0] + upwards + offset.z * shot.velocity[2]) / (fullDistance / shot.life);

        if (distance > 0.5 && distance < fullDistance) {
            return Math.max(0.5, script.endsInside ? distance : distance - body.width() * 0.4);
        }
        return fullDistance;
    }

    private double rayDuration() {
        if (use.isBoss && use.moveNumber >= HandFx.FIRST_BOSS_MOVE_NUMBER) return script.raySeconds / 2;
        return script.raySeconds;
    }

    private static double growthScale(HandFx.Shot shot) {
        if (use.isBoss && shot.growSeconds > 0 && shot.isMoving()) {
            return 0.22 + 0.78 * clamp01((now - shot.startTime) / shot.growSeconds);
        }
        return 1;
    }

    private double timeToReach(HandFx.Shot shot) {
        double fullDistance = travelDistance(shot);
        double travelTime = Math.max(0.05, shot.life - LINGER_SECONDS);
        if (fullDistance < 1e-3) return travelTime;
        return travelTime * reachDistance(shot) / fullDistance;
    }

    void followShot(HandFx.Shot shot, double age) {
        double fullDistance = travelDistance(shot);
        double shotTime;
        if (shot.isRay) {
            shotTime = clamp01(age / rayDuration()) * shot.life
                    * (!use.isStaged || script.passesThrough || fullDistance < 1e-3 ? 1 : reachDistance(shot) / fullDistance);
        } else if (script.isLine) {
            if (fullDistance < 1e-3) {
                shotTime = 0;
            } else {
                shotTime = Math.min(reachDistance(shot) / fullDistance,
                    Math.max(0, age) / Math.max(0.05, shot.life - LINGER_SECONDS)) * shot.life;
            }
        } else if (use.isBoss && use.isBeam && !script.isRolling && shot.life > LINGER_SECONDS) {
            shotTime = Math.min(shot.life, age * shot.life / Math.max(0.05, shot.life - LINGER_SECONDS));
        } else {
            shotTime = Math.max(0, Math.min(age, shotLifetime(shot)));
            if (script.isRolling) {
                shotTime = Math.min(shot.life, RollingWave.getDistance(shotTime) / Math.max(1e-6, MaxMoveFx.lengthOf(shot.velocity)));
            }
        }

        basePos.set(shot.from).add(shot.velocity, shotTime);
        basePos.y += shot.getArcOffset(shotTime);
        if (shot.isRay && script.endsInside && use.isStaged && use.target != null) bendToTargetMiddle(shot, shotTime);
    }

    private void bendToTargetMiddle(HandFx.Shot shot, double shotTime) {
        Body body = use.target;
        double endTime = shot.life * reachDistance(shot) / Math.max(1e-3, travelDistance(shot));
        double dx = body.x() - shot.from[0] - shot.velocity[0] * endTime;
        double dz = body.z() - shot.from[2] - shot.velocity[2] * endTime;
        if (Math.hypot(dx, dz) > body.width() * 0.5) return;
        basePos.x += dx * shotTime / endTime;
        basePos.y += (body.y() + body.height() * 0.5 - shot.from[1] - shot.velocity[1] * endTime) * shotTime / endTime;
        basePos.z += dz * shotTime / endTime;
    }

    private static double[] followThrow(Layer layer, HandFx.Shot shot, double age) {
        double lifetime = Math.max(0.05, shotLifetime(shot));
        double progress = 1 - Math.pow(1 - clamp01(age / lifetime), FLING_SLOWDOWN);
        double angle = Math.toRadians(layer.throwArc[0]);
        double cos = Math.cos(angle) * layer.throwArc[1], sin = Math.sin(angle) * layer.throwArc[1];
        double travelX = (shot.velocity[0] * cos - shot.velocity[2] * sin) * lifetime;
        double travelZ = (shot.velocity[0] * sin + shot.velocity[2] * cos) * lifetime;
        double arcHeight = layer.throwArc[2] * Math.hypot(travelX, travelZ);
        double travelY = layer.throwArc[0] == 0 ? shot.velocity[1] * lifetime : floorY + 0.1 - shot.from[1];
        basePos.set(shot.from[0] + travelX * progress, shot.from[1] + travelY * progress + arcHeight * 4 * progress * (1 - progress),
                shot.from[2] + travelZ * progress);
        return new double[]{travelX, travelY + arcHeight * 4 * (1 - 2 * progress), travelZ};
    }

    private void runLayer(int index, Layer layer, double start, double stop, HandFx.Shot shot, double[] hit) {
        double startsAt = start + layer.startDelay;
        double since = now - startsAt;
        if (now < startsAt || layer.minTargetHeight > 0 && use.target != null && use.target.height() < layer.minTargetHeight) return;

        if (layer.staysUntilEnd) {
            double fadeOut = 0.1;
            if (layer.fadeSeconds > 0 && (shot == null || shot.hitTime < 0)) fadeOut = layer.fadeSeconds;
            else if (layer.spawnSeconds > 0) fadeOut = layer.spawnSeconds;
            if (use.isSettling) fadeOut = Math.max(fadeOut, BattleParts.SETTLE_SECONDS);
            if (onlyMeasures && startsAt < stop) lastPieceAt = Math.max(lastPieceAt, Math.min(NEVER, stop + fadeOut));
            if (onlyMeasures || startsAt >= stop || now > stop + fadeOut) return;
            double remaining = 1;
            if (now > stop) remaining = 1 - (now - stop) / fadeOut;
            for (int i = 0; i < layer.count; i++) {
                if (place(layer, i, Math.min(now, stop), since, shot, hit)) {
                    ScriptRenderer.drawPiece(this, layer, i, since, Math.min(1, since / Math.max(1e-3, layer.life)), layer.life,
                            remaining, shot);
                }
            }
            return;
        }

        double radius = 1;
        if (shot != null) radius = shot.radius;
        else if (use.radius > 0) radius = use.radius;
        double fullLife = layer.life * (layer.builtForHeight > 0
                ? 1 + extraHeight(layer) / (layer.dropHeight * Math.max(0.1, radius / baseRadius(layer))) : 1);
        double longestLife = fullLife + layer.fadeSeconds;
        if (hasChildren) {
            for (Layer child : script.layers) {
                if (child.parent == index && child.childTiming == AFTER_PARENT) {
                    longestLife = Math.max(longestLife, fullLife + child.startDelay + child.spawnSeconds + child.life);
                }
            }
        }

        double interval = layer.spawnInterval * (use.isBoss && layer.trigger == CHARGE && layer.drawStyle == RING ? 2.5 : 1);
        if (layer.anchor == FIELD) interval /= fieldCrowding(shot);
        if (onlyMeasures) {
            if (interval <= 0) {
                lastPieceAt = Math.max(lastPieceAt, startsAt + layer.spawnSeconds * (layer.count - 1) / Math.max(1, layer.count)
                        + longestLife);
            } else if (stop > startsAt) lastPieceAt = Math.max(lastPieceAt, Math.min(NEVER, stop + longestLife));
            return;
        }

        if (interval > 0 && stop <= startsAt) return;
        int firstIndex = 0;
        if (interval > 0) firstIndex = Math.max(0, (int) Math.ceil((now - longestLife - startsAt) / interval));
        int lastIndex;
        if (interval > 0) lastIndex = (int) Math.floor((Math.min(now, stop - 1e-6) - startsAt) / interval);
        else lastIndex = layer.count - 1;
        for (int i = firstIndex; i <= lastIndex; i++) {
            double bornAt = startsAt + (interval > 0 ? i * interval : layer.spawnSeconds * i / Math.max(1, layer.count));
            double age = now - bornAt;
            if (bornAt > now || layer.trigger == CHARGE && use.dashStart >= 0 && bornAt > use.dashStart) break;
            for (int j = 0; j < layer.countAtOnce; j++) {
                int id = i * layer.countAtOnce + j;
                double randomness;
                if (use.isBoss && layer.drawStyle == UP && layer.trigger == SPENT) {
                    randomness = Math.max(0.5, layer.lifeRandomness);
                } else {
                    randomness = layer.lifeRandomness;
                }
                double life = fullLife * (1 - randomness * random(layer, id, 0));
                double shownFor;
                if (layer.trigger == CHARGE && staysInHand(layer, bornAt + life, stop)) shownFor = stop - bornAt + 1e-6;
                else shownFor = life + layer.fadeSeconds;
                if (age < shownFor && place(layer, id, bornAt, age, shot, hit)) {
                    ScriptRenderer.drawPiece(this, layer, id, age, Math.min(1, age / life), life, 1, shot);
                }
                if (hasChildren && age < longestLife) drawChildren(index, layer, id, bornAt, age, life, shot, hit);
            }
        }
    }

    private boolean staysInHand(Layer layer, double endsAt, double stop) {
        double dueAt = use.chargeSeconds;
        if (use.normalReleaseTime >= 0) dueAt = use.normalReleaseTime;
        else if (use.isStaged) dueAt = NEVER;
        return throwsPiece && !use.isBoss && layer.anchor == FRONT && layer.count == 1 && layer.spawnInterval <= 0 && layer.fadeSeconds <= 0
                && endsAt > dueAt - HOLD_LEEWAY && (endsAt < stop || endsAt < dueAt + HOLD_LEEWAY);
    }

    private void drawChildren(int index, Layer layer, int id, double bornAt, double age, double life, HandFx.Shot shot, double[] hit) {
        for (Layer childLayer : script.layers) {
            if (childLayer.parent != index) continue;
            if (childLayer.childTiming == WITH_PARENT) {
                if (age >= life || !place(layer, id, bornAt, age, shot, hit)) continue;
                piecePos.add(childLayer.offset, scale);
                ScriptRenderer.drawPiece(this, childLayer, id, age, age / life, life, 1, shot);
                continue;
            }
            double sinceEnd = age - life - childLayer.startDelay;
            if (sinceEnd < 0 || sinceEnd > childLayer.spawnSeconds + childLayer.life) continue;
            for (int i = 0; i < childLayer.count; i++) {
                int childId = id * 64 + i;
                double childAge = sinceEnd - childLayer.spawnSeconds * i / childLayer.count;
                double childLife = childLayer.life * (1 - childLayer.lifeRandomness * random(childLayer, childId, 0));
                if (childAge < 0 || childAge >= childLife || !place(layer, id, bornAt, life, shot, hit)) continue;
                basePos.set(piecePos);
                movePiece(childLayer, childId, childAge);
                ScriptRenderer.drawPiece(this, childLayer, childId, childAge, childAge / childLife, childLife, 1, shot);
            }
        }
    }

    private double baseRadius(Layer layer) {
        return layer.builtForRadius > 0 ? layer.builtForRadius : script.radius;
    }

    private static double extraHeight(Layer layer) {
        if (use.target == null) return 0;
        return Math.max(0, use.target.height() - layer.builtForHeight);
    }

    private double fallLeadTime(Layer layer) {
        double sizeScale = (use.radius > 0 ? use.radius : 1) / baseRadius(layer);
        return Math.min(use.chargeSeconds, Math.min(extraHeight(layer), Math.max(0, layer.dropHeight * sizeScale - layer.builtForHeight))
                / Math.max(1, layer.fallSpeed * sizeScale));
    }

    static double random(Layer layer, int i, int channel) {
        return hash(use.seed + layer.seed, i * 16L + channel);
    }

    private double ballHalfHeight(int event) { return Math.min(0.5, script.ballSizes[event] * scale * 0.47); }

    private double[] fieldArea(HandFx.Shot shot) {
        if (use.fieldCircle != null || shot == null) return use.fieldCircle;
        return new double[]{shot.from[0], shot.floorY, shot.from[2], Math.max(FIELD_RADIUS, shot.radius)};
    }

    private double fieldCrowding(HandFx.Shot shot) {
        double[] area = fieldArea(shot);
        if (area == null) return 1;
        return Math.min(MAX_FIELD_CROWDING, area[3] * area[3] / (FIELD_RADIUS * FIELD_RADIUS));
    }

    private static double fraction(double value) { return value - Math.floor(value); }
    private static double middleY(Body body) { return body.y() + body.height() * 0.5; }

    private static double chestY(Body body) {
        if (use.mouthPos != null) return use.mouthPos[1];
        return body.y() + body.height() * use.originLevel;
    }

    private static double wideBodyScale(Body body) {
        return Math.max(1, Math.min(MAX_WIDE_BODY_SCALE, body.width() / WIDE_BODY));
    }

    private static double wornScale(Layer layer, double height) {
        return Math.max(layer.minScale, Math.min(BIG_SCALE, height / 1.6));
    }

    private static double girthAround(Body body, double scale) {
        return Math.max(1, Math.min(MAX_GIRTH, (body.width() * 0.625 + RING_CLEARANCE * scale) / (RING_RADIUS * scale)));
    }

    boolean place(Layer layer, int i, double bornAt, double age, HandFx.Shot shot, double[] hit) {
        placedLayer = layer;
        placedIndex = i;
        placedBornAt = bornAt;
        placedAge = age;
        placedShot = shot;
        placedHit = hit;
        Body body = use.user;
        if (use.ownBody != null && (layer.trigger == CHARGE || layer.anchor == FEET || layer.anchor == BODY || layer.anchor == TOP)) {
            body = use.ownBody;
        }
        Body target = use.target;
        Body joined = null;
        if (layer.joinsUserToTarget && use.ownBody != null && body != use.ownBody) joined = target;
        floorY = (shot != null ? shot.floorY : body.y()) + 0.03;
        if (joined != null) body = use.ownBody;
        double unitRadius = baseRadius(layer);
        double userScale;
        if (layer.builtForUserHeight > 0) userScale = body.height() / layer.builtForUserHeight;
        else userScale = Math.max(layer.minScale, Math.min(MAX_USER_SCALE, body.height() / script.height));
        scale = userScale;
        fullScale = 0;
        stretch = 1;
        if (layer.goesAroundBody || layer.growsWithBody || layer.offsetBesideUser != null) {
            girth = girthAround(body, userScale);
        } else {
            girth = 1;
        }

        double[] heading = null;
        switch (layer.anchor) {
            case FEET -> {
                if (use.userStays && use.standingBody != null) body = use.standingBody;
                basePos.set(body.x(), body.y() + 0.03, body.z());
            }
            case BODY -> placeOnBody(layer, body);
            case FRONT -> heading = placeAtMouth(layer, body, shot);
            case SPOT -> {
                if (use.targetPos == null || !placeAtSpot(layer, body, shot, unitRadius)) return false;
            }
            case AREA -> {
                if (shot == null) return false;
                placeInArea(layer, body, shot, unitRadius);
            }
            case DOOR -> {
                if (use.door == null) return false;
                floorY = use.door[1] + 0.03;
                basePos.set(use.door[0], floorY, use.door[2]);
            }
            case FIELD -> {
                if (!placeInField(layer, i, shot)) return false;
            }
            case STRUCK -> {
                if (hit == null || hit.length <= 8 && (use.isStaged || target == null)) return false;
                placeOnStruck(layer, hit.length > 8 ? new Body(hit[4], hit[5], hit[6], hit[7], hit[8]) : target);
            }
            case UNDER -> {
                if (shot == null) return false;
                followShot(shot, (layer.spawnInterval > 0 ? bornAt : now) - shot.startTime);
                basePos.y = floorY;
                scale = shot.radius / unitRadius * growthScale(shot);
            }
            case TOP -> {
                basePos.set(body.x(), body.y() + body.height() * 1.1, body.z());
                if (use.originPart.equals("chest")) basePos.y += chestY(body) - (body.y() + body.height() * use.originLevel);
            }
            default -> {
                if (layer.trigger == DASH) {
                    placeOnDash(body, bornAt);
                    fullScale = scale;
                    if (!faceDive()) faceTowards(null);
                    movePiece(layer, i, age);
                    return true;
                }
                if (hit != null) {
                    basePos.set(hit[1], hit[2] + use.targetLift, hit[3]);
                    floorY = -1e9;
                } else {
                    if (shot == null) return false;
                    heading = placeOnShot(layer, body, shot, unitRadius, (layer.anchor == TRAIL ? bornAt : now) - shot.startTime);
                }
            }
        }

        if (layer.staysInFrontOfTarget && target != null) keepInFront(body, target);
        if (fullScale == 0) fullScale = scale;
        if (layer.builtForHeight > 0 && layer.offset.y > 1) basePos.y += extraHeight(layer);
        if (layer.hangsAbove) {
            if (!use.shots.isEmpty()) basePos.y = use.shots.getFirst().from[1];
            else basePos.y = basePos.y + (target == null ? 0 : target.height()) + HANG_HEIGHT;
        }

        if (layer.maxScale > 0) {
            scale = Math.min(scale, layer.maxScale);
            fullScale = Math.min(fullScale, layer.maxScale);
        }
        if (joined != null) {
            stretch = (Math.hypot(joined.x() - body.x(), joined.z() - body.z()) - body.getFrontReach(0.5, 0.25)) / (JOINED_LENGTH * scale);
        }
        turnPiece(layer, heading);
        if (layer.offsetBesideUser != null) {
            double sideScale = userScale * girth;
            basePos.x += (right.x * layer.offsetBesideUser[0] + forward.x * layer.offsetBesideUser[1]) * sideScale;
            basePos.z += (right.z * layer.offsetBesideUser[0] + forward.z * layer.offsetBesideUser[1]) * sideScale;
            girth = 1;
        }
        movePiece(layer, i, age);
        return layer.homing == null || homeIn(layer, clamp01(age / (layer.life * (1 - layer.lifeRandomness * random(layer, i, 0)))));
    }

    private static void placeOnBody(Layer layer, Body body) {
        basePos.set(body.x(), use.originPart.equals("chest") ? chestY(body) : middleY(body), body.z());
        if (layer.wornAt == null) return;
        basePos.y = body.y() + body.height() * layer.wornAt[0];
        double distance = Math.max(1e-3, offset.sub(eye, basePos).length());
        basePos.add(offset, Math.min(layer.wornAt[1] * body.width() * 0.5, distance * 0.4) / distance);
    }

    // Puts a layer at the Pokemon's mouth and the next one puts it on the shot. Both return which way it's heading, null if it isn't moving
    private double[] placeAtMouth(Layer layer, Body body, HandFx.Shot shot) {
        double[] heading = null;
        if (shot != null && shot.isMoving()) heading = shot.getVelocity(0);
        if (heading != null && (script.isLine || Math.abs(heading[1]) < MaxMoveFx.lengthOf(heading) * 0.8)) {
            basePos.set(now < shot.startTime && use.mouthPos != null ? use.mouthPos : shot.from);
        } else {
            heading = placeInFront(layer, body, heading);
        }
        if (layer.trigger == CHARGE && body.height() < SMALL_BODY_HEIGHT) {
            basePos.y = Math.max(basePos.y, body.y() + 0.03 + ballHalfHeight(CHARGE));
        }
        return heading;
    }

    private double[] placeOnShot(Layer layer, Body body, HandFx.Shot shot, double unitRadius, double shotAge) {
        double[] heading = shot.isMoving() ? shot.getVelocity(shotAge) : null;
        followShot(shot, shotAge);
        if (layer.usesUserSize) scale = BattleMove.getSizeScale(body.width());
        else scale = shot.radius / unitRadius * growthScale(shot);
        if (layer.throwArc != null) return followThrow(layer, shot, shotAge);
        if (use.isBoss && !shot.isRay) keepClearOfBoss(layer, shot);
        else if (!shot.isRay && shot.isMoving() && use.user.height() < SMALL_BODY_HEIGHT) {
            basePos.y = Math.max(basePos.y, floorY + ballHalfHeight(SHOT));
        }
        return heading;
    }

    private static void placeInArea(Layer layer, Body body, HandFx.Shot shot, double unitRadius) {
        basePos.set(shot.from[0], floorY + (use.followsTarget ? use.targetLift : 0), shot.from[2]);
        fullScale = shot.radius / unitRadius;
        scale = shot.growSeconds > 0 ? shot.getRadius(now - shot.startTime) / unitRadius : fullScale;
        if (!layer.centresOnUser) return;

        Body owner = use.ownBody == null ? body : use.ownBody;
        Body target = use.target;
        double reach;
        if (use.looksOrdinary() && target != null) {
            reach = Math.hypot(target.x() - owner.x(), target.z() - owner.z()) + target.width() * 0.5 + 0.4;
        } else {
            reach = Math.hypot(basePos.x - owner.x(), basePos.z - owner.z()) + shot.radius;
        }

        basePos.set(owner.x(), basePos.y, owner.z());
        scale *= reach / shot.radius;
        fullScale *= reach / shot.radius;
    }

    private static void keepInFront(Body body, Body target) {
        double outX = body.x() - target.x(), outZ = body.z() - target.z();
        double distance = Math.hypot(outX, outZ);
        double halfWidth = target.width() * 0.5;
        if (distance > halfWidth && Math.hypot(basePos.x - target.x(), basePos.z - target.z()) < halfWidth) {
            basePos.set(target.x() + outX / distance * halfWidth, basePos.y, target.z() + outZ / distance * halfWidth);
        }
    }

    private void turnPiece(Layer layer, double[] heading) {
        if (layer.snapsToBlocks) {
            basePos.set(Math.round(basePos.x), basePos.y, Math.round(basePos.z));
            forward.set(0, 0, 1);
            updateSideAxes();
        } else if (layer.anchor == DOOR) faceTowards(new double[]{use.door[3], 0, use.door[4]});
        else if (layer.trigger != DASH || !faceDive()) faceTowards(layer.keepsLevel || layer.staysUpright ? null : heading);
    }

    private boolean placeInField(Layer layer, int i, HandFx.Shot shot) {
        double[] area = fieldArea(shot);
        if (area == null) return false;
        double angle = 2 * Math.PI * fraction(i * 0.5698403 + random(layer, 0, 1));
        double distance = area[3] * Math.sqrt(fraction(i * 0.7548777 + random(layer, 0, 3)));
        double x = area[0] + Math.cos(angle) * distance, z = area[2] + Math.sin(angle) * distance;
        double floor = use.floorHeights == null ? area[1] : use.floorHeights.applyAsDouble(x, z);
        if (Double.isNaN(floor)) return false;
        floorY = floor + 0.03;
        basePos.set(x, floorY, z);
        scale = Math.max(1, Math.min(MAX_FIELD_SCALE, area[3] / FIELD_RADIUS / Math.sqrt(fieldCrowding(shot))));
        return true;
    }

    private static void placeOnStruck(Layer layer, Body body) {
        floorY = body.y();
        basePos.set(body.feet());
        scale = (body.width() * 1.5 + 1) / 3;
        if (layer.wornAt == null) return;
        offset.sub(eye, basePos);
        basePos.addHorizontal(offset, layer.wornAt[1] * (body.width() * 0.5 + ARM_MARGIN) / Math.max(1e-3, Math.hypot(offset.x, offset.z)));
        basePos.y += body.height() * layer.wornAt[0];
        scale = wornScale(layer, body.height());
    }

    private double[] placeInFront(Layer layer, Body body, double[] heading) {
        Body target = use.target;
        boolean isDive = layer.trigger == DASH && faceDive();
        if (!isDive) faceTowards(null);
        double distance = body.getFrontReach(0.5, 0.25) + 0.1 * Math.max(1, body.height());
        basePos.set(body.x() + forward.x * distance, body.y() + body.height() * use.originLevel + (isDive ? forward.y * distance : 0),
                body.z() + forward.z * distance);
        if (use.isOrdinaryBattle && !isDive && body != use.ownBody && target != null) {
            basePos.y = Math.min(basePos.y, target.y() + target.height() * 0.6);
        }
        double[] mouth;
        if (layer.trigger == CHARGE && layer.onlyNth > 0 && use.cannonMuzzles != null) {
            mouth = use.cannonMuzzles[(layer.onlyNth - 1) % use.cannonMuzzles.length];
        } else {
            mouth = use.mouthPos;
        }

        if (mouth != null) basePos.set(mouth[0] + forward.x * 0.15, mouth[1], mouth[2] + forward.z * 0.15);
        if (heading != null) return heading;
        if (use.isBoss && layer.trigger == CHARGE) basePos.addHorizontal(forward, bossBallClearance(CHARGE));
        if (target == null || !(use.shoots && !use.originPart.isEmpty()) && !use.originPart.equals("bow")) return null;
        return new double[]{target.x() - basePos.x, middleY(target) - basePos.y, target.z() - basePos.z};
    }

    private static boolean placeAtSpot(Layer layer, Body body, HandFx.Shot shot, double unitRadius) {
        Body target = use.target;
        basePos.set(use.targetPos[0], (target != null ? target.y() : use.targetPos[1]) + 0.03, use.targetPos[2]);
        if (layer.usesShotPosition && shot != null) {
            if (shot.radius < layer.minRadius || shot.radius >= layer.maxRadius) return false;
            basePos.set(shot.from[0], basePos.y, shot.from[2]);
        }

        if (target != null && (layer.staysOnTarget && !(use.isBoss && layer.builtForHeight > 0) || layer.trigger == FALL && !use.isBoss)) {
            basePos.set(target.x(), basePos.y, target.z());
        }
        floorY = basePos.y;
        scale = use.radius > 0 ? use.radius / unitRadius : 1;
        if (isRidingDash(layer)) {
            if (now < use.dashStart) return false;
            basePos.set(body.x(), body.y() - body.height() * 0.15, body.z());
            scale *= wideBodyScale(body);
        } else if (layer.ontoTarget > 0 && target != null && !use.isBoss) {
            basePos.y += target.height() * BACK_HEIGHT;
            scale *= wideBodyScale(target);
        } else if (layer.wornAt != null && target != null) {
            if (layer.usesShotPosition && shot != null
                    && Math.hypot(shot.from[0] - target.x(), shot.from[2] - target.z()) > target.width() * 0.5 + 0.4) {
                return false;
            }
            boolean isBlow = isPassingBlow(layer);
            double dx = eye.x - target.x(), dz = eye.z - target.z();
            double sideways;
            if (isBlow && layer.limbPoints != null) sideways = 0;
            else sideways = layer.wornAt[1] * target.width() * 0.5 / Math.max(1e-3, Math.hypot(dx, dz));
            offset.set(0, 0, 0);
            if (isBlow) offsetPastTarget(target);
            double height;
            if (isBlow) height = Math.min(target.height() * layer.wornAt[0], use.user.height() * 0.85);
            else height = target.height() * layer.wornAt[0];
            basePos.set(target.x() + dx * sideways + offset.x, basePos.y + height, target.z() + dz * sideways + offset.z);
            scale = wornScale(layer, target.height());
            if (isBlow && layer.limbPoints != null) moveInFrontOfLimb(layer, target);
            if (layer.drawStyle == TUBE) {
                girth = layer.goesAroundBody ? girthAround(target, scale) : 1;
            }
        }
        return true;
    }

    private static void placeOnDash(Body body, double bornAt) {
        double[] from = use.dashFrom, to = use.dashTo;
        double end = dashEndTime(use);
        double previousAt = 0;
        double since = bornAt - use.dashStart;
        double progress = clamp01(since / Math.max(1e-3, use.dashSeconds));
        if (use.dashVia == null) {
            if (from == null) placeOnDash(body, body.feet(), body.feet(), 1);
            else placeOnDash(body, from, now > end && to != null ? to : body.feet(),
                    clamp01(since / Math.max(1e-3, Math.min(now, end) - use.dashStart)));
            return;
        }

        for (double[] corner : use.dashVia) {
            double[] next = {corner[1], corner[2], corner[3]};
            if (progress <= corner[0]) {
                placeOnDash(body, from, next, clamp01((progress - previousAt) / Math.max(1e-3, corner[0] - previousAt)));
                return;
            }
            previousAt = corner[0];
            from = next;
        }
        placeOnDash(body, from, to, clamp01((progress - previousAt) / Math.max(1e-3, 1 - previousAt)));
    }

    private static void placeOnDash(Body body, double[] from, double[] to, double progress) {
        floorY = from[1] + (to[1] - from[1]) * progress + 0.03;
        basePos.set(from[0] + (to[0] - from[0]) * progress, floorY - 0.03 + body.height() * 0.5, from[2] + (to[2] - from[2]) * progress);
    }

    private boolean homeIn(Layer layer, double progress) {
        double[] homing = layer.homing;
        Body body = use.target;
        if (layer.onlyNth > 1 && use.shots.size() < layer.onlyNth) return false;

        HandFx.Shot shot = use.shots.isEmpty() ? null : use.shots.get(Math.max(0, layer.onlyNth - 1));
        if (body == null) return true;
        boolean aimsAtShot = shot != null && (layer.onlyNth > 1
                || Math.hypot(shot.from[0] - body.x(), shot.from[2] - body.z()) > body.width() * 0.5);
        double aimX = aimsAtShot ? shot.from[0] : body.x();
        double aimY = middleY(body);
        double aimZ = aimsAtShot ? shot.from[2] : body.z();
        if (homing.length > 4) {
            double sizeScale = shot == null ? 1 : Math.min(BIG_SCALE, shot.radius / script.radius);
            aimX += (right.x * homing[4] + forward.x * homing[6]) * sizeScale;
            aimY = (aimsAtShot ? shot.floorY : body.y()) + homing[5] * sizeScale;
            aimZ += (right.z * homing[4] + forward.z * homing[6]) * sizeScale;
        }

        double poseRight = CardPieces.poseValue(layer, progress, 1) * scale;
        double poseUp = CardPieces.poseValue(layer, progress, 2) * scale;
        double poseForward = CardPieces.poseValue(layer, progress, 3) * scale;
        toTarget.set(aimX - piecePos.x, aimY - piecePos.y, aimZ - piecePos.z).add(right, -poseRight).add(up, -poseUp)
                .add(forward, -poseForward);
        double distance = Math.max(1e-3, toTarget.length());
        toTarget.div(distance);
        piecePos.add(toTarget, Math.pow(clamp01((progress - homing[0]) / Math.max(1e-3, homing[1] - homing[0])), homing[2])
                * Math.max(0, distance - homing[3] * scale));
        if (layer.poseKeys == null) moveDirection.set(toTarget);
        else if (layer.drawStyle == WAKE) shiftPiece(poseRight, poseUp, poseForward);
        return true;
    }

    static void shiftPiece(double toRight, double toUp, double toFront) {
        piecePos.add(offset.combine(right, toRight, up, toUp).add(forward, toFront), 1);
    }

    static void aimAtTarget(double amount) {
        MutableVec axis = offset.cross(ScriptRenderer.top, toTarget);
        double length = axis.length();
        if (length > 1e-4) CardPieces.rotateAxes(axis.div(length), amount * Math.atan2(length, ScriptRenderer.top.dot(toTarget)));
    }

    // Big ones start further out or the boss would be inside its own ball
    private double bossBallClearance(int event) {
        double ballSize = script.ballSizes[event] * scale;
        if (ballSize < 1.2) return 0;
        return ballSize * 0.5 - 0.3;
    }

    private void keepClearOfBoss(Layer layer, HandFx.Shot shot) {
        double ballSize = script.ballSizes[SHOT] * scale;
        double minDistance = bossBallClearance(CHARGE);
        double shotSpeed = MaxMoveFx.lengthOf(shot.velocity);
        if (ballSize < 1.2 || !shot.isMoving()) return;
        if (layer.anchor == HEAD && offset.set(basePos).add(shot.from, -1).length() < minDistance) {
            basePos.set(shot.from[0] + shot.velocity[0] / shotSpeed * minDistance, shot.from[1] + shot.velocity[1] / shotSpeed * minDistance,
                    shot.from[2] + shot.velocity[2] / shotSpeed * minDistance);
        }
        basePos.y = Math.max(basePos.y, floorY + ballSize * 0.47);
    }

    private static void faceTowards(double[] direction) {
        double length = direction == null ? 0 : MaxMoveFx.lengthOf(direction);
        if (length > 1e-6 && use.originPart.equals("palm")) {
            faceAnyWay(direction, length);
            return;
        }

        if (length > 1e-6 && Math.abs(direction[1]) < 0.9 * length) forward.set(direction).div(length);
        else {
            Body body = use.standingBody == null ? use.user : use.standingBody;
            Body target = use.target;
            double[] from = use.dashFrom, to = use.dashTo;
            double dx = 0, dz = 1;
            if (use.isBoss && from != null && to != null && now >= use.dashStart && Math.hypot(to[0] - from[0], to[2] - from[2]) > 1) {
                dx = to[0] - from[0];
                dz = to[2] - from[2];
            } else if (target != null || use.targetPos != null) {
                dx = (target != null ? target.x() : use.targetPos[0]) - body.x();
                dz = (target != null ? target.z() : use.targetPos[2]) - body.z();
            }
            double distance = Math.hypot(dx, dz);
            if (distance < 1e-4) forward.set(0, 0, 1);
            else forward.set(dx, 0, dz).div(use.comesFromBehind && placedLayer.trigger != CHARGE ? -distance : distance);
        }
        updateSideAxes();
    }

    private static void updateSideAxes() {
        double flatLength = Math.hypot(forward.x, forward.z);
        up.cross(right.set(-forward.z / flatLength, 0, forward.x / flatLength), forward);
    }

    private static void faceAnyWay(double[] direction, double length) {
        faceTowards(null);
        forward.set(direction).div(length);
        right.add(forward, -right.dot(forward));
        up.cross(right.div(Math.max(1e-6, right.length())), forward);
    }

    private static boolean isPassingBlow(Layer layer) {
        return layer.trigger == FALL && layer.wornAt != null && layer.wornAt[1] > 0 && use.isStaged && use.dashFrom != null
                && use.dashTo != null;
    }

    private static void offsetPastTarget(Body target) {
        double x = target.x() - use.dashFrom[0], z = target.z() - use.dashFrom[2];
        double length = Math.max(1e-3, Math.hypot(x, z));
        double sideways = ((use.dashTo[2] - use.dashFrom[2]) * x - (use.dashTo[0] - use.dashFrom[0]) * z) / length;
        if (Math.abs(sideways) > target.width() / 2) offset.set(-z / length * sideways, 0, x / length * sideways);
    }

    // Closer to the camera or the arm or leg they hit with covers it
    private static void moveInFrontOfLimb(Layer layer, Body target) {
        Body user = use.user;
        double forwardX = target.x() - use.dashFrom[0], forwardZ = target.z() - use.dashFrom[2];
        double length = Math.max(1e-3, Math.hypot(forwardX, forwardZ));
        double toFront = layer.offset.z * (layer.maxScale > 0 ? Math.min(scale, layer.maxScale) : scale);
        forwardX /= length;
        forwardZ /= length;
        double hitX = basePos.x + forwardX * toFront, hitZ = basePos.z + forwardZ * toFront;
        double nearest = 1e9;
        double furthest = 0;
        offset.set(eye.x - hitX, eye.y - basePos.y, eye.z - hitZ);
        double eyeDistance = Math.max(1e-3, offset.length());
        offset.div(eyeDistance);
        double clearDistance = (Math.abs(offset.x) + Math.abs(offset.z)) * target.width() * 0.6
                + Math.abs(offset.y) * target.height() * 0.4 + 0.3;
        for (double[] point : layer.limbPoints) {
            double x = user.x() + (-forwardZ * point[0] + forwardX * point[2]) * user.height() - hitX;
            double y = user.y() + point[1] * user.height() - basePos.y;
            double z = user.z() + (forwardX * point[0] + forwardZ * point[2]) * user.height() - hitZ;
            double nearness = x * offset.x + y * offset.y + z * offset.z;
            nearest = Math.min(nearest, nearness);
            furthest = Math.max(furthest, nearness);
        }
        basePos.add(offset, Math.min(nearest - 0.12 > clearDistance ? nearest - 0.12 : Math.max(clearDistance, furthest + 0.25),
                eyeDistance * 0.5));
    }

    private static boolean faceDive() {
        double[] from = use.dashFrom, to = use.dashTo;
        if (from == null || to == null) return false;
        double x = to[0] - from[0], y = to[1] - from[1], z = to[2] - from[2];
        double flatLength = Math.hypot(x, z);
        if (y > -MIN_DIVE_DROP || -y < 0.5 * flatLength) return false;
        faceTowards(null);
        if (flatLength < 0.05 * -y) forward.set(forward.x * 0.05 * -y, y, forward.z * 0.05 * -y);
        else forward.set(x, y, z);
        forward.div(forward.length());
        updateSideAxes();
        return true;
    }

    private static void movePiece(Layer layer, int i, double age) {
        boolean upright = layer.volume == VOLUME_UPRIGHT_RING || layer.volume == VOLUME_SPIRAL || layer.volume == VOLUME_EXACT_UPRIGHT_RING;
        boolean isUnslowed = layer.speedKept >= 0.9999;
        placeAtStart(layer, i, upright);
        push.set(layer.push);
        if (layer.pushSpread > 0) {
            double spreadSize = 2 * layer.pushSpread;
            push.add(velocity.set(random(layer, i, 5) - 0.5, random(layer, i, 6) - 0.5, random(layer, i, 7) - 0.5).mul(spreadSize)
                    .mul(layer.push.length()), 1);
        }

        velocity.set(moveDirection).mul(layer.speed).add(push, 1).mul(layer.hasEvenSpeed ? 1 : 1 - 0.3 * random(layer, i, 4));
        double frames = age * FPS;
        double slowdown = 1;
        if (!isUnslowed) slowdown = Math.pow(layer.speedKept, frames);
        double movedFrames = frames;
        if (!isUnslowed) movedFrames = (1 - slowdown) / (1 - layer.speedKept);
        double fall = 0;
        if (layer.gravity != 0) {
            fall = layer.gravity
                * (isUnslowed ? 0.5 * frames * frames : (frames - movedFrames) / (1 - layer.speedKept));
        }

        offset.add(velocity, movedFrames);
        velocity.mul(slowdown);
        if (layer.orbitSpeed != 0) {
            double cos = Math.cos(layer.orbitSpeed * age), sin = Math.sin(layer.orbitSpeed * age);
            double turnPerFrame = layer.orbitSpeed / FPS;
            double x = offset.x;
            if (upright) {
                offset.set(x * cos - offset.y * sin, x * sin + offset.y * cos, offset.z);
                velocity.set(-offset.y * turnPerFrame, offset.x * turnPerFrame, velocity.z);
            } else {
                offset.set(x * cos - offset.z * sin, offset.y, x * sin + offset.z * cos);
                velocity.set(-offset.z * turnPerFrame, velocity.y, offset.x * turnPerFrame);
            }
        }

        offset.set(offset.x * girth + layer.offset.x, offset.y + layer.offset.y * (layer.growsWithBody ? girth : 1),
                offset.z * girth * stretch + layer.offset.z);
        if (use.isOrdinaryBattle && use.dashTo != null) offset.z += layer.offsetAfterDash;
        piecePos.set(basePos).add(push.combine(right, offset.x, up, offset.y).add(forward, offset.z), scale);
        piecePos.y -= fall * scale;
        if (velocity.dot(velocity) < 1e-12) velocity.set(moveDirection);
        moveDirection.combine(right, velocity.x, up, velocity.y).add(forward, velocity.z);
        if (layer.gravity != 0) moveDirection.y -= layer.gravity * (isUnslowed ? frames : movedFrames);
        moveDirection.div(moveDirection.length());
        if (layer.fallFrom > 0 && !isRidingDash(layer)) {
            dropFromAbove(layer, 1 - Math.pow(clamp01(age / (layer.life * (1 - layer.lifeRandomness * random(layer, i, 0)))),
                    layer.fallEasing));
        }
        if (layer.stopsAtFloor && piecePos.y < floorY + 0.08 * scale) piecePos.y = floorY + 0.08 * scale;
    }

    private static void placeAtStart(Layer layer, int i, boolean upright) {
        double random1 = random(layer, i, 1);
        double random2 = random(layer, i, 2) * 2 - 1;
        double random3 = random(layer, i, 3);
        double distance = 1;
        double angle = switch (layer.volume) {
            case VOLUME_SPACED_RING -> 2 * Math.PI * (layer.count > 1 ? i % layer.count + 0.35 * random1 : random1)
                    / Math.max(1, layer.count);
            case VOLUME_STAR -> STAR_ARM_ANGLES[i % 5];
            case VOLUME_SPIRAL -> 2 * Math.PI * (i % layer.countAtOnce) / layer.countAtOnce + i / layer.countAtOnce * layer.helixAngle;
            case VOLUME_EXACT_RING, VOLUME_EXACT_UPRIGHT_RING -> 2 * Math.PI * (layer.phase + (double) (i % layer.count) / layer.count);
            default -> 2 * Math.PI * random1;
        };
        if (upright || layer.volume == VOLUME_STAR) moveDirection.set(Math.cos(angle), Math.sin(angle), 0);
        else moveDirection.set(Math.cos(angle), 0, Math.sin(angle));
        switch (layer.volume) {
            case VOLUME_RING, VOLUME_SPACED_RING, VOLUME_DISC -> {
                distance = layer.volume == VOLUME_DISC ? Math.sqrt(random3) : 1;
                offset.set(moveDirection.x * layer.volumeSize.x * distance, random2 * layer.volumeSize.y,
                        moveDirection.z * layer.volumeSize.z * distance);
            }
            case VOLUME_BOX -> offset.set((random1 * 2 - 1) * layer.volumeSize.x, random2 * layer.volumeSize.y,
                    (random3 * 2 - 1) * layer.volumeSize.z);
            case VOLUME_STAR -> {
                distance = (i / 5 + 0.6) / Math.max(1, layer.count / 5) * STAR_ARM_LENGTHS[i % 5];
                offset.set(moveDirection.x * distance * layer.volumeSize.x, moveDirection.y * distance * layer.volumeSize.x, 0);
            }
            case VOLUME_UPRIGHT_RING, VOLUME_SPIRAL, VOLUME_EXACT_RING, VOLUME_EXACT_UPRIGHT_RING ->
                    offset.set(moveDirection.x * layer.volumeSize.x, moveDirection.y * layer.volumeSize.x,
                            moveDirection.z * layer.volumeSize.z);
            default -> {
                if (layer.volume == VOLUME_BALL) distance = Math.cbrt(random3);
                double flatLength = Math.sqrt(1 - random2 * random2);
                moveDirection.set(moveDirection.x * flatLength, random2, moveDirection.z * flatLength);
                offset.set(moveDirection.x * layer.volumeSize.x * distance, moveDirection.y * layer.volumeSize.y * distance,
                        moveDirection.z * layer.volumeSize.z * distance);
            }
        }
    }

    private static void dropFromAbove(Layer layer, double remaining) {
        Body target = use.target;
        double height = (target == null ? 2 : target.height()) + layer.fallFrom * scale;
        double slant = Math.max(0, layer.slant);
        double slantLength = Math.sqrt(1 + slant * slant);
        piecePos.addHorizontal(forward, -(slant * height * remaining)).y += height * remaining;
        moveDirection.set(forward.x * slant / slantLength, -1 / slantLength, forward.z * slant / slantLength);
        if (layer.ontoTarget > 0 && target != null && !use.isBoss) piecePos.y -= target.height() * BACK_HEIGHT * remaining;
    }

    static double keyframeValue(double[][] keyframes, double time, int column) {
        if (time <= keyframes[0][0]) return keyframes[0][column];
        for (int i = 1; i < keyframes.length; i++) {
            double[] before = keyframes[i - 1];
            double[] after = keyframes[i];
            if (time <= after[0]) {
                return before[column] + (after[column] - before[column]) * (time - before[0]) / Math.max(1e-6, after[0] - before[0]);
            }
        }
        return keyframes[keyframes.length - 1][column];
    }
}
