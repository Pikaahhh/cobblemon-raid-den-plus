package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.compat.RaidRender;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import static dev.raiddenplus.maxmove.MaxMoveFx.clamp01;
import static dev.raiddenplus.maxmove.MaxMoveFx.smooth;
import static dev.raiddenplus.megafight.EntranceScene.hash;
import static dev.raiddenplus.megafight.GuardPen.TAU;
import static dev.raiddenplus.megafight.GuardPen.TEXEL;

public final class RuinBeamClient {
    private static final int RENDER_ORDER = 33;
    private static final int GLOW_RENDER_ORDER = 37;
    private static final int TUBE_SIDES = 20;

    private static final int DEEP_PINK = 0xC8107C;
    private static final int PINK = 0xFF4CB4;
    private static final int PALE = 0xFFB4E4;
    private static final int WHITE = 0xFFFFFF;
    private static final int DARK = 0x5A0830;

    private static final int[] SPARK_COLOURS = {PINK, PALE, WHITE, PINK, 0xD738FF};
    private static final double TILE_LENGTH = 4;
    private static final double UPDATE_SECONDS = 0.1;

    private static final double FLOW_SPEED = 22;
    private static final double MAX_PLAYER_DISTANCE = 9;
    private static final double CAMERA_GAP = 4;
    private static final double FADE_SECONDS = 0.55;
    private static final double FADE_DISTANCE = 3;

    private static final Vec3 X = new Vec3(1, 0, 0);
    private static final Vec3 Y = new Vec3(0, 1, 0);
    private static final Vec3 Z = new Vec3(0, 0, 1);

    private record BeamState(Vec3 flower, Vec3 spot, double radius) {
        BeamState to(BeamState other, double progress) {
            return new BeamState(flower.lerp(other.flower, progress), spot.lerp(other.spot, progress),
                    Mth.lerp(progress, radius, other.radius));
        }
    }

    private static int phase;
    private static int userId = -1;
    private static double phaseStartedAt;
    private static double phaseSeconds;
    private static double updatedAt;
    private static BeamState previousState;
    private static BeamState latestState;
    private static Vec3 lastSide = X;
    private static double opacity = 1;
    private static double opacityUpdatedAt;
    private static boolean isPlayerInside;

    private RuinBeamClient() {}

    static void register() { RaidRender.addCollector(false, RuinBeamClient::render); }

    static void handlePacket(MegaFightNet.Fx fx) {
        double time = HandFxClient.now();
        // Where the beam is now. RuinBeam sends the phase as target and the floor's height as dy
        BeamState state = new BeamState(ActView.getPos(fx), new Vec3(fx.x() + fx.dx(), fx.dy(), fx.z() + fx.dz()), fx.radius());
        userId = fx.user();
        boolean isContinuing = fx.target() == phase || phase >= RuinBeam.RISE && fx.target() > phase;
        if (isContinuing && latestState != null) previousState = getState(time);
        else previousState = state;
        if (fx.target() != phase) {
            phase = fx.target();
            phaseStartedAt = time;
            phaseSeconds = Math.max(1, fx.ticks()) / 20.0;
        }
        latestState = state;
        updatedAt = time;
    }

    static void clear() {
        phase = RuinBeam.OFF;
        previousState = latestState = null;
    }

    private static BeamState getState(double time) {
        return previousState.to(latestState, clamp01((time - updatedAt) / UPDATE_SECONDS));
    }

    public static float getTilt(PokemonEntity entity) {
        if (entity.getId() != userId || phase < RuinBeam.RISE || latestState == null) return 0;
        double time = HandFxClient.now();
        double progress = smooth((time - phaseStartedAt) / phaseSeconds);
        BeamState state = getState(time);
        Vec3 direction = state.spot.subtract(state.flower);
        double raised = 1;
        if (phase == RuinBeam.RISE) raised = progress;
        else if (phase == RuinBeam.DESCEND) raised = 1 - progress;
        return (float) (Math.atan2(-direction.y, direction.horizontalDistance()) * raised);
    }

    public static double getPivotHeight(PokemonEntity entity) {
        Pokemon pokemon = entity.getPokemon();
        return RuinBeam.PIVOT_HEIGHT * pokemon.getForm().getBaseScale() * pokemon.getScaleModifier() / 16;
    }

    static @Nullable Vec3 getFocus() {
        if (phase < RuinBeam.RISE || phase > RuinBeam.FADE || latestState == null) return null;
        return getState(HandFxClient.now()).spot.add(0, 3, 0);
    }

