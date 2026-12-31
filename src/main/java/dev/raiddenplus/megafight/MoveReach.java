package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.megafight.MoveAction.Placement;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.*;

import java.util.function.Predicate;

import static dev.raiddenplus.megafight.MoveShape.*;

// Where a move's aimed at and how far it reaches
final class MoveReach {
    static final int FIRST_BOSS_MOVE_NUMBER = 2000;
    static final double BLOCKS_PAST_TARGET = 4;
    static final double BOSS_LINE_MAX = 22;
    static final double BOSS_SHOT_MAX = 24;

    private final MegaFight fight;

    MoveReach(MegaFight fight) { this.fight = fight; }

    private boolean isAimedAtWard(MoveAction action) {
        return fight.stageShots.ward != null && action.target == fight.boss && !action.user.isBoss();
    }

    Vec3 getTargetPos(MoveAction action) {
        if (isAimedAtWard(action)) return fight.stageShots.ward.base;
        if (action.target != null) return action.target.entity.position();
        ServerPlayer player = fight.getPlayer(action.trainer);
        if (player != null) return player.position();
        if (action.spot != null) return action.spot;
        return action.user.entity.position().add(action.user.forward());
    }

    Vec3 getTargetCentre(MoveAction action) {
        if (isAimedAtWard(action)) return fight.stageShots.ward.centre();
        if (action.target != null) return action.target.centre();
        ServerPlayer player = fight.getPlayer(action.trainer);
        if (player != null) return player.position().add(0, player.getBbHeight() / 2, 0);
        return getTargetPos(action).add(0, 0.9, 0);
    }

    private AABB getTargetBox(MoveAction action) {
        if (isAimedAtWard(action)) return fight.stageShots.ward.box;
        if (action.target != null) return action.target.getHitbox();
        ServerPlayer player = fight.getPlayer(action.trainer);
        if (player != null) return player.getBoundingBox();
        return AABB.ofSize(getTargetPos(action).add(0, 0.9, 0), 0.6, 1.8, 0.6);
    }

    double getTargetHalfWidth(MoveAction action) {
        if (isAimedAtWard(action)) return fight.stageShots.ward.halfWidth;
        if (action.target != null) return Math.max(action.target.halfWidth(), action.target.shieldRadius);
        return 0.3;
    }

    boolean isTargetAlive(MoveAction action) {
        if (action.target != null) return action.target.isAlive();
        return action.trainer != null && !action.trainer.outOfFight && fight.getPlayer(action.trainer) != null;
    }

    double getGapToTarget(MoveAction action) {
        return Math.max(0, action.user.horizontalDistance(getTargetPos(action)) - action.user.halfWidth() - getTargetHalfWidth(action));
    }

    PokemonEntity getEffectTarget(MoveAction action) {
        if (action.target != null) return action.target.entity;
        Combatant combatant = action.trainer == null ? null : action.trainer.activePartner();
        if (combatant != null) return combatant.entity;
        return action.user.entity;
    }

    Vec3 getAimPos(BossTurns.BossTarget aim) {
        if (aim.pokemon() != null) return aim.pokemon().entity.position();
        ServerPlayer player = fight.getPlayer(aim.trainer());
        if (player == null) return fight.boss.entity.position().add(fight.boss.forward());
        return player.position();
    }

    boolean isValid(BossTurns.BossTarget aim) {
        if (aim.pokemon() != null) return aim.pokemon().isOnField();
        return aim.trainer() != null && !aim.trainer().outOfFight && fight.getPlayer(aim.trainer()) != null;
    }

    static double getBlastReach(MoveAction action) {
        return Math.max(0.2, Math.min(action.move.getReach(), action.radius - action.user.halfWidth() - 0.1));
    }

