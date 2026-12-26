package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.api.types.ElementalType;
import com.cobblemon.mod.common.api.types.ElementalTypes;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Moves with effects of their own in a Mega fight. */
final class SpecialMoves {
    private static final Set<String> IDLE = Set.of("roar", "whirlwind", "smokescreen", "perishsong", "healblock");
    private static final Set<String> TOUCHES = Set.of("leechseed", "confuseray", "supersonic", "taunt", "torment", "octolock", "topsyturvy",
            "trickortreat", "forestscurse", "conversion2");
    private static final int SCREENS = 700;
    private static final int VEILS = 200;
    private static final int ENDURES = 20;
    private static final int KEEN = 600;
    private static final int SAPS = 400;
    private static final int TRAPS = 400;
    private static final int DAZZLES = 200;
    private static final int CURSED = 300;
    private static final int DRIPS = 40;
    private static final double SEED = 0.08;
    private static final double RING = 1 / 16.0;
    private static final double DOLL = 0.15;
    private static final double SHED = 0.2;
    private static final double CLUMSY = 0.08;
    private static final double CLUMSY_CHANCE = 1 / 3.0;
    private static final double SCREENED = 0.5;
    private static final double TRAP = 2.5;
    static final String LOOK = "fight";
    private static final int GRAVITY = 100;
    private static final int LURES = 120;
    private static final int DISABLES = 200;
    private static final int REPEATS = 160;
    private static final int GUARDS = 120;
    private static final int FLOATS = 80;
    private static final int LIFTS = 70;
    private static final int ROOM = 200;
    private static final int PINS = 80;
    private static final int AIMS = 200;
    private static final int BLOWS = 240;
    static final int BIDES = 60;
    private static final double COVERS = 5;
    private static final double AHEAD = 0.8;
    private static final double WIND = 3.5;
    private static final double BEFORE = 0.8;
    private static final int GROUND = 4;
    private static final int GUARD_RGB = 0xE8C070;

    private final MegaFight fight;
    private long gravityUntil;
    private long lureUntil;
    private long disabledUntil;
    private long againUntil;
    private long guardUntil;
    private long floatsUntil;
    private long liftedUntil;
    private long roomUntil;
    private long pinnedUntil;
    private int room;
    private @Nullable Combatant lure, guard, floating;
    private ZaMoves.@Nullable Move last, disabled, again;
    private String at = "";
    private String againAt = "";
    private Vec3 shield = Vec3.ZERO;
    private Vec3 faces = Vec3.ZERO;
    private boolean quick;
    private ZaMoves.@Nullable Move copied;

    private record Wind(MoveAction by, Vec3 at, long until) {
    }

    private final List<Wind> winds = new ArrayList<>();
    private @Nullable MoveAction kept;

    private record Trap(MoveAction by, Vec3 at, long until, boolean rocks) {
    }

    private final List<Trap> traps = new ArrayList<>();
    private long lightUntil;
    private long reflectUntil;
    private long safeUntil;
    private long mistUntil;
    private long seedUntil;
    private long curseUntil;
    private long dazzledUntil;
    private long tauntUntil;
    private long tormentUntil;
    private @Nullable Combatant sower;
    private @Nullable MoveAction rolledFor;
    private ZaMoves.@Nullable Move random;

    SpecialMoves(MegaFight fight) {
        this.fight = fight;
    }

    void began(ZaMoves.Move move, String where, boolean staged) {
        last = move;
        at = where;
        if (!staged && ZaMoves.usable(move.id()) instanceof ZaMoves.Move theirs) copied = theirs;
    }

    ZaMoves.@Nullable Move copied() {
        return copied;
    }

    static boolean copies(String move) {
        return move.equals("copycat") || move.equals("mirrormove") || move.equals("mimic");
    }

    static boolean idle(String move) {
        return IDLE.contains(move);
    }

    static boolean touches(String move) {
        return TOUCHES.contains(move);
    }

    ZaMoves.@Nullable Move metronome() {
        if (random == null) {
            List<ZaMoves.Move> all = new ArrayList<>();
            for (String id : ZaMoves.usableIds()) {
                if (ZaMoves.usable(id) instanceof ZaMoves.Move m && !m.status() && m.power() > 0 && m.more().cost() <= 0
                        && !id.equals("bide"))
                    all.add(m);
            }
            if (!all.isEmpty()) random = all.get(fight.level.random.nextInt(all.size()));
        }
        return random;
    }

