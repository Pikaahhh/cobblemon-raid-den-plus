package dev.raiddenplus.megafight;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.*;

final class ShurikenAct extends BossAct {
    static final int WIND_UP = 1;
    static final int FLY = 2;
    static final int RETURN = 3;
    static final int CAUGHT = 4;

    static final int SMALL_STAR = 8;
    static final int AIM_TICKS = 30;
    static final int REST_TICKS = 16;

    private static final int LINE_COUNT = 11;
    private static final int HIT_EVERY_TICKS = 20;
    private static final int MAX_FLY_TICKS = 700;

    private static final int STARS_PER_SPLIT = 2;
    private static final int MAX_SMALL_STARS = 12;
    private static final int SMALL_LIFE_TICKS = 56;

    static final double SPEED = 1.5;
    static final double FLY_HEIGHT = 0.9;
    static final double RADIUS = 2.6;
    static final double SMALL_RADIUS = 0.9;
    private static final double BARRIER_GAP = 2.2;
    private static final double TRAINER_DAMAGE = 35;
    private static final double PARTNER_DAMAGE_SCALE = 5;

    private static final double SMALL_SPEED = 0.8;
    private static final double SMALL_TRAINER_DAMAGE = 10;
    private static final double SMALL_PARTNER_DAMAGE_SCALE = 0.8;

    record Line(Vec3 from, Vec3 to) {
        double length() { return to.subtract(from).horizontalDistance(); }

        Vec3 getDirection() {
            return BossAct.directionOr(horizontalOffset(from, to), 1.0E-6, new Vec3(0, 0, 1));
        }

        Vec3 getPoint(double distance) { return from.add(getDirection().scale(distance)); }
    }

    private final class SmallStar {
        final int id = ++smallStarsMade;
        final Shot shot;
        Line line;
        double distance;
        int ticksLeft = SMALL_LIFE_TICKS;

        SmallStar(Line line) {
            this.line = line;
            shot = addShot(createAction(move, SMALL_PARTNER_DAMAGE_SCALE, MoveAction.Placement.LINE), line.from.add(0, FLY_HEIGHT, 0),
                    SMALL_RADIUS, SMALL_LIFE_TICKS + 5, SMALL_TRAINER_DAMAGE, HIT_EVERY_TICKS);
            shot.startsAt += 4;
            shot.quiet = true;
        }

        Vec3 getPos() { return line.getPoint(distance).add(0, FLY_HEIGHT, 0); }

        void sendFlight() {
            int ticks = (int) Math.max(1, Math.min(ticksLeft, Math.ceil((line.length() - distance) / SMALL_SPEED)));
            sendPhase(SMALL_STAR, getPos(), line.getDirection().scale(SMALL_SPEED), SMALL_RADIUS, ticks, id, 0);
        }

        void end() {
            shot.isSpent = true;
            sendPhase(SMALL_STAR, getPos(), Vec3.ZERO, SMALL_RADIUS, 0, id, 0);
        }

        boolean move() {
            if (--ticksLeft <= 0) {
                end();
                return false;
            }
            distance += SMALL_SPEED;
            if (distance >= line.length()) {
                distance -= line.length();
                line = bounceOff(line);
                sendFlight();
            }
            shot.pos = getPos();
            return true;
        }
    }

    private final List<SmallStar> smallStars = new ArrayList<>();
    private Line line = findAimedLine(onArenaFloor(bossPos()));
    private Line nextLine = bounceOff(line);
    private double lineDistance;
    private int linesDone;
    private int flyTicks;
    private int smallStarsMade;
    private int lastHitCount;
    private @Nullable Shot shot;

    ShurikenAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.LINE);
        action.damageScale = PARTNER_DAMAGE_SCALE;
        startBigMove();
        fight.packets.sendPose(boss, "watershuriken_throw", -1);
        playChargeSound(move);
        beginPhase(WIND_UP, bossPos(), line.getDirection(), RADIUS, AIM_TICKS, 0, 0);
    }

    @Override
    boolean step() {
        smallStars.removeIf(star -> !star.move());
        switch (phase) {
            case WIND_UP -> {
                boss.stand(line.to, 0.1, fight.tick);
                if (phaseTicks >= AIM_TICKS) throwStar();
            }
            case FLY, RETURN -> {
                faceFocus(0.1);
                moveStar();
            }
            default -> boss.stand(null, 0.1, fight.tick);
        }
        return phase == CAUGHT && phaseTicks >= REST_TICKS && smallStars.isEmpty() && finish();
    }

    private void throwStar() {
        enterPhase(FLY);
        fight.packets.sendPose(boss, "watershuriken_stand", MegaFightAnims.RELEASE_SPECIAL);
        shot = addShot(action, line.from.add(0, FLY_HEIGHT, 0), RADIUS, MAX_FLY_TICKS + 100, TRAINER_DAMAGE, HIT_EVERY_TICKS);
        shot.quiet = true;
        logMove(move);
        playReleaseSound(move);
        sendFlight();
    }

    private void moveStar() {
        flyTicks++;
        lineDistance += SPEED;
        while (lineDistance >= line.length()) {
            if (phase == RETURN) {
                catchStar();
                return;
            }
            lineDistance -= line.length();
            linesDone++;
            line = nextLine;
            if (linesDone >= LINE_COUNT || flyTicks > MAX_FLY_TICKS) {
                enterPhase(RETURN);
                line = new Line(line.from, onArenaFloor(bossPos()));
            } else if (linesDone == LINE_COUNT - 1) nextLine = new Line(line.to, onArenaFloor(bossPos()));
            else nextLine = bounceOff(line);
            playSound(line.from, MegaFightSounds.getImpactSound(move, true), 0.6, 0.9);
            splitOff(line.from);
            shot.pos = getStarPos();
            sendFlight();
        }

        shot.pos = getStarPos();
        if (shot.hitCount > lastHitCount) splitOff(getStarPos());
        lastHitCount = shot.hitCount;
    }

    private void splitOff(Vec3 pos) {
        Vec3 from = new Vec3(pos.x, line.from.y, pos.z);
        Vec3 inwards = directionOr(horizontalOffset(pos, fight.wallCentre), 1, line.getDirection());
        for (int i = 0; i < STARS_PER_SPLIT && smallStars.size() < MAX_SMALL_STARS; i++) {
            double degrees = (i * 2 - 1) * (20 + 45 * fight.random.nextDouble());
            SmallStar star = new SmallStar(lineToBarrier(from, inwards.yRot((float) Math.toRadians(degrees))));
            smallStars.add(star);
            star.sendFlight();
        }
    }

    private Vec3 getStarPos() {
        Vec3 pos = line.from.lerp(line.to, Mth.clamp(lineDistance / Math.max(1.0E-3, line.length()), 0, 1));
        return new Vec3(pos.x, line.from.y + FLY_HEIGHT, pos.z);
    }

    private void sendFlight() {
        double ticksLeft = (line.length() - lineDistance) / SPEED;
        sendPhase(phase, getStarPos(), line.getDirection().scale(SPEED), RADIUS, (int) Math.ceil(ticksLeft), linesDone, ticksLeft);
    }

    private void catchStar() {
        stopShot();
        fight.packets.sendPose(boss, "watershuriken_catch", -1);
        beginPhase(CAUGHT, bossPos(), RADIUS, REST_TICKS);
    }

    private Vec3 onArenaFloor(Vec3 pos) {
        return new Vec3(pos.x, fight.arena.getFloorY(fight.wallCentre), pos.z);
    }

    private Line lineToBarrier(Vec3 from, Vec3 direction) {
        Vec3 offset = from.subtract(fight.wallCentre);
        return new Line(from, from.add(direction.scale(getBarrierDistance(offset.x, offset.z, direction.x, direction.z,
                fight.wallRadius - BARRIER_GAP))));
    }

    static double getBarrierDistance(double x, double z, double dx, double dz, double radius) {
        double along = x * dx + z * dz;
        return Math.max(0.5, -along + Math.sqrt(Math.max(0, along * along - x * x - z * z + radius * radius)));
    }

    private Line bounceOff(Line line) {
        Vec3 direction = line.getDirection();
        Vec3 inwards = horizontalOffset(line.to, fight.wallCentre).normalize();
        return lineToBarrier(line.to, direction.subtract(inwards.scale(2 * direction.dot(inwards))).normalize());
    }

    private Line findAimedLine(Vec3 from) {
        Vec3 focusPos = positionOf(fight.turns.pickFocus());
        Vec3 target = focusPos == null ? fight.wallCentre : focusPos;
        Vec3 straight = directionOr(horizontalOffset(from, target), 0.25, boss.forward());
        record Way(Line line, double worth) {}
        List<Way> options = new ArrayList<>();
        for (int degrees = -44; degrees <= 44; degrees += 2) {
            Line first = lineToBarrier(from, straight.yRot((float) Math.toRadians(degrees)));
            Line second = bounceOff(first);
            double laterDistance = Math.min(getDistance(target, second), getDistance(target, bounceOff(second)));
            double middleDistance = getDistance(fight.wallCentre, first);
            options.add(new Way(first, Math.abs(getDistance(target, first) - 3) + laterDistance
                    + (middleDistance < 1 ? 4 : Math.max(0, middleDistance - 8))));
        }
        options.sort(Comparator.comparingDouble(Way::worth));
        return options.get(fight.random.nextInt(4)).line;
    }

    private static double getDistance(Vec3 pos, Line line) {
        Vec3 direction = line.getDirection();
        return BeamAct.distanceToLane(pos.x - line.from.x, pos.z - line.from.z, direction.x, direction.z, 0, line.length());
    }

    @Override
    List<MegaFightNet.Mark> getMarks() {
        return switch (phase) {
            case WIND_UP -> List.of(createMark(line, 0, 0, phaseTicks, AIM_TICKS));
            case RETURN -> List.of(createMark(line, linesDone, lineDistance, 0, 0));
            case FLY -> List.of(createMark(line, linesDone, lineDistance, 0, 0),
                    createMark(nextLine, linesDone + 1, 0, (int) (lineDistance / SPEED), (int) Math.ceil(line.length() / SPEED)));
            default -> List.of();
        };
    }

    private MegaFightNet.Mark createMark(Line line, int index, double startDistance, int ticks, int totalTicks) {
        Vec3 pos = line.getPoint(startDistance);
        return createLaneMark(-(action.id * 64 + index), pos, pos.y, line.getDirection(), Math.max(0.1, line.length() - startDistance),
                RADIUS, ticks, totalTicks);
    }

    private void stopShot() {
        endShot(shot);
        shot = null;
    }

    @Override
    void cleanUp() {
        stopShot();
        smallStars.forEach(SmallStar::end);
        smallStars.clear();
        if (phase == FLY || phase == RETURN) fight.packets.sendPose(boss, "", -1);
        sendOff();
    }
}
