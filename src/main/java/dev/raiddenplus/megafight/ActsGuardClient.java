package dev.raiddenplus.megafight;

import dev.raiddenplus.compat.RaidRender;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.*;

import static dev.raiddenplus.maxmove.MaxMoveFx.clamp01;

final class ActsGuardClient {
    private static final ActsPainter PAINTER = new ActsPainter(true);

    private ActsGuardClient() {}

    static void register() {
        addView("aurasphere", new Counter());
        addView("protect", new Protect());
        addView("earthquake", new Quake());
        addView("rocktomb", new Tomb());
        addView("leechseed", new Seeds());
        addView("overheat", new Fire());
        addView("icywind", new Wind());
        RaidRender.addCollector(false, context -> PAINTER.draw(context, BossActsClient.isBossHidden()));
    }

    static void addView(String move, ActView view) { PAINTER.addView(move, view); }

    private static final class Counter extends ActView {
        private final Eased radius = new Eased(0.25);
        private final Eased charge = new Eased(0.25);
        private double lastCharge;
        private double hitAt;

        @Override
        void onStep(MegaFightNet.Fx fx, int nextStep, Vec3 pos, Vec3 direction, double now) {
            boolean justStarted = updateStep(nextStep, fx, pos, direction, now) && nextStep == CounterAct.ABSORB;
            if (nextStep == GuardAct.OFF) return;
            if (justStarted) hitAt = 0;
            else if (fx.grow() > lastCharge + 1e-4) hitAt = now;
            lastCharge = fx.grow();
            radius.set(fx.radius(), now, justStarted);
            charge.set(fx.grow(), now, justStarted);
        }

        @Override
        void draw(GuardPen pen, double now) {
            Entity entity = getEntity(userId);
            double width = entity == null ? 1.5 : entity.getBbWidth();
            double height = Math.max(BossMaker.MIN_BOSS_METRES * BossMaker.BLOCKS_PER_METRE, entity == null ? 0 : entity.getBbHeight());
            switch (step) {
                case CounterAct.ABSORB -> GuardFx.drawAbsorbing(pen, pos, width, height, radius.get(now), charge.get(now), now - hitAt, now,
                        now - startedAt);
                case CounterAct.WARN -> GuardFx.drawBlastWarning(pen, pos, width, height, radius.get(now), charge.get(now),
                        getProgress(now), now);
                case CounterAct.BLAST -> GuardFx.drawBlast(pen, pos, radius.get(now), charge.get(now), now - startedAt);
                default -> {
                }
            }
        }
    }

    private static final class Protect extends ActView {
        private record SentBackAttack(int kind, Vec3 pos, Vec3 direction, double radius, int type, double startedAt,
                double duration, int id) {}

        private static final double GEM_SECONDS = 0.9;
        private static final double OPEN_SECONDS = 0.6;
        private final List<SentBackAttack> sentBack = new ArrayList<>();
        private boolean physical;
        private boolean willChange;
        private boolean broken;
        private double radius;
        private double damageShare;
        private double floorY;
        private double colourChangedAt;
        private double colourUntil;
        private double goneAt = -1;
        private Vec3 gonePos = Vec3.ZERO;

