package dev.raiddenplus.megafight;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** How a Rogue Mega's move is staged in Legends Z-A. */
final class BossStage {
    private static final double FRAMES = 1.5;
    private static final int WARN = 24;
    private static final int FIXED = 9;
    private static final int WARN_DEADLY = 100;
    private static final int DEADLY = 200;
    private static final int LONGEST = 1200;
    private static final double RUSH_LIFE = 0.06;
    private static final double RUSH_WIDE = 1.5;
    private static final double BEAM_BLINK = 0.35;
    static final double SOON = 0.4;
    private static final Set<Integer> ROARS = Set.of(40);
    private static final Set<Integer> RANGED = Set.of(39, 46, 47);
    private static final Set<Integer> CLOSE = Set.of(37, 38, 41, 42, 54);
    private static final Pattern CHECK = Pattern.compile("DPSCheck_(?:[A-Z]_)?(\\w+?)_Start.*");

    private static final Pattern GUST = Pattern.compile("CharacterKnockbackSa#Power=(-?[\\d.]+)#RadiusOffset=([\\d.]+).*");
    private static final double SIGN = 2;

    final MoveAction action;
    final ZaBosses.Stage stage;
    private final MegaFight fight;
    private final String to;
    private final long started;
    private double part;
    private int frame, hold;
    private boolean charging;
    private final Set<Integer> held = new HashSet<>();
    private final Map<Integer, Vec3> fixed = new HashMap<>();
    private boolean hidden, let, rushing;
    private ZaBosses.@Nullable Step step;
    private Vec3 stepFrom = Vec3.ZERO;
    private Vec3 stepTo = Vec3.ZERO;

    BossStage(MegaFight fight, MoveAction action, ZaBosses.Stage stage, String to) {
        this.fight = fight;
        this.action = action;
        this.stage = stage;
        this.to = to;
        this.started = fight.tick;
    }

    private static final int HYPER_BEAM = 63;
    private static final float LOOKS = 12;

    private void looks() {
        if (hidden || action.move.num() % MegaFight.BOSS_VERSION != HYPER_BEAM) return;
        Vec3 at = beamTo != null && frame < beamUntil ? beamTo : fight.feet(action);
        float to = at == null ? Float.NaN : action.user.yawTo(at);
        float now = action.user.entity.getYRot();
        if (!Float.isNaN(to)) action.user.faceYaw(now + Mth.clamp(Mth.wrapDegrees(to - now), -LOOKS, LOOKS));
    }

    private static final int DRACO_METEOR = 434;
    private static final int FALLS = 17;
    private static final double SKY = 21;
    private static final double ASIDE = 12;
    private final Set<Integer> fallen = new HashSet<>();

    private void meteors() {
        for (int i = 0; i < stage.shots().size(); i++) {
            ZaBosses.Shoot s = stage.shots().get(i);
            ZaBosses.Def def = ZaBosses.def(s.shot());
            if (def == null || def.speed() <= 0 || def.land() <= 0 || fallen.contains(i) || !on(s.when())) continue;
            int left = until(s.frame());
            if (left <= 0 || left > (s.point().isEmpty() ? FIXED : FALLS)) continue;
            fallen.add(i);
            Vec3 at = target(s);
            Vec3 from = new Vec3(at.x, fight.floor(at) + 1 + SKY, at.z).subtract(action.user.forward().scale(ASIDE));
            fight.fx(MegaFightNet.FX_SHOT, action, -1 - i - action.id * 64, from,
                    new Vec3(at.x, fight.floor(at) + 1, at.z).subtract(from).scale(1.0 / left), 1, left, 0, 0);
        }
    }

    private @Nullable Vec3 beamTo;
    private int beamUntil;
    private static final int BEAM_FRAMES = 40;

    boolean tick() {
        looks();
        if (action.move.num() % MegaFight.BOSS_VERSION == DRACO_METEOR) meteors();
        part += FRAMES * (flight != null ? flightPace : 1);
        while (part >= 1) {
            part--;
            if (!advance()) return finish();
            if (fight.over || action.user.action != action) return true;
        }
        return fight.tick - started > LONGEST && finish();
    }

