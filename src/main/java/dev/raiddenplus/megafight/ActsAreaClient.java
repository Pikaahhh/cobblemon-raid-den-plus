package dev.raiddenplus.megafight;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;

import static dev.raiddenplus.maxmove.MaxMoveFx.clamp01;

final class ActsAreaClient {
    private ActsAreaClient() {}

    static void register() {
        ActsGuardClient.addView("rockslide", new Water());
        ActsGuardClient.addView("blizzard", new Blizzard());
        ActsGuardClient.addView("iciclecrash", new Icicles());
        ActsGuardClient.addView("toxicspikes", new Spikes());
        ActsGuardClient.addView("spikes", new Spikes());
        ActsGuardClient.addView("discharge", new Discharge());
        ActsGuardClient.addView("thunder", new Thunder());
        ActsGuardClient.addView("leafstorm", new Storms());
        ActsGuardClient.addView("smokescreen", new Smoke());
        ActsGuardClient.addView("firespin", new FireSpin());
    }

    private static final class Water extends ActView {
        private double angle;
        private double arenaRadius;
        private double landedAt = -1, goneAt = -1;
        private boolean standing;

        @Override
        void onStep(MegaFightNet.Fx fx, int nextStep, Vec3 pos, Vec3 direction, double now) {
            if (nextStep == GuardAct.OFF) {
                if (standing) goneAt = now;
                standing = false;
                step = nextStep;
                return;
            }
            if (nextStep == MuddyWaterAct.DROP_ROCKS) landedAt = goneAt = -1;
            else if (step == MuddyWaterAct.DROP_ROCKS) landedAt = now;
            standing = nextStep != MuddyWaterAct.DROP_ROCKS;
            updateStep(nextStep, fx, pos, direction, now);
            angle = Math.atan2(direction.z, direction.x);
            arenaRadius = fx.radius();
        }

        @Override
        void draw(GuardPen pen, double now) {
            double age = now - startedAt;
            switch (step) {
                case MuddyWaterAct.DROP_ROCKS ->
                    AreaAttackRenderer.drawRocks(pen, pos, arenaRadius, angle, Math.min(0.999, getProgress(now)),
                            1 - (duration - age) * 20 / MuddyWaterAct.ROCK_FALL_TICKS, now);
                case MuddyWaterAct.GATHER_WATER ->
                    AreaAttackRenderer.drawWaterWarning(pen, pos, arenaRadius, angle,
                            getEntity(userId) instanceof Entity entity ? entity.getBbWidth() : 1.5, getProgress(now), now);
                case MuddyWaterAct.FLOOD -> AreaAttackRenderer.drawFlood(pen, pos, arenaRadius, angle,
                        FieldShape.floodRadius(age * 20), 1, now);
                case MuddyWaterAct.DRAIN -> AreaAttackRenderer.drawFlood(pen, pos, arenaRadius, angle, 1e3, 1 - getProgress(now), now);
                default -> {
                }
            }

            if (standing) AreaAttackRenderer.drawRocks(pen, pos, arenaRadius, angle, 1, 1.2, now);
            if (landedAt >= 0) AreaAttackRenderer.drawRockLanding(pen, pos, arenaRadius, angle, now - landedAt);
            if (goneAt >= 0) AreaAttackRenderer.drawRocksCrumbling(pen, pos, arenaRadius, angle, now - goneAt);
        }

        @Override
        public void clear() {
            super.clear();
            standing = false;
            landedAt = goneAt = -1;
        }
    }

    private static final class Blizzard extends ActView {
        private double safeRadius;
        private int safeSpot;

        @Override
        void onStep(MegaFightNet.Fx fx, int nextStep, Vec3 pos, Vec3 direction, double now) {
            if (nextStep == BlizzardAct.BLOW && fx.flags() != safeSpot) step = GuardAct.OFF;
            safeSpot = fx.flags();
            updateStep(nextStep, fx, pos, direction, now);
            safeRadius = fx.radius();
        }

