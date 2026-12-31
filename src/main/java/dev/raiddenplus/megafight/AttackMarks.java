package dev.raiddenplus.megafight;

import dev.raiddenplus.megafight.MoveAction.Phase;
import dev.raiddenplus.megafight.MoveAction.Placement;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.*;

import java.util.*;

import static dev.raiddenplus.megafight.MoveShape.*;

// The red areas on the ground that show where an attack's going to land
final class AttackMarks {
    private static final int MAX_MARKS = 24;

    private final MegaFight fight;

    AttackMarks(MegaFight fight) { this.fight = fight; }

    List<MegaFightNet.Mark> getMarks(Fighter fighter) {
        List<MegaFightNet.Mark> marks = new ArrayList<>();
        Revive.addMarks(fight, marks);
        boolean isHidden = fight.turns.isBossHidden();
        if (!isHidden) {
            if (fight.boss.action != null && fight.boss.action.stage != null) marks.addAll(fight.boss.action.stage.getMarks());
            if (fight.currentAct != null) marks.addAll(fight.currentAct.getMarks());
            for (BossAct act : fight.sideActs) marks.addAll(act.getMarks());
            for (Shot shot : fight.shots.live) {
                ZaBosses.ShotDefinition childDef;
                if (shot.bossDef == null || shot.nextChildAt == Long.MAX_VALUE) childDef = null;
                else childDef = ZaBosses.getDef(shot.bossDef.childShot());
                if (childDef == null || !childDef.canHurt() || childDef.radius() < 0.5 || shot.bossDef.dropsChildAtOnce()
                        || shot.bossDef.childDelay() < BossStage.SOON_SECONDS) {
                    continue;
                }
                double radius = Math.min(childDef.radius() * (childDef.scalesWithBoss() ? MoveReach.getSizeScale(shot.action.user) : 1),
                        fight.wallRadius);
                marks.add(BossAct.createRingMark(shot.id * 8 + 7, shot.pos, fight.arena.getFloorY(shot.pos), radius,
                        (int) (fight.tick - shot.bornAt), (int) (shot.nextChildAt - shot.bornAt)));
            }
        }

        if (marks.size() > MAX_MARKS) marks.subList(MAX_MARKS, marks.size()).clear();
        if (!isHidden && fight.boss.action != null) addChargeMarks(fight.boss.action, marks);
        if (!isHidden && fight.tick - fight.bigFieldStartedAt < MegaFight.BIG_SPREAD_TICKS + MegaFight.BIG_LINGER_TICKS) {
            marks.add(createMark(fight.bigFieldMove, MegaFightNet.MARK_BIG_FIELD, fight.bigFieldPos, fight.bigFieldMove.radius, Vec3.ZERO,
                    MegaFight.BIG_SPREAD_TICKS, fight.tick - fight.bigFieldStartedAt,
                    MegaFight.BIG_SPREAD_TICKS + MegaFight.BIG_LINGER_TICKS));
        }

        Combatant partner = fighter.activePartner();
        MoveAction action = partner == null ? null : partner.action;
        if (action != null) {
            if (action.isAgainstTrainer()) addChargeMarks(action, marks);
            if (action.destination != null && (action.phase == Phase.APPROACH || fight.tick < action.destinationUntil)) {
                marks.add(createMark(action, MegaFightNet.MARK_DEST, action.destination, partner.halfWidth() * 0.6 + 0.3, Vec3.ZERO, 0,
                        fight.tick - action.phaseStartedAt, 0));
            }
            if (action.hasPlacedEffect && action.spot != null
                    && (action.phase == Phase.CHARGE || action.battleMove != null && action.shotsLeft > 0
                    && action.placement != Placement.LINE)) {
                marks.add(createAreaMark(action, MegaFightNet.MARK_AREA, action.spot, action.radius, action.windup + action.travelTicks));
            }
        }

        MoveAction lastAreaMove = null;
        for (Shot shot : fight.shots.live) {
            MoveAction shotAction = shot.action;
            boolean isOwnShot = partner != null && shotAction.user == partner;
            if (shot.bossDef != null || isHidden && shotAction.user.isBoss()) continue;
            if (shot.startsAt > 0 && (shotAction.user.isBoss() || isOwnShot && shotAction.isAgainstTrainer())) {
                if (shotAction.blastRadius > 0) {
                    marks.add(createBlastMark(shotAction, shotAction.windup + shotAction.blastDelay - shot.startsAt + fight.tick));
                }
                continue;
            }
            if (!shotAction.hasPlacedEffect || shot.velocity != Vec3.ZERO || shotAction == lastAreaMove
                    || !isOwnShot && !(shotAction.user.isBoss() && shot.bullet.getLifeSeconds() > 1.5)) {
                continue;
            }
            lastAreaMove = shotAction;
            Shot widestShot = shot;
            for (Shot other : fight.shots.live) if (other.action == shotAction && other.radius > widestShot.radius) widestShot = other;
            marks.add(createAreaMark(shotAction, isOwnShot ? MegaFightNet.MARK_AREA : MegaFightNet.MARK_RING,
                    ArenaSpots.findGround(fight.level, widestShot.pos, widestShot.pos.y), widestShot.radius, 0));
        }
        fight.specialMoves.addMarks(marks);
        return marks;
    }

