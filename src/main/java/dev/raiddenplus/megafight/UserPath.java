package dev.raiddenplus.megafight;

import dev.raiddenplus.maxmove.MaxMoveFx.Body;

import java.util.ArrayList;
import java.util.List;

/** Where a Pokémon is drawn while it uses a move. */
final class UserPath {
    static final int WHOLE = 0;
    static final int GO = 1;
    static final int COME = 2;

    record Pose(double x, double y, double z, double pitch, double turn, double wide, double tall, double deep, boolean hidden) {
        Pose(double x, double y, double z, double pitch, double turn, double wide, double tall, boolean hidden) {
            this(x, y, z, pitch, turn, wide, tall, wide, hidden);
        }

        boolean off() {
            return hidden || Math.abs(x) + Math.abs(y) + Math.abs(z) + Math.abs(Math.sin(pitch / 2)) + Math.abs(Math.sin(turn / 2))
                    + Math.abs(wide - 1) + Math.abs(tall - 1) + Math.abs(deep - 1) > 1e-4;
        }
    }

    private enum Ease {
        IN, OUT, BOTH, EVEN;

        double at(double k) {
            return switch (this) {
                case IN -> k * k;
                case OUT -> 1 - (1 - k) * (1 - k);
                case BOTH -> k * k * (3 - 2 * k);
                case EVEN -> k;
            };
        }
    }

    private record Leg(double start, double end, double[] from, double[] to, Ease ease, double bow, boolean hidden) {
    }

    private static final double LEANS = 0.35;
    private static final double NOSE_UP = Math.toRadians(-70);
    private static final double NOSE_DOWN = Math.toRadians(62);
    private static final double SKY = 10;
    private static final double TOUCH = 0.8;

    private final List<Leg> legs = new ArrayList<>();
    private final double[] last = {0, 0, 0, 0, 1, 1};
    private double turnFrom, turnTo, turns, flips;
    private double roundFrom, roundTo, unturns;
    private double restFrom, restTo;
    private double swayFrom, swayTo;
    private boolean away;
    boolean flies;
    double dashAt = -1;
    double dashFor;
    double[] dashFrom, dashTo;
    double fx;
    double fz = 1;

    private UserPath() {
    }

