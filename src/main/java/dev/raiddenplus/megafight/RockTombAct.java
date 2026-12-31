package dev.raiddenplus.megafight;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

final class RockTombAct extends GuardAct {
    static final int WARN = 1;
    static final int TRAPPED = 2;
    static final int STORM = 3;
    static final int GONE = 4;

    static final int WARNING_TICKS = 42;
    static final int ROCK_FALL_TICKS = 14;
    static final int STORM_CHARGE_TICKS = 28;
    static final int STORM_FLIGHT_TICKS = 12;
    static final int LINGER_TICKS = 12;
    static final int ROCK_COUNT = 18;

    static final double RING_RADIUS = 3.45;
    static final double ROCK_HALF_WIDTH = 0.62;
    static final double TRAP_RADIUS = RING_RADIUS - ROCK_HALF_WIDTH - 0.3;
    static final double ROCK_HEIGHT = 2;
    private static final double TRAINER_DAMAGE = 33;
    private static final double STORM_HEIGHT = 13;
    private static final double[][] STORM_SHOTS = {{0, 0, 2}, {1.9, 0.5, 1.4}, {-1.7, -0.9, 1.4}, {0.3, 1.9, 1.2}};

    private final @Nullable Fighter target;
    private final Vec3 centre;
    private final ZaMoves.Move stormMove;
    private final MoveAction stormAction;
    private final List<Integer> standingRocks = new ArrayList<>();
    private final int[] stormShotIds = new int[STORM_SHOTS.length];

    RockTombAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AT_TARGET);
        ZaMoves.Move bossStorm = ZaMoves.getForBoss("diamondstorm");
        stormMove = bossStorm == null ? move : bossStorm;
        stormAction = createAction(stormMove, 1, MoveAction.Placement.FLYING);
        target = pickTarget();
        Vec3 targetPos = positionOf(target);
        centre = targetPos == null ? getArenaCentre() : fight.arena.keepInArena(targetPos, 0.5);
        if (targetPos == null) return;
        fight.turns.onBigMoveStart();
        logMove(move);
        playChargeSound(move);
        playPose("rocktomb", MegaActs.FIRED, ROCK_FALL_TICKS, WARNING_TICKS - ROCK_FALL_TICKS);
        beginPhase(WARN, centre, RING_RADIUS, WARNING_TICKS);
    }

    @Override
    boolean step() {
        if (target == null || phase == OFF) return true;
        standFacing(centre);
        switch (phase) {
            case WARN -> {
                if (phaseTicks == WARNING_TICKS - ROCK_FALL_TICKS) playReleaseSound(move, centre);
                if (phaseTicks >= WARNING_TICKS) dropRocks();
            }
            case TRAPPED -> {
                if (phaseTicks >= STORM_CHARGE_TICKS) throwStorm();
            }
            case STORM -> {
                if (phaseTicks >= STORM_FLIGHT_TICKS) landStorm();
            }
        }
        return phase == GONE && phaseTicks >= LINGER_TICKS && finish();
    }

    private void dropRocks() {
        for (int i = 0; i < ROCK_COUNT; i++) {
            standingRocks.add(fight.solids.add(centre.add(directionFromAngle(GuardShape.getRockAngle(i)).scale(RING_RADIUS)),
                    ROCK_HALF_WIDTH, GuardShape.getRockHeight(i)));
        }
        playSound(centre, MegaFightSounds.getImpactSound(move, true), 1, 0.9);
        boolean isTrapped = fight.trainers.getTrainerPos(target) instanceof Vec3 targetPos
                && horizontalDistance(targetPos, centre) < TRAP_RADIUS;
        Vec3 towardsBoss = bossPos().subtract(centre).multiply(1, 0, 1).normalize();
        int newPhase = GONE;
        int ticks = LINGER_TICKS;
        if (isTrapped) {
            newPhase = TRAPPED;
            ticks = STORM_CHARGE_TICKS;
        }

        beginPhase(newPhase, centre, towardsBoss, RING_RADIUS, ticks, 0, 0);
        if (!isTrapped) return;
        playChargeSound(stormMove);
        playPose("diamondstorm", MegaActs.THROWN, 0, STORM_CHARGE_TICKS);
    }

    private void showStorm(int kind, int entityId, Vec3 pos, Vec3 direction, double radius, int ticks) {
        fight.packets.sendEffect(kind, stormAction, entityId, pos, direction, radius, ticks, MegaFightNet.FX_FULL, 0);
    }

    private void throwStorm() {
        enterPhase(STORM);
        Vec3 targetPos = fight.trainers.getTrainerPos(target);
        Vec3 landingPos = (targetPos == null || horizontalDistance(targetPos, centre) > TRAP_RADIUS ? centre : targetPos).add(0, 1, 0);
        Vec3 startPos = landingPos.add(boss.forward().scale(-0.6)).add(0, STORM_HEIGHT, 0);
        logMove(stormMove);
        playReleaseSound(stormMove, startPos);
        ServerPlayer player = fight.getPlayer(target);
        int playerId = player == null ? -1 : player.getId();
        showStorm(MegaFightNet.FX_CHARGE, playerId, startPos, Vec3.ZERO, 2, 1);
        showStorm(MegaFightNet.FX_RELEASE, playerId, landingPos, Vec3.ZERO, 2, STORM_FLIGHT_TICKS);
        ZaMoves.Attack attack = stormMove.attacks.getFirst();
        for (int i = 0; i < STORM_SHOTS.length; i++) {
            stormShotIds[i] = new Shot(stormAction, attack, attack.bullets().getFirst(), startPos, Vec3.ZERO, fight.tick, 2).id;
            showStorm(MegaFightNet.FX_SHOT, stormShotIds[i], startPos.add(STORM_SHOTS[i][0], 0, STORM_SHOTS[i][1]),
                    landingPos.subtract(startPos).scale(1.0 / STORM_FLIGHT_TICKS), STORM_SHOTS[i][2], STORM_FLIGHT_TICKS);
        }
    }

    private void landStorm() {
        Vec3 targetPos = fight.trainers.getTrainerPos(target);
        for (int id : stormShotIds) {
            showStorm(MegaFightNet.FX_SHOT_END, id, (targetPos == null ? centre : targetPos).add(0, 1, 0), Vec3.ZERO, 0, 0);
        }
        if (targetPos != null && horizontalDistance(targetPos, centre) < TRAP_RADIUS + 0.6) {
            target.invulnerableUntil = Math.min(target.invulnerableUntil, fight.tick);
            fight.trainers.hurtTrainer(target, stormAction, TRAINER_DAMAGE, bossPos(), false, 0.2);
        }
        beginPhase(GONE, centre, RING_RADIUS, LINGER_TICKS);
    }

    @Override
    void cleanUp() {
        if (!standingRocks.isEmpty()) playSound(centre.add(0, 1, 0), SoundEvents.DRIPSTONE_BLOCK_BREAK, 1.2, 0.7);
        fight.solids.remove(standingRocks);
        standingRocks.clear();
        super.cleanUp();
    }
}
