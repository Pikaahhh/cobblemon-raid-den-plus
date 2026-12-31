package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.pokemon.Pokemon;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.*;

final class PartnerSpots {
    private static final double FOLLOW_DISTANCE = 3.5;
    private static final double FOLLOW_ANGLE = 45;
    private static final double FOLLOW_START_DISTANCE = 1.0;

    private static final double WALK_WITHIN_DISTANCE = 1.0;
    private static final double ARRIVED_DISTANCE = 0.5;
    private static final double RETURN_DISTANCE = 6;
    private static final double HOLD_BOSS_DISTANCE = 4;
    private static final double TELEPORT_DISTANCE = 24;
    private static final float REST_TURN_DEGREES = 30f;
    private static final double LOCK_SIDE_ANGLE = 80;
    private static final double LOCK_SIDE_DISTANCE = 3;

    private static final double CAMERA_BACK = 3;
    private static final double CAMERA_SHOULDER = 0.3;
    private static final double CAMERA_LOCKED_SHOULDER = 0.85;

    private static final double SPOT_STEP_DEGREES = 20;
    private static final double VIEW_MARGIN = 0.4;
    private static final double WIDE_HALF_WIDTH = 1.5;
    private static final double WIDE_HEIGHT = 3;
    private static final double MIN_GAP = 0.4;
    private static final double RING_GAP = 1.5;

    private static final int SPOT_TRIES = 4;
    private static final int SPOTS_PER_RING = 15;
    private static final int RETURN_AFTER_TICKS = 50;

    static final double RING_STEP_DEGREES = 25;
    private static final double WALK_SPEED = 0.07;
    private static final double SMALL_RUN_SPEED = 0.16;
    private static final double MEDIUM_RUN_SPEED = 0.19;
    private static final double LARGE_RUN_SPEED = 0.23;
    private static final double HUGE_RUN_SPEED = 0.27;
    private static final double SMALL_HALF_WIDTH = 0.35;
    private static final double MEDIUM_HALF_WIDTH = 0.6;
    private static final double LARGE_HALF_WIDTH = 1.3;
    private static final double ACCELERATION = 0.05;
    private static final double MIN_TURNING_SPEED = 0.35;

    private record Landing(Vec3 spot, double halfWidth) {}

    private final MegaFight fight;
    private final List<Landing> landings = new ArrayList<>();

    PartnerSpots(MegaFight fight) { this.fight = fight; }

    Vec3 findStartSpot(ServerPlayer player, Pokemon lead) {
        double halfWidth = getHalfWidth(lead);
        Vec3 forward = Vec3.directionFromRotation(0, fight.inArena ? MegaArena.YAW : player.getYRot());
        Vec3 wideLanding = getWideLanding(player, lead, forward);
        Vec3 spot;
        if (wideLanding != null) {
            spot = wideLanding;
        } else if (fight.inArena) {
            spot = player.position().add(forward.scale(MegaArena.TRAINER_DISTANCE - MegaArena.PARTNER_DISTANCE));
        } else {
            spot = getRestSpot(player, halfWidth);
        }

        if (!landings.isEmpty()) {
            Vec3 right = new Vec3(-forward.z, 0, forward.x);
            Vec3 sidestep = right.scale(spot.subtract(landings.getFirst().spot).dot(right) < 0 ? -0.25 : 0.25);
            for (int i = 0; i < 80 && !isClearOfOthers(spot, halfWidth); i++) spot = spot.add(sidestep);
        }
        landings.add(new Landing(spot, halfWidth));
        return spot;
    }

    private boolean isClearOfOthers(Vec3 spot, double halfWidth) {
        return landings.stream().allMatch(landing -> areApart(landing.spot, landing.halfWidth, spot, halfWidth));
    }

    @Nullable
    Vec3 getWideLanding(ServerPlayer player, Pokemon pokemon, Vec3 heading) {
        double halfWidth = getHalfWidth(pokemon);
        double height = pokemon.getForm().getHitbox().height() * pokemon.getForm().getBaseScale();
        if (halfWidth < WIDE_HALF_WIDTH && height < WIDE_HEIGHT) return null;
        float yaw = Combatant.yawOf(heading);
        double distance = Math.max(LOCK_SIDE_DISTANCE,
                PartnerPlace.getDistanceBeside(PartnerPlace.getSize(pokemon, halfWidth, height)) - halfWidth - player.getBbWidth() / 2);
        Vec3 right = getSpotBeside(player, yaw, LOCK_SIDE_ANGLE, distance, halfWidth);
        Vec3 left = getSpotBeside(player, yaw, -LOCK_SIDE_ANGLE, distance, halfWidth);
        if (isInsideWall(right, halfWidth) || !isInsideWall(left, halfWidth)) return right;
        return left;
    }

