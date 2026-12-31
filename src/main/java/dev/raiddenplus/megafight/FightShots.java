package dev.raiddenplus.megafight;

import dev.raiddenplus.megafight.MoveAction.Placement;
import net.minecraft.core.particles.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.function.Predicate;

import static dev.raiddenplus.megafight.MoveShape.*;

// Everything that flies, falls or stays on the ground and can hit someone
final class FightShots {
    static final int LINE_LINGER_TICKS = 8;
    static final double BOSS_SHOT_HEIGHT = 1.0;
    static final Set<String> EXPLODING_MOVES = Set.of("fireblast", "magnetbomb");
    static final Set<String> BLAST_HITS_AGAIN = Set.of("magnetbomb");
    private static final int BLIZZARD = 2059;

    private final MegaFight fight;
    final List<Shot> live = new ArrayList<>();
    private long lastBurstAt = -1;

    FightShots(MegaFight fight) { this.fight = fight; }

    private void spawnBlast(MoveAction action) {
        ZaMoves.Bullet bullet = action.blastHit.bullets().getFirst();
        long landsAt = fight.tick + action.blastDelay;
        Shot shot = new Shot(action, action.blastHit, bullet, action.blastPos.add(0, 0.5, 0), Vec3.ZERO,
                landsAt + Math.max(1, Math.round(bullet.getLifeSeconds() * 20)), action.blastRadius);
        shot.startsAt = landsAt;
        live.add(shot);
    }

    private void showBlast(Shot shot) {
        if (shot.action.placement == Placement.FLYING) {
            fight.packets.sendEffect(MegaFightNet.FX_SHOT, shot.action, shot.id, shot.pos, Vec3.ZERO, shot.radius,
                    (int) (shot.endsAt - fight.tick), MegaFightNet.FX_AREA);
            return;
        }
        double spread = shot.radius * 0.4;
        fight.packets.sendParticles(ParticleTypes.EXPLOSION_EMITTER, shot.pos.x, shot.pos.y + 0.5, shot.pos.z, 1, 0, 0, 0);
        fight.packets.sendParticles(ParticleTypes.EXPLOSION, shot.pos.x, shot.pos.y + 0.5, shot.pos.z, 24, spread, 0.4, spread);
        MegaFightSounds.play(fight.level, shot.pos, MegaFightSounds.getImpactSound(shot.action.move, true), SoundSource.HOSTILE,
                MegaFightSounds.BOSS_VOLUME, 0.8f);
    }

    private void spawnStrike(MoveAction action) {
        if (action.placement == Placement.LINE) {
            ZaMoves.Attack attack = getFirstAttack(action.move);
            spawnLine(action, attack, getFirstBullet(attack));
            return;
        }
        Vec3 pos;
        if (action.placement == Placement.AROUND_USER) pos = action.user.entity.position().add(0, 0.5, 0);
        else pos = getStrikePos(action);
        if ((action.battleMove.effectPath == BattleMove.EffectPath.THROWN || action.battleMove.effectPath == BattleMove.EffectPath.WAVE)
                && fight.solids.findHit(action.user.centre(), pos) instanceof Vec3 collision) {
            pos = collision;
        }
        live.add(new Shot(action, pos, fight.tick + Mth.clamp(Math.round(action.battleMove.effectSeconds * 20), 4, 20), action.radius));
    }

