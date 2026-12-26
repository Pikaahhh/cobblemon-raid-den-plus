package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/** One use of a move by a Combatant, as it runs on the server. */
final class MoveAction {
    final Set<UUID> trainersHit = new HashSet<>();

    enum Phase {
        APPROACH, CHARGE, ATTACK
    }

    enum Placement {
        AT_TARGET, AROUND_USER, IN_FRONT, FLYING, LINE
    }

    final Combatant user;
    final ZaMoves.Move move;
    final int slot;
    @Nullable
    Combatant target;
    @Nullable
    Fighter trainer;
    Phase phase = Phase.APPROACH;
    long phaseAt;
    Placement placement;
    @Nullable
    Vec3 spot, aim;
    double lineLength;
    @Nullable
    ZaMoves.Attack blastHit;
    Vec3 blast = Vec3.ZERO;
    double blastRadius;
    int blastDelay;
    double radius;
    int windup;
    int winds;
    boolean swapped;
    int begins;
    int shotsLeft, gap;
    long nextShot, attackEnd;
    final Map<Combatant, Long> lastHit = new HashMap<>();
    final Set<Combatant> impacted = new HashSet<>();
    boolean big, animated;
    @Nullable
    BossStage stage;
    boolean unlucky;
    double closest = Double.MAX_VALUE;
    boolean zaFull, dashShown;
    boolean placed;
    int alone;
    @Nullable
    BattleMove look;
    String as = "";
    int flight, times;
    boolean sure, plus;
    int fired, landed;
    double took;
    boolean paid;
    boolean second;
    long timelineAt;
    double damageScale = 1;
    double hurts = 1;
    boolean lunge;
    @Nullable
    Vec3 dest;
    long destUntil;
    @Nullable
    Vec3 goal;
    double nearest = Double.MAX_VALUE;
    long nearestAt;
    final int id = NEXT_ID.incrementAndGet();
    private static final AtomicInteger NEXT_ID = new AtomicInteger();

    MoveAction(Combatant user, ZaMoves.Move move, int slot, @Nullable Combatant target, @Nullable Fighter trainer, long now,
            Placement placement) {
        this.user = user;
        hurts = user.hurts;
        this.move = move;
        this.slot = slot;
        this.target = target;
        this.trainer = trainer;
        this.phaseAt = now;
        this.placement = placement;
    }

    boolean marked() {
        return user.boss() || turned();
    }

    boolean turned() {
        return trainer != null && user.owner != null;
    }

    void phase(Phase phase, long now) {
        this.phase = phase;
        this.phaseAt = now;
    }

    int chargeTicks() {
        return (int) Math.round(move.chargeFrames() / 1.5);
    }

    double real(double ticks) {
        return !swapped ? ticks : ticks < winds ? ticks * windup / winds : ticks - winds + windup;
    }

    int loopTicks() {
        return Math.max(10, (int) Math.round(move.loopFrames() / 1.5));
    }
}
