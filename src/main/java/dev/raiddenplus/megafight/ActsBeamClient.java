package dev.raiddenplus.megafight;

import dev.raiddenplus.maxmove.MaxMoveFx;
import dev.raiddenplus.megafight.ActsShotClient.Played;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Client side of the acts that are beams, streams and blasts. */
final class ActsBeamClient {
    private static final int FIRE = 9;
    private static final int WATER = 10;
    private static final int GRASS = 11;
    private static final int NORMAL = 0;
    private static final int BUG = 6;
    private static final double TICK = 0.05;
    private static final double LOW = 1.0;

    private static final List<Played> PLAYED = new ArrayList<>();

    private ActsBeamClient() {
    }

    static void add() {
        view("flamethrower", ActsBeamClient::heads);
        view("hydropump", ActsBeamClient::hydro);
        view("fireblast", ActsBeamClient::shape);
        view("boomburst", ActsBeamClient::boom);
        ActsGuardClient.view("pinmissile", new Pins());
        view("roar", ActsBeamClient::roar);
        view(MetronomeAct.MOVE, fx -> {
            if (fx.target() == MetronomeAct.WAGS) {
                play(new Played("metronome@wags", 118, NORMAL, fx.user(), 0.05, HandFxClient.now()), fx.ticks());
            }
        });
        HandFxClient.EXTRAS.add(new HandFxClient.Extra() {
            @Override
            public boolean on() {
                return MegaFightClient.active() && !PLAYED.isEmpty();
            }

            @Override
            public void draw(double now, MaxMoveFx.Painter p) {
                lead(now);
                PLAYED.removeIf(each -> !each.draw(now, p));
            }
        });
    }

    private static void view(String move, Consumer<MegaFightNet.Fx> handle) {
        BossActsClient.add(move, new BossActsClient.View() {
            @Override
            public void handle(MegaFightNet.Fx fx) {
                handle.accept(fx);
            }

            @Override
            public void clear() {
                PLAYED.clear();
                red = green = pump = ball = null;
                turning = false;
            }
        });
    }

    private static Vec3 at(MegaFightNet.Fx fx) {
        return new Vec3(fx.x(), fx.y(), fx.z());
    }

    private static Vec3 way(MegaFightNet.Fx fx) {
        return new Vec3(fx.dx(), fx.dy(), fx.dz());
    }

    private static void play(Played p, int ticks) {
        p.use.release = p.use.charge;
        p.use.loop = ticks * TICK;
        PLAYED.add(p);
    }

    private static @Nullable Entity entity(int id) {
        return Minecraft.getInstance().level == null ? null : Minecraft.getInstance().level.getEntity(id);
    }

    private static Vec3 front(Entity e, double high) {
        MaxMoveFx.Body b = HandFxClient.body(e);
        return new Vec3(b.x(), b.y() + b.h() * high, b.z()).add(Vec3.directionFromRotation(0, e.getYRot()).scale(b.w() * 0.5));
    }

    private static void release(@Nullable Played p, double now, double lasts) {
        if (p == null) return;
        p.use.release = now - p.start;
        p.use.loop = lasts;
    }

    private static void stop(@Nullable Played p, double now) {
        if (p == null) return;
        double t = now - p.start;
        if (p.use.release < 0) p.use.dropped = t;
        p.use.loop = Math.min(p.use.loop, Math.max(0, t - Math.max(0, p.use.release)));
        for (HandFx.Shot s : p.use.shots) {
            if (s.spent < 0) s.spent = t;
        }
    }

    private static HandFx.Shot beam(Played p, double now, Vec3 from, Vec3 to, double radius, double life, double floor) {
        HandFx.Shot s = p.shot(now, from, to.subtract(from).scale(1 / life), radius, life, floor);
        s.ray = true;
        return s;
    }

    private static void aim(HandFx.Shot s, Vec3 from, Vec3 to) {
        s.from[0] = from.x;
        s.from[1] = from.y;
        s.from[2] = from.z;
        Vec3 vel = to.subtract(from).scale(1 / s.life);
        s.vel[0] = vel.x;
        s.vel[1] = vel.y;
        s.vel[2] = vel.z;
    }

    private static void lead(double now) {
        turn(now);
        cannon();
    }

