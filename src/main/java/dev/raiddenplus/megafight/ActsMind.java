package dev.raiddenplus.megafight;

/** The acts that work on a trainer or on the boss itself. */
final class ActsMind {
    private ActsMind() {
    }

    static void add() {
        BossActs.add("falinks", beside("bulkup", 300, 500, (f, m) -> new RaiseAct(f, m, RaiseAct.Kind.FALINKS)));
        BossActs.add("heracross", beside("bulkup", 300, 500, (f, m) -> new RaiseAct(f, m, RaiseAct.Kind.BULK_UP)));
        BossActs.add("medicham", beside("calmmind", 300, 500, (f, m) -> new RaiseAct(f, m, RaiseAct.Kind.CALM_MIND)));
        BossActs.add("scrafty", beside("detect", 300, 500, DetectAct::new));
        BossActs.add("alakazam", beside("teleport", 300, 600, TeleportAct::new));
        BossActs.add("audino", beside("wish", 400, 0, WishAct::new));
        BossActs.add("lopunny", beside("charm", 300, 700, CharmAct::new));
        BossActs.add("eelektross", beside("confuseray", 300, 560, ConfuseAct::new));
        BossActs.add("malamar", turn("hypnosis", GazeAct::new));
        BossActs.add("delphox", turn("willowisp", WispAct::new));
        BossActs.add("gardevoir", turn("dazzlinggleam", GleamAct::new));
        BossActs.add("mewtwo", turn("psychic", LiftAct::new));
        BossActs.add("baxcalibur", turn("freezedry", FreezeAct::new));
    }

    private static BossActs.Entry beside(String move, int first, int every, BossActs.Maker make) {
        return new BossActs.Entry(BossActs.When.BESIDE, move, first, every, make);
    }

    private static BossActs.Entry turn(String move, BossActs.Maker make) {
        return new BossActs.Entry(BossActs.When.TURN, move, MegaFight.BIG_FIRST, MegaFight.BIG_EVERY, make);
    }
}
