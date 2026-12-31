package dev.raiddenplus.megafight;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

final class OverheatAct extends GuardAct {
    static final int BURN = 1;
    static final int FLARE_WARNING = 2;
    static final int FLARE = 3;
    static final int BURN_OUT = 4;
    static final int WALK_TO_MIDDLE = 5;
    static final int SPREAD_TICKS = 300;

    static final int FLARE_WARNING_TICKS = 44;
    static final int FLARE_HIT_TICKS = 5;
    static final int FLARE_TICKS = 24;

    static final int BURN_INTERVAL = 16;
    private static final int MAX_WALK_TICKS = 80;
    private static final int MAX_TURN_TICKS = 16;
    static final double SAFE_EDGE_WIDTH = 3.5;
    static final double START_MARGIN = 1.6;
    static final double BURN_DAMAGE = 5;
    static final double FLARE_DAMAGE = 45;
    static final double BURN_PARTNER_DAMAGE_SCALE = 0.35;
    static final double FLARE_PARTNER_DAMAGE_SCALE = 1.2;
    private static final double HIT_LENIENCY = 0.35;
    private static final double WALK_SPEED = 0.3;

    private boolean reachedMiddle;
    private int turnTicks;
    private Shot burnShot;

    OverheatAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AROUND_USER);
        action.damageScale = BURN_PARTNER_DAMAGE_SCALE;
        phase = WALK_TO_MIDDLE;
    }

    private double radius() {
        double maxRadius = GuardShape.getMaxFireRadius(fight.wallRadius);
        if (phase == BURN) {
            return Mth.lerp(Math.min(1, phaseTicks / (double) SPREAD_TICKS), boss.halfWidth() + START_MARGIN, maxRadius);
        }
        return maxRadius;
    }

    private void showPhase() {
        int ticks = FLARE_TICKS;
        if (phase == BURN) ticks = SPREAD_TICKS;
        else if (phase == FLARE_WARNING) ticks = FLARE_WARNING_TICKS;
        sendPhase(phase, onFloor(bossPos()), Vec3.ZERO, radius(), ticks, 0, fight.wallRadius);
    }

    @Override
    boolean step() {
        if (phase != WALK_TO_MIDDLE) faceNearestTrainer();
        switch (phase) {
            case WALK_TO_MIDDLE -> {
                if (!reachedMiddle && !walkToOrGiveUp(getArenaCentre(), WALK_SPEED, MAX_WALK_TICKS)) return false;
                reachedMiddle = true;
                if (turnTicks++ < MAX_TURN_TICKS && !turnToNearestTrainer()) return false;
                enterPhase(BURN);
                startBigMove();
                playPose("overheat", -1, 0, 0);
                logMove(move);
                playReleaseSound(move);
                burnShot = addLastingHit(action, onFloor(bossPos()), radius(), 20, BURN_DAMAGE, BURN_INTERVAL);
                fight.phases.startDamageCheck("");
                showPhase();
            }
            case BURN -> {
                updateBurn();
                if (phaseTicks % 80 == 0) playSound(boss.centre(), MegaFightSounds.getReleaseSound(move, true), 0.5, 0.85);
                if (phaseTicks >= SPREAD_TICKS) {
                    enterPhase(FLARE_WARNING);
                    playChargeSound(move);
                    playSound(boss.centre(), MegaFightSounds.BOSS_BIG_CHARGE);
                    playPose("overheat_flare", MegaActs.CLOSE, 0, FLARE_WARNING_TICKS);
                    showPhase();
                } else if (phaseTicks % 2 == 0) showPhase();
            }
            case FLARE_WARNING -> {
                updateBurn();
                if (phaseTicks < FLARE_WARNING_TICKS) return false;
                stopHits();
                fight.damageCheck = null;
                enterPhase(FLARE);
                addHit(createAction(move, FLARE_PARTNER_DAMAGE_SCALE), onFloor(bossPos()), radius() - HIT_LENIENCY, FLARE_HIT_TICKS,
                        FLARE_DAMAGE);
                playSound(boss.centre(), MegaFightSounds.BOSS_BIG_RELEASE);
                playReleaseSound(move);
                showPhase();
            }
        }
        return phase == FLARE && phaseTicks >= FLARE_TICKS && finish();
    }

    private void updateBurn() {
        burnShot.pos = onFloor(bossPos()).add(0, 0.5, 0);
        burnShot.endsAt = fight.tick + 20;
        burnShot.radius = Math.max(0.5, radius() - HIT_LENIENCY);
    }
}