    private static final String RED = "mouth";
    private static final String GREEN = "mouth2";
    private static @Nullable Played red, green;
    private static boolean turning;
    private static int heads = -1;
    private static Vec3 stands = Vec3.ZERO;
    private static double faces, facedAt, spins, off;

    private static void heads(MegaFightNet.Fx fx) {
        double now = HandFxClient.now();
        if (fx.target() == HeadsAct.OFF) {
            stop(red, now);
            stop(green, now);
            red = green = null;
            turning = false;
            return;
        }
        heads = fx.user();
        stands = at(fx);
        double says = Math.toDegrees(Math.atan2(fx.dz(), fx.dx()));
        if (fx.target() == HeadsAct.AIM) {
            faces = says;
            off = spins = 0;
            facedAt = now;
            PLAYED.add(red = new Played("flamethrower", 2053, FIRE, fx.user(), fx.ticks() * TICK, now));
            PLAYED.add(green = new Played("solarbeam", 2076, GRASS, fx.user(), fx.ticks() * TICK, now));
            return;
        }
        if (red == null || green == null) return;
        double shown = angle(now);
        spins = fx.grow() * 20;
        faces = says;
        facedAt = now;
        off = Mth.wrapDegrees(shown - says);
        if (turning) return;
        turning = true;
        double lasts = fx.ticks() * TICK;
        release(red, now, lasts);
        release(green, now, lasts);
        beam(red, now, stands, stands.add(1, 0, 0), HeadsAct.FIRE, lasts, stands.y);
        beam(green, now, stands, stands.add(1, 0, 0), HeadsAct.SUN, lasts, stands.y);
    }

    private static double angle(double now) {
        double t = now - facedAt;
        return faces + spins * Math.min(t, 1) + off * Math.max(0, 1 - t / 0.4);
    }

    private static void turn(double now) {
        if (red == null || green == null) return;
        Entity e = entity(heads);
        if (e == null) return;
        double mid = angle(now);
        head(red, e, RED, mid + HeadsAct.APART / 2);
        head(green, e, GREEN, mid - HeadsAct.APART / 2);
    }

    private static void head(Played p, Entity e, String locator, double degrees) {
        Vec3 way = new Vec3(Math.cos(Math.toRadians(degrees)), 0, Math.sin(Math.toRadians(degrees)));
        Vec3 mouth = BodyPoints.at(e, locator);
        if (mouth == null) mouth = front(e, 0.75);
        MegaFightNet.State s = MegaFightClient.state;
        double far = ShurikenAct.reach(stands.x - s.wallX(), stands.z - s.wallZ(), way.x, way.z, s.wallRadius());
        Vec3 end = stands.add(way.scale(far)).add(0, LOW, 0);
        p.use.mouth = new double[]{mouth.x, mouth.y, mouth.z};
        p.use.spot = new double[]{end.x, end.y, end.z};
        for (HandFx.Shot shot : p.use.shots) {
            aim(shot, mouth, end);
        }
    }

    private static final String[][] CANNONS = {{"special"}, {"cannon_left", "water_jet_left"}, {"cannon_right", "water_jet_right"}};
    private static @Nullable Played pump;
    private static final List<Played> FEEDS = new ArrayList<>();
    private static Vec3 joins = Vec3.ZERO;
    private static int gunner = -1;

    private static void hydro(MegaFightNet.Fx fx) {
        double now = HandFxClient.now();
        gunner = fx.user();
        switch (fx.target()) {
            case HydroAct.AIM -> {
                stop(pump, now);
                PLAYED.add(pump = new Played("hydropump", 2056, WATER, fx.user(), fx.ticks() * TICK, now));
                joins = at(fx).add(0, 1.4, 0);
            }
            case HydroAct.FIRE -> {
                if (pump == null) PLAYED.add(pump = new Played("hydropump", 2056, WATER, fx.user(), 0, now));
                double lasts = fx.ticks() * TICK;
                release(pump, now, lasts);
                joins = at(fx).add(0, 1.4, 0);
                Vec3 end = at(fx).add(way(fx).scale(fx.grow())).add(0, 1.2, 0);
                pump.use.spot = new double[]{end.x, end.y, end.z};
                beam(pump, now, joins, end, HydroAct.WIDE * 0.85, lasts, fx.y());
                FEEDS.clear();
                for (int i = 0; i < CANNONS.length; i++) {
                    Played p = new Played("hydropump@feed", 56, WATER, fx.user(), 0, now);
                    beam(p, now, joins.add(0, 1, 0), joins, i == 0 ? 0.8 : 0.5, lasts, fx.y());
                    FEEDS.add(p);
                    PLAYED.add(p);
                }
            }
            case HydroAct.OFF -> {
                stop(pump, now);
                FEEDS.forEach(p -> stop(p, now));
                pump = null;
                FEEDS.clear();
            }
            default -> pump = null;
        }
    }

