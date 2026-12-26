package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;

/** Mega Alakazam's Teleport, beside its attacks. */
final class TeleportAct extends MindAct {
    static final int READY = 1;
    static final int RESTS = 2;
    static final int GOES = 3;
    static final int COMES = 4;
    static final int LASTS = 400;
    static final int REST = 70;
    static final int GONE = 9;
    static final int SETTLES = 16;
    private static final double FAR = 8;
    private static final double CLEAR = 5;
    private static final int AHEAD = 3;
    private static final int TRIES = 40;

    private final Set<MoveAction> slipped = new HashSet<>();
    private long ready = fight.tick + 20;
    private long back = -1;
    private boolean shown;
    private Vec3 spot = Vec3.ZERO;

    TeleportAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AROUND_USER);
        says(move);
        charges(move);
        fight.pose(boss, "teleport", MegaFightAnims.STATUS);
        begins(RESTS, boss.entity.position(), Vec3.ZERO, 0, 20, 0, 0);
    }

    private boolean can() {
        return back < 0 && fight.tick >= ready && !fight.bossBusy();
    }

    @Override
    boolean evades(Shot hit) {
        if (slipped.contains(hit.action)) return true;
        if (!can()) return false;
        goes(hit.action);
        return true;
    }

    private void goes(MoveAction from) {
        slipped.add(from);
        Vec3 was = boss.entity.position();
        spot = elsewhere(was);
        back = fight.tick + GONE;
        ready = back + REST;
        shown = false;
        fight.bossWaits(GONE + SETTLES);
        boss.stopSlide();
        boss.gone = true;
        boss.entity.setInvisible(true);
        releases(move, boss.centre());
        tell(GOES, was, spot.subtract(was), boss.entity.getBbHeight(), GONE, 0, 0);
    }

    private Vec3 elsewhere(Vec3 was) {
        Vec3 best = was;
        double most = -1;
        for (int i = 0; i < TRIES; i++) {
            double turn = fight.random.nextDouble() * Math.PI * 2;
            double out = Math.sqrt(fight.random.nextDouble()) * (fight.wallRadius - boss.halfWidth() - 2);
            Vec3 at = fight.inside(fight.wallCentre.add(Math.cos(turn) * out, 0, Math.sin(turn) * out), boss.halfWidth());
            double room = at.subtract(was).horizontalDistance() - FAR + CLEAR;
            for (Fighter f : fight.fighters.values()) {
                Vec3 p = fight.standing(f);
                if (p != null) room = Math.min(room, p.subtract(at).horizontalDistance() - boss.halfWidth());
                Combatant c = f.active();
                if (c != null) {
                    room = Math.min(room,
                            c.entity.position().subtract(at).horizontalDistance() - boss.halfWidth() - c.halfWidth() + CLEAR - 1);
                }
            }
            if (room >= CLEAR) return at;
            if (room > most) {
                most = room;
                best = at;
            }
        }
        return best;
    }

    @Override
    boolean step() {
        age++;
        if (back >= 0) {
            if (fight.tick == back - GONE + 2) fight.stepTo(boss, spot);
            if (fight.tick < back) return false;
            back = -1;
            seen();
            Vec3 at = null;
            for (Fighter f : fight.fighters.values()) {
                if (at == null) at = fight.standing(f);
            }
            if (at != null) boss.face(at);
            sound(boss.centre(), MegaFightSounds.release(move, true), 0.8, 1.15);
            tell(COMES, spot, Vec3.ZERO, boss.entity.getBbHeight(), REST, 0, 0);
            return false;
        }
        if (can()) {
            for (Shot s : fight.shots()) {
                if (!s.flies || s.spent || s.action.user.owner == null || s.action.turned() || slipped.contains(s.action)) continue;
                if (boss.box().inflate(s.radius).clip(s.pos, s.pos.add(s.velocity.scale(AHEAD))).isEmpty()) continue;
                goes(s.action);
                return false;
            }
        }
        if (can() != shown) {
            shown = !shown;
            tell(shown ? READY : RESTS, boss.entity.position(), Vec3.ZERO, 0, shown ? LASTS : (int) Math.max(1, ready - fight.tick), 0, 0);
        }
        if (age < LASTS) return false;
        drop();
        return true;
    }

    private void seen() {
        boss.gone = false;
        boss.entity.setInvisible(false);
    }

    @Override
    void drop() {
        if (back >= 0) {
            fight.stepTo(boss, spot);
            seen();
        }
        back = -1;
        slipped.clear();
        super.drop();
    }
}
