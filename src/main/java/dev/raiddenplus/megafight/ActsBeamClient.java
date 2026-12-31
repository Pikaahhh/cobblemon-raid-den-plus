package dev.raiddenplus.megafight;

import dev.raiddenplus.maxmove.MaxMoveFx;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.function.Consumer;

import static dev.raiddenplus.maxmove.MaxMoveFx.hash;
import static dev.raiddenplus.megafight.ActView.*;
import static dev.raiddenplus.megafight.PlayingScript.toArray;

final class ActsBeamClient {
    private static final int FIRE = 9;
    private static final int WATER = 10;
    private static final int GRASS = 11;
    private static final int NORMAL = 0;
    private static final int BUG = 6;
    private static final double TICK_SECONDS = 0.05;
    private static final double BEAM_END_HEIGHT = 1.0;
    private static final List<PlayingScript> ACTIVE_EFFECTS = new ArrayList<>();

    private static final String[][] CANNON_LOCATORS = {{"special"}, {"cannon_left", "water_jet_left"}, {"cannon_right", "water_jet_right"}};
    private static final List<PlayingScript> CANNON_STREAMS = new ArrayList<>();

    private ActsBeamClient() {}

    static void register() {
        addView("flamethrower", ActsBeamClient::handleFlamethrower);
        addView("hydropump", ActsBeamClient::handleHydroPump);
        addView("fireblast", ActsBeamClient::handleFireBlast);
        addView("boomburst", ActsBeamClient::handleBoomburst);
        ActsGuardClient.addView("pinmissile", new Pins());
        addView("roar", ActsBeamClient::handleRoar);
        addView(MetronomeAct.MOVE_ID, fx -> {
            if (fx.target() == MetronomeAct.WAG_PHASE) {
                playOnce(new PlayingScript("metronome@wags", 118, NORMAL, fx.user(), 0.05, HandFxClient.now()), fx.ticks());
            }
        });

        HandFxRenderer.EXTRAS.add(new HandFxClient.Extra() {
            @Override public boolean isActive() {
                return MegaFightClient.isActive() && !ACTIVE_EFFECTS.isEmpty();
            }

            @Override
            public void draw(double now, MaxMoveFx.Painter painter) {
                turnHeads(now);
                aimCannons();
                ACTIVE_EFFECTS.removeIf(effect -> !effect.draw(now, painter));
            }
        });
    }

    private static void addView(String move, Consumer<MegaFightNet.Fx> handler) {
        BossActsClient.addView(move, handler, () -> {
            ACTIVE_EFFECTS.clear();
            fireBeam = solarBeam = mainStream = fireball = null;
            beamsFired = false;
        });
    }

    private static PlayingScript play(PlayingScript played) {
        ACTIVE_EFFECTS.add(played);
        return played;
    }

    private static void playOnce(PlayingScript played, int ticks) {
        play(played).use.releaseTime = played.use.chargeSeconds;
        played.use.loopSeconds = ticks * TICK_SECONDS;
    }

    // Not every model says where its mouth is so this takes a guess from its size
    private static Vec3 guessMouth(Entity entity, double heightShare) {
        MaxMoveFx.Body body = EffectBodies.getBody(entity);
        return new Vec3(body.x(), body.y() + body.height() * heightShare, body.z())
                .add(Vec3.directionFromRotation(0, entity.getYRot()).scale(body.width() * 0.5));
    }

    private static void release(PlayingScript played, double now, double duration) {
        played.use.releaseTime = now - played.startedAt;
        played.use.loopSeconds = duration;
    }

    private static void stop(@Nullable PlayingScript played, double now) {
        if (played == null) return;
        double elapsed = now - played.startedAt;
        if (played.use.releaseTime < 0) played.use.stopTime = elapsed;
        played.use.loopSeconds = Math.min(played.use.loopSeconds, Math.max(0, elapsed - Math.max(0, played.use.releaseTime)));
        for (HandFx.Shot shot : played.use.shots) if (shot.hitTime < 0) shot.hitTime = elapsed;
    }

    private static void shootBeam(PlayingScript played, double now, Vec3 from, Vec3 to, double radius, double life, double floor) {
        played.addShot(now, from, to.subtract(from).scale(1 / life), radius, life, floor).isRay = true;
    }

    private static void aim(PlayingScript played, Vec3 from, Vec3 to) {
        for (HandFx.Shot shot : played.use.shots) {
            System.arraycopy(toArray(from), 0, shot.from, 0, 3);
            System.arraycopy(toArray(to.subtract(from).scale(1 / shot.life)), 0, shot.velocity, 0, 3);
        }
    }