    private static void cannon() {
        Entity e = entity(gunner);
        if (e == null || pump == null) return;
        for (int i = 0; i < CANNONS.length; i++) {
            Vec3 at = BodyPoints.at(e, CANNONS[i]);
            if (at == null) at = BodyPoints.muzzle(e);
            if (at == null) at = front(e, i == 0 ? 1 : 0.5);
            if (i == 0 && pump.use.release < 0) {
                pump.use.mouth = new double[]{at.x, at.y, at.z};
                pump.use.spot = new double[]{joins.x, joins.y, joins.z};
            }
            if (i < FEEDS.size()) {
                for (HandFx.Shot s : FEEDS.get(i).use.shots) {
                    aim(s, at, joins);
                }
            }
        }
    }

    private static @Nullable Played ball;

    private static void shape(MegaFightNet.Fx fx) {
        double now = HandFxClient.now();
        Vec3 spot = at(fx);
        switch (fx.target()) {
            case FireShapeAct.AIM -> {
                PLAYED.add(ball = new Played("fireblast", 126, FIRE, fx.user(), fx.ticks() * TICK, now));
                ball.use.spot = new double[]{spot.x, spot.y, spot.z};
            }
            case FireShapeAct.BALL -> {
                Entity e = entity(fx.user());
                if (e == null) return;
                if (ball == null) PLAYED.add(ball = new Played("fireblast", 126, FIRE, fx.user(), 0, now));
                double life = fx.ticks() * TICK;
                release(ball, now, life);
                Vec3 from = BodyPoints.muzzle(e);
                Vec3 to = spot.add(0, 0.6, 0);
                if (from == null) from = front(e, 0.85);
                ball.shot(now, from, to.subtract(from).scale(1 / life), 1.9, life, spot.y);
            }
            case FireShapeAct.ARMS -> {
                ball = null;
                for (double arm : FireShapeAct.ARM) {
                    runs("fireblast@arm", 126, FIRE, now, spot, BeamAct.turned(way(fx), arm), FireShapeAct.RUNS, FireShapeAct.WIDE, 0.4);
                }
            }
            default -> {
                stop(ball, now);
                ball = null;
            }
        }
    }

    private static void runs(String script, int num, int type, double now, Vec3 from, Vec3 way, double pace, double radius, double high) {
        MegaFightNet.State s = MegaFightClient.state;
        double far = ShurikenAct.reach(from.x - s.wallX(), from.z - s.wallZ(), way.x, way.z, s.wallRadius());
        Played p = new Played(script, num, type, -1, 0, now, (long) (now * 1000) + Math.round(Math.atan2(way.z, way.x) * 1000));
        p.shot(now, from.add(0, high, 0), way.scale(pace * 20), radius, far / (pace * 20), from.y);
        PLAYED.add(p);
    }

    private static final int APART = 8;

    private static void boom(MegaFightNet.Fx fx) {
        double now = HandFxClient.now();
        if (fx.target() == BoomAct.AIM) {
            Played p = new Played("boomburst", 586, NORMAL, fx.user(), fx.ticks() * TICK, now);
            Vec3 to = at(fx).add(way(fx).scale(10));
            p.use.spot = new double[]{to.x, to.y, to.z};
            PLAYED.add(p);
        } else if (fx.target() == BoomAct.BOOM) {
            for (int i = 0; i < BoomAct.MANY; i++) {
                for (int k = 0; k < BoomAct.LASTS; k += APART) {
                    runs("boomburst@wave", 586, NORMAL, now + k * TICK, at(fx), BeamAct.turned(way(fx), 360.0 / BoomAct.MANY * i),
                            BoomAct.RUNS, BoomAct.WIDE, 1.5);
                }
            }
        }
    }

