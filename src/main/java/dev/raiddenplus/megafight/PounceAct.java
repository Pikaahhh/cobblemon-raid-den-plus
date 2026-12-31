package dev.raiddenplus.megafight;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

final class PounceAct extends LeapAct {
    static final int READY = 1;
    static final int LEAP = 2;
    static final int HOVER = 3;
    static final int FALL = 4;
    static final int LANDED = 5;
    static final int REST = 6;
    static final int MAX_HOVER_TICKS = 70;
    static final int HIT_TICKS = 2;

    record Style(int pounces, int readyTicks, int leapTicks, int firstHoverTicks, int nextHoverTicks, int fallTicks, int dropTick,
            int landTick, int landedTicks, int restTicks, double height, double slantDistance, double radius, double trainerDamage,
            double partnerDamageScale, boolean hidesBoss, int bladeCount) {}

    static final Style METEOR_MASH = new Style(2, 36, 14, 26, 18, 20, 7, 16, 18, 46, 18, 13, 3.1, 60, 1.5, false, 0);
    static final Style PSYCHO_CUT = new Style(3, 24, 6, 14, 9, 17, 9, 13, 10, 38, 12, 0, 2.3, 30, 0.8, true, 4);
    static final Style BULLET_PUNCH = new Style(5, 16, 5, 4, 4, 14, 5, 10, 3, 30, 5.5, 0, 1.75, 17, 0.5, false, 0);

    static final double FAR_FOLLOW_SPEED = 0.95;
    static final double FOLLOW_SPEED = 0.34;
    static final double ABOVE_TARGET_DISTANCE = 0.6;

    static final double BLADE_DISTANCE = 9.6;
    static final double BLADE_SPEED = 0.8;
    static final double BLADE_RADIUS = 0.7;
    static final double BLADE_TRAINER_DAMAGE = 18;
    private static final double OUT_OF_REACH_HEIGHT = 9;
    private static final double DROP_CURVE = 1.7;

    private final Style style;
    private Vec3 slantOffset = Vec3.ZERO;
    private List<Vec3> bladeDirections = List.of();
    private int pouncesDone;

    PounceAct(MegaFight fight, ZaMoves.Move move, Style style) {
        super(fight, move, style.partnerDamageScale);
        this.style = style;
        strikePos = onFloor(bossPos());
        startPhase(READY);
    }

    private boolean goesOutOfReach() { return style.height >= OUT_OF_REACH_HEIGHT; }

    @Override
    boolean isAway() {
        return goesOutOfReach() && (phase == LEAP && phaseTicks > style.leapTicks / 3 || phase == HOVER
                || phase == FALL && phaseTicks < style.landTick);
    }

    @Override
    void onPhaseStart() {
        int flags = goesOutOfReach() ? FLAG_GROUND : 0;
        switch (phase) {
            case READY -> {
                boss.stopSlide();
                fight.phases.bossRoar();
                showCharge(true, targetId(), strikePos, style.radius, style.readyTicks);
                playChargeSound(move);
                playPose("ready", -1, 0, true);
                sendPhase(READY, strikePos, style.radius, style.readyTicks);
            }
            case LEAP -> {
                strikePos = onFloor(phaseStartPos);
                target = fight.turns.pickFocus();
                slantOffset = findSlantOffset();
                showPuff(strikePos);
                playReleaseSound(move);
                playPose("leap", -1, 0, true);
                sendPhase(LEAP, strikePos, Vec3.ZERO, style.radius, style.leapTicks, flags, 0);
            }
            case HOVER -> {
                if (style.hidesBoss) setHidden(true);
                sendPhase(HOVER, strikePos, Vec3.ZERO, style.radius, MAX_HOVER_TICKS, flags, 0);
            }
            case FALL -> {
                double angle = fight.random.nextDouble() * Math.PI;
                bladeDirections = IntStream.range(0, style.bladeCount)
                        .mapToObj(i -> directionFromAngle(angle + Math.PI * 2 * i / style.bladeCount)).toList();
                showCharge(true, -1, strikePos, style.radius, style.dropTick);
                playChargeSound(move);
                playPose("strike", MegaActs.packLook(MegaActs.CLOSE, 0), style.fallTicks, false);
                sendPhase(FALL, strikePos, Vec3.ZERO, style.radius, style.fallTicks, flags, 0);
            }
            case LANDED -> {
                landAt(strikePos);
                if (pouncesDone++ == 0) logMove(move);
                addStrike(strikePos, style.radius, style.trainerDamage, 0, HIT_TICKS, 0);
                showBurst(true, strikePos, style.radius, 6);
                playReleaseSound(move, strikePos);
                if (style.slantDistance > 0) playSound(strikePos, MegaFightSounds.BOSS_BIG_RELEASE);
                int ticks = (int) Math.ceil((BLADE_DISTANCE - style.radius) / BLADE_SPEED) + 1;
                for (Vec3 direction : bladeDirections) {
                    throwShot(strikePos.add(direction.scale(style.radius - BLADE_SPEED)).add(0, 1, 0), direction.scale(BLADE_SPEED),
                            BLADE_RADIUS, BLADE_TRAINER_DAMAGE, ticks);
                }
                sendPhase(LANDED, strikePos, style.radius, style.landedTicks);
            }
            default -> {
                playPose("rest", -1, 0, true);
                sendPhase(REST, phaseStartPos, style.radius, style.restTicks);
            }
        }
    }