        @Override
        void draw(GuardPen pen, double now) {
            if (step == GuardAct.OFF) return;

            double arenaRadius = MegaFightClient.getState().wall().radius();
            double ticksLeft = (duration - (now - startedAt)) * 20;
            boolean isBlowing = step == BlizzardAct.BLOW;
            boolean isWarning = step == BlizzardAct.WARN;
            double nextSpotProgress = -1;
            if (isWarning) nextSpotProgress = getProgress(now);
            if (isBlowing && direction.lengthSqr() > 0.01 && ticksLeft < BlizzardAct.NEXT_SPOT_WARNING_TICKS) {
                nextSpotProgress = 1 - Math.max(0, ticksLeft) / BlizzardAct.NEXT_SPOT_WARNING_TICKS;
            }
            double strength = 1;
            if (isWarning) strength = 0.2 * getProgress(now);
            else if (!isBlowing) strength = 1 - getProgress(now);
            else if (safeSpot == 0) strength = clamp01((now - startedAt) / 0.4);
            Vec3 arenaCentre = getArenaCentre(pos.y);
            AreaAttackRenderer.drawBlizzard(pen, arenaCentre, arenaRadius, pos, safeRadius,
                    isWarning ? pos : pos.add(direction.x, 0, direction.z), nextSpotProgress, strength, now);
            if (!isBlowing) return;
            for (Player player : Minecraft.getInstance().level.players()) {
                Vec3 playerPos = player.getPosition(partialTick);
                if (!player.isSpectator() && Math.hypot(playerPos.x - pos.x, playerPos.z - pos.z) > safeRadius + BlizzardAct.EDGE_LENIENCY
                        && Math.hypot(playerPos.x - arenaCentre.x, playerPos.z - arenaCentre.z) <= arenaRadius + 1) {
                    GuardFx.drawFrost(pen, playerPos, 1, 1, player.getId(), now);
                }
            }
        }
    }

    private abstract static class AreaGroup extends ActView {
        record Area(int step, Vec3 pos, Vec3 from, double radius, double startedAt, double duration) {
            double getProgress(double now) { return clamp01((now - startedAt) / duration); }
        }

        final Map<Integer, Area> areas = new HashMap<>();

        final void put(int id, MegaFightNet.Fx fx, int nextStep, Vec3 pos, Vec3 direction, double now) {
            areas.put(id, new Area(nextStep, pos, direction, fx.radius(), now, Math.max(1, fx.ticks()) / 20.0));
        }

        final void removeExpired(double now, double extraSeconds) {
            areas.values().removeIf(area -> now - area.startedAt > area.duration + extraSeconds);
        }

        @Override
        public void clear() {
            super.clear();
            areas.clear();
        }
    }

    private static final class Icicles extends AreaGroup {
        @Override
        void onStep(MegaFightNet.Fx fx, int nextStep, Vec3 pos, Vec3 direction, double now) {
            step = nextStep;
            if (nextStep == GuardAct.OFF) areas.values().removeIf(area -> area.step() != IcicleAct.BREAK);
            else put((int) fx.grow(), fx, nextStep, pos, direction, now);
        }

        @Override
        void draw(GuardPen pen, double now) {
            removeExpired(now, 1);
            areas.forEach((id, area) -> {
                double age = now - area.startedAt();
                double fallProgress = clamp01(1 - (area.duration() - age) * 20 / IcicleAct.FALL_TICKS);
                switch (area.step()) {
                    case IcicleAct.MARK -> AreaAttackRenderer.drawIcicleWarning(pen, area.pos(), area.radius(), area.getProgress(now),
                            fallProgress, id, now);
                    case IcicleAct.LAND -> AreaAttackRenderer.drawIcicleLanding(pen, area.pos(), age, id);
                    default -> AreaAttackRenderer.drawIcicleBreaking(pen, area.pos(), age, id);
                }
            });
        }
    }

    private static final class Spikes extends AreaGroup {
        private boolean toxic;
        private final Map<Integer, Double> poisonedUntil = new HashMap<>();

        @Override
        void onStep(MegaFightNet.Fx fx, int nextStep, Vec3 pos, Vec3 direction, double now) {
            if (nextStep == SpikesAct.POISONED) {
                poisonedUntil.put((int) fx.grow(), now + fx.ticks() / 20.0);
                return;
            }
            step = nextStep;
            if (nextStep == GuardAct.OFF) {
                areas.clear();
                return;
            }
            toxic = fx.grow() > 0;
            put(fx.flags(), fx, nextStep, pos, direction, now);
        }

        @Override
        void draw(GuardPen pen, double now) {
            areas.forEach((id, area) -> {
                if (area.step() == SpikesAct.THROWN) {
                    AreaAttackRenderer.drawFlyingSpikes(pen, area.from(), area.pos(), area.radius(), toxic, area.getProgress(now), id, now);
                } else {
                    double growth = 1;
                    if (area.step() == SpikesAct.STAY) growth = (now - area.startedAt()) / 0.35;
                    double fade = area.step() == SpikesAct.CLEAR ? area.getProgress(now) : 0;
                    AreaAttackRenderer.drawSpikes(pen, area.pos(), area.radius(), toxic, growth, fade, id, now);
                }
            });

            poisonedUntil.values().removeIf(until -> now > until);
            for (int id : poisonedUntil.keySet()) {
                if (getEntity(id) instanceof Entity entity && !entity.isSpectator()) {
                    AreaAttackRenderer.drawPoisoned(pen, entity.getPosition(partialTick), entity.getBbHeight(), now);
                }
            }
        }

