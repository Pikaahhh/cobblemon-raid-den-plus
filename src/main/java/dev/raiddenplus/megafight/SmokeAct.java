package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;

/** Mega Charizard Y's Smokescreen, beside its attacks. */
final class SmokeAct extends GuardAct {
    static final int BREATHES = 1;
    static final int LIES = 2;
    static final int CLEARS = 3;
    static final int BREATH = 16;
    static final int LASTS = 320;
    static final int GOES = 30;
    static final double SPREADS = 0.9;

    SmokeAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AROUND_USER);
        phase = BREATHES;
        charges(move);
        poses("smokescreen", MegaActs.FIRED, 20, BREATH);
        shows(BREATH);
    }

    private void shows(int ticks) {
        Vec3 way = new Vec3(boss.forward().x, 0, boss.forward().z).normalize();
        tell(phase, onFloor(boss.entity.position()), way, fight.wallRadius, ticks, 0, SPREADS);
    }

    @Override
    boolean hides() {
        return phase == LIES;
    }

    @Override
    boolean step() {
        age++;
        switch (phase) {
            case BREATHES -> {
                if (age < BREATH) return false;
                phase = LIES;
                age = 0;
                says(move);
                releases(move, boss.centre());
                struck("smokescreen", MegaFightAnims.RELEASE_SPECIAL);
                shows(LASTS);
            }
            case LIES -> {
                if (age < LASTS) return false;
                phase = CLEARS;
                age = 0;
                shows(GOES);
            }
            default -> {
                if (age < GOES) return false;
                drop();
                return true;
            }
        }
        return false;
    }
}