    void fireShot(MoveAction action) {
        if (action.battleMove != null) {
            spawnStrike(action);
            return;
        }

        if (action.blastHit != null) spawnBlast(action);
        if (action.placement == Placement.LINE) {
            ZaMoves.Attack beam = getMainBeamAttack(action.move);
            for (ZaMoves.Attack attack : beam == DEFAULT_ATTACK ? List.of(beam) : action.move.attacks) {
                if (attack == beam || startsWithMovingBullet(attack)) spawnLine(action, attack, attack.bullets().getFirst());
            }
            return;
        }

        boolean isExploding = !action.isMarked() && action.placement == Placement.FLYING && EXPLODING_MOVES.contains(action.move.id);
        Shot thrown = null;
        for (ZaMoves.Attack attack : action.move.attacks.isEmpty() ? List.of(DEFAULT_ATTACK) : action.move.attacks) {
            for (ZaMoves.Bullet bullet : attack.bullets().isEmpty() ? DEFAULT_ATTACK.bullets() : attack.bullets()) {
                boolean isFlying = bullet.velocity() > 0;
                if (isCarrier(action.user.isBoss(), action.move, bullet) || action.blastHit != null && !isFlying) continue;
                if (thrown != null && !isFlying) {
                    thrown.landing.add(new Shot.Landing(attack, bullet));
                    continue;
                }
                spawnShot(action, attack, bullet);
                if (isExploding && thrown == null && isFlying) thrown = live.getLast();
            }
        }
    }

    private void spawnShot(MoveAction action, ZaMoves.Attack attack, ZaMoves.Bullet bullet) {
        Combatant user = action.user;
        double radius = MoveReach.getBulletRadius(action, bullet);
        double speed = bullet.velocity() / 20.0;
        long until = fight.tick + Math.max(1, Math.round(bullet.getLifeSeconds() * 20));
        Vec3 target = fight.reach.getTargetPos(action);
        Vec3 direction = user.directionTo(target);
        int areaFlag = 0;
        Shot shot;
        if (bullet.velocity() > 0 && isFalling(action.move)) {
            Vec3 start = (action.isMarked() ? action.spot : target).add(0, action.move.offsetY, 0);
            shot = new Shot(action, attack, bullet, start, new Vec3(0, -speed, 0),
                    fight.tick + (long) Math.ceil(action.move.offsetY / speed) + 1, radius);
            shot.pierces = action.isMarked();
        } else if (bullet.velocity() > 0 && action.isMarked()) {
            shot = createBossShot(action, attack, bullet, radius, direction);
        } else if (bullet.velocity() > 0) {
            Vec3 start = MoveReach.getSpawnPoint(user, direction);
            Vec3 toTarget = fight.reach.getTargetCentre(action).subtract(start);
            double distance = toTarget.length() + 2;
            if (MoveReach.isRanged(action) && distance <= fight.reach.getZaReach(action) + user.halfWidth()
                    + 2 * fight.reach.getTargetHalfWidth(action) + 6) {
                until = Math.max(until, fight.tick + (long) Math.ceil(distance / speed));
            }
            shot = new Shot(action, attack, bullet, start, toTarget.normalize().scale(speed), until, radius);
            if (bullet.homing() > 0) shot.homing = action.target;
        } else {
            boolean isAroundUser = action.placement == Placement.AROUND_USER;
            boolean isInFront = action.placement == Placement.IN_FRONT;
            Vec3 pos;
            if (isAroundUser) pos = user.entity.position().add(0, 0.5, 0);
            else if (action.isMarked()) pos = action.spot.add(0, 0.5, 0);
            else if (isInFront) pos = user.entity.position().add(action.aim.scale(user.halfWidth() + radius * 0.6)).add(0, 0.5, 0);
            else if (bullet.homing() > 0 || action.placement == Placement.FLYING) pos = fight.reach.getTargetCentre(action);
            else pos = getStrikePos(action);
            shot = new Shot(action, attack, bullet, pos, Vec3.ZERO, until, radius);
            if (attack.hitInterval() > 0 && attack.hitInterval() < bullet.getLifeSeconds()) {
                shot.repeatEvery = (int) Math.round(attack.hitInterval() * 20);
                shot.lingers = true;
            }
            areaFlag = FightPackets.getAreaFlag(action, radius);
        }

        fight.packets.sendEffect(MegaFightNet.FX_SHOT, action, shot.id, shot.pos, shot.velocity, radius,
                (int) (shot.endsAt - fight.tick), areaFlag);
        live.add(shot);
    }

