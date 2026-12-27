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
    double[][] dashVia;
    double fx;
    double fz = 1;
    double[] door;

    private UserPath() {
    }

    static UserPath of(BattleMove m, Body user, Body target, double hit, double release, int turn, boolean lands, boolean works,
            int often) {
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
                if (m.hangs() > 0) {
                    double at = hit - DIVES;
                    double off = Math.max(0.05, at - m.hangs());
                    double stops = target == null ? 0 : Math.max(0, far - target.w() / 2 - SNOUT * h);
                    p.leg(off, Math.min(at, off + RISEN), -p.fx * BACKS * h, m.up() > 0 ? m.up() : UPS * h, -p.fz * BACKS * h, 0, Ease.OUT,
                            0);
                    p.dash(user, at, hit, p.fx * stops - p.fz * miss, rise + Math.max(PAWS * h, tall / 2 - FACES * h),
                            p.fz * stops + p.fx * miss, 0, Ease.IN);
                    p.home(hit + 0.1, 0.47, 0.32 * h);
                    break;
                }
                p.squash(0, 0.15);
                p.leg(0.15, over, tx * 0.7, Math.max(rise, 0) + top, tz * 0.7, 0, Ease.OUT, 0);
                p.dash(user, over, hit, tx, rise + (lands ? tall * 0.4 : 0), tz, Math.toRadians(80) * m.lean(), Ease.IN);
                p.home(hit + 0.1, 0.5, 0.5 + 0.3 * h);
            }
            case BOUND -> {
                double top = m.up() > 0 ? m.up() : 2.5 + h;
                double at = hit - BOUNDS;
                double off = Math.max(0.05, at - Math.max(0.3, m.hangs()));
                p.leg(off, Math.min(at, off + 0.3), 0, top, 0, 0, Ease.OUT, 0);
                p.dash(user, at, hit, tx, rise, tz, 0, Ease.EVEN);
                p.leg(hit, hit + ON, tx + p.fx * (near + 2.2), rise, tz + p.fz * (near + 2.2), 0, Ease.OUT, 0);
                p.home(hit + OPENS, LANDS - OPENS, Math.max(rise, 0) + tall + 1.4);
            }
            case STEP -> {
                double there = hit - m.hangs();
                double less = Math.min(reach, LEG * h);
                p.dash(user, there - STEPS, there, tx - p.fx * less, rise, tz - p.fz * less, 0, Ease.BOTH, 0.35 + 0.2 * h);
                p.leg(hit + STAYS, hit + STAYS + STEPPED, 0, 0, 0, 0, Ease.BOTH, 0.1 * h);
            }
            case ROLL -> {
                double off = target == null ? 0 : Math.max(0, far - target.w() / 2 * TOUCH - TREAD * h);
                double x = p.fx * off - p.fz * miss;
                double z = p.fz * off + p.fx * miss;
                p.leg(0.15, 0.5, -p.fx * 0.35 * h, 0, -p.fz * 0.35 * h, 0, Ease.BOTH, 0);
                p.dash(user, hit - ROLLS, hit - GRINDS, x, rise, z, 0, Ease.BOTH);
                p.leg(hit - GRINDS, hit, x + p.fx * 0.1 * h, rise, z + p.fz * 0.1 * h, 0, Ease.EVEN, 0);
                p.leg(hit + 0.05, hit + THROWN, x * SHORT_OF, 0, z * SHORT_OF, 0, Ease.EVEN, 1.25 * h);
                p.leg(hit + THROWN, hit + PARKED, 0, 0, 0, 0, Ease.OUT, 0);
            }
            case CHARGE -> {
                double less = Math.min(reach, Math.max(0, AHEAD * h + (target == null ? 0 : target.w() / 2) - near * TOUCH));
                p.dash(user, hit - CHARGES, hit, tx - p.fx * less, rise, tz - p.fz * less, 0, Ease.EVEN);
                p.leg(hit + RAMS, hit + RAMS + CLEARS, 0, 0, 0, 0, Ease.EVEN, 0.2 + 0.15 * h);
            }
            case HOVER -> {
                double there = Math.max(0.4, hit - ARRIVES);
                double off = Math.max(0.05, there - SPRUNG);
                double leaves = hit + m.hangs();
                double down = leaves + FALLS;
                double top = target == null ? 2 + h : rise + m.up() * m.over(user, target) - h / 2;
                double on = far;
                double side = lands || target == null ? 0 : target.w() / 2 + 0.8;
                p.motion = t -> {
                    double up = Math.max(0, Math.min(1, (t - off) / (there - off)));
                    double fall = Math.max(0, Math.min(1, (t - leaves) / FALLS));
                    double k = Ease.BOTH.at(up) - Ease.BOTH.at(fall);
                    double high = top * (t < leaves ? 1 - Math.pow(1 - up, 3) : 1 - Math.pow(fall, 2.4));
                    double sways = Ease.BOTH.at(Math.max(0, Math.min(1, Math.min(t - there, leaves - t) / 0.3)));
                    return new double[]{side * k, high + sways * 0.07 * Math.sin(2 * Math.PI * 0.9 * (t - there)), on * k, 0, 1, 1, 1};
                };
                p.lasts = down;
            }
            case LUNGE -> {
                double there = hit - m.hangs();
                double less = Math.min(reach, LEG * h);
                double last = hit + (m.n() - 1) * m.every();
                p.dash(user, there - LUNGES, there, tx - p.fx * less, rise, tz - p.fz * less, 0, Ease.EVEN, 0.05 * h);
                p.leg(last + STAYS, last + STAYS + STEPPED, 0, 0, 0, 0, Ease.BOTH, 0.12 * h);
            }
            case BOLT -> {
                double at = hit - STRIKES;
                double off = Math.max(0.05, at - m.hangs());
                double top = m.up() > 0 ? m.up() : SOARS * h;
                p.leg(off, Math.min(at, off + SOARED), 0, top, 0, 0, Ease.OUT, 0);
                double stops = target == null ? 0 : Math.max(0, far - target.w() / 2 * TOUCH - KICKS * h);
                double low = rise + Math.max(0, tall / 2 - SOLE * h);
                double x = p.fx * stops - p.fz * miss;
                double z = p.fz * stops + p.fx * miss;
                double[] before = p.last.clone();
                p.dash(user, at, hit, x, low, z, 0, Ease.EVEN);
                p.legs.removeLast();
                System.arraycopy(before, 0, p.last, 0, 6);
                p.dashVia = new double[BENDS.length][];
                for (int i = 0; i < BENDS.length; i++) {
                    double[] b = BENDS[i];
                    double cx = x * b[1] - p.fz * b[2] * h;
                    double cy = top + (low - top) * b[3];
                    double cz = z * b[1] + p.fx * b[2] * h;
                    p.leg(i == 0 ? at : p.last(), at + STRIKES * b[0], cx, cy, cz, 0, Ease.EVEN, 0);
                    p.dashVia[i] = new double[]{b[0], user.x() + cx, user.y() + cy, user.z() + cz};
                }
                p.leg(p.last(), hit, x, low, z, 0, Ease.EVEN, 0);
                p.home(hit + 0.1, 0.47, 0.3 * h);
            }
            case PRESS -> {
                double at = hit - PRESSES;
                double off = Math.max(0.05, at - CROSSES - SPRINGS_UP);
                double top = Math.max(rise, 0) + tall + 1.9 * h + 0.6;
                double on = far - 0.18 * h;
                double lies = (lands ? 1.02 * tall : 0) - BELLY * h;
                p.leg(off, off + SPRINGS_UP, 0, top * 0.9, 0, 0, Ease.OUT, 0);
                p.leg(off + SPRINGS_UP, at, (p.fx * on - p.fz * miss) * SHORT, top, (p.fz * on + p.fx * miss) * SHORT, 0, Ease.BOTH, 0);
                p.dash(user, at, hit, p.fx * on - p.fz * miss, rise + lies, p.fz * on + p.fx * miss, 0, Ease.IN);
                p.home(hit + LIES, BACK_HOME, 0.45 + 0.45 * h);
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
            case SHROUD -> {
                double gone = turn == GO ? SHROUDED : Math.max(0.2, Math.min(SHROUDED, hit - BREAKS - 0.5));
                double out = Math.max(turn == COME ? 0.05 : gone + 0.1, hit - BREAKS);
                p.hide(turn == COME ? 0 : gone);
                if (comes) {
                    double less = Math.min(reach, Math.max(0, REACHES * h + (target == null ? 0 : target.w() / 2) - near * TOUCH));
                    double on = reach - less;
                    double from = Math.max(0, on - SPRING * h);
                    double x = p.fx * on - p.fz * miss;
                    double z = p.fz * on + p.fx * miss;
                    p.jump(turn == COME ? 0 : gone, x - p.fx * (on - from), rise, z - p.fz * (on - from), 0);
                    p.leg(out, out + 0.05, p.last[0], rise, p.last[2], 0, Ease.EVEN, 0);
                    p.dash(user, hit - SPRUNG_AT, hit, x, rise, z, 0, Ease.IN);
                    p.hide(hit + FADES);
                    p.jump(hit + RETURNS, 0, 0, 0, 0);
                    p.leg(hit + RETURNS, hit + RETURNS + 0.05, 0, 0, 0, 0, Ease.EVEN, 0);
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
            case HOLE -> p.throughHoles(user, target, hit);
            case DIVES -> p.divesForEveryBlow(user, far - near - SHY * h, miss, rise, deep, hit, often, m.every());
            case BORE -> {
                double front = user.w() / 2 + 0.2;
                double end = target == null ? 0 : far - target.w() * 0.4;
                double past = lands ? 1 : 1.6;
                double out = works ? hit + m.hangs() : release + Math.max(0.05, hit - release) * past;
                double on = Math.max(0, front + (end - front) * past - DRILL * h);
                double side = lands || target == null ? 0 : (target.w() / 2 + 0.8) * past;
                p.hide(release);
                p.jump(out, p.fx * on - p.fz * side, Math.max(0, rise + (tall - h) / 2), p.fz * on + p.fx * side, 0);
                p.home(out, Math.max(0.5, release + UNWOUND - out), 0.5 + 0.7 * h);
            }
            case RUSH, DASH -> {
                if (m.hangs() > 0) {
                    double less = Math.min(reach, NECK * h);
                    p.dash(user, hit - m.hangs(), hit, tx - p.fx * less, rise, tz - p.fz * less, 0, Ease.IN);
                    p.leg(hit + TOSSES, hit + TOSSES + SPRINGS, 0, 0, 0, 0, Ease.BOTH, 0.08 * h);
                    break;
                }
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

    private void throughHoles(Body user, Body target, double hit) {
        double size = user.h() / HOLED;
        double far = target == null ? 0 : Math.hypot(target.x() - user.x(), target.z() - user.z());
        double away = target == null ? 0 : target.w() / 2 + user.w() / 2 + BESIDE * size;
        double side = Math.sin(ASIDE);
        double on = -Math.cos(ASIDE);
        double deep = DOOR * size;
        double rise = target == null ? 0 : target.y() - user.y();
        double right = away * side;
        double ahead = far + away * on;
        double face = Math.atan2(side, -on);
        door = new double[]{user.x() + fx * (ahead + deep * on) - fz * (right + deep * side), user.y() + rise,
                user.z() + fz * (ahead + deep * on) + fx * (right + deep * side), fz * side - fx * on, -fx * side - fz * on};
        double in = Math.min(IN, hit * 0.45);
        double out = hit - Math.min(OUT, hit - in - 0.1);
        double sets = Math.min(SETS, in * 0.4);
        double through = Math.min(THROUGH, (hit - out) * 0.6);
        double back = hit + BACK;
        double home = hit + HOME;
        motion = t -> {
            if (t < in) {
                double k = Ease.IN.at(Math.max(0, (t - sets) / (in - sets)));
                return holePose(user.h(), 0, 0, deep * k, 0, 1 - k * k * k, false);
            }
            if (t < (in + out) / 2) return holePose(user.h(), 0, 0, deep, 0, 0, true);
            if (t < out) return holePose(user.h(), right + deep * side, rise, ahead + deep * on, face, 0, true);
            if (t < back) {
                double k = 1 - Ease.OUT.at(Math.min(1, (t - out) / through)) + Ease.IN.at(Math.max(0, (t - back + THROUGH) / THROUGH));
                return holePose(user.h(), right + k * deep * side, rise, ahead + k * deep * on, face, 1 - k * k * k, false);
            }
            if (t < (back + home) / 2) return holePose(user.h(), right + deep * side, rise, ahead + deep * on, face, 0, true);
            if (t < home) return holePose(user.h(), 0, 0, -deep, 0, 0, true);
            double k = 1 - Ease.OUT.at(Math.min(1, (t - home) / THROUGH));
            return holePose(user.h(), 0, 0, -deep * k, 0, 1 - k * k * k, false);
        };
        lasts = hit + HOME + THROUGH;
    }

    private void divesForEveryBlow(Body user, double on, double miss, double rise, double deep, double hit, int often, double every) {
        double ahead = Math.max(0, on);
        double last = hit + (often - 1) * every;
        double gone = Math.min(GONE, hit - UP_BY - 0.1);
        door = new double[]{user.x() + fx * ahead - fz * miss, user.y() + rise, user.z() + fz * ahead + fx * miss, fx, fz};
        motion = t -> {
            if (t < gone) return new double[]{0, -deep * Ease.IN.at(Math.max(0, (t - DUCKS) / (gone - DUCKS))), 0, 0, 1, 1, 1};
            if (t < last + HOMES) {
                double since = t - hit + UP_BY;
                double at = since - every * Math.max(0, Math.min(often - 1, Math.floor(since / every)));
                double down = at < 0 ? 1
                        : at < UP_BY ? 1 - Ease.OUT.at(Math.min(1, at / COMES_UP))
                                : Ease.IN.at(Math.max(0, Math.min(1, (at - UP_BY - HOLDS_ON) / GOES_DOWN)));
                boolean home = at < 0 && t < (gone + hit - UP_BY) / 2 || t > last + (HOLDS_ON + GOES_DOWN + HOMES) / 2;
                return new double[]{home ? 0 : miss, (home ? 0 : rise) - deep * down, home ? 0 : ahead, 0, 1, 1, 1, down >= 1 ? 1 : 0};
            }
            return new double[]{0, -deep * (1 - Ease.OUT.at(Math.min(1, (t - last - HOMES) / COMES_HOME))), 0, 0, 1, 1, 1};
        };
        lasts = last + HOMES + COMES_HOME;
    }

    private static final double DUCKS = 0.1;
    private static final double GONE = 0.42;
    private static final double UP_BY = 0.62;
    private static final double COMES_UP = 0.24;
    private static final double HOLDS_ON = 0.17;
    private static final double GOES_DOWN = 0.24;
    private static final double HOMES = 0.62;
    private static final double COMES_HOME = 0.34;
    static final double SHY = 0.25;

    private static double[] holePose(double high, double right, double up, double ahead, double turn, double shows, boolean hidden) {
        double size = SMALL + (1 - SMALL) * shows;
        return new double[]{right, up + (1 - size) * high * 0.6, ahead, turn, size, size, size, hidden ? 1 : 0};
    }

    private static final double HOLED = 0.91;
    private static final double BESIDE = 1.0;
    private static final double ASIDE = Math.toRadians(100);
    private static final double DOOR = 1.15;
    private static final double SMALL = 0.4;
    private static final double SETS = 0.3;
    private static final double IN = 0.7;
    private static final double OUT = 0.95;
    private static final double BACK = 0.72;
    private static final double HOME = 0.98;
    private static final double THROUGH = 0.36;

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

    private static final double BOUNDS = 0.33;
    private static final double ON = 0.34;
    private static final double OPENS = 0.38;
    private static final double LANDS = 1.15;

    private static final double ARRIVES = 0.85;
    private static final double SPRUNG = 0.55;
    private static final double FALLS = 0.55;

    private static final double LEG = 0.53;
    private static final double STEPS = 0.48;
    private static final double STAYS = 0.3;
    private static final double STEPPED = 0.4;

    private static final double TREAD = 0.93;
    private static final double ROLLS = 0.68;
    private static final double GRINDS = 0.28;
    private static final double THROWN = 0.5;
    private static final double SHORT_OF = 0.34;
    private static final double PARKED = 1.0;
    private static final double NECK = 0.74;
    private static final double TOSSES = 0.33;
    private static final double SPRINGS = 0.55;
    private static final double CHARGES = 0.5;
    private static final double RAMS = 0.3;
    private static final double CLEARS = 0.433;
    private static final double AHEAD = 0.68;
    private static final double SPRINGS_UP = 0.3;
    private static final double CROSSES = 0.3;
    private static final double PRESSES = 0.3;
    private static final double SHORT = 0.72;
    private static final double BELLY = 0.3;
    private static final double LIES = 0.13;
    private static final double BACK_HOME = 0.6;
    private static final double SHROUDED = 1.3;
    private static final double BREAKS = 1.2;
    private static final double SPRUNG_AT = 0.3;
    private static final double FADES = 0.4;
    private static final double RETURNS = 0.8;
    static final double REACHES = 0.63;
    static final double SPRING = 0.3;
    private static final double DRILL = 1.3;
    private static final double UNWOUND = 2.3;
    private static final double LUNGES = 0.24;
    private static final double RISEN = 0.45;
    private static final double DIVES = 0.43;
    private static final double UPS = 0.85;
    private static final double BACKS = 0.1;
    private static final double SNOUT = 0.5;
    private static final double PAWS = 0.12;
    private static final double FACES = 0.15;

    private static final double STRIKES = 0.37;
    private static final double SOARS = 1.35;
    private static final double SOARED = 0.43;
    private static final double KICKS = 0.54;
    private static final double SOLE = 0.39;
    private static final double[][] BENDS = {{0.42, 0.76, 0.4, 0.3}, {0.64, 0.4, -0.3, 0.6}};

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

    private double last() {
        return legs.isEmpty() ? 0 : legs.getLast().end;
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
        dash(user, start, end, x, y, z, pitch, ease, 0);
    }

    private void dash(Body user, double start, double end, double x, double y, double z, double pitch, Ease ease, double bow) {
        dashAt = start;
        dashFor = end - start;
        dashFrom = new double[]{user.x() + last[0], user.y() + last[1], user.z() + last[2]};
        dashTo = new double[]{user.x() + x, user.y() + y, user.z() + z};
        leg(start, end, x, y, z, pitch, ease, bow);
    }

    private void home(double start, double seconds, double bow) {
        leg(start, start + seconds, 0, 0, 0, 0, Ease.BOTH, bow);
    }

    Pose at(double t) {
        if (motion != null) {
            if (t < from || t >= from + lasts) return new Pose(0, 0, 0, 0, 0, 1, 1, false);
            double[] m = motion.at(t - from);
            return new Pose(fx * m[2] - fz * m[0], m[1], fz * m[2] + fx * m[0], 0, m[3], Math.max(0.02, m[4]), Math.max(0.02, m[5]),
                    Math.max(0.02, m[6]), m.length > 7 && m[7] > 0);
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