    private static @Nullable PlayingScript fireBeam, solarBeam;
    private static boolean beamsFired;
    private static int headsUserId = -1;
    private static Vec3 headsPos = Vec3.ZERO;
    private static double headsAngle;
    private static double headsUpdatedAt;
    private static double degreesPerSecond;
    private static double angleOffset;

    private static void handleFlamethrower(MegaFightNet.Fx fx) {
        double now = HandFxClient.now();
        double serverAngle = Math.toDegrees(Math.atan2(fx.dz(), fx.dx()));
        double duration = fx.ticks() * TICK_SECONDS;
        if (fx.target() == HeadsAct.OFF) {
            stop(fireBeam, now);
            stop(solarBeam, now);
            fireBeam = solarBeam = null;
            beamsFired = false;
            return;
        }

        headsUserId = fx.user();
        headsPos = getPos(fx);
        if (fx.target() == HeadsAct.AIM) {
            headsAngle = serverAngle;
            angleOffset = degreesPerSecond = 0;
            headsUpdatedAt = now;
            fireBeam = play(new PlayingScript("flamethrower", 2053, FIRE, fx.user(), duration, now));
            solarBeam = play(new PlayingScript("solarbeam", 2076, GRASS, fx.user(), duration, now));
            return;
        }

        if (fireBeam == null || solarBeam == null) return;
        angleOffset = Mth.wrapDegrees(getHeadsAngle(now) - serverAngle);
        degreesPerSecond = fx.grow() * 20;
        headsAngle = serverAngle;
        headsUpdatedAt = now;
        if (beamsFired) return;
        beamsFired = true;
        release(fireBeam, now, duration);
        release(solarBeam, now, duration);
        shootBeam(fireBeam, now, headsPos, headsPos.add(1, 0, 0), HeadsAct.FIRE_BEAM_HALF_WIDTH, duration, headsPos.y);
        shootBeam(solarBeam, now, headsPos, headsPos.add(1, 0, 0), HeadsAct.SOLAR_BEAM_HALF_WIDTH, duration, headsPos.y);
    }

    // Which way the heads are facing while they fire both beams. They keep turning between updates and ease out any jump
    private static double getHeadsAngle(double now) {
        double elapsed = now - headsUpdatedAt;
        return headsAngle + degreesPerSecond * Math.min(elapsed, 1) + angleOffset * Math.max(0, 1 - elapsed / 0.4);
    }

    private static void turnHeads(double now) {
        if (fireBeam == null || solarBeam == null || !(getEntity(headsUserId) instanceof Entity entity)) return;
        aimHead(fireBeam, entity, "mouth", getHeadsAngle(now) + HeadsAct.ANGLE_BETWEEN_BEAMS / 2);
        aimHead(solarBeam, entity, "mouth2", getHeadsAngle(now) - HeadsAct.ANGLE_BETWEEN_BEAMS / 2);
    }

    private static void aimHead(PlayingScript played, Entity entity, String locator, double degrees) {
        Vec3 direction = new Vec3(Math.cos(Math.toRadians(degrees)), 0, Math.sin(Math.toRadians(degrees)));
        Vec3 mouth = BodyPoints.findLocator(entity, locator);
        Vec3 end = headsPos.add(direction.scale(getDistanceToWall(headsPos, direction))).add(0, BEAM_END_HEIGHT, 0);
        if (mouth == null) mouth = guessMouth(entity, 0.75);
        played.use.mouthPos = toArray(mouth);
        played.use.targetPos = toArray(end);
        aim(played, mouth, end);
    }

    private static double getDistanceToWall(Vec3 from, Vec3 direction) {
        MegaFightNet.State state = MegaFightClient.state;
        return ShurikenAct.getBarrierDistance(from.x - state.wall().x(), from.z - state.wall().z(), direction.x, direction.z,
                state.wall().radius());
    }

    private static @Nullable PlayingScript mainStream;
    private static Vec3 joinPos = Vec3.ZERO;
    private static int cannonUserId = -1;

