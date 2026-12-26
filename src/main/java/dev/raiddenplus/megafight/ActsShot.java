package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;

/** The acts that are things thrown, fired or left flying about. */
final class ActsShot {
    private static final int CURSE = 900;
    private static final int TWISTER = 500;
    private static final int TWISTER_EVERY = 700;

    private ActsShot() {
    }

    static void add() {
        BossActs.add("gengar", new BossActs.Entry(BossActs.When.OPENER, "curse", CURSE, 0, CurseAct::new));
        BossActs.add("greninja", turn("watershuriken", ShurikenAct::new).forItAlone());
        BossActs.add("pidgeot", new BossActs.Entry(BossActs.When.BESIDE, "twister", TWISTER, TWISTER_EVERY, TwisterAct::new));
        BossActs.add("salamence", turn("hyperbeam", HyperBeamAct::new));
        BossActs.add("latios", turn("lusterpurge", LusterAct.maker(4, 36, 0.5)));
        BossActs.add("latias", turn("lusterpurge", LusterAct.maker(5, 40, 0.42)));
        BossActs.add("aerodactyl", turn("rockblast", RockBlastAct::new));
    }

    private static BossActs.Entry turn(String move, BossActs.Maker make) {
        return new BossActs.Entry(BossActs.When.TURN, move, MegaFight.BIG_FIRST, MegaFight.BIG_EVERY, make);
    }

    static void down(MegaFight fight, Combatant boss) {
        boss.aloft = false;
        boss.gone = false;
        Vec3 at = boss.entity.position();
        Vec3 in = fight.inside(at, boss.halfWidth());
        if (!boss.alive() || Math.hypot(in.x - at.x, in.z - at.z) > 0.5) fight.stepTo(boss, in);
        boss.aloft = false;
    }
}
