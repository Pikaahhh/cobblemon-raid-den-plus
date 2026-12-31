package dev.raiddenplus.megafight;

import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.*;

final class Fighter {
    static final double TRAINER_MAX = 100;
    private static final int AGGRO_TICKS = 200;

    private record Dealt(long dealtAt, double amount) {}

    final UUID id;
    final Component name;
    // Set once they press something or enough time has passed, and nobody can get hit before that
    boolean loadedIn;
    boolean leftFight;
    boolean outOfFight;
    boolean lockOn;

    double trainerHp = TRAINER_MAX;
    double maxTrainerHp = TRAINER_MAX;
    long lastHurtAt = Long.MIN_VALUE / 2;
    long invulnerableUntil;
    long reviveSafeUntil;
    long dodgeReadyAt;
    long itemReadyAt;
    long lastNearBossAt;
    long chilledUntil;
    int chilledDodgeDelay;
    int timesNotTargeted;
    int movingTicks;

    final TrainerStatuses ailments = new TrainerStatuses(this);
    @Nullable Vec3 lastPos;
    Vec3 trainerVelocity = Vec3.ZERO;
    boolean fallen;
    boolean beingRevived;
    int reviveTicks;
    @Nullable
    UUID lastPokemonId;

    @Nullable Combatant partner;
    @Nullable Combatant fainting;
    final Set<UUID> faintedIds = new HashSet<>();
    final Set<String> usedTraits = new HashSet<>(); // Some items and abilities can only be used once a fight
    final Map<UUID, String> choiceMoves = new HashMap<>(); // Locked in by a Choice item
    boolean metBoss;
    @Nullable
    Combatant recalledPartner;
    long faintEndsAt = -1;
    boolean sending;
    boolean sendingBack;
    @Nullable UUID sendingId;
    @Nullable UUID recalledId;
    @Nullable UUID healingWishId;
    long partnerReadyAt;
    long switchReadyAt;
    long recallReturnAt;
    long recallReadyAt;
    double shedTailHp;
    boolean usedRevive;
    int queuedSlot = -1;

    final long[] cooldownUntil = new long[4];
    final float[] cooldownSeconds = new float[4];

    boolean following;
    boolean holdingPosition;
    float restYaw = Float.NaN;
    @Nullable
    Vec3 restSpot;

    double megaEnergy;
    boolean canMega;
    @Nullable
    UUID megaEvolvedId;
    long megaDoneAt = -1;
    long megaSoundAt = -1;
    long cryAt = -1;
    private final Deque<Dealt> damageDealt = new ArrayDeque<>();

    Fighter(UUID id, Component name) {
        this.id = id;
        this.name = name;
    }

    boolean isInvulnerable(long tick) { return tick < invulnerableUntil || tick < reviveSafeUntil; }

    void trackMovement(Vec3 pos) {
        if (lastPos != null) {
            Vec3 moved = new Vec3(pos.x - lastPos.x, 0, pos.z - lastPos.z);
            // Going that far in one tick means they got teleported
            if (moved.lengthSqr() > 4) moved = Vec3.ZERO;
            trainerVelocity = trainerVelocity.scale(0.4).add(moved.scale(0.6));
        }
        lastPos = pos;
        if (trainerVelocity.horizontalDistance() > MegaFight.TRAINER_STILL_SPEED) movingTicks++;
        else movingTicks = 0;
    }

    void recordDamage(long tick, double amount) { damageDealt.addLast(new Dealt(tick, amount)); }

    double recentDamage(long now) {
        damageDealt.removeIf(hit -> now - hit.dealtAt > AGGRO_TICKS);
        double total = 0;
        for (Dealt hit : damageDealt) total += hit.amount;
        return total;
    }

    @Nullable
    Combatant activePartner() {
        if (partner != null && partner.isAlive() && fainting != partner) return partner;
        return null;
    }
}
