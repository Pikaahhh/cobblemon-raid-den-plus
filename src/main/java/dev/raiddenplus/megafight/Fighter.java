package dev.raiddenplus.megafight;

import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;
import java.util.UUID;

/** A player in a Mega fight and everything the server keeps for them. */
final class Fighter {
    static final int AGGRO_TICKS = 200;
    static final double TRAINER_MAX = 100;

    private record Dealt(long tick, double amount) {
    }

    final UUID id;
    final Component name;
    @Nullable
    Combatant partner;
    boolean sending;
    @Nullable
    UUID sendingId;
    boolean sendingBack;
    long readyAt;
    int queued = -1;
    final long[] cooldownUntil = new long[4];
    final float[] cooldownSeconds = new float[4];
    double mega;
    @Nullable
    UUID megaEvolved;
    boolean canMega;
    long dodgeReady, switchReady, invulnerableUntil;

    boolean untouched(long tick) {
        return tick < invulnerableUntil || tick < raisedUntil;
    }

    long itemReady;
    long nearAt;
    boolean out, lockOn;
    long faintGoneAt = -1;
    @Nullable
    Combatant fainting;
    final Set<UUID> fainted = new HashSet<>();
    @Nullable
    UUID wish;
    double shed;
    boolean revived;
    private final ArrayDeque<Dealt> dealt = new ArrayDeque<>();
    @Nullable
    Vec3 lastPos;
    Vec3 trainerVelocity = Vec3.ZERO;
    boolean following;
    boolean holding;
    float restYaw = Float.NaN;
    int movingTicks;
    double trainerHp = TRAINER_MAX;
    final TrainerAils ails = new TrainerAils(this);
    double most = TRAINER_MAX;
    long chilledUntil;
    int chillWait;
    long lastHurt = Long.MIN_VALUE / 2;
    boolean fallen;
    boolean helped;
    int risen;
    long raisedUntil;
    @Nullable
    UUID fellWith;
    boolean here, gone;
    int passedOver;
    @Nullable
    Vec3 rest;
    long megaDoneAt = -1;
    long megaSoundAt = -1;
    @Nullable
    UUID recalled;
    long recallBackAt;
    long recallReady;

    Fighter(UUID id, Component name) {
        this.id = id;
        this.name = name;
    }

    void track(Vec3 now) {
        if (lastPos != null) {
            Vec3 raw = new Vec3(now.x - lastPos.x, 0, now.z - lastPos.z);
            if (raw.lengthSqr() > 4) raw = Vec3.ZERO;
            trainerVelocity = trainerVelocity.scale(0.4).add(raw.scale(0.6));
        }
        lastPos = now;
        movingTicks = trainerVelocity.horizontalDistance() > MegaFight.TRAINER_STILL ? movingTicks + 1 : 0;
    }

    void dealt(long tick, double amount) {
        dealt.addLast(new Dealt(tick, amount));
    }

    double recentDamage(long now) {
        double sum = 0;
        for (Iterator<Dealt> it = dealt.iterator(); it.hasNext();) {
            Dealt d = it.next();
            if (now - d.tick > AGGRO_TICKS) {
                it.remove();
            } else {
                sum += d.amount;
            }
        }
        return sum;
    }

    @Nullable
    Combatant active() {
        return partner != null && partner.alive() && fainting != partner ? partner : null;
    }
}
