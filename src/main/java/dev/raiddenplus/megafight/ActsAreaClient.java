package dev.raiddenplus.megafight;

import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;

/** Client side of the acts that cover the ground. */
final class ActsAreaClient {
    private ActsAreaClient() {
    }

    static void add() {
        ActsGuardClient.view("rockslide", new Water());
        ActsGuardClient.view("blizzard", new Blizzard());
        ActsGuardClient.view("iciclecrash", new Icicles());
        ActsGuardClient.view("toxicspikes", new Spikes());
        ActsGuardClient.view("spikes", new Spikes());
        ActsGuardClient.view("discharge", new Discharge());
        ActsGuardClient.view("thunder", new Thunder());
        ActsGuardClient.view("leafstorm", new Storms());
        ActsGuardClient.view("smokescreen", new Smoke());
        ActsGuardClient.view("firespin", new FireSpin());
    }

    private static final class Water extends ActsGuardClient.Shown {
        private double turn;
        private double arena;
        private double landedAt = -1;
        private double goneAt = -1;
        private boolean stand;

        @Override
        void said(MegaFightNet.Fx fx, int next, Vec3 at, Vec3 way, double t) {
            if (next == GuardAct.OFF) {
                if (stand) goneAt = t;
                stand = false;
                step = next;
                return;
            }
            if (next == MuddyWaterAct.ROCKS) {
                landedAt = goneAt = -1;
            } else if (step == MuddyWaterAct.ROCKS) {
                landedAt = t;
            }
            stand = next != MuddyWaterAct.ROCKS;
            goes(next, fx, at, way, t);
            turn = Math.atan2(way.z, way.x);
            arena = fx.radius();
        }

        @Override
        void draw(GuardPen p, double t) {
            double age = t - since;
            switch (step) {
                case MuddyWaterAct.ROCKS ->
                    FieldFx.rocks(p, at.x, at.y, at.z, arena, turn, Math.min(0.999, k(t)), 1 - (lasts - age) * 20 / MuddyWaterAct.FALLS, t);
                case MuddyWaterAct.DRAWS -> {
                    Entity e = ActsGuardClient.entity(user);
                    FieldFx.waterComes(p, at.x, at.y, at.z, arena, turn, e == null ? 1.5 : e.getBbWidth(), k(t), t);
                }
                case MuddyWaterAct.FLOODS -> FieldFx.flood(p, at.x, at.y, at.z, arena, turn, FieldShape.water(age * 20), 1, t);
                case MuddyWaterAct.EBBS -> FieldFx.flood(p, at.x, at.y, at.z, arena, turn, 1.0E3, 1 - k(t), t);
                default -> {
                }
            }
            if (stand) FieldFx.rocks(p, at.x, at.y, at.z, arena, turn, 1, 1.2, t);
            if (landedAt >= 0) FieldFx.rocksLand(p, at.x, at.y, at.z, arena, turn, t - landedAt);
            if (goneAt >= 0) FieldFx.rocksGone(p, at.x, at.y, at.z, arena, turn, t - goneAt);
        }

        @Override
        public void clear() {
            super.clear();
            stand = false;
            landedAt = goneAt = -1;
        }
    }

    private static final class Blizzard extends ActsGuardClient.Shown {
        private double wide;
        private int place;

        @Override
        void said(MegaFightNet.Fx fx, int next, Vec3 at, Vec3 way, double t) {
            if (next == BlizzardAct.BLOWS && fx.flags() != place) step = GuardAct.OFF;
            place = fx.flags();
            goes(next, fx, at, way, t);
            wide = fx.radius();
        }