    static UserPath of(BattleMove m, Body user, Body target, double hit, double release, int turn, boolean lands) {
        if (m.user() == BattleMove.Moves.NONE && m.spin() == 0 && m.flip() == 0) return null;
        UserPath p = new UserPath();
        double dx = target == null ? 0 : target.x() - user.x();
        double dz = target == null ? 0 : target.z() - user.z();
        double far = Math.hypot(dx, dz);
        if (far > 1e-3) {
            p.fx = dx / far;
            p.fz = dz / far;
        }
        if (!m.aimed()) target = null;
        double near = target == null ? 0 : (user.w() + target.w()) / 2;
        double reach = Math.max(0, far - near * TOUCH);
        double rise = target == null ? 0 : target.y() - user.y();
        double miss = lands || target == null ? 0 : near + 0.4;
        if (m.behind() && target != null) reach = far + near * TOUCH;
        double tx = p.fx * reach - p.fz * miss;
        double tz = p.fz * reach + p.fx * miss;
        double tall = target == null ? 0 : target.h();
        double h = user.h();
        double deep = Math.max(h, user.w()) * 1.15 + 0.3;
        double sky = m.up() > 0 ? m.up() : SKY + 2 * h;
        boolean goes = turn != COME;
        boolean comes = turn != GO;
        boolean strikes = target != null;
        switch (m.user()) {
            case FLY -> {
                double up = turn == GO ? m.lean() == 0 ? 0.7 : 1.25 : Math.min(0.7, (hit - 0.4) * 0.8);
                double down = hit - 0.4;
                if (goes) {
                    p.squash(0, 0.13);
                    boolean takes = m.carry() && strikes;
                    if (takes) p.leg(0.13, takes(turn), tx, rise + tall, tz, 0, Ease.BOTH, 0.6);
                    double from = takes ? takes(turn) : 0.13;
                    p.leg(from, takes ? from + rises(turn) : up, p.last[0] + p.fx * sky * 0.12, sky, p.last[2] + p.fz * sky * 0.12,
                            NOSE_UP * m.lean(), Ease.IN, 0);
                }
                p.hide(turn == COME ? 0 : p.end());
                if (comes) {
                    double back = sky * 0.35;
                    p.jump(down, tx - p.fx * back, sky + rise, tz - p.fz * back, NOSE_DOWN * m.lean());
                    p.dash(user, down, hit, tx, rise + (lands ? tall * 0.4 : 0), tz, NOSE_DOWN * m.lean(), Ease.IN);
                    p.home(hit + 0.1, 0.55, 0.6 + 0.35 * h);
                }
            }
            case LEAP -> {
                double top = m.up() > 0 ? m.up() : 2.5 + h;
                double over = hit - 0.3;
                p.squash(0, 0.15);
                p.leg(0.15, over, tx * 0.7, Math.max(rise, 0) + top, tz * 0.7, 0, Ease.OUT, 0);
                p.dash(user, over, hit, tx, rise + (lands ? tall * 0.4 : 0), tz, Math.toRadians(80) * m.lean(), Ease.IN);
                p.home(hit + 0.1, 0.5, 0.5 + 0.3 * h);
            }
            case DIG, SINK -> {
                boolean dig = m.user() == BattleMove.Moves.DIG;
                double gone = turn == GO ? 0.75 : Math.min(0.6, hit * 0.5);
                double out = dig ? 0.24 : 0.34;
                if (goes) {
                    p.leg(0.12, gone, dig ? p.fx * 0.3 : 0, -deep, dig ? p.fz * 0.3 : 0, dig ? Math.toRadians(45) * m.lean() : 0, Ease.IN,
                            0);
                }
                p.hide(turn == COME ? 0 : p.end());
                if (comes) {
                    p.jump(hit - out, tx, rise - deep, tz, dig ? Math.toRadians(-35) * m.lean() : 0);
                    p.dash(user, hit - out, hit, tx, rise + (dig ? 0.25 * h : 0), tz, dig ? Math.toRadians(-35) * m.lean() : 0, Ease.OUT);
                    if (dig) {
                        p.home(hit + 0.1, 0.5, 0.4 + 0.25 * h);
                    } else {
                        p.leg(hit + 0.2, hit + 0.5, tx, rise - deep, tz, 0, Ease.IN, 0);
                        p.hide(hit + 0.5);
                        p.jump(hit + 0.6, 0, -deep, 0, 0);
                        p.leg(hit + 0.6, hit + 0.95, 0, 0, 0, 0, Ease.OUT, 0);
                    }
                }
            }
            case VANISH -> {
                double out = strikes ? 0.35 : Math.max(0.2, release);
                p.sliver(out, out + 0.15, true);
                p.hide(out + 0.15);
                double in = strikes ? hit - 0.25 : out + 0.9;
                if (strikes) {
                    p.jump(in, tx, rise, tz, 0);
                    p.sliver(in, in + 0.15, false);
                    p.sliver(hit + 0.25, hit + 0.4, true);
                    p.hide(hit + 0.4);
                    if (m.behind()) {
                        p.roundFrom = in;
                        p.roundTo = hit + 0.4;
                    }
                    in = hit + 0.55;
                }
                p.jump(in, 0, 0, 0, 0);
                p.sliver(in, in + 0.15, false);
            }
            case RUSH, DASH -> {
                p.runs(user, hit, tx, rise, tz, m.lean(), m.user() == BattleMove.Moves.RUSH ? RUSHES : DASHES);
                if (m.user() == BattleMove.Moves.DASH) {
                    double on = near * TOUCH * 2 + 0.8;
                    p.leg(hit, hit + 0.2, tx + p.fx * on, rise, tz + p.fz * on, 0, Ease.OUT, 0);
                    p.home(hit + 0.35, 0.55, tall + 0.3);
                } else {
                    p.home(hit + 0.1 + (m.n() - 1) * m.every(), 0.45, 0.25 + 0.15 * h);
                }
            }
            case HOP -> {
                double top = m.up() > 0 ? m.up() : 0.4 + 0.3 * h;
                p.squash(hit - 0.55, hit - 0.42);
                p.leg(hit - 0.42, hit - 0.2, 0, top, 0, 0, Ease.OUT, 0);
                if (m.hangs() > 0) {
                    p.swayFrom = hit - 0.2;
                    p.swayTo = hit + m.hangs() + SINKS;
                    p.leg(hit + m.hangs(), p.swayTo, 0, 0, 0, 0, Ease.BOTH, 0);
                } else {
                    p.leg(hit - 0.2, hit, 0, 0, 0, 0, Ease.IN, 0);
                }
            }
            default -> {
            }
        }
        if (turn == GO) p.away = m.user().leaves();
        p.flies = m.user() == BattleMove.Moves.FLY;
        if (m.spin() != 0 || m.flip() != 0) {
            p.turns = m.spin();
            p.flips = m.flip();
            p.turnFrom = switch (m.user()) {
                case NONE, SPIN -> 0.2;
                case HOP -> hit - 0.42;
                case RUSH, DASH -> hit - 0.6;
                case LEAP -> 0.15;
                default -> turn == GO ? 0.13 : hit - 0.4;
            };
            boolean spot = m.user() == BattleMove.Moves.NONE || m.user() == BattleMove.Moves.SPIN;
            p.turnTo = spot ? hit + 0.2 : hit;
            if (p.turns != Math.rint(p.turns)) {
                if (spot) {
                    p.turnTo = Math.max(0.4, Math.min(hit, release) - 0.05);
                    p.turnFrom = Math.max(0.1, p.turnTo - 0.5);
                }
                p.restFrom = spot ? hit + TURNED : p.turnTo + 0.15;
                p.restTo = Math.max(p.restFrom + (spot ? 0.4 : 0.3), p.end());
            }
        }
        return p;
    }

