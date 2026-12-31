package dev.raiddenplus.megafight;

import dev.raiddenplus.megafight.MoveAction.Phase;
import net.minecraft.core.particles.*;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.*;
import org.jetbrains.annotations.Nullable;

import java.util.*;

import static dev.raiddenplus.megafight.MoveShape.*;

// The boss's bigger attacks, which use set points in the arena
final class StageShots {
    private static final double MIN_RAY_RADIUS = 0.6;
    private static final int BEAM_HIT_DELAY = 2;
    private static final int PILLAR_SHAPE = 4;
    private static final int BOX_SHAPE = 2;
    private static final int FUTURE_SIGHT = 2248;
    private static final int DROP_ORBS = 1907;
    private static final int METEOR_BLAST = 2619;

    private record ActiveTurn(MoveAction action, double degrees, long startedAt, int ticks) {
        double getDegreesAt(long tick) {
            return degrees * HandFx.easeInOut((tick - startedAt) / (double) ticks);
        }
    }

    private final MegaFight fight;

    @Nullable
    BossWard ward;

    private final List<ActiveTurn> activeTurns = new ArrayList<>();

    StageShots(MegaFight fight) { this.fight = fight; }

    double getHitRadius(MoveAction action, ZaBosses.ShotDefinition def) {
        ZaBosses.Special special = def.special();
        if (special == null) return BossStage.getMaxRadius(def) * (def.scalesWithBoss() ? MoveReach.getSizeScale(action.user) : 1);
        if (special.bandDirection() != null) return def.radius() * fight.arena.getBlocksPerMetre();
        ZaBosses.ShotDefinition dropDef = ZaBosses.getDef(special.rainShot());
        if (dropDef == null) return BossStage.getMaxRadius(def);
        return special.rainSpread() * fight.arena.getBlocksPerMetre() + dropDef.radius() * MoveReach.getSizeScale(action.user);
    }

    static Vec3 getBandDirection(double[] band) {
        return MegaArena.getSpot(Vec3.ZERO, band[1], band[0]).normalize();
    }

    double getBandHalfLength(ZaBosses.ShotDefinition def) {
        return def.height() * fight.arena.getBlocksPerMetre() / 2;
    }

    private Vec3 getTracePos(ZaBosses.Special special, double frame) {
        double[] end = special.getPathPos(frame);
        return fight.arena.moveToFloor(MegaArena.getSpot(fight.wallCentre, end[1] * fight.arena.getBlocksPerMetre(),
                end[0] * fight.arena.getBlocksPerMetre()));
    }

    void dropRain(Shot shot, List<Runnable> newShots) {
        ZaBosses.Special special = shot.bossDef.special();
        ZaBosses.ShotDefinition dropDef = ZaBosses.getDef(special.rainShot());
        while (dropDef != null && shot.fallenDrops < special.rainFrames().length
                && special.rainFrames()[shot.fallenDrops] <= (fight.tick - shot.bornAt) * 1.5) {
            shot.fallenDrops++;
            double spread = special.rainSpread() * fight.arena.getBlocksPerMetre();
            Vec3 start = new Vec3(shot.pos.x + (fight.random.nextDouble() * 2 - 1) * spread,
                    shot.pos.y + special.rainHeight() * fight.arena.getBlocksPerMetre(),
                    shot.pos.z + (fight.random.nextDouble() * 2 - 1) * spread);
            newShots.add(() -> {
                if (!(spawnBossShot(shot.action, dropDef, start, start, new Vec3(0, -1, 0)) instanceof Shot droppedShot)) return;
                // The whole shower counts as one hit
                droppedShot.hitCombatants = shot.hitCombatants;
                droppedShot.hitTrainers = shot.hitTrainers;
            });
        }
    }

    void tickTrace(Shot shot, List<Runnable> newShots) {
        ZaBosses.Special special = shot.bossDef.special();
        ZaBosses.ShotDefinition trailDef = ZaBosses.getDef(special.trailShot());
        double frame = (fight.tick - shot.bornAt) * 1.5;
        for (int i = 1; i <= 4 && !fight.isOver; i++) {
            double currentFrame = frame - 1.5 + 1.5 * i / 4;
            shot.rayEnd = getTracePos(special, currentFrame);
            fight.shots.hitEverythingTouched(shot);
            if (i % 2 != 0 || trailDef == null || currentFrame > special.path()[special.path().length - 1][0] + 0.75) continue;
            Vec3 pos = shot.rayEnd;
            newShots.add(() -> spawnBossShot(shot.action, trailDef.withLife(Math.max(0.1, (special.trailEndFrame() - currentFrame) / 30)),
                    pos, pos, fight.boss.forward()));
        }
    }

