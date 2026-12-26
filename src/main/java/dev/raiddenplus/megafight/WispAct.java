package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Mega Delphox's Will-O-Wisp. */
final class WispAct extends MindAct {
    static final int AIMS = 1;
    static final int BURNS = 2;
    static final int MANY = 3;
    static final int FIRST = 34;
    static final int NEXT = 22;
    static final int SET = 15;
    static final double SPEED = 0.55;
    static final double WIDE = 0.65;
    static final double HIGH = 1.0;
    static final double FAR = 24;
    static final int BURNING = 200;
    static final int EACH = 20;
    static final double HURTS = 5;
    static final double LEAVES = 1;

    private final MindDrifts wisps;
    private int sent;
    private @Nullable Fighter aim;
    private Vec3 way = Vec3.ZERO;

    WispAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.FLYING);
        wisps = new MindDrifts(this, WIDE, HIGH, false, this::burns);
        says(move);
        aims();
    }

    private void aims() {
        aim = target();
        charges(move);
        fight.pose(boss, sent == 0 ? "willowisp_wave" : "willowisp_next", MegaFightAnims.STATUS);
        way = towards(boss.entity.position(), aim == null ? null : fight.standing(aim));
        begins(AIMS, boss.entity.position(), way, 0, aimed(), sent, 0);
    }

    private int aimed() {
        return sent == 0 ? FIRST : NEXT;
    }

    private boolean burns(Fighter f, Combatant pokemon) {
        f.ails.dot(TrainerAils.BURN, fight.tick, BURNING, HURTS, EACH, LEAVES);
        Vec3 at = fight.standing(f);
        sound(at, MegaFightSounds.impact(move, true), 1, 1);
        on(BURNS, fight.player(f).getId(), at, BURNING);
        return true;
    }

    @Override
    boolean step() {
        age++;
        wisps.tick();
        if (sent >= MANY) {
            faces();
            if (!wisps.none()) return false;
            drop();
            return true;
        }
        Vec3 at = aim == null ? null : fight.standing(aim);
        Vec3 from = boss.entity.position();
        if (at != null && age <= aimed() - SET) way = towards(from, at);
        boss.stand(from.add(way.scale(6)), 0.05, fight.tick);
        if (age < aimed()) return false;
        releases(move, boss.centre());
        wisps.send(from.add(way.scale(boss.halfWidth() + 0.3)), way, SPEED, 0, (int) Math.ceil(FAR / SPEED), 0,
                aim == null ? fight.fighters.values().iterator().next() : aim, false);
        sent++;
        if (sent < MANY) {
            aims();
        } else {
            age = 0;
        }
        return false;
    }

    @Override
    List<MegaFightNet.Mark> marks() {
        if (phase != AIMS || sent >= MANY) return List.of();
        Vec3 from = boss.entity.position().add(way.scale(boss.halfWidth()));
        int set = aimed() - SET;
        return lane(from, way, FAR, WIDE + 0.2, age - set, age < set ? 0 : SET);
    }

    @Override
    void drop() {
        wisps.clear();
        super.drop();
    }
}