    private Vec3 getStrikePos(MoveAction action) {
        Vec3 pos = new Vec3(action.spot.x, fight.reach.getTargetCentre(action).y, action.spot.z);
        if (!action.move.isPhysical() || action.move.approach != ZaMoves.MOVE_RUN_IN || action.hasPlacedEffect
                || MoveReach.appearsAtTarget(action)) {
            return pos;
        }
        Vec3 userPos = action.user.entity.position();
        Vec3 toUser = new Vec3(userPos.x - pos.x, 0, userPos.z - pos.z);
        double distance = toUser.length();
        if (distance < 1.0E-3) return pos;
        return pos.add(toUser.scale(Math.min(fight.reach.getTargetHalfWidth(action), distance) / distance));
    }

    private boolean landSureHits(MoveAction action) {
        if (fight.stageShots.ward != null || fight.boss.gone || fight.damage.isBossUntouchable()) return action.shotsLanded > 0;
        while (action.shotsLanded < action.shotsFired && fight.boss.isAlive() && !fight.isOver) {
            int landedBefore = action.shotsLanded;
            action.lastHit.remove(fight.boss);
            fight.damage.landHit(new Shot(action, fight.boss.centre(), fight.tick, action.radius), fight.boss);
            if (action.shotsLanded == landedBefore) break;
        }
        return true;
    }

    void checkMisses() {
        for (Iterator<MoveAction> iterator = fight.attacksToCheck.iterator(); iterator.hasNext();) {
            MoveAction action = iterator.next();
            boolean hasHit = (!action.neverMisses || action.shotsLanded >= action.shotsFired)
                    && (!action.impactShownOn.isEmpty() || !action.trainersHit.isEmpty());
            if (!hasHit && (action.shotsLeft > 0 && action.user.action == action
                    || live.stream().anyMatch(shot -> shot.action == action))) {
                continue;
            }
            iterator.remove();
            if (hasHit || !fight.boss.isAlive() || action.shotsLeft > 0) continue;
            if (!action.neverMisses || !landSureHits(action)) fight.log(action.user, "missed");
            else if (fight.isOver) return;
        }
    }

    private Shot createBossShot(MoveAction action, ZaMoves.Attack attack, ZaMoves.Bullet bullet, double radius, Vec3 direction) {
        Combatant user = action.user;
        Vec3 aim = direction;
        if (action.aim != null) aim = action.aim;
        Vec3 flatAim = new Vec3(aim.x, 0, aim.z);
        flatAim = flatAim.lengthSqr() < 1.0E-6 ? direction : flatAim.normalize();
        double startOffset = user.halfWidth() + 0.2;
        Vec3 start = (action.spot != null ? action.spot : user.entity.position()).add(flatAim.scale(startOffset))
                .add(0, BOSS_SHOT_HEIGHT, 0);
        double flightDistance = Math.max(1, (action.lineLength > 0 ? action.lineLength : fight.reach.getShotReach(action, bullet))
                - startOffset);
        double speed = Math.max(bullet.velocity() / 20.0, flightDistance / 6);
        Shot shot = new Shot(action, attack, bullet, start, aim.scale(speed),
                fight.tick + Math.max(1, (long) Math.ceil(flightDistance / speed)), radius);
        shot.pierces = true;
        return shot;
    }