    void dropRocks() {
        String pointPrefix = fight.random.nextBoolean() ? "target_1_" : "target_2_";
        for (int i = 1; i <= 12; i++) {
            if (ZaBosses.getPoint(fight.bossArena, pointPrefix + i) != null) {
                fight.helpers.throwRock(fight.arena.getArenaPoint("", pointPrefix + i));
            }
        }
        fight.phases.setBossTag("BombRockDeployed", fight.helpers.hasRocks());
    }

    boolean startStageRush(MoveAction action, ZaBosses.ShotDefinition def, Vec3 targetPos) {
        Combatant user = action.user;
        Vec3 pos = user.entity.position();
        Vec3 toTarget = user.horizontalOffset(targetPos);
        double distance = toTarget.length();
        double rushDistance = fight.arena.getStageRushDistance(action, targetPos);
        if (rushDistance < 0.5) return false;
        Vec3 direction = distance < 0.1 ? user.forward() : toTarget.scale(1 / distance);
        int ticks = Math.max(4, (int) Math.ceil(rushDistance / Mth.clamp(def.speed() / 20, 1.0, 1.7)));
        user.slide(direction, rushDistance, ticks, fight.tick);
        double radius = Math.max(def.radius(), user.halfWidth() + 0.3);
        Shot shot = new Shot(action, def, pos.add(0, 0.5, 0), Vec3.ZERO, fight.tick, ticks + MegaFight.RUSH_HIT_DELAY, radius);
        shot.pierces = true;
        shot.rider = user;
        shot.lastRiderPos = shot.pos;
        shot.riderOffset = direction.scale(Math.max(0, fight.arena.getFrontOffset(action) - radius * 0.5));
        fight.shots.live.add(shot);
        fight.packets.sendEffect(MegaFightNet.FX_DASH, action, fight.packets.getEffectTargetId(action),
                pos.add(direction.scale(rushDistance)), Vec3.ZERO, 0, ticks, 0);
        if (action.move.number != MegaFight.TAKE_DOWN) {
            fight.packets.sendEffect(MegaFightNet.FX_SHOT, action, shot.id, shot.pos, direction.scale(rushDistance / ticks),
                    radius, ticks, 0);
        }
        return true;
    }

    void onRushEnd(MoveAction action) {
        if (action.move.number != MegaFight.TAKE_DOWN || action.user != fight.boss) return;
        Vec3 centre = fight.boss.centre();
        fight.packets.sendParticles(ParticleTypes.EXPLOSION, centre.x, centre.y, centre.z, 3, 0.8, 0.8, 0.8);
        fight.packets.playBossSound(centre, MegaFightSounds.BOSS_HIT);
        boolean hasHit = !action.trainersHit.isEmpty() || !action.impactShownOn.isEmpty();
        if (!hasHit) fight.phases.setBossTag("rush_stun", true);
    }

    void showStageCharge(MoveAction action, int ticks) {
        action.setPhase(Phase.CHARGE, fight.tick);
        fight.packets.sendEffect(MegaFightNet.FX_CHARGE, action, fight.packets.getEffectTargetId(action),
                action.spot != null ? action.spot : action.user.entity.position(), Vec3.ZERO, action.radius, ticks, 0);
    }

    void showStageRelease(MoveAction action) {
        action.setPhase(Phase.ATTACK, fight.tick);
        fight.packets.sendEffect(MegaFightNet.FX_RELEASE, action, fight.packets.getEffectTargetId(action), fight.reach.getTargetPos(action),
                Vec3.ZERO, action.radius, action.getLoopTicks(), 0);
        fight.packets.playBossSound(fight.boss.centre(), MegaFightSounds.getReleaseSound(action.move, true));
        if (!action.animated) FightPackets.playAnimation(action.user.entity, getAnimationNames(action.move));
    }

