package dev.raiddenplus.megafight;

/** The acts that are beams, streams and blasts over the arena's floor, and those that call on others: a pack, or another boss's act. */
final class ActsBeam {
    private ActsBeam() {
    }

    static void add() {
        turn("scovillain", "flamethrower", HeadsAct::new);
        turn("blastoise", "hydropump", HydroAct::new);
        turn("gyarados", "hyperbeam", HyperBeamAct::new);
        turn("houndoom", "roar", PackAct.maker("houndour", "ember", "bite", "firefang"));
        turn("pyroar", "roar", PackAct.maker("litleo", "ember", "headbutt", "firefang"));
        turn("blaziken", "fireblast", FireShapeAct::new);
        turn("chimecho", "boomburst", BoomAct::new);
        turn("scolipede", "pinmissile", PinsAct::new);
        turn("clefable", MetronomeAct.MOVE, MetronomeAct::new);
    }

    private static void turn(String species, String move, BossActs.Maker make) {
        BossActs.add(species, new BossActs.Entry(BossActs.When.TURN, move, MegaFight.BIG_FIRST, MegaFight.BIG_EVERY, make));
    }
}
