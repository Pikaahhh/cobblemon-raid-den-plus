package dev.raiddenplus.megafight;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

final class CounterAct extends GuardAct {
    static final int SEEK = 1;
    static final int ABSORB = 2;
    static final int WARN = 3;
    static final int BLAST = 4;

    static final int MAX_WALK_TICKS = 80;
    static final int ABSORB_TICKS = 140;
    static final int WARN_TICKS = 54;
    static final int HIT_TICKS = 5;
    static final int AFTER_BLAST_TICKS = 24;

    static final double MIN_RADIUS = 4.5;
    static final double MAX_RADIUS = 13;
    static final double MIN_TRAINER_DAMAGE = 20;
    static final double MAX_TRAINER_DAMAGE = 70;
    static final double MIN_PARTNER_DAMAGE_SCALE = 0.3;
    static final double MAX_PARTNER_DAMAGE_SCALE = 1.2;
    private static final double FULL_CHARGE_HP_SHARE = 0.06;
    private static final double WALK_SPEED = 0.34;

    private double absorbedDamage;

    CounterAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AROUND_USER);
        phase = SEEK;
    }

    private double getCharge() {
        return Mth.clamp(absorbedDamage / Math.max(1, boss.maxHp * FULL_CHARGE_HP_SHARE * getFightersLeftShare()), 0, 1);
    }

    private void startPhase(int newPhase) {
        enterPhase(newPhase);
        switch (newPhase) {
            case ABSORB -> {
                fight.turns.onBigMoveStart();
                logMove(move);
                playChargeSound(move);
                playPose("aurasphere", MegaActs.FIRED, ABSORB_TICKS + WARN_TICKS, 14);
            }
            case WARN -> {
                playChargeSound(move);
                playPose("aurasphere_blast", -1, 0, 0);
                playSound(boss.centre(), MegaFightSounds.BOSS_BIG_CHARGE, 1, 1.15);
            }
            default -> {
                double charge = getCharge();
                action.damageScale = Mth.lerp(charge, MIN_PARTNER_DAMAGE_SCALE, MAX_PARTNER_DAMAGE_SCALE);
                addHit(action, bossPos(), GuardShape.getBlastRadius(charge), HIT_TICKS,
                        Mth.lerp(charge, MIN_TRAINER_DAMAGE, MAX_TRAINER_DAMAGE));
                playStrikePose("aurasphere_blast", MegaFightAnims.RELEASE_SPECIAL);
                playSound(boss.centre(), MegaFightSounds.BOSS_BIG_RELEASE, 0.6 + 0.4 * charge, 1.2 - 0.3 * charge);
                playReleaseSound(move);
            }
        }
        showCharge();
    }

    private void showCharge() {
        double charge = getCharge();
        int ticks = AFTER_BLAST_TICKS;
        if (phase == ABSORB) ticks = ABSORB_TICKS;
        else if (phase == WARN) ticks = WARN_TICKS;
        sendPhase(phase, bossPos(), Vec3.ZERO, GuardShape.getBlastRadius(charge), ticks, 0, charge);
    }

    @Override
    double changeDamageTaken(Shot shot, Combatant attacker, double damage) {
        if (phase == ABSORB) absorbedDamage += damage;
        return damage;
    }

    @Override
    boolean step() {
        switch (phase) {
            case SEEK -> {
                if (walkToOrGiveUp(getArenaCentre(), WALK_SPEED, MAX_WALK_TICKS)) startPhase(ABSORB);
            }
            case ABSORB -> {
                faceNearestTrainer();
                if (phaseTicks >= ABSORB_TICKS) startPhase(WARN);
                else if (phaseTicks % 2 == 0) showCharge();
            }
            case WARN -> {
                faceNearestTrainer();
                if (phaseTicks >= WARN_TICKS) startPhase(BLAST);
            }
            default -> standFacing(null);
        }
        return phase == BLAST && phaseTicks >= AFTER_BLAST_TICKS && finish();
    }
}