        @Override
        public void clear() {
            super.clear();
            poisonedUntil.clear();
        }
    }

    private static final class Discharge extends ActView {
        private final Eased x = new Eased(0.12), z = new Eased(0.12);
        private double radius;

        @Override
        void onStep(MegaFightNet.Fx fx, int nextStep, Vec3 pos, Vec3 direction, double now) {
            boolean justStarted = updateStep(nextStep, fx, pos, direction, now) && nextStep == DischargeAct.CHARGE;
            if (nextStep == GuardAct.OFF) return;
            x.set(pos.x, now, justStarted);
            z.set(pos.z, now, justStarted);
            radius = fx.radius();
        }

        @Override
        void draw(GuardPen pen, double now) {
            Vec3 centre = new Vec3(x.get(now), pos.y, z.get(now));
            if (step == DischargeAct.CHARGE) {
                AreaAttackRenderer.drawElectricCharging(pen, centre, radius,
                        getEntity(userId) instanceof Entity entity ? entity.getBbHeight() : 2, getProgress(now), now);
            } else if (step == DischargeAct.FIELD || step == DischargeAct.FADE) {
                AreaAttackRenderer.drawElectricField(pen, centre, radius, step == DischargeAct.FADE ? 1 - getProgress(now) : 1, now);
            }
        }
    }

    private static final class Thunder extends AreaGroup {
        private static final String[] CALL_EFFECTS = {"thunder_actor", "thunder_actorring", "thunder_actorcloud"};
        private static final String[] STRIKE_EFFECTS = {"thunder_target", "thunder_actorfloorscorch", "thunder_actorsmoke"};

        @Override
        void onStep(MegaFightNet.Fx fx, int nextStep, Vec3 pos, Vec3 direction, double now) {
            step = nextStep;
            switch (nextStep) {
                case ThunderAct.CALL_STORM -> {
                    for (String effect : CALL_EFFECTS) AreaFx.playCobblemon(effect, pos);
                    startedAt = now;
                }
                case ThunderAct.MARK -> put((int) fx.grow(), fx, nextStep, pos, direction, now);
                case ThunderAct.STRIKE -> {
                    for (String effect : STRIKE_EFFECTS) AreaFx.playCobblemon(effect, pos);
                    areas.remove((int) fx.grow());
                }
                case GuardAct.OFF -> areas.clear();
                default -> {
                }
            }
        }

        @Override
        void draw(GuardPen pen, double now) {
            removeExpired(now, 0.2);
            double progress = (now - startedAt) * 20 / ThunderAct.CALL_TICKS;
            if (step == ThunderAct.CALL_STORM && progress < 1 && getEntity(userId) instanceof Entity entity) {
                AreaAttackRenderer.drawLightningCall(pen, entity.getPosition(partialTick), entity.getBbHeight(), progress, now);
            }
            areas.forEach((id, area) -> AreaAttackRenderer.drawBoltWarning(pen, area.pos(), area.radius(), area.getProgress(now), id, now));
        }
    }

    private static final class Storms extends AreaGroup {
        @Override
        void onStep(MegaFightNet.Fx fx, int nextStep, Vec3 pos, Vec3 direction, double now) {
            step = nextStep;
            if (nextStep == GuardAct.OFF) areas.clear();
            else put(fx.flags(), fx, nextStep, pos, direction, now);
        }

        @Override
        void draw(GuardPen pen, double now) {
            areas.forEach((id, area) -> {
                if (area.step() == LeafStormAct.WARN) {
                    AreaAttackRenderer.drawLeafStormWarning(pen, area.pos(), area.radius(), area.getProgress(now), id, now);
                } else {
                    AreaAttackRenderer.drawLeafStorm(pen, area.pos(), area.radius(),
                            area.step() == LeafStormAct.END ? 1 - area.getProgress(now) : 1, id, now);
                }
            });
        }
    }

    private static final class Smoke extends ActView {
        private double spreadPerSecond;