    void startTurn(MoveAction action, double degrees, int ticks) {
        ticks = Math.max(1, ticks);
        activeTurns.add(new ActiveTurn(action, degrees, fight.tick, ticks));
        fight.packets.sendEffect(MegaFightNet.FX_TURN, action, -1, action.user.entity.position(), new Vec3(degrees, 0, 0), 0, ticks, 0);
    }

    void tickTurns() {
        activeTurns.removeIf(turning -> turning.action.user.action != turning.action);
        for (ActiveTurn turning : activeTurns) {
            double turnedDegrees = turning.getDegreesAt(fight.tick) - turning.getDegreesAt(fight.tick - 1);
            Combatant user = turning.action.user;
            user.faceYaw((float) (user.entity.getYRot() + turnedDegrees));
            Vec3 centre = user.entity.position();
            for (Shot shot : fight.shots.live) {
                if (shot.action != turning.action || shot.rayEnd == null) continue;
                shot.pos = rotateAround(shot.pos, centre, Math.toRadians(turnedDegrees));
                shot.rayEnd = rotateAround(shot.rayEnd, centre, Math.toRadians(turnedDegrees));
            }
        }
        activeTurns.removeIf(turning -> fight.tick - turning.startedAt >= turning.ticks);
    }

    private static Vec3 rotateAround(Vec3 point, Vec3 centre, double radians) {
        double cos = Math.cos(radians), sin = Math.sin(radians);
        double dx = point.x - centre.x, dz = point.z - centre.z;
        return new Vec3(centre.x + dx * cos - dz * sin, point.y, centre.z + dx * sin + dz * cos);
    }

    boolean isTurning(MoveAction action) {
        return activeTurns.stream().anyMatch(turning -> turning.action == action);
    }

    void blowAway(MoveAction action, Vec3 from, double power, double radius) {
        double blocksWide = radius * fight.arena.getBlocksPerMetre();
        if (power < 0) {
            fight.packets.sendEffect(MegaFightNet.FX_GUST, action, -1, from, new Vec3(-0.045, 0, 0), blocksWide, 400, 0);
            return;
        }

        double maxPush = Math.min(1.2, power * fight.arena.getBlocksPerMetre() / 20);
        fight.packets.sendEffect(MegaFightNet.FX_GUST, action, -1, from, new Vec3(maxPush, 0, 0), blocksWide, 10, 0);
        for (Fighter fighter : fight.fighters.values()) {
            Combatant combatant = fighter.activePartner();
            if (combatant == null) continue;
            Vec3 away = new Vec3(combatant.entity.getX() - from.x, 0, combatant.entity.getZ() - from.z);
            double distanceToEdge = blocksWide - away.length();
            if (distanceToEdge <= 0) continue;
            if (combatant.action != null) fight.moves.cancelMove(combatant, true);
            combatant.slide(away.lengthSqr() < 0.01 ? fight.boss.forward() : away, Math.min(distanceToEdge, maxPush * 10), 10, fight.tick);
        }
    }

    void stopGust() {
        fight.packets.sendEffect(MegaFightNet.FX_GUST, null, fight.boss.entity.getId(), -1, fight.boss.entity.position(),
                Vec3.ZERO, 0, 0, 0);
    }

    boolean placeStageObject(MoveAction action, ZaBosses.ShotDefinition def, Vec3 pos) {
        String object = def.arenaObject();
        double metre = fight.arena.getBlocksPerMetre();
        if (object.startsWith("emw0094_wall") && !object.contains("target")) {
            boolean isWhole = !object.contains("broken");
            Vec3 floorPos = fight.arena.moveToFloor(fight.arena.getArenaSpot(-Math.round(8 * metre), 0));
            int wallId = fight.helpers.placeWalls(8.5 * metre, 8 * metre, 6 * metre, object.contains("_h2"), isWhole);
            if (isWhole) {
                ward = new BossWard(new AABB(floorPos, floorPos).inflate(2.2, 0, 2.2).expandTowards(0, 6 * metre, 0), floorPos, 0.5,
                        fight.boss.maxHp * fight.phases.getCheckShare("Kai") * 2, wallId, -1);
            }
        } else if (object.equals("emw0620_rankiryu_big")) {
            Vec3 floorPos = fight.arena.moveToFloor(pos);
            int shotId = spawnStandingShot(action, def, floorPos, 9 * metre, 400);
            ward = new BossWard(new AABB(floorPos, floorPos).inflate(3 * metre, 0, 3 * metre).expandTowards(0, 6, 0), floorPos, 3 * metre,
                    fight.boss.maxHp * fight.phases.getCheckShare("Kai") * 2, -1, shotId);
            blowAway(action, floorPos, -14, 50);
        } else if (object.startsWith("emw0434")) spawnStandingShot(action, def, fight.arena.moveToFloor(pos), 2.2 * metre, 330);
        else if (object.equals("rankiryu_collision")) fight.helpers.placeWhirl(pos);
        else return object.startsWith("emw0620") || object.startsWith("emw0094_wall");
        return true;
    }

