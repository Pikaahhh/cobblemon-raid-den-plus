package dev.raiddenplus.megafight;

import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/** Mega Gengar's Curse, once in a fight. */
final class CurseAct extends BossAct {
    static final int GATHER = 1;
    static final int LAND = 2;
    static final int ON = 3;
    private static final int CHARGE = 40;
    private static final int AFTER = 24;
    private static final double PAYS = 0.2;
    private static final double LEAVES = 0.5;

    CurseAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AROUND_USER);
        phase = GATHER;
        fight.bossRoars();
        fight.pose(boss, "curse_gather", -1);
        MegaFightSounds.play(fight.level, boss.centre(), MegaFightSounds.charge(move, true), SoundSource.HOSTILE,
                MegaFightSounds.BOSS_VOLUME, 1f);
        tell(GATHER, boss.entity.position(), Vec3.ZERO, boss.halfWidth(), CHARGE, 0, 0);
    }

    @Override
    boolean tick() {
        age++;
        Fighter near = fight.pickFocus();
        boss.stand(near == null ? null : fight.standing(near), 0.05, fight.tick);
        if (phase == GATHER && age >= CHARGE) {
            phase = LAND;
            age = 0;
            land();
        }
        if (phase != LAND || age < AFTER) return false;
        drop();
        return true;
    }

    private void land() {
        fight.log(boss,
                Component.translatable("raid_den_plus.megafight.log.used", boss.pokemon.getDisplayName(false), fight.moveName(move)), move);
        MegaFightSounds.play(fight.level, boss.centre(), MegaFightSounds.release(move, true), SoundSource.HOSTILE,
                MegaFightSounds.BOSS_VOLUME, 1f);
        tell(LAND, boss.entity.position(), Vec3.ZERO, boss.halfWidth(), AFTER, 0, 0);
        fight.bossPays(PAYS);
        fight.pose(boss, "curse_nail", MegaFightAnims.FLINCH);
        for (Fighter f : fight.fighters.values()) {
            fight.capTrainer(f, LEAVES);
            Vec3 at = fight.standing(f);
            if (at == null) continue;
            MegaFightSounds.play(fight.level, at, MegaFightSounds.impact(move, true), SoundSource.HOSTILE, MegaFightSounds.HIT_VOLUME, 1f);
            tell(ON, at, Vec3.ZERO, 1, AFTER, 0, fight.player(f).getId());
        }
        fight.log(boss, Component.translatable("raid_den_plus.megafight.log.curse", boss.pokemon.getDisplayName(false)), null);
    }

    @Override
    void drop() {
        phase = 0;
        age = 0;
    }
}
