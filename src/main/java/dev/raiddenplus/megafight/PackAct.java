package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;

import java.util.Arrays;
import java.util.Objects;

final class PackAct extends BossAct {
    static final int GATHER = 1;
    static final int ROAR = 2;
    static final int PACK_SIZE = 3;
    private static final int GATHER_TICKS = 22;
    private static final int PACK_ARRIVES_TICK = 8;
    private static final int ROAR_TICKS = 34;

    private final String species;
    private final String[] moveIds;

    static BossActs.Maker maker(String species, String... moveIds) {
        return (fight, move) -> new PackAct(fight, move, species, moveIds);
    }

    private PackAct(MegaFight fight, ZaMoves.Move move, String species, String[] moveIds) {
        super(fight, move, MoveAction.Placement.AROUND_USER);
        this.species = species;
        this.moveIds = moveIds;
        fight.turns.onBigMoveStart();
        fight.packets.sendPose(boss, "roar", -1);
        beginPhase(GATHER, bossPos(), boss.halfWidth(), GATHER_TICKS);
    }

    @Override
    boolean step() {
        faceFocus(0.05);
        if (phase == GATHER && phaseTicks >= GATHER_TICKS) {
            logMove(move);
            fight.phases.bossRoar();
            beginPhase(ROAR, bossPos(), boss.halfWidth(), ROAR_TICKS);
        } else if (phase == ROAR && phaseTicks == PACK_ARRIVES_TICK) callPack();
        return phase == ROAR && phaseTicks >= ROAR_TICKS && finish();
    }

    private void callPack() {
        ZaMoves.Move[] moves = Arrays.stream(moveIds).map(ZaMoves::get).filter(Objects::nonNull).toArray(ZaMoves.Move[]::new);
        int missing = PACK_SIZE - fight.helpers.countPack();
        for (int i = 0; i < missing; i++) {
            Vec3 direction = BeamAct.rotate(boss.forward(), 180 + (i - (missing - 1) / 2.0) * 70);
            if (!fight.helpers.addToPack(species, fight.arena.keepInArena(bossPos().add(direction.scale(boss.halfWidth() + 2.5)),
                    1), moves)) {
                return;
            }
        }
    }

    @Override void cleanUp() { enterPhase(OFF); }
}