    static UserPath run(Body user, Body target, double hit, boolean lands) {
        UserPath p = new UserPath();
        double dx = target.x() - user.x();
        double dz = target.z() - user.z();
        double far = Math.hypot(dx, dz);
        if (far > 1e-3) {
            p.fx = dx / far;
            p.fz = dz / far;
        }
        double near = (user.w() + target.w()) / 2;
        double reach = Math.max(0, far - near * TOUCH);
        double miss = lands ? 0 : near + 0.4;
        p.runs(user, hit, p.fx * reach - p.fz * miss, target.y() - user.y(), p.fz * reach + p.fx * miss, 1, RUSHES);
        p.home(hit + 0.1, 0.45, 0.25 + 0.15 * user.h());
        return p;
    }

    private void runs(Body user, double hit, double x, double y, double z, double lean, double lasts) {
        double set = hit - lasts;
        double draw = Math.min(0.5, 0.15 + 0.12 * user.w());
        leg(Math.max(0.1, set - 0.35), set, -fx * draw, 0, -fz * draw, Math.toRadians(-6) * lean, Ease.BOTH, 0);
        dash(user, set, hit, x, y, z, Math.toRadians(14) * lean, Ease.IN);
    }

    private static final double RUSHES = 0.32;
    private static final double DASHES = 0.28;

    private static double takes(int turn) {
        return turn == GO ? 0.55 : 0.4;
    }

    private static double rises(int turn) {
        return turn == GO ? 0.55 : 0.3;
    }

    static UserPath lifted(double high, Body user, Body target, double from, double to) {
        UserPath p = new UserPath();
        double[] way = BattleStage.way(target, user);
        p.fx = way[0];
        p.fz = way[1];
        p.leg(from, from + RISES, 0, high, 0, 0, Ease.BOTH, 0);
        p.leg(to, to + SINKS, 0, 0, 0, 0, Ease.BOTH, 0);
        p.swayFrom = from;
        p.swayTo = to + SINKS;
        return p;
    }