    private void spawnLine(MoveAction action, ZaMoves.Attack attack, ZaMoves.Bullet bullet) {
        Combatant user = action.user;
        Vec3 direction = new Vec3(action.aim.x, 0, action.aim.z).normalize();
        double length = action.lineLength;
        double radius = Math.max(MegaFight.LINE_MIN_RADIUS, action.battleMove != null ? action.radius
                : MoveReach.getBulletRadius(action, bullet));
        int ticks;
        if (bullet.velocity() >= 30 || bullet.velocity() <= 0) ticks = 3;
        else ticks = Mth.clamp((int) Math.ceil(length / (bullet.velocity() / 20.0)), 3, 14);
        int lingerTicks = LINE_LINGER_TICKS;
        boolean isRolling = RollingWave.MOVES.contains(action.move.id);
        if (isRolling) {
            ticks = (int) Math.ceil(RollingWave.getSeconds(length) * 20);
            lingerTicks = 0;
        }

        Vec3 effectStart = MoveReach.getSpawnPoint(user, direction);
        if (user.isBoss()) effectStart = new Vec3(effectStart.x, user.entity.getY() + BOSS_SHOT_HEIGHT, effectStart.z);
        Vec3 start;
        if (isRolling) start = new Vec3(effectStart.x, user.entity.getY(), effectStart.z);
        else start = user.entity.position().add(direction.scale(user.halfWidth() * MegaFight.LINE_START_SHARE));
        Shot shot = new Shot(action, attack, bullet, start, Vec3.ZERO, fight.tick + ticks + lingerTicks, radius);
        shot.isLine = true;
        shot.isRolling = isRolling;
        shot.pierces = action.isMarked();
        shot.direction = direction;
        shot.fullLength = length;
        shot.lineStartedAt = fight.tick;
        shot.lineTicks = ticks;
        shot.updateSize(fight.tick);
        live.add(shot);
        fight.packets.sendEffect(MegaFightNet.FX_SHOT, action, shot.id, effectStart, direction.scale(length / (ticks + lingerTicks)), radius,
                ticks + lingerTicks, 0);
    }

    void tickShots() {
        fight.stageShots.tickTurns();
        List<Shot> landedShots = new ArrayList<>();
        List<Runnable> newShots = new ArrayList<>(); // You can't add to the list while going through it
        for (Iterator<Shot> iterator = live.iterator(); !fight.isOver && iterator.hasNext();) {
            Shot shot = iterator.next();
            boolean isFinished = fight.tick > shot.endsAt || shot.isSpent || fight.tick >= shot.startsAt && tickShot(shot, newShots);
            if (fight.isOver || !isFinished) continue;
            iterator.remove();
            if (!shot.landing.isEmpty()) landedShots.add(shot);
        }
        if (fight.isOver) return;
        for (Shot shot : landedShots) explode(shot);
        for (Runnable newShot : newShots) newShot.run();
    }

    private boolean tickShot(Shot shot, List<Runnable> newShots) {
        if (shot.bossDef != null && shot.bossDef.growth() != 1) {
            shot.radius = shot.startRadius * Mth.lerp(Mth.clamp((fight.tick - shot.bornAt) / Math.max(1, shot.bossDef.growthSeconds() * 20),
                    0, 1), 1, shot.bossDef.growth());
        }
        if (fight.tick >= shot.nextChildAt) {
            ZaBosses.ShotDefinition childDef = ZaBosses.getDef(shot.bossDef.childShot());
            shot.nextChildAt = fight.tick + Math.max(1, Math.round(shot.bossDef.childDelay() * 20));
            if (shot.nextChildAt > shot.endsAt) shot.nextChildAt = Long.MAX_VALUE;
            Vec3 pos = shot.pos;
            Vec3 velocity = shot.velocity;
            if (shot.iciclePos != null) newShots.add(() -> fight.helpers.placeIcicle(shot.iciclePos));
            if (fight.isZygarde && childDef != null && childDef.canHurt()) {
                playBurstSound(pos, MegaFightSounds.getReleaseSound(shot.action.move, true));
            }
            if (childDef != null) {
                newShots.add(() -> fight.stageShots.spawnBossShot(shot.action, childDef, pos, pos,
                        velocity.lengthSqr() < 1.0E-6 ? fight.boss.forward() : velocity.normalize()));
            }
        }

        if (fight.tick == shot.startsAt && shot.action.blastHit != null && !shot.quiet) showBlast(shot);
        if (shot.bossDef != null && shot.bossDef.special() instanceof ZaBosses.Special special) {
            if (special.hasRain()) fight.stageShots.dropRain(shot, newShots);
            if (special.hasPath()) {
                fight.stageShots.tickTrace(shot, newShots);
                return false;
            }
        }

        if (shot.isFlying) return tickFlyingShot(shot, newShots);
        if (shot.rider != null) shot.pos = shot.rider.entity.position().add(shot.riderOffset).add(0, 0.5, 0);
        shot.updateSize(fight.tick);
        if (shot.lastRiderPos != null) {
            // Players see the boss a little late and its hits are a little late too
            shot.recentPositions.addLast(shot.pos);
            if (shot.recentPositions.size() <= MegaFight.RUSH_HIT_DELAY) return false;
            Vec3 start = shot.lastRiderPos, end = shot.recentPositions.removeFirst();
            if (start.distanceToSqr(end) < 0.01) return false;
            for (int i = 1; i < 4 && !fight.isOver; i++) {
                shot.pos = start.lerp(end, i / 4.0);
                hitEverythingTouched(shot);
            }
            if (fight.isOver) return false;
            shot.pos = shot.lastRiderPos = end;
        }

        hitEverythingTouched(shot);
        if (fight.isOver || !shot.isRolling || !shot.isSpent) return false;
        fight.packets.sendEffect(MegaFightNet.FX_SHOT_END, shot.action, shot.id, shot.pos.add(shot.direction.scale(shot.length)),
                Vec3.ZERO, 0, 0, 0);
        return true;
    }