    private boolean advance() {
        if (action.user.sliding(fight.tick)) return true;
        if (rushing) {
            rushing = false;
            fight.rushed(action);
        }
        for (ZaBosses.Jump j : stage.jumps()) {
            if (!j.in().has(frame) || !on(j.in().when()) || !j.tag().isEmpty() && !fight.bossTag(j.tag()) || j.to() == frame) continue;
            if (hidden && !inside(stage.gone(), j.to())) reappear();
            frame = j.to();
            hold = 0;
            break;
        }
        if (hold > 0) {
            hold--;
            if (hold == 0) {
                if (charging) fight.checkOver();
                charging = false;
                frame++;
            }
            return true;
        }
        if (frame >= stage.end()) return false;
        boolean gone = inside(stage.gone(), frame);
        if (gone && !hidden) {
            hidden = true;
            if (FLOWN.contains(action.move.num() % MegaFight.BOSS_VERSION)) {
                takeOff();
            } else {
                fight.bossGone(action.user, true);
            }
        } else if (!gone && hidden) {
            reappear();
        }
        if (flight != null) fly();
        for (ZaBosses.Tag t : stage.tags()) {
            if (t.frame() == frame && on(t.when())) tag(t);
        }
        for (ZaBosses.Turn t : stage.turns()) {
            if (t.from() == frame && on(t.when())) fight.turn(action, t.degrees(), (int) Math.round((t.to() - t.from()) / FRAMES));
        }
        steps();
        for (ZaBosses.Shoot s : stage.shots()) {
            if (s.frame() == frame && on(s.when())) shoot(s);
        }
        for (ZaBosses.Anim n : stage.anims()) {
            if (n.frame() == frame && on(n.when())) anim(n.id());
        }
        ZaBosses.Hold stop = held.contains(frame) ? null : holdAt(frame);
        if (stop != null) {
            held.add(frame);
            boolean charge = stop.charge();
            hold = charge ? action.move.chargeFrames() : action.move.loopFrames();
            charging = charge && hold > 0;
            if (charging && let) {
                let = false;
                fight.stageCharges(action, (int) Math.ceil(hold / FRAMES));
            }
            if (hold > 0) return true;
        }
        frame++;
        return true;
    }

    private static final Set<Integer> FLOWN = Set.of(19, 340, 407, 560);
    private static final int DRAGON_RUSH = 407;
    private static final double OVERHEAD = 14;
    private static final double UP_BY = 0.2;
    private static final double DOWN_FROM = 0.71;
    private static final double DOWN_BY = 0.84;
    private static final double FASTEST = 1.1;
    private static final double HOP = 7;
    private static final double FOLLOWS = 0.6;
    private static final int LEAST_FLIGHT = 16;
    private ZaBosses.@Nullable Span flight;
    private Vec3 flownFrom = Vec3.ZERO;
    private Vec3 flownTo = Vec3.ZERO;
    private double flightPace = 1;

    private void takeOff() {
        for (ZaBosses.Span g : stage.gone()) {
            if (g.has(frame) && on(g.when())) flight = g;
        }
        if (flight == null) return;
        action.user.gone = true;
        flownFrom = action.user.entity.position();
        flownTo = fight.landing(action.user, comesBack());
        double own = Math.max(1, flight.to() - flight.from()) / FRAMES;
        double ticks = Math.max(LEAST_FLIGHT, flownFrom.distanceTo(flownTo) / FASTEST);
        flightPace = Math.min(1, own / ticks);
    }

    private void fly() {
        double k = Mth.clamp((frame + Math.min(1, part) - flight.from()) / Math.max(1, flight.to() - flight.from()), 0, 1);
        if (k < FOLLOWS) flownTo = fight.landing(action.user, comesBack());
        if (action.move.num() % MegaFight.BOSS_VERSION == DRAGON_RUSH) {
            double up = Math.min(1, k / UP_BY);
            double over = Mth.clamp((k - UP_BY) / (FOLLOWS - UP_BY), 0, 1);
            double down = Mth.clamp((k - DOWN_FROM) / (DOWN_BY - DOWN_FROM), 0, 1);
            Vec3 at = flownFrom.lerp(flownTo, over * over * (3 - 2 * over));
            fight.stepTo(action.user, new Vec3(at.x, at.y + OVERHEAD * (1 - (1 - up) * (1 - up)) * (1 - down * down), at.z));
            return;
        }
        if (comesBack() != null) k = Math.min(1, k / DOWN_BY);
        double across = k * k * (3 - 2 * k);
        double rise = flownTo.y - flownFrom.y;
        double y = rise > 3 ? flownFrom.y + rise * Math.sin(k * Math.PI / 2) : flownFrom.y + rise * k + 4 * HOP * k * (1 - k);
        Vec3 flat = flownFrom.lerp(flownTo, across);
        fight.stepTo(action.user, new Vec3(flat.x, y, flat.z));
    }

