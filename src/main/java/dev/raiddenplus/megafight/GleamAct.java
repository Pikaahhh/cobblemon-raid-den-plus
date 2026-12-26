package dev.raiddenplus.megafight;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** Mega Gardevoir's Dazzling Gleam. */
final class GleamAct extends MindAct {
    static final int GATHERS = 1;
    static final int FLASH = 2;
    static final int BLINDS = 3;
    static final int WARNS = 56;
    static final int FADES = 24;
    static final double AWAY = 90;
    private static final double HURTS = 35;
    private static final double PARTNER = 0.6;
    static final int BLIND = 40;
    static final double OVER = 1.4;

    GleamAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AROUND_USER);
        fight.bigStarted();
        says(move);
        charges(move);
        fight.pose(boss, "dazzlinggleam_gather", MegaFightAnims.STATUS);
        begins(GATHERS, light(), Vec3.ZERO, fight.wallRadius, WARNS, 0, fight.floor(boss.entity.position()));
    }

    private Vec3 light() {
        return boss.entity.position().add(0, boss.entity.getBbHeight() + OVER, 0);
    }

    @Override
    boolean step() {
        age++;
        faces();
        if (phase == GATHERS) {
            if (age == WARNS - 6) fight.pose(boss, "dazzlinggleam_flash", MegaFightAnims.RELEASE_SPECIAL);
            if (age == WARNS / 2) sound(light(), MegaFightSounds.charge(move, true), 0.8, 1.25);
            if (age >= WARNS) flash();
            return false;
        }
        if (age < FADES) return false;
        drop();
        return true;
    }

    private void flash() {
        Vec3 at = light();
        releases(move, at);
        sound(at, MegaFightSounds.BOSS_BIG_RELEASE, 0.8, 1.2);
        begins(FLASH, at, Vec3.ZERO, fight.wallRadius, FADES, 0, fight.floor(boss.entity.position()));
        strikes(boss.entity.position(), PARTNER, box -> true);
        for (Fighter f : fight.fighters.values()) {
            ServerPlayer p = open(f);
            if (p == null || away(p, at)) continue;
            on(BLINDS, p.getId(), p.position(), BLIND);
            fight.hurtTrainer(f, action, HURTS, boss.entity.position());
            if (fight.over) return;
        }
    }

    private static boolean away(ServerPlayer p, Vec3 light) {
        Vec3 look = Vec3.directionFromRotation(0, p.getYRot());
        Vec3 to = new Vec3(light.x - p.getX(), 0, light.z - p.getZ());
        return to.lengthSqr() > 0.25 && look.dot(to.normalize()) < Math.cos(Math.toRadians(AWAY));
    }
}