    private boolean tickFlyingShot(Shot shot, List<Runnable> newShots) {
        if (shot.homing != null && shot.homing.isAlive()) {
            double speed = shot.velocity.length();
            Vec3 wantedVelocity = (fight.stageShots.ward != null && shot.homing == fight.boss ? fight.stageShots.ward.centre()
                    : shot.homing.centre()).subtract(shot.pos).normalize().scale(speed);
            shot.velocity = shot.velocity.lerp(wantedVelocity, Math.min(1, shot.bullet.homing())).normalize().scale(speed);
        }

        Vec3 start = shot.pos;
        Vec3 collision = findCollision(start, start.add(shot.velocity), shot.action.user);
        Vec3 end = collision == null ? start.add(shot.velocity) : collision;
        int steps = Math.max(2, (int) Math.ceil(start.distanceTo(end) / Shot.STEP));
        for (int i = 1; i <= steps && !shot.isSpent; i++) {
            shot.pos = start.lerp(end, i / (double) steps);
            hitEverythingTouched(shot);
        }

        if (!shot.isSpent && collision == null) return false;
        fight.packets.sendEffect(MegaFightNet.FX_SHOT_END, shot.action, shot.id, shot.pos, Vec3.ZERO, 0, 0, shot.isSpent ? 0
                : MegaFightNet.FX_AREA);
        ZaBosses.ShotDefinition landingDef;
        if (shot.bossDef == null || collision == null) landingDef = null;
        else landingDef = ZaBosses.getDef(shot.bossDef.landingShot());
        Vec3 pos = shot.pos;
        if (landingDef != null) newShots.add(() -> fight.stageShots.spawnBossShot(shot.action, landingDef, pos, pos, fight.boss.forward()));
        return true;
    }