    private void addChargeMarks(MoveAction action, List<MegaFightNet.Mark> marks) {
        if (action.stage != null || action.phase != Phase.CHARGE) return;

        long age = fight.tick - action.phaseStartedAt;
        Vec3 pos = action.user.entity.position();
        if (action.user.isBoss()) pos = fight.arena.lowerToFloor(pos);
        if (action.isBigMove) {
            marks.add(createMark(action, MegaFightNet.MARK_BIG_RING, pos, action.user.halfWidth() + 0.4, Vec3.ZERO, action.radius, age,
                    action.windup));
        }

        if (action.isBigMove || action.move.isStatus() && !hasTargetEffects(action.move)) return;
        Vec3 spot = action.spot;
        if (action.user.isBoss()) spot = fight.arena.lowerToFloor(action.spot);
        boolean isFlying = action.placement == Placement.FLYING && !action.isLunging;
        if (action.isLunging || isFlying || action.placement == Placement.LINE) {
            Vec3 lineStart = action.isLunging ? pos : spot;
            marks.add(createMark(action, MegaFightNet.MARK_LINE, lineStart,
                    isFlying ? MoveReach.getWidestRadius(action, bullet -> bullet.velocity() > 0) : action.radius,
                    new Vec3(action.aim.x, 0, action.aim.z).normalize(), action.lineLength, age, action.windup));
            if (action.blastHit != null) marks.add(createBlastMark(action, age));
            return;
        }

        double radius = MoveReach.getWidestRadius(action, bullet -> bullet.velocity() <= 0 && bullet.homing() <= 0
                && !isCarrier(action.user.isBoss(), action.move, bullet));
        marks.add(createMark(action, MegaFightNet.MARK_RING, action.placement == Placement.AROUND_USER ? pos : spot, radius, Vec3.ZERO, 0,
                age, action.windup));
    }

    private static MegaFightNet.Mark createMark(MoveAction action, int kind, Vec3 pos, double radius, Vec3 direction, double length,
            long age, int totalTicks) {
        return new MegaFightNet.Mark(action.id * 8 + kind, kind, (float) pos.x, (float) pos.y, (float) pos.z, (float) radius,
                (float) direction.x, (float) direction.z, (float) length, (int) age, totalTicks);
    }

    private static MegaFightNet.Mark createBlastMark(MoveAction action, long age) {
        return createMark(action, MegaFightNet.MARK_RING, action.blastPos, action.blastRadius, Vec3.ZERO, 0, age,
                action.windup + action.blastDelay);
    }

    MegaFightNet.Mark createAreaMark(MoveAction action, int kind, Vec3 pos, double radius, int totalTicks) {
        int type = 0;
        if (kind == MegaFightNet.MARK_AREA) type = Mth.clamp(action.move.type, 0, 17);
        return createMark(action, kind, pos, radius, Vec3.ZERO, type, fight.tick - action.phaseStartedAt, totalTicks);
    }
}
