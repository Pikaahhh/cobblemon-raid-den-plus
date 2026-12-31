package dev.raiddenplus.megafight;

import dev.raiddenplus.bodyacts.*;
import dev.raiddenplus.maxmove.MaxMoveFx;
import dev.raiddenplus.maxmove.MaxMoveFx.Body;
import dev.raiddenplus.maxmove.MaxMoveReach;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.*;
import org.jetbrains.annotations.Nullable;

// Keeps effects on the Pokemon using them while they move
final class EffectBodies {
    private static final double ARM_REACH = 1;

    private EffectBodies() {}

    static Vec3 toVec3(double[] array) { return new Vec3(array[0], array[1], array[2]); }

    private static String getMuzzle(HandFx.Use use, HandFx.Shot shot) {
        if (!use.originPart.equals("cannons")) return use.originPart;
        return use.shots.indexOf(shot) % 2 == 0 ? Cannons.LEFT : Cannons.RIGHT;
    }

    static void startAtMuzzle(HandFx.Use use, @Nullable Entity user, HandFx.Shot shot) {
        Vec3 start = toVec3(shot.from);
        Vec3 velocity = toVec3(shot.velocity);
        Vec3 offset = BodyPoints.getMuzzleOffset(user, getMuzzle(use, shot), start, velocity);
        double secondsUntilPassing = -1;
        if (use.target != null) {
            secondsUntilPassing = BodyPoints.getSecondsUntilPassing(use.target.x(), use.target.z(),
                    shot.radius + use.target.getHalfWidth() + 1, start, velocity);
        }
        if (use.isBeam && !shot.isRay && secondsUntilPassing > 0 && secondsUntilPassing < shot.life) {
            shot.travelSeconds = Math.max(0.1, secondsUntilPassing);
        } else if (use.isBeam || shot.isRay || use.target == null) shot.travelSeconds = shot.life;
        else shot.travelSeconds = Math.min(shot.life, Math.max(0.1,
                Math.hypot(use.target.x() - shot.from[0], use.target.z() - shot.from[2]) / MaxMoveFx.lengthOf(shot.velocity)));
        if (offset != null) shot.moveStart(offset.x, offset.y, offset.z);
    }

    static Body getBody(Entity entity) { return getBody(entity, HandFxClient.partialTick); }

    static Body getBody(Entity entity, float atPartialTick) {
        Vec3 entityPos = entity.getPosition(atPartialTick);
        return new Body(entityPos.x, entityPos.y, entityPos.z, entity.getBbHeight(), entity.getBbWidth());
    }

    static void followModel(HandFx.Use use, Entity user, double effectTime) {
        UserPath.Pose pose = UserMoves.getPose(user);
        use.mouthPos = null;
        if (pose != null) {
            Vec3 muzzlePos;
            if (pose.hidden() || !use.originPart.equals("beak")) muzzlePos = null;
            else muzzlePos = BodyPoints.findMuzzle(user, use.originPart);
            if (muzzlePos != null) use.mouthPos = new double[]{muzzlePos.x + pose.x(), muzzlePos.y + pose.y(), muzzlePos.z + pose.z()};
            return;
        }

        for (HandFx.Shot shot : use.shots) {
            if (!use.isStaged || shot.hasLeftModel || !shot.isMoving() || effectTime < shot.startTime) continue;
            shot.hasLeftModel = true;
            startAtMuzzle(use, user, shot);
        }
        if (!use.isPhysical && BodyPoints.findMuzzle(user, use.originPart) instanceof Vec3 mouthPos) {
            use.mouthPos = new double[]{mouthPos.x, mouthPos.y, mouthPos.z};
        }
        if (use.originPart.equals("cannons")) {
            Vec3 left = BodyPoints.findLocator(user, Cannons.LEFT), right = BodyPoints.findLocator(user, Cannons.RIGHT);
            if (left == null || right == null) use.cannonMuzzles = null;
            else use.cannonMuzzles = new double[][]{{left.x, left.y, left.z}, {right.x, right.y, right.z}};
        }

        if (!use.turns.isEmpty()) return;
        for (HandFx.Shot shot : use.shots) {
            if (!use.isBeam && !shot.isRay || shot.travelSeconds <= 0 || !shot.beamTurns.isEmpty() || !shot.isMoving()
                    || effectTime > shot.getEndTime()) {
                continue;
            }
            Vec3 offset = BodyPoints.getMuzzleOffset(user, getMuzzle(use, shot), toVec3(shot.getHitboxFrom()),
                    toVec3(shot.getHitboxVelocity()));
            if (offset != null) shot.moveStart(offset.x, offset.y, offset.z);
        }
    }

    private static Body standBeside(Body user, Body target) {
        double dx = target.x() - user.x(), dz = target.z() - user.z();
        double distance = Math.hypot(dx, dz);
        double closest = user.getHalfWidth() + target.getHalfWidth() + ARM_REACH;
        if (distance <= closest) return user;
        double share = (distance - closest) / distance;
        return new Body(user.x() + dx * share, target.y(), user.z() + dz * share, user.height(), user.width());
    }

    private static Body moveBody(Body body, float[] offset) {
        return new Body(body.x() + offset[0], body.y() + offset[1], body.z() + offset[2], body.height(), body.width());
    }

    // Makes an effect as tall as the model you see. The hitbox can stop at the chest and then it sits too low
    private static Body fitToModel(Body body, Entity entity) {
        double top = MaxMoveReach.getTop(entity.getId());
        return top > 0.3 ? new Body(body.x(), body.y(), body.z(), top, body.width()) : body;
    }

    // Where the user and target get drawn this frame, which isn't always where they're standing
    static void updateBodies(HandFx.Use use, Entity user, @Nullable Entity target, double effectTime) {
        Body realBody = getBody(user);
        use.user = use.ownBody = UserMoves.getDrawnBody(user, realBody, false);
        if (use.move.equals("teleport")) use.user = use.ownBody = fitToModel(use.ownBody, user);
        if (UserMoves.isMoving(user) || use.userStays) use.standingBody = realBody;
        else use.standingBody = null;
        if (target == null || target == user) use.target = null;
        else if (use.holdsReaction) use.target = getBody(target);
        else use.target = UserMoves.getDrawnBody(target, getBody(target), true);
        if (use.liftsTarget && use.target != null) use.targetLift = use.target.y() - target.getPosition(HandFxClient.partialTick).y;
        else use.targetLift = 0;
        if (use.isBesideTarget && use.target != null && use.releaseTime >= 0 && effectTime >= use.releaseTime) {
            use.user = standBeside(use.user, use.target);
        }
        if ((use.isOrdinaryBattle || use.isStaged) && use.dashTo != null && use.dashStart >= 0
                && effectTime >= use.dashStart + use.dashSeconds) {
            use.user = new Body(use.dashTo[0], use.dashTo[1], use.dashTo[2], use.user.height(), use.user.width());
        }

        if (!use.isStaged) return;
        if (IvyCudgel.getJumpOffset(user, HandFxClient.partialTick) instanceof float[] offset) use.user = moveBody(use.user, offset);
        if (ElectroDrift.getOffset(user, HandFxClient.partialTick) instanceof float[] offset) {
            boolean isSameBody = use.user == use.ownBody;
            use.ownBody = moveBody(use.ownBody, offset);
            if (isSameBody) use.user = use.ownBody;
            if (effectTime < use.dashStart) use.dashFrom = use.ownBody.feet();
        }
    }
}
