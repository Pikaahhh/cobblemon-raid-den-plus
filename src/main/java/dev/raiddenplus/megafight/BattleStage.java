package dev.raiddenplus.megafight;

import dev.raiddenplus.maxmove.MaxMoveFx;
import dev.raiddenplus.maxmove.MaxMoveFx.Body;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** One use of a battle move laid out in time and place before it begins: when it's let go, its hit volumes, who is hit when, and how its
 * user moves. */
final class BattleStage {
    enum Result {
        HIT, MISS, BLOCKED
    }

    record Target(Body body, Result result) {
    }

    record Hit(double at, int target, double[] point) {
    }

    private static final double BEAMS = BattleMove.BEAMS;
    private static final double RISES = BattleMove.RISES;
    private static final double PLACED = BattleMove.PLACED;
    private static final double TOP = 0.9;
    private static final double FACE = 0.85;
    private static final double CHEST = 0.68;
    private static final double ORDINARY = 4.6;
    private static final double HANGS = 1;

    final BattleMove move;
    final double hit, release;
    private final double due;
    final double loop;
    final int turn;
    final List<HandFx.Shot> shots = new ArrayList<>();
    final List<Hit> hits = new ArrayList<>();
    double[] spot;
    double radius;
    boolean beside;
    UserPath path, carried;
    UserPath[] struck = {};
    Function<Body, UserPath> everyone;
    UserPath own;
    boolean lifts;
    private boolean holds;
    final double lead;
    private final double gathers;
    private final boolean apart, whole;
    private boolean strikes;

    private final Body user;
    private final List<Target> on;