        @Override
        void onStep(MegaFightNet.Fx fx, int nextStep, Vec3 pos, Vec3 direction, double now) {
            if (nextStep == GuardAct.OFF && step == SmokeAct.CLEAR) return;
            if (nextStep == GuardAct.OFF && step == SmokeAct.STAY) {
                step = SmokeAct.CLEAR;
                startedAt = now;
                duration = SmokeAct.CLEAR_TICKS / 20.0;
                return;
            }
            updateStep(nextStep, fx, nextStep == SmokeAct.CLEAR ? this.pos : pos, direction, now);
            spreadPerSecond = fx.grow() * 20;
        }

        @Override public boolean hidesBoss() { return step == SmokeAct.STAY; }

        @Override
        void draw(GuardPen pen, double now) {
            if (step == GuardAct.OFF) return;
            boolean wasHidden = pen.isGroundHidden;
            boolean hasSettled = step == SmokeAct.STAY;
            pen.isGroundHidden = false;
            double strength = hasSettled ? 1 : 1 - getProgress(now);
            if (step == SmokeAct.BREATHE) {
                Vec3 mouth = BodyPoints.findMuzzle(getEntity(userId));
                AreaAttackRenderer.drawSmokeBreath(pen, mouth == null ? pos.add(0, 2, 0) : mouth, direction, getProgress(now), now);
            } else if (strength > 0) {
                AreaAttackRenderer.drawSmokeCover(pen, getArenaCentre(pos.y), MegaFightClient.getState().wall().radius(), pos,
                        hasSettled ? 1 + (now - startedAt) * spreadPerSecond : 1e3, strength, now);
            } else {
                step = GuardAct.OFF;
            }
            pen.isGroundHidden = wasHidden;
        }
    }

    private static final class FireSpin extends ActView {
        private record Hoop(Vec3 pos, Vec3 direction, double updatedAt, Vec3 offset, double createdAt) {
            Vec3 getPos(double now) {
                return pos.add(direction.scale((now - updatedAt) * 20)).add(offset.scale(Math.max(0, 1 - (now - updatedAt) / 0.2)));
            }
        }

        private final Map<Integer, Hoop> hoops = new HashMap<>();
        private double radius;
        private double slammedAt = -1;
        private double slamRadius;
        private double dyingSince = -1;
        private Vec3 slamPos = Vec3.ZERO;

        @Override
        void onStep(MegaFightNet.Fx fx, int nextStep, Vec3 pos, Vec3 direction, double now) {
            if (nextStep == FireSpinAct.HOOP_MOVED) {
                step = FireSpinAct.ROLL_HOOPS;
                dyingSince = -1;
                Hoop previous = hoops.get(fx.flags());
                Vec3 offset = Vec3.ZERO;
                double createdAt = now;
                if (previous != null) {
                    offset = previous.getPos(now).subtract(pos);
                    createdAt = previous.createdAt;
                }
                hoops.put(fx.flags(), new Hoop(pos, direction, now, offset, createdAt));
                return;
            }

            if (nextStep == GuardAct.OFF || nextStep == FireSpinAct.DIE_DOWN) {
                if (dyingSince < 0) dyingSince = now;
                step = GuardAct.OFF;
                return;
            }
            if (nextStep == FireSpinAct.RAISE_STAFF) {
                step = GuardAct.OFF;
                hoops.clear();
                dyingSince = -1;
            }

            updateStep(nextStep, fx, pos, direction, now);
            radius = fx.radius();
            if (nextStep == FireSpinAct.SLAM) {
                slammedAt = now;
                slamPos = pos;
                slamRadius = radius;
            }
        }

        @Override
        void draw(GuardPen pen, double now) {
            if (step == FireSpinAct.RAISE_STAFF) AreaAttackRenderer.drawSlamWarning(pen, pos, radius, getProgress(now), now);
            if (slammedAt >= 0) AreaAttackRenderer.drawSlam(pen, slamPos, slamRadius, now - slammedAt);
            if (step == FireSpinAct.SPIN_UP && getEntity(userId) instanceof Entity entity) {
                AreaAttackRenderer.drawFireSpin(pen, entity.getPosition(partialTick), getProgress(now), now);
            }
            double movesUntil = dyingSince < 0 ? now : dyingSince;
            double strength = 1 - (now - movesUntil) / (FireSpinAct.DIE_DOWN_TICKS / 20.0);
            if (strength <= 0) hoops.clear();
            for (Hoop hoop : hoops.values()) {
                AreaAttackRenderer.drawHoop(pen, hoop.getPos(movesUntil), hoop.direction.normalize(),
                        (movesUntil - hoop.createdAt) * 20 * FireSpinAct.HOOP_SPEED, strength, now);
            }
        }

        @Override
        public void clear() {
            super.clear();
            hoops.clear();
            slammedAt = dyingSince = -1;
        }
    }
}