    @Nullable Vec3 findCollision(Vec3 start, Vec3 end, Combatant user) {
        HitResult wall = fight.level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, user.entity));
        boolean hitWall = wall.getType() != HitResult.Type.MISS;
        Vec3 solidHit = fight.solids.findHit(start, hitWall ? wall.getLocation() : end);
        if (solidHit != null) return solidHit;
        if (hitWall) return wall.getLocation();
        return null;
    }

    private void explode(Shot thrownShot) {
        MoveAction action = thrownShot.action;
        if (BLAST_HITS_AGAIN.contains(action.move.id)) action.lastHit.clear();
        for (Shot.Landing landing : thrownShot.landing) {
            double radius = MoveReach.getBulletRadius(action, landing.bullet());
            long until = fight.tick + Math.max(1, Math.round(landing.bullet().getLifeSeconds() * 20));
            Shot shot = new Shot(action, landing.attack(), landing.bullet(), thrownShot.pos, Vec3.ZERO, until, radius);
            live.add(shot);
            fight.packets.sendEffect(MegaFightNet.FX_SHOT, action, shot.id, shot.pos, Vec3.ZERO, radius, (int) (until - fight.tick),
                    FightPackets.getAreaFlag(action, radius));
        }
    }

    void hitEverythingTouched(Shot shot) {
        if (shot.bossDef != null && !shot.bossDef.canHurt()) return;
        if (shot.action.isAgainstTrainer()) {
            hitTrainersTouched(shot, List.of(shot.action.trainer));
            return;
        }

        List<Combatant> enemies = new ArrayList<>();
        if (shot.action.user.isBoss()) {
            for (Fighter fighter : fight.fighters.values()) {
                if (fighter.loadedIn && fighter.activePartner() != null) enemies.add(fighter.activePartner());
            }
        } else {
            for (Combatant helper : fight.helpers.getBodies()) {
                if (!shot.touches(helper.getHitbox())) continue;
                fight.packets.sendEffect(MegaFightNet.FX_HIT, shot.action, helper.entity.getId(), helper.centre(), Vec3.ZERO,
                        shot.action.move.power, 0, 0);
                fight.helpers.onBeaten(helper);
                if (shot.stopsOnHit()) {
                    shot.isSpent = true;
                    return;
                }
            }
            fight.helpers.breakRocks(shot);
            if (fight.stageShots.ward != null) {
                if (!SpecialMoves.isFeint(shot.action)) hitWard(shot);
                else if (shot.touches(fight.stageShots.ward.box) && shot.hitCombatants.add(fight.boss) && fight.boss.isAlive()) {
                    fight.damage.landHit(shot, fight.boss);
                }
                return;
            }
            if (fight.boss.isAlive() && !fight.boss.gone && !fight.damage.isBossUntouchable()) enemies.add(fight.boss);
        }

        for (Combatant enemy : enemies) {
            if (shot.bossDef != null && !shot.bossDef.hurtsPokemon()
                    || shot.action.user == fight.boss && isBehindCover(shot, enemy.centre())) {
                continue;
            }
            if (!shot.touches(enemy.getHitbox()) || !shot.tryHitAgain(enemy.entity.getUUID(), fight.tick)
                    || shot.repeatEvery <= 0 && shot.hitCombatants.contains(enemy)) {
                continue;
            }
            shot.hitCombatants.add(enemy);
            shot.hitCount++;
            if (fight.specialMoves.shouldMiss(shot, enemy)) continue;
            if (enemy == fight.boss && !fight.specialMoves.isBossLifted() && !shot.action.neverMisses && isEvaded(shot)) {
                shot.homing = null;
                continue;
            }
            fight.damage.landHit(shot, enemy);
            if (fight.isOver || shot.stopsOnHit()) {
                shot.isSpent = true;
                return;
            }
        }
        if (shot.action.user.isBoss() && !shot.sparesTrainers) hitTrainersTouched(shot, List.copyOf(fight.fighters.values()));
    }

    private boolean isEvaded(Shot shot) {
        return fight.currentAct != null && fight.currentAct.tryEvade(shot) || fight.sideActs.stream().anyMatch(act -> act.tryEvade(shot));
    }

    private void hitTrainersTouched(Shot shot, List<Fighter> targets) {
        for (Fighter fighter : targets) {
            boolean wasHitBefore = shot.action.trainersHit.contains(fighter.id);
            if (!FightTrainers.canBeTargeted(fighter) || shot.action.isAgainstTrainer() && wasHitBefore
                    || (shot.repeatEvery <= 0 || shot.lingers)
                    && (shot.hitTrainers.contains(fighter.id) || shot.bossDef == null && wasHitBefore)) {
                continue;
            }
            if (shot.bossDef != null && (fight.tick - fighter.lastHurtAt < 24 || !shot.bossDef.hurtsTrainers())) continue;
            ServerPlayer player = fight.getPlayer(fighter);
            if (player == null || fight.tick < fighter.invulnerableUntil + shot.graceTicks || fighter.isInvulnerable(fight.tick)
                    || isBehindCover(shot, player.position().add(0, 1, 0))) {
                continue;
            }
            if (!shot.touches(player.getBoundingBox()) || !shot.tryHitAgain(fighter.id, fight.tick)
                    || shot.action.user.isBoss() && fight.specialMoves.tryGuard(shot, player.position())) {
                continue;
            }
            shot.hitTrainers.add(fighter.id);
            shot.hitCount++;
            shot.action.trainersHit.add(fighter.id);
            fight.damage.applyUserStages(shot.action);
            fight.trainers.hitTrainer(shot, fighter, player);
            if (fight.isOver || shot.stopsOnHit()) {
                shot.isSpent = true;
                return;
            }
        }
    }

    private void hitWard(Shot shot) {
        BossWard ward = fight.stageShots.ward;
        MoveAction action = shot.action;
        if (action.move.isStatus() || !shot.touches(ward.box) || !shot.tryHitAgain(ward.id, fight.tick)
                || shot.repeatEvery <= 0 && !shot.hitTrainers.add(ward.id)) {
            return;
        }

        action.impactShownOn.add(fight.boss);
        action.shotsLanded++;
        Vec3 pos = new Vec3(Mth.clamp(shot.pos.x, ward.box.minX, ward.box.maxX),
                Mth.clamp(shot.pos.y, ward.box.minY + 0.5, ward.box.maxY),
                Mth.clamp(shot.pos.z, ward.box.minZ, ward.box.maxZ));
        fight.packets.sendEffect(MegaFightNet.FX_HIT, action, -1, pos, Vec3.ZERO, action.move.power, 0, 0);
        MegaFightSounds.play(fight.level, pos, MegaFightSounds.getImpactSound(action.move, true), SoundSource.PLAYERS,
                MegaFightSounds.HIT_VOLUME, 1f);
        if (shot.isFlying || shot.isRolling) shot.isSpent = true;
        ward.hp -= fight.damage.calculateHit(action, fight.boss).damage() * action.damageScale;
        if (ward.hp > 0) {
            fight.helpers.showWear(ward);
            return;
        }
        fight.stageShots.ward = null;
        fight.checkDamage = 0;
        fight.helpers.breakWall(ward);
        endShots(other -> other.id == ward.shotId);
        fight.stageShots.stopGust();
        fight.packets.playBossSound(ward.centre(), MegaFightSounds.BOSS_STUN);
        fight.orbs.drop(fight.boss, MegaFight.ORB_MAX, fight.tick, fight.random);
    }

    void endShots(Predicate<Shot> filter) {
        for (Shot shot : live) {
            if (shot.isSpent || !filter.test(shot)) continue;
            shot.isSpent = true;
            fight.packets.sendEffect(MegaFightNet.FX_SHOT_END, shot.action, shot.id, shot.pos, Vec3.ZERO, 0, 0, 0);
        }
    }

    void playBurstSound(Vec3 pos, SoundEvent sound) {
        if (lastBurstAt == fight.tick) return;
        lastBurstAt = fight.tick;
        fight.packets.playBossSound(pos, sound);
    }

    // Only for Blizzard, which you can wait out behind something
    private boolean isBehindCover(Shot shot, Vec3 pos) {
        return shot.action.move.number == BLIZZARD
                && fight.solids.findHit(pos, new Vec3(fight.boss.entity.getX(), pos.y, fight.boss.entity.getZ())) != null;
    }
}