    private int spawnStandingShot(MoveAction action, ZaBosses.ShotDefinition def, Vec3 floorPos, double radius, int ticks) {
        Shot shot = new Shot(action, def, floorPos.add(0, 0.5, 0), Vec3.ZERO, fight.tick, ticks, radius);
        fight.shots.live.add(shot);
        fight.packets.sendEffect(MegaFightNet.FX_SHOT, action, shot.id, shot.pos, Vec3.ZERO, radius, ticks, MegaFightNet.FX_AREA);
        return shot.id;
    }

    void removeWard() {
        BossWard oldWard = ward;
        ward = null;
        if (oldWard != null) {
            fight.shots.endShots(shot -> shot.id == oldWard.shotId);
            stopGust();
        }
        fight.shots.endShots(shot -> shot.bossDef != null && !shot.bossDef.arenaObject().isEmpty());
        fight.helpers.clearWalls();
    }

    void onRockBroken(Vec3 pos) {
        fight.orbs.dropAt(pos, 1, fight.tick, fight.random);
        if (fight.phases.brain != null && !fight.helpers.hasRocks()) fight.phases.brain.removeTag("BombRockDeployed");
    }

    @Nullable
    Shot spawnBossShot(MoveAction action, ZaBosses.ShotDefinition def, Vec3 start, Vec3 pos, Vec3 direction) {
        if (fight.isOver) return null;
        if (def.id() >= DROP_ORBS && def.id() < DROP_ORBS + 3) {
            fight.orbs.drop(fight.boss, def.id() - DROP_ORBS + 1, fight.tick, fight.random);
            return null;
        }

        ZaBosses.Special special = def.special();
        double radius;
        if (special != null && !special.hasPath()) radius = getHitRadius(action, def);
        else radius = def.radius() * (def.scalesWithBoss() ? MoveReach.getSizeScale(action.user) : 1);
        int lifeTicks = Math.max(1, (int) Math.round(def.getLifeSeconds() * 20));
        boolean isRay = def.speed() > 0 && def.motion() == ZaBosses.ShotDefinition.RAY;
        boolean isFlying = def.speed() > 0 && !isRay;
        if (isFlying && (def.shape() == BOX_SHAPE || def.shape() == PILLAR_SHAPE
                || def.childShot() > 0 && !def.canHurt() && direction.y < 0.05 && start.y - fight.arena.getFloorY(start) < 6)) {
            start = new Vec3(start.x, fight.arena.getFloorY(start) + 0.3, start.z);
            direction = new Vec3(direction.x, 0, direction.z).normalize();
        }

        boolean isFutureSightEye = action.move.number == FUTURE_SIGHT && def.childShot() > 0;
        if (action.move.number == FUTURE_SIGHT && isFlying) {
            start = pos.add(0, 4.4, 0);
            direction = fight.reach.getTargetCentre(action).subtract(start).normalize();
        }
        Vec3 shotStart = pos;
        if (def.speed() > 0) shotStart = start;
        Vec3 velocity = isFlying ? direction.scale(def.speed() / 20) : Vec3.ZERO;
        Shot shot = new Shot(action, def, shotStart, velocity, fight.tick, lifeTicks, radius);
        shot.pierces = true;
        if (isFlying && def.homing() > 0) shot.homing = action.target;
        long hitInterval = Math.round(def.hitInterval() * 20);
        if (hitInterval > 0 && hitInterval < lifeTicks) shot.repeatEvery = (int) hitInterval;
        else shot.repeatEvery = 0;
        if (def.childShot() > 0) {
            shot.nextChildAt = fight.tick + (def.dropsChildAtOnce() ? 0 : Math.max(1, Math.round(def.childDelay() * 20)));
        }
        if (isRay) aimRay(shot, def, start, direction, radius);
        if (isRay && def.canHurt() && lifeTicks > 3 * BEAM_HIT_DELAY) shot.startsAt = fight.tick + BEAM_HIT_DELAY;
        fight.shots.live.add(shot);
        if (def.id() == 1222) shot.iciclePos = pos;
        if (special != null && special.bandDirection() != null) {
            startBand(shot, def, pos, radius, lifeTicks);
            return shot;
        }
        if (def.id() == METEOR_BLAST) return shot;
        if (special == null && !isFutureSightEye && !def.canHurt() && !(fight.isZygarde && def.hasLook())
                && (def.landingShot() > 0 || def.childShot() > 0 || !def.hasLook())) {
            return shot;
        }
        Vec3 shownVelocity = isRay ? shot.rayEnd.subtract(start).scale(1.0 / lifeTicks) : shot.velocity;
        double shownRadius;
        if (isFutureSightEye) shownRadius = 1;
        else if (isRay && !def.canHurt()) shownRadius = 0.2;
        else shownRadius = Math.max(Math.min(radius * def.growth(), Math.max(radius, fight.wallRadius)), isRay ? MIN_RAY_RADIUS : 0);
        int flags = action.usesFullZaEffect ? MegaFightNet.FX_FULL : 0;
        if (isRay) flags |= MegaFightNet.FX_RAY;
        else if (!isFlying && shownRadius >= MegaFight.AREA_RADIUS) flags |= MegaFightNet.FX_AREA;
        fight.packets.sendEffect(MegaFightNet.FX_SHOT, action.move, action.user.entity.getId(), shot.id, shot.pos, shownVelocity,
                shownRadius, lifeTicks, flags, def.growth() == 1 ? 0 : def.growthSeconds());
        if (special != null) sendPath(shot, special);
        return shot;
    }

