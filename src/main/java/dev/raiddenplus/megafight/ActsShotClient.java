package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.repository.VaryingModelRepository;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.RaidRender;
import dev.raiddenplus.maxmove.MaxMoveFx;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.*;

import static dev.raiddenplus.maxmove.MaxMoveFx.clamp01;
import static dev.raiddenplus.maxmove.MaxMoveFx.smooth;
import static dev.raiddenplus.megafight.ActView.*;

public final class ActsShotClient {
    private static final List<PlayingScript> ACTIVE_EFFECTS = new ArrayList<>();
    private static final MultiBufferSource.BufferSource BUFFERS = MultiBufferSource.immediate(new ByteBufferBuilder(1 << 16));
    private static final int GHOST = 7;
    private static final int WATER = 10;
    private static final int DRAGON = 15;
    private static final int PSYCHIC = 13;
    private static final int ROCK = 5;

    private ActsShotClient() {}

    static void register() {
        BossActsClient.addView("curse", ActsShotClient::handleCurse, ACTIVE_EFFECTS::clear);
        BossActsClient.addView("watershuriken", ActsShotClient::handleShuriken, () -> {
            ACTIVE_EFFECTS.clear();
            phase = 0;
            waterTrail = null;
            SMALL_SHURIKENS.clear();
        });

        BossActsClient.addView("twister", ActsShotClient::handleTwister, () -> {
            ACTIVE_EFFECTS.clear();
            WINDS.clear();
        });
        BossActsClient.addView("lusterpurge", ActsShotClient::handleLusterPurge, () -> {
            ACTIVE_EFFECTS.clear();
            lusterStep = 0;
            RINGS.clear();
            LusterLook.angleTable = null;
        });

        BossActsClient.addView("rockblast", ActsShotClient::handleRockBlast, () -> {
            ACTIVE_EFFECTS.clear();
            FALLING.clear();
            ROCKS.clear();
            LANDING.clear();
        });

        HandFxRenderer.EXTRAS.add(new HandFxClient.Extra() {
            @Override
            public boolean isActive() {
                return !ACTIVE_EFFECTS.isEmpty() || !SMALL_SHURIKENS.isEmpty() || phase != 0 || lusterStep != 0 || !RINGS.isEmpty()
                        || !ROCKS.isEmpty() || !LANDING.isEmpty();
            }

            @Override
            public void draw(double now, MaxMoveFx.Painter painter) {
                WINDS.values().forEach(wind -> wind.move(now));
                ACTIVE_EFFECTS.removeIf(effect -> !effect.draw(now, painter));
                drawShurikens(now, painter);
                drawLusterPurge(now, painter);
                drawRocks(now, painter);
                BUFFERS.endBatch();
            }
        });
    }

    private static PlayingScript play(PlayingScript played) {
        ACTIVE_EFFECTS.add(played);
        return played;
    }

    private static void endShots(PlayingScript played, double now) {
        for (HandFx.Shot shot : played.use.shots) {
            if (shot.hitTime < 0 && shot.startTime + shot.life > now - played.startedAt) shot.hitTime = now - played.startedAt;
        }
    }

    private static @Nullable PlayingScript curseNail;

    private static void handleCurse(MegaFightNet.Fx fx) {
        double now = HandFxClient.now();
        switch (fx.target()) {
            case CurseAct.GATHER -> curseNail = play(new PlayingScript("curse", 174, GHOST, fx.user(), fx.ticks() / 20.0, now));
            case CurseAct.LAND -> {
                if (curseNail != null) curseNail.use.releaseTime = now - curseNail.startedAt;
                curseNail = null;
            }
            case CurseAct.CURSED -> play(new PlayingScript("curse", 174, GHOST, Math.round(fx.grow()), 0, now));
            default -> {
            }
        }
    }

    // Greninja throws the shuriken that's on its model so that part gets hidden and drawn where it's flying
    private record SmallShuriken(Vec3 from, Vec3 velocity, double startedAt, double duration, PlayingScript effect) {}

    private static final Map<Integer, SmallShuriken> SMALL_SHURIKENS = new HashMap<>();
    private static final double LEAVE_SECONDS = 0.4;
    private static final double TURN_SECONDS = 0.45;

    private static final double MODEL_HEIGHT = 69.7;
    private static final double TURN_HEIGHT = 34.8;
    private static final double MODEL_WIDTH = 31.5;
    private static final double SPIN_DEGREES_PER_SECOND = 900;
    private static final double TILT_DEGREES = 12;

