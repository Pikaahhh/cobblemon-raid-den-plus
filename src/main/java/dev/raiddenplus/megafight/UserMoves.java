package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.bodyacts.BodyActs;
import dev.raiddenplus.maxmove.MaxMoveFx.Body;
import dev.raiddenplus.mega.DynamaxCloud;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.*;

import static dev.raiddenplus.maxmove.MaxMoveFx.smooth;

final class UserMoves {
    private static final double MAX_AWAY_SECONDS = 300;
    private static final double MIN_HIT_SECONDS = 0.6;
    private static final Map<Integer, MovingPokemon> MOVING = new HashMap<>();

    // The partner is whoever moves together with it, like the target of Sky Drop. The leader is the one that brings it back
    private record MovingPokemon(UserPath path, FxClock clock, Entity entity, boolean isInBattle, int partnerId, boolean isLeader,
            @Nullable FightMove fight) {}

    // The user and target both walk around in a Mega fight so the path keeps getting worked out again until the user goes
    private record FightMove(BattleMove move, int targetId, Vec3 startPos, double hitTime) {
        @Nullable UserPath createPath(Entity user, @Nullable Entity target) {
            Body body = EffectBodies.getBody(user, 1);
            return UserPath.create(move, new Body(startPos.x, startPos.y, startPos.z, body.height(), body.width(), body.reach()),
                    target == null ? null : EffectBodies.getBody(target, 1), hitTime, hitTime, UserPath.WHOLE_MOVE, true, true,
                    move.hitCount);
        }

        double getOffsetShare(double time, double endTime) {
            return 1 - smooth((time - hitTime - 0.1) / Math.max(0.1, endTime - hitTime - 0.1));
        }
    }

    private UserMoves() {}

    private static @Nullable MovingPokemon getMovingPokemon(Entity entity) {
        if (MOVING.get(entity.getId()) instanceof MovingPokemon moving && moving.entity == entity) return moving;
        return null;
    }

    private static void startInFight(Entity entity, UserPath path, FxClock clock, @Nullable FightMove fight) {
        MOVING.put(entity.getId(), new MovingPokemon(path, clock, entity, false, -1, false, fight));
    }

    static void start(Entity entity, UserPath path, int partnerId, boolean isLeader) {
        start(entity, path, partnerId, isLeader, HandFxClient.now());
    }

    static void start(Entity entity, UserPath path, int partnerId, boolean isLeader, double startTime) {
        MOVING.put(entity.getId(), new MovingPokemon(path, new FxClock(startTime), entity, isInBattle(entity), partnerId, isLeader, null));
    }

    // Lunges from Z-A really do move the Pokemon. This is only for moves that go further
    static void startZaMove(Entity entity, HandFx.Use use, @Nullable Entity target, double lunge) {
        BattleMove move = null;
        if (!use.move.isEmpty()) move = BattleMoveTable.get(use.move);
        // Teleport has no target to go to, but the Pokemon still has to disappear and come back
        if (move != null && move.userMovement == BattleMove.UserMovement.VANISH && !move.isAimed() && !isDown(entity)) {
            UserPath path = UserPath.create(move, EffectBodies.getBody(entity, 1), null, use.chargeSeconds, use.chargeSeconds,
                    UserPath.WHOLE_MOVE, true, true, move.hitCount);
            startInFight(entity, path, HandFxClient.getClock(entity.getId()), null);
            return;
        }
        if (move == null || !move.isAimed() || isDown(entity) || DynamaxCloud.isDynamaxed(entity) || BodyActs.travels(entity, use.move)) {
            return;
        }

        boolean goesFar = switch (move.userMovement) {
            case FLY, DIG, SINK, SHROUD, LEAP, BOLT, BOUND, VANISH -> true;
            case SPIN -> move.spinTurns != Math.rint(move.spinTurns);
            default -> false;
        };
        FightMove fight = new FightMove(move, target == null ? -1 : target.getId(), entity.position(),
                Math.max(MIN_HIT_SECONDS, use.chargeSeconds + lunge));
        UserPath path = goesFar ? fight.createPath(entity, target) : null;
        if (path == null) return;
        startInFight(entity, path, HandFxClient.getClock(entity.getId()), fight);
        use.userStays = move.feet.equals("stay");
        use.setDash(path);
    }