    private void land() {
        flight = null;
        flightPace = 1;
        action.user.gone = false;
    }

    private void steps() {
        for (ZaBosses.Step s : stage.steps()) {
            if (s.from() != frame || !on(s.when()) || !s.along() && s.to() - s.from() <= 1) continue;
            step = s;
            stepFrom = action.user.entity.position();
            stepTo = fight.stepped(stepFrom, s.by(), s.along());
        }
        if (step == null) return;
        double on = Mth.clamp((frame + 1 - step.from()) / (double) Math.max(1, step.to() - step.from()), 0, 1);
        fight.stepTo(action.user, stepFrom.lerp(stepTo, on));
        if (on >= 1) step = null;
    }

    private boolean on(String when) {
        if (when.isEmpty()) return true;
        for (String tag : when.split("\\+")) {
            if (!fight.bossTag(tag)) return false;
        }
        return true;
    }

    private @Nullable ZaBosses.Hold holdAt(int at) {
        for (ZaBosses.Hold h : stage.holds()) {
            if (h.frame() == at && on(h.when())) return h;
        }
        return null;
    }

    private boolean finish() {
        if (hidden) reappear();
        settle();
        fight.checkOver();
        return true;
    }

    void drop() {
        if (flight != null) {
            hidden = false;
            land();
            action.user.aloft = false;
        } else if (hidden) {
            hidden = false;
            fight.bossGone(action.user, false);
        }
        settle();
        fight.checkOver();
    }

    private void settle() {
        if (action.user == fight.boss) {
            fight.wardOver();
            for (ZaBosses.Tag t : stage.tags()) {
                if (t.tag().equals(MegaFight.UNTOUCHABLE)) fight.bossTag(t.tag(), false);
            }
        }
        if (!stage.steps().isEmpty()) action.user.aloft = false;
    }

    int looksAgain = Integer.MAX_VALUE;

    boolean faces() {
        return !fight.turning(action) && (frame >= looksAgain || (stage.face().isEmpty() ? !let : inside(stage.face(), frame) || charging));
    }

    private boolean inside(List<ZaBosses.Span> spans, int frame) {
        for (ZaBosses.Span s : spans) {
            if (s.has(frame) && on(s.when())) return true;
        }
        return false;
    }

    private void reappear() {
        hidden = false;
        if (!stage.steps().isEmpty()) {
            fight.bossGone(action.user, false);
            return;
        }
        if (flight != null) {
            Vec3 at = flownTo;
            land();
            fight.bossAt(action.user, at);
            return;
        }
        fight.bossAt(action.user, comesBack());
        fight.bossGone(action.user, false);
    }

    private Vec3 comesBack() {
        Vec3 at = null;
        for (ZaBosses.Span g : stage.gone()) {
            if (g.from() > frame || g.to() < frame - 1 || !on(g.when())) continue;
            for (ZaBosses.Shoot s : stage.shots()) {
                if (g.has(s.frame()) && !s.point().isEmpty() && on(s.when())) at = fight.arenaPoint(stage.arena(), s.point());
            }
        }
        if (at == null && !to.isEmpty()) at = fight.arenaPoint("", to);
        for (ZaBosses.Shoot s : stage.shots()) {
            if (at == null && flight != null && flight.has(s.frame()) && s.point().isEmpty() && on(s.when()) && fixed.containsKey(s.frame())
                    && !leaves(s, ZaBosses.def(s.shot())))
                at = fixed.get(s.frame());
        }
        return at == null ? fight.beside(action) : at;
    }