    private static int phase;
    private static int throwerId = -1;
    private static double phaseStartedAt;
    private static double thrownAt;
    private static double flightUpdatedAt;
    private static double flightSeconds;
    private static Vec3 flightStart = Vec3.ZERO;
    private static Vec3 flightVelocity = Vec3.ZERO;
    private static @Nullable PlayingScript waterTrail;
    private static boolean drawFailed;

    private static void handleSmallShuriken(MegaFightNet.Fx fx) {
        double now = HandFxClient.now();
        double duration = fx.ticks() / 20.0;
        SmallShuriken previous = SMALL_SHURIKENS.remove(fx.flags());
        if (previous != null) endShots(previous.effect, now);
        if (fx.ticks() <= 0) return;
        Vec3 from = getPos(fx);
        Vec3 velocity = getDirection(fx).scale(20);
        PlayingScript played = play(new PlayingScript("watershuriken@small", 594, WATER, -1, 0, now, fx.flags() * 7919L));
        played.addShot(now, from, velocity, fx.radius(), duration, from.y - ShurikenAct.FLY_HEIGHT);
        SMALL_SHURIKENS.put(fx.flags(), new SmallShuriken(from, velocity, now, duration, played));
    }

    private static void handleShuriken(MegaFightNet.Fx fx) {
        if (fx.target() == ShurikenAct.SMALL_STAR) {
            handleSmallShuriken(fx);
            return;
        }

        double now = HandFxClient.now();
        boolean wasFlying = phase == ShurikenAct.FLY || phase == ShurikenAct.RETURN;
        if (phase != fx.target()) phaseStartedAt = now;
        phase = fx.target();
        throwerId = fx.user();
        if (phase == ShurikenAct.WIND_UP) drawFailed = false;
        if (waterTrail != null) endShots(waterTrail, now);
        if (phase != ShurikenAct.FLY && phase != ShurikenAct.RETURN) {
            waterTrail = null;
            return;
        }
        if (!wasFlying) thrownAt = now;
        flightUpdatedAt = now;
        flightStart = getPos(fx);
        flightVelocity = getDirection(fx).scale(20);
        flightSeconds = fx.grow() / 20.0;
        if (waterTrail == null) waterTrail = play(new PlayingScript("watershuriken@act", 594, WATER, fx.user(), 0, now));
        waterTrail.addShot(now, flightStart, flightVelocity, fx.radius(), Math.max(0.05, flightSeconds),
                flightStart.y - ShurikenAct.FLY_HEIGHT);
    }

    private static boolean isOffModel(double now) {
        return phase == ShurikenAct.FLY || phase == ShurikenAct.RETURN
                || phase == ShurikenAct.CAUGHT && now - phaseStartedAt < LEAVE_SECONDS;
    }

    public static float getTurnAngle(PokemonEntity entity) {
        if (phase < ShurikenAct.FLY || drawFailed || entity.getId() != throwerId) return 0;
        double now = HandFxClient.now();
        return (float) (Math.PI * (phase == ShurikenAct.CAUGHT ? 1 - smooth((now - phaseStartedAt) / TURN_SECONDS)
                : smooth((now - thrownAt) / TURN_SECONDS)));
    }

    public static double getTurnHeight(PokemonEntity entity) { return TURN_HEIGHT * getModelScale(entity); }

    private static double getModelScale(PokemonEntity entity) {
        Pokemon pokemon = entity.getPokemon();
        return pokemon.getForm().getBaseScale() * pokemon.getScaleModifier() / 16;
    }

    public static @Nullable ModelPart getHiddenPart(PokemonEntity entity) {
        if (phase == 0 || drawFailed || entity.getId() != throwerId || !isOffModel(HandFxClient.now())) return null;
        return findShurikenPart(entity);
    }

    public static void hideThrownPart(PosableState state) {
        if (phase != 0 && MegaFightAnims.getEntity(state) instanceof PokemonEntity entity
                && getHiddenPart(entity) instanceof ModelPart part) {
            part.visible = false;
        }
    }

    private static @Nullable ModelPart findShurikenPart(PokemonEntity entity) {
        PosableModel model = entity.getDelegate() instanceof PosableState state ? state.getCurrentModel() : null;
        if (model == null) return null;
        return model.getRelevantPartsByName().get("shuriken");
    }

