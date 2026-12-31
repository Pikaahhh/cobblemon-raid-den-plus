package dev.raiddenplus.megafight;

import dev.raiddenplus.maxmove.MaxMoveFx;
import dev.raiddenplus.maxmove.MaxMoveFx.Body;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

final class BattleStage {
    enum Result {
        HIT, MISS, BLOCKED
    }

    record Target(Body body, Result result) {}

    record Hit(double time, int targetIndex, double[] point) {}

    private static final double HEAD_LEVEL = 0.9;
    private static final double FACE_LEVEL = 0.85;
    private static final double CHEST_LEVEL = 0.68;
    private static final double NORMAL_GAP_BLOCKS = 4.6;
    private static final double MIN_LIFT_SECONDS = 1;
    private static final double MIN_FIELD_RADIUS = 9;
    private static final double MAX_FIELD_RADIUS = 20;
    private static final double FIELD_MARGIN = 4;
    private static final double TRAINER_FIELD_MARGIN = 1.5;
    private static final double TRAINER_RANGE = 14;

    final BattleMove move;
    final double hitTime;
    final double releaseTime;
    final double loopSeconds;
    final double leadSeconds;
    final double radius;
    final int movePart;
    final List<HandFx.Shot> shots = new ArrayList<>();
    final List<Hit> hits = new ArrayList<>();

    double[] spot;
    boolean isBesideTarget;
    boolean liftsTarget;
    @Nullable UserPath userPath, carriedPath, userReaction;
    UserPath[] targetReactions = {};
    @Nullable Function<Body, UserPath> reactionForAll;

    private final double normalReleaseTime;
    private final double gatherSeconds;
    private final double flightSeconds;
    private final boolean isSplitMove;
    private final boolean hasEffectOnTarget;
    private final boolean userLeaves;

    private boolean holdsReaction;
    private boolean makesContact;

    private final Body user;
    private final List<Target> targets;
    private final double[] direction;
    private final double[] origin;

    BattleStage(BattleMove battleMove, double scriptRadius, Body user, List<Target> allTargets, @Nullable Body foe, double hitAt, int part,
            int timesHit) {
        move = battleMove;
        this.user = user;
        targets = allTargets;
        this.hitTime = hitAt;
        this.movePart = part;
        userLeaves = battleMove.userMovement.leavesField() && battleMove.staysAway;
        isSplitMove = BattleParts.hasSeparateParts(battleMove.id) && part != UserPath.WHOLE_MOVE;
        boolean lingers = isSplitMove && BattleParts.DELAYED_EFFECTS.contains(battleMove.id);
        boolean isComing = part == UserPath.COME_ONLY;
        boolean hasNoTargets = allTargets.isEmpty();
        boolean isGoing = part == UserPath.GO_ONLY && !lingers;
        hasEffectOnTarget = !isGoing;
        gatherSeconds = BattleParts.getGatherTime(battleMove, null);
        if (isComing && !userLeaves && !isSplitMove) leadSeconds = BattleParts.getLeadTime(gatherSeconds);
        else leadSeconds = 0;
        int pathPart = part;
        if (lingers && !isComing || isComing && !userLeaves) pathPart = UserPath.WHOLE_MOVE;
        int hitCount = Math.max(1, timesHit > 0 ? timesHit : battleMove.hitCount);
        Target firstTarget = hasNoTargets ? new Target(user, Result.HIT) : allTargets.getFirst();
        Body firstBody = firstTarget.body;
        Body facedBody = hasNoTargets ? foe : firstBody;
        boolean hitsFirst = !hasNoTargets && firstTarget.result == Result.HIT;
        double originDistance = user.width() / 2 + 0.2;
        double fixedRelease;
        if (isComing && !userLeaves) fixedRelease = -1;
        else fixedRelease = battleMove.releaseTime;
        double returnDelay = 0;
        if (battleMove.effectPath == BattleMove.EffectPath.BETWEEN) returnDelay = battleMove.outwardDelay;
        direction = directionTo(user, facedBody);
        origin = new double[]{user.x() + direction[0] * originDistance, user.y() + user.height() * getOriginLevel(),
                user.z() + direction[1] * originDistance};
        radius = battleMove.getRadius(scriptRadius, user, firstBody);
        if (lingers && isComing) {
            releaseTime = 0.1;
        } else {
            releaseTime = battleMove.getReleaseTime(hitAt, hasNoTargets ? 0 : getGap(user, firstBody), hasNoTargets, fixedRelease);
        }

        if (lingers && isComing) normalReleaseTime = releaseTime;
        else if (fixedRelease >= 0) {
            normalReleaseTime = fixedRelease;
        } else {
            normalReleaseTime = battleMove.getReleaseTime(battleMove.getHitTime(NORMAL_GAP_BLOCKS), NORMAL_GAP_BLOCKS, hasNoTargets,
                    fixedRelease);
        }

        flightSeconds = Math.max(0.05, hitAt - releaseTime - returnDelay);
        if (!isGoing || userLeaves) {
            userPath = UserPath.create(battleMove, user, facedBody, hitAt, releaseTime, pathPart,
                    hasNoTargets || firstTarget.result != Result.MISS, hasNoTargets || hitsFirst, hitCount);
        }
        if (battleMove.carriesTarget && !hasNoTargets && userPath != null) {
            carriedPath = UserPath.createCarried(battleMove, user, hitAt, pathPart);
        }
        if (isGoing) {
            loopSeconds = isSplitMove ? 0.5 : 0;
            if (isSplitMove || battleMove.carriesTarget && !hasNoTargets) spot = firstBody.feet();
            return;
        }

        if (lingers && isComing) {
            userPath = carriedPath = null;
            loopSeconds = 0.5;
            spot = user.feet();
            return;
        }

        if (hasNoTargets && battleMove.effectPath == BattleMove.EffectPath.FIELD && foe != null) spot = foe.feet();
        else spot = firstBody.feet();
        makesContact = battleMove.effectPath == BattleMove.EffectPath.CONTACT && !hasNoTargets;
        isBesideTarget = makesContact && (userPath == null || battleMove.userMovement == BattleMove.UserMovement.SPIN
                && battleMove.spinTurns != Math.rint(battleMove.spinTurns));
        addReactions(facedBody, hitsFirst, hitCount);
        loopSeconds = Math.max(Math.max(0.3, returnDelay), Math.max(battleMove.effectSeconds, (hitCount - 1) * battleMove.hitInterval));
        for (int hitIndex = 0; hitIndex < hitCount; hitIndex++) addHit(hitIndex, hitCount, firstTarget, facedBody);
    }

