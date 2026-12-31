package dev.raiddenplus.megafight;

import dev.raiddenplus.maxmove.MaxMoveFx.Body;
import dev.raiddenplus.maxmove.MaxMoveFx.Painter;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleBinaryOperator;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;

final class HandFx {
    static final int STAR_Y = 58;
    static final int BLADE = 60;
    static final int TWINKLE = 61;
    static final int FLAKE = 253;
    static final int ARC = 254;
    static final int FIRST_BOSS_MOVE_NUMBER = 2000;
    static final int ABSOL_DARK_PULSE = 2399;

    static final int T_FIGHTING = 1;
    static final int T_FLYING = 2;
    static final int T_POISON = 3;
    static final int T_GROUND = 4;
    static final int T_ROCK = 5;
    static final int T_BUG = 6;
    static final int T_GHOST = 7;
    static final int T_STEEL = 8;
    static final int T_FIRE = 9;
    static final int T_WATER = 10;
    static final int T_GRASS = 11;
    static final int T_ELECTRIC = 12;
    static final int T_PSYCHIC = 13;
    static final int T_ICE = 14;
    static final int T_DRAGON = 15;
    static final int T_DARK = 16;
    static final int T_FAIRY = 17;

    static final double FADE_OUT_SECONDS = 1.2;
    static final double MAX_RELEASE_WAIT = 3;
    static final String STUN = "stun";
    private static final String BIG_FIELD = "bigfield";
    private static final String SECOND_LOOK_SUFFIX = "@second";
    private static final int[] DARK_COLOURS = {0x9A9280, 0xA0461A, 0x4A84C0, 0x5C1C80, 0x6E4E24, 0x5E5034, 0x4E7010, 0x3A2470, 0x5A6678,
            0xB02A08, 0x1846A8, 0x22700E, 0xB08A00, 0xA0245C, 0x3A90C0, 0x2E22A0, 0x4A0820, 0xC04A90};

    static final class Shot {
        final int id;
        final double startTime;
        final double radius;
        final double life;
        final double growSeconds;
        final double floorY;
        final double[] from;
        final double[] velocity;
        final boolean isArea;
        // Every time the beam gets turned while it's firing. Start time, how long it takes, which spot it ends up on
        final List<double[]> beamTurns = new ArrayList<>(0);
        double hitTime = -1, travelSeconds; // hitTime stays -1 until it hits something
        boolean isRay;
        boolean hasLeftModel;
        private double[] originalFrom;
        private double[] originalVelocity;
        private double[] hitboxFrom;
        private double[] hitboxVelocity;
        private double[] riderOffset;
        private double arcHeight;
        private double arcSeconds = 1;
        private double growStart = Double.NaN;
        private boolean wasDrawn;
        private int ridesOn; // What it moves along with, 1 is the user and 2 is the target

        Shot(int id, double startTime, double[] from, double[] velocity, double radius, double life, double growSeconds, double floorY,
                boolean isArea) {
            this.id = id;
            this.startTime = startTime;
            this.from = from;
            this.velocity = velocity;
            this.radius = radius;
            this.life = life;
            this.growSeconds = growSeconds;
            this.floorY = floorY;
            this.isArea = isArea;
        }

        private Shot copy(double startTime, double hitTime, double floorY) {
            Shot shot = new Shot(id, startTime, from, velocity, radius, life, growSeconds, floorY, isArea);
            shot.hitTime = hitTime;
            shot.isRay = isRay;
            shot.ridesOn = ridesOn;
            shot.riderOffset = riderOffset;
            shot.setArc(arcHeight, arcSeconds);
            return shot;
        }

        Shot withFloor(double floorY) { return copy(startTime, hitTime, floorY); }

        Shot delayedBy(double seconds) {
            if (seconds == 0) return this;
            return copy(startTime + seconds, hitTime < 0 ? hitTime : hitTime + seconds, floorY);
        }

        double getGrownShare(boolean growsAlong, double now) {
            if (Double.isNaN(growStart) && growsAlong) {
                if (wasDrawn && now - startTime > 0.12) growStart = now;
                else growStart = now - 1;
            }
            wasDrawn = true;
            if (Double.isNaN(growStart)) return 0;
            return clamp01(Math.ceil((now - growStart) / 0.3 * 4) / 4);
        }

        void setArc(double height, double seconds) {
            arcHeight = height;
            arcSeconds = seconds;
        }

