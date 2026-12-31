package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

final class MoveAction {
    enum Phase { APPROACH, CHARGE, ATTACK }

    enum Placement { AT_TARGET, AROUND_USER, IN_FRONT, FLYING, LINE }

    private static final AtomicInteger NEXT_ID = new AtomicInteger();

    final int id = NEXT_ID.incrementAndGet();
    final int slot;
    final Combatant user;
    final ZaMoves.Move move;
    final Set<UUID> trainersHit = new HashSet<>();
    final Map<Combatant, Long> lastHit = new HashMap<>();
    final Set<Combatant> impactShownOn = new HashSet<>();
    final Map<Combatant, Double> usedUpBoosts = new HashMap<>();
    @Nullable
    Combatant target;
    @Nullable
    Fighter trainer;
    Phase phase = Phase.APPROACH;
    Placement placement;
    @Nullable Vec3 spot;
    @Nullable Vec3 aim;
    @Nullable Vec3 destination;
    @Nullable Vec3 standOffset;
    @Nullable
    ZaMoves.Attack blastHit;
    @Nullable
    BossStage stage;
    @Nullable
    BattleMove battleMove;
    Vec3 blastPos = Vec3.ZERO;
    String lookVariant = "";
    long phaseStartedAt;
    long nextShotAt;
    long attackEndsAt;
    long timelineStartsAt;
    long destinationUntil;
    long nearestSince;
    int windup;
    int originalWindup;
    int timelineStartTick;
    int blastDelay;
    int shotsLeft;
    int shotInterval;
    int ownAnimationTicks;
    int travelTicks;
    long chargeSoundAt = -1;
    int shotsFired;
    int shotsLanded;
    double lineLength;
    double blastRadius;
    double radius;
    double damageTaken;
    double damageScale = 1;
    double damageMultiplier;
    double nearestDistance = Double.MAX_VALUE;
    boolean windupSwapped;
    boolean isBigMove;
    boolean animated;
    boolean usesFullZaEffect;
    boolean dashShown;
    boolean hasPlacedEffect;
    boolean neverMisses;
    boolean isPlusMove;
    boolean ownStatsChanged;
    boolean usesSecondLook;
    boolean isLunging;

    MoveAction(Combatant user, ZaMoves.Move move, int slot, @Nullable Combatant target, @Nullable Fighter trainer, long now,
            Placement placement) {
        this.user = user;
        damageMultiplier = user.damageMultiplier;
        this.move = move;
        this.slot = slot;
        this.target = target;
        this.trainer = trainer;
        phaseStartedAt = now;
        this.placement = placement;
    }

    boolean isMarked() { return user.isBoss() || isAgainstTrainer(); }
    boolean isAgainstTrainer() { return trainer != null && user.owner != null; }

    boolean hasBodyAnimation() {
        return battleMove != null && battleMove.userMovement.needsBodyAnimation() && BattleMoves.FIGHT_BODY_MOVES.contains(move.id);
    }

    void setPhase(Phase phase, long now) {
        this.phase = phase;
        phaseStartedAt = now;
    }

    double scaleToWindup(double ticks) {
        if (!windupSwapped) return ticks;
        if (ticks < originalWindup) return ticks * windup / originalWindup;
        return ticks - originalWindup + windup;
    }

    int getChargeTicks() { return (int) Math.round(move.chargeFrames / 1.5); }
    int getLoopTicks() { return Math.max(10, (int) Math.round(move.loopFrames / 1.5)); }
}
