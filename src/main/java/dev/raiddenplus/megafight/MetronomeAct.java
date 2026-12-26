package dev.raiddenplus.megafight;

import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;

/** Mega Clefable's Metronome, which uses another boss's act. */
final class MetronomeAct extends BossAct {
    static final int WAGS = 1;
    private static final int WAGGING = 44;
    static final String MOVE = "metronome";

    private @Nullable BossAct other;
    private static @Nullable String last;

    MetronomeAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AROUND_USER);
        phase = WAGS;
        fight.pose(boss, MOVE, MegaFightAnims.STATUS);
        MegaFightSounds.play(fight.level, boss.centre(), MegaFightSounds.release(move, true), SoundSource.HOSTILE,
                MegaFightSounds.BOSS_VOLUME, 1f);
        fight.log(boss,
                Component.translatable("raid_den_plus.megafight.log.used", boss.pokemon.getDisplayName(false), MegaFight.moveName(move)),
                move);
        tell(WAGS, boss.entity.position(), Vec3.ZERO, boss.halfWidth(), WAGGING, 0, 0);
    }

    @Override
    boolean tick() {
        if (other != null) {
            if (!other.tick()) return false;
            other = null;
            return true;
        }
        age++;
        Fighter near = fight.pickFocus();
        boss.stand(near == null ? null : fight.standing(near), 0.05, fight.tick);
        if (age < WAGGING) return false;
        phase = 0;
        return turnsInto();
    }

    private boolean turnsInto() {
        Map<String, List<BossActs.Entry>> all = BossActs.others(MOVE);
        if (all.size() > 1 && last != null) all.remove(last);
        if (all.isEmpty()) return true;
        last = List.copyOf(all.keySet()).get(fight.random.nextInt(all.size()));
        BossActs.Entry e = all.get(last).get(fight.random.nextInt(all.get(last).size()));
        ZaMoves.Move which = BossActs.move(e);
        fight.log(boss, Component.translatable("raid_den_plus.megafight.log.metronome", MegaFight.moveName(which)), null);
        BossAct made = e.make().make(fight, which);
        if (e.when() == BossActs.When.BESIDE) {
            fight.leaves(made);
            return true;
        }
        other = made;
        return false;
    }

    @Override
    boolean away() {
        return other != null && other.away();
    }

    @Override
    double taken(Shot hit, Combatant by, double damage) {
        return other == null ? damage : other.taken(hit, by, damage);
    }

    @Override
    boolean unmoved() {
        return other != null && other.unmoved();
    }

    @Override
    List<MegaFightNet.Mark> marks() {
        return other == null ? List.of() : other.marks();
    }

    @Override
    void drop() {
        phase = 0;
        if (other != null) other.drop();
        other = null;
    }
}
