package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.pokemon.Pokemon;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Which Megas have acts of their own, and when each comes round. */
final class BossActs {
    enum When {
        OPENER, TURN, BESIDE
    }

    interface Maker {
        BossAct make(MegaFight fight, ZaMoves.Move move);
    }

    record Entry(When when, String move, int first, int every, Maker make, boolean alone) {
        Entry(When when, String move, int first, int every, Maker make) {
            this(when, move, first, every, make, false);
        }

        boolean plain() {
            return when == When.TURN && first == 0 && every == 0;
        }

        Entry forItAlone() {
            return new Entry(when, move, first, every, make, true);
        }
    }

    private static final Map<String, List<Entry>> ALL = new HashMap<>();

    static {
        add("floette", new Entry(When.TURN, "lightofruin", MegaFight.BIG_FIRST, MegaFight.BIG_EVERY, RuinBeam::new).forItAlone());
        ActsGuard.add();
        ActsLeap.add();
        ActsDash.add();
        ActsShot.add();
        ActsArea.add();
        ActsMind.add();
        ActsBeam.add();
        ActsMore.add();
    }

    private BossActs() {
    }

    static void add(String species, Entry act) {
        ALL.computeIfAbsent(species, s -> new ArrayList<>()).add(act);
    }

    static @Nullable Entry named(String move) {
        if (StageAct.has(move)) return ActsMore.turn(move, (fight, m) -> new StageAct(fight, m, move));
        return others("").getOrDefault(move, List.of())
                .stream()
                .findFirst()
                .map(ActsMore::shared)
                .orElseGet(() -> ALL.values()
                        .stream()
                        .flatMap(List::stream)
                        .filter(e -> !e.alone && e.move.equals(move))
                        .findFirst()
                        .map(ActsMore::shared)
                        .orElse(null));
    }

    static List<Entry> has(String species) {
        return List.copyOf(ALL.getOrDefault(species, List.of()));
    }

    static List<Entry> of(Pokemon p, boolean mega) {
        if (!mega) return List.of();
        String species = p.getSpecies().getResourceIdentifier().getPath();
        for (String a : p.getAspects()) {
            int at = a.indexOf("mega_");
            String form = a.substring(a.indexOf('=') + 1);
            if (at < 0 || !form.startsWith("mega_") || form.length() != 6) continue;
            List<Entry> own = ALL.get(species + "_" + form.charAt(5));
            if (own != null || form.endsWith("z")) return own == null ? List.of() : own;
        }
        return ALL.getOrDefault(species, List.of());
    }

    static Map<String, List<Entry>> others(String but) {
        Map<String, List<Entry>> out = new TreeMap<>();
        ALL.forEach((species, acts) -> {
            for (Entry e : acts) {
                if (!e.alone && e.every > 0 && !e.move.equals(but) && move(e) != null)
                    out.computeIfAbsent(e.move, m -> new ArrayList<>()).add(e);
            }
        });
        return out;
    }

    static ZaMoves.@Nullable Move move(Entry e) {
        ZaMoves.Move own = ZaMoves.forBoss(e.move);
        return own != null ? own : ZaMoves.own(e.move);
    }
}