    private void tag(ZaBosses.Tag t) {
        if (action.user != fight.boss) return;
        Matcher check = CHECK.matcher(t.tag());
        if (check.matches()) {
            if (t.add()) fight.check("DPSCheck_" + check.group(1) + "_Success");
            return;
        }
        Matcher gust = GUST.matcher(t.tag());
        if (gust.matches()) {
            if (t.add()) {
                fight.gust(action, action.user.entity.position(), Double.parseDouble(gust.group(1)), Double.parseDouble(gust.group(2)));
            }
            return;
        }
        if (t.add() && t.tag().equals("MegaWazaPhaze")) fight.bigStarted();
        fight.bossTag(t.tag(), t.add());
    }

    private void anim(int id) {
        if (ROARS.contains(id)) {
            if (action.user == fight.boss) fight.bossRoars();
        } else {
            int look = MegaActs.look(id);
            if (look != 0) fight.act(action.user, look, action.loopTicks(), (int) Math.round(MegaActs.STRIKE * 20));
        }
        if (RANGED.contains(id)) {
            fight.bodyAnim(action.user, MegaFightAnims.RELEASE_SPECIAL);
        } else if (CLOSE.contains(id)) {
            fight.bodyAnim(action.user, MegaFightAnims.RELEASE_PHYSICAL);
        }
    }

    private void shoot(ZaBosses.Shoot s) {
        ZaBosses.Def def = ZaBosses.def(s.shot());
        if (def == null || leaves(s, def)) return;
        if (def.moves() == ZaBosses.Def.RAY && def.life() > 0 && def.life() <= BEAM_BLINK) {
            for (ZaBosses.Hold h : stage.holds()) {
                if (!h.charge() && h.frame() >= s.frame() && h.frame() <= s.frame() + 2 && on(h.when())) {
                    def = def.lasting(Math.max(def.life(), action.move.loopFrames() / 30.0));
                    break;
                }
            }
        }
        if (!let) {
            let = true;
            fight.stageReleased(action);
        }
        Vec3 from = from(s);
        Vec3 at = target(s);
        beamTo = at;
        beamUntil = frame + BEAM_FRAMES;
        if (!def.thing().isEmpty() && fight.puts(action, def, at)) return;
        boolean round = !stage.turns().isEmpty() && s.point().isEmpty();
        if (round && def.moves() == ZaBosses.Def.RAY) {
            at = from.add(action.user.forward().scale(10));
            if (!def.hurts()) def = def.lasting(SIGN);
        } else if (def.moves() == ZaBosses.Def.RAY && s.point().isEmpty()) {
            at = at.add(0, 1.1, 0);
        }
        if (rushes(def)) {
            if (hidden) action.user.entity.setInvisible(false);
            rushing = fight.rush(action, def, at);
            return;
        }
        List<Vec3> several = s.point().isEmpty() ? fight.several(to) : List.of();
        if (!several.isEmpty()) {
            for (Vec3 each : several) {
                fight.shoot(action, def, from, each, action.user.forward(), true);
            }
            return;
        }
        for (int i = 0; i < s.count(); i++) {
            Vec3 turn = s.turn().add(s.first()).add(s.step().scale(i));
            if (def.speed() > 0 && turn.x >= 80) {
                Vec3 over = new Vec3(at.x, fight.floor(at) + 1, at.z);
                fight.shoot(action, def, over, over, new Vec3(0, -1, 0), true);
            } else {
                fight.shoot(action, def, from, place(s, def, from, at, turn), turn(at.subtract(from), turn), true);
            }
        }
    }

    private boolean rushes(ZaBosses.Def def) {
        return def.life() > 0 && def.life() <= RUSH_LIFE && def.radius() >= RUSH_WIDE && def.hurts() && def.moves() != ZaBosses.Def.RAY
                && (def.speed() > 0 || action.move.num() == MegaFight.TAKE_DOWN);
    }

    static boolean rushes(@Nullable ZaMoves.Bullet b) {
        return b != null && b.velocity() > 0 && b.seconds() <= RUSH_LIFE && b.radius() >= RUSH_WIDE;
    }

    private boolean leaves(ZaBosses.Shoot s, @Nullable ZaBosses.Def def) {
        if (!inside(stage.gone(), s.frame())) return false;
        for (int i = 0; def != null && i < 4; i++) {
            if (def.hurts()) return false;
            def = ZaBosses.def(def.land() > 0 ? def.land() : def.child());
        }
        return true;
    }

    private boolean targeted(ZaBosses.Shoot s) {
        return inside(stage.gone(), s.frame()) || !s.point().isEmpty() || action.move.origin() == 1 || action.move.origin() == 5;
    }