        @Override
        void onStep(MegaFightNet.Fx fx, int nextStep, Vec3 pos, Vec3 direction, double now) {
            double duration = fx.ticks() / 20.0;
            switch (nextStep) {
                case ProtectAct.GLINT -> sentBack.add(new SentBackAttack(nextStep, pos, direction, fx.radius(), (int) fx.grow(), now,
                        duration, -1));
                case ProtectAct.BALL, ProtectAct.WAVE ->
                        sentBack.add(new SentBackAttack(nextStep, pos, direction, fx.radius(), fx.flags(), now, duration, (int) fx.grow()));
                case ProtectAct.BALL_SPENT -> sentBack.removeIf(attack -> attack.id == (int) fx.grow());
                case GuardAct.OFF, ProtectAct.FADE -> {
                    boolean justBroke = nextStep == GuardAct.OFF && step == ProtectAct.SHIELD;
                    if (justBroke) sentBack.clear();
                    if (justBroke || nextStep == ProtectAct.FADE || step == ProtectAct.PLACE) {
                        broken = justBroke;
                        gonePos = this.pos;
                        goneAt = now;
                    }
                    step = nextStep;
                }
                default -> {
                    boolean isNew = updateStep(nextStep, fx, pos, direction, now);
                    boolean isPhysical = (fx.flags() & 1) != 0;
                    if (isNew && nextStep == ProtectAct.PLACE) {
                        goneAt = -1;
                        sentBack.clear();
                    }
                    if (isNew || isPhysical != physical) colourChangedAt = now;
                    physical = isPhysical;
                    willChange = (fx.flags() & 2) != 0;
                    colourUntil = now + duration;
                    radius = fx.radius();
                    damageShare = fx.grow();
                    floorY = getEntity(userId) instanceof Entity entity ? entity.getY() : pos.y - 1.5;
                }
            }
        }

        @Override
        void draw(GuardPen pen, double now) {
            if (goneAt >= 0) GuardFx.drawShatter(pen, gonePos, floorY, radius, physical, broken, now - goneAt);
            boolean isUp = step == ProtectAct.SHIELD;
            if (isUp || step == ProtectAct.PLACE) {
                double secondsLeft = colourUntil - now;
                double sinceGem = now - startedAt - GEM_SECONDS;
                double openness = 1;
                if (!isUp) openness = clamp01(sinceGem / OPEN_SECONDS);
                double changing = -1;
                if (isUp && willChange && secondsLeft < ProtectAct.FLICKER_TICKS / 20.0) changing = Math.max(0, secondsLeft);
                double length = Math.max(1e-6, Math.hypot(direction.x, direction.z));
                double directionX = direction.x / length, directionZ = direction.z / length;
                if (!isUp) {
                    GuardFx.drawGemLanding(pen, new Vec3(pos.x + directionX * radius * 0.45, floorY, pos.z + directionZ * radius * 0.45),
                            GuardFx.getGemColour(physical, true), sinceGem);
                }
                if (openness > 0) {
                    GuardFx.drawShield(pen, pos, floorY, radius, directionX, directionZ, physical, openness, damageShare, changing,
                            isUp ? now - colourChangedAt : 1, now);
                }
            }

            sentBack.removeIf(attack -> now - attack.startedAt > attack.duration);
            for (SentBackAttack attack : sentBack) {
                double age = now - attack.startedAt;
                Vec3 velocity = attack.direction.scale(20);
                switch (attack.kind) {
                    case ProtectAct.GLINT -> GuardFx.drawGlint(pen, attack.pos, attack.type, age / attack.duration);
                    case ProtectAct.BALL -> GuardFx.drawReturnedShot(pen, attack.pos.add(velocity.scale(age)), velocity, attack.radius,
                            attack.type, now);
                    default -> GuardFx.drawWave(pen, attack.pos, attack.direction, attack.radius + age * 20 * ProtectAct.WAVE_SPEED,
                            attack.duration - age, attack.type, now);
                }
            }
        }

        @Override
        public void clear() {
            super.clear();
            sentBack.clear();
            goneAt = -1;
        }
    }

    private static final class Quake extends ActView {
        private double radius;

        @Override
        void onStep(MegaFightNet.Fx fx, int nextStep, Vec3 pos, Vec3 direction, double now) {
            if (step == QuakeAct.QUAKE && nextStep == GuardAct.OFF) return;
            if (nextStep == QuakeAct.QUAKE) updateStep(nextStep, fx, pos, direction, now);
            else startStep(nextStep, fx, pos, direction, now);
            radius = fx.radius();
        }

        @Override
        void draw(GuardPen pen, double now) {
            if (step == QuakeAct.WARN) GuardFx.drawQuakeWarning(pen, pos, direction, radius, getProgress(now), now);
            else if (step == QuakeAct.QUAKE) GuardFx.drawQuake(pen, pos, direction, radius, now - startedAt);
        }
    }