    private static void handleHydroPump(MegaFightNet.Fx fx) {
        double now = HandFxClient.now();
        double duration = fx.ticks() * TICK_SECONDS;
        cannonUserId = fx.user();
        switch (fx.target()) {
            case HydroAct.AIM -> {
                stop(mainStream, now);
                mainStream = play(new PlayingScript("hydropump", 2056, WATER, fx.user(), duration, now));
                joinPos = getPos(fx).add(0, 1.4, 0);
            }
            case HydroAct.FIRE -> {
                if (mainStream == null) mainStream = play(new PlayingScript("hydropump", 2056, WATER, fx.user(), 0, now));
                Vec3 end = getPos(fx).add(getDirection(fx).scale(fx.grow())).add(0, 1.2, 0);
                joinPos = getPos(fx).add(0, 1.4, 0);
                release(mainStream, now, duration);
                mainStream.use.targetPos = toArray(end);
                shootBeam(mainStream, now, joinPos, end, HydroAct.HALF_WIDTH * 0.85, duration, fx.y());
                CANNON_STREAMS.clear();
                for (int i = 0; i < CANNON_LOCATORS.length; i++) {
                    CANNON_STREAMS.add(play(new PlayingScript("hydropump@feed", 56, WATER, fx.user(), 0, now)));
                    shootBeam(CANNON_STREAMS.get(i), now, joinPos.add(0, 1, 0), joinPos, i == 0 ? 0.8 : 0.5, duration, fx.y());
                }
            }
            case HydroAct.OFF -> {
                stop(mainStream, now);
                CANNON_STREAMS.forEach(played -> stop(played, now));
                mainStream = null;
                CANNON_STREAMS.clear();
            }
            default -> mainStream = null;
        }
    }

    private static void aimCannons() {
        Entity entity = getEntity(cannonUserId);
        if (entity == null || mainStream == null) return;
        for (int i = 0; i < CANNON_LOCATORS.length; i++) {
            Vec3 pos = BodyPoints.findLocator(entity, CANNON_LOCATORS[i]);
            if (pos == null) pos = BodyPoints.findMuzzle(entity);
            if (pos == null) pos = guessMouth(entity, i == 0 ? 1 : 0.5);
            if (i == 0 && mainStream.use.releaseTime < 0) {
                mainStream.use.mouthPos = toArray(pos);
                mainStream.use.targetPos = toArray(joinPos);
            }
            if (i < CANNON_STREAMS.size()) aim(CANNON_STREAMS.get(i), pos, joinPos);
        }
    }

    private static @Nullable PlayingScript fireball;

    private static void handleFireBlast(MegaFightNet.Fx fx) {
        double now = HandFxClient.now();
        double life = fx.ticks() * TICK_SECONDS;
        Vec3 pos = getPos(fx);
        switch (fx.target()) {
            case FireBlastAct.AIM -> {
                fireball = play(new PlayingScript("fireblast", 126, FIRE, fx.user(), life, now));
                fireball.use.targetPos = toArray(pos);
            }
            case FireBlastAct.BALL -> {
                if (!(getEntity(fx.user()) instanceof Entity entity)) return;
                if (fireball == null) fireball = play(new PlayingScript("fireblast", 126, FIRE, fx.user(), 0, now));
                release(fireball, now, life);
                Vec3 from = BodyPoints.findMuzzle(entity);
                if (from == null) from = guessMouth(entity, 0.85);
                fireball.addShot(now, from, pos.add(0, 0.6, 0).subtract(from).scale(1 / life), 1.9, life, pos.y);
            }
            case FireBlastAct.ARMS -> {
                fireball = null;
                for (double armAngle : FireBlastAct.ARM_ANGLES) {
                    shootToWall("fireblast@arm", 126, FIRE, now, pos, BeamAct.rotate(getDirection(fx), armAngle), FireBlastAct.ARM_SPEED,
                            FireBlastAct.ARM_WIDTH, 0.4);
                }
            }
            default -> {
                stop(fireball, now);
                fireball = null;
            }
        }
    }

    private static void shootToWall(String script, int moveNumber, int type, double now, Vec3 from, Vec3 direction, double blocksPerTick,
            double radius, double height) {
        long seed = (long) (now * 1000) + Math.round(Math.atan2(direction.z, direction.x) * 1000);
        play(new PlayingScript(script, moveNumber, type, -1, 0, now, seed))
                .addShot(now, from.add(0, height, 0), direction.scale(blocksPerTick * 20), radius,
                getDistanceToWall(from, direction) / (blocksPerTick * 20), from.y);
    }

    private static void handleBoomburst(MegaFightNet.Fx fx) {
        double now = HandFxClient.now();
        if (fx.target() == BoomAct.AIM) {
            play(new PlayingScript("boomburst", 586, NORMAL, fx.user(), fx.ticks() * TICK_SECONDS, now))
                    .use.targetPos = toArray(getPos(fx).add(getDirection(fx).scale(10)));
        } else if (fx.target() == BoomAct.BOOM) {
            for (int direction = 0; direction < BoomAct.WAVE_COUNT; direction++) {
                for (int delay = 0; delay < BoomAct.WAVE_LINGER_TICKS; delay += 8) {
                    shootToWall("boomburst@wave", 586, NORMAL, now + delay * TICK_SECONDS, getPos(fx),
                            BeamAct.rotate(getDirection(fx), 360.0 / BoomAct.WAVE_COUNT * direction), BoomAct.WAVE_SPEED,
                            BoomAct.WAVE_HALF_WIDTH, 1.5);
                }
            }
        }
    }