    private static final double TURNED = 0.75;

    interface Motion {
        double[] at(double t);
    }

    private Motion motion;
    private double from, lasts;

    static UserPath moved(Motion motion, double from, double lasts, Body user, Body target) {
        UserPath p = new UserPath();
        double[] way = BattleStage.way(target, user);
        p.fx = way[0];
        p.fz = way[1];
        p.motion = motion;
        p.from = from;
        p.lasts = lasts;
        return p;
    }

    static UserPath twirled(Body user, Body target, double at) {
        UserPath p = new UserPath();
        double[] way = BattleStage.way(target, user);
        p.fx = way[0];
        p.fz = way[1];
        p.leg(at, at + 0.1, 0, 0, 0, 0, Ease.EVEN, 0);
        p.turns = 1;
        p.turnFrom = at;
        p.turnTo = at + 0.6;
        return p;
    }

    private static final double RISES = 0.6;
    private static final double SINKS = 0.4;
    private static final double SWAY = 0.07;
    private static final double TIPS = 0.06;
    private static final double SWAYS = 0.55;

    static UserPath carried(BattleMove m, Body user, Body target, double hit, int turn) {
        UserPath p = new UserPath();
        double sky = m.up() > 0 ? m.up() : SKY + 2 * user.h();
        if (turn != COME) p.leg(takes(turn), takes(turn) + rises(turn), 0, sky, 0, 0, Ease.IN, 0);
        p.hide(turn == COME ? 0 : p.end());
        if (turn == GO) {
            p.away = true;
        } else {
            p.jump(hit - 0.4, 0, sky, 0, 0);
            p.leg(hit - 0.4, hit, 0, 0, 0, 0, Ease.IN, 0);
        }
        return p;
    }

    UserPath back(double at) {
        return back(at, 0, 0, 0);
    }

    UserPath back(double at, double x, double y, double z) {
        Pose on = at(at);
        Pose was = new Pose(on.x + x, on.y + y, on.z + z, on.pitch, on.turn, on.wide, on.tall, on.hidden);
        UserPath p = new UserPath();
        p.flies = flies;
        p.fx = fx;
        p.fz = fz;
        double[] from = {was.x, was.y, was.z, was.pitch, was.wide, was.tall};
        if (was.hidden) {
            from = new double[]{0, was.y, 0, 0, 1, 1};
            if (Math.abs(was.y) < 0.1) from[4] = 0.02;
        }
        System.arraycopy(from, 0, p.last, 0, 6);
        if (!was.hidden) p.unturns = Math.IEEEremainder(was.turn, 2 * Math.PI);
        double far = Math.sqrt(from[0] * from[0] + from[1] * from[1] + from[2] * from[2]);
        p.add(new Leg(0, Math.max(0.25, Math.min(0.6, far * 0.05 + 0.15)), from, new double[]{0, 0, 0, 0, 1, 1},
                was.hidden ? Ease.OUT : Ease.BOTH, 0, false));
        return p;
    }

    private double end() {
        double end = 0;
        for (Leg l : legs) {
            end = Math.max(end, l.end);
        }
        return end;
    }

    private void add(Leg l) {
        legs.add(l);
        System.arraycopy(l.to, 0, last, 0, 6);
    }

    private void leg(double start, double end, double x, double y, double z, double pitch, Ease ease, double bow) {
        double s = Math.max(start, end());
        add(new Leg(s, Math.max(s + 0.05, end), last.clone(), new double[]{x, y, z, pitch, 1, 1}, ease, bow, false));
    }

    private void hide(double at) {
        add(new Leg(at, at, last.clone(), last.clone(), Ease.EVEN, 0, true));
    }

    private void jump(double at, double x, double y, double z, double pitch) {
        double wide = last[4];
        double tall = last[5];
        double[] to = {x, y, z, pitch, wide, tall};
        add(new Leg(Math.max(at, end()), Math.max(at, end()), to, to.clone(), Ease.EVEN, 0, true));
    }

