package dev.raiddenplus.megafight;

import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.maxmove.MaxMoveFx;
import dev.raiddenplus.maxmove.MaxMoveFx.Body;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/** What a partner's move leaves in the arena for as long as it works, in the move's own look. */
final class LastingFx {
    private static final double STANDS = 0.5;
    private static final double STOOD = 1.6;
    private static final double GONE = 2.6;
    private static final double TALL = 2.6;

    private static final class Lasting {
        final HandFx.Use use;
        final boolean room;
        final double start;
        double ends;

        Lasting(HandFx.Use use, boolean room, double start, double ends) {
            this.use = use;
            this.room = room;
            this.start = start;
            this.ends = ends;
        }

        double at(double now) {
            double t = now - start;
            if (!room) return t > use.fx.length(use) ? -1 : t;
            double stood = use.release + STANDS;
            double since = now - Math.max(ends, start + use.release);
            if (since > 0) return since > GONE - STOOD ? -1 : use.release + STOOD + since;
            return t < stood ? t : stood + (t - stood) % (STOOD - STANDS);
        }
    }

    private static final Map<Integer, Lasting> ALL = new HashMap<>();

    private LastingFx() {
    }

    static void register() {
        HandFxClient.EXTRAS.add(new HandFxClient.Extra() {
            @Override
            public boolean on() {
                return !ALL.isEmpty() && MegaFightClient.active();
            }

            @Override
            public void draw(double now, MaxMoveFx.Painter p) {
                try {
                    ALL.values().removeIf(l -> l.at(now) < 0);
                    for (Lasting l : ALL.values()) {
                        p.clock = l.at(now);
                        p.phase = 0;
                        l.use.fx.draw(l.use, p.clock, p);
                    }
                } catch (RuntimeException e) {
                    RaidDenPlus.LOGGER.error("Mega fight: what a move left in the arena couldn't be drawn and was stopped", e);
                    clear();
                }
            }
        });
    }

    static void clear() {
        ALL.clear();
    }

    static void handle(MegaFightNet.Fx fx, HandFx.@Nullable Use by, double t) {
        double now = HandFxClient.now();
        Lasting was = ALL.get(fx.target());
        if (fx.ticks() <= 0) {
            if (was != null) was.ends = Math.min(was.ends, now);
            if (by != null && by.fight) by.shots.clear();
            return;
        }
        if (by == null || !by.fight) return;
        double seconds = fx.ticks() / 20.0;
        boolean room = by.move.equals("trickroom");
        HandFx.Use use = new HandFx.Use(by.move, by.num, by.type, false, false, by.area, by.seed, by.fx);
        use.staged = true;
        use.radius = by.radius;
        if (room) {
            if (by.shots.isEmpty()) return;
            use.charge = use.release = by.release;
            use.loop = seconds + GONE;
            use.spot = by.spot;
            use.user = by.user != null ? by.user : new Body(fx.x(), fx.y(), fx.z(), 1.8, 0.6);
            use.shots.addAll(by.shots);
            by.shots.clear();
        } else {
            use.charge = use.dropped = seconds;
            use.spot = new double[]{fx.x() + fx.dx() * 4, fx.y(), fx.z() + fx.dz() * 4};
            use.user = new Body(fx.x(), fx.y(), fx.z(), TALL, 1);
        }
        use.own = use.user;
        ALL.put(fx.target(), new Lasting(use, room, room ? now - t : now, now + seconds));
    }
}