    private static void drawShurikens(double now, MaxMoveFx.Painter painter) {
        boolean isFlying = phase != 0 && isOffModel(now);
        if (drawFailed || !isFlying && SMALL_SHURIKENS.isEmpty()) return;
        if (!(ActView.getEntity(throwerId) instanceof PokemonEntity entity) || !(findShurikenPart(entity) instanceof ModelPart part)) {
            return;
        }

        PartPose previousPose = part.storePose();
        boolean wasVisible = part.visible;
        try {
            if (isFlying) drawLargeShuriken(part, entity, painter, now);
            for (SmallShuriken shuriken : SMALL_SHURIKENS.values()) {
                drawSpinning(part, entity, painter, shuriken.from.add(shuriken.velocity.scale(Math.min(now - shuriken.startedAt,
                        shuriken.duration))), ShurikenAct.SMALL_RADIUS * 1.15 / MODEL_WIDTH * 16, now + shuriken.startedAt * 3, 1);
            }
        } catch (RuntimeException e) {
            drawFailed = true;
            RaidDenPlus.LOGGER.warn("Mega fight: Greninja's shuriken couldn't be drawn in the air, so it stays on it", e);
        } finally {
            part.loadPose(previousPose);
            part.visible = wasVisible;
        }
    }

    private static void drawLargeShuriken(ModelPart part, PokemonEntity entity, MaxMoveFx.Painter painter, double now) {
        boolean isCaught = phase == ShurikenAct.CAUGHT;
        double scale = getModelScale(entity);
        double flightScale = ShurikenAct.RADIUS * 1.1 / (MODEL_WIDTH * scale);
        double modelHeight = MODEL_HEIGHT * scale;
        double progress = smooth((now - (isCaught ? phaseStartedAt : thrownAt)) / LEAVE_SECONDS);
        double awayShare = isCaught ? 1 - progress : progress;
        Vec3 pos = flightStart.add(flightVelocity.scale(Math.min(now - flightUpdatedAt, flightSeconds)));
        if (isCaught) pos = toVec3(EffectBodies.getBody(entity).feet()).add(0, ShurikenAct.FLY_HEIGHT, 0);
        drawSpinning(part, entity, painter, pos.add(0, (modelHeight - ShurikenAct.FLY_HEIGHT) * (1 - awayShare), 0),
                scale * 16 * Mth.lerp(awayShare, 1, flightScale), now, Math.min(1, (now - thrownAt) / LEAVE_SECONDS));
    }

    private static void drawSpinning(ModelPart part, PokemonEntity entity, MaxMoveFx.Painter painter, Vec3 pos, double scale, double now,
            double tilt) {
        part.loadPose(PartPose.ZERO);
        part.visible = true;
        float size = (float) scale;
        Vector3f centre = findCentre(part);
        PoseStack poseStack = new PoseStack();
        poseStack.translate(pos.x - painter.cameraPos[0], pos.y - painter.cameraPos[1], pos.z - painter.cameraPos[2]);
        poseStack.mulPose(Axis.YP.rotationDegrees((float) (now * 40 % 360)));
        poseStack.mulPose(Axis.XP.rotationDegrees((float) (TILT_DEGREES * tilt)));
        poseStack.mulPose(Axis.YP.rotationDegrees((float) (-now * SPIN_DEGREES_PER_SECOND % 360)));
        poseStack.scale(-size, -size, size);
        poseStack.translate(-centre.x, -centre.y, -centre.z);
        RenderType type = RenderType.entityCutout(VaryingModelRepository.INSTANCE.getTexture(entity.getPokemon().getSpecies()
                .getResourceIdentifier(), (PosableState) entity.getDelegate()));
        int light = LevelRenderer.getLightColor(Minecraft.getInstance().level, BlockPos.containing(pos.x, pos.y + 1, pos.z));
        part.render(poseStack, BUFFERS.getBuffer(type), light, OverlayTexture.NO_OVERLAY, -1);
    }

