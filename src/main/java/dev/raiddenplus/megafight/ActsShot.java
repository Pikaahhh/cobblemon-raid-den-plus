package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;

final class ActsShot {
    static void landBoss(MegaFight fight, Combatant boss) {
        boss.aloft = false;
        boss.gone = false;
        Vec3 pos = boss.entity.position();
        Vec3 posInside = fight.arena.keepInArena(pos, boss.halfWidth());
        if (!boss.isAlive() || BossAct.horizontalDistance(posInside, pos) > 0.5) fight.arena.moveTo(boss, posInside);
        boss.aloft = false;
    }
}