    BattleStage(BattleMove m, double radius, Body user, List<Target> targets, Body foe, double hit, int turn, int times) {
        move = m;
        this.user = user;
        on = targets;
        this.hit = hit;
        boolean leaves = m.user().leaves() && m.waits();
        this.turn = turn;
        apart = BattleParts.apart(m.id()) && turn != UserPath.WHOLE;
        if (apart && turn == UserPath.GO && BattleParts.LINGERS.contains(m.id())) turn = UserPath.WHOLE;
        whole = turn != UserPath.GO;
        gathers = BattleParts.gathers(m, null);
        lead = turn == UserPath.COME && !leaves && !apart ? BattleParts.lead(gathers) : 0;
        int goes = turn == UserPath.COME && !leaves ? UserPath.WHOLE : turn;
        double set = goes == turn ? m.release() : -1;
        boolean alone = targets.isEmpty();
        Target first = alone ? new Target(user, Result.HIT) : targets.getFirst();
        Body faces = !alone ? first.body : foe;
        double[] to = way(user, faces);
        double[] mouth = mouth(user, to, level());
        double base = m.radius(radius, user, first.body);
        double gap = alone ? 0 : gap(user, first.body);
        double waits = m.goes() == BattleMove.Goes.BETWEEN ? m.later() : 0;
        boolean lingers = turn == UserPath.COME && BattleParts.LINGERS.contains(m.id());
        release = lingers ? 0.1 : m.letGo(hit, gap, alone, set);
        due = lingers ? release : set >= 0 ? set : m.letGo(m.hitAt(ORDINARY), ORDINARY, alone, set);
        double flight = Math.max(0.05, hit - release - waits);
        this.radius = base;
        path = turn == UserPath.GO && !leaves ? null
                : UserPath.of(m, user, faces, hit, release, goes, alone || first.result != Result.MISS, alone || first.result == Result.HIT,
                        Math.max(1, times > 0 ? times : m.n()));
        if (m.carry() && !alone && path != null) carried = UserPath.carried(m, user, first.body, hit, goes);
        if (turn == UserPath.GO) {
            loop = apart ? 0.5 : 0;
            if (apart || m.carry() && !alone) spot = first.body.feet();
            return;
        }
        if (lingers) {
            path = carried = null;
            loop = 0.5;
            spot = user.feet();
            return;
        }
        spot = alone && m.goes() == BattleMove.Goes.FIELD && foe != null ? foe.feet() : first.body.feet();
        strikes = m.goes() == BattleMove.Goes.CONTACT && !alone;
        beside = strikes && (path == null || turnsBack());
        if (m.lift() > 0 && !alone && first.result == Result.HIT && carried == null) {
            lifts = true;
            carried = UserPath.lifted(m.lift(), user, first.body, release, release + Math.max(m.life(), HANGS) + 0.25);
        } else if (m.twirls() && TargetMoves.of(m) == null && !alone && first.result == Result.HIT && carried == null) {
            lifts = true;
            carried = UserPath.twirled(user, first.body, hit);
        }
        int often = Math.max(1, times > 0 ? times : m.n());
        TargetMoves.Does does = carried == null ? TargetMoves.of(m) : null;
        if (does != null) {
            struck = new UserPath[targets.size()];
            for (int i = 0; i < struck.length; i++) {
                if (targets.get(i).result == Result.HIT) {
                    struck[i] = TargetMoves.path(does, user, targets.get(i).body, hit + (often - 1) * m.every());
                }
            }
            if (does.all()) {
                everyone = b -> TargetMoves.path(does, user, b, hit);
            } else if (alone && path == null && (m.goes() == BattleMove.Goes.SELF || m.goes() == BattleMove.Goes.ALLY)) {
                own = TargetMoves.path(does, faces == null ? user : faces, user, hit);
            }
            holds = does.stays();
        }
        loop = Math.max(Math.max(0.3, waits), Math.max(m.life(), (often - 1) * m.every()));
        for (int n = 0; n < often; n++) {
            double later = n * m.every();
            double[] aside = spread(m.spread(), n, often);
            switch (m.goes()) {
                case FIELD -> {
                    double[] at = field(user, faces, to);
                    placed(release + later, at[0] + aside[0], at[1] + 0.5, at[2] + aside[1], base, m.life(), 0, user);
                }
                case SELF -> placed(release + later, user.x() + aside[0], user.y() + 0.5, user.z() + aside[1], base, m.life(), 1, user);
                case AROUND -> {
                    double reach = alone ? base : BattleMove.round(base, user, first.body);
                    placed(release + later, user.x(), user.y() + 0.5, user.z(), reach, m.life(), 1, user);
                }
                case WAVE, LINE -> {
                    if (move.from().equals("palm")) {
                        palm(release + later, first, to, base);
                        break;
                    }
                    double off = first.result == Result.MISS ? first.body.w() / 2 + base + 0.4 : 0;
                    double[] end = {first.body.x() - to[1] * off, mouth[1] + (m.goes() == BattleMove.Goes.WAVE ? first.body.y() - user.y()
                            : first.body.y() + first.body.h() / 2 - mouth[1]), first.body.z() + to[0] * off};
                    double[] go = {end[0] - mouth[0], m.goes() == BattleMove.Goes.WAVE ? end[1] - mouth[1] : 0, end[2] - mouth[2]};
                    if (m.goes() == BattleMove.Goes.LINE) {
                        double far = Math.hypot(go[0], go[2]);
                        double on = (far + first.body.w() / 2 + 1) / Math.max(0.1, far);
                        double life = BEAMS + m.life();
                        double down = move.from().isEmpty() ? 0 : first.body.y() + first.body.h() / 2 - mouth[1];
                        for (int i = move.from().equals("cannons") ? 2 : 1; i > 0; i--) {
                            shot(release + later, mouth.clone(), new double[]{go[0] * on / life, down * on / life, go[2] * on / life}, base,
                                    life, -1, user);
                        }
                    } else {
                        double near = Math.max(0.1,
                                (Math.hypot(go[0], go[2]) - first.body.w() / 2) / Math.max(0.1, Math.hypot(go[0], go[2]))) / flight;
                        shot(release + later, mouth.clone(), new double[]{go[0] * near, go[1] * near, go[2] * near}, base,
                                flight * (off > 0 ? 1.5 : 1), off > 0 ? -1 : hit + later, user);
                    }
                }
                default -> {
                    for (Target t : alone ? List.of(first) : targets) {
                        one(t, later, aside, to, mouth, base, flight);
                    }
                }
            }
            for (int i = 0; i < targets.size(); i++) {
                Target t = targets.get(i);
                if (t.result == Result.HIT && m.goes() != BattleMove.Goes.FIELD && m.goes() != BattleMove.Goes.SELF) {
                    hits.add(new Hit(hit + later, i, front(t.body, side() > 0 ? to : new double[]{-to[0], -to[1]}, aside)));
                }
            }
            if (alone && m.goes() != BattleMove.Goes.FIELD) hits.add(new Hit(hit + later, -1, user.at(0.5)));
        }
    }

    void stay() {
        path = null;
        if (!lifts) carried = null;
        beside = strikes;
    }

    private boolean turnsBack() {
        return move.user() == BattleMove.Moves.SPIN && move.spin() != Math.rint(move.spin());
    }

    private int side() {
        return move.behind() ? -1 : 1;
    }

