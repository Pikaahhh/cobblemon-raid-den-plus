package dev.raiddenplus.megafight;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.List;

final class Revive {
    static final double RADIUS = 3.5;
    static final double HEALTH_SHARE = 0.5;
    static final int REVIVE_TICKS = 100;
    static final int SAFE_TICKS = 60;
    private static final double MAX_HEIGHT_DIFFERENCE = 3;

    private Revive() {}

    static void tick(MegaFight fight) {
        for (Fighter fighter : fight.fighters.values()) {
            ServerPlayer player = fighter.fallen ? fight.getPlayer(fighter) : null;
            if (player == null || !fight.partners.canReviveTrainer(fighter, player)) {
                fighter.reviveTicks = 0;
                fighter.beingRevived = false;
                continue;
            }
            fighter.beingRevived = false;
            for (Fighter other : fight.fighters.values()) {
                ServerPlayer otherPlayer;
                if (other == fighter || !FightTrainers.canBeTargeted(other)) otherPlayer = null;
                else otherPlayer = fight.getPlayer(other);
                if (otherPlayer != null && isNear(player.position(), otherPlayer.position())) fighter.beingRevived = true;
            }
            fighter.reviveTicks = Math.clamp(fighter.reviveTicks + (fighter.beingRevived ? 1 : -1), 0, REVIVE_TICKS);
            if (fighter.reviveTicks >= REVIVE_TICKS) fight.partners.reviveTrainer(fighter, player);
        }
    }

    private static boolean isNear(Vec3 fallenPos, Vec3 otherPos) {
        return Math.hypot(fallenPos.x - otherPos.x, fallenPos.z - otherPos.z) <= RADIUS
                && Math.abs(fallenPos.y - otherPos.y) <= MAX_HEIGHT_DIFFERENCE;
    }

    static void addMarks(MegaFight fight, List<MegaFightNet.Mark> marks) {
        boolean isAnyoneUp = false;
        for (Fighter fighter : fight.fighters.values()) isAnyoneUp |= FightTrainers.canBeTargeted(fighter);
        if (isAnyoneUp) {
            for (Fighter fighter : fight.fighters.values()) {
                ServerPlayer player = fighter.fallen ? fight.getPlayer(fighter) : null;
                if (player == null || !fight.partners.canReviveTrainer(fighter, player)) continue;
                Vec3 pos = player.position();
                marks.add(new MegaFightNet.Mark(-1 - player.getId(), MegaFightNet.MARK_REVIVE, (float) pos.x,
                        (float) fight.arena.getFloorY(pos), (float) pos.z, (float) RADIUS, fighter.beingRevived ? 1 : 0, 0, 0,
                        fighter.reviveTicks, REVIVE_TICKS));
            }
        }
    }
}