    void rolled() {
        random = null;
    }

    static boolean bides(MoveAction a) {
        return a.move.id().equals("bide");
    }

    static boolean through(MoveAction a) {
        return a.move.id().equals("feint");
    }

    void tick() {
        drips();
        winds.removeIf(w -> fight.tick >= w.until);
        if (winds.isEmpty()) return;
        for (Fighter f : fight.fighters.values()) {
            Combatant c = f.active();
            if (c == null) continue;
            boolean in = false;
            for (Wind w : winds) {
                in |= c.entity.position().subtract(w.at).horizontalDistance() <= WIND;
            }
            if (in) {
                for (int i = 0; i < f.cooldownUntil.length; i++) {
                    if (f.cooldownUntil[i] > fight.tick) f.cooldownUntil[i]--;
                }
            }
        }
    }

    private void drips() {
        long now = fight.tick;
        Combatant boss = fight.boss;
        double share = boss.pokemon.getMaxHealth();
        traps.removeIf(t -> now >= t.until);
        if (now % DRIPS == 0) {
            if (now < seedUntil && sower != null && sower.alive() && !fight.untouchable()) {
                fight.saps(share * SEED);
                if (fight.over()) return;
                fight.mend(sower, share * SEED);
            }
            if (now < curseUntil) fight.saps(share * SEED);
            if (fight.over()) return;
            for (Trap t : traps) {
                if (boss.entity.position().subtract(t.at).horizontalDistance() <= TRAP + boss.halfWidth() && !boss.aloft) {
                    int step = t.rocks ? ZaDamage.step(ROCK, boss.types()) : 0;
                    fight.saps(share * SEED * Math.pow(1.5, step));
                    if (fight.over()) return;
                }
            }
            for (Fighter f : fight.fighters.values()) {
                if (f.active() instanceof Combatant c && now < c.ringUntil) fight.mend(c, c.maxHp * RING);
            }
        }
        MoveAction a = boss.action;
        if (now < dazzledUntil && a != null && a != rolledFor && a.phase == MoveAction.Phase.CHARGE && !a.big && a.stage == null) {
            rolledFor = a;
            if (fight.level.random.nextDouble() < CLUMSY_CHANCE) fight.stumbles(share * CLUMSY);
        }
    }

    double softens(Combatant victim, ZaMoves.Move move) {
        return victim.owner != null && fight.tick < (move.physical() ? reflectUntil : lightUntil) ? SCREENED : 1;
    }

    boolean takes(Combatant victim, double damage) {
        if (victim.doll <= 0) return false;
        victim.doll -= damage;
        RaidDenPlus.LOGGER.debug("Mega fight {}: a doll takes {}, {} left", fight.tick, Math.round(damage), Math.round(victim.doll));
        fight.shows(MegaFightNet.CUE_BLOCKED, victim, GUARD_RGB, 8);
        MegaFightSounds.play(fight.level, victim.centre(), MegaFightSounds.HIT_BLOCKED, SoundSource.NEUTRAL, MegaFightSounds.HIT_VOLUME,
                1f);
        return true;
    }

    boolean safe(Combatant victim) {
        return victim.owner != null && fight.tick < safeUntil;
    }

    boolean misted(Combatant victim) {
        return victim.owner != null && fight.tick < mistUntil;
    }

    void touch(Combatant user, ZaMoves.Move move) {
        long now = fight.tick;
        Combatant boss = fight.boss;
        switch (move.id()) {
            case "leechseed" -> {
                for (ElementalType t : boss.types()) {
                    if (t == ElementalTypes.GRASS) return;
                }
                sower = user;
                seedUntil = now + SAPS;
            }
            case "confuseray", "supersonic" -> dazzledUntil = now + DAZZLES;
            case "taunt" -> tauntUntil = now + DAZZLES;
            case "torment" -> tormentUntil = now + DAZZLES;
            case "octolock" -> {
                pinnedUntil = now + PINS;
                fight.pins();
                boss.addStage(2, -1, now, MegaFight.DEFAULT_EFFECT);
                boss.addStage(4, -1, now, MegaFight.DEFAULT_EFFECT);
            }
            case "topsyturvy" -> boss.flipStages();
            case "trickortreat" -> boss.added = ElementalTypes.GHOST;
            case "forestscurse" -> boss.added = ElementalTypes.GRASS;
            case "conversion2" -> {
                if (last == null) return;
                ElementalType best = null;
                int least = 0;
                for (ElementalType t : ElementalTypes.all()) {
                    int step = ZaDamage.step(last.type(), List.of(t));
                    if (step < least) {
                        least = step;
                        best = t;
                    }
                }
                if (best != null) user.turned = best;
            }
            default -> {
            }
        }
        RaidDenPlus.LOGGER.debug("Mega fight {}: {} does its own thing to the boss", now, move.id());
    }

