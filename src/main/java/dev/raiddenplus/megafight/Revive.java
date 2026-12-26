package dev.raiddenplus.megafight;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Reviving a beaten trainer by standing near them. */
final class Revive {
    static final double RADIUS = 3.5;
    static final double SHARE = 0.5;
    static final int TICKS = 100;
    static final int SAFE = 60;
    private static final double HIGH = 3;

    private Revive() {
    }

    static void tick(MegaFight fight) {
        for (Fighter f : fight.fighters.values()) {
            ServerPlayer p = f.fallen ? fight.player(f) : null;
            if (p == null || !fight.canRise(f, p)) {
                f.risen = 0;
                f.helped = false;
                continue;
            }
            f.helped = false;
            for (Fighter other : fight.fighters.values()) {
                ServerPlayer o = other == f || !MegaFight.open(other) ? null : fight.player(other);
                if (o != null && near(p.position(), o.position())) f.helped = true;
            }
            f.risen = Math.clamp(f.risen + (f.helped ? 1 : -1), 0, TICKS);
            if (f.risen >= TICKS) fight.rise(f, p);
        }
    }

    private static boolean near(Vec3 down, Vec3 other) {
        return Math.hypot(down.x - other.x, down.z - other.z) <= RADIUS && Math.abs(down.y - other.y) <= HIGH;
    }

    static void marks(MegaFight fight, List<MegaFightNet.Mark> out) {
        boolean anyone = false;
        for (Fighter f : fight.fighters.values()) {
            anyone |= MegaFight.open(f);
        }
        if (anyone) {
            for (Fighter f : fight.fighters.values()) {
                ServerPlayer p = f.fallen ? fight.player(f) : null;
                if (p == null || !fight.canRise(f, p)) continue;
                Vec3 at = p.position();
                out.add(new MegaFightNet.Mark(-1 - p.getId(), MegaFightNet.MARK_REVIVE, (float) at.x, (float) fight.floor(at), (float) at.z,
                        (float) RADIUS, f.helped ? 1 : 0, 0, 0, f.risen, TICKS));
            }
        }
    }
}