    private void one(Target t, double later, double[] aside, double[] to, double[] mouth, double r, double flight) {
        Body b = t.body;
        boolean misses = t.result == Result.MISS;
        boolean blocked = t.result == Result.BLOCKED;
        double off = misses ? b.w() / 2 + 0.8 : 0;
        double x = b.x() - to[1] * off + aside[0];
        double z = b.z() + to[0] * off + aside[1];
        double mid = b.y() + b.h() / 2;
        switch (move.goes()) {
            case CONTACT -> {
                if (blocked && move.user() != BattleMove.Moves.DIVES) return;
                double in = b == user ? 0 : b.w() * 0.3 * side();
                placed(hit - PLACED + later, x - to[0] * in, mid, z - to[1] * in, r, move.life(), 2, b);
            }
            case ON, ALLY -> {
                if (!misses && !blocked) placed(release + later, x, b.y() + 0.5, z, r, move.life(), 2, b);
            }
            case RISES -> placed(hit - RISES + later, x, b.y() + 0.5, z, r, move.life(), 2, b);
            case FALLS -> {
                double lands = !misses && Math.hypot(aside[0], aside[1]) <= b.w() / 2 ? b.y() + b.h() * TOP : b.y();
                if (move.plumb() && misses) {
                    double top = b.y() + b.h() * TOP + move.high();
                    double falls = flight * (top - lands) / move.high();
                    shot(release + later, new double[]{b.x() + aside[0], top, b.z() + aside[1]},
                            new double[]{(x - b.x() - aside[0]) / falls, -move.high() / flight, (z - b.z() - aside[1]) / falls}, r, falls,
                            -1, b);
                } else {
                    shot(release + later, new double[]{x, lands + move.high(), z}, new double[]{0, -move.high() / flight, 0}, r, flight,
                            misses ? -1 : hit + later, b);
                }
            }
            case THROWN -> {
                double[] from = mouth.clone();
                double[] at = {x - to[0] * b.w() * 0.4, mid, z - to[1] * b.w() * 0.4};
                double[] v = MaxMoveFx.mul(MaxMoveFx.sub(at, from), 1 / flight);
                shot(release + later, from, v, r, misses ? flight * 1.6 : flight, misses ? -1 : hit + later, user);
                if (move.bow() > 0) {
                    shots.getLast().bows(Math.min(move.bow(), 0.35 * Math.hypot(at[0] - from[0], at[2] - from[2])), flight);
                }
            }
            case BETWEEN -> {
                double[] mine = {user.x() + to[0] * user.w() * 0.4, user.y() + user.h() / 2, user.z() + to[1] * user.w() * 0.4};
                double[] its = {x - to[0] * b.w() * 0.4, mid, z - to[1] * b.w() * 0.4};
                if (misses || blocked) return;
                double over = move.way().equals("back") ? Math.max(0.2, MaxMoveFx.len(MaxMoveFx.sub(its, mine)) / move.v()) : flight;
                double[] there = MaxMoveFx.mul(MaxMoveFx.sub(its, mine), 1 / over);
                if (!move.way().equals("back")) {
                    shot(release + later + move.later(), mine, there, r, over, release + later + move.later() + over, user);
                }
                if (!move.way().equals("there")) shot(release + later, its, MaxMoveFx.mul(there, -1), r, over, release + later + over, b);
            }
            default -> {
            }
        }
    }

    private void palm(double at, Target t, double[] to, double r) {
        Body b = t.body;
        double off = t.result == Result.MISS ? b.w() / 2 + r + 0.4 : 0;
        double life = BEAMS + move.life();
        double in = b.h() > user.h() / 2 ? b.w() / 2 : 0;
        double out = Math.min(user.w() / 2 + 0.2, Math.hypot(b.x() - user.x(), b.z() - user.z()) / 2);
        double[] from = {user.x() + to[0] * out, user.y() + user.h() * level(), user.z() + to[1] * out};
        double[] end = {b.x() - to[1] * off - to[0] * in, b.y() + b.h() / 2, b.z() + to[0] * off - to[1] * in};
        shot(at, from, MaxMoveFx.mul(MaxMoveFx.sub(end, from), 1 / life), r, life, -1, user);
    }

    private void shot(double at, double[] from, double[] vel, double r, double life, double spent, Body ground) {
        HandFx.Shot s = new HandFx.Shot(-1 - shots.size(), at, from, vel, r, life, 0, ground.y(), false);
        s.spent = spent;
        s.ray = move.goes() == BattleMove.Goes.LINE && move.life() > 0.4;
        shots.add(s);
    }

    private void placed(double at, double x, double y, double z, double r, double life, int rider, Body on) {
        HandFx.Shot s = new HandFx.Shot(-1 - shots.size(), at, new double[]{x, y, z}, new double[3], r, life, 0, on.y(), true);
        if (rider == 1 && move.follow().equals("user") || rider == 2 && move.follow().equals("target"))
            s.rides(rider, x - on.x(), y - on.y(), z - on.z());
        shots.add(s);
    }