    private static Vector3f findCentre(ModelPart part) {
        Vector3f min = new Vector3f(1e9f), max = new Vector3f(-1e9f);
        Vector3f point = new Vector3f();
        part.visit(new PoseStack(), (pose, path, index, cube) -> {
            for (int corner = 0; corner < 8; corner++) {
                float cornerX = (corner & 1) == 0 ? cube.minX : cube.maxX;
                float cornerY = (corner & 2) == 0 ? cube.minY : cube.maxY;
                float cornerZ = (corner & 4) == 0 ? cube.minZ : cube.maxZ;
                pose.pose().transformPosition(cornerX / 16f, cornerY / 16f, cornerZ / 16f, point);
                min.min(point);
                max.max(point);
            }
        });
        return min.add(max).div(2);
    }

    private static final double WIND_UPDATE_SECONDS = 0.2;
    private static final Map<Integer, Wind> WINDS = new HashMap<>();

    private static final class Wind {
        final PlayingScript played;
        final HandFx.Shot shot;
        Vec3 from, to;
        double updatedAt;

        Wind(MegaFightNet.Fx fx, double now) {
            from = to = getPos(fx).subtract(getDirection(fx).scale(4));
            updatedAt = now;
            played = play(new PlayingScript("twister@act", 239, DRAGON, -1, 0, now));
            shot = played.addShot(now, from.add(0, 0.5, 0), Vec3.ZERO, fx.radius(), fx.ticks() / 20.0 + 1, fx.y());
        }

        Vec3 getCurrentPos(double now) {
            return from.lerp(to, clamp01((now - updatedAt) / WIND_UPDATE_SECONDS));
        }

        // Keeps the twister where the server says it is. The effect goes off where it started so that has to move too
        void move(double now) {
            Vec3 pos = getCurrentPos(now);
            Vec3 velocity = to.subtract(from).scale(1 / WIND_UPDATE_SECONDS);
            if (velocity.length() > 4) velocity = Vec3.ZERO;
            double elapsed = now - played.startedAt - shot.startTime;
            shot.velocity[0] = velocity.x;
            shot.velocity[2] = velocity.z;
            shot.from[0] = pos.x - velocity.x * elapsed;
            shot.from[2] = pos.z - velocity.z * elapsed;
        }
    }

    private static void handleTwister(MegaFightNet.Fx fx) {
        double now = HandFxClient.now();
        switch (fx.target()) {
            case TwisterAct.WARNING -> play(new PlayingScript("twister@sign", 239, DRAGON, -1, 0, now))
                    .addShot(now, getPos(fx).add(0, 0.5, 0), Vec3.ZERO, fx.radius(), fx.ticks() / 20.0, fx.y());
            case TwisterAct.ACTIVE -> {
                Wind wind = WINDS.computeIfAbsent(fx.flags(), key -> new Wind(fx, now));
                wind.from = wind.getCurrentPos(now);
                wind.to = getPos(fx);
                wind.updatedAt = now;
            }
            case TwisterAct.GONE -> {
                Wind wind = WINDS.remove(fx.flags());
                if (wind != null) wind.shot.hitTime = now - wind.played.startedAt;
            }
            default -> {
            }
        }
    }

    private record Ring(LusterLook.Place place, double gapAngle, double startedAt) {
        double getRadius(double now) {
            return LusterAct.RING_START_RADIUS + Math.max(0, (now - startedAt) * 20 - LusterAct.RING_WARNING_TICKS) * LusterAct.RING_SPEED;
        }
    }

    private static final List<Ring> RINGS = new ArrayList<>();
    private static final int RING_ORDER = 33;
    private static final int GLOW_ORDER = 37;
    private static final double BALL_SIZE = 2.2;
    private static int lusterStep;
    private static int lusterUserId = -1;
    private static double lusterStartedAt;
    private static double lusterDuration;

    private static void handleLusterPurge(MegaFightNet.Fx fx) {
        double now = HandFxClient.now();
        if (fx.target() == LusterAct.RING) {
            MegaFightNet.State state = MegaFightClient.state;
            RINGS.add(new Ring(new LusterLook.Place(fx.x(), fx.y(), fx.z(), state.wall().x(), state.wall().z(), state.wall().radius()),
                    fx.grow(), now));
            return;
        }

        if (fx.target() == LusterAct.PURGE && ActView.getEntity(fx.user()) instanceof Entity entity) {
            Vec3 pos = getBallPos(entity);
            play(new PlayingScript("lusterpurge", 295, PSYCHIC, -1, 0, now)).addShot(now, pos, Vec3.ZERO, 4.5, 0.4, pos.y - 1.7);
        }
        lusterStep = fx.target();
        lusterStartedAt = now;
        lusterDuration = Math.max(1, fx.ticks()) / 20.0;
        lusterUserId = fx.user();
        if (lusterStep == 0) RINGS.clear();
    }

