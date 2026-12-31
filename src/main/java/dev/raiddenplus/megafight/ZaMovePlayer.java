package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.bodyacts.BodyActs;
import dev.raiddenplus.mega.DynamaxCloud;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static dev.raiddenplus.megafight.BattleMovesClient.*;

// Plays a move from Z-A in a turn based battle
final class ZaMovePlayer {
    private static final double DEFAULT_HIT_TIME = BattleMove.DEFAULT_HIT_TIME;
    private static final double MIN_CHARGE_TIME = 0.35;
    private static final double MAX_FLIGHT_TIME = BattleMove.MAX_FLIGHT_TIME;
    private static final double BEAM_TIME = BattleMove.BEAM_TIME;
    private static final double HIT_INTERVAL = 0.14;
    private static final double MAX_AREA_SECONDS = 2.5;
    private static final double MAX_AROUND_RADIUS = 5;
    private static final double UNDER_TARGET_REACH = 1.5;
    private static final int MAX_UNCOUNTED_HITS = 3;
    private static final int MAX_COUNTED_HITS = 10;
    private static final Set<String> CRY_MOVES = Set.of("growl", "screech", "metalsound", "snarl", "faketears");

    private record Shot(Vec3 from, Vec3 velocity, double radius, double seconds) {}

    private static int lastShotId = -1_000_000;

    private final BattleMoves.MoveUsedPacket used;
    private final ZaMoves.Move move;
    private final Entity user;
    private final boolean hasScript;
    private final boolean isSecondLook;
    private final boolean hasSeparateParts;
    private final boolean isLingering;
    private final boolean isSecondTurn;
    private final int fxFlags;
    private final double gatherTime;

    private boolean canHit;
    private List<Entity> targets;
    private Entity firstTarget;
    private Vec3 toTarget;
    private Vec3 direction;
    private Vec3 sideways;
    private Vec3 mouthPos;

    private boolean isRolling;
    private boolean isArea;
    private boolean isBeam;
    private boolean isFlying;
    private boolean isFalling;
    private boolean isAroundUser;
    private boolean isInFront;
    private boolean isUnderTarget;
    private @Nullable ZaMoves.Bullet flyingBullet, hitBullet;
    private double radius;

    private double hitTime;
    private double releaseTime;
    private double flightTime;
    private int hitCount;

    private ZaMovePlayer(BattleMoves.MoveUsedPacket used, ZaMoves.Move move, Entity user, boolean hasScript) {
        this.used = used;
        this.move = move;
        this.user = user;
        this.hasScript = hasScript;
        isSecondLook = hasScript && user instanceof PokemonEntity pokemon
                && MoveShape.usesSecondLook(move.id, pokemon.getExposedForm().getTypes());
        hasSeparateParts = BattleParts.hasSeparateParts(move.id);
        isLingering = BattleParts.DELAYED_EFFECTS.contains(move.id);
        isSecondTurn = used.turn() == UserPath.COME_ONLY;
        if (!hasScript) fxFlags = 0;
        else if (isSecondLook) fxFlags = MegaFightNet.FX_FULL | MegaFightNet.FX_SECOND;
        else fxFlags = MegaFightNet.FX_FULL;
        gatherTime = BattleParts.getGatherTime(null, move);
    }

    static void play(BattleMoves.MoveUsedPacket used, ZaMoves.Move move, Entity user, Minecraft mc) {
        boolean hasScript = FxScripts.getScript(move.id, move.number) != null;
        if (!hasScript && KeptAnims.getParts(move.id, 0).isEmpty()) return;
        ZaMovePlayer player = new ZaMovePlayer(used, move, user, hasScript);
        if (used.turn() == UserPath.GO_ONLY && !player.isLingering) player.playFirstTurn(mc);
        else if (player.findTargets(mc)) player.playHits();
    }