    private void squash(double start, double end) {
        double[] to = last.clone();
        to[4] = 1.06;
        to[5] = 0.86;
        add(new Leg(Math.max(0, start), end, last.clone(), to, Ease.BOTH, 0, false));
    }

    private void sliver(double start, double end, boolean out) {
        double[] to = last.clone();
        to[4] = out ? 0.02 : 1;
        to[5] = out ? 1.25 : 1;
        add(new Leg(start, end, last.clone(), to, out ? Ease.IN : Ease.OUT, 0, false));
    }

    private void dash(Body user, double start, double end, double x, double y, double z, double pitch, Ease ease) {
        dashAt = start;
        dashFor = end - start;
        dashFrom = new double[]{user.x() + last[0], user.y() + last[1], user.z() + last[2]};
        dashTo = new double[]{user.x() + x, user.y() + y, user.z() + z};
        leg(start, end, x, y, z, pitch, ease, 0);
    }

    private void home(double start, double seconds, double bow) {
        leg(start, start + seconds, 0, 0, 0, 0, Ease.BOTH, bow);
    }

    Pose at(double t) {
        if (motion != null) {
            if (t < from || t >= from + lasts) return new Pose(0, 0, 0, 0, 0, 1, 1, false);
            double[] m = motion.at(t - from);
            return new Pose(fx * m[2] - fz * m[0], m[1], fz * m[2] + fx * m[0], 0, m[3], Math.max(0.02, m[4]), Math.max(0.02, m[5]),
                    Math.max(0.02, m[6]), false);
        }
        double turn = 0;
        double flip = 0;
        if (turnTo > turnFrom) {
            double k = Ease.BOTH.at(Math.max(0, Math.min(1, (t - turnFrom) / (turnTo - turnFrom))));
            turn = 2 * Math.PI * turns * k;
            flip = 2 * Math.PI * flips * k;
        }
        if (restTo > restFrom) {
            turn += Math.PI * Ease.BOTH.at(Math.max(0, Math.min(1, (t - restFrom) / (restTo - restFrom))));
        }
        if (t >= roundFrom && t < roundTo) turn += Math.PI;
        if (unturns != 0) turn += unturns * (1 - Ease.BOTH.at(Math.max(0, Math.min(1, t / end()))));
        Leg on = null;
        for (Leg l : legs) {
            if (t >= l.start) on = l;
        }
        if (on == null) return new Pose(0, 0, 0, flip, turn, 1, 1, false);
        double q = on.end - on.start < 1e-6 ? 1 : Math.min(1, (t - on.start) / (on.end - on.start));
        double k = on.ease.at(q);
        double tip = Ease.BOTH.at(Math.min(1, q / LEANS));
        double[] a = on.from;
        double[] b = on.to;
        double hangs = swayTo > swayFrom ? Ease.BOTH.at(Math.max(0, Math.min(1, Math.min(t - swayFrom, swayTo - t) / SINKS))) : 0;
        double w = 2 * Math.PI * SWAYS * (t - swayFrom);
        double side = hangs * SWAY * Math.sin(w);
        double bob = hangs * SWAY * 0.6 * Math.sin(1.7 * w);
        double nods = hangs * TIPS * Math.sin(1.3 * w);
        return new Pose(a[0] + (b[0] - a[0]) * k - fz * side, a[1] + (b[1] - a[1]) * k + on.bow * 4 * q * (1 - q) + bob,
                a[2] + (b[2] - a[2]) * k + fx * side, a[3] + (b[3] - a[3]) * tip + flip + nods, turn, a[4] + (b[4] - a[4]) * k,
                a[5] + (b[5] - a[5]) * k, on.hidden);
    }

    boolean away() {
        return away;
    }

    double ends() {
        return Math.max(from + lasts, Math.max(end(), Math.max(turnTo, restTo)));
    }
}
