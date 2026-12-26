package dev.raiddenplus.megafight;

import dev.raiddenplus.RaidDenPlus;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Mega Mewtwo's Psychic. */
final class LiftAct extends MindAct {
    static final int WARN = 1;
    static final int LIFT = 2;
    static final int TAKEN = 3;
    static final int SLAMMED = 4;
    static final int LET_GO = 5;
    static final int MISSED = 6;
    static final int WARNS = 42;
    static final int UP = 16;
    static final int HANGS = 12;
    static final int SLAM = 4;
    static final int BETWEEN = 12;
    static final int ENDS = 16;
    private static final int SEEN = 2;
    private static final int TIMES = 3;
    static final double WIDE = 6;
    static final double HIGH = 5;
    private static final double[] HURTS = {32, 32, 45};
    private static final double PARTNER = 0.8;
    private static final double ROOM = 4;
    private static final double BACKS = 0.3;
    private static final int FLOATS = 50;
    private static final ResourceLocation SOFT = RaidDenPlus.id("megafight_lifted");

    private Fighter after;
    private boolean afterMon;
    private final List<Vec3> rings = new ArrayList<>();
    private final Map<Fighter, ServerPlayer> held = new LinkedHashMap<>();
    private final Map<Combatant, Vec3> heldMons = new LinkedHashMap<>();
    private final Set<ServerPlayer> softened = new HashSet<>();
    private int time;

    LiftAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AT_TARGET);
        fight.bigStarted();
        says(move);
        aims();
    }

    private boolean both() {
        return time == TIMES - 1;
    }

    private String clip(String does) {
        return (both() ? "psychicboth_" : "psychic_") + does;
    }

    private void aims() {
        rings.clear();
        Fighter aim = target();
        Vec3 p = aim == null ? null : fight.standing(aim);
        Combatant c = aim == null ? null : aim.active();
        Vec3 mon = c == null || !c.alive() ? null : c.entity.position();
        if (both()) {
            if (p != null) rings.add(ring(p));
            if (mon != null) rings.add(ring(mon));
        } else {
            after = aim;
            afterMon = mon != null && (p == null || fight.random.nextBoolean());
            Vec3 at = afterMon ? mon : p;
            if (at != null) rings.add(ring(at));
        }
        if (rings.isEmpty()) rings.add(middle());
        charges(move);
        fight.pose(boss, clip("aim"), MegaFightAnims.STATUS);
        shows(WARN, WARNS);
    }

    private Vec3 ring(Vec3 at) {
        return onFloor(fight.inside(at, 0.5));
    }

    private void shows(int step, int ticks) {
        for (int i = 0; i < rings.size(); i++) {
            begins(step, rings.get(i), Vec3.ZERO, WIDE, ticks, i, 0);
        }
    }

    private Vec3 at() {
        Vec3 sum = Vec3.ZERO;
        for (Vec3 r : rings) {
            sum = sum.add(r);
        }
        return sum.scale(1.0 / rings.size());
    }

    @Override
    boolean step() {
        age++;
        if (phase != WARN || stepsTo(roomFrom(at(), front() + ROOM), at(), BACKS)) boss.stand(at(), 0.05, fight.tick);
        switch (phase) {
            case WARN -> {
                if (age >= WARNS) takes();
            }
            case LIFT -> {
                for (ServerPlayer p : held.values()) {
                    p.resetFallDistance();
                }
                heldMons.forEach((c, from) -> {
                    if (c.alive()) fight.stepTo(c, from.add(0, MindShape.lifted(age), 0));
                });
                if (age == UP + HANGS) {
                    fight.pose(boss, clip("slam"), MegaFightAnims.RELEASE_SPECIAL);
                    releases(move, at());
                }
                if (age >= UP + HANGS + SLAM + SEEN) slams();
            }
            default -> {
                if (age < (both() ? ENDS : BETWEEN)) return false;
                if (!both() && target() != null) {
                    time++;
                    aims();
                    return false;
                }
                drop();
                return true;
            }
        }
        return false;
    }

    private boolean in(double x, double z) {
        for (Vec3 at : rings) {
            if (Math.hypot(x - at.x, z - at.z) <= WIDE) return true;
        }
        return false;
    }

    private void takes() {
        releases(move, at());
        int ticks = UP + HANGS + SLAM + SEEN;
        for (Fighter f : fight.fighters.values()) {
            Combatant c = f.active();
            boolean all = both() || after == null;
            if ((all || afterMon && f == after) && c != null && c.alive() && in(c.entity.getX(), c.entity.getZ())) {
                fight.freeze(c, ticks);
                heldMons.put(c, onFloor(c.entity.position()));
                on(TAKEN, c.entity.getId(), onFloor(c.entity.position()), ticks);
            }
            ServerPlayer p = open(f);
            if (p == null || !all && (afterMon || f != after) || !in(p.getX(), p.getZ())) continue;
            f.ails.hold(TrainerAils.HELD, p, fight.tick, ticks);
            soft(p, true);
            softened.add(p);
            held.put(f, p);
            on(TAKEN, p.getId(), onFloor(p.position()), ticks);
        }
        boolean none = held.isEmpty() && heldMons.isEmpty();
        if (!none) fight.pose(boss, clip("lift"), MegaFightAnims.STATUS);
        shows(none ? MISSED : LIFT, none ? ENDS : UP + HANGS + SLAM);
    }

    private void slams() {
        shows(MISSED, ENDS);
        for (Map.Entry<Combatant, Vec3> each : Map.copyOf(heldMons).entrySet()) {
            Combatant c = each.getKey();
            if (!c.alive()) continue;
            fight.stepTo(c, each.getValue());
            c.aloft = false;
            on(SLAMMED, c.entity.getId(), each.getValue(), ENDS);
            strikes(each.getValue(), PARTNER, box -> box.intersects(c.box()));
        }
        heldMons.clear();
        for (Map.Entry<Fighter, ServerPlayer> each : Map.copyOf(held).entrySet()) {
            Fighter f = each.getKey();
            f.ails.end(TrainerAils.HELD, fight.tick);
            if (fight.standing(f) == null) continue;
            on(SLAMMED, each.getValue().getId(), each.getValue().position(), ENDS);
            hurts(f, HURTS[time], boss.entity.position());
            if (fight.over) return;
        }
        held.clear();
    }

    private static void soft(ServerPlayer p, boolean on) {
        p.resetFallDistance();
        AttributeInstance fall = p.getAttribute(Attributes.FALL_DAMAGE_MULTIPLIER);
        if (fall == null) return;
        if (on) {
            fall.addOrUpdateTransientModifier(new AttributeModifier(SOFT, -1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        } else {
            fall.removeModifier(SOFT);
        }
    }

    @Override
    List<MegaFightNet.Mark> marks() {
        if (phase != WARN) return List.of();
        List<MegaFightNet.Mark> out = new ArrayList<>();
        for (int i = 0; i < rings.size(); i++) {
            Vec3 at = rings.get(i);
            out.add(new MegaFightNet.Mark(-(action.id * 64 + time * 4 + i), MegaFightNet.MARK_RING, (float) at.x, (float) at.y,
                    (float) at.z, (float) WIDE, 0, 0, 0, age, WARNS));
        }
        return out;
    }

    @Override
    void drop() {
        held.forEach((f, p) -> {
            f.ails.end(TrainerAils.HELD, fight.tick);
            if (phase != LIFT || p.onGround()) return;
            on(LET_GO, p.getId(), p.position(), 1);
            p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, FLOATS, 0, true, false, false));
        });
        held.clear();
        softened.forEach(p -> soft(p, false));
        softened.clear();
        heldMons.forEach((c, from) -> {
            if (c.alive()) fight.stepTo(c, from);
            c.aloft = false;
        });
        heldMons.clear();
        super.drop();
    }
}
