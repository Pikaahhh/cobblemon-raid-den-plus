package dev.raiddenplus.megafight;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/** What drifts about for an act and does something to the first it touches. */
final class MindDrifts {
    static final int AT = 20;
    static final int GONE = 21;
    private static final int TOLD = 2;

    interface Touch {
        boolean on(Fighter f, @Nullable Combatant pokemon);
    }

    private static final class Out {
        final MindShape.Drift drift;
        final Fighter after;
        final boolean pokemon;
        final int id;

        Out(MindShape.Drift drift, Fighter after, boolean pokemon, int id) {
            this.drift = drift;
            this.after = after;
            this.pokemon = pokemon;
            this.id = id;
        }
    }

    private final MindAct act;
    private final double wide, high;
    private final boolean both;
    private final Touch touch;
    private final List<Out> out = new ArrayList<>();
    private int ids;

    MindDrifts(MindAct act, double wide, double high, boolean both, Touch touch) {
        this.act = act;
        this.wide = wide;
        this.high = high;
        this.both = both;
        this.touch = touch;
    }

    boolean none() {
        return out.isEmpty();
    }

    void send(Vec3 from, Vec3 way, double speed, double bends, int lasts, int fades, Fighter after, boolean pokemon) {
        Out o = new Out(new MindShape.Drift(from.x, from.z, way.x, way.z, speed, bends, lasts, fades), after, pokemon, ids++ & 63);
        out.add(o);
        says(o);
    }

    private Vec3 at(Out o) {
        Vec3 flat = new Vec3(o.drift.x, act.fight.wallCentre.y, o.drift.z);
        return new Vec3(flat.x, act.fight.floor(flat) + high, flat.z);
    }

    private void says(Out o) {
        MindShape.Drift d = o.drift;
        act.tell(AT, at(o), new Vec3(d.wayX * d.speed, 0, d.wayZ * d.speed), wide, d.lasts - d.age, o.id, d.age);
    }

    void tick() {
        MegaFight fight = act.fight;
        for (Iterator<Out> it = out.iterator(); it.hasNext();) {
            Out o = it.next();
            Combatant theirs = o.pokemon ? o.after.active() : null;
            Vec3 to = theirs != null ? theirs.entity.position() : fight.standing(o.after);
            boolean on = o.drift.step(to == null ? o.drift.x + o.drift.wayX : to.x, to == null ? o.drift.z + o.drift.wayZ : to.z);
            Vec3 at = at(o);
            boolean met = touched(at);
            if (!met && on && at.subtract(fight.wallCentre).horizontalDistance() < fight.wallRadius + 0.5) {
                if (o.drift.age % TOLD == 0) says(o);
                continue;
            }
            it.remove();
            act.tell(GONE, at, new Vec3(0, met ? 1 : 0, 0), wide, 0, o.id, 0);
        }
    }

    private boolean touched(Vec3 at) {
        for (Fighter f : act.fight.fighters.values()) {
            ServerPlayer p = act.open(f);
            if (p == null) continue;
            if (MindAct.touches(at, wide, p.getBoundingBox()) && touch.on(f, null)) return true;
            Combatant c = both ? f.active() : null;
            if (c != null && MindAct.touches(at, wide, c.box()) && touch.on(f, c)) return true;
        }
        return false;
    }

    void clear() {
        out.clear();
    }
}
