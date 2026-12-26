package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;

/** Mega Scrafty's Detect, beside its attacks: the next few moves of anyone's Pokémon that would hit it miss, as it slips aside and back. */
final class DetectAct extends MindAct {
    static final int WATCHES = 1;
    static final int SLIPS = 2;
    static final int MANY = 3;
    static final int LASTS = 400;
    static final int SLIP = 13;
    private static final int AHEAD = 3;

    private final Set<MoveAction> slipped = new HashSet<>();
    private int left = MANY;
    private long until;

    DetectAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AROUND_USER);
        says(move);
        releases(move, boss.centre());
        fight.pose(boss, "detect", MegaFightAnims.STATUS);
        begins(WATCHES, boss.entity.position(), Vec3.ZERO, 0, LASTS, left, 0);
    }

    @Override
    boolean evades(Shot hit) {
        if (slipped.contains(hit.action)) return true;
        if (left <= 0) return false;
        slips(hit.action, hit.flies ? hit.velocity : boss.entity.position().subtract(hit.action.user.entity.position()));
        return true;
    }

    private void slips(MoveAction a, Vec3 way) {
        slipped.add(a);
        left--;
        until = fight.tick + SLIP;
        fight.pose(boss, left % 2 == 0 ? "sidestep_left" : "sidestep_right", -1);
        sound(boss.centre(), MegaFightSounds.DODGE, 0.6, 1.2);
        tell(SLIPS, boss.entity.position(), new Vec3(way.x, 0, way.z), boss.halfWidth() + 0.9, SLIP, left, left % 2 == 0 ? 1 : -1);
    }

    @Override
    boolean step() {
        age++;
        if (left > 0) {
            for (Shot s : fight.shots()) {
                if (!s.flies || s.spent || s.action.user.owner == null || s.action.turned() || slipped.contains(s.action)) continue;
                Vec3 to = s.pos.add(s.velocity.scale(AHEAD));
                if (boss.box().inflate(s.radius).clip(s.pos, to).isPresent()) {
                    slips(s.action, s.velocity);
                    if (left <= 0) break;
                }
            }
        }
        if (left > 0 && age < LASTS || fight.tick < until) return false;
        for (Shot s : fight.shots()) {
            if (!s.spent && slipped.contains(s.action) && age < LASTS + 60) return false;
        }
        drop();
        return true;
    }

    @Override
    void drop() {
        left = 0;
        slipped.clear();
        super.drop();
    }
}