    private void playFirstTurn(Minecraft mc) {
        Entity foe = getEntity(mc, used.foeId()) instanceof Entity entity ? entity : user;
        send(MegaFightNet.FX_CHARGE, foe.getId(), foe.position(), Vec3.ZERO, 1, gatherTime, fxFlags);
        HandFxClient.setMovePart(user.getId(), UserPath.GO_ONLY, hasSeparateParts ? 0 : gatherTime, 0, false);
        if (hasSeparateParts || !hasScript) {
            runLater(gatherTime, () -> send(hasSeparateParts ? MegaFightNet.FX_RELEASE : MegaFightNet.FX_STOP, foe.getId(), foe.position(),
                    Vec3.ZERO, 1, hasSeparateParts ? 0.5 : 0, fxFlags));
        }
        MoveSoundsClient.playMoveSounds(used.move(), used.look(), user, UserPath.GO_ONLY, gatherTime, gatherTime, List.of(),
                BattleMovesClient::runLater);
    }

    private boolean findTargets(Minecraft mc) {
        canHit = !isSecondLook && (!move.isStatus() || MoveShape.hasTargetEffects(move)) && !(isLingering && isSecondTurn);
        targets = isSecondLook ? new ArrayList<>() : getTargets(used, mc);
        if (targets.isEmpty()) {
            if (canHit && !move.affectsUser) return false;
            targets.add(user);
        }
        firstTarget = targets.getFirst();
        return true;
    }

    private void playHits() {
        aim();
        readShape();
        pickTimes();
        startCharging();
        moveUser();
        runLater(releaseTime, () -> send(MegaFightNet.FX_RELEASE, firstTarget.getId(), firstTarget.position(), Vec3.ZERO, radius,
                Math.max(0.3, move.loopFrames / 30.0), fxFlags));
        playSounds();
        if (canHit) shoot();
    }

    private void aim() {
        toTarget = new Vec3(firstTarget.getX() - user.getX(), 0, firstTarget.getZ() - user.getZ());
        if (toTarget.lengthSqr() < 1.0E-4) direction = Vec3.directionFromRotation(0, user.getYRot());
        else direction = toTarget.normalize();
        sideways = new Vec3(-direction.z, 0, direction.x);
        mouthPos = getMiddle(user).add(direction.scale(user.getBbWidth() / 2 + 0.2)).add(sideways.scale(move.offsetX))
                .add(0, move.offsetY, 0);
    }

    private void readShape() {
        MoveAction.Placement placement = MoveShape.getPlacement(false, move);
        isRolling = RollingWave.MOVES.contains(move.id);
        isArea = AreaMoves.isAreaMove(move);
        isUnderTarget = placement == MoveAction.Placement.AROUND_USER && move.origin == ZaMoves.ORIGIN_USER_FLOOR && firstTarget != user
                && !isRolling;
        isAroundUser = placement == MoveAction.Placement.AROUND_USER && !isUnderTarget;
        isInFront = placement == MoveAction.Placement.IN_FRONT;
        isBeam = placement == MoveAction.Placement.LINE;
        isFlying = placement == MoveAction.Placement.FLYING;

        flyingBullet = MoveShape.getBullets(move).filter(bullet -> bullet.velocity() > 0).findFirst().orElse(null);
        hitBullet = MoveShape.getBullets(move).filter(bullet -> bullet.velocity() <= 0 && bullet.getHitRadius() > 0)
                .reduce((largest, bullet) -> bullet.getHitRadius() > largest.getHitRadius() ? bullet : largest).orElse(null);
        isFalling = MoveShape.isFalling(move);
        ZaMoves.Bullet mainBullet = hitBullet;
        if (isBeam) mainBullet = MoveShape.getMainBeamAttack(move).bullets().getFirst();
        else if ((isFalling || isFlying) && flyingBullet != null) mainBullet = flyingBullet;
        double userScale = 1;
        if (mainBullet != null && mainBullet.scalesWithAttacker()) userScale = Mth.clamp(user.getBbWidth() / 1.2, 0.75, 2.5);
        radius = mainBullet == null ? 1 : Math.max(0.3, mainBullet.getHitRadius() * userScale);
    }

    private void pickTimes() {
        boolean isOnlyTheHit = hasSeparateParts && isSecondTurn;
        hitTime = Math.max(isOnlyTheHit ? 0.5 : DEFAULT_HIT_TIME, used.hitTime());
        if (isOnlyTheHit) releaseTime = 0.1;
        else if (canHit && hitTime > DEFAULT_HIT_TIME) releaseTime = DEFAULT_HIT_TIME;
        else releaseTime = Math.max(MIN_CHARGE_TIME, DEFAULT_HIT_TIME - getTravelTime());
        flightTime = Math.max(0.05, hitTime - releaseTime);
        if (move.shotsMax <= 1) hitCount = 1;
        else if (used.hitCount() > 0) hitCount = Math.min(MAX_COUNTED_HITS, used.hitCount());
        else hitCount = Math.min(MAX_UNCOUNTED_HITS, move.shotsMax);
    }