    private Vec3 place(ZaBosses.Shoot s, ZaBosses.Def def, Vec3 from, Vec3 at, Vec3 turn) {
        if (def.speed() > 0) return from;
        if (targeted(s)) return at;
        Combatant b = action.user;
        Vec3 ahead = turn(b.forward(), new Vec3(0, turn.y, 0));
        Vec3 right = new Vec3(-ahead.z, 0, ahead.x);
        ZaMoves.Move m = action.move;
        Vec3 off = s.offset().add(m.offX(), m.offY(), m.offZ());
        boolean origin = s.from().equals("origin");
        double out = off.z + (origin && off.z == 0 ? 0 : b.halfWidth());
        return b.entity.position().add(ahead.scale(out)).add(right.scale(off.x)).add(0, 0.5, 0);
    }

    private Vec3 from(ZaBosses.Shoot s) {
        Combatant b = action.user;
        if (s.from().equals("origin")) return b.entity.position().add(0, 0.5 + s.offset().y, 0);
        Vec3 right = new Vec3(-b.forward().z, 0, b.forward().x);
        return b.centre()
                .add(b.forward().scale(b.halfWidth() * 0.9 + s.offset().z))
                .add(right.scale(s.offset().x))
                .add(0, b.entity.getBbHeight() * 0.2 + s.offset().y, 0);
    }

    private Vec3 target(ZaBosses.Shoot s) {
        Vec3 point = s.point().isEmpty() ? null : fight.arenaPoint(stage.arena(), s.point());
        if (point != null) return point;
        Vec3 at = fixed.get(s.frame());
        return at != null ? at : fight.feet(action);
    }