    private static final int ROCK = 5;

    void marks(List<MegaFightNet.Mark> out) {
        for (Trap t : traps) {
            out.add(fight.areaMark(t.by, MegaFightNet.MARK_AREA, t.at, TRAP, 0));
        }
        for (Wind w : winds) {
            out.add(fight.areaMark(w.by, MegaFightNet.MARK_AREA, w.at, WIND, 0));
        }
    }

    void used(Combatant user, MoveAction a) {
        if (user.owner == null) return;
        long now = fight.tick;
        RaidDenPlus.LOGGER.debug("Mega fight {}: {} is used", now, a.move.id());
        switch (a.move.id()) {
            case "gravity" -> {
                gravityUntil = now + GRAVITY;
                fight.pullDown();
            }
            case "followme" -> lures(user);
            case "trickroom" -> {
                boolean ends = swaps();
                roomUntil = ends ? now : now + ROOM;
                if (!ends) room = a.id;
                fight.lasts(a, room, user.entity.position(), user.forward(), 1, ends ? 0 : ROOM);
            }
            case "tailwind" -> {
                Vec3 way = flat(user);
                Vec3 at = user.entity.position().add(way.scale(user.halfWidth() + BEFORE));
                winds.add(new Wind(a, new Vec3(at.x, fight.floor(at), at.z), now + BLOWS));
                fight.lasts(a, a.id, at, way, WIND, BLOWS);
            }
            case "lightscreen" -> lightUntil = now + SCREENS;
            case "reflect" -> reflectUntil = now + SCREENS;
            case "safeguard" -> safeUntil = now + SAPS;
            case "mist" -> mistUntil = now + VEILS;
            case "endure" -> user.enduresUntil = now + ENDURES;
            case "focusenergy" -> {
                user.keen = 2;
                user.keenUntil = now + KEEN;
            }
            case "aquaring" -> user.ringUntil = now + SAPS;
            case "substitute" -> {
                if (user.doll <= 0 && fight.costs(user, DOLL)) user.doll = user.maxHp * DOLL;
            }
            case "shedtail" -> {
                if (fight.costs(user, SHED)) user.owner.shed = user.maxHp * SHED;
            }
            case "curse" -> {
                boolean ghost = user.types().contains(ElementalTypes.GHOST);
                if (ghost && fight.costs(user, 0.5)) curseUntil = now + CURSED;
                if (!ghost) {
                    double seconds = CURSED / 20.0;
                    user.addStage(1, 1, now, seconds);
                    user.addStage(2, 1, now, seconds);
                    user.addStage(5, -1, now, seconds);
                }
            }
            case "haze" -> {
                fight.boss.clearStages();
                for (Fighter f : fight.fighters.values()) {
                    if (f.active() instanceof Combatant c) c.clearStages();
                }
            }
            case "spikes", "stealthrock" -> {
                boolean rocks = a.move.id().equals("stealthrock");
                Vec3 at = fight.boss.entity.position();
                traps.removeIf(t -> t.rocks == rocks);
                traps.add(new Trap(a, new Vec3(at.x, fight.floor(at), at.z), now + TRAPS, rocks));
            }
            case "conversion" -> {
                if (user.pokemon.getMoveSet().get(0) != null) user.turned = user.pokemon.getMoveSet().get(0).getType();
            }
            case "teleport" -> fight.home(user);
            case "mindreader" -> user.sureUntil = now + AIMS;
            case "laserfocus" -> user.focusUntil = now + AIMS;
            case "healingwish" -> user.owner.wish = user.pokemon.getUuid();
            case "revivalblessing" -> fight.revives(user.owner);
            case "magnetrise" -> {
                floating = user;
                floatsUntil = now + FLOATS;
            }
            case "wideguard", "matblock", "quickguard" -> {
                quick = a.move.id().equals("quickguard");
                faces = flat(user);
                shield = user.entity.position().add(faces.scale(user.halfWidth() + AHEAD));
                guard = user;
                guardUntil = now + GUARDS;
                kept = null;
                fight.shows(MegaFightNet.CUE_PROTECT, user, GUARD_RGB, GUARDS);
            }
            default -> {
            }
        }
    }