    private static final class Pins extends ActsGuardClient.Shown {
        private static final double LONG = 2;
        private static final double STAYS = 1.6;
        private static final double BREAKS = 0.35;
        private static final int[] GREENS = {0xCCF470, 0x74BC22, 0xF2FFC4};

        private record Pin(Vec3 from, Vec3 to, Vec3 way, double at) {
            Vec3 now(double now) {
                double k = (now - at) / TICK;
                return k <= 1 ? from.lerp(to, Math.max(0, k)) : to.add(way.scale(Math.min(now - at - TICK, 0.2)));
            }
        }

        private record Stuck(Vec3 at, Vec3 way, double since, boolean floor) {
        }

        private static void pin(GuardPen p, Vec3 at, Vec3 way, double length, double turn) {
            p.crossed("moves", "needle", at.x, at.y, at.z, way.x, way.y, way.z, length, turn, 0xFFFFFF, 1);
        }

        private final Map<Integer, Pin> flying = new HashMap<>();
        private final List<Stuck> stuck = new ArrayList<>();

        @Override
        void said(MegaFightNet.Fx fx, int next, Vec3 at, Vec3 way, double t) {
            int which = fx.flags();
            if (next == PinsAct.AIM) {
                PLAYED.add(new Played("pinmissile", 42, BUG, fx.user(), fx.ticks() * TICK, t));
            } else if (next == PinsAct.FLIES) {
                Pin was = flying.get(which);
                flying.put(which, new Pin(was == null ? at : was.now(t), at.add(way.scale(TICK)), way, t));
            } else if (next == PinsAct.STUCK) {
                if (flying.remove(which) != null) stuck.add(new Stuck(at, way.normalize(), t, fx.grow() > 0));
            } else if (next == GuardAct.OFF) {
                flying.clear();
            }
        }

        @Override
        void draw(GuardPen p, double t) {
            flying.forEach((id, each) -> {
                Vec3 at = each.now(t);
                Vec3 way = each.way.normalize();
                Vec3 back = at.subtract(way.scale(LONG / 2));
                pin(p, at, way, LONG, t * 7 + id);
                p.streak(back.x, back.y, back.z, way.x, way.y, way.z, 1.8, 0.16, GREENS[1], 0.6, false);
            });
            stuck.removeIf(s -> t - s.since > (s.floor ? STAYS : BREAKS));
            for (Stuck s : stuck) {
                double age = t - s.since;
                if (s.floor) {
                    double left = Math.min(1, (STAYS - age) / 0.25);
                    double shakes = 0.12 * Math.exp(-age * 9) * Math.sin(age * 60);
                    Vec3 way = s.way.add(shakes, 0, -shakes).normalize();
                    Vec3 mid = s.at.subtract(way.scale(LONG * 0.36 * left));
                    pin(p, mid, way, LONG * left, s.at.x);
                } else {
                    for (int i = 0; i < 12; i++) {
                        double a = i * 2.39996;
                        double out = 0.2 + 3.2 * age * (0.5 + 0.5 * GuardFx.hash(i, 401));
                        double up = 2 * GuardFx.hash(i, 402) * age - 6 * age * age;
                        p.dot(s.at.x + Math.cos(a) * out, s.at.y + 0.6 * (GuardFx.hash(i, 403) - 0.5) + up, s.at.z + Math.sin(a) * out,
                                GuardPen.TEXEL * (3 + i % 2), GREENS[i % 3], 1, false);
                    }
                }
            }
        }

        @Override
        public void clear() {
            super.clear();
            flying.clear();
            stuck.clear();
        }
    }

    private static void roar(MegaFightNet.Fx fx) {
        if (fx.target() != PackAct.ROAR) return;
        Entity e = entity(fx.user());
        if (e == null) return;
        double now = HandFxClient.now();
        Played p = new Played("roar", 46, NORMAL, fx.user(), 0, now);
        Vec3 ahead = e.position().add(Vec3.directionFromRotation(0, e.getYRot()).scale(8));
        p.use.spot = new double[]{ahead.x, ahead.y, ahead.z};
        p.shot(now, front(e, 0.7), Vec3.ZERO, 2.5, 0.7, fx.y());
        play(p, 14);
    }
}
