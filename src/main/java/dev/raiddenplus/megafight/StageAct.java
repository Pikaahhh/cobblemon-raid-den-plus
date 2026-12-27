package dev.raiddenplus.megafight;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** A Rogue Mega's own version of a move, used by another boss. */
final class StageAct extends BossAct {
    private record Go(int waza, int charge, String... tags) {
    }

    private static final int GAP = 10;
    private static final int WALK = 70;
    private static final int LONGEST = 1400;
    private static final double SPEED = 0.42;
    private static final double ACCEL = 0.06;
    private static final double NEAR = 0.5;
    private static final double FAR = 12;
    private static final double ROOM = 4;
    private static final double BACKS = 0.34;
    private static final int BACK = 30;
    private static final int TURNS = 30;
    private static final float FACING = 10;
    private static final Set<Integer> FROM_AFAR = Set.of(2038, 2127, 2250, 2444, 2528);
    private static final int WHIRLPOOL = 2250;
    private static final String RAYQUAZA = "BosoMegaRekkuuza";
    private static final String FIRST = "BosoMega_Control_1A";
    private static final String SECOND = "BosoMega_Control_1B";
    private static final String THIRD = "BosoMega_Control_1C";
    private static final String CALM = "Heat2_Not_Performed";

    private static final Map<String, List<Go>> GOES = Map.ofEntries(goes("bounce", 3, new Go(2340, 0)), goes("crunch", 3, new Go(2242, 0)),
            goes("darkpulse", 1, new Go(2399, 0, CALM)), goes("doubleedge", 2, new Go(2038, 0)),
            goes("dracometeor", 1, new Go(2434, 0, RAYQUAZA)), goes("dragonpulse", 2, new Go(2406, 0)),
            goes("dragonrush", 2, new Go(2407, 0)), goes("dualwingbeat", 3, new Go(2814, 0)), goes("dynamicpunch", 2, new Go(2223, 0)),
            goes("earthpower", 3, new Go(2414, 0)), goes("electroweb", 2, new Go(2527, 0)), goes("flashcannon", 3, new Go(2430, 0)),
            goes("fly", 1, new Go(2019, 45), new Go(2407, 0)), goes("focusblast", 3, new Go(2411, 0)),
            goes("futuresight", 1, new Go(2248, 0, FIRST), new Go(2248, 0, SECOND), new Go(2248, 0, THIRD)),
            goes("hurricane", 1, new Go(2542, 0, CALM)), goes("hypervoice", 3, new Go(2304, 0, RAYQUAZA)),
            goes("ironhead", 3, new Go(2442, 0)), goes("meteorbeam", 2, new Go(2800, 0, RAYQUAZA)), goes("moonblast", 3, new Go(2585, 0)),
            goes("outrage", 3, new Go(2200, 0, RAYQUAZA)), goes("phantomforce", 3, new Go(2566, 0)), goes("poisonjab", 3, new Go(2398, 0)),
            goes("poweruppunch", 4, new Go(2612, 0)), goes("reflect", 1, new Go(115, 0)), goes("rockslide", 3, new Go(2157, 0)),
            goes("sandtomb", 1, new Go(2328, 0, FIRST), new Go(2328, 0, SECOND), new Go(2328, 0, THIRD)),
            goes("shadowsneak", 3, new Go(2425, 0)), goes("sludgewave", 2, new Go(2482, 0)), goes("solarbeam", 1, new Go(2076, 0, CALM)),
            goes("stoneedge", 1, new Go(2444, 0, CALM)), goes("swordsdance", 1, new Go(2014, 0)), goes("waterfall", 2, new Go(2127, 0)),
            goes("whirlpool", 1, new Go(2250, 0, CALM)), goes("wildcharge", 2, new Go(2528, 0, CALM)));

    private static Map.Entry<String, List<Go>> goes(String move, int times, Go... each) {
        List<Go> all = new ArrayList<>();
        for (int i = 0; i < times; i++) {
            all.addAll(List.of(each));
        }
        return Map.entry(move, List.copyOf(all));
    }

    private static final Set<Integer> ADDED_AFAR = new HashSet<>();
    private static final Map<String, List<Go>> ADDED = added();

    private static Map<String, List<Go>> added() {
        Map<String, List<Go>> out = new HashMap<>();
        for (Map.Entry<String, JsonElement> e : AddonFiles.merge("/data/raid_den_plus/za/boss_attacks.json", new JsonObject(), false)
                .entrySet()) {
            JsonObject attack = e.getValue().getAsJsonObject();
            List<Go> once = new ArrayList<>();
            for (JsonElement each : attack.getAsJsonArray("goes")) {
                JsonObject go = each.getAsJsonObject();
                String[] tags = go.has("tags")
                        ? go.getAsJsonArray("tags").asList().stream().map(JsonElement::getAsString).toArray(String[]::new)
                        : new String[0];
                once.add(new Go(go.get("move").getAsInt(), go.has("charge") ? go.get("charge").getAsInt() : 0, tags));
            }
            if (attack.has("far") && attack.get("far").getAsBoolean()) once.forEach(go -> ADDED_AFAR.add(go.waza));
            int times = attack.has("times") ? attack.get("times").getAsInt() : 1;
            out.put(e.getKey(), goes(e.getKey(), times, once.toArray(Go[]::new)).getValue());
        }
        return out;
    }

