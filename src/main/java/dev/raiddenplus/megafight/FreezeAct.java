package dev.raiddenplus.megafight;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Mega Baxcalibur's Freeze-Dry. */
final class FreezeAct extends MindAct {
    static final int BREATHES = 1;
    static final int COLD = 2;
    static final int FROZEN = 3;
    static final int BREAKS = 4;
    static final int FOLLOWS = 18;
    static final int STAYS = 26;
    static final int HOLDS = 30;
    static final int ENDS = 18;
    static final double WIDE = 2.1;
    static final double FAR = 22;
    private static final double HURTS = 75;
    private static final double PARTNER = 1;

    private final Map<Fighter, ServerPlayer> held = new HashMap<>();
    private final @Nullable Fighter aim;
    private Vec3 way;

    FreezeAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.LINE);
        aim = target();
        way = towards(boss.entity.position(), aim == null ? null : fight.standing(aim));
        fight.bigStarted();
        says(move);
        charges(move);
        fight.pose(boss, "freezedry_breath", MegaFightAnims.STATUS);
        begins(BREATHES, mouth(), way, FAR, FOLLOWS + STAYS, 0, 0);
    }

    private Vec3 mouth() {
        return onFloor(boss.entity.position().add(way.scale(boss.halfWidth())));
    }

    @Override
    boolean step() {
        age++;
        Vec3 from = boss.entity.position();
        if (phase == BREATHES) {
            Vec3 at = aim == null ? null : fight.standing(aim);
            if (age <= FOLLOWS && at != null) {
                way = towards(from, at);
                if (age % 2 == 0) tell(BREATHES, mouth(), way, FAR, FOLLOWS + STAYS, 0, age);
            }
            boss.stand(from.add(way.scale(6)), 0.05, fight.tick);
            if (age >= FOLLOWS + STAYS) freezes();
            return false;
        }
        boss.stand(null, 0.05, fight.tick);
        if (age == HOLDS && !held.isEmpty()) {
            breaks();
            return false;
        }
        if (age < (held.isEmpty() ? ENDS : HOLDS + ENDS)) return false;
        drop();
        return true;
    }

    private boolean in(double x, double z, double half) {
        Vec3 m = mouth();
        return MindShape.frozen(x - m.x, z - m.z, way.x, way.z, FAR, half);
    }

    private void freezes() {
        fight.pose(boss, "freezedry_blast", MegaFightAnims.RELEASE_SPECIAL);
        releases(move, boss.centre());
        for (Fighter f : fight.fighters.values()) {
            ServerPlayer p = open(f);
            if (p == null || !in(p.getX(), p.getZ(), p.getBbWidth() / 2)) continue;
            f.ails.hold(TrainerAils.FROZEN, p, fight.tick, HOLDS);
            held.put(f, p);
            sound(p.position(), MegaFightSounds.impact(move, true), 0.8, 1.3);
            on(FROZEN, p.getId(), p.position(), HOLDS);
        }
        strikes(mouth(), PARTNER, box -> in(box.getCenter().x, box.getCenter().z, box.getXsize() / 2) && box.minY < mouth().y + 3);
        begins(COLD, mouth(), way, FAR, ENDS, 0, 0);
    }

    private void breaks() {
        for (Map.Entry<Fighter, ServerPlayer> each : Map.copyOf(held).entrySet()) {
            Fighter f = each.getKey();
            f.ails.end(TrainerAils.FROZEN, fight.tick);
            if (fight.standing(f) == null) continue;
            on(BREAKS, each.getValue().getId(), each.getValue().position(), ENDS);
            sound(each.getValue().position(), MegaFightSounds.impact(move, true), 1, 0.8);
            hurts(f, HURTS, boss.entity.position());
            if (fight.over) return;
        }
    }

    @Override
    List<MegaFightNet.Mark> marks() {
        return phase != BREATHES ? List.of() : lane(mouth(), way, FAR, WIDE, age - FOLLOWS, age < FOLLOWS ? 0 : STAYS);
    }

    @Override
    void drop() {
        held.keySet().forEach(f -> f.ails.end(TrainerAils.FROZEN, fight.tick));
        held.clear();
        super.drop();
    }
}