    private static Vec3 toVec3(double[] vector) { return new Vec3(vector[0], vector[1], vector[2]); }

    private static Vec3 getBallPos(Entity entity) {
        Vec3 ahead = Vec3.directionFromRotation(0, entity.getYRot());
        return toVec3(EffectBodies.getBody(entity).feet()).add(0, entity.getBbHeight() * 0.5 + 0.4, 0)
                .add(ahead.scale(entity.getBbWidth() / 2 + BALL_SIZE * 0.9));
    }

    private static void drawLusterPurge(double now, MaxMoveFx.Painter painter) {
        RINGS.removeIf(ring -> ring.getRadius(now) > 2 * ring.place.wallRadius() + LusterAct.RING_THICKNESS);
        Vec3 cameraPos = toVec3(painter.cameraPos);
        Vec3 right = toVec3(painter.right), up = toVec3(painter.up);
        if (!RINGS.isEmpty()) {
            List<Ring> rings = List.copyOf(RINGS);
            RaidRender.submit(RING_ORDER, ActsPainter.getWhiteType(), consumer -> {
                for (Ring ring : rings) {
                    double progress = (now - ring.startedAt) / (LusterAct.RING_WARNING_TICKS / 20.0);
                    if (progress < 1) LusterLook.drawWarning(new PlainPen(consumer, cameraPos), ring.place, ring.gapAngle, progress, now);
                    else LusterLook.drawRing(new PlainPen(consumer, cameraPos), ring.place, ring.getRadius(now), ring.gapAngle, now);
                }
            });
            RaidRender.submit(GLOW_ORDER, ActsPainter.getWhiteType(), consumer -> {
                for (Ring ring : rings) {
                    if (now - ring.startedAt > LusterAct.RING_WARNING_TICKS / 20.0) {
                        LusterLook.drawSparks(new PlainPen(consumer, cameraPos), ring.place, ring.getRadius(now), ring.gapAngle,
                                right, up, now);
                    }
                }
            });
        }

        if (lusterStep != LusterAct.GATHER || !(ActView.getEntity(lusterUserId) instanceof Entity entity)) return;
        double progress = clamp01((now - lusterStartedAt) / lusterDuration);
        double size = (0.25 + 0.75 * Math.sqrt(progress)) * BALL_SIZE * (1 + 0.04 * Math.sin(now * 20));
        Vec3 centre = getBallPos(entity);
        RaidRender.submit(GLOW_ORDER, ActsPainter.getWhiteType(), consumer -> {
            LusterLook.drawGathering(new PlainPen(consumer, cameraPos), centre, size, right, up, now, progress);
            LusterLook.drawBall(new PlainPen(consumer, cameraPos), centre, size, right, up, now);
        });
    }

    private static final class Rock {
        final PlayingScript played;
        final Vec3 foot;
        final double landsAt;
        double confirmedAt;
        double visibility = 1;

        Rock(Vec3 foot, int seed, double landsAt) {
            played = new PlayingScript("rockblast@wall", 350, ROCK, -1, 0, landsAt, seed);
            played.addShot(landsAt, foot, Vec3.ZERO, RockWalls.RADIUS, 1e5, foot.y);
            this.foot = foot;
            this.landsAt = confirmedAt = landsAt;
        }
    }

    // Rocks that are about to land wait in here until the server gives them their own number
    private static final Map<Integer, PlayingScript> FALLING = new HashMap<>();
    private static final Map<Integer, Rock> ROCKS = new HashMap<>();
    private static final Map<Integer, Rock> LANDING = new HashMap<>();
    private static final double UNCONFIRMED_SECONDS = 3;
    private static final double LANDING_SECONDS = 1;
    private static final double MIN_VISIBILITY = 0.25;
    private static final double FADE_PER_SECOND = 6;
    private static final double FADE_STEPS = 4;
    private static double rocksDrawnAt;