    static void startFightMove(Entity entity, BattleMove move, HandFx.Use use, UserPath path, @Nullable Entity target, double hitTime) {
        if (isDown(entity)) return;
        boolean keepsAiming = move.isAimed() && (path.dashStart >= 0 || move.userMovement == BattleMove.UserMovement.VANISH);
        UserMoves.FightMove fight = null;
        if (keepsAiming) fight = new FightMove(move, target == null ? -1 : target.getId(), entity.position(), hitTime);
        startInFight(entity, path, HandFxClient.getClock(entity.getId()), fight);
        use.userStays = move.feet.equals("stay");
    }

    // The server decides when a boss really lunges and that can still change until it's on its way
    static void moveLunge(int id, HandFx.Use use, double hitTime) {
        MovingPokemon moving = MOVING.get(id);
        if (moving == null || moving.fight == null) return;
        double time = moving.clock.effectTime(HandFxClient.now());
        if (time > moving.fight.hitTime + 0.1 || Math.abs(hitTime - moving.fight.hitTime) < 0.2
                || moving.path.dashStart >= 0 && time >= moving.path.dashStart) {
            return;
        }
        FightMove fight = new FightMove(moving.fight.move, moving.fight.targetId, moving.fight.startPos, hitTime);
        UserPath path = fight.createPath(moving.entity, moving.entity.level().getEntity(fight.targetId));
        if (path == null) return;
        startInFight(moving.entity, path, moving.clock, fight);
        use.setDash(path);
    }

    static void onStopped(int id) {
        if (MOVING.get(id) instanceof MovingPokemon moving && moving.fight != null) sendHome(moving);
    }

    static void bringBack(int id) {
        MovingPokemon moving = MOVING.get(id);
        if (moving == null) return;
        sendHome(moving);
        if (moving.isLeader && MOVING.get(moving.partnerId) instanceof MovingPokemon other) sendHome(other);
    }

    private static void sendHome(MovingPokemon moving) {
        double now = HandFxClient.now();
        double time = moving.clock.effectTime(now);
        Vec3 walkedOffset = getWalkedOffset(moving, time, 1);
        if (moving.path.isAway() || time < moving.path.getEndTime()) {
            startInFight(moving.entity, moving.path.createWayBack(time, walkedOffset.x, walkedOffset.y, walkedOffset.z),
                    new FxClock(now), null);
        } else {
            MOVING.remove(moving.entity.getId());
        }
    }

    static void tick(Minecraft mc) {
        if (MOVING.isEmpty()) return;
        if (mc.level == null) {
            MOVING.clear();
            return;
        }

        boolean isInFight = MegaFightClient.isActive();
        if (isInFight) MOVING.values().removeIf(moving -> moving.isInBattle);
        for (MovingPokemon moving : List.copyOf(MOVING.values())) {
            int id = moving.entity.getId();
            if (MOVING.get(id) != moving) continue;
            double time = moving.clock.effectTime(HandFxClient.now());
            boolean isGone = mc.level.getEntity(id) != moving.entity || moving.entity.isRemoved() || isDown(moving.entity);
            if (isGone || !moving.path.isAway() && time > moving.path.getEndTime()) {

                MOVING.remove(id);
            } else if (moving.fight != null && isInFight) {
                if (time < moving.path.dashStart && mc.level.getEntity(moving.fight.targetId) instanceof Entity target
                        && moving.fight.createPath(moving.entity, target) instanceof UserPath path) {
                    startInFight(moving.entity, path, moving.clock, moving.fight);
                    HandFx.Use use = HandFxClient.getLatestUse(id);
                    if (use != null && (use.move.equals(moving.fight.move.id) || use.move.equals(moving.fight.move.effectName))) {
                        use.setDash(path);
                    }
                }
            } else if (moving.fight != null || moving.isInBattle && !isInBattle(moving.entity) || moving.path.isAway()
                    && (time > MAX_AWAY_SECONDS || moving.partnerId >= 0 && !moving.isLeader && !MOVING.containsKey(moving.partnerId))) {
                bringBack(id);
            }
        }
    }

