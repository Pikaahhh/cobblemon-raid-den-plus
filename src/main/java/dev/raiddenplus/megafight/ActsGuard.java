package dev.raiddenplus.megafight;

/** The acts that are shields, walls and closed off ground. */
final class ActsGuard {
    private ActsGuard() {
    }

    static void add() {
        BossActs.add("lucario", turn("aurasphere", MegaFight.BIG_EVERY, CounterAct::new));
        BossActs.add("sableye", turn("protect", MegaFight.BIG_EVERY, ProtectAct::new));
        BossActs.add("aggron", turn("earthquake", MegaFight.BIG_EVERY, (fight, move) -> new QuakeAct(fight, move)));
        BossActs.add("diancie", turn("rocktomb", 600, TombAct::new));
        BossActs.add("chandelure", turn("overheat", MegaFight.BIG_EVERY, FireAct::new));
        BossActs.add("chesnaught", new BossActs.Entry(BossActs.When.BESIDE, "leechseed", 200, 260, SeedAct::new));
        BossActs.add("drampa", new BossActs.Entry(BossActs.When.BESIDE, "icywind", 240, 440, WindAct::new));
    }

    private static BossActs.Entry turn(String move, int every, BossActs.Maker make) {
        return new BossActs.Entry(BossActs.When.TURN, move, MegaFight.BIG_FIRST, every, make);
    }
}