    static Vec3 turn(Vec3 dir, Vec3 by) {
        if (dir.lengthSqr() < 1.0E-8) dir = new Vec3(0, 0, 1);
        dir = dir.normalize();
        double yaw = Math.atan2(-dir.x, dir.z) + Math.toRadians(by.y);
        double pitch = Math.asin(Mth.clamp(-dir.y, -1, 1)) + Math.toRadians(by.x);
        return new Vec3(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch));
    }

    private int until(int at) {
        if (at < frame) return -1;
        double frames = at - frame + hold;
        int last = -1;
        for (ZaBosses.Hold h : stage.holds()) {
            if (h.frame() != last && h.frame() >= frame && h.frame() < at && !held.contains(h.frame()) && on(h.when())) {
                last = h.frame();
                frames += h.charge() ? action.move.chargeFrames() : action.move.loopFrames();
            }
        }
        for (ZaBosses.Jump j : stage.jumps()) {
            if (j.in().from() > frame && j.in().from() <= at && j.to() > at && on(j.in().when())
                    && (j.tag().isEmpty() || fight.bossTag(j.tag())))
                return -1;
        }
        return (int) Math.ceil(frames / FRAMES);
    }

    List<MegaFightNet.Mark> marks() {
        List<MegaFightNet.Mark> out = new ArrayList<>();
        int i = 0;
        for (ZaBosses.Shoot s : stage.shots()) {
            i++;
            if (!on(s.when()) || !stage.turns().isEmpty() && s.point().isEmpty()) continue;
            int left = until(s.frame());
            ZaBosses.Def def = left < 0 || left > WARN_DEADLY || leaves(s, ZaBosses.def(s.shot())) ? null : ZaBosses.def(s.shot());
            int warn = def != null && def.trainer() >= DEADLY && !s.point().isEmpty() ? WARN_DEADLY : WARN;
            if (def == null || left > warn) continue;
            if (left <= FIXED && s.point().isEmpty()) fixed.computeIfAbsent(s.frame(), f -> fight.feet(action));
            if (!def.thing().isEmpty()) continue;
            double wide = fight.cells() ? fight.reach(action, def) : widest(def);
            if (wide < 0.3 || def.special() != null && def.special().traces()) continue;
            Vec3 from = from(s);
            Vec3 at = target(s);
            int id = action.id * 256 + 8 + i;
            if (def.special() != null && def.special().band() != null) {
                Vec3 way = MegaFight.across(def.special().band());
                Vec3 foot = at.subtract(way.scale(fight.half(def) + wide));
                out.add(new MegaFightNet.Mark(id * 8, MegaFightNet.MARK_LINE, (float) foot.x, (float) fight.floor(at), (float) foot.z,
                        (float) wide, (float) way.x, (float) way.z, (float) (2 * (fight.half(def) + wide)), warn - left, warn));
                continue;
            }
            List<Vec3> several = s.point().isEmpty() ? fight.several(to) : List.of();
            for (int n = 0; n < several.size(); n++) {
                Vec3 c = several.get(n);
                out.add(new MegaFightNet.Mark(id * 8 + n, MegaFightNet.MARK_RING, (float) c.x, (float) fight.floor(c), (float) c.z,
                        (float) wide, 0, 0, 0, warn - left, warn));
            }
            if (!several.isEmpty()) continue;
            for (int n = 0; n < Math.min(s.count(), 8); n++) {
                Vec3 turn = s.turn().add(s.first()).add(s.step().scale(n));
                if (def.speed() > 0 && def.moves() != ZaBosses.Def.RAY) {
                    Vec3 dir = turn(at.subtract(from), turn);
                    Vec3 flat = new Vec3(dir.x, 0, dir.z);
                    if (flat.lengthSqr() < 0.01 || def.homing() > 0) continue;
                    flat = flat.normalize();
                    Vec3 foot = action.user.entity.position();
                    double length = Math.min(def.speed() * def.seconds(), 24);
                    if (rushes(def)) {
                        length = fight.rushes(action, at) + fight.ahead(action);
                        wide = Math.max(wide, action.user.halfWidth() + 0.3);
                    }
                    out.add(new MegaFightNet.Mark(id * 8 + n, MegaFightNet.MARK_LINE, (float) foot.x, (float) foot.y, (float) foot.z,
                            (float) wide, (float) flat.x, (float) flat.z, (float) length, warn - left, warn));
                } else if (goesOn(def) instanceof ZaBosses.Def wave && place(s, def, from, at, turn).y - fight.floor(at) < LOW) {
                    Vec3 dir = turn(at.subtract(from), turn);
                    Vec3 flat = new Vec3(dir.x, 0, dir.z);
                    Vec3 foot = action.user.entity.position();
                    if (flat.lengthSqr() < 0.01) continue;
                    flat = flat.normalize();
                    boolean ray = def.moves() == ZaBosses.Def.RAY;
                    double half = Math.max(0.5, ray ? wide : fight.reach(action, wave));
                    double length = ray ? wave.height() : wave.speed() * wave.seconds() + action.user.halfWidth();
                    out.add(new MegaFightNet.Mark(id * 8 + n, MegaFightNet.MARK_LINE, (float) foot.x, (float) fight.floor(foot),
                            (float) foot.z, (float) half, (float) flat.x, (float) flat.z, (float) Math.min(length, 2 * fight.wallRadius),
                            warn - left, warn));
                } else {
                    Vec3 c = def.speed() > 0 ? at : place(s, def, from, at, turn);
                    out.add(new MegaFightNet.Mark(id * 8 + n, MegaFightNet.MARK_RING, (float) c.x, (float) fight.floor(c), (float) c.z,
                            (float) Math.min(wide, fight.wallRadius), 0, 0, 0, warn - left, warn));
                }
            }
        }
        return out;
    }

    private static final double LOW = 6;

    private static @Nullable ZaBosses.Def goesOn(ZaBosses.Def def) {
        if (def.moves() == ZaBosses.Def.RAY && def.speed() > 0) return def.hurts() && def.height() > 5 ? def : null;
        ZaBosses.Def next = def.speed() == 0 && !def.hurts() && def.now() ? ZaBosses.def(def.child()) : null;
        return next != null && next.hurts() && next.speed() > 0 && next.homing() == 0 && next.moves() != ZaBosses.Def.RAY
                && next.radius() > 0.3 ? next : null;
    }

    static double widest(@Nullable ZaBosses.Def def) {
        double r = 0;
        for (int i = 0; def != null && i < 4; i++) {
            if (def.hurts() || def.land() == 0 && def.child() == 0) r = Math.max(r, def.radius() * (def.over() < 1 ? def.grows() : 1));
            def = def.land() > 0 ? ZaBosses.def(def.land()) : def.now() || def.every() < SOON ? ZaBosses.def(def.child()) : null;
        }
        return r;
    }
}