        double getArcOffset(double elapsed) {
            double progress = elapsed / arcSeconds;
            double arcOffset = 4 * arcHeight * progress * (1 - progress);
            if (arcHeight == 0) return 0;
            if (progress <= 1) return arcOffset;
            return Math.max(arcOffset, floorY + 0.1 - from[1] - velocity[1] * elapsed);
        }

        double[] getVelocity(double elapsed) {
            if (arcHeight == 0) return velocity;
            return new double[]{velocity[0],
                    velocity[1] + 4 * arcHeight * (1 - 2 * clamp01(elapsed / arcSeconds)) / arcSeconds, velocity[2]};
        }

        void follow(int bodyIndex, double x, double y, double z) {
            ridesOn = bodyIndex;
            riderOffset = new double[]{x, y, z};
        }

        void moveStart(double x, double y, double z) {
            if (hitboxFrom == null) {
                hitboxFrom = from.clone();
                hitboxVelocity = velocity.clone();
            }
            double[] offset = {x, y, z};
            for (int i = 0; i < 3; i++) {
                from[i] = hitboxFrom[i] + offset[i];
                velocity[i] = hitboxVelocity[i] - offset[i] / travelSeconds;
            }
        }

        double[] getHitboxFrom() {
            if (hitboxFrom == null) return from;
            return hitboxFrom;
        }
        double[] getHitboxVelocity() {
            if (hitboxVelocity == null) return velocity;
            return hitboxVelocity;
        }

        void rotateAround(double angle, double x, double z) {
            if (originalFrom == null) {
                originalFrom = from.clone();
                originalVelocity = velocity.clone();
            }
            double cos = Math.cos(angle), sin = Math.sin(angle);
            double dx = originalFrom[0] - x, dz = originalFrom[2] - z;
            from[0] = x + dx * cos - dz * sin;
            from[2] = z + dx * sin + dz * cos;
            velocity[0] = originalVelocity[0] * cos - originalVelocity[2] * sin;
            velocity[2] = originalVelocity[0] * sin + originalVelocity[2] * cos;
        }

        void steerBeam(double elapsed) {
            if (originalVelocity == null) originalVelocity = velocity.clone();
            double[] end = add(from, mul(originalVelocity, life));
            for (double[] beamTurn : beamTurns) {
                double progress = clamp01((elapsed - beamTurn[0]) / Math.max(1e-3, beamTurn[1]));
                for (int i = 0; i < 3; i++) end[i] += (beamTurn[2 + i] - end[i]) * progress;
            }
            for (int i = 0; i < 3; i++) velocity[i] = (end[i] - from[i]) / life;
        }

        boolean isMoving() { return lengthOf(velocity) > 1e-3; }

        double[] getPos(double elapsed) {
            double flownSeconds = Math.max(0, Math.min(elapsed, hitTime >= 0 ? hitTime - startTime : life));
            double[] shotPos = add(from, mul(velocity, flownSeconds));
            shotPos[1] += getArcOffset(flownSeconds);
            return shotPos;
        }

        double[] getFloorPos(double elapsed) {
            double[] shotPos = getPos(elapsed);
            return new double[]{shotPos[0], floorY + 0.04, shotPos[2]};
        }

        double getRadius(double elapsed) {
            if (growSeconds <= 0) return radius;
            return radius * Math.clamp(elapsed / growSeconds, 0.05, 1);
        }

        double getEndTime() {
            if (hitTime >= 0) return Math.min(hitTime, startTime + life);
            return startTime + life;
        }
    }

    static final class Use {
        final String move;
        final int moveNumber;
        final int type;
        final boolean isBoss;
        final boolean coversField;
        final boolean isArea;
        final long seed;
        final Effect effect;
        final List<Shot> shots = new ArrayList<>();
        final List<double[]> hits = new ArrayList<>(), turns = new ArrayList<>(0);
        final double[][] lastDirections = new double[13][];
        boolean isPhysical;
        boolean shoots;
        boolean isBeam;
        boolean isBesideTarget;
        boolean comesFromBehind;
        boolean liftsTarget;
        boolean followsTarget;
        boolean holdsReaction;
        boolean isStaged;
        boolean userStays;
        boolean isReturning;
        boolean isOrdinaryBattle;
        boolean isMegaFight;
        boolean isSplitMove;
        boolean isSettling;
        String originPart = "";
        double chargeSeconds;
        double releaseTime = -1;
        double loopSeconds;
        double stopTime = -1;
        double normalReleaseTime = -1;
        double dashStart = -1;
        double dashSeconds;
        double leadSeconds;
        double originLevel = 0.5;
        double radius;
        double targetLift;
        double viewYaw;
        double viewUpdatedAt = -1;
        int cameraSide;
        int movePart;
        Body user;
        Body target;
        Body ownBody;
        Body standingBody;
        double[] mouthPos;
        double[] targetPos;
        double[] dashTo, dashFrom;
        double[] fieldCircle;
        double[] door;
        double[][] cannonMuzzles;
        double[][] dashVia;
        DoubleBinaryOperator floorHeights;