    private Vec3 findSlantOffset() {
        ServerPlayer player = target == null ? null : fight.getPlayer(target);
        Vec3 toCentre = horizontalOffset(strikePos, fight.wallCentre);
        double angle;
        if (toCentre.lengthSqr() < 1) angle = fight.random.nextDouble() * Math.PI * 2;
        else angle = Mth.atan2(toCentre.z, toCentre.x);
        angle += (fight.random.nextDouble() - 0.5) * 0.9;
        if (player != null && style.slantDistance > 0) {
            Vec3 inView = Vec3.directionFromRotation(0, player.getYRot() + (fight.random.nextFloat() - 0.5f) * 50)
                    .scale(style.slantDistance);
            if (horizontalDistance(player.position().add(inView), fight.wallCentre) < fight.wallRadius) return inView;
        }
        return directionFromAngle(angle).scale(style.slantDistance);
    }

    @Override
    boolean step() {
        switch (phase) {
            case READY -> {
                standFacing(findTargetPos());
                if (phaseTicks >= style.readyTicks) startPhase(findTargetPos() == null ? REST : LEAP);
            }
            case LEAP -> {
                double progress = phaseTicks / (double) style.leapTicks;
                flyTo(phaseStartPos.add(slantOffset.scale(progress)).add(0, style.height * Math.sin(progress * Math.PI / 2), 0));
                if (phaseTicks >= style.leapTicks) startPhase(HOVER);
            }
            case HOVER -> {
                Vec3 targetPos = findTargetFloorPos();
                if (targetPos != null) {
                    strikePos = stepTowards(strikePos, targetPos,
                            horizontalDistance(strikePos, targetPos) > 3 ? FAR_FOLLOW_SPEED : FOLLOW_SPEED);
                    boss.turnTo(targetPos, 4);
                }
                flyTo(strikePos.add(slantOffset).add(0, style.height, 0));
                int minTicks = pouncesDone == 0 ? style.firstHoverTicks : style.nextHoverTicks;
                if (targetPos == null || phaseTicks >= MAX_HOVER_TICKS
                        || phaseTicks >= minTicks && horizontalDistance(strikePos, targetPos) < ABOVE_TARGET_DISTANCE) {
                    startPhase(FALL);
                }
            }
            case FALL -> {
                double dropProgress = Math.pow(Mth.clamp((phaseTicks - style.dropTick) / (double) (style.landTick - style.dropTick), 0, 1),
                        DROP_CURVE);
                if (phaseTicks == style.dropTick) {
                    if (style.hidesBoss) setHidden(false);
                    showDash(true, -1, strikePos, style.radius, style.landTick - style.dropTick + SEEN_TICKS_AGO);
                }
                if (dropProgress < 1) {
                    flyTo(strikePos.add(slantOffset.scale(1 - dropProgress)).add(0, style.height * (1 - dropProgress), 0));
                } else {
                    landAt(strikePos);
                }
                if (phaseTicks >= style.fallTicks) startPhase(LANDED);
            }
            case LANDED -> {
                standFacing(null);
                if (phaseTicks >= style.landedTicks) startPhase(pouncesDone < style.pounces && findTargetPos() != null ? LEAP : REST);
            }
            default -> standFacing(phaseTicks > style.restTicks / 2 ? findTargetPos() : null);
        }
        return phase == REST && phaseTicks >= style.restTicks && finish();
    }

    @Override
    List<MegaFightNet.Mark> getMarks() {
        List<MegaFightNet.Mark> marks = new ArrayList<>();
        boolean isFalling = phase == FALL;
        double bladeDistance = BLADE_DISTANCE - style.radius;
        if (phase == HOVER || isFalling) marks.add(createRingMark(strikePos, style.radius, phaseTicks, isFalling ? style.fallTicks : 0));
        if (!isFalling && (phase != LANDED || phaseTicks > bladeDistance / BLADE_SPEED)) return marks;
        for (int i = 0; i < bladeDirections.size(); i++) {
            Vec3 direction = bladeDirections.get(i);
            Vec3 pos = strikePos.add(direction.scale(style.radius));
            int age = 1;
            int totalTicks = 1;
            if (isFalling) {
                age = phaseTicks;
                totalTicks = style.fallTicks;
            }
            marks.add(createLaneMark(i, pos, direction, limitToArena(pos, direction, bladeDistance), BLADE_RADIUS, age, totalTicks));
        }
        return marks;
    }
}