    void planBlast(MoveAction action, Vec3 direction, Vec3 target) {
        if (!action.isMarked()) action.blastHit = null;
        else action.blastHit = getLandingAttack(action.placement, action.move);
        if (action.blastHit == null) return;

        ZaMoves.Bullet thrown;
        if (action.placement == Placement.LINE) thrown = getMainBeamAttack(action.move).bullets().getFirst();
        else thrown = getFirstBullet(action.user.isBoss(), action.move);
        Vec3 start = getSpawnPoint(action.user, direction);
        Vec3 end = target;
        if (action.placement == Placement.LINE) {
            Vec3 targetCentre = getTargetCentre(action);
            double flatDistance = Math.hypot(targetCentre.x - start.x, targetCentre.z - start.z);
            double heightDrop = start.y - targetCentre.y;
            double maxDistance = action.lineLength - action.user.halfWidth();
            double distance;
            if (heightDrop < 0.05) distance = maxDistance;
            else distance = Math.min(maxDistance, flatDistance * (start.y - target.y) / heightDrop);
            end = new Vec3(start.x + direction.x * distance, target.y + 0.5, start.z + direction.z * distance);
            Vec3 hitPos = fight.shots.findCollision(start, end, action.user);
            if (hitPos != null) end = hitPos;
        }

        action.blastPos = ArenaSpots.findGround(fight.level, end, end.y);
        action.blastRadius = getBulletRadius(action, action.blastHit.bullets().getFirst());
        action.blastDelay = Math.max(1, (int) Math.ceil(Math.hypot(end.x - start.x, end.z - start.z)
                / Math.max(0.1, thrown.velocity() / 20)));
    }

    double getLineLength(MoveAction action) {
        double moveLength = getBullets(action.move).mapToDouble(bullet -> isBeamShaped(bullet) ? bullet.height() : bullet.velocity() > 0
                ? bullet.velocity() * bullet.getLifeSeconds() : 0).reduce(0, Math::max);
        if (moveLength <= 0) moveLength = 8;
        if (!action.user.isBoss()) {
            if (isRanged(action) && action.move.effectiveRange > 0) return Math.max(moveLength, getZaReach(action) + 1);
            return moveLength;
        }
        double lengthPastTarget = getGapToTarget(action) + 2 * getTargetHalfWidth(action) + BLOCKS_PAST_TARGET;
        return Mth.clamp(Math.max(moveLength, lengthPastTarget), 16, BOSS_LINE_MAX);
    }

    static boolean isRanged(MoveAction action) {
        return !action.user.isBoss() && action.move.approach == ZaMoves.MOVE_RANGED;
    }

    double getZaReach(MoveAction action) {
        if (action.move.effectiveRange > 0) return action.move.effectiveRange * fight.arena.getBlocksPerMetre();
        return 64;
    }

    double getMaxReach(MoveAction action) {
        if (isRanged(action)) {
            if (action.placement == Placement.AROUND_USER) {
                return Math.min(getZaReach(action), Math.max(0.5, action.radius * 0.9));
            }
            return getZaReach(action);
        }
        if (action.placement == Placement.LINE) {
            return Math.min(action.move.getReach(), (action.user.isBoss() ? BOSS_LINE_MAX : getLineLength(action)) - 1);
        }
        if (action.user.isBoss()) return Math.min(action.move.getReach(), BOSS_SHOT_MAX - BLOCKS_PAST_TARGET);
        double reach = Math.min(action.move.getReach(), MegaFight.RANGED_REACH);
        if (action.placement != Placement.FLYING) return reach;
        ZaMoves.Bullet bullet = getFirstBullet(false, action.move);
        return Math.min(reach, Math.max(1, bullet.velocity() * bullet.getLifeSeconds() - 0.5));
    }

    // When it's the boss's own version of a move the size is already in the numbers
    static double getBulletRadius(MoveAction action, ZaMoves.Bullet bullet) {
        boolean growsWithUser = bullet.scalesWithAttacker() || action.user.isBoss() && action.move.number < FIRST_BOSS_MOVE_NUMBER;
        return bullet.getHitRadius() * (growsWithUser ? getSizeScale(action.user) : 1);
    }

    double getMoveRadius(MoveAction action) {
        if (action.placement == Placement.LINE) {
            return Math.max(MegaFight.LINE_MIN_RADIUS, getBulletRadius(action, getMainBeamAttack(action.move).bullets().getFirst()));
        }
        return getBullets(action.move).filter(bullet -> !isCarrier(action.user.isBoss(), action.move, bullet)).findFirst()
                .map(bullet -> getBulletRadius(action, bullet)).orElse(1.0);
    }