    static double getHalfWidth(Pokemon pokemon) {
        return pokemon.getForm().getHitbox().width() * pokemon.getForm().getBaseScale() / 2;
    }

    static boolean areApart(Vec3 a, double halfWidthA, Vec3 b, double halfWidthB) {
        return Math.hypot(a.x - b.x, a.z - b.z) >= halfWidthA + halfWidthB + MIN_GAP;
    }

    static Vec3 getRestSpot(ServerPlayer player, double halfWidth) {
        return getSpotAround(player, Vec3.directionFromRotation(0, player.getYRot()).normalize(), FOLLOW_ANGLE,
                FOLLOW_DISTANCE + halfWidth + player.getBbWidth() / 2);
    }

    private static Vec3 getSpotBeside(ServerPlayer player, float yaw, double angle, double distance, double halfWidth) {
        return getSpotAround(player, Vec3.directionFromRotation(0, Float.isNaN(yaw) ? player.getYRot() : yaw), angle,
                distance + halfWidth + player.getBbWidth() / 2);
    }

    private static Vec3 getSpotAround(ServerPlayer player, Vec3 forward, double angle, double distance) {
        Vec3 right = new Vec3(-forward.z, 0, forward.x);
        double radians = Math.toRadians(angle);
        return player.position().add(forward.scale(Math.cos(radians)).add(right.scale(Math.sin(radians))).scale(distance));
    }

    void follow(Fighter fighter, ServerPlayer player, Combatant combatant) {
        Combatant boss = fight.boss;
        long tick = fight.tick;
        Vec3 pos = combatant.entity.position();
        Vec3 trainerPos = player.position();
        double trainerDistance = combatant.horizontalDistance(trainerPos);
        if (Float.isNaN(fighter.restYaw) || fighter.lockOn
                || Math.abs(Mth.wrapDegrees(player.getYRot() - fighter.restYaw)) > REST_TURN_DEGREES) {
            fighter.restYaw = player.getYRot();
        }

        Vec3 spot = findViewSpot(fighter, player, combatant);
        if (trainerDistance > TELEPORT_DISTANCE || Math.abs(pos.y - trainerPos.y) > 12) {
            combatant.teleport(ArenaSpots.findGround(fight.level, spot, trainerPos.y));
            fighter.holdingPosition = fighter.following = false;
            return;
        }

        Vec3 lookAt = boss.isAlive() ? boss.centre() : null;
        if (fighter.holdingPosition) {
            Vec3 look = Vec3.directionFromRotation(0, player.getYRot());
            boolean isBehind = (pos.x - trainerPos.x) * look.x + (pos.z - trainerPos.z) * look.z < 0;
            boolean isNearBoss = boss.isAlive() && boss.horizontalDistance(pos) - boss.halfWidth()
                    - combatant.halfWidth() <= HOLD_BOSS_DISTANCE;
            if (isNearBoss && !isBehind && isVisible(getCameraPos(fighter, player), pos, combatant.halfWidth())
                    && !blocksBoss(combatant, pos) && trainerDistance <= RETURN_DISTANCE + combatant.halfWidth()
                    && fighter.movingTicks < RETURN_AFTER_TICKS) {
                combatant.stand(lookAt, ACCELERATION, tick);
                return;
            }
            fighter.holdingPosition = false;
            fighter.following = true;
        }

        Vec3 toSpot = combatant.horizontalOffset(spot);
        double distance = toSpot.length();
        if (fighter.following) fighter.following = distance >= ARRIVED_DISTANCE;
        else fighter.following = distance > FOLLOW_START_DISTANCE;
        if (!fighter.following) {
            combatant.stand(lookAt, ACCELERATION, tick);
            return;
        }
        double speed = distance >= WALK_WITHIN_DISTANCE ? getRunSpeed(combatant) : WALK_SPEED;
        Vec3 movement = steerAround(pos, toSpot.scale(Math.min(speed, distance) / distance), combatant.halfWidth(),
                getObstacles(fighter), 2.5);
        if (movement.lengthSqr() > 1.0E-6) {
            movement = movement.add(getSidestep(pos, movement.normalize(), combatant.halfWidth(), trainerPos, 0.3, 2)
                    .scale(movement.length()));
        }

        if (combatant.isBlocked(spot, tick)) {
            Vec3 pathStep = combatant.findPathDirection(spot, tick);
            if (pathStep == null && distance > RETURN_DISTANCE) {
                combatant.teleport(ArenaSpots.findGround(fight.level, spot, trainerPos.y));
                return;
            }
            if (pathStep == null) {
                fighter.following = false;
                combatant.stand(lookAt, ACCELERATION, tick);
                return;
            }
            movement = pathStep.scale(Math.max(movement.length(), WALK_SPEED));
        }
        combatant.steer(slowWhileTurning(combatant, movement), ACCELERATION, null, tick);
    }