    private void addReactions(@Nullable Body facedBody, boolean hitsFirst, int hitCount) {
        TargetMoves.Reaction reaction = TargetMoves.getReaction(move);
        if (hitsFirst && carriedPath == null && (move.liftHeight > 0 || move.twirlsTarget && reaction == null)) {
            liftsTarget = true;
            if (move.liftHeight <= 0) {
                carriedPath = UserPath.createTwirl(user, targets.getFirst().body, hitTime);
            } else {
                carriedPath = UserPath.createLifted(move.liftHeight, user, targets.getFirst().body, releaseTime,
                    releaseTime + Math.max(move.effectSeconds, MIN_LIFT_SECONDS) + 0.25);
            }
        }

        if (carriedPath == null && reaction != null) {
            double lastHitTime = hitTime + (hitCount - 1) * move.hitInterval;
            targetReactions = targets.stream().map(target -> target.result == Result.HIT
                    ? TargetMoves.createPath(reaction, user, target.body, lastHitTime) : null).toArray(UserPath[]::new);
            if (reaction.affectsEveryone()) reactionForAll = targetBody -> TargetMoves.createPath(reaction, user, targetBody, hitTime);
            else if (targets.isEmpty() && userPath == null
                    && (move.effectPath == BattleMove.EffectPath.SELF || move.effectPath == BattleMove.EffectPath.ALLY)) {
                userReaction = TargetMoves.createPath(reaction, facedBody == null ? user : facedBody, user, hitTime);
            }
            holdsReaction = reaction.holdsEnd();
        }
    }