    private double[] field(Body user, Body foe, double[] to) {
        if (move.side().equals("own") || foe == null) {
            double out = move.side().equals("own") ? user.w() / 2 + 0.8 : 0;
            return new double[]{user.x() + to[0] * out, user.y(), user.z() + to[1] * out};
        }
        if (move.side().equals("foe")) return foe.feet();
        return new double[]{(user.x() + foe.x()) / 2, (user.y() + foe.y()) / 2, (user.z() + foe.z()) / 2};
    }

    private static double[] spread(double wide, int i, int n) {
        if (wide <= 0 || n < 2) return new double[2];
        double r = wide * Math.sqrt((double) i / (n - 1));
        double a = i * 2.39996;
        return new double[]{Math.cos(a) * r, Math.sin(a) * r};
    }

    static double[] way(Body from, Body to) {
        double dx = to == null ? 0 : to.x() - from.x();
        double dz = to == null ? 0 : to.z() - from.z();
        double n = Math.hypot(dx, dz);
        return n < 1e-3 ? new double[]{0, 1} : new double[]{dx / n, dz / n};
    }

    private double level() {
        return switch (move.from()) {
            case "", "cannons" -> 0.5;
            case "chest" -> CHEST;
            default -> FACE;
        };
    }

    private static double[] mouth(Body user, double[] to, double level) {
        double out = user.w() / 2 + 0.2;
        return new double[]{user.x() + to[0] * out, user.y() + user.h() * level, user.z() + to[1] * out};
    }

    private static double[] front(Body b, double[] to, double[] aside) {
        return new double[]{b.x() - to[0] * b.w() * 0.5 + aside[0], b.y() + b.h() / 2, b.z() - to[1] * b.w() * 0.5 + aside[1]};
    }

    static double gap(Body user, Body target) {
        return Math.max(0, Math.hypot(target.x() - user.x(), target.z() - user.z()) - (user.w() + target.w()) / 2 - 0.2);
    }

    private static final double FIELD_LEAST = 9;
    private static final double FIELD_MOST = 20;
    private static final double PAST = 4;
    private static final double PAST_TRAINER = 1.5;
    private static final double WITH = 14;

    static double[] ground(List<Body> all, List<double[]> trainers) {
        double x = 0;
        double y = 0;
        double z = 0;
        double out = FIELD_LEAST;
        for (Body b : all) {
            x += b.x() / all.size();
            y += b.y() / all.size();
            z += b.z() / all.size();
        }
        for (Body b : all) {
            out = Math.max(out, Math.hypot(b.x() - x, b.z() - z) + PAST);
        }
        for (double[] t : trainers) {
            double far = Math.hypot(t[0] - x, t[2] - z);
            if (far < WITH) out = Math.max(out, far + PAST_TRAINER);
        }
        return new double[]{x, y, z, Math.min(FIELD_MOST, out)};
    }

    HandFx.Use use(HandFx.Effect effect, long seed) {
        HandFx.Use u = new HandFx.Use(move.art(), 0, move.type(), false, false,
                move.goes() == BattleMove.Goes.AROUND || move.goes() == BattleMove.Goes.FIELD, seed, effect);
        u.staged = true;
        u.from = move.from();
        u.level = level();
        u.behind = move.behind();
        u.lifts = lifts;
        u.holds = holds;
        u.follows = move.follow().equals("target");
        u.spot = spot;
        u.radius = radius;
        u.beside = beside && !move.art().equals(move.id());
        u.stays = path != null && move.feet().equals("stay");
        u.part = turn;
        boolean leaves = move.user().leaves() && move.waits();
        if (!whole) {
            if (leaves) {
                u.charge = u.dropped = hit;
            } else if (apart) {
                u.charge = u.release = gathers;
                u.loop = loop;
            } else {
                u.settles(gathers);
            }
            return u;
        }
        u.lead = lead;
        u.apart = apart && turn == UserPath.COME;
        u.charge = u.release = lead + release;
        u.due = lead + due;
        u.loop = loop;
        u.back = turn == UserPath.COME && leaves;
        u.beam = move.goes() == BattleMove.Goes.LINE;
        u.shoots = u.beam || move.goes() == BattleMove.Goes.THROWN;
        for (HandFx.Shot s : shots) {
            u.shots.add(s.later(lead));
        }
        for (Hit h : hits) {
            double[] at = {lead + h.at, h.point[0], h.point[1], h.point[2]};
            if (h.target >= 0) {
                Body b = on.get(h.target).body;
                at = new double[]{at[0], at[1], at[2], at[3], b.x(), b.y(), b.z(), b.h(), b.w()};
            }
            u.hits.add(at);
        }
        if (path != null && path.dashAt >= 0) {
            u.dashAt = lead + path.dashAt;
            u.dashFor = path.dashFor;
            u.dashFrom = path.dashFrom;
            u.dashTo = path.dashTo;
            u.dashVia = path.dashVia;
        }
        if (path != null) u.door = path.door;
        return u;
    }
}