    private double getTravelTime() {
        double distance = mouthPos.distanceTo(getMiddle(firstTarget));
        if (!canHit) return DEFAULT_HIT_TIME / 2;
        if (isFalling && flyingBullet != null) return move.offsetY / flyingBullet.velocity();
        if (isBeam) {
            if (isRolling) return RollingWave.getSeconds(distance);
            return BEAM_TIME;
        }
        if (isFlying && flyingBullet != null) return Math.min(MAX_FLIGHT_TIME, distance / flyingBullet.velocity());
        return 0.05;
    }

    private void startCharging() {
        if (!hasSeparateParts || !isSecondTurn) BodyActs.onMoveUsed(user, used.move(), releaseTime);
        send(MegaFightNet.FX_CHARGE, firstTarget.getId(), firstTarget.position(), Vec3.ZERO, radius, releaseTime, fxFlags);
        if (used.turn() != UserPath.WHOLE_MOVE) {
            HandFxClient.setMovePart(user.getId(), used.turn(), 0,
                    isSecondTurn && !hasSeparateParts ? BattleParts.getLeadTime(gatherTime) : 0, isSecondTurn && hasSeparateParts);
        }
    }

    private void moveUser() {
        HandFx.Use use = HandFxClient.getLatestUse(user.getId());
        boolean dashes = canHit && firstTarget != user && FxScripts.hasDash(move.id, move.number);
        if (dashes && targets.size() == 1 && (used.turn() == UserPath.WHOLE_MOVE || isSecondTurn && !hasSeparateParts)
                && !UserMoves.isAway(user.getId()) && !DynamaxCloud.isDynamaxed(user) && !BodyActs.travels(user, used.move())) {
            UserPath path = UserPath.createRun(getBody(user), getBody(firstTarget), releaseTime,
                    getResult(used, firstTarget) != BattleStage.Result.MISS);
            UserMoves.start(user, path, -1, false);
            use.setDash(path);
        } else if (dashes || canHit && !isArea && !CRY_MOVES.contains(move.id) && (isInFront || move.origin == ZaMoves.ORIGIN_RUSH)) {
            use.isBesideTarget = true;
        }
    }

    private void playSounds() {
        List<MoveSoundsClient.Hit> hits = new ArrayList<>();
        for (int i = 0; i < hitCount && canHit; i++) {
            for (Entity target : targets) {
                if (getResult(used, target) == BattleStage.Result.HIT) {
                    hits.add(new MoveSoundsClient.Hit(hitTime + i * HIT_INTERVAL, getMiddle(target), target));
                }
            }
        }
        MoveSoundsClient.playMoveSounds(used.move(), used.look(), user, used.turn(), releaseTime, hitTime, hits,
                BattleMovesClient::runLater);
    }

    private void shoot() {
        boolean hitsAllAtOnce = isBeam || isAroundUser || isArea && !isUnderTarget && !isFlying;
        for (Entity target : hitsAllAtOnce ? List.of(firstTarget) : targets) {
            BattleStage.Result result = getResult(used, target);
            if (result != BattleStage.Result.BLOCKED || hitsAllAtOnce || dropsDown() || isFlying) shootAt(target, result);
        }
        if (!hitsAllAtOnce) return;
        for (Entity other : targets) {
            if (other != firstTarget && getResult(used, other) == BattleStage.Result.HIT) {
                runLater(hitTime, () -> sendHit(other, getMiddle(other)));
            }
        }
    }

    private boolean dropsDown() { return isFalling && (isBeam || flyingBullet != null || hitBullet != null); }