    private static final class Pins extends ActView {
        private static final double PIN_LENGTH = 2;
        private static final double STUCK_SECONDS = 1.6;
        private static final double BREAK_SECONDS = 0.35;
        private static final int[] GREENS = {0xCCF470, 0x74BC22, 0xF2FFC4};

        private record Pin(Vec3 from, Vec3 to, Vec3 velocity, double updatedAt) {
            Vec3 getPos(double now) {
                double progress = (now - updatedAt) / TICK_SECONDS;
                if (progress <= 1) return from.lerp(to, Math.max(0, progress));
                return to.add(velocity.scale(Math.min(now - updatedAt - TICK_SECONDS, 0.2)));
            }
        }

        private record Stuck(Vec3 pos, Vec3 direction, double startedAt, boolean inFloor) {}

        private final Map<Integer, Pin> flying = new HashMap<>();
        private final List<Stuck> stuck = new ArrayList<>();

        @Override
        void onStep(MegaFightNet.Fx fx, int nextStep, Vec3 pos, Vec3 velocity, double now) {
            switch (nextStep) {
                case PinsAct.AIM -> play(new PlayingScript("pinmissile", 42, BUG, fx.user(), fx.ticks() * TICK_SECONDS, now));
                case PinsAct.PIN_FLIES -> {
                    Pin previous = flying.get(fx.flags());
                    flying.put(fx.flags(), new Pin(previous == null ? pos : previous.getPos(now), pos.add(velocity.scale(TICK_SECONDS)),
                            velocity, now));
                }
                case PinsAct.PIN_STUCK -> {
                    if (flying.remove(fx.flags()) != null) stuck.add(new Stuck(pos, velocity.normalize(), now, fx.grow() > 0));
                }
                case GuardAct.OFF -> flying.clear();
                default -> {
                }
            }
        }

        @Override
        void draw(GuardPen pen, double now) {
            flying.forEach((id, pin) -> {
                Vec3 pos = pin.getPos(now);
                Vec3 direction = pin.velocity.normalize();
                pen.startFrom(pos).drawCrossed("moves", "needle", direction, PIN_LENGTH, now * 7 + id);
                pen.startFrom(pos.subtract(direction.scale(PIN_LENGTH / 2)))
                        .drawStreak(direction.x, direction.y, direction.z, 1.8, 0.16, GREENS[1], 0.6);
            });

            stuck.removeIf(stuckPin -> now - stuckPin.startedAt > (stuckPin.inFloor ? STUCK_SECONDS : BREAK_SECONDS));
            for (Stuck stuckPin : stuck) {
                double age = now - stuckPin.startedAt;
                if (stuckPin.inFloor) {
                    double remaining = Math.min(1, (STUCK_SECONDS - age) / 0.25);
                    double shake = 0.12 * Math.exp(-age * 9) * Math.sin(age * 60);
                    Vec3 direction = stuckPin.direction.add(shake, 0, -shake).normalize();
                    pen.startFrom(stuckPin.pos.subtract(direction.scale(PIN_LENGTH * 0.36 * remaining)))
                            .drawCrossed("moves", "needle", direction, PIN_LENGTH * remaining, stuckPin.pos.x);
                    continue;
                }
                pen.startFrom(stuckPin.pos);
                for (int i = 0; i < 12; i++) {
                    pen.around(i * GuardPen.GOLDEN_ANGLE, 0.2 + 3.2 * age * (0.5 + 0.5 * hash(i, 401)),
                            0.6 * (hash(i, 403) - 0.5) + 2 * hash(i, 402) * age - 6 * age * age).drawDot(3 + i % 2, GREENS[i % 3], 1);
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

    private static void handleRoar(MegaFightNet.Fx fx) {
        if (fx.target() != PackAct.ROAR || !(getEntity(fx.user()) instanceof Entity entity)) return;
        double now = HandFxClient.now();
        PlayingScript played = new PlayingScript("roar", 46, NORMAL, fx.user(), 0, now);
        played.use.targetPos = toArray(entity.position().add(Vec3.directionFromRotation(0, entity.getYRot()).scale(8)));
        played.addShot(now, guessMouth(entity, 0.7), Vec3.ZERO, 2.5, 0.7, fx.y());
        playOnce(played, 14);
    }
}
