package dev.raiddenplus.megafight;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class BossStage {
    private static final double FRAMES_PER_TICK = 1.5;
    private static final int WARN_TICKS = 24;
    private static final int LOCK_TICKS = 9;
    private static final int DEADLY_WARN_TICKS = 100;

    private static final int DEADLY_DAMAGE = 200;
    private static final int MAX_TICKS = 1200;
    private static final double MAX_RUSH_SECONDS = 0.06;

    private static final double MIN_RUSH_RADIUS = 1.5;
    private static final double BEAM_BLINK_SECONDS = 0.35;
    static final double SOON_SECONDS = 0.4;

    private static final Set<Integer> ROAR_ANIMATIONS = Set.of(40);
    private static final Set<Integer> RANGED_ANIMATIONS = Set.of(39, 46, 47);
    private static final Set<Integer> CLOSE_ANIMATIONS = Set.of(37, 38, 41, 42, 54);
    private static final Pattern DAMAGE_CHECK_TAG = Pattern.compile("DPSCheck_(?:[A-Z]_)?(\\w+?)_Start.*");

    private static final Pattern GUST_TAG = Pattern.compile("CharacterKnockbackSa#Power=(-?[\\d.]+)#RadiusOffset=([\\d.]+).*");
    private static final double BEAM_SIGN_SECONDS = 2;

    private static final int HYPER_BEAM = 63;
    private static final float MAX_TURN_PER_TICK = 12;

    private static final int DRACO_METEOR = 434;
    private static final int METEOR_FALL_TICKS = 17;
    private static final double METEOR_HEIGHT = 21;
    private static final double METEOR_BACK_DISTANCE = 12;

    private static final int BEAM_LOOK_FRAMES = 40;

    private static final Set<Integer> FLYING_MOVES = Set.of(19, 340, 407, 560);
    private static final int DRAGON_RUSH = 407;
    private static final double DRAGON_RUSH_HEIGHT = 14;
    private static final double RISEN_AT = 0.2;
    private static final double DIVES_AT = 0.71;
    private static final double LANDED_AT = 0.84;
    private static final double MAX_FLIGHT_SPEED = 1.1;
    private static final double FLIGHT_ARC_HEIGHT = 7;
    private static final double FOLLOWS_UNTIL = 0.6;
    private static final int MIN_FLIGHT_TICKS = 16;

    private static final double MAX_WAVE_START_HEIGHT = 6;

    final MoveAction action;
    final ZaBosses.Stage stage;
    private final MegaFight fight;
    private final String targetPoint;
    private final long startTick;

    private double partialFrame;
    private int frame;
    private int holdFrames;
    private boolean isCharging;

    private final Set<Integer> usedHolds = new HashSet<>();
    private final Map<Integer, Vec3> lockedTargets = new HashMap<>();

    private boolean isHidden;
    private boolean hasReleased;
    private boolean isRushing;
    private ZaBosses.@Nullable Step currentStep;
    private Vec3 stepFrom = Vec3.ZERO, stepTo = Vec3.ZERO;

    BossStage(MegaFight fight, MoveAction action, ZaBosses.Stage stage, String targetPoint) {
        this.fight = fight;
        this.action = action;
        this.stage = stage;
        this.targetPoint = targetPoint;
        this.startTick = fight.tick;
    }

    private void turnWithBeam() {
        if (isHidden || action.move.number % MoveReach.FIRST_BOSS_MOVE_NUMBER != HYPER_BEAM) return;
        Vec3 pos;
        if (beamTarget != null && frame < beamLookUntil) pos = beamTarget;
        else pos = fight.reach.getTargetPos(action);
        float targetYaw = pos == null ? Float.NaN : action.user.yawTo(pos);
        float currentYaw = action.user.entity.getYRot();
        if (!Float.isNaN(targetYaw)) {
            action.user.faceYaw(currentYaw + Mth.clamp(Mth.wrapDegrees(targetYaw - currentYaw), -MAX_TURN_PER_TICK, MAX_TURN_PER_TICK));
        }
    }

    private final Set<Integer> fallenShots = new HashSet<>();

    private void dropMeteors() {
        for (int i = 0; i < stage.shots().size(); i++) {
            ZaBosses.ShotCue shoot = stage.shots().get(i);
            ZaBosses.ShotDefinition def = ZaBosses.getDef(shoot.shotId());
            if (def == null || def.speed() <= 0 || def.landingShot() <= 0 || fallenShots.contains(i) || !areTagsSet(shoot.requiredTags())) {
                continue;
            }
            int ticksLeft = getTicksUntil(shoot.frame());
            if (ticksLeft <= 0 || ticksLeft > (shoot.targetPoint().isEmpty() ? LOCK_TICKS : METEOR_FALL_TICKS)) continue;
            fallenShots.add(i);
            Vec3 pos = getShotTarget(shoot);
            Vec3 start = new Vec3(pos.x, fight.arena.getFloorY(pos) + 1 + METEOR_HEIGHT, pos.z)
                    .subtract(action.user.forward().scale(METEOR_BACK_DISTANCE));
            fight.packets.sendEffect(MegaFightNet.FX_SHOT, action, -1 - i - action.id * 64, start,
                    new Vec3(pos.x, fight.arena.getFloorY(pos) + 1, pos.z).subtract(start).scale(1.0 / ticksLeft), 1, ticksLeft, 0, 0);
        }
    }

    private @Nullable Vec3 beamTarget;
    private int beamLookUntil;

    boolean tick() {
        turnWithBeam();
        if (action.move.number % MoveReach.FIRST_BOSS_MOVE_NUMBER == DRACO_METEOR) dropMeteors();
        partialFrame += FRAMES_PER_TICK * (flight != null ? flightPace : 1);
        while (partialFrame >= 1) {
            partialFrame--;
            if (!advanceFrame()) return finish();
            if (fight.isOver || action.user.action != action) return true;
        }
        return fight.tick - startTick > MAX_TICKS && finish();
    }

    private boolean advanceFrame() {
        if (action.user.isSliding(fight.tick)) return true;

        if (isRushing) {
            isRushing = false;
            fight.stageShots.onRushEnd(action);
        }
        for (ZaBosses.Jump jump : stage.jumps()) {
            if (!jump.window().contains(frame) || !areTagsSet(jump.window().requiredTags())
                    || !jump.tag().isEmpty() && !fight.phases.hasBossTag(jump.tag()) || jump.targetFrame() == frame) {
                continue;
            }
            if (isHidden && !isInSpans(stage.hiddenSpans(), jump.targetFrame())) reappear();
            frame = jump.targetFrame();
            holdFrames = 0;
            break;
        }

        if (holdFrames > 0) {
            holdFrames--;
            if (holdFrames == 0) {
                if (isCharging) fight.damageCheck = null;
                isCharging = false;
                frame++;
            }
            return true;
        }

        if (frame >= stage.endFrame()) return false;
        boolean isGone = isInSpans(stage.hiddenSpans(), frame);
        if (isGone && !isHidden) {
            isHidden = true;
            if (FLYING_MOVES.contains(action.move.number % MoveReach.FIRST_BOSS_MOVE_NUMBER)) startFlight();
            else fight.turns.setGone(action.user, true);
        } else if (!isGone && isHidden) reappear();

        if (flight != null) tickFlight();
        for (ZaBosses.Tag tag : stage.tags()) if (tag.frame() == frame && areTagsSet(tag.requiredTags())) applyTag(tag);
        for (ZaBosses.Turn turn : stage.turns()) {
            if (turn.from() == frame && areTagsSet(turn.requiredTags())) {
                fight.stageShots.startTurn(action, turn.degrees(), (int) Math.round((turn.to() - turn.from()) / FRAMES_PER_TICK));
            }
        }

        tickSteps();
        for (ZaBosses.ShotCue shoot : stage.shots()) if (shoot.frame() == frame && areTagsSet(shoot.requiredTags())) shoot(shoot);
        for (ZaBosses.AnimationCue animation : stage.anims()) {
            if (animation.frame() == frame && areTagsSet(animation.requiredTags())) playAnimation(animation.id());
        }
        ZaBosses.Hold newHold = usedHolds.contains(frame) ? null : findHold(frame);
        if (newHold != null) {
            usedHolds.add(frame);
            boolean isCharge = newHold.isCharge();
            holdFrames = isCharge ? action.move.chargeFrames : action.move.loopFrames;
            isCharging = isCharge && holdFrames > 0;
            if (isCharging && hasReleased) {
                hasReleased = false;
                fight.stageShots.showStageCharge(action, (int) Math.ceil(holdFrames / FRAMES_PER_TICK));
            }
            if (holdFrames > 0) return true;
        }
        frame++;
        return true;
    }

    private ZaBosses.@Nullable Span flight;
    private Vec3 flightStart = Vec3.ZERO;
    private Vec3 flightEnd = Vec3.ZERO;
    private double flightPace = 1;

    private void startFlight() {
        for (ZaBosses.Span span : stage.hiddenSpans()) if (span.contains(frame) && areTagsSet(span.requiredTags())) flight = span;
        if (flight == null) return;
        action.user.gone = true;
        flightStart = action.user.entity.position();
        flightEnd = fight.arena.getLandingPos(action.user, findReturnPos());
        double normalTicks = Math.max(1, flight.to() - flight.from()) / FRAMES_PER_TICK;
        double flightTicks = Math.max(MIN_FLIGHT_TICKS, flightStart.distanceTo(flightEnd) / MAX_FLIGHT_SPEED);
        flightPace = Math.min(1, normalTicks / flightTicks);
    }

    private void tickFlight() {
        double progress = Mth.clamp((frame + Math.min(1, partialFrame) - flight.from()) / Math.max(1, flight.to() - flight.from()), 0, 1);
        if (progress < FOLLOWS_UNTIL) flightEnd = fight.arena.getLandingPos(action.user, findReturnPos());
        if (action.move.number % MoveReach.FIRST_BOSS_MOVE_NUMBER == DRAGON_RUSH) {
            double rise = Math.min(1, progress / RISEN_AT);
            double crossing = Mth.clamp((progress - RISEN_AT) / (FOLLOWS_UNTIL - RISEN_AT), 0, 1);
            double dive = Mth.clamp((progress - DIVES_AT) / (LANDED_AT - DIVES_AT), 0, 1);
            Vec3 pos = flightStart.lerp(flightEnd, crossing * crossing * (3 - 2 * crossing));
            fight.arena.moveTo(action.user, new Vec3(pos.x,
                    pos.y + DRAGON_RUSH_HEIGHT * (1 - (1 - rise) * (1 - rise)) * (1 - dive * dive), pos.z));
            return;
        }

        if (findReturnPos() != null) progress = Math.min(1, progress / LANDED_AT);
        double acrossProgress = progress * progress * (3 - 2 * progress);
        double rise = flightEnd.y - flightStart.y;
        double y;
        if (rise > 3) y = flightStart.y + rise * Math.sin(progress * Math.PI / 2);
        else y = flightStart.y + rise * progress + 4 * FLIGHT_ARC_HEIGHT * progress * (1 - progress);
        Vec3 horizontalPos = flightStart.lerp(flightEnd, acrossProgress);
        fight.arena.moveTo(action.user, new Vec3(horizontalPos.x, y, horizontalPos.z));
    }

    private void endFlight() {
        flight = null;
        flightPace = 1;
        action.user.gone = false;
    }

    private void tickSteps() {
        for (ZaBosses.Step nextStep : stage.steps()) {
            if (nextStep.from() != frame || !areTagsSet(nextStep.requiredTags())
                    || !nextStep.isRelative() && nextStep.to() - nextStep.from() <= 1) {
                continue;
            }
            currentStep = nextStep;
            stepFrom = action.user.entity.position();
            stepTo = fight.arena.getStepPos(stepFrom, nextStep.offset(), nextStep.isRelative());
        }
        if (currentStep == null) return;
        double progress = Mth.clamp((frame + 1 - currentStep.from()) / (double) Math.max(1, currentStep.to() - currentStep.from()), 0, 1);
        fight.arena.moveTo(action.user, stepFrom.lerp(stepTo, progress));
        if (progress >= 1) currentStep = null;
    }

    private boolean areTagsSet(String tags) {
        return tags.isEmpty() || Arrays.stream(tags.split("\\+")).allMatch(fight.phases::hasBossTag);
    }

    private @Nullable ZaBosses.Hold findHold(int atFrame) {
        return stage.holds().stream().filter(hold -> hold.frame() == atFrame && areTagsSet(hold.requiredTags())).findFirst().orElse(null);
    }

    private boolean finish() {
        if (isHidden) reappear();
        cleanUp();
        return true;
    }

    void cancel() {
        if (flight != null) {
            isHidden = false;
            endFlight();
            action.user.aloft = false;
        } else if (isHidden) {
            isHidden = false;
            fight.turns.setGone(action.user, false);
        }
        cleanUp();
    }

    private void cleanUp() {
        if (action.user == fight.boss) {
            fight.stageShots.removeWard();
            for (ZaBosses.Tag tag : stage.tags()) if (tag.tag().equals(MegaFight.INVINCIBLE_TAG)) fight.phases.setBossTag(tag.tag(), false);
        }
        if (!stage.steps().isEmpty()) action.user.aloft = false;
        fight.damageCheck = null;
    }

    int facesAgainAt = Integer.MAX_VALUE;

    boolean canFaceTarget() {
        return !fight.stageShots.isTurning(action) && (frame >= facesAgainAt
                || (stage.facingSpans().isEmpty() ? !hasReleased : isInSpans(stage.facingSpans(), frame) || isCharging));
    }

    private boolean isInSpans(List<ZaBosses.Span> spans, int frame) {
        return spans.stream().anyMatch(span -> span.contains(frame) && areTagsSet(span.requiredTags()));
    }

    private void reappear() {
        isHidden = false;
        if (!stage.steps().isEmpty()) {
            fight.turns.setGone(action.user, false);
            return;
        }
        if (flight != null) {
            Vec3 pos = flightEnd;
            endFlight();
            fight.arena.placeAt(action.user, pos);
            return;
        }
        fight.arena.placeAt(action.user, findReturnPos());
        fight.turns.setGone(action.user, false);
    }

    private Vec3 findReturnPos() {
        Vec3 pos = null;
        for (ZaBosses.Span span : stage.hiddenSpans()) {
            if (span.from() > frame || span.to() < frame - 1 || !areTagsSet(span.requiredTags())) continue;
            for (ZaBosses.ShotCue shoot : stage.shots()) {
                if (span.contains(shoot.frame()) && !shoot.targetPoint().isEmpty() && areTagsSet(shoot.requiredTags())) {
                    pos = fight.arena.getArenaPoint(stage.arena(), shoot.targetPoint());
                }
            }
        }

        if (pos == null && !targetPoint.isEmpty()) pos = fight.arena.getArenaPoint("", targetPoint);
        for (ZaBosses.ShotCue shoot : stage.shots()) {
            if (pos == null && flight != null && flight.contains(shoot.frame()) && shoot.targetPoint().isEmpty()
                    && areTagsSet(shoot.requiredTags()) && lockedTargets.containsKey(shoot.frame())
                    && !isLeftBehind(shoot, ZaBosses.getDef(shoot.shotId()))) {
                pos = lockedTargets.get(shoot.frame());
            }
        }
        if (pos == null) return fight.arena.getPosBesideTarget(action);
        return pos;
    }

    private void applyTag(ZaBosses.Tag tag) {
        if (action.user != fight.boss) return;

        Matcher check = DAMAGE_CHECK_TAG.matcher(tag.tag());
        if (check.matches()) {
            if (tag.isAdded()) fight.phases.startDamageCheck("DPSCheck_" + check.group(1) + "_Success");
            return;
        }
        Matcher gust = GUST_TAG.matcher(tag.tag());
        if (gust.matches()) {
            if (tag.isAdded()) {
                fight.stageShots.blowAway(action, action.user.entity.position(), Double.parseDouble(gust.group(1)),
                        Double.parseDouble(gust.group(2)));
            }
            return;
        }
        if (tag.isAdded() && tag.tag().equals("MegaWazaPhaze")) fight.turns.onBigMoveStart();
        fight.phases.setBossTag(tag.tag(), tag.isAdded());
    }

    private void playAnimation(int animationId) {
        if (ROAR_ANIMATIONS.contains(animationId)) {
            if (action.user == fight.boss) fight.phases.bossRoar();
        } else {
            int look = MegaActs.getLook(animationId);
            if (look != 0) {
                fight.packets.sendActAnimation(action.user, look, action.getLoopTicks(), (int) Math.round(MegaActs.STRIKE_SECONDS * 20));
            }
        }
        if (RANGED_ANIMATIONS.contains(animationId)) fight.packets.sendBodyAnimation(action.user, MegaFightAnims.RELEASE_SPECIAL);
        else if (CLOSE_ANIMATIONS.contains(animationId)) fight.packets.sendBodyAnimation(action.user, MegaFightAnims.RELEASE_PHYSICAL);
    }

    private void shoot(ZaBosses.ShotCue shoot) {
        ZaBosses.ShotDefinition def = ZaBosses.getDef(shoot.shotId());
        if (def == null || isLeftBehind(shoot, def)) return;

        if (def.motion() == ZaBosses.ShotDefinition.RAY && def.life() > 0 && def.life() <= BEAM_BLINK_SECONDS
                && stage.holds().stream().anyMatch(hold -> !hold.isCharge() && hold.frame() >= shoot.frame()
                && hold.frame() <= shoot.frame() + 2 && areTagsSet(hold.requiredTags()))) {
            def = def.withLife(Math.max(def.life(), action.move.loopFrames / 30.0));
        }
        if (!hasReleased) {
            hasReleased = true;
            fight.stageShots.showStageRelease(action);
        }

        Vec3 origin = getShotOrigin(shoot);
        Vec3 targetPos = getShotTarget(shoot);
        beamTarget = targetPos;
        beamLookUntil = frame + BEAM_LOOK_FRAMES;
        if (!def.arenaObject().isEmpty() && fight.stageShots.placeStageObject(action, def, targetPos)) return;
        boolean isSweeping = !stage.turns().isEmpty() && shoot.targetPoint().isEmpty();
        if (isSweeping && def.motion() == ZaBosses.ShotDefinition.RAY) {
            targetPos = origin.add(action.user.forward().scale(10));
            if (!def.canHurt()) def = def.withLife(BEAM_SIGN_SECONDS);
        } else if (def.motion() == ZaBosses.ShotDefinition.RAY && shoot.targetPoint().isEmpty()) targetPos = targetPos.add(0, 1.1, 0);

        if (isRush(def)) {
            if (isHidden) action.user.entity.setInvisible(false);
            isRushing = fight.stageShots.startStageRush(action, def, targetPos);
            return;
        }
        List<Vec3> targetPositions;
        if (shoot.targetPoint().isEmpty()) targetPositions = fight.arena.getArenaPoints(targetPoint);
        else targetPositions = List.of();
        if (!targetPositions.isEmpty()) {
            for (Vec3 eachPos : targetPositions) fight.stageShots.spawnBossShot(action, def, origin, eachPos, action.user.forward());
            return;
        }
        for (int i = 0; i < shoot.count(); i++) {
            Vec3 rotation = shoot.rotation().add(shoot.firstRotation()).add(shoot.rotationStep().scale(i));
            if (def.speed() > 0 && rotation.x >= 80) {
                Vec3 abovePos = new Vec3(targetPos.x, fight.arena.getFloorY(targetPos) + 1, targetPos.z);
                fight.stageShots.spawnBossShot(action, def, abovePos, abovePos, new Vec3(0, -1, 0));
            } else {
                fight.stageShots.spawnBossShot(action, def, origin, getShotPos(shoot, def, origin, targetPos, rotation),
                        rotate(targetPos.subtract(origin), rotation));
            }
        }
    }

    private boolean isRush(ZaBosses.ShotDefinition def) {
        return def.life() > 0 && def.life() <= MAX_RUSH_SECONDS && def.radius() >= MIN_RUSH_RADIUS && def.canHurt()
                && def.motion() != ZaBosses.ShotDefinition.RAY && (def.speed() > 0 || action.move.number == MegaFight.TAKE_DOWN);
    }

    static boolean isRush(@Nullable ZaMoves.Bullet bullet) {
        return bullet != null && bullet.velocity() > 0 && bullet.getLifeSeconds() <= MAX_RUSH_SECONDS && bullet.radius() >= MIN_RUSH_RADIUS;
    }

    private boolean isLeftBehind(ZaBosses.ShotCue shoot, @Nullable ZaBosses.ShotDefinition def) {
        if (!isInSpans(stage.hiddenSpans(), shoot.frame())) return false;
        for (int i = 0; def != null && i < 4; i++) {
            if (def.canHurt()) return false;
            def = ZaBosses.getDef(def.landingShot() > 0 ? def.landingShot() : def.childShot());
        }
        return true;
    }

    private boolean isAtTarget(ZaBosses.ShotCue shoot) {
        return isInSpans(stage.hiddenSpans(), shoot.frame()) || !shoot.targetPoint().isEmpty()
                || action.move.origin == ZaMoves.ORIGIN_TARGET || action.move.origin == ZaMoves.ORIGIN_TARGET_FLOOR;
    }

    private Vec3 getShotPos(ZaBosses.ShotCue shoot, ZaBosses.ShotDefinition def, Vec3 origin, Vec3 targetPos, Vec3 rotation) {
        if (def.speed() > 0) return origin;
        if (isAtTarget(shoot)) return targetPos;
        Combatant user = action.user;
        Vec3 forward = rotate(user.forward(), new Vec3(0, rotation.y, 0));
        Vec3 right = new Vec3(-forward.z, 0, forward.x);
        ZaMoves.Move move = action.move;
        Vec3 offset = shoot.offset().add(move.offsetX, move.offsetY, move.offsetZ);
        boolean isFromOrigin = shoot.source().equals("origin");
        double distance = offset.z + (isFromOrigin && offset.z == 0 ? 0 : user.halfWidth());
        return user.entity.position().add(forward.scale(distance)).add(right.scale(offset.x)).add(0, 0.5, 0);
    }

    private Vec3 getShotOrigin(ZaBosses.ShotCue shoot) {
        Combatant user = action.user;
        if (shoot.source().equals("origin")) return user.entity.position().add(0, 0.5 + shoot.offset().y, 0);
        Vec3 right = new Vec3(-user.forward().z, 0, user.forward().x);
        return user.centre().add(user.forward().scale(user.halfWidth() * 0.9 + shoot.offset().z)).add(right.scale(shoot.offset().x))
                .add(0, user.entity.getBbHeight() * 0.2 + shoot.offset().y, 0);
    }

    private Vec3 getShotTarget(ZaBosses.ShotCue shoot) {
        Vec3 arenaPos = null;
        if (!shoot.targetPoint().isEmpty()) arenaPos = fight.arena.getArenaPoint(stage.arena(), shoot.targetPoint());
        if (arenaPos != null) return arenaPos;
        Vec3 lockedPos = lockedTargets.get(shoot.frame());
        if (lockedPos != null) return lockedPos;
        return fight.reach.getTargetPos(action);
    }

    static Vec3 rotate(Vec3 direction, Vec3 rotation) {
        if (direction.lengthSqr() < 1.0E-8) direction = new Vec3(0, 0, 1);
        direction = direction.normalize();
        double yaw = Math.atan2(-direction.x, direction.z) + Math.toRadians(rotation.y);
        double pitch = Math.asin(Mth.clamp(-direction.y, -1, 1)) + Math.toRadians(rotation.x);
        return new Vec3(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch));
    }

    private int getTicksUntil(int targetFrame) {
        if (targetFrame < frame) return -1;

        double frames = targetFrame - frame + holdFrames;
        int lastHoldFrame = -1;
        for (ZaBosses.Hold hold : stage.holds()) {
            if (hold.frame() != lastHoldFrame && hold.frame() >= frame && hold.frame() < targetFrame && !usedHolds.contains(hold.frame())
                    && areTagsSet(hold.requiredTags())) {
                lastHoldFrame = hold.frame();
                frames += hold.isCharge() ? action.move.chargeFrames : action.move.loopFrames;
            }
        }

        for (ZaBosses.Jump jump : stage.jumps()) {
            if (jump.window().from() > frame && jump.window().from() <= targetFrame && jump.targetFrame() > targetFrame
                    && areTagsSet(jump.window().requiredTags()) && (jump.tag().isEmpty() || fight.phases.hasBossTag(jump.tag()))) {
                return -1;
            }
        }
        return (int) Math.ceil(frames / FRAMES_PER_TICK);
    }

    List<MegaFightNet.Mark> getMarks() {
        List<MegaFightNet.Mark> marks = new ArrayList<>();
        int i = 0;
        for (ZaBosses.ShotCue shoot : stage.shots()) {
            i++;
            if (!areTagsSet(shoot.requiredTags()) || !stage.turns().isEmpty() && shoot.targetPoint().isEmpty()) continue;
            int ticksLeft = getTicksUntil(shoot.frame());
            ZaBosses.ShotDefinition def = ZaBosses.getDef(shoot.shotId());
            if (def == null || ticksLeft < 0 || ticksLeft > DEADLY_WARN_TICKS || isLeftBehind(shoot, def)) continue;
            int warnTicks = WARN_TICKS;
            if (def.trainerDamage() >= DEADLY_DAMAGE && !shoot.targetPoint().isEmpty()) warnTicks = DEADLY_WARN_TICKS;
            if (ticksLeft > warnTicks) continue;

            if (ticksLeft <= LOCK_TICKS && shoot.targetPoint().isEmpty()) {
                lockedTargets.computeIfAbsent(shoot.frame(), f -> fight.reach.getTargetPos(action));
            }
            if (!def.arenaObject().isEmpty()) continue;
            double radius = fight.isZygarde ? fight.stageShots.getHitRadius(action, def) : getMaxRadius(def);
            if (radius < 0.3 || def.special() != null && def.special().hasPath()) continue;
            Vec3 origin = getShotOrigin(shoot);
            Vec3 targetPos = getShotTarget(shoot);
            int id = action.id * 256 + 8 + i;
            if (def.special() != null && def.special().bandDirection() != null) {
                Vec3 direction = StageShots.getBandDirection(def.special().bandDirection());
                Vec3 start = targetPos.subtract(direction.scale(fight.stageShots.getBandHalfLength(def) + radius));
                marks.add(BossAct.createLaneMark(id * 8, start, fight.arena.getFloorY(targetPos), direction,
                        2 * (fight.stageShots.getBandHalfLength(def) + radius), radius, warnTicks - ticksLeft, warnTicks));
                continue;
            }
            List<Vec3> targetPositions;
            if (shoot.targetPoint().isEmpty()) targetPositions = fight.arena.getArenaPoints(targetPoint);
            else targetPositions = List.of();
            for (int index = 0; index < targetPositions.size(); index++) {
                Vec3 centre = targetPositions.get(index);
                marks.add(BossAct.createRingMark(id * 8 + index, centre, fight.arena.getFloorY(centre), radius, warnTicks - ticksLeft,
                        warnTicks));
            }
            if (!targetPositions.isEmpty()) continue;
            boolean isRay = def.motion() == ZaBosses.ShotDefinition.RAY;
            boolean isThrown = def.speed() > 0 && !isRay;
            ZaBosses.ShotDefinition wave = isThrown ? null : findWave(def);
            for (int index = 0; index < Math.min(shoot.count(), 8); index++) {
                Vec3 rotation = shoot.rotation().add(shoot.firstRotation()).add(shoot.rotationStep().scale(index));
                if (!isThrown && (wave == null || !(getShotPos(shoot, def, origin, targetPos, rotation)
                        .y - fight.arena.getFloorY(targetPos) < MAX_WAVE_START_HEIGHT))) {
                    Vec3 centre = def.speed() > 0 ? targetPos : getShotPos(shoot, def, origin, targetPos, rotation);
                    marks.add(BossAct.createRingMark(id * 8 + index, centre, fight.arena.getFloorY(centre),
                            Math.min(radius, fight.wallRadius), warnTicks - ticksLeft, warnTicks));
                    continue;
                }
                Vec3 direction = rotate(targetPos.subtract(origin), rotation).multiply(1, 0, 1);
                if (direction.lengthSqr() < 0.01 || isThrown && def.homing() > 0) continue;
                Vec3 start = action.user.entity.position();
                double length;
                double y = isThrown ? start.y : fight.arena.getFloorY(start);
                double halfWidth = radius;
                if (!isThrown) {
                    halfWidth = Math.max(0.5, isRay ? radius : fight.stageShots.getHitRadius(action, wave));
                    length = Math.min(isRay ? wave.height() : wave.speed() * wave.getLifeSeconds() + action.user.halfWidth(),
                            2 * fight.wallRadius);
                } else if (isRush(def)) {
                    length = fight.arena.getStageRushDistance(action, targetPos) + fight.arena.getFrontOffset(action);
                    halfWidth = radius = Math.max(radius, action.user.halfWidth() + 0.3);
                } else {
                    length = Math.min(def.speed() * def.getLifeSeconds(), 24);
                }
                marks.add(BossAct.createLaneMark(id * 8 + index, start, y, direction.normalize(), length, halfWidth, warnTicks - ticksLeft,
                        warnTicks));
            }
        }
        return marks;
    }

    private static @Nullable ZaBosses.ShotDefinition findWave(ZaBosses.ShotDefinition def) {
        if (def.motion() == ZaBosses.ShotDefinition.RAY && def.speed() > 0) {
            if (def.canHurt() && def.height() > 5) return def;
            return null;
        }
        ZaBosses.ShotDefinition next = null;
        if (def.speed() == 0 && !def.canHurt() && def.dropsChildAtOnce()) next = ZaBosses.getDef(def.childShot());
        if (next != null && next.canHurt() && next.speed() > 0 && next.homing() == 0 && next.motion() != ZaBosses.ShotDefinition.RAY
                && next.radius() > 0.3) {
            return next;
        }
        return null;
    }

    static double getMaxRadius(@Nullable ZaBosses.ShotDefinition def) {
        double maxRadius = 0;
        for (int i = 0; def != null && i < 4; i++) {
            if (def.canHurt() || def.landingShot() == 0 && def.childShot() == 0) {
                maxRadius = Math.max(maxRadius, def.radius() * (def.growthSeconds() < 1 ? def.growth() : 1));
            }
            if (def.landingShot() > 0) def = ZaBosses.getDef(def.landingShot());
            else if (def.dropsChildAtOnce() || def.childDelay() < SOON_SECONDS) def = ZaBosses.getDef(def.childShot());
            else def = null;
        }
        return maxRadius;
    }
}