        Use(String move, int moveNumber, int type, boolean isBoss, boolean coversField, boolean isArea, long seed, Effect effect) {
            this.move = move;
            this.moveNumber = moveNumber;
            this.type = type;
            this.isBoss = isBoss;
            this.coversField = coversField;
            this.isArea = isArea;
            this.seed = seed;
            this.effect = effect;
        }

        boolean looksOrdinary() { return isOrdinaryBattle || isStaged && !isMegaFight; }

        void settle(double gatherSeconds) {
            isSettling = true;
            chargeSeconds = stopTime = gatherSeconds + BattleParts.HOLD_SECONDS;
        }

        void setDash(@Nullable UserPath path) {
            if (path == null || path.dashStart < 0) return;
            dashStart = leadSeconds + path.dashStart;
            dashSeconds = path.dashSeconds;
            dashFrom = path.dashFromPos;
            dashTo = path.dashToPos;
            dashVia = path.dashBends;
        }

        void moveRiders() {
            for (Shot shot : shots) {
                Body body = null;
                if (shot.ridesOn == 1) body = user;
                else if (shot.ridesOn == 2) body = target;
                if (body == null) continue;
                shot.from[0] = body.x() + shot.riderOffset[0];
                shot.from[1] = body.y() + shot.riderOffset[1];
                shot.from[2] = body.z() + shot.riderOffset[2];
            }
        }

        void turnBeams(double time) {
            for (Shot shot : shots) if (!shot.beamTurns.isEmpty()) shot.steerBeam(time - shot.startTime);
            if (turns.isEmpty()) return;
            for (Shot shot : shots) {
                if (shot.isRay) {
                    shot.rotateAround(getTurnedAngle(time) - getTurnedAngle(shot.startTime), turns.getLast()[3], turns.getLast()[4]);
                }
            }
        }

        private double getTurnedAngle(double time) {
            double angle = 0;
            for (double[] beamTurn : turns) angle += beamTurn[2] * easeInOut((time - beamTurn[0]) / beamTurn[1]);
            return angle;
        }

        Scene createScene(boolean hasLanded) {
            Body shownTarget = target;
            if (target == null && targetPos != null) shownTarget = new Body(targetPos[0], targetPos[1], targetPos[2], 1, 1);
            return new Scene(move, user, shownTarget == null ? new Body[0] : new Body[]{shownTarget}, hasLanded, seed, 0);
        }

        double[] getDirection() {
            double[] aimPos = target == null ? targetPos : target.feet();
            if (aimPos == null || user == null) return new double[]{0, 0, 1};
            double dx = aimPos[0] - user.x(), dz = aimPos[2] - user.z();
            double distance = Math.hypot(dx, dz);
            if (distance < 1e-4) return new double[]{0, 0, 1};
            return new double[]{dx / distance, 0, dz / distance};
        }

        double getUserScale() {
            if (user == null) return 1;
            return Math.max(1, user.height());
        }

        double getEndTime() {
            double end = releaseTime >= 0 ? releaseTime + loopSeconds : chargeSeconds + MAX_RELEASE_WAIT;
            for (Shot shot : shots) end = Math.max(end, shot.getEndTime());
            for (double[] hit : hits) end = Math.max(end, hit[0]);
            if (dashStart >= 0) end = Math.max(end, dashStart + dashSeconds);
            if (stopTime >= 0) return Math.min(end, stopTime);
            return end;
        }
    }

    abstract static class Effect {
        abstract void draw(Use use, double time, Painter painter);

        double getDuration(Use use) { return use.getEndTime() + FADE_OUT_SECONDS; }
    }

    private static final Effect TYPE_AREA = new FxTypeArea();
    private static final Effect TYPE_SHOT = new FxTypeShot();

    private HandFx() {}

