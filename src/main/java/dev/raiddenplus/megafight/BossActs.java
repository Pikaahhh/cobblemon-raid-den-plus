package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.pokemon.Pokemon;
import dev.raiddenplus.megaden.UnsetMegas;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.stream.Collectors;

final class BossActs {
    enum When { OPENER, TURN, BESIDE }

    interface Maker {
        BossAct create(MegaFight fight, ZaMoves.Move move);
    }

    record Entry(When when, String move, int firstTick, int repeatTicks, Maker maker, boolean isExclusive) {
        Entry(When when, String move, int firstTick, int repeatTicks, Maker maker) {
            this(when, move, firstTick, repeatTicks, maker, false);
        }

        boolean isOrdinaryMove() { return when == When.TURN && firstTick == 0 && repeatTicks == 0; }
    }

    private static final Map<String, List<Entry>> ACTS_BY_MEGA = new HashMap<>();
    private static final Map<String, Entry> ACTS_BY_MOVE = new HashMap<>(); // These are for other Megas and the last one added wins
    // Extra moves for each Mega on top of its own special attacks. They use another Mega's attack or a plain one from StageAct
    private static final String EXTRA_MOVES = """
            lucario closecombat bulletpunch, sableye shadowsneak willowisp, aggron stoneedge ironhead, garchomp dragonrush dig,
            diancie dazzlinggleam moonblast, chesnaught bodyslam spikes, chandelure willowisp confuseray, drampa hurricane hypervoice,
            swampert earthquake hydropump, abomasnow leafstorm leechseed, glalie freezedry spikes, feraligatr hydropump outrage,
            sharpedo aquajet crunch, skarmory spikes ironhead, excadrill dig rockslide, charizard_x dragonrush outrage,
            charizard_y overheat solarbeam, golisopod aquajet spikes, kangaskhan doubleedge outrage, pinsir bulkup stoneedge,
            steelix rocktomb sandtomb, golurk earthquake phantomforce, sceptile leafstorm dragonpulse, metagross bulletpunch psychic,
            gallade leafblade closecombat, scizor swordsdance dualwingbeat, crabominable closecombat blizzard,
            blastoise whirlpool flashcannon, gyarados twister waterfall, salamence fly dragonrush, scovillain overheat leechseed,
            blaziken flareblitz closecombat, chimecho psychic wish, scolipede toxicspikes poisonjab, greninja smokescreen shadowsneak,
            aerodactyl fly stoneedge, latios dracometeor psychic, latias charm wish, dragalge sludgewave dracometeor,
            glimmora earthpower meteorbeam, manectric thunder overheat, raichu_x wildcharge electroweb, raichu_y discharge focusblast,
            meganium solarbeam leechseed, pidgeot hurricane bravebird, emboar flareblitz bodyslam, houndoom darkpulse firespin,
            pyroar hypervoice overheat, falinks firstimpression closecombat, heracross pinmissile rockblast,
            medicham psychocut dynamicpunch, scrafty fakeout poweruppunch, alakazam psychic futuresight, audino dazzlinggleam hypervoice,
            clefable moonblast charm, gengar phantomforce hypnosis, lopunny fakeout bounce, eelektross discharge wildcharge,
            malamar psychocut reflect, delphox firespin futuresight, gardevoir teleport hypervoice, mewtwo_x bulkup psychocut,
            mewtwo_y aurasphere teleport, baxcalibur iciclecrash dragonrush, floette moonblast wish""";

