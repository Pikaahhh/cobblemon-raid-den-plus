package dev.raiddenplus.megafight;

/** The acts that are charges, feints and blows from above. */
final class ActsDash {
    private ActsDash() {
    }

    static void add() {
        turn("feraligatr", "aquajet", (f, m) -> new CrossAct(f, m, CrossAct.AQUA_JET));
        turn("sharpedo", "takedown", (f, m) -> new CrossAct(f, m, CrossAct.TAKE_DOWN));
        turn("excadrill", "drillrun", (f, m) -> new CrossAct(f, m, CrossAct.DRILL_RUN));
        turn("charizard_x", "flareblitz", FlareBlitzAct::new);
        turn("kangaskhan", "fakeout", FakeOutAct::new);
        turn("metagross", "meteormash", (f, m) -> new PounceAct(f, m, PounceAct.METEOR_MASH));
        turn("gallade", "psychocut", (f, m) -> new PounceAct(f, m, PounceAct.PSYCHO_CUT));
        turn("scizor", "bulletpunch", (f, m) -> new PounceAct(f, m, PounceAct.BULLET_PUNCH));
        turn("crabominable", "crabhammer", CrabhammerAct::new);
    }

    private static void turn(String species, String move, BossActs.Maker make) {
        BossActs.add(species, new BossActs.Entry(BossActs.When.TURN, move, MegaFight.BIG_FIRST, MegaFight.BIG_EVERY, make));
    }
}