        @Override
        void draw(GuardPen p, double t) {
            if (step == GuardAct.OFF) return;
            MegaFightNet.State s = MegaFightClient.state();
            double left = (lasts - (t - since)) * 20;
            double next = step == BlizzardAct.BLOWS && way.lengthSqr() > 0.01 && left < BlizzardAct.AHEAD
                    ? 1 - Math.max(0, left) / BlizzardAct.AHEAD
                    : -1;
            double there = switch (step) {
                case BlizzardAct.WARN -> 0;
                case BlizzardAct.BLOWS -> place == 0 ? Mth.clamp((t - since) / 0.4, 0, 1) : 1;
                default -> 1 - k(t);
            };
            if (step == BlizzardAct.WARN) {
                FieldFx.blizzard(p, s.wallX(), at.y, s.wallZ(), s.wallRadius(), at.x, at.z, wide, at.x, at.z, k(t), 0.2 * k(t), t);
            } else {
                FieldFx.blizzard(p, s.wallX(), at.y, s.wallZ(), s.wallRadius(), at.x, at.z, wide, at.x + way.x, at.z + way.z, next, there,
                        t);
            }
            Minecraft mc = Minecraft.getInstance();
            if (step != BlizzardAct.BLOWS || mc.level == null) return;
            for (Player who : mc.level.players()) {
                Vec3 on = who.getPosition(ActsGuardClient.partial);
                if (who.isSpectator() || Math.hypot(on.x - at.x, on.z - at.z) <= wide + BlizzardAct.LENIENT
                        || Math.hypot(on.x - s.wallX(), on.z - s.wallZ()) > s.wallRadius() + 1)
                    continue;
                GuardFx.frost(p, on.x, on.y, on.z, 1, 1, who.getId(), t);
            }
        }
    }

    private abstract static class Many extends ActsGuardClient.Shown {
        record One(int step, Vec3 at, Vec3 from, double wide, double since, double lasts) {
            double k(double t) {
                return Mth.clamp((t - since) / lasts, 0, 1);
            }
        }

        final Map<Integer, One> all = new HashMap<>();

        final void put(int id, MegaFightNet.Fx fx, int next, Vec3 at, Vec3 way, double t) {
            all.put(id, new One(next, at, way, fx.radius(), t, Math.max(1, fx.ticks()) / 20.0));
        }

        final void old(double t, double after) {
            all.values().removeIf(o -> t - o.since > o.lasts + after);
        }

        @Override
        public void clear() {
            super.clear();
            all.clear();
        }
    }

    private static final class Icicles extends Many {
        @Override
        void said(MegaFightNet.Fx fx, int next, Vec3 at, Vec3 way, double t) {
            step = next;
            if (next == GuardAct.OFF) {
                all.values().removeIf(o -> o.step() != IcicleAct.BREAK);
            } else {
                put((int) fx.grow(), fx, next, at, way, t);
            }
        }

        @Override
        void draw(GuardPen p, double t) {
            old(t, 1);
            all.forEach((id, o) -> {
                double age = t - o.since();
                double left = (o.lasts() - age) * 20;
                switch (o.step()) {
                    case IcicleAct.MARK -> FieldFx.icicleComes(p, o.at().x, o.at().y, o.at().z, o.wide(), o.k(t),
                            Mth.clamp(1 - left / IcicleAct.FALLS, 0, 1), id, t);
                    case IcicleAct.LAND -> FieldFx.icicle(p, o.at().x, o.at().y, o.at().z, age, id);
                    default -> FieldFx.icicleBreaks(p, o.at().x, o.at().y, o.at().z, age, id);
                }
            });
        }
    }

    private static final class Spikes extends Many {
        private boolean toxic;
        private final Map<Integer, Double> poisoned = new HashMap<>();

        @Override
        void said(MegaFightNet.Fx fx, int next, Vec3 at, Vec3 way, double t) {
            if (next == SpikesAct.POISONED) {
                poisoned.put((int) fx.grow(), t + fx.ticks() / 20.0);
                return;
            }
            step = next;
            if (next == GuardAct.OFF) {
                all.clear();
                return;
            }
            toxic = fx.grow() > 0;
            put(fx.flags(), fx, next, at, way, t);
        }

        @Override
        void draw(GuardPen p, double t) {
            all.forEach((id, o) -> {
                if (o.step() == SpikesAct.THROWN) {
                    FieldFx.spikesFly(p, o.from().x, o.from().y, o.from().z, o.at().x, o.at().y, o.at().z, o.wide(), toxic, o.k(t), id, t);
                } else {
                    FieldFx.spikes(p, o.at().x, o.at().y, o.at().z, o.wide(), toxic, o.step() == SpikesAct.LIE ? (t - o.since()) / 0.35 : 1,
                            o.step() == SpikesAct.GO ? o.k(t) : 0, id, t);
                }
            });
            poisoned.values().removeIf(until -> t > until);
            poisoned.forEach((id, until) -> {
                Entity who = ActsGuardClient.entity(id);
                if (who == null || who.isSpectator()) return;
                Vec3 on = who.getPosition(ActsGuardClient.partial);
                FieldFx.poisoned(p, on.x, on.y, on.z, who.getBbHeight(), 1, t);
            });
        }