    static {
        addAct("floette", new Entry(When.TURN, "lightofruin", MegaFight.FIRST_BIG_MOVE_TICKS, MegaFight.BIG_MOVE_INTERVAL,
                RuinBeam::new, true));
        addTurnAct("lucario", "aurasphere", CounterAct::new);
        addTurnAct("sableye", "protect", ProtectAct::new);
        addTurnAct("aggron", "earthquake", QuakeAct::new);
        addTurnAct("diancie", "rocktomb", MegaFight.FIRST_BIG_MOVE_TICKS, 600, RockTombAct::new);
        addTurnAct("chandelure", "overheat", OverheatAct::new);
        addBesideAct("chesnaught", "leechseed", 200, 260, SeedAct::new);
        addBesideAct("drampa", "icywind", 240, 440, IcyWindAct::new);
        addTurnAct("steelix", "dig", 400, 800, DigAct::new);
        addTurnAct("skarmory", "bravebird", 400, 800, (fight, move) -> new CrossAct(fight, move, CrossAct.BRAVE_BIRD));
        addTurnAct("golurk", "bodyslam", 400, 800, BodySlamAct::new);
        addTurnAct("sceptile", "leafblade", 400, 800, LeafBladeAct::new);
        addAct("golisopod", new Entry(When.OPENER, "firstimpression", 0, 0, FirstImpressionAct::new));
        addTurnAct("pinsir", "closecombat", 400, 800, CloseCombatAct::new);
        addTurnAct("feraligatr", "aquajet", (fight, move) -> new CrossAct(fight, move, CrossAct.AQUA_JET));
        addTurnAct("sharpedo", "takedown", (fight, move) -> new CrossAct(fight, move, CrossAct.TAKE_DOWN));
        addTurnAct("excadrill", "drillrun", (fight, move) -> new CrossAct(fight, move, CrossAct.DRILL_RUN));
        addTurnAct("charizard_x", "flareblitz", FlareBlitzAct::new);
        addTurnAct("kangaskhan", "fakeout", FakeOutAct::new);
        addTurnAct("metagross", "meteormash", (fight, move) -> new PounceAct(fight, move, PounceAct.METEOR_MASH));
        addTurnAct("gallade", "psychocut", (fight, move) -> new PounceAct(fight, move, PounceAct.PSYCHO_CUT));
        addTurnAct("scizor", "bulletpunch", (fight, move) -> new PounceAct(fight, move, PounceAct.BULLET_PUNCH));
        addTurnAct("crabominable", "crabhammer", CrabhammerAct::new);
        addAct("gengar", new Entry(When.OPENER, "curse", 900, 0, CurseAct::new));
        addAct("greninja", new Entry(When.TURN, "watershuriken", MegaFight.FIRST_BIG_MOVE_TICKS, MegaFight.BIG_MOVE_INTERVAL,
                ShurikenAct::new, true));
        addBesideAct("pidgeot", "twister", 500, 700, TwisterAct::new);
        addTurnAct("salamence", "hyperbeam", HyperBeamAct::new);
        addTurnAct("latios", "lusterpurge", LusterAct.createMaker(4, 36, 0.5));
        addTurnAct("latias", "lusterpurge", LusterAct.createMaker(5, 40, 0.42));
        addTurnAct("aerodactyl", "rockblast", RockBlastAct::new);
        addTurnAct("garchomp", "earthquake", QuakeAct::new);
        addTurnAct("swampert", "rockslide", MuddyWaterAct::new);
        addTurnAct("abomasnow", "blizzard", BlizzardAct::new);
        addTurnAct("glalie", "iciclecrash", IcicleAct::new);
        addTurnAct("manectric", "discharge", DischargeAct::new);
        addTurnAct("meganium", "leafstorm", LeafStormAct::new);
        addTurnAct("emboar", "firespin", FireSpinAct::new);
        addBesideAct("dragalge", "toxicspikes", 240, 440, SpikesAct::createToxic);
        addBesideAct("glimmora", "spikes", 240, 400, SpikesAct::createSharp);
        addBesideAct("raichu", "thunder", 240, 440, ThunderAct::new);
        addBesideAct("charizard_y", "smokescreen", 300, 700, SmokeAct::new);
        addBesideAct("falinks", "bulkup", 300, 500, (fight, move) -> new RaiseAct(fight, move, RaiseAct.Kind.FALINKS));
        addBesideAct("heracross", "bulkup", 300, 500, (fight, move) -> new RaiseAct(fight, move, RaiseAct.Kind.BULK_UP));
        addBesideAct("medicham", "calmmind", 300, 500, (fight, move) -> new RaiseAct(fight, move, RaiseAct.Kind.CALM_MIND));
        addBesideAct("scrafty", "detect", 300, 500, DetectAct::new);
        addBesideAct("alakazam", "teleport", 300, 600, TeleportAct::new);
        addBesideAct("audino", "wish", 400, 0, WishAct::new);
        addBesideAct("lopunny", "charm", 300, 700, CharmAct::new);
        addBesideAct("eelektross", "confuseray", 300, 560, ConfuseAct::new);
        addTurnAct("malamar", "hypnosis", HypnosisAct::new);
        addTurnAct("delphox", "willowisp", WillOWispAct::new);
        addTurnAct("gardevoir", "dazzlinggleam", DazzlingGleamAct::new);
        addTurnAct("mewtwo", "psychic", LiftAct::new);
        addTurnAct("baxcalibur", "freezedry", FreezeDryAct::new);
        addTurnAct("scovillain", "flamethrower", HeadsAct::new);
        addTurnAct("blastoise", "hydropump", HydroAct::new);
        addTurnAct("gyarados", "hyperbeam", HyperBeamAct::new);
        addTurnAct("houndoom", "roar", PackAct.maker("houndour", "ember", "bite", "firefang"));
        addTurnAct("pyroar", "roar", PackAct.maker("litleo", "ember", "headbutt", "firefang"));
        addTurnAct("blaziken", "fireblast", FireBlastAct::new);
        addTurnAct("chimecho", "boomburst", BoomAct::new);
        addTurnAct("scolipede", "pinmissile", PinsAct::new);
        addTurnAct("clefable", MetronomeAct.MOVE_ID, MetronomeAct::new);
        for (String species : List.of("mewtwo", "raichu")) {
            for (String form : List.of("_x", "_y")) {
                ACTS_BY_MEGA.computeIfAbsent(species + form, key -> new ArrayList<>(ACTS_BY_MEGA.get(species)));
            }
        }
        for (String line : EXTRA_MOVES.split(",\\s")) {
            String[] words = line.split(" ");
            List<Entry> acts = ACTS_BY_MEGA.get(words[0]);
            for (int i = 1; i < words.length; i++) acts.add(createExtraAct(words[i], acts));
        }
    }