    private static void handleRockBlast(MegaFightNet.Fx fx) {
        double now = HandFxClient.now();
        int rockId = fx.flags();
        int seedAndStays = Math.round(fx.grow());
        Vec3 pos = getPos(fx);
        switch (fx.target()) {
            case RockBlastAct.ROCK_THROWN -> {
                int seed = seedAndStays % RockBlastAct.STAYS_FLAG;
                double life = fx.ticks() / 20.0;
                Vec3 foot = pos.add(getDirection(fx));
                Vec3 middle = foot.add(0, BoulderShape.MIDDLE_HEIGHT, 0);
                PlayingScript played = play(new PlayingScript("rockblast@act", 350, ROCK, -1, 0, now, seed));
                played.addShot(now, pos, middle.subtract(pos).scale(1 / life), fx.radius(), life, foot.y);
                FALLING.put(rockId, played);
                LANDING.remove(rockId);
                if (seedAndStays >= RockBlastAct.STAYS_FLAG) LANDING.put(rockId, new Rock(foot, seed, now + life));
            }
            case RockBlastAct.ROCK_BREAKS -> {
                PlayingScript played = FALLING.remove(rockId);
                if (played != null) endShots(played, now);
                LANDING.remove(rockId);
            }
            case RockWalls.ROCK_STANDS -> {
                Rock rock = ROCKS.get(rockId);
                if (rock == null || rock.foot.distanceToSqr(pos) > 0.01) {
                    rock = takeLandingRock(pos);
                    if (rock == null) rock = new Rock(pos, seedAndStays, now);
                    ROCKS.put(rockId, rock);
                }
                rock.confirmedAt = now;
            }
            case RockWalls.ROCK_CRUMBLES -> {
                Rock rock = ROCKS.get(rockId);
                if (rock != null) endShots(rock.played, now);
            }
            default -> {
            }
        }
    }

    private static @Nullable Rock takeLandingRock(Vec3 pos) {
        for (var iterator = LANDING.values().iterator(); iterator.hasNext();) {
            Rock rock = iterator.next();
            if (rock.foot.distanceToSqr(pos) > 0.01) continue;
            iterator.remove();
            return rock;
        }
        return null;
    }

    private static void drawRocks(double now, MaxMoveFx.Painter painter) {
        double passed = Mth.clamp(now - rocksDrawnAt, 0, 0.1);
        rocksDrawnAt = now;
        LANDING.values().removeIf(rock -> now - rock.landsAt > LANDING_SECONDS);
        for (Rock rock : LANDING.values()) if (now >= rock.landsAt) rock.played.draw(now, painter);
        Entity viewer = Minecraft.getInstance().getCameraEntity();
        MaxMoveFx.Sink sink = FxScript.sink;
        for (var iterator = ROCKS.values().iterator(); iterator.hasNext();) {
            Rock rock = iterator.next();
            if (now < rock.landsAt) continue;
            if (now - rock.confirmedAt > UNCONFIRMED_SECONDS) endShots(rock.played, now);
            boolean isBlocking = viewer != null && isBlockingView(rock.foot, toVec3(painter.cameraPos), viewer.getEyePosition());
            rock.visibility = Mth.clamp(rock.visibility + (isBlocking ? -FADE_PER_SECOND : FADE_PER_SECOND) * passed, MIN_VISIBILITY, 1);
            int stepsShown = (int) Math.ceil(rock.visibility * FADE_STEPS - 1e-6);
            FxScript.isThin = stepsShown < FADE_STEPS;
            if (FxScript.isThin) {
                FxScript.sink = (corners, uv, argb, glow) ->
                        sink.quad(corners, uv, (argb >>> 24) * stepsShown / (int) FADE_STEPS << 24 | argb & 0xFFFFFF, glow);
            }
            try {
                if (!rock.played.draw(now, painter)) iterator.remove();
            } finally {
                FxScript.isThin = false;
                FxScript.sink = sink;
            }
        }
    }

    private static boolean isBlockingView(Vec3 foot, Vec3 eye, Vec3 targetPos) {
        Vec3 toTarget = targetPos.subtract(eye);
        double flatLengthSqr = toTarget.x * toTarget.x + toTarget.z * toTarget.z;
        double progress;
        if (flatLengthSqr < 1e-4) progress = 0;
        else progress = clamp01(((foot.x - eye.x) * toTarget.x + (foot.z - eye.z) * toTarget.z) / flatLengthSqr);
        return Math.hypot(eye.x + toTarget.x * progress - foot.x, eye.z + toTarget.z * progress - foot.z) < RockWalls.RADIUS
                && eye.y + toTarget.y * progress < foot.y + RockWalls.HEIGHT + 0.5;
    }
}