    static double getWidestRadius(MoveAction action, Predicate<ZaMoves.Bullet> filter) {
        return getBullets(action.move).filter(filter).mapToDouble(bullet -> getBulletRadius(action, bullet))
                .reduce(action.radius, Math::max);
    }

    static double getSizeScale(Combatant combatant) {
        double[] bossSize = null;
        if (combatant.isBoss()) bossSize = ZaBosses.getSize(ZaBosses.getSizeKey(combatant.pokemon));
        if (bossSize != null && bossSize.length > 2) return bossSize[2];
        return Mth.clamp(combatant.entity.getBbWidth() / 1.2, 0.75, 2.5);
    }

    boolean isInReach(MoveAction action) {
        if (action.move.isStatus() && !hasTargetEffects(action.move)) return true;

        double gap = getGapToTarget(action);
        boolean isInRange = gap >= action.move.rangeMin && gap <= getMaxReach(action);
        if (action.placement == Placement.LINE) return isInRange;
        if (USER_CENTRED_MOVES.contains(action.move.id)) return gap <= getBlastReach(action);
        if (action.move.approach == ZaMoves.MOVE_RANGED) return isInRange;
        if (action.move.approach == ZaMoves.MOVE_RUN_IN) {
            return gap >= action.move.rangeMin && gap <= action.move.getReach()
                    && (!action.user.isBoss() || gap <= Math.max(0.5, action.radius * 1.2)) || action.placement == Placement.IN_FRONT
                    && isCloseEnough(action);
        }

        return switch (action.placement) {
            case IN_FRONT -> isCloseEnough(action) || gap <= Math.min(action.move.getReach(), action.radius * 1.4);
            case AROUND_USER -> gap <= Math.max(0.5, Math.min(action.move.getReach(), action.radius * 0.8));
            default -> isInRange;
        };
    }

    private boolean isCloseEnough(MoveAction action) {
        Combatant user = action.user;
        AABB bounds = getTargetBox(action);
        Vec3 point = user.entity.position().add(user.directionTo(getTargetPos(action)).scale(user.halfWidth() + action.radius * 0.6));
        double dx = Mth.clamp(point.x, bounds.minX, bounds.maxX) - point.x;
        double dz = Mth.clamp(point.z, bounds.minZ, bounds.maxZ) - point.z;
        return dx * dx + dz * dz <= action.radius * action.radius && bounds.maxY >= point.y - 1
                && bounds.minY <= point.y + Math.max(2, action.radius);
    }

    static boolean appearsAtTarget(MoveAction action) {
        return !action.isMarked() && !action.isBigMove && (action.move.origin == ZaMoves.ORIGIN_UNDERGROUND
                || action.move.origin == ZaMoves.ORIGIN_SKY);
    }

    Vec3 limitToReach(MoveAction action, Vec3 target) {
        Vec3 pos = action.user.entity.position();
        Vec3 toTarget = action.user.horizontalOffset(target);
        double distance = toTarget.length();
        double maxDistance = action.user.halfWidth() + getTargetHalfWidth(action) + action.move.getReach();
        if (distance <= maxDistance) return target;
        return new Vec3(pos.x, target.y, pos.z).add(toTarget.scale(maxDistance / distance));
    }

    static Vec3 getSpawnPoint(Combatant user, Vec3 direction) {
        Vec3 right = new Vec3(-direction.z, 0, direction.x);
        ZaMoves.Move move = null;
        if (user.action != null) move = user.action.move;
        Vec3 offset = Vec3.ZERO;
        if (move != null) {
            offset = right.scale(move.offsetX).add(0, move.offsetY, 0).add(direction.scale(move.offsetZ));
        }
        return user.centre().add(direction.scale(user.halfWidth() + 0.2)).add(offset);
    }

    double getShotReach(MoveAction action, ZaMoves.Bullet bullet) {
        double halfWidth = action.user.halfWidth();
        double lengthPastTarget = Math.max(16, halfWidth + getGapToTarget(action) + 2 * getTargetHalfWidth(action) + BLOCKS_PAST_TARGET);
        return Mth.clamp(Math.max(bullet.velocity() * bullet.getLifeSeconds(), lengthPastTarget), 1, BOSS_SHOT_MAX + halfWidth);
    }
}