    private BossActs() {}

    private static void addAct(String species, Entry act) {
        ACTS_BY_MEGA.computeIfAbsent(species, key -> new ArrayList<>()).add(act);
        ACTS_BY_MOVE.put(act.move, act);
    }

    private static void addTurnAct(String species, String move, int firstTick, int repeatTicks, Maker maker) {
        addAct(species, new Entry(When.TURN, move, firstTick, repeatTicks, maker));
    }

    private static void addBesideAct(String species, String move, int firstTick, int repeatTicks, Maker maker) {
        addAct(species, new Entry(When.BESIDE, move, firstTick, repeatTicks, maker));
    }

    private static void addTurnAct(String species, String move, Maker maker) {
        addAct(species, createBigAct(move, maker));
    }

    private static Entry createBigAct(String move, Maker maker) {
        return new Entry(When.TURN, move, MegaFight.FIRST_BIG_MOVE_TICKS, MegaFight.BIG_MOVE_INTERVAL, maker);
    }

    private static Entry createStagedAct(String move) {
        return createBigAct(move, (fight, usedMove) -> new StageAct(fight, usedMove, move));
    }

    private static Entry createExtraAct(String move, List<Entry> acts) {
        if (StageAct.hasMove(move)) return createStagedAct(move);
        Entry act = ACTS_BY_MOVE.get(move);
        if (act.when != When.BESIDE) return createBigAct(move, act.maker);
        int besideCount = (int) acts.stream().filter(entry -> entry.when == When.BESIDE).count();
        return new Entry(When.BESIDE, move, act.firstTick + besideCount * 200, act.repeatTicks, act.maker);
    }

    static @Nullable Entry findByMove(String move) {
        if (StageAct.hasMove(move)) return createStagedAct(move);
        return ACTS_BY_MEGA.values().stream().flatMap(List::stream).filter(entry -> !entry.isExclusive && entry.move.equals(move))
                .findFirst().map(entry -> entry.when == When.BESIDE ? entry : createBigAct(move, entry.maker)).orElse(null);
    }

    static List<Entry> getActs(Pokemon pokemon, boolean isMega) {
        if (!isMega || UnsetMegas.isMarked(pokemon)) return List.of();
        String species = pokemon.getSpecies().getResourceIdentifier().getPath();
        for (String aspect : pokemon.getAspects()) {
            String form = aspect.substring(aspect.indexOf('=') + 1);
            if (!form.startsWith("mega_") || form.length() != 6) continue;
            List<Entry> formActs = ACTS_BY_MEGA.get(species + form.substring(4));
            if (formActs != null) return formActs;
            if (form.endsWith("z")) return List.of();
        }
        return ACTS_BY_MEGA.getOrDefault(species, List.of());
    }

    static Map<String, List<Entry>> getActsExcept(String excludedMove) {
        return ACTS_BY_MEGA.values().stream().flatMap(List::stream)
                .filter(entry -> !entry.isExclusive && entry.repeatTicks > 0 && !entry.move.equals(excludedMove) && getMove(entry) != null)
                .collect(Collectors.groupingBy(Entry::move, TreeMap::new, Collectors.toList()));
    }

    static ZaMoves.@Nullable Move getMove(Entry entry) {
        ZaMoves.Move bossMove = ZaMoves.getForBoss(entry.move);
        if (bossMove != null) return bossMove;
        return ZaMoves.getOwnMove(entry.move);
    }
}
