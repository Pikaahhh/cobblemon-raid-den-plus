package dev.raiddenplus.megafight;

import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;
import java.util.Objects;

/** Mega Houndoom's and Mega Pyroar's Roar. */
final class PackAct extends BossAct {
    static final int GATHER = 1;
    static final int ROAR = 2;
    static final int MANY = 3;
    private static final int GATHERS = 22;
    private static final int COMES = 8;
    private static final int ROARS = 34;
    private final String kind;
    private final String[] knows;

    static BossActs.Maker maker(String kind, String... knows) {
        return (fight, move) -> new PackAct(fight, move, kind, knows);
    }

    private PackAct(MegaFight fight, ZaMoves.Move move, String kind, String[] knows) {
        super(fight, move, MoveAction.Placement.AROUND_USER);
        this.kind = kind;
        this.knows = knows;
        phase = GATHER;
        fight.bigStarted();
        fight.pose(boss, "roar", -1);
        tell(GATHER, boss.entity.position(), Vec3.ZERO, boss.halfWidth(), GATHERS, 0, 0);
    }

    @Override
    boolean tick() {
        age++;
        Fighter near = fight.pickFocus();
        boss.stand(near == null ? null : fight.standing(near), 0.05, fight.tick);
        if (phase == GATHER && age >= GATHERS) {
            phase = ROAR;
            age = 0;
            fight.log(boss, Component.translatable("raid_den_plus.megafight.log.used", boss.pokemon.getDisplayName(false),
                    MegaFight.moveName(move)), move);
            fight.bossRoars();
            tell(ROAR, boss.entity.position(), Vec3.ZERO, boss.halfWidth(), ROARS, 0, 0);
        } else if (phase == ROAR && age == COMES) {
            call();
        }
        if (phase != ROAR || age < ROARS) return false;
        drop();
        return true;
    }

    private void call() {
        ZaMoves.Move[] moves = Arrays.stream(knows).map(ZaMoves::get).filter(Objects::nonNull).toArray(ZaMoves.Move[]::new);
        int missing = MANY - fight.helpers.pack();
        for (int i = 0; i < missing; i++) {
            Vec3 way = BeamAct.turned(boss.forward(), 180 + (i - (missing - 1) / 2.0) * 70);
            if (!fight.helpers.pack(kind, fight.inside(boss.entity.position().add(way.scale(boss.halfWidth() + 2.5)), 1), moves)) return;
        }
    }

    @Override
    void drop() {
        phase = 0;
        age = 0;
    }
}