    private void shootAt(Entity target, BattleStage.Result result) {
        boolean reachesTarget = result != BattleStage.Result.MISS;
        Vec3 aimPos = getMiddle(target).add(reachesTarget ? Vec3.ZERO : sideways.scale(target.getBbWidth() / 2 + 0.8));
        Shot shot;
        if (dropsDown()) shot = dropOnto(target, aimPos);
        else if (isBeam) shot = shootBeam(target, aimPos);
        else if (isFlying) shot = throwAt(aimPos, reachesTarget);
        else shot = hitArea(target, aimPos);

        int shotFlags;
        if (isArea && !dropsDown() && !isBeam && !isFlying) shotFlags = fxFlags | MegaFightNet.FX_AREA;
        else shotFlags = fxFlags;
        for (int i = 0; i < hitCount; i++) {
            double delay = i * HIT_INTERVAL;
            int shotId = --lastShotId;
            runLater(releaseTime + delay,
                    () -> send(MegaFightNet.FX_SHOT, shotId, shot.from, shot.velocity, shot.radius, shot.seconds, shotFlags));
            if (reachesTarget && isFlying && !dropsDown()) {
                runLater(hitTime + delay, () -> send(MegaFightNet.FX_SHOT_END, shotId, aimPos, Vec3.ZERO, 0, 0, fxFlags));
            }
            if (result == BattleStage.Result.HIT) runLater(hitTime + delay, () -> sendHit(target, aimPos));
        }
    }

    private Shot dropOnto(Entity target, Vec3 aimPos) {
        Vec3 from = new Vec3(aimPos.x, target.getY() + move.offsetY, aimPos.z);
        return new Shot(from, new Vec3(0, -move.offsetY / flightTime / 20, 0), radius, flightTime);
    }

    private Shot shootBeam(Entity target, Vec3 aimPos) {
        Vec3 toAim = aimPos.subtract(mouthPos).multiply(1, isRolling ? 0 : 1, 1);
        double halfWidth = target.getBbWidth() / 2;
        double length = isRolling ? toAim.length() + halfWidth + 1 : toAim.length() * 1.1 + halfWidth;
        double seconds = isRolling ? RollingWave.getSeconds(length) : BEAM_TIME + 0.4;
        return new Shot(mouthPos, toAim.normalize().scale(length / seconds / 20), radius, seconds);
    }

    private Shot throwAt(Vec3 aimPos, boolean reachesTarget) {
        return new Shot(mouthPos, aimPos.subtract(mouthPos).scale(1 / flightTime / 20), radius,
                reachesTarget ? flightTime : flightTime * 1.6);
    }

    private Shot hitArea(Entity target, Vec3 aimPos) {
        double seconds = 0.4;
        if (hitBullet != null) seconds = Math.min(MAX_AREA_SECONDS, Math.max(0.3, hitBullet.getLifeSeconds()));
        if (isAroundUser) {
            double reach = Math.hypot(toTarget.x, toTarget.z) + firstTarget.getBbWidth() / 2;
            return new Shot(user.position().add(0, 0.5, 0), Vec3.ZERO, Mth.clamp(reach, radius, Math.max(radius, MAX_AROUND_RADIUS)),
                    seconds);
        }
        double areaRadius = isUnderTarget ? target.getBbWidth() / 2 + UNDER_TARGET_REACH : radius;
        if (isArea) return new Shot(target.position().add(0, 0.5, 0), Vec3.ZERO, areaRadius, seconds);
        double depth = target == user ? 0 : target.getBbWidth() * 0.3;
        Vec3 closerOffset = move.id.equals("waterfall") ? direction.scale(2 - target.getBbWidth() / 2) : Vec3.ZERO;
        return new Shot(aimPos.subtract(direction.scale(depth)).add(closerOffset), Vec3.ZERO, areaRadius, seconds);
    }

    private void sendHit(Entity target, Vec3 pos) {
        send(MegaFightNet.FX_HIT, target.getId(), pos, Vec3.ZERO, move.power, 0, fxFlags);
    }

    private void send(int kind, int targetId, Vec3 pos, Vec3 velocity, double radius, double seconds, int flags) {
        if (MegaFightClient.isActive()) return;
        int ticks = Math.max(kind == MegaFightNet.FX_HIT ? 0 : 1, (int) Math.round(seconds * 20));
        HandFxClient.handle(new MegaFightNet.Fx(kind, move.number, Mth.clamp(move.type, 0, 17), user.getId(), targetId, (float) pos.x,
                (float) pos.y, (float) pos.z, (float) velocity.x, (float) velocity.y, (float) velocity.z, (float) radius, ticks, flags, 0));
    }
}
