package dev.raiddenplus.megafight;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/** Mega Sableye's Protect. */
final class ProtectAct extends GuardAct {
    static final int PLACE = 1;
    static final int SHIELD = 2;
    static final int FADE = 3;
    static final int GLINT = 4;
    static final int BALL = 5;
    static final int WAVE = 6;
    static final int SPENT = 7;
    static final int PLACES = 30;
    static final int EACH = 100;
    static final int COLOURS = 4;
    static final int FLICKERS = 24;
    static final int FADES = 14;
    private static final int DOWN = 12;
    private static final int OUT_TICKS = 6;
    static final int WAITS = 10;
    static final double BALL_SPEED = 0.5;
    static final double BALL_WIDE = 0.6;
    static final double WAVE_SPEED = 0.5;
    static final double WAVE_RUNS = 7;
    static final double WAVE_HALF = 0.5;
    static final double WAVE_SIDE = 40;
    static final double WAVE_HIGH = 0.9;
    private static final double PARTNER = 0.6;
    private static final double LEAST = 15;
    private static final double MOST = 45;
    private static final int TOTAL = 500;

    private record Back(MoveAction sent, Combatant by, boolean flew, long at) {
    }

    private static final class Flying {
        final Shot shot;
        final boolean wave;

        Flying(Shot shot, boolean wave) {
            this.shot = shot;
            this.wave = wave;
        }
    }

    private final List<Back> backs = new ArrayList<>();
    private final List<Flying> flying = new ArrayList<>();
    private final Set<MoveAction> seen = new HashSet<>();
    final double wide;
    private boolean physical;
    private int colour;
    private double shown;

    ProtectAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AROUND_USER);
        wide = GuardShape.shield(boss.halfWidth(), boss.entity.getBbHeight());
        physical = fight.random.nextBoolean();
        phase = PLACE;
        fight.bigStarted();
        says(move);
        poses("protect", MegaActs.CLOSE, 0, PLACES - DOWN);
        charges(move);
        shows();
    }

    private Vec3 heart() {
        return boss.entity.position().add(0, GuardShape.shieldUp(wide, boss.entity.getBbHeight()), 0);
    }

    private void shows() {
        shown = fight.checkDone();
        int ticks = phase == PLACE ? PLACES - age : phase == SHIELD ? EACH - age : FADES;
        tell(phase, heart(), boss.forward(), wide, Math.max(1, ticks), (physical ? 1 : 0) | (colour + 1 < COLOURS ? 2 : 0), shown);
    }

    @Override
    double taken(Shot hit, Combatant by, double damage) {
        if (phase != SHIELD || hit.action.move.physical() == physical) return damage;
        if (seen.add(hit.action)) {
            backs.add(new Back(hit.action, by,
                    hit.flies || hit.line || hit.rayTo != null || hit.action.move.moveType() == ZaMoves.MOVE_RANGED, fight.tick + WAITS));
            Vec3 at = where(by);
            if (at != null) tell(GLINT, edge(at), at, 1, WAITS, 0, hit.action.move.type());
        }
        return -1;
    }

    @Override
    boolean unmoved() {
        return phase == SHIELD;
    }

    @Override
    boolean step() {
        age++;
        boss.stand(null, 0.05, fight.tick);
        sendBack();
        switch (phase) {
            case PLACE -> {
                if (age == PLACES - DOWN) sound(boss.centre(), MegaFightSounds.HIT_BLOCKED, 1, 0.7);
                if (age < PLACES) return false;
                phase = SHIELD;
                age = 0;
                closes();
                releases(move, heart());
                fight.check("");
                shows();
            }
            case SHIELD -> {
                double done = fight.checkDone();
                if (done > shown) {
                    if ((int) (done * 4) > (int) (shown * 4)) sound(heart(), MegaFightSounds.HIT_BLOCKED, 1, 1.3);
                    shows();
                }
                if (age == EACH - FLICKERS && colour + 1 < COLOURS) sound(heart(), MegaFightSounds.HIT_BLOCKED, 0.6, 1.6);
                if (age < EACH) return false;
                age = 0;
                if (++colour < COLOURS) {
                    physical = !physical;
                    sound(heart(), MegaFightSounds.HIT_BLOCKED, 0.9, 1);
                } else {
                    phase = FADE;
                    opens();
                    fight.checkOver();
                }
                shows();
            }
            default -> {
                if (age < FADES || !backs.isEmpty() || !flying.isEmpty() && age < FADES * 6) return false;
                drop();
                return true;
            }
        }
        return false;
    }

    private void closes() {
        Vec3 middle = boss.entity.position();
        boss.shell = wide;
        fight.solids.ring(middle, wide);
        for (Fighter f : fight.fighters.values()) {
            Combatant c = f.active();
            if (c == null || !c.alive()) continue;
            Vec3 out = c.entity.position().subtract(middle).multiply(1, 0, 1);
            double gap = wide + c.halfWidth() - out.length();
            if (gap > 0) c.push(out.lengthSqr() < 0.01 ? boss.forward() : out, gap, OUT_TICKS, fight.tick);
        }
    }

    private void opens() {
        boss.shell = 0;
        fight.solids.ring(null, 0);
    }

    private void sendBack() {
        for (Iterator<Back> it = backs.iterator(); it.hasNext();) {
            Back b = it.next();
            if (fight.tick < b.at) continue;
            it.remove();
            Vec3 at = where(b.by);
            if (at != null) goesBack(b, at);
        }
        for (Iterator<Flying> it = flying.iterator(); it.hasNext();) {
            Flying f = it.next();
            Shot s = f.shot;
            boolean met = !f.wave && (!s.hit.isEmpty() || !s.hitTrainers.isEmpty());
            if (!s.spent && !met && fight.tick <= s.until) continue;
            it.remove();
            if (!f.wave) tell(SPENT, s.pos, Vec3.ZERO, s.radius, 0, 0, s.id);
        }
    }

    private @Nullable Vec3 where(Combatant by) {
        Vec3 at = by.owner == null ? null : fight.standing(by.owner);
        return at != null ? at : by.alive() ? by.entity.position() : null;
    }

    private Vec3 edge(Vec3 at) {
        Vec3 h = heart();
        Vec3 way = new Vec3(at.x - h.x, 0, at.z - h.z);
        way = way.lengthSqr() < 0.01 ? boss.forward() : way.normalize();
        double up = fight.floor(h) + 1.2 - h.y;
        return new Vec3(h.x, h.y + up, h.z).add(way.scale(Math.sqrt(Math.max(0.5, wide * wide - up * up))));
    }

    private void goesBack(Back b, Vec3 at) {
        ZaMoves.Move sent = b.sent.move;
        MoveAction a = new MoveAction(boss, sent, -1, null, null, fight.tick, MoveAction.Placement.FLYING);
        a.damageScale = PARTNER;
        double hurts = Mth.clamp(ZaDamage.trainerHit(sent.power(), TOTAL), LEAST, MOST);
        Vec3 from = edge(at);
        releases(sent, from);
        if (b.flew) {
            Vec3 way = at.add(0, 0.9, 0).subtract(from);
            int ticks = (int) Math.ceil(way.length() / BALL_SPEED) + 10;
            Vec3 velocity = way.length() < 0.2 ? boss.forward().scale(BALL_SPEED) : way.normalize().scale(BALL_SPEED);
            Shot s = hit(a, from, velocity, BALL_WIDE, ticks, hurts);
            flying.add(new Flying(s, false));
            tell(BALL, from, velocity, BALL_WIDE, ticks, sent.type(), s.id);
            return;
        }
        Vec3 foot = onFloor(boss.entity.position());
        Vec3 way = new Vec3(at.x - foot.x, 0, at.z - foot.z);
        Vec3 dir = way.lengthSqr() < 0.01 ? boss.forward() : way.normalize();
        int ticks = (int) Math.ceil(WAVE_RUNS / WAVE_SPEED);
        long born = fight.tick;
        Shot s = hit(a, foot.add(0, 0.5, 0), Vec3.ZERO, wide, ticks, hurts);
        s.where = box -> GuardShape.inWave(box.getCenter().x - foot.x, box.minY - foot.y, box.getCenter().z - foot.z, dir.x, dir.z,
                wide + (fight.tick - born) * WAVE_SPEED);
        flying.add(new Flying(s, true));
        tell(WAVE, foot, dir, wide, ticks, sent.type(), s.id);
    }

    @Override
    void drop() {
        opens();
        backs.clear();
        flying.clear();
        super.drop();
    }
}