    private static void render(WorldRenderContext context) {
        if (phase == RuinBeam.OFF || latestState == null) return;
        if (!MegaFightClient.isActive()) {
            clear();
            return;
        }

        double time = HandFxClient.now();
        BeamState state = getState(time);
        Vec3 direction = state.spot.subtract(state.flower);
        direction = direction.lengthSqr() < 1e-6 ? new Vec3(0, -1, 0) : direction.normalize();
        // Stay as close as possible to last frame's side, otherwise the texture spins around while the beam moves
        Vec3 side = lastSide.subtract(direction.scale(lastSide.dot(direction)));
        if (side.lengthSqr() < 0.01) side = direction.cross(Math.abs(direction.x) < 0.7 ? X : Z);
        lastSide = side.normalize();
        Frame frame = new Frame(state, direction, lastSide, direction.cross(lastSide), context.camera().getPosition(),
                new Vec3(ActsPainter.getRightVector(context.camera())), new Vec3(context.camera().getUpVector()), time,
                time - phaseStartedAt);
        if (phase == RuinBeam.GATHER) frame.submitGlow(frame::drawRisingSparks);
        else if (phase == RuinBeam.CHARGE) frame.submitGlow(frame::drawGatheringSparks);
        else if (phase == RuinBeam.BEAM || phase == RuinBeam.FADE) frame.drawBeam();
    }

    private interface Look {
        void draw(PlainPen pen);
    }