    static Effect getEffect(String move, int moveNumber, boolean coversField, boolean isArea) {
        FxScripts.Script script;
        if (coversField && moveNumber != ABSOL_DARK_PULSE) script = FxScripts.getScript(BIG_FIELD, 0);
        else script = FxScripts.getScript(move, moveNumber);
        if (script != null) return new FxScript(script);
        return isArea ? TYPE_AREA : TYPE_SHOT;
    }

    static Effect getEffect(String move, int moveNumber, boolean coversField, boolean isArea, boolean usesSecondLook) {
        return getEffect(usesSecondLook && !coversField && FxScripts.getScript(move + SECOND_LOOK_SUFFIX, moveNumber) != null
                ? move + SECOND_LOOK_SUFFIX : move, moveNumber, coversField, isArea);
    }

    static double easeInOut(double progress) {
        if (progress <= 0) return 0;
        if (progress >= 1) return 1;
        return (1 - Math.cos(Math.PI * progress)) / 2;
    }

    static int getMainColour(int type) { return HitAndBeamFx.getTypeColour(type, false); }
    static int getLightColour(int type) { return HitAndBeamFx.getTypeColour(type, true); }
    static int getDarkColour(int type) { return DARK_COLOURS[Math.floorMod(type, DARK_COLOURS.length)]; }

    static void drawCharging(Use use, double time, Painter painter) {
        double shownSeconds = time - use.leadSeconds;
        if (use.looksOrdinary() || use.isSplitMove || use.isReturning || use.user == null) return;
        if (shownSeconds < 0 || time < 0 || time > use.chargeSeconds) return;
        if (use.releaseTime >= 0 && time > use.releaseTime || use.stopTime >= 0 && time > use.stopTime) return;

        Body body = use.user;
        if (use.userStays && use.standingBody != null) body = use.standingBody;
        if (Math.abs(use.user.x() - body.x()) + Math.abs(use.user.y() - body.y()) + Math.abs(use.user.z() - body.z()) > 0.5) return;
        if (use.isBoss && EffectFloors.isFloating(body)) return;
        int mainColour = 0xFFFFFF;
        int lightColour = 0xFFFFFF;
        if (!use.isBoss) {
            mainColour = getMainColour(use.type);
            lightColour = getLightColour(use.type);
        }

        double progress = use.chargeSeconds <= 0 ? 1 : time / use.chargeSeconds;
        double radius = Math.max(0.6, body.getHalfWidth() + 0.25);
        double opacity = toQuarters(Math.min(1, shownSeconds / 0.12));
        double[] feetPos = {body.x(), body.y() + 0.04, body.z()};
        painter.drawFlat(RING, feetPos, radius, time * 0.8, argb(mainColour, 0.9 * opacity), true);
        painter.drawFlat(SHOCK, feetPos, radius * (1.7 - 0.7 * smooth(progress)), -time * 0.5,
                argb(lightColour, 0.7 * opacity * toQuarters(0.4 + 0.6 * progress)), true);
        for (int i = 0; i < 6; i++) {
            double cycle = time / 0.5 + hash(use.seed + 31, i);
            double age = cycle - Math.floor(cycle);
            double angle = 2 * Math.PI * (i + hash(use.seed + 32, (long) cycle * 7 + i)) / 6;
            double[] sparkPos = {body.x() + Math.cos(angle) * radius * 0.9, body.y() + body.height() * 0.6 * age,
                    body.z() + Math.sin(angle) * radius * 0.9};
            painter.drawSprite(SPARK, sparkPos, 0.12 * (3 - Math.floor(age * 3)) / 3 * Math.max(1, body.height() * 0.4),
                    argb(i % 2 == 0 ? lightColour : mainColour, 0.9 * opacity), true);
        }
    }

    static void drawEdge(Painter painter, double[] centre, double radius, int rgb, int innerRgb, double a, double angle) {
        double[] raisedCentre = {centre[0], centre[1] + 0.05, centre[2]};
        painter.drawFlat(RING, raisedCentre, radius, angle, argb(rgb, a), true);
        painter.drawFlat(RING, raisedCentre, radius * 0.94, -angle, argb(innerRgb, 0.7 * a), true);
    }

    static void drawStar(Painter painter, double[] pos, double halfSize, double angle, int rgb, double a) {
        painter.drawTurned(STAR_Y | STILL, pos, halfSize, angle, argb(rgb, a), false);
    }
}