        @Override
        public void clear() {
            super.clear();
            poisoned.clear();
        }
    }

    private static final class Discharge extends ActsGuardClient.Shown {
        private final ActsGuardClient.Eased x = new ActsGuardClient.Eased(0.12);
        private final ActsGuardClient.Eased z = new ActsGuardClient.Eased(0.12);
        private double wide;

        @Override
        void said(MegaFightNet.Fx fx, int next, Vec3 at, Vec3 way, double t) {
            boolean first = goes(next, fx, at, way, t);
            if (next == GuardAct.OFF) return;
            first &= next == DischargeAct.CHARGES;
            x.set(at.x, t, first);
            z.set(at.z, t, first);
            wide = fx.radius();
        }

        @Override
        void draw(GuardPen p, double t) {
            Entity e = ActsGuardClient.entity(user);
            switch (step) {
                case DischargeAct.CHARGES -> FieldFx.charges(p, x.get(t), at.y, z.get(t), wide, e == null ? 2 : e.getBbHeight(), k(t), t);
                case DischargeAct.FIELD -> FieldFx.field(p, x.get(t), at.y, z.get(t), wide, 1, t);
                case DischargeAct.OUT -> FieldFx.field(p, x.get(t), at.y, z.get(t), wide, 1 - k(t), t);
                default -> {
                }
            }
        }
    }

    private static final class Thunder extends Many {
        private static final String[] CALLS = {"thunder_actor", "thunder_actorring", "thunder_actorcloud"};
        private static final String[] STRIKES = {"thunder_target", "thunder_actorfloorscorch", "thunder_actorsmoke"};

        @Override
        void said(MegaFightNet.Fx fx, int next, Vec3 at, Vec3 way, double t) {
            step = next;
            user = fx.user();
            if (next == ThunderAct.STRIKE) {
                for (String effect : STRIKES) {
                    AreaFx.cobblemon(effect, at);
                }
            } else if (next == ThunderAct.CALLS) {
                for (String effect : CALLS) {
                    AreaFx.cobblemon(effect, at);
                }
            }
            if (next == ThunderAct.MARK) {
                put((int) fx.grow(), fx, next, at, way, t);
            } else if (next == ThunderAct.CALLS) {
                since = t;
            } else if (next == ThunderAct.STRIKE) {
                all.remove((int) fx.grow());
            } else if (next == GuardAct.OFF) {
                all.clear();
            }
        }

        @Override
        void draw(GuardPen p, double t) {
            old(t, 0.2);
            Entity e = ActsGuardClient.entity(user);
            if (step == ThunderAct.CALLS && e != null && t - since < ThunderAct.CALL / 20.0) {
                Vec3 on = e.getPosition(ActsGuardClient.partial);
                FieldFx.calls(p, on.x, on.y, on.z, e.getBbHeight(), (t - since) * 20 / ThunderAct.CALL, t);
            }
            all.forEach((id, o) -> {
                FieldFx.boltComes(p, o.at().x, o.at().y, o.at().z, o.wide(), o.k(t), id, t);
            });
        }
    }

    private static final class Storms extends Many {
        @Override
        void said(MegaFightNet.Fx fx, int next, Vec3 at, Vec3 way, double t) {
            step = next;
            if (next == GuardAct.OFF) {
                all.clear();
            } else {
                put(fx.flags(), fx, next, at, way, t);
            }
        }

        @Override
        void draw(GuardPen p, double t) {
            all.forEach((id, o) -> {
                if (o.step() == LeafStormAct.WARN) {
                    FieldFx.stormComes(p, o.at().x, o.at().y, o.at().z, o.wide(), o.k(t), id, t);
                } else {
                    FieldFx.leaves(p, o.at().x, o.at().y, o.at().z, o.wide(), o.step() == LeafStormAct.ENDS ? 1 - o.k(t) : 1, id, t);
                }
            });
        }
    }

    private static final class Smoke extends ActsGuardClient.Shown {
        private double spreads;