    void over(Combatant user, MoveAction a) {
        if (a.move.id().equals("healingwish") && user.pokemon.getUuid().equals(user.owner.wish)) fight.gives(user);
    }

    private Vec3 flat(Combatant user) {
        Vec3 to = fight.boss.entity.position().subtract(user.entity.position()).multiply(1, 0, 1);
        return to.lengthSqr() < 1.0E-4 ? user.forward() : to.normalize();
    }

    boolean lands(Combatant user, Combatant boss, ZaMoves.Move move) {
        long now = fight.tick;
        switch (move.id()) {
            case "spotlight" -> lures(user);
            case "lockon" -> user.sureUntil = now + AIMS;
            case "meanlook", "block", "spiderweb" -> {
                pinnedUntil = now + PINS;
                fight.pins();
            }
            case "disable" -> {
                if (last == null) return false;
                disabled = last;
                disabledUntil = now + DISABLES;
                if (again == last) againUntil = 0;
            }
            case "encore" -> {
                if (last == null || bars(last)) return false;
                again = last;
                againAt = at;
                againUntil = now + REPEATS;
            }
            case "telekinesis" -> {
                if (!fight.liftable()) return false;
                liftedUntil = now + LIFTS;
            }
            case "psychoshift" -> {
                if (user.status == 0 || !boss.setStatus(user.status, now, MegaFight.SICK_SECONDS)) return false;
                user.status = 0;
            }
            case "purify" -> {
                if (boss.status == 0) return false;
                boss.status = 0;
                fight.mend(user, user.maxHp / 2);
            }
            case "venomdrench" -> {
                return boss.status == ZaDamage.POISON;
            }
            default -> {
            }
        }
        return true;
    }

    private void lures(Combatant user) {
        lure = user;
        lureUntil = fight.tick + LURES;
        fight.lured(user);
    }

    @Nullable
    Combatant lure() {
        return lure != null && fight.tick < lureUntil && lure.alive() && lure.owner != null && lure.owner.active() == lure ? lure : null;
    }

    boolean bars(ZaMoves.Move move) {
        return move == disabled && fight.tick < disabledUntil || move.status() && fight.tick < tauntUntil
                || last != null && move.id().equals(last.id()) && fight.tick < tormentUntil && fight.varied()
                || fight.tick < gravityUntil && rises(move)
                || pinned() && (move.origin() == 6 || move.origin() == 7) && ZaBosses.stage(move.num()) == null;
    }

    boolean pinned() {
        return fight.tick < pinnedUntil;
    }

    private static boolean rises(ZaMoves.Move move) {
        if (move.origin() == 7) return true;
        ZaBosses.Stage stage = ZaBosses.stage(move.num());
        return stage != null && move.origin() != 6 && !stage.gone().isEmpty();
    }

    ZaMoves.@Nullable Move again() {
        return fight.tick < againUntil && !bars(again) ? again : null;
    }

    String where() {
        return againAt;
    }

    boolean swaps() {
        return fight.tick < roomUntil;
    }

    boolean lifted() {
        return fight.tick < liftedUntil;
    }

    boolean misses(Shot s, Combatant who) {
        if (!s.action.user.boss() || who.boss()) return false;
        int from = s.action.move.origin();
        boolean ground = s.action.move.type() == GROUND || from == 4 || from == 5 || from == 6;
        return who == floating && fight.tick < floatsUntil && ground || guards(s, who.entity.position());
    }

    boolean guards(Shot s, Vec3 who) {
        MoveAction a = s.action;
        if (guard == null || kept != a && (kept != null || fight.tick >= guardUntil || !guard.alive()
                || !(quick ? s.rider == a.user : a.big || FxClass.area(a.move))))
            return false;
        Vec3 off = who.subtract(shield).multiply(1, 0, 1);
        if (off.dot(faces) > 0 || off.length() > COVERS) return false;
        if (kept == null) {
            kept = a;
            fight.shows(MegaFightNet.CUE_PROTECT, guard, GUARD_RGB, 8);
            fight.shows(MegaFightNet.CUE_BLOCKED, guard, GUARD_RGB, 8);
            MegaFightSounds.play(fight.level, guard.centre(), MegaFightSounds.HIT_BLOCKED, SoundSource.NEUTRAL, MegaFightSounds.HIT_VOLUME,
                    1f);
        }
        return true;
    }
}