    private void addHit(int hitIndex, int hitCount, Target firstTarget, @Nullable Body facedBody) {
        double delay = hitIndex * move.hitInterval;
        double startTime = releaseTime + delay;
        double[] offset = getSpreadOffset(move.spreadRadius, hitIndex, hitCount);
        switch (move.effectPath) {
            case FIELD -> {
                double[] fieldSpot = getFieldSpot(facedBody);
                addPlacedShot(startTime, fieldSpot[0] + offset[0], fieldSpot[1] + 0.5, fieldSpot[2] + offset[1], radius, 0, user);
            }
            case SELF -> addPlacedShot(startTime, user.x() + offset[0], user.y() + 0.5, user.z() + offset[1], radius, 1, user);
            case AROUND -> addPlacedShot(startTime, user.x(), user.y() + 0.5, user.z(),
                    targets.isEmpty() ? radius : BattleMove.getRadiusAround(radius, user, firstTarget.body), 1, user);
            case WAVE, LINE -> addLineShot(firstTarget, delay);
            default -> {
                for (Target target : targets.isEmpty() ? List.of(firstTarget) : targets) addTargetShot(target, delay, offset);
            }
        }

        for (int i = 0; i < targets.size() && move.effectPath != BattleMove.EffectPath.FIELD
                && move.effectPath != BattleMove.EffectPath.SELF; i++) {
            Body targetBody = targets.get(i).body;
            double edgeDistance = targetBody.width() * 0.5 * getTargetSide();
            double[] point = {targetBody.x() - direction[0] * edgeDistance + offset[0], targetBody.y() + targetBody.height() / 2,
                    targetBody.z() - direction[1] * edgeDistance + offset[1]};
            if (targets.get(i).result == Result.HIT) hits.add(new Hit(hitTime + delay, i, point));
        }

        if (targets.isEmpty() && move.effectPath != BattleMove.EffectPath.FIELD) {
            hits.add(new Hit(hitTime + delay, -1, user.atHeight(0.5)));
        }
    }

    void cancelMovement() {
        userPath = null;
        if (!liftsTarget) carriedPath = null;
        isBesideTarget = makesContact;
    }

    private int getTargetSide() {
        return move.hitsFromBehind ? -1 : 1;
    }

    private void addLineShot(Target target, double delay) {
        Body body = target.body;
        double sideOffset = 0;
        if (target.result == Result.MISS) sideOffset = body.width() / 2 + radius + 0.4;
        double x = body.x() - direction[1] * sideOffset;
        double z = body.z() + direction[0] * sideOffset;
        double middleY = body.y() + body.height() / 2;
        double seconds = BattleMove.BEAM_TIME + move.effectSeconds;
        double startTime = releaseTime + delay;
        if (move.origin.equals("palm")) {
            double depth = 0;
            if (body.height() > user.height() / 2) depth = body.width() / 2;
            double originDistance = Math.min(user.width() / 2 + 0.2, Math.hypot(body.x() - user.x(), body.z() - user.z()) / 2);
            double[] palm = {user.x() + direction[0] * originDistance, user.y() + user.height() * getOriginLevel(),
                    user.z() + direction[1] * originDistance};
            addShot(startTime, palm, velocityBetween(palm, new double[]{x - direction[0] * depth, middleY, z - direction[1] * depth},
                    seconds), seconds, -1, user);
            return;
        }

        double dx = x - origin[0], dz = z - origin[2];
        double distance = Math.hypot(dx, dz);
        if (move.effectPath == BattleMove.EffectPath.WAVE) {
            double share = Math.max(0.1, (distance - body.width() / 2) / Math.max(0.1, distance)) / flightSeconds;
            double riseY = origin[1] + (body.y() - user.y()) - origin[1];
            double missedFor = sideOffset > 0 ? 1.5 : 1;
            double hitAt = sideOffset > 0 ? -1 : hitTime + delay;
            addShot(startTime, origin.clone(), new double[]{dx * share, riseY * share, dz * share}, flightSeconds * missedFor, hitAt, user);
            return;
        }

        double share = (distance + body.width() / 2 + 1) / Math.max(0.1, distance);
        double fallY = move.origin.isEmpty() ? 0 : middleY - origin[1];
        // One shot for each cannon
        for (int i = move.origin.equals("cannons") ? 2 : 1; i > 0; i--) {
            addShot(startTime, origin.clone(), new double[]{dx * share / seconds, fallY * share / seconds, dz * share / seconds},
                    seconds, -1, user);
        }
    }