        @Override
        void said(MegaFightNet.Fx fx, int next, Vec3 at, Vec3 way, double t) {
            if (next == GuardAct.OFF && step == SmokeAct.LIES) {
                step = SmokeAct.CLEARS;
                since = t;
                lasts = SmokeAct.GOES / 20.0;
                return;
            }
            if (next == GuardAct.OFF && step == SmokeAct.CLEARS) return;
            goes(next, fx, next == SmokeAct.CLEARS ? this.at : at, way, t);
            spreads = fx.grow() * 20;
        }

        @Override
        public boolean hides() {
            return step == SmokeAct.LIES;
        }

        @Override
        void draw(GuardPen p, double t) {
            if (step == GuardAct.OFF) return;
            MegaFightNet.State s = MegaFightClient.state();
            boolean hidden = p.hidden;
            p.hidden = false;
            if (step == SmokeAct.BREATHES) {
                Entity e = ActsGuardClient.entity(user);
                Vec3 mouth = e == null ? null : BodyPoints.muzzle(e);
                if (mouth == null) mouth = at.add(0, 2, 0);
                FieldFx.smokeComes(p, mouth.x, mouth.y, mouth.z, way.x, way.z, k(t), t);
            } else {
                double left = step == SmokeAct.LIES ? 1 : 1 - k(t);
                if (left > 0) {
                    FieldFx.smoke(p, s.wallX(), at.y, s.wallZ(), s.wallRadius(), at.x, at.z,
                            step == SmokeAct.LIES ? 1 + (t - since) * spreads : 1.0E3, left, t);
                } else {
                    step = GuardAct.OFF;
                }
            }
            p.hidden = hidden;
        }
    }

    private static final class FireSpin extends ActsGuardClient.Shown {
        private record Hoop(Vec3 at, Vec3 way, double since, Vec3 off, double born) {
            private static final double EASES = 0.2;

            Vec3 now(double t) {
                return at.add(way.scale((t - since) * 20)).add(off.scale(Math.max(0, 1 - (t - since) / EASES)));
            }
        }

        private final Map<Integer, Hoop> hoops = new HashMap<>();
        private double wide;
        private double slammedAt = -1;
        private double slamWide;
        private double diesAt = -1;
        private Vec3 slammed = Vec3.ZERO;

        @Override
        void said(MegaFightNet.Fx fx, int next, Vec3 at, Vec3 way, double t) {
            if (next == FireSpinAct.HOOP_AT) {
                step = FireSpinAct.ROLLS;
                diesAt = -1;
                Hoop was = hoops.get(fx.flags());
                hoops.put(fx.flags(), new Hoop(at, way, t, was == null ? Vec3.ZERO : was.now(t).subtract(at), was == null ? t : was.born));
                return;
            }
            if (next == GuardAct.OFF || next == FireSpinAct.DIES) {
                if (diesAt < 0) diesAt = t;
                step = GuardAct.OFF;
                return;
            }
            if (next == FireSpinAct.RAISES) {
                step = GuardAct.OFF;
                hoops.clear();
                diesAt = -1;
            }
            if (next == FireSpinAct.SLAMS) {
                slammedAt = t;
                slammed = at;
                slamWide = fx.radius();
            }
            goes(next, fx, at, way, t);
            wide = fx.radius();
        }

        @Override
        void draw(GuardPen p, double t) {
            if (step == FireSpinAct.RAISES) FieldFx.slamComes(p, at.x, at.y, at.z, wide, k(t), t);
            if (slammedAt >= 0) FieldFx.slam(p, slammed.x, slammed.y, slammed.z, slamWide, t - slammedAt);
            Entity e = ActsGuardClient.entity(user);
            if (step == FireSpinAct.SPINS && e != null) {
                Vec3 on = e.getPosition(ActsGuardClient.partial);
                FieldFx.spins(p, on.x, on.y, on.z, k(t), t);
            }
            double left = diesAt < 0 ? 1 : 1 - (t - diesAt) / (FireSpinAct.GOES / 20.0);
            if (left <= 0) {
                hoops.clear();
                return;
            }
            for (Hoop h : hoops.values()) {
                double until = diesAt < 0 ? t : diesAt;
                double on = (until - h.born) * 20 * FireSpinAct.SPEED;
                Vec3 now = h.now(until);
                Vec3 way = h.way.normalize();
                FieldFx.hoop(p, now.x, now.y, now.z, way.x, way.z, on, left, t);
            }
        }

        @Override
        public void clear() {
            super.clear();
            hoops.clear();
            slammedAt = diesAt = -1;
        }
    }
}
