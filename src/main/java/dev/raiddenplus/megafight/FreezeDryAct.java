package dev.raiddenplus.megafight;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.*;

final class FreezeDryAct extends MindAct {
    static final int BREATH = 1;
    static final int AFTER_BREATH = 2;
    static final int FROZEN = 3;
    static final int ICE_BREAKS = 4;

    static final int AIM_TICKS = 18;
    static final int AIM_LOCKED_TICKS = 26;
    static final int FROZEN_TICKS = 30;
    static final int END_TICKS = 18;

    static final double BREATH_RADIUS = 2.1;
    static final double BREATH_LENGTH = 22;
    private static final double ICE_BREAK_DAMAGE = 75;
    private static final double PARTNER_DAMAGE_SCALE = 1;

    private final Map<Fighter, ServerPlayer> frozenPlayers = new HashMap<>();

    FreezeDryAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.LINE);
        pickAim();
        fight.turns.onBigMoveStart();
        logMove(move);
        playChargeSound(move);
        fight.packets.sendPose(boss, "freezedry_breath", MegaFightAnims.STATUS);
        beginPhase(BREATH, breathStart(), facing, BREATH_LENGTH, AIM_TICKS + AIM_LOCKED_TICKS, 0, 0);
    }

    private Vec3 breathStart() { return onFloor(bossPos().add(facing.scale(boss.halfWidth()))); }

    @Override
    boolean step() {
        if (phase == BREATH) {
            if (followAim(AIM_TICKS) && phaseTicks % 2 == 0) {
                sendPhase(BREATH, breathStart(), facing, BREATH_LENGTH, AIM_TICKS + AIM_LOCKED_TICKS, 0, phaseTicks);
            }
            faceAim();
            if (phaseTicks >= AIM_TICKS + AIM_LOCKED_TICKS) freezeTrainers();
            return false;
        }
        standFacing(null);
        if (phaseTicks == FROZEN_TICKS && !frozenPlayers.isEmpty()) {
            breakIce();
            return false;
        }
        return phaseTicks >= (frozenPlayers.isEmpty() ? END_TICKS : FROZEN_TICKS + END_TICKS) && finish();
    }

    private boolean isInBreath(double x, double z, double halfWidth) {
        Vec3 start = breathStart();
        return MindShape.isInFreezeLane(x - start.x, z - start.z, facing.x, facing.z, BREATH_LENGTH, halfWidth);
    }

    private void freezeTrainers() {
        fight.packets.sendPose(boss, "freezedry_blast", MegaFightAnims.RELEASE_SPECIAL);
        playReleaseSound(move);
        for (Fighter fighter : fight.fighters.values()) {
            ServerPlayer player = getExposedPlayer(fighter);
            if (player == null || !isInBreath(player.getX(), player.getZ(), player.getBbWidth() / 2)) continue;
            fighter.ailments.hold(TrainerStatuses.FROZEN, player, fight.tick, FROZEN_TICKS);
            frozenPlayers.put(fighter, player);
            playSound(player.position(), MegaFightSounds.getImpactSound(move, true), 0.8, 1.3);
            sendPhaseOn(FROZEN, player.getId(), player.position(), FROZEN_TICKS);
        }
        hitPokemon(breathStart(), PARTNER_DAMAGE_SCALE, box -> isInBreath(box.getCenter().x, box.getCenter().z, box.getXsize() / 2)
                && box.minY < breathStart().y + 3);
        beginPhase(AFTER_BREATH, breathStart(), facing, BREATH_LENGTH, END_TICKS, 0, 0);
    }

    private void breakIce() {
        // Copied because the last trainer going down drops this act
        Map.copyOf(frozenPlayers).forEach((fighter, player) -> {
            if (fight.isOver) return;
            fighter.ailments.end(TrainerStatuses.FROZEN, fight.tick);
            if (fight.trainers.getTrainerPos(fighter) == null) return;
            sendPhaseOn(ICE_BREAKS, player.getId(), player.position(), END_TICKS);
            playSound(player.position(), MegaFightSounds.getImpactSound(move, true), 1, 0.8);
            hurtHeldTrainer(fighter, ICE_BREAK_DAMAGE, bossPos());
        });
    }

    @Override
    List<MegaFightNet.Mark> getMarks() {
        if (phase != BREATH) return List.of();
        return createLaneMarks(breathStart(), facing, BREATH_LENGTH, BREATH_RADIUS, phaseTicks - AIM_TICKS,
                phaseTicks < AIM_TICKS ? 0 : AIM_LOCKED_TICKS);
    }

    @Override
    void cleanUp() {
        frozenPlayers.keySet().forEach(fighter -> fighter.ailments.end(TrainerStatuses.FROZEN, fight.tick));
        frozenPlayers.clear();
        super.cleanUp();
    }
}