    private static boolean fromAfar(Go go) {
        return FROM_AFAR.contains(go.waza) || ADDED_AFAR.contains(go.waza);
    }

    private final List<Go> goes;
    private int next;
    private int wait = MegaFight.BOSS_TELEGRAPH;
    private int walks;
    private int backs;
    private int turns;
    private Fighter at, last;
    private @Nullable Combatant mon;

    static boolean has(String move) {
        return GOES.containsKey(move) || ADDED.containsKey(move);
    }

    StageAct(MegaFight fight, ZaMoves.Move move, String name) {
        super(fight, move, MoveAction.Placement.AT_TARGET);
        goes = GOES.getOrDefault(name, ADDED.getOrDefault(name, List.of(new Go(move.num(), 0))));
        phase = 1;
        clear();
        fight.bigStarted();
        fight.bossRoars();
    }

    @Override
    boolean tick() {
        age++;
        if (boss.action != null) {
            fight.helperAction(boss);
            if (boss.action == null) wait = GAP;
            return false;
        }
        if (at == null || fight.standing(at) == null) {
            at = next >= goes.size() ? null : fight.pickFocus();
            mon = at != null && next % 2 == 1 ? at.active() : null;
        }
        if (--wait > 0) {
            if (!clears(aim(), next >= goes.size() ? 1e9 : reach(goes.get(next)))) boss.stand(aim(), 0.1, fight.tick);
            return false;
        }
        if (next >= goes.size() && age <= LONGEST && last != null && fight.standing(last) != null && clears(fight.standing(last), 1e9))
            return false;
        Vec3 aim = aim();
        if (next >= goes.size() || aim == null || age > LONGEST) {
            drop();
            return true;
        }
        Go go = goes.get(next);
        if (!placed(go, aim)) return false;
        if (offBy(aim) > FACING && turns++ < TURNS) {
            boss.stand(null, 0.1, fight.tick);
            boss.turnTo(aim, 1.6f);
            return false;
        }
        walks = backs = turns = 0;
        next++;
        clear();
        for (String tag : go.tags) {
            fight.bossTag(tag, true);
        }
        boolean it = mon != null && mon.alive();
        fight.stageMove(boss, go.waza, file.charge() > 0 ? file.frames() : go.charge, it ? mon : null, it ? null : at);
        if (go.waza == WHIRLPOOL && boss.action != null && boss.action.stage != null) boss.action.stage.looksAgain = LOOKS_AGAIN;
        last = at;
        at = null;
        return false;
    }

    private boolean clears(@Nullable Vec3 to, double reach) {
        if (to == null || backs >= BACK) return false;
        double room = Math.min(front() + ROOM, reach);
        if (to.subtract(boss.entity.position()).horizontalDistance() > room - 0.7) return false;
        backs++;
        return !stepsTo(roomFrom(to, room), to, BACKS);
    }

    private double reach(Go go) {
        ZaMoves.Move m = ZaMoves.byNum(go.waza);
        return m == null || m.reach() > FAR || fromAfar(go) ? 1e9 : boss.halfWidth() + m.reach() + NEAR;
    }

    private static final int LOOKS_AGAIN = 60;

    private @Nullable Vec3 aim() {
        if (mon != null && mon.alive()) return mon.entity.position();
        return at == null ? null : fight.standing(at);
    }

    private boolean placed(Go go, Vec3 to) {
        ZaMoves.Move m = ZaMoves.byNum(go.waza);
        if (m == null) return true;
        Vec3 way = to.subtract(boss.entity.position()).multiply(1, 0, 1);
        double reach = m.reach() > FAR ? 1e9 : boss.halfWidth() + m.reach() + NEAR;
        double room = front() + ROOM;
        if (fromAfar(go)) reach = Math.max(reach, room + 1);
        room = Math.min(room, reach);
        double far = way.length() - reach;
        if (far > 0 && walks++ < WALK) {
            boss.steer(way.normalize().scale(Math.min(SPEED, far)), ACCEL, to, fight.tick);
            return false;
        }
        if (far > 0 || way.length() > room - 0.7 || backs++ >= BACK) return true;
        return stepsTo(roomFrom(to, room), to, BACKS);
    }

    private void clear() {
        for (String tag : new String[]{RAYQUAZA, FIRST, SECOND, THIRD, CALM, "DPSCheck_Kai_Success", "DPSCheck_Kai_Fail",
                MegaFight.UNTOUCHABLE}) {
            fight.bossTag(tag, false);
        }
    }

    @Override
    void drop() {
        phase = 0;
        if (boss.action != null && boss.action.stage != null) {
            BossStage on = boss.action.stage;
            boss.action = null;
            on.drop();
        }
        fight.checkOver();
        clear();
        ActsShot.down(fight, boss);
    }
}