    // Everything needed to draw the beam this frame. side and other point out of it, right and up are the camera's
    private record Frame(BeamState state, Vec3 direction, Vec3 side, Vec3 other, Vec3 camera, Vec3 right, Vec3 up, double time,
            double age) {
        void submitGlow(Look look) {
            RaidRender.submit(GLOW_RENDER_ORDER, ActsPainter.getWhiteType(), buffer -> look.draw(new PlainPen(buffer, camera)));
        }

        Vec3 getPointAround(Vec3 pos, double angle, double distance) {
            return pos.add(side.scale(Math.cos(angle) * distance)).add(other.scale(Math.sin(angle) * distance));
        }

        void drawRisingSparks(PlainPen pen) {
            for (int i = 0; i < 24 + 40 * Math.min(1, age / 3); i++) {
                double cycle = time / (1.4 + 0.7 * hash(i, 1)) + hash(i, 2);
                long seed = i * 31L + (long) Math.floor(cycle);
                double angle = TAU * hash(seed, 3);
                double distance = 2.5 + 6 * hash(seed, 4);
                Vec3 start = new Vec3(state.flower.x + Math.cos(angle) * distance, state.spot.y + 0.1,
                        state.flower.z + Math.sin(angle) * distance);
                drawSpark(pen, start, Y, cycle - Math.floor(cycle), i);
            }
        }

        void drawGatheringSparks(PlainPen pen) {
            double charge = clamp01(age / phaseSeconds);
            for (int i = 0; i < 40 + 90 * charge; i++) {
                double cycle = age / (1.3 - 0.5 * charge + 0.5 * hash(i, 1)) + hash(i, 2);
                long seed = i * 31L + (long) Math.floor(cycle);
                double sideways = 0.95 * Math.sqrt(hash(seed, 4));
                Vec3 outwards = getPointAround(direction.scale(Math.sqrt(1 - sideways * sideways)), TAU * hash(seed, 3), sideways);
                drawSpark(pen, state.flower.add(outwards.scale(6 + 8 * hash(seed, 5))), direction, cycle - Math.floor(cycle), i);
            }
            drawBall(pen, state.flower.add(direction.scale(0.3)),
                    (0.2 + 0.55 * charge) * state.radius * (1 + 0.06 * Math.sin(time * 25)), 1);
        }

        void drawSpark(PlainPen pen, Vec3 start, Vec3 axis, double progress, int i) {
            for (int tail = 0; tail < 4; tail++) {
                double tailProgress = progress - tail * 0.035;
                double pull = Math.pow(tailProgress, 1.7);
                double angle = 1.6 * pull * (i % 2 == 0 ? 1 : -1);
                if (tailProgress <= 0) return;
                Vec3 offset = start.subtract(state.flower).scale(1 - pull);
                offset = offset.scale(Math.cos(angle)).add(axis.cross(offset).scale(Math.sin(angle)))
                        .add(axis.scale(axis.dot(offset) * (1 - Math.cos(angle))));
                double pixels = 1;
                if (tail == 0) pixels = 2;
                else if (tail < 3) pixels = 1.5;
                double shrink = tailProgress > 0.85 ? 0.75 : 1;
                double size = TEXEL * pixels * shrink;
                int alpha = 255;
                if (tail != 0) alpha = 200 - 45 * tail;
                if (tailProgress < 0.12) alpha = 90;
                else if (tailProgress > 0.96) alpha = 110;
                pen.drawSquare(state.flower.add(offset), right, up, size, SPARK_COLOURS[i % SPARK_COLOURS.length], alpha);
            }
        }

        void drawBall(PlainPen pen, Vec3 pos, double radius, double alpha) {
            double pixelSize = radius > 1 ? TEXEL * 2 : TEXEL;
            pen.drawRound(pos, radius * 1.3, pixelSize, right, up, PINK, (int) (90 * alpha));
            pen.drawRound(pos, radius, pixelSize, right, up, PINK, (int) (255 * alpha));
            pen.drawRound(pos, radius * 0.8, pixelSize, right, up, PALE, (int) (255 * alpha));
            pen.drawRound(pos, radius * 0.6, pixelSize, right, up, WHITE, (int) (255 * alpha));
        }

        void drawBeam() {
            boolean fading = phase == RuinBeam.FADE;
            double remaining = fading ? 1 - clamp01(age / phaseSeconds) : 1;
            double fullLength = state.spot.distanceTo(state.flower);
            double radius = state.radius * remaining * (fading ? 1 : 1 + 0.3 * Math.max(0, 1 - age / 0.25))
                    * (1 + 0.02 * Math.sin(time * 31));
            double length = fading ? fullLength : fullLength * Math.min(1, age / 0.2);
            double pixelRadius = Math.round(radius / TEXEL) * TEXEL;
            if (radius < TEXEL) return;
            boolean reachesFloor = length >= fullLength - 0.01;
            double drawnLength = length;
            if (reachesFloor) {
                drawnLength = length + pixelRadius * direction.horizontalDistance() / Math.max(0.3, -direction.y) + 0.3;
            }
            double opacity = getOpacity(pixelRadius, drawnLength);
            double brightness = clamp01((opacity - 0.5) * 2);
            double alpha = Mth.lerp(brightness, 70 * Math.min(1, opacity * 2 + 0.25), 255);
            RenderType white = ActsPainter.getWhiteType();
            if (reachesFloor) {
                RaidRender.submit(RENDER_ORDER, white, buffer -> drawFloor(new PlainPen(buffer, camera), pixelRadius, remaining));
            }
            if (brightness > 0) {
                drawTube(RENDER_ORDER, white, pixelRadius * 0.62, drawnLength, FLOW_SPEED * 1.3, WHITE, (int) (255 * brightness));
            }
            drawTube(RENDER_ORDER, ActsPainter.getType("ruin_beam_blend", "ruin_beam", RaidRender.Blend.TRANSLUCENT, false), pixelRadius,
                    drawnLength, FLOW_SPEED, WHITE, (int) alpha);
            if (brightness > 0) {
                drawTube(GLOW_RENDER_ORDER, ActsPainter.getType("ruin_beam_add", "ruin_beam", RaidRender.Blend.LIGHTNING, false),
                        pixelRadius * 1.16, drawnLength, FLOW_SPEED * 0.7, DEEP_PINK, (int) (120 * brightness));
            }

            submitGlow(pen -> {
                if (brightness > 0) drawBall(pen, state.flower.add(direction.scale(0.2)), pixelRadius * 0.8, brightness);
                if (reachesFloor) drawSplash(pen, pixelRadius, remaining);
                else drawBall(pen, state.flower.add(direction.scale(length)), pixelRadius * 1.1, 0.9);
                for (int i = 0; i < 110; i++) {
                    double cycle = time / (length / (12 + 10 * hash(i, 1))) + hash(i, 2);
                    double progress = cycle - Math.floor(cycle);
                    Vec3 pos = getPointAround(state.flower.add(direction.scale(progress * length)), TAU * hash(i, 3) + progress * 5,
                            pixelRadius * (1.02 + 0.35 * hash(i, 4)));
                    if (pos.y >= state.spot.y && pos.distanceToSqr(camera) >= CAMERA_GAP * CAMERA_GAP) {
                        double pixels = i % 3 == 0 ? 2.5 : 1.5;
                        int rgb = i % 4 == 0 ? DARK : SPARK_COLOURS[i % SPARK_COLOURS.length];
                        pen.drawSquare(pos, right, up, TEXEL * pixels, rgb, (int) (240 * remaining));
                    }
                }
            });
        }

        double getOpacity(double radius, double length) {
            Vec3 toCamera = camera.subtract(state.flower);
            double cameraAlong = toCamera.dot(direction);
            double cameraDistance = toCamera.subtract(direction.scale(cameraAlong)).length();
            double cameraOpacity = 1;
            if (cameraAlong > -0.5 && cameraAlong < length + FADE_DISTANCE) {
                cameraOpacity = Math.ceil(clamp01((cameraDistance - radius * 1.15) / FADE_DISTANCE) * 4) / 4;
            }
            Player player = Minecraft.getInstance().player;
            Vec3 toPlayer = Vec3.ZERO;
            if (player != null) toPlayer = player.position().add(0, 1, 0).subtract(state.flower);
            double playerAlong = toPlayer.dot(direction);
            isPlayerInside = player != null && playerAlong > 0 && playerAlong < length + 1
                    && toPlayer.subtract(direction.scale(playerAlong)).length() < radius * 1.2 + (isPlayerInside ? 1.5 : 0.5)
                    && toCamera.distanceTo(toPlayer) < MAX_PLAYER_DISTANCE + (isPlayerInside ? 2 : 0);
            double maxChange = (time - opacityUpdatedAt) / FADE_SECONDS;
            opacity += Mth.clamp((isPlayerInside ? Math.min(0.5, cameraOpacity) : cameraOpacity) - opacity, -maxChange, maxChange);
            opacityUpdatedAt = time;
            return Math.ceil(opacity * 8) / 8;
        }

        void drawFloor(PlainPen pen, double radius, double remaining) {
            Vec3 pos = state.spot.add(0, 0.05, 0);
            double pixelSize = TEXEL * 2;
            pen.drawRound(pos, radius + 0.9 + 0.15 * Math.sin(time * 14), pixelSize, X, Z, PINK, (int) (90 * remaining));
            pen.drawRound(pos.add(0, 0.01, 0), radius, pixelSize, X, Z, WHITE, (int) (255 * remaining));
            pen.drawRound(pos.add(0, 0.02, 0), radius - 3 * TEXEL, pixelSize, X, Z, PINK, (int) (255 * remaining));
            pen.drawRound(pos.add(0, 0.03, 0), radius * 0.75, pixelSize, X, Z, PALE, (int) (255 * remaining));
        }

        void drawSplash(PlainPen pen, double radius, double remaining) {
            for (int i = 0; i < 90; i++) {
                double cycle = time / (0.35 + 0.35 * hash(i, 21)) + hash(i, 22);
                double progress = cycle - Math.floor(cycle);
                long seed = i * 31L + (long) Math.floor(cycle);
                double angle = TAU * hash(seed, 23);
                double distance = radius + progress * (0.8 + 2.2 * hash(seed, 24));
                Vec3 pos = state.spot.add(Math.cos(angle) * distance, 0.1 + 4 * progress * (1 - progress) * (0.4 + 1.8 * hash(seed, 25)),
                        Math.sin(angle) * distance);
                if (pos.distanceToSqr(camera) >= CAMERA_GAP * CAMERA_GAP) {
                    double pixels = i % 3 == 0 ? 2.5 : 1.5;
                    double shrink = progress > 0.7 ? 0.6 : 1;
                    pen.drawSquare(pos, right, up, TEXEL * pixels * shrink, SPARK_COLOURS[i % SPARK_COLOURS.length],
                            (int) (240 * remaining));
                }
            }
        }

        void drawTube(int order, RenderType type, double radius, double length, double flowSpeed, int rgb, int alpha) {
            double tiles = Math.max(1, Math.round(TAU * radius / TILE_LENGTH));
            double textureOffset = -Math.floor(time * flowSpeed % TILE_LENGTH / TEXEL) * TEXEL / TILE_LENGTH;
            float v0 = (float) textureOffset;
            float v1 = (float) (textureOffset + length / TILE_LENGTH);
            Vec3 start = state.flower.subtract(camera), end = start.add(direction.scale(length));
            RaidRender.submit(order, type, buffer -> {
                for (int i = 0; i < TUBE_SIDES; i++) {
                    double angle = TAU * i / TUBE_SIDES;
                    double nextAngle = TAU * (i + 1) / TUBE_SIDES;
                    float u0 = (float) (tiles * i / TUBE_SIDES);
                    float u1 = (float) (tiles * (i + 1) / TUBE_SIDES);
                    addCorner(buffer, getPointAround(start, angle, radius), u0, v0, alpha << 24 | rgb);
                    addCorner(buffer, getPointAround(end, angle, radius), u0, v1, alpha << 24 | rgb);
                    addCorner(buffer, getPointAround(end, nextAngle, radius), u1, v1, alpha << 24 | rgb);
                    addCorner(buffer, getPointAround(start, nextAngle, radius), u1, v0, alpha << 24 | rgb);
                }
            });
        }

        static void addCorner(VertexConsumer buffer, Vec3 pos, float u, float v, int argb) {
            buffer.addVertex((float) pos.x, (float) pos.y, (float) pos.z).setUv(u, v).setColor(argb);
        }
    }
}
