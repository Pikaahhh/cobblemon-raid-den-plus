package dev.raiddenplus.megafight;

import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.*;

final class MetronomeAct extends BossAct {
    static final int WAG_PHASE = 1;
    private static final int WAG_TICKS = 44;
    static final String MOVE_ID = "metronome";

    private static final Map<MegaFight, String> LAST_MOVES = new WeakHashMap<>(); // Otherwise finished fights would never go away
    @Nullable BossAct otherAct;

    MetronomeAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AROUND_USER);
        fight.packets.sendPose(boss, MOVE_ID, MegaFightAnims.STATUS);
        playReleaseSound(move);
        logMove(move);
        beginPhase(WAG_PHASE, bossPos(), boss.halfWidth(), WAG_TICKS);
    }

    @Override
    boolean tick() {
        if (otherAct != null) {
            if (!otherAct.tick()) return false;
            otherAct = null;
            return true;
        }
        phaseTicks++;
        faceFocus(0.05);
        if (phaseTicks < WAG_TICKS) return false;
        phase = OFF;
        return startOtherAct();
    }

    private boolean startOtherAct() {
        Map<String, List<BossActs.Entry>> entriesByMove = BossActs.getActsExcept(MOVE_ID);
        if (entriesByMove.size() > 1 && LAST_MOVES.containsKey(fight)) entriesByMove.remove(LAST_MOVES.get(fight));
        if (entriesByMove.isEmpty()) return true;
        String pickedMove = List.copyOf(entriesByMove.keySet()).get(fight.random.nextInt(entriesByMove.size()));
        LAST_MOVES.put(fight, pickedMove);
        BossActs.Entry entry = entriesByMove.get(pickedMove).get(fight.random.nextInt(entriesByMove.get(pickedMove).size()));
        ZaMoves.Move bossMove = BossActs.getMove(entry);
        fight.log(boss, Component.translatable("raid_den_plus.megafight.log.metronome", FightMoves.getMoveName(bossMove)), null);
        BossAct newAct = entry.maker().create(fight, bossMove);
        if (entry.when() == BossActs.When.BESIDE) {
            fight.sideActs.add(newAct);
            return true;
        }
        otherAct = newAct;
        return false;
    }

    @Override boolean isAway() { return otherAct != null && otherAct.isAway(); }
    @Override boolean isImmovable() { return otherAct != null && otherAct.isImmovable(); }
    @Override double changeDamageTaken(Shot hit, Combatant by, double damage) {
        if (otherAct == null) return damage;
        return otherAct.changeDamageTaken(hit, by, damage);
    }

    @Override List<MegaFightNet.Mark> getMarks() {
        if (otherAct == null) return List.of();
        return otherAct.getMarks();
    }

    @Override
    void cleanUp() {
        phase = OFF;
        if (otherAct != null) otherAct.cleanUp();
        otherAct = null;
    }
}