    private Vec3 findViewSpot(Fighter fighter, ServerPlayer player, Combatant combatant) {
        double halfWidth = combatant.halfWidth();
        Vec3 wideSpot = findWideSpot(fighter, player, fighter.restYaw, PartnerPlace.getSize(combatant.entity), combatant);
        if (wideSpot != null) return fighter.restSpot = wideSpot;

        double angle = FOLLOW_ANGLE;
        double distance = FOLLOW_DISTANCE;
        if (fighter.lockOn) {
            angle = LOCK_SIDE_ANGLE;
            distance = LOCK_SIDE_DISTANCE;
        }

        Vec3 camera = getCameraPos(fighter, player);
        Vec3 fallback = null;
        for (int i = 0; i <= SPOT_TRIES + (fight.fighters.size() > 1 ? 3 * SPOTS_PER_RING : 0); i++) {
            int ringIndex = i - SPOT_TRIES - 1;
            Vec3 spot;
            if (ringIndex < 0) {
                spot = getSpotBeside(player, fighter.restYaw, angle + i * SPOT_STEP_DEGREES, distance, halfWidth);
            } else {
                spot = getSpotBeside(player, fighter.restYaw, angle + ringIndex % SPOTS_PER_RING * RING_STEP_DEGREES,
                    distance + ringIndex / SPOTS_PER_RING * RING_GAP, halfWidth);
            }
            if (!isVisible(camera, spot, halfWidth) || !hasRoom(fighter, spot, halfWidth)) continue;
            if (!blocksBoss(combatant, spot)) return fighter.restSpot = spot;
            if (fallback == null) fallback = spot;
        }
        return fighter.restSpot = fallback != null ? fallback : getSpotBeside(player, fighter.restYaw, angle, distance, halfWidth);
    }

    private @Nullable Vec3 findWideSpot(Fighter fighter, ServerPlayer player, float yaw, PartnerPlace.Size size, Combatant combatant) {
        double halfWidth = size.halfWidth();
        double distance = PartnerPlace.getDistanceBeside(size) - (halfWidth + player.getBbWidth() / 2);
        if (distance <= LOCK_SIDE_DISTANCE) return null;

        Vec3 right = Vec3.directionFromRotation(0, yaw + 90);
        Vec3 camera = getCameraPos(fighter, player);
        Vec3 fallback = null;
        int firstSide = 1;
        if (fighter.restSpot != null && combatant.entity.position().subtract(player.position()).dot(right) < 0) {
            firstSide = -1;
        }
        for (int side : new int[]{firstSide, -firstSide}) {
            for (int i = 0; i <= SPOT_TRIES; i++) {
                Vec3 spot = getSpotBeside(player, yaw, side * (LOCK_SIDE_ANGLE + i * SPOT_STEP_DEGREES), distance, halfWidth);
                if (!isInsideWall(spot, halfWidth)) continue;
                if (fallback == null) fallback = spot;
                if (isVisible(camera, spot, halfWidth) && hasRoom(fighter, spot, halfWidth) && !blocksBoss(combatant, spot)) return spot;
            }
        }
        return fallback;
    }

    boolean isInsideWall(Vec3 spot, double halfWidth) {
        return spot.subtract(fight.wallCentre).horizontalDistance() <= fight.wallRadius - halfWidth - 0.5;
    }

    private boolean blocksBoss(Combatant combatant, Vec3 spot) {
        return getHiddenAmount(combatant, spot) > PartnerPlace.MAX_HIDDEN;
    }

    double getHiddenAmount(Combatant combatant, Vec3 spot) {
        Combatant boss = fight.boss;
        PartnerPlace.Size size = boss.isAlive() ? PartnerPlace.getSize(combatant.entity) : null;
        if (size == null || !size.isLarge()) return 0;
        PartnerPlace.Size bossSize = PartnerPlace.getSize(boss.entity);
        Vec3 bossPos = boss.entity.position();
        double mostHidden = 0;
        for (Fighter fighter : fight.fighters.values()) {
            ServerPlayer player = fight.getPlayer(fighter);
            if (player == null) continue;
            mostHidden = Math.max(mostHidden, PartnerPlace.getHiddenAmount(getCameraPos(fighter, player), bossPos, bossSize, spot,
                    Combatant.yawOf(bossPos.subtract(spot)), size));
        }
        return mostHidden;
    }

    private boolean hasRoom(Fighter fighter, Vec3 spot, double halfWidth) {
        boolean joinedBefore = true;
        for (Fighter other : fight.fighters.values()) {
            if (other == fighter) {
                joinedBefore = false;
                continue;
            }
            ServerPlayer player = fight.getPlayer(other);
            if (player != null && !other.outOfFight && !areApart(player.position(), player.getBbWidth() / 2, spot, halfWidth)) return false;
            Combatant combatant = other.activePartner();
            if (!joinedBefore || combatant == null) continue;
            Vec3 otherSpot;
            if (combatant.action != null || other.holdingPosition || other.restSpot == null) {
                otherSpot = combatant.entity.position();
            } else {
                otherSpot = other.restSpot;
            }
            if (!areApart(otherSpot, combatant.halfWidth(), spot, halfWidth)) return false;
        }
        return true;
    }

