package dev.raiddenplus.megafight;

/** The acts that cover the ground: floods, storms, spikes and smoke. */
final class ActsArea {
    private ActsArea() {
    }

    static void add() {
        BossActs.add("garchomp", turn("earthquake", (fight, move) -> new QuakeAct(fight, move)));
        BossActs.add("swampert", turn("rockslide", MuddyWaterAct::new));
        BossActs.add("abomasnow", turn("blizzard", BlizzardAct::new));
        BossActs.add("glalie", turn("iciclecrash", IcicleAct::new));
        BossActs.add("manectric", turn("discharge", DischargeAct::new));
        BossActs.add("meganium", turn("leafstorm", LeafStormAct::new));
        BossActs.add("emboar", turn("firespin", FireSpinAct::new));
        BossActs.add("dragalge", beside("toxicspikes", 240, 440, SpikesAct::toxic));
        BossActs.add("glimmora", beside("spikes", 240, 400, SpikesAct::sharp));
        BossActs.add("raichu", beside("thunder", 240, 440, ThunderAct::new));
        BossActs.add("charizard_y", beside("smokescreen", 300, 700, SmokeAct::new));
    }

    private static BossActs.Entry turn(String move, BossActs.Maker make) {
        return new BossActs.Entry(BossActs.When.TURN, move, MegaFight.BIG_FIRST, MegaFight.BIG_EVERY, make);
    }

    private static BossActs.Entry beside(String move, int first, int every, BossActs.Maker make) {
        return new BossActs.Entry(BossActs.When.BESIDE, move, first, every, make);
    }
}
