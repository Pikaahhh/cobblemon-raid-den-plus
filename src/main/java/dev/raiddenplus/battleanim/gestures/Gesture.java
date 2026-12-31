package dev.raiddenplus.battleanim.gestures;

import dev.raiddenplus.battleanim.BattleMotions.BodyPose;
import org.jetbrains.annotations.Nullable;

import static dev.raiddenplus.battleanim.ModelParts.smooth;

// holdSeconds is -1 for gestures that never stop
public record Gesture(int kind, double releaseAt, double length, double holdAt, double itemUntil, Moves moves, double holdSeconds,
        boolean leftHanded) {
    public interface Moves {
        void apply(BodyPose body, double time, double aim);
    }

    Gesture(int kind, double releaseAt, double length, double holdAt, double itemUntil, Moves moves) {
        this(kind, releaseAt, length, holdAt, itemUntil, moves, -1, false);
    }

    private double getPauseSeconds() { return Math.max(0, holdSeconds); }
    @Override public double releaseAt() { return releaseAt + getPauseSeconds(); }
    @Override public double length() { return length + getPauseSeconds(); }
    @Override public double itemUntil() { return itemUntil + getPauseSeconds(); }

    public Gesture held(double seconds) {
        if (seconds <= 0 || kind == Gestures.DYNAMAX) return this;
        return new Gesture(kind, releaseAt, length, holdAt, itemUntil, moves, seconds, leftHanded);
    }

    // Dynamax uses both arms already
    public Gesture mirrored() {
        if (kind == Gestures.DYNAMAX) return this;
        return new Gesture(kind, releaseAt, length, holdAt, itemUntil, moves, holdSeconds, !leftHanded);
    }

    public @Nullable Gesture retimed(double seconds, double time) {
        if (holdSeconds < 0 || time >= holdAt + holdSeconds) return null;
        return new Gesture(kind, releaseAt, length, holdAt, itemUntil, moves, Math.max(Math.max(0, time - holdAt), seconds), leftHanded);
    }

    public void apply(BodyPose body, double time, double aim) {
        if (leftHanded) mirror(body);
        pose(body, time, leftHanded ? -aim : aim);
        if (leftHanded) mirror(body);
    }

    private void pose(BodyPose body, double time, double aim) {
        double heldFor = time - holdAt;
        if (time < holdAt || time >= holdAt + getPauseSeconds()) {
            moves.apply(body, time < holdAt ? time : time - getPauseSeconds(), aim);
            return;
        }
        moves.apply(body, holdAt, aim);
        double strain = smooth(heldFor / 0.4) * smooth((holdSeconds - heldFor) / 0.35) * (0.45 + 0.55 * smooth(heldFor / holdSeconds));
        if (kind == Gestures.MEGA || kind == Gestures.TERA || kind == Gestures.FORM) {
            body.rightArm[0] -= 3 * strain;
            body.upperBodyY -= 0.12 * strain;
            body.headPitch -= 3 * strain;
        }
        body.rightArm[0] += strain * (0.4 + 1.1 * heldFor / holdSeconds) * Math.sin(2 * Math.PI * 7 * heldFor);
    }

    private static void mirror(BodyPose body) {
        body.hipX = -body.hipX;
        body.twist = -body.twist;
        body.sideLean = -body.sideLean;
        body.headYaw = -body.headYaw;
        body.headRoll = -body.headRoll;
        body.yaw = -body.yaw;
        double lift = body.rightArmLift;
        double x = body.rightFootX, z = body.rightFootZ;
        body.rightArmLift = body.leftArmLift;
        body.leftArmLift = lift;
        body.rightFootX = -body.leftFootX;
        body.rightFootZ = body.leftFootZ;
        body.leftFootX = -x;
        body.leftFootZ = z;
        for (int i = 0; i < 3; i++) {
            int sign = i == 0 ? 1 : -1;
            double right = body.rightArm[i];
            body.rightArm[i] = sign * body.leftArm[i];
            body.leftArm[i] = sign * right;
        }
    }
}