    private List<Combatant> getObstacles(Fighter fighter) {
        List<Combatant> obstacles = new ArrayList<>(List.of(fight.boss));
        for (Fighter other : fight.fighters.values()) {
            if (other != fighter && other.activePartner() != null) obstacles.add(other.activePartner());
        }
        return obstacles;
    }

    private static Vec3 getCameraPos(Fighter fighter, ServerPlayer player) {
        Vec3 look = Vec3.directionFromRotation(player.getXRot(), player.getYRot());
        Vec3 forward = Vec3.directionFromRotation(0, player.getYRot());
        Vec3 right = new Vec3(-forward.z, 0, forward.x);
        return player.getEyePosition().subtract(look.scale(CAMERA_BACK))
                .add(right.scale(fighter.lockOn ? CAMERA_LOCKED_SHOULDER : CAMERA_SHOULDER));
    }

    private boolean isVisible(Vec3 camera, Vec3 spot, double halfWidth) {
        Combatant boss = fight.boss;
        if (!boss.isAlive()) return true;
        Vec3 bossPos = boss.entity.position();
        double blockRadius = boss.halfWidth() + halfWidth * 0.5 + VIEW_MARGIN;
        if (boss.horizontalDistance(spot) < boss.halfWidth() + halfWidth + VIEW_MARGIN) return false;
        double dx = spot.x - camera.x, dz = spot.z - camera.z;
        double lengthSqr = dx * dx + dz * dz;
        if (lengthSqr < 1.0E-4) return true;
        double t = Mth.clamp(((bossPos.x - camera.x) * dx + (bossPos.z - camera.z) * dz) / lengthSqr, 0, 1);
        double missX = camera.x + dx * t - bossPos.x, missZ = camera.z + dz * t - bossPos.z;
        return missX * missX + missZ * missZ > blockRadius * blockRadius || t >= 1;
    }

    static double getRunSpeed(Combatant combatant) {
        double halfWidth = combatant.halfWidth();
        if (halfWidth <= SMALL_HALF_WIDTH) return SMALL_RUN_SPEED;
        if (halfWidth <= MEDIUM_HALF_WIDTH) return MEDIUM_RUN_SPEED;
        return halfWidth <= LARGE_HALF_WIDTH ? LARGE_RUN_SPEED : HUGE_RUN_SPEED;
    }

    static Vec3 slowWhileTurning(Combatant combatant, Vec3 movement) {
        if (movement.lengthSqr() < 1.0E-6) return movement;
        double degreesLeft = Math.min(90, Math.abs(Mth.wrapDegrees(Combatant.yawOf(movement) - combatant.entity.getYRot())));
        return movement.scale(Math.max(MIN_TURNING_SPEED, Math.cos(Math.toRadians(degreesLeft))));
    }

    static Vec3 steerAround(Vec3 pos, Vec3 movement, double halfWidth, List<Combatant> obstacles, double lookAhead) {
        double speed = movement.length();
        if (speed < 1.0E-4) return movement;
        Vec3 direction = movement.scale(1 / speed);
        Vec3 push = Vec3.ZERO;
        for (Combatant obstacle : obstacles) {
            if (!obstacle.entity.isRemoved()) {
                push = push.add(getSidestep(pos, direction, halfWidth, obstacle.entity.position(), obstacle.halfWidth(), lookAhead));
            }
        }
        if (push.lengthSqr() < 1.0E-8) return movement;
        return direction.add(push).normalize().scale(speed);
    }

    static Vec3 getSidestep(Vec3 pos, Vec3 direction, double halfWidth, Vec3 centre, double radius, double lookAhead) {
        Vec3 toCentre = new Vec3(centre.x - pos.x, 0, centre.z - pos.z);
        double ahead = toCentre.dot(direction);
        if (ahead <= 0 || ahead > lookAhead + radius) return Vec3.ZERO;
        Vec3 lateral = toCentre.subtract(direction.scale(ahead));
        double sideDistance = lateral.length();
        double neededDistance = radius + halfWidth + 0.4;
        if (sideDistance >= neededDistance) return Vec3.ZERO;
        Vec3 away;
        if (sideDistance < 1.0E-3) away = new Vec3(-direction.z, 0, direction.x);
        else away = lateral.scale(-1 / sideDistance);
        return away.scale(2 * (neededDistance - sideDistance) / neededDistance * (1 - ahead / (lookAhead + radius)));
    }
}