    private void addTargetShot(Target target, double delay, double[] offset) {
        Body body = target.body;
        boolean isMiss = target.result == Result.MISS;
        boolean isBlocked = target.result == Result.BLOCKED;
        double sideOffset = 0;
        if (isMiss) sideOffset = body.width() / 2 + 0.8;
        double x = body.x() - direction[1] * sideOffset + offset[0];
        double z = body.z() + direction[0] * sideOffset + offset[1];
        double middleY = body.y() + body.height() / 2;
        double startTime = releaseTime + delay;
        double hitAt = isMiss ? -1 : hitTime + delay;
        double[] front = {x - direction[0] * body.width() * 0.4, middleY, z - direction[1] * body.width() * 0.4};
        switch (move.effectPath) {
            case CONTACT -> {
                if (isBlocked && move.userMovement != BattleMove.UserMovement.DIVES) return;
                double depth = 0;
                if (body != user) depth = body.width() * 0.3 * getTargetSide();
                addPlacedShot(hitTime - BattleMove.CONTACT_TIME + delay, x - direction[0] * depth, middleY, z - direction[1] * depth,
                        radius, 2, body);
            }
            case ON, ALLY -> {
                if (!isMiss && !isBlocked) addPlacedShot(startTime, x, body.y() + 0.5, z, radius, 2, body);
            }
            case RISES -> addPlacedShot(hitTime - BattleMove.RISE_TIME + delay, x, body.y() + 0.5, z, radius, 2, body);
            case FALLS -> {
                double headY = body.y() + body.height() * HEAD_LEVEL;
                double fallSpeed = -move.dropHeight / flightSeconds;
                double landingY;
                if (!isMiss && Math.hypot(offset[0], offset[1]) <= body.width() / 2) landingY = headY;
                else landingY = body.y();
                if (move.fallsStraightDown && isMiss) {
                    double startY = headY + move.dropHeight;
                    double fallSeconds = flightSeconds * (startY - landingY) / move.dropHeight;
                    double[] speed = {(x - body.x() - offset[0]) / fallSeconds, fallSpeed, (z - body.z() - offset[1]) / fallSeconds};
                    addShot(startTime, new double[]{body.x() + offset[0], startY, body.z() + offset[1]}, speed, fallSeconds, hitAt, body);
                } else addShot(startTime, new double[]{x, landingY + move.dropHeight, z}, new double[]{0, fallSpeed, 0}, flightSeconds,
                        hitAt, body);
            }
            case THROWN -> {
                addShot(startTime, origin.clone(), velocityBetween(origin, front, flightSeconds),
                        isMiss ? flightSeconds * 1.6 : flightSeconds, hitAt, user);
                double distance = Math.hypot(front[0] - origin[0], front[2] - origin[2]);
                if (move.arcHeight > 0) shots.getLast().setArc(Math.min(move.arcHeight, 0.35 * distance), flightSeconds);
            }
            case BETWEEN -> {
                if (isMiss || isBlocked) return;
                double[] userSide = {user.x() + direction[0] * user.width() * 0.4, user.y() + user.height() / 2,
                        user.z() + direction[1] * user.width() * 0.4};
                boolean onlyComesBack = move.direction.equals("back");
                double seconds = flightSeconds;
                if (onlyComesBack) {
                    seconds = Math.max(0.2, MaxMoveFx.lengthOf(MaxMoveFx.sub(front, userSide)) / move.speed);
                }
                double[] velocity = velocityBetween(userSide, front, seconds);
                if (!onlyComesBack) {
                    addShot(startTime + move.outwardDelay, userSide, velocity, seconds, startTime + move.outwardDelay + seconds, user);
                }
                if (!move.direction.equals("there")) {
                    addShot(startTime, front, MaxMoveFx.mul(velocity, -1), seconds, startTime + seconds, body);
                }
            }
            default -> {
            }
        }
    }

    private static double[] velocityBetween(double[] from, double[] to, double seconds) {
        return MaxMoveFx.mul(MaxMoveFx.sub(to, from), 1 / seconds);
    }

    private void addShot(double startTime, double[] from, double[] velocity, double seconds, double hitAt, Body groundBody) {
        HandFx.Shot shot = new HandFx.Shot(-1 - shots.size(), startTime, from, velocity, radius, seconds, 0, groundBody.y(), false);
        shot.hitTime = hitAt;
        shot.isRay = move.effectPath == BattleMove.EffectPath.LINE && move.effectSeconds > 0.4;
        shots.add(shot);
    }

    private void addPlacedShot(double startTime, double x, double y, double z, double shotRadius, int rider, Body body) {
        HandFx.Shot shot = new HandFx.Shot(-1 - shots.size(), startTime, new double[]{x, y, z}, new double[3], shotRadius,
                move.effectSeconds, 0, body.y(), true);
        if (rider == 1 && move.follows.equals("user") || rider == 2 && move.follows.equals("target")) {
            shot.follow(rider, x - body.x(), y - body.y(), z - body.z());
        }
        shots.add(shot);
    }

    private double[] getFieldSpot(@Nullable Body foe) {
        double distance = user.width() / 2 + 0.8;
        if (move.fieldSide.equals("own")) {
            return new double[]{user.x() + direction[0] * distance, user.y(), user.z() + direction[1] * distance};
        }
        if (foe == null) return user.feet();
        if (move.fieldSide.equals("foe")) return foe.feet();
        return new double[]{(user.x() + foe.x()) / 2, (user.y() + foe.y()) / 2, (user.z() + foe.z()) / 2};
    }

