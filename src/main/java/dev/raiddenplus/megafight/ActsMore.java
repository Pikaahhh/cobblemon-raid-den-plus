package dev.raiddenplus.megafight;

import java.util.List;
import java.util.Map;

/** The acts that Megas without a fight in Legends Z-A share with other bosses. */
final class ActsMore {
    private static final Map<String, String> WHOSE = Map.ofEntries(Map.entry("aquajet", "feraligatr"), Map.entry("aurasphere", "lucario"),
            Map.entry("blizzard", "abomasnow"), Map.entry("bodyslam", "golurk"), Map.entry("bravebird", "skarmory"),
            Map.entry("bulkup", "heracross"), Map.entry("bulletpunch", "scizor"), Map.entry("charm", "lopunny"),
            Map.entry("closecombat", "pinsir"), Map.entry("confuseray", "eelektross"), Map.entry("dazzlinggleam", "gardevoir"),
            Map.entry("dig", "steelix"), Map.entry("discharge", "manectric"), Map.entry("earthquake", "aggron"),
            Map.entry("fakeout", "kangaskhan"), Map.entry("firespin", "emboar"), Map.entry("firstimpression", "golisopod"),
            Map.entry("flareblitz", "charizard_x"), Map.entry("freezedry", "baxcalibur"), Map.entry("hydropump", "blastoise"),
            Map.entry("hypnosis", "malamar"), Map.entry("iciclecrash", "glalie"), Map.entry("leafblade", "sceptile"),
            Map.entry("leafstorm", "meganium"), Map.entry("leechseed", "chesnaught"), Map.entry("overheat", "chandelure"),
            Map.entry("pinmissile", "scolipede"), Map.entry("psychic", "mewtwo"), Map.entry("psychocut", "gallade"),
            Map.entry("rockblast", "aerodactyl"), Map.entry("rocktomb", "diancie"), Map.entry("smokescreen", "charizard_y"),
            Map.entry("spikes", "glimmora"), Map.entry("teleport", "alakazam"), Map.entry("thunder", "raichu"),
            Map.entry("toxicspikes", "dragalge"), Map.entry("twister", "pidgeot"), Map.entry("willowisp", "delphox"),
            Map.entry("wish", "audino"));
    private static final int LATER = 200;

    private ActsMore() {
    }

    static void add() {
        for (String both : new String[]{"mewtwo", "raichu"}) {
            for (String form : new String[]{"_x", "_y"}) {
                for (BossActs.Entry e : BossActs.has(both)) {
                    BossActs.add(both + form, e);
                }
            }
        }
        more("lucario", "closecombat", "bulletpunch");
        more("sableye", "shadowsneak", "willowisp");
        more("aggron", "stoneedge", "ironhead");
        more("garchomp", "dragonrush", "dig");
        more("diancie", "dazzlinggleam", "moonblast");
        more("chesnaught", "bodyslam", "spikes");
        more("chandelure", "willowisp", "confuseray");
        more("drampa", "hurricane", "hypervoice");
        more("swampert", "earthquake", "hydropump");
        more("abomasnow", "leafstorm", "leechseed");
        more("glalie", "freezedry", "spikes");
        more("feraligatr", "hydropump", "outrage");
        more("sharpedo", "aquajet", "crunch");
        more("skarmory", "spikes", "ironhead");
        more("excadrill", "dig", "rockslide");
        more("charizard_x", "dragonrush", "outrage");
        more("charizard_y", "overheat", "solarbeam");
        more("golisopod", "aquajet", "spikes");
        more("kangaskhan", "doubleedge", "outrage");
        more("pinsir", "bulkup", "stoneedge");
        more("steelix", "rocktomb", "sandtomb");
        more("golurk", "earthquake", "phantomforce");
        more("sceptile", "leafstorm", "dragonpulse");
        more("metagross", "bulletpunch", "psychic");
        more("gallade", "leafblade", "closecombat");
        more("scizor", "swordsdance", "dualwingbeat");
        more("crabominable", "closecombat", "blizzard");
        more("blastoise", "whirlpool", "flashcannon");
        more("gyarados", "twister", "waterfall");
        more("salamence", "fly", "dragonrush");
        more("scovillain", "overheat", "leechseed");
        more("blaziken", "flareblitz", "closecombat");
        more("chimecho", "psychic", "wish");
        more("scolipede", "toxicspikes", "poisonjab");
        more("greninja", "smokescreen", "shadowsneak");
        more("aerodactyl", "fly", "stoneedge");
        more("latios", "dracometeor", "psychic");
        more("latias", "charm", "wish");
        more("dragalge", "sludgewave", "dracometeor");
        more("glimmora", "earthpower", "meteorbeam");
        more("manectric", "thunder", "overheat");
        more("raichu_x", "wildcharge", "electroweb");
        more("raichu_y", "discharge", "focusblast");
        more("meganium", "solarbeam", "leechseed");
        more("pidgeot", "hurricane", "bravebird");
        more("emboar", "flareblitz", "bodyslam");
        more("houndoom", "darkpulse", "firespin");
        more("pyroar", "hypervoice", "overheat");
        more("falinks", "firstimpression", "closecombat");
        more("heracross", "pinmissile", "rockblast");
        more("medicham", "psychocut", "dynamicpunch");
        more("scrafty", "fakeout", "poweruppunch");
        more("alakazam", "psychic", "futuresight");
        more("audino", "dazzlinggleam", "hypervoice");
        more("clefable", "moonblast", "charm");
        more("gengar", "phantomforce", "hypnosis");
        more("lopunny", "fakeout", "bounce");
        more("eelektross", "discharge", "wildcharge");
        more("malamar", "psychocut", "reflect");
        more("delphox", "firespin", "futuresight");
        more("gardevoir", "teleport", "hypervoice");
        more("mewtwo_x", "bulkup", "psychocut");
        more("mewtwo_y", "aurasphere", "teleport");
        more("baxcalibur", "iciclecrash", "dragonrush");
        more("floette", "moonblast", "wish");
    }

    private static void more(String species, String... moves) {
        for (String move : moves) {
            BossActs.add(species, entry(move, BossActs.has(species)));
        }
    }

    private static BossActs.Entry entry(String move, List<BossActs.Entry> has) {
        if (StageAct.has(move)) return turn(move, (fight, m) -> new StageAct(fight, m, move));
        BossActs.Entry act = BossActs.has(WHOSE.get(move)).stream().filter(e -> e.move().equals(move)).findFirst().orElseThrow();
        if (act.when() != BossActs.When.BESIDE) return turn(move, act.make());
        long beside = has.stream().filter(e -> e.when() == BossActs.When.BESIDE).count();
        return new BossActs.Entry(BossActs.When.BESIDE, move, act.first() + (int) beside * LATER, act.every(), act.make());
    }

    static BossActs.Entry shared(BossActs.Entry act) {
        return act.when() == BossActs.When.BESIDE ? act : turn(act.move(), act.make());
    }

    static BossActs.Entry turn(String move, BossActs.Maker make) {
        return new BossActs.Entry(BossActs.When.TURN, move, MegaFight.BIG_FIRST, MegaFight.BIG_EVERY, make);
    }
}