    private static final class Tomb extends ActView {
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
            if (nextStep == RockTombAct.WARN) landedAt = goneAt = -1;
            else if (step == RockTombAct.WARN) landedAt = now;
            standing = nextStep != RockTombAct.WARN;
            updateStep(nextStep, fx, pos, direction, now);
        }

        @Override
        void draw(GuardPen pen, double now) {
            if (step == RockTombAct.WARN) {
                GuardFx.drawTombWarning(pen, pos, getProgress(now), now);
                GuardFx.drawTombRocks(pen, pos, 1 - (duration - (now - startedAt)) * 20 / RockTombAct.ROCK_FALL_TICKS);
            } else if (standing) GuardFx.drawTombRocks(pen, pos, 1);
            if (step == RockTombAct.TRAPPED) {
                GuardFx.drawStormGem(pen, pos.add(2.5 * direction.x, 0, 2.5 * direction.z), getProgress(now), now);
            }
            if (landedAt >= 0) GuardFx.drawTombLanding(pen, pos, now - landedAt);
            if (goneAt >= 0) GuardFx.drawTombCrumbling(pen, pos, now - goneAt);
        }

        @Override
        public void clear() {
            super.clear();
            landedAt = goneAt = -1;
            standing = false;
        }
    }

    private static final class Seeds extends ActView {
        private record Patch(int step, Vec3 pos, Vec3 from, double startedAt, double duration) {}

        private final Map<Integer, Patch> patches = new HashMap<>();
        private final Map<Integer, Double> lastFedAt = new HashMap<>();
        private double radius;

        @Override
        void onStep(MegaFightNet.Fx fx, int nextStep, Vec3 pos, Vec3 direction, double now) {
            step = nextStep;
            if (nextStep == GuardAct.OFF) {
                clear();
            } else if (nextStep == SeedAct.FEED) {
                lastFedAt.put((int) fx.grow(), now);
            } else {
                radius = fx.radius();
                patches.put(fx.flags(), new Patch(nextStep, pos, direction, now, fx.ticks() / 20.0));
            }
        }

        @Override
        void draw(GuardPen pen, double now) {
            lastFedAt.values().removeIf(lastFed -> now - lastFed > 0.9);
            patches.forEach((id, patch) -> {
                double age = now - patch.startedAt;
                double progress = clamp01(age / patch.duration);
                double growth = patch.step == SeedAct.GROW ? clamp01(age / 0.7) : 1;
                double dryness = patch.step == SeedAct.WITHER ? progress : 0;
                if (patch.step == SeedAct.THROW) GuardFx.drawSeed(pen, patch.from, patch.pos, radius, progress);
                else GuardFx.drawVines(pen, patch.pos, radius, growth, dryness, isFeeding(patch.pos), id, now);
            });

            if (!(getEntity(userId) instanceof Entity boss)) return;

            Vec3 heart = boss.getPosition(partialTick).add(0, boss.getBbHeight() * 0.55, 0);
            lastFedAt.forEach((id, lastFed) -> {
                if (getEntity(id) instanceof Entity entity) {
                    GuardFx.drawSapDrain(pen, entity.getPosition(partialTick).add(0, entity.getBbHeight() * 0.5, 0), heart,
                            now - lastFed < 0.6 ? 1 : 0.5, now);
                }
            });
        }

        private boolean isFeeding(Vec3 pos) {
            for (int id : lastFedAt.keySet()) {
                if (getEntity(id) instanceof Entity entity
                        && GuardShape.isInSeeds(Math.hypot(entity.getX() - pos.x, entity.getZ() - pos.z), entity.getBbWidth() / 2)) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public void clear() {
            super.clear();
            patches.clear();
            lastFedAt.clear();
        }
    }

    private static final class Fire extends ActView {
        private final Eased radius = new Eased(0.12);
        private final Eased x = new Eased(0.12);
        private final Eased z = new Eased(0.12);

        @Override
        void onStep(MegaFightNet.Fx fx, int nextStep, Vec3 pos, Vec3 direction, double now) {
            if (nextStep == GuardAct.OFF && step == OverheatAct.FLARE) return;
            boolean isBurning = step == OverheatAct.BURN || step == OverheatAct.FLARE_WARNING;
            boolean justStarted = !isBurning || nextStep == OverheatAct.BURN && step != OverheatAct.BURN;
            updateStep(nextStep, fx, pos, direction, now);
            if (nextStep != GuardAct.OFF) {
                radius.set(fx.radius(), now, justStarted);
                x.set(pos.x, now, justStarted);
                z.set(pos.z, now, justStarted);
            } else if (isBurning) {
                step = OverheatAct.BURN_OUT;
                startedAt = now;
                this.pos = new Vec3(x.target, pos.y, z.target);
            }
        }

        @Override
        void draw(GuardPen pen, double now) {
            double currentRadius = radius.get(now);
            Vec3 centre = new Vec3(x.get(now), pos.y, z.get(now));
            switch (step) {
                case OverheatAct.BURN -> GuardFx.drawFire(pen, centre, currentRadius, -1, now);
                case OverheatAct.FLARE_WARNING -> GuardFx.drawFire(pen, centre, currentRadius, getProgress(now), now);
                case OverheatAct.FLARE -> GuardFx.drawFlare(pen, centre, currentRadius, now - startedAt, now);
                case OverheatAct.BURN_OUT -> {
                    double remaining = 1 - (now - startedAt) / 0.6;
                    if (remaining > 0) GuardFx.drawFire(pen, centre, Math.max(0.6, currentRadius * remaining), -1, now);
                }
                default -> {
                }
            }
        }
    }

    private static final class Wind extends ActView {
        private record Chill(double startedAt, double endsAt) {}

        private final Map<Integer, Chill> chilled = new HashMap<>();
        private double radius;
        private double frontSpeed;

        @Override
        void onStep(MegaFightNet.Fx fx, int nextStep, Vec3 pos, Vec3 direction, double now) {
            if (nextStep == IcyWindAct.CHILLED) {
                chilled.put((int) fx.grow(), new Chill(now, now + fx.ticks() / 20.0));
            } else if (nextStep == GuardAct.OFF) {
                step = nextStep;
                chilled.replaceAll((id, chill) -> new Chill(chill.startedAt, Math.min(chill.endsAt, now + 0.4)));
            } else {
                updateStep(nextStep, fx, pos, direction, now);
                radius = fx.radius();
                if (nextStep == IcyWindAct.BLOW_WIND) frontSpeed = fx.grow() * 20;
            }
        }

        @Override
        void draw(GuardPen pen, double now) {
            boolean isBlowing = step == IcyWindAct.BLOW_WIND;
            if (step == IcyWindAct.BREATHE_IN && getEntity(userId) instanceof Entity entity) {
                Vec3 mouth = BodyPoints.findMuzzle(entity);
                if (mouth == null) {
                    mouth = entity.getPosition(partialTick).add(direction.scale(entity.getBbWidth() / 2))
                            .add(0, entity.getBbHeight() * 0.8, 0);
                }
                GuardFx.drawIceBreath(pen, mouth, getProgress(now), now);
            } else if (isBlowing || step == IcyWindAct.DIE_DOWN) {
                double strength = isBlowing ? 1 : 1 - getProgress(now);
                if (strength > 0) {
                    GuardFx.drawBlizzardWind(pen, getArenaCentre(pos.y), radius, pos, isBlowing ? 1 + (now - startedAt) * frontSpeed : 1e9,
                            direction, strength, now);
                }
            }

            chilled.values().removeIf(chill -> now > chill.endsAt);
            chilled.forEach((id, chill) -> {
                if (getEntity(id) instanceof Entity target && !target.isSpectator()) {
                    GuardFx.drawFrost(pen, target.getPosition(partialTick), (now - chill.startedAt) / 0.4,
                            clamp01((chill.endsAt - now) / 0.8), id, now);
                }
            });
        }

        @Override
        public void clear() {
            super.clear();
            chilled.clear();
        }
    }
}