    private static boolean isInBattle(Entity entity) {
        return entity instanceof PokemonEntity pokemon && pokemon.isBattling();
    }

    private static boolean isDown(Entity entity) {
        return entity instanceof LivingEntity living && living.isDeadOrDying() || entity instanceof PokemonEntity pokemon
                && (pokemon.getBeamMode() != 0 || pokemon.getEntityData().get(PokemonEntity.getDYING_EFFECTS_STARTED()));
    }

    static UserPath.@Nullable Pose getPose(Entity entity) {
        MovingPokemon moving = getMovingPokemon(entity);
        if (moving == null) return null;
        double time = moving.clock.effectTime(HandFxClient.now());
        UserPath.Pose pose = moving.path.getPose(time);
        if (moving.fight != null) {
            Vec3 walkedOffset = getWalkedOffset(moving, time, Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true));
            pose = new UserPath.Pose(pose.x() + walkedOffset.x, pose.y() + walkedOffset.y, pose.z() + walkedOffset.z, pose.pitch(),
                    pose.turn(), pose.widthScale(), pose.heightScale(), pose.depthScale(), pose.hidden());
        }
        if (pose.isMoved()) return pose;
        return null;
    }

    private static Vec3 getWalkedOffset(MovingPokemon moving, double time, float partial) {
        if (moving.fight == null) return Vec3.ZERO;
        return moving.fight.startPos.subtract(moving.entity.getPosition(partial))
                .scale(moving.fight.getOffsetShare(time, moving.path.getEndTime()));
    }

    static boolean isFlying(Entity entity) {
        MovingPokemon moving = getMovingPokemon(entity);
        if (moving == null || !moving.path.isFlying) return false;
        double time = moving.clock.effectTime(HandFxClient.now());
        UserPath.Pose pose = moving.path.getPose(time);
        return moving.path.isAway() || pose.hidden() || pose.y() > 0.25 || time < 0.2;
    }

    static boolean isMoving(Entity entity) { return getMovingPokemon(entity) != null; }

    static boolean isAtItsSpot(Entity entity) {
        return !isMoving(entity) && !isDown(entity) && !entity.isRemoved();
    }

    static boolean isAway(int id) {
        return MOVING.get(id) instanceof MovingPokemon moving && moving.path.isAway();
    }

    static Vec3 getOffset(Entity entity) {
        UserPath.Pose pose = getPose(entity);
        if (pose == null) return Vec3.ZERO;
        return new Vec3(pose.x(), pose.y(), pose.z());
    }

    static Vec3 getDrawnPos(Entity entity, float partial) {
        return entity.getPosition(partial).add(getOffset(entity));
    }

    static Body getDrawnBody(Entity entity, Body realBody, boolean isTarget) {
        UserPath.Pose pose = getPose(entity);
        if (pose == null || isTarget && pose.hidden()) return realBody;
        return new Body(realBody.x() + pose.x(), realBody.y() + pose.y(), realBody.z() + pose.z(), realBody.height(), realBody.width(),
                realBody.reach());
    }

    static double[] getFacing(Entity entity) {
        MovingPokemon moving = MOVING.get(entity.getId());
        if (moving == null) return new double[]{0, 1};
        return new double[]{moving.path.facingX, moving.path.facingZ};
    }
}