    private void aimRay(Shot shot, ZaBosses.ShotDefinition def, Vec3 start, Vec3 direction, double radius) {
        shot.radius = Math.max(MIN_RAY_RADIUS, radius);
        if (def.special() != null && def.special().hasPath()) {
            shot.rayEnd = getTracePos(def.special(), 0);
            return;
        }
        Vec3 end = start.add(direction.scale(Math.max(8, def.height() > 0 ? def.height() : 40)));
        Vec3 collision = fight.shots.findCollision(start, end, shot.action.user);
        shot.rayEnd = collision == null ? end : collision;
        ZaBosses.ShotDefinition landingDef = collision == null ? null : ZaBosses.getDef(def.landingShot());
        if (landingDef != null) spawnBossShot(shot.action, landingDef, shot.rayEnd, shot.rayEnd, direction);
    }

    private void startBand(Shot shot, ZaBosses.ShotDefinition def, Vec3 pos, double radius, int lifeTicks) {
        shot.isLine = true;
        shot.direction = getBandDirection(def.special().bandDirection());
        shot.length = shot.fullLength = getBandHalfLength(def) * 2;
        fight.shots.playBurstSound(fight.wallCentre.add(0, 1, 0), MegaFightSounds.getImpactSound(shot.action.move, true));
        Vec3 floorPos = fight.arena.moveToFloor(pos);
        shot.pos = floorPos.subtract(shot.direction.scale(getBandHalfLength(def)));
        int effectCount = Math.max(2, (int) Math.ceil(shot.length / (radius * 0.75)) + 1);
        for (int i = 0; i < effectCount; i++) {
            fight.packets.sendEffect(MegaFightNet.FX_SHOT, shot.action, shot.id,
                    shot.pos.add(shot.direction.scale(shot.length * i / (effectCount - 1))).add(0, 0.5, 0), Vec3.ZERO, radius, lifeTicks,
                    MegaFightNet.FX_AREA);
        }
    }

    private void sendPath(Shot shot, ZaBosses.Special special) {
        for (int i = 1; i < special.path().length; i++) {
            double[] previousPoint = special.path()[i - 1];
            double[] nextPoint = special.path()[i];
            fight.packets.sendEffect(MegaFightNet.FX_LEG, shot.action, shot.id, getTracePos(special, nextPoint[0]),
                    new Vec3(previousPoint[0] / 30, (nextPoint[0] - previousPoint[0]) / 30, 0), 0, 0, 0);
        }
    }
}