    private static double[] getSpreadOffset(double spreadRadius, int index, int count) {
        if (spreadRadius <= 0 || count < 2) return new double[2];
        double distance = spreadRadius * Math.sqrt((double) index / (count - 1));
        double angle = index * 2.39996;
        return new double[]{Math.cos(angle) * distance, Math.sin(angle) * distance};
    }

    static double[] directionTo(@Nullable Body from, @Nullable Body to) {
        double dx = 0;
        double dz = 0;
        if (to != null) {
            dx = to.x() - from.x();
            dz = to.z() - from.z();
        }
        double length = Math.hypot(dx, dz);
        if (length > 1e-3) return new double[]{dx / length, dz / length};
        return new double[]{0, 1};
    }

    private double getOriginLevel() {
        return switch (move.origin) {
            case "", "cannons" -> 0.5;
            case "chest" -> CHEST_LEVEL;
            default -> FACE_LEVEL;
        };
    }

    static double getGap(Body user, Body target) {
        return Math.max(0, Math.hypot(target.x() - user.x(), target.z() - user.z()) - (user.width() + target.width()) / 2 - 0.2);
    }

    static double[] getFieldCircle(List<Body> all, List<double[]> trainers) {
        double x = 0;
        double y = 0;
        double z = 0;
        double radius = MIN_FIELD_RADIUS;
        for (Body body : all) {
            x += body.x() / all.size();
            y += body.y() / all.size();
            z += body.z() / all.size();
        }
        for (Body body : all) radius = Math.max(radius, Math.hypot(body.x() - x, body.z() - z) + FIELD_MARGIN);
        for (double[] trainer : trainers) {
            double distance = Math.hypot(trainer[0] - x, trainer[2] - z);
            if (distance < TRAINER_RANGE) radius = Math.max(radius, distance + TRAINER_FIELD_MARGIN);
        }
        return new double[]{x, y, z, Math.min(MAX_FIELD_RADIUS, radius)};
    }

    HandFx.Use createUse(HandFx.Effect effect, long seed) {
        boolean around = move.effectPath == BattleMove.EffectPath.AROUND || move.effectPath == BattleMove.EffectPath.FIELD;
        HandFx.Use use = new HandFx.Use(move.effectName, 0, move.type, false, false, around, seed, effect);
        use.isStaged = true;
        use.originPart = move.origin;
        use.originLevel = getOriginLevel();
        use.comesFromBehind = move.hitsFromBehind;
        use.liftsTarget = liftsTarget;
        use.holdsReaction = holdsReaction;
        use.followsTarget = move.follows.equals("target");
        use.targetPos = spot;
        use.radius = radius;
        use.isBesideTarget = isBesideTarget && !move.effectName.equals(move.id);
        use.userStays = userPath != null && move.feet.equals("stay");
        use.movePart = movePart;
        if (!hasEffectOnTarget) {
            if (userLeaves) {
                use.chargeSeconds = use.stopTime = hitTime;
            } else if (isSplitMove) {
                use.chargeSeconds = use.releaseTime = gatherSeconds;
                use.loopSeconds = loopSeconds;
            } else {
                use.settle(gatherSeconds);
            }
            return use;
        }

        use.leadSeconds = leadSeconds;
        use.isSplitMove = isSplitMove && movePart == UserPath.COME_ONLY;
        use.chargeSeconds = use.releaseTime = leadSeconds + releaseTime;
        use.normalReleaseTime = leadSeconds + normalReleaseTime;
        use.loopSeconds = loopSeconds;
        use.isReturning = movePart == UserPath.COME_ONLY && userLeaves;
        use.isBeam = move.effectPath == BattleMove.EffectPath.LINE;
        use.shoots = use.isBeam || move.effectPath == BattleMove.EffectPath.THROWN;
        for (HandFx.Shot shot : shots) use.shots.add(shot.delayedBy(leadSeconds));
        for (Hit hit : hits) {
            double[] point = hit.point;
            Body body = null;
            if (hit.targetIndex >= 0) body = targets.get(hit.targetIndex).body;
            use.hits.add(body == null ? new double[]{leadSeconds + hit.time, point[0], point[1], point[2]}
                    : new double[]{leadSeconds + hit.time, point[0], point[1], point[2], body.x(), body.y(), body.z(), body.height(),
                    body.width()});
        }

        use.setDash(userPath);
        if (userPath != null) use.door = userPath.holePos;
        return use;
    }
}
