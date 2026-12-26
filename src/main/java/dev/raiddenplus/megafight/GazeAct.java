package dev.raiddenplus.megafight;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Mega Malamar's Hypnosis. */
final class GazeAct extends MindAct {
    static final int LOOKS = 1;
    static final int COMMANDS = 2;
    static final int HELD = 3;
    static final int BALKS = 4;
    static final int MISSED = 5;
    static final int FOLLOWS = 22;
    static final int STAYS = 28;
    static final int CONTROLS = 100;
    static final int PICKS = 18;
    static final int FIRST = 10;
    static final int ENDS = 14;
    static final double FAR = 14;
    static final double SIDE = 18;
    static final double WORKS = 0.25;
    static final int MOST = 2;

    private static final class Under {
        final Fighter who;
        int used;

        Under(Fighter who) {
            this.who = who;
        }
    }

    private final List<Under> under = new ArrayList<>();
    private final @Nullable Fighter aim;
    private Vec3 way;

    GazeAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.IN_FRONT);
        aim = target();
        way = towards(boss.entity.position(), aim == null ? null : fight.standing(aim));
        fight.bigStarted();
        says(move);
        charges(move);
        fight.pose(boss, "hypnosis_gaze", MegaFightAnims.STATUS);
        shows();
    }

    private void shows() {
        phase = LOOKS;
        tell(LOOKS, onFloor(boss.entity.position()), way, FAR, FOLLOWS + STAYS, age >= FOLLOWS ? 1 : 0, age);
    }

    @Override
    boolean step() {
        age++;
        Vec3 from = boss.entity.position();
        switch (phase) {
            case LOOKS -> {
                Vec3 at = aim == null ? null : fight.standing(aim);
                if (age <= FOLLOWS && at != null) way = towards(from, at);
                boss.stand(from.add(way.scale(6)), 0.05, fight.tick);
                if (age <= FOLLOWS && age % 2 == 0) shows();
                if (age >= FOLLOWS + STAYS) takes();
            }
            case COMMANDS -> {
                boss.stand(null, 0.05, fight.tick);
                under.removeIf(u -> fight.standing(u.who) == null);
                if (age >= FIRST && (age - FIRST) % PICKS == 0 && age < CONTROLS) {
                    for (Under u : under) {
                        commands(u);
                    }
                }
                if (age < CONTROLS && !under.isEmpty()) return false;
                drop();
                return true;
            }
            default -> {
                boss.stand(null, 0.05, fight.tick);
                if (age < ENDS) return false;
                drop();
                return true;
            }
        }
        return false;
    }

    private void takes() {
        Vec3 from = boss.entity.position();
        releases(move, boss.centre());
        for (Fighter f : fight.fighters.values()) {
            ServerPlayer p = open(f);
            if (p == null || !MindShape.gazed(p.getX() - from.x, p.getZ() - from.z, way.x, way.z)) continue;
            f.ails.control(fight.tick, CONTROLS);
            under.add(new Under(f));
            sound(p.position(), MegaFightSounds.impact(move, true), 1, 1);
            on(HELD, p.getId(), p.position(), CONTROLS);
        }
        if (!under.isEmpty()) fight.pose(boss, "hypnosis_command", MegaFightAnims.STATUS);
        begins(under.isEmpty() ? MISSED : COMMANDS, onFloor(from), way, FAR, under.isEmpty() ? ENDS : CONTROLS, 0, 0);
    }

    private void commands(Under u) {
        Combatant c = u.who.active();
        if (u.used >= MOST || c == null || c.action != null) return;
        if (fight.random.nextDouble() < WORKS) {
            if (fight.turnOn(u.who)) u.used++;
            return;
        }
        on(BALKS, c.entity.getId(), c.centre(), 14);
    }

    @Override
    void drop() {
        boolean over = phase == COMMANDS && age >= CONTROLS;
        for (Under u : under) {
            u.who.ails.end(TrainerAils.CONTROLLED, fight.tick);
            if (!over) fight.turnBack(u.who);
        }
        under.clear();
        super.drop();
    }
}
