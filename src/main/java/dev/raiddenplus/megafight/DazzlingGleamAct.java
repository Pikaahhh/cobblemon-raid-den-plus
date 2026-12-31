package dev.raiddenplus.megafight;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

final class DazzlingGleamAct extends MindAct {
    static final int GATHER = 1;
    static final int FLASH = 2;
    static final int BLINDED = 3;
    static final int WARNING_TICKS = 56;
    static final int FADE_TICKS = 24;
    static final int BLIND_TICKS = 40;
    static final double SAFE_ANGLE = 90;
    static final double LIGHT_HEIGHT = 1.4;
    private static final double TRAINER_DAMAGE = 35;
    private static final double PARTNER_DAMAGE_SCALE = 0.6;

    DazzlingGleamAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AROUND_USER);
        fight.turns.onBigMoveStart();
        logMove(move);
        playChargeSound(move);
        fight.packets.sendPose(boss, "dazzlinggleam_gather", MegaFightAnims.STATUS);
        showPhase(GATHER, WARNING_TICKS);
    }

    private Vec3 lightPos() { return bossPos().add(0, boss.entity.getBbHeight() + LIGHT_HEIGHT, 0); }

    private void showPhase(int step, int ticks) {
        beginPhase(step, lightPos(), Vec3.ZERO, fight.wallRadius, ticks, 0, fight.arena.getFloorY(bossPos()));
    }

    @Override
    boolean step() {
        faceNearestTrainer();
        if (phase == FLASH) return phaseTicks >= FADE_TICKS && finish();
        if (phaseTicks == WARNING_TICKS - 6) fight.packets.sendPose(boss, "dazzlinggleam_flash", MegaFightAnims.RELEASE_SPECIAL);
        if (phaseTicks == WARNING_TICKS / 2) playSound(lightPos(), MegaFightSounds.getChargeSound(move, true), 0.8, 1.25);
        if (phaseTicks >= WARNING_TICKS) flash();
        return false;
    }

    private void flash() {
        Vec3 pos = lightPos();
        playReleaseSound(move, pos);
        playSound(pos, MegaFightSounds.BOSS_BIG_RELEASE, 0.8, 1.2);
        showPhase(FLASH, FADE_TICKS);
        hitPokemon(bossPos(), PARTNER_DAMAGE_SCALE, box -> true);
        for (Fighter fighter : fight.fighters.values()) {
            ServerPlayer player = getExposedPlayer(fighter);
            if (player == null || isLookingAway(player, pos)) continue;
            sendPhaseOn(BLINDED, player.getId(), player.position(), BLIND_TICKS);
            fight.trainers.hurtTrainer(fighter, action, TRAINER_DAMAGE, bossPos(), false, 1);
            if (fight.isOver) return;
        }
    }

    private static boolean isLookingAway(ServerPlayer player, Vec3 light) {
        Vec3 look = Vec3.directionFromRotation(0, player.getYRot());
        Vec3 toLight = horizontalOffset(player.position(), light);
        return toLight.lengthSqr() > 0.25 && look.dot(toLight.normalize()) < Math.cos(Math.toRadians(SAFE_ANGLE));
    }
}
