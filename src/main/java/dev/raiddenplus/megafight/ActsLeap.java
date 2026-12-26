package dev.raiddenplus.megafight;

/** The acts that are leaps, dashes and slams. */
final class ActsLeap {
    private static final int FIRST = 400;
    private static final int EVERY = 800;

    private ActsLeap() {
    }

    static void add() {
        BossActs.add("steelix", new BossActs.Entry(BossActs.When.TURN, "dig", FIRST, EVERY, DigAct::new));
        BossActs.add("skarmory",
                new BossActs.Entry(BossActs.When.TURN, "bravebird", FIRST, EVERY, (f, m) -> new CrossAct(f, m, CrossAct.BRAVE_BIRD)));
        BossActs.add("golurk", new BossActs.Entry(BossActs.When.TURN, "bodyslam", FIRST, EVERY, BodySlamAct::new));
        BossActs.add("sceptile", new BossActs.Entry(BossActs.When.TURN, "leafblade", FIRST, EVERY, LeafBladeAct::new));
        BossActs.add("golisopod", new BossActs.Entry(BossActs.When.OPENER, "firstimpression", 0, 0, FirstImpressionAct::new));
        BossActs.add("pinsir", new BossActs.Entry(BossActs.When.TURN, "closecombat", FIRST, EVERY, CloseCombatAct::new));
    }
}
