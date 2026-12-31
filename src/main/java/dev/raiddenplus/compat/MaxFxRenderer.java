package dev.raiddenplus.compat;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.mega.DynamaxPalette;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.function.Consumer;
import java.util.function.DoubleUnaryOperator;
import java.util.stream.IntStream;

import static dev.raiddenplus.compat.SvRaidFxRenderer.*;

final class MaxFxRenderer {
    private static final int WHITE = 0xFFFFFF;
    private static final int PINK = 0xFF4FA8;
    private static final int HOT_PINK = 0xFF2E8C;
    private static final int RED = 0xFF2A5E;
    private static final int PALE = 0xFFC8E6;

    private static final double TILE_SIZE = 8;
    private static final double RAISE_SECONDS = 1.1;
    private static final double CRACK_SECONDS = 0.8;
    private static final double RIPPLE_SECONDS = 0.7;

    private static final int FACE_STEPS = 8;
    private static final int WIND_SIDES = 28;
    private static final int RING_SIDES = 40;

    private static final double[] WIND_COS = computeCirclePoints(WIND_SIDES, Math::cos);
    private static final double[] WIND_SIN = computeCirclePoints(WIND_SIDES, Math::sin);
    private static final double[] RING_COS = computeCirclePoints(RING_SIDES, Math::cos);
    private static final double[] RING_SIN = computeCirclePoints(RING_SIDES, Math::sin);
    private static final int[][] CORNERS = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
    // Our balls are a cube puffed out until it's round. A normal sphere squishes the texture at the top
    private static final Vec3[][][] BALL_DIRECTIONS = new Vec3[6][FACE_STEPS + 1][FACE_STEPS + 1];

    static {
        for (int i = 0; i <= FACE_STEPS; i++) {
            for (int j = 0; j <= FACE_STEPS; j++) {
                double a = Math.tan((2.0 * i / FACE_STEPS - 1) * Math.PI / 4);
                double b = Math.tan((2.0 * j / FACE_STEPS - 1) * Math.PI / 4);
                for (int face = 0; face < 4; face++) {
                    double cos = Math.cos(face * Math.PI / 2), sin = Math.sin(face * Math.PI / 2);
                    BALL_DIRECTIONS[face][i][j] = new Vec3(cos - sin * a, b, sin + cos * a).normalize();
                }
                BALL_DIRECTIONS[4][i][j] = new Vec3(a, 1, b).normalize();
                BALL_DIRECTIONS[5][i][j] = new Vec3(a, -1, b).normalize();
            }
        }
    }

    private record Puff(Vec3 pos, double halfSize, double age, int seed) {}

    private static long lastHitTime;
    private static Vec3 hitDirection = new Vec3(0, 0, 1);
    private static CameraAxes camera;
    private static int drawOrder;

    private static void submit(String texture, boolean isBlended, Consumer<VertexConsumer> geometry) {
        DynamaxPalette palette = texture.startsWith("max_wall") ? DynamaxPalette.RED : DynamaxPalette.getCurrent();
        texture = palette.getTexture(texture);
        RaidRender.submit(drawOrder++, MaxDenRenderer.createEffectType("max_fx_" + (isBlended ? "blend_" : "add_") + texture, isBlended,
                texture), consumer -> {
            DynamaxPalette previousPalette = DynamaxPalette.use(palette);
            try {
                geometry.accept(consumer);
            } finally {
                DynamaxPalette.use(previousPalette);
            }
        });
    }

    private static void drawSprite(String texture, Vec3 centre, double halfSize, int rgb, double brightness) {
        submit(texture, false, consumer -> addBillboard(consumer, centre, halfSize, rgb, brightness));
    }

    private static double getSeconds() { return (System.nanoTime() / 1_000_000L % 600_000L) / 1000.0; }

    private static Vec3 towardsCamera(Vec3 centre, double distance) {
        return centre.add(camera.pos().subtract(centre).normalize().scale(distance));
    }

    static void drawShield(Entity boss, int kind, double seconds) {
        camera = CameraAxes.getCurrent();
        drawOrder = 40;
        double time = getSeconds();
        double radius = SvRaidShieldSize.getRadius(boss);
        Vec3 centre = SvRaidShieldSize.getMiddle(boss);
        if (kind == SvRaidShield.FX_BREAK) {
            drawShieldBreak(boss, centre, radius, seconds, time);
            return;
        }
        double raised = kind == SvRaidShield.FX_RAISE ? seconds / RAISE_SECONDS : 9;
        if (raised < 1.4) {
            double strength = raised < 0.5 ? raised * 2 : Math.max(0, 1 - (raised - 0.5) / 0.9);
            drawSprite("max_orb", towardsCamera(centre, radius * 0.7), radius * (0.25 + 0.6 * ease(raised)), WHITE, strength);
            if (raised > 0.6) {
                double progress = (raised - 0.6) / 0.8;
                submit("max_ring", false, consumer -> addCameraRing(consumer, centre, radius * (1.1 + 0.5 * ease(progress)), WHITE,
                        1 - progress));
            }
        }
        drawShieldBall(boss, centre, radius, time, raised, "max_wall_net", 1);
        drawHit(centre, radius);
    }

    private static double getRippleProgress(Entity boss, Vec3 centre) {
        long hitTime = SvRaidShieldClient.getLastHitTime();
        if (hitTime != lastHitTime) {
            lastHitTime = hitTime;
            Entity attacker = SvRaidFxClient.findOwnPokemon();
            if (attacker == null || attacker == boss) attacker = Minecraft.getInstance().player;
            if (attacker != null) {
                Vec3 direction = attacker.position().add(0, attacker.getBbHeight() * 0.7, 0).subtract(centre).normalize();
                int seed = (int) (hitTime >>> 20 & 1023);
                direction = direction.add((pseudoRandom(seed, 1) - 0.5) * 0.5, (pseudoRandom(seed, 2) - 0.2) * 0.5,
                        (pseudoRandom(seed, 3) - 0.5) * 0.5);
                hitDirection = new Vec3(direction.x, Math.max(-0.1, direction.y), direction.z).normalize();
            }
        }
        if (hitTime == 0) return 1;
        return Math.min(1, (System.nanoTime() - hitTime) / 1e9 / RIPPLE_SECONDS);
    }

    private static void drawHit(Vec3 centre, double radius) {
        long hitTime = SvRaidShieldClient.getLastHitTime();
        double progress = hitTime == 0 ? 1 : (System.nanoTime() - hitTime) / 1e9 / RIPPLE_SECONDS;
        if (progress >= 1 || progress < 0) return;

        Vec3 direction = hitDirection;
        Vec3 hitPos = centre.add(direction.scale(radius * 1.02));
        if (progress < 0.45) drawSprite("max_flash", hitPos, 1.2 + 1.6 * progress / 0.45, WHITE, 1 - progress / 0.45);
        submit("white", false, consumer -> {
            for (int i = 0; i < 18; i++) {
                Vec3 sparkDirection = direction.add(getSpreadDirection(i, 18).scale(0.9)).normalize();
                Vec3 sparkPos = hitPos.add(sparkDirection.scale((1.2 + 2.2 * pseudoRandom(i, 5)) * ease(progress * 0.7 + 0.1)))
                        .add(0, -1.6 * progress * progress, 0);
                addBillboard(consumer, sparkPos, 0.06 + 0.07 * pseudoRandom(i, 6), i % 3 == 0 ? PALE : PINK, 1 - progress);
            }
        });
    }

    private static void drawShieldBall(@Nullable Entity boss, Vec3 centre, double radius, double time, double raised, String netTexture,
            double strength) {
        double rippleProgress = 1;
        if (boss != null) rippleProgress = getRippleProgress(boss, centre);
        double flash = Math.max(0, 1 - rippleProgress * 2.5) * 0.35;
        double ringAngle = 2.6 * ease(rippleProgress * 0.9);
        double cos = Math.cos(time * 0.06), sin = Math.sin(time * 0.06);
        double raisedEdge = raised >= 1 ? 9 : -1.1 + 2.3 * ease(raised);
        double pulse = 0.92 + 0.08 * Math.sin(time * 2.2);
        Vec3[][][] positions = new Vec3[6][FACE_STEPS + 1][FACE_STEPS + 1];
        float[][][] skinAlpha = new float[6][FACE_STEPS + 1][FACE_STEPS + 1];
        float[][][] netBrightness = new float[6][FACE_STEPS + 1][FACE_STEPS + 1];
        for (int face = 0; face < 6; face++) {
            for (int i = 0; i <= FACE_STEPS; i++) {
                for (int j = 0; j <= FACE_STEPS; j++) {
                    Vec3 restDirection = BALL_DIRECTIONS[face][i][j];
                    Vec3 direction = new Vec3(restDirection.x * cos - restDirection.z * sin, restDirection.y,
                            restDirection.x * sin + restDirection.z * cos);
                    Vec3 pos = centre.add(direction.scale(radius));
                    double facing = direction.dot(camera.pos().subtract(pos).normalize());
                    double side = 1 - Math.abs(facing);
                    double edgeGlow = side * side;
                    double visible = Math.clamp((raisedEdge - direction.y) * 5, 0, 1);
                    double backFade = facing < 0 ? 0.45 : 1;
                    double wave;
                    if (rippleProgress >= 1) {
                        wave = 0;
                    } else {
                        wave = Math.max(0,
                            1 - Math.abs(Math.acos(Math.clamp(direction.dot(hitDirection), -1, 1)) - ringAngle) / 0.34) * (1
                            - rippleProgress * 0.8);
                    }
                    double edgeLight;
                    if (raised >= 1) edgeLight = 0;
                    else edgeLight = Math.max(0, 1 - Math.abs(raisedEdge - direction.y) * 4);
                    skinAlpha[face][i][j] = (float) (visible * (backFade * (0.14 + 0.5 * edgeGlow) + flash * 0.5 + 0.3 * wave));
                    netBrightness[face][i][j] = (float) Math.min(1,
                            strength * visible * (backFade * pulse * (0.2 + 0.75 * edgeGlow) + flash + 1.8 * wave + edgeLight));
                    positions[face][i][j] = pos.subtract(camera.pos());
                }
            }
        }

        double tiles = Math.max(0.5, Math.round(4 * radius * Math.PI / 2 / TILE_SIZE) / 4.0);
        if (boss != null) {
            submit("max_wall_skin", true, consumer -> addBallFaces(consumer, positions, skinAlpha, tiles, -time * 0.015,
                    time * 0.02, true));
        }
        submit(netTexture, false, consumer -> addBallFaces(consumer, positions, netBrightness, tiles, time * 0.012, time * 0.045, false));
    }

    private static void addBallFaces(VertexConsumer consumer, Vec3[][][] positions, float[][][] strengths, double tiles, double scrollU,
            double scrollV, boolean isBlended) {
        for (int face = 0; face < 6; face++) {
            double u0 = face < 4 ? face * tiles : 0;
            for (int i = 0; i < FACE_STEPS; i++) {
                for (int j = 0; j < FACE_STEPS; j++) {
                    if (strengths[face][i][j] + strengths[face][i + 1][j] + strengths[face][i + 1][j + 1]
                            + strengths[face][i][j + 1] < 0.02f) {
                        continue;
                    }
                    for (int[] corner : CORNERS) {
                        int cornerColumn = i + corner[0];
                        int cornerRow = j + corner[1];
                        int shade = Math.round(Math.clamp(strengths[face][cornerColumn][cornerRow], 0, 1) * 255);
                        addVertex(consumer, positions[face][cornerColumn][cornerRow],
                                (float) (u0 + tiles * cornerColumn / FACE_STEPS) + (float) (scrollU % 1),
                                (float) (tiles * cornerRow / FACE_STEPS) + (float) (scrollV % 1), isBlended ? shade << 24 | WHITE
                                : 0xFF000000 | greyColour(shade));
                    }
                }
            }
        }
    }

    private static void drawShieldBreak(Entity boss, Vec3 centre, double radius, double seconds, double time) {
        if (seconds < CRACK_SECONDS) {
            double crackStrength;
            if (seconds < 0.25) {
                crackStrength = 1.2;
            } else {
                crackStrength = 1.6 + 1.6 * (seconds - 0.25) / (CRACK_SECONDS - 0.25) + (((int) (seconds * 20) & 1) == 0 ? 0.7 : 0);
            }
            drawShieldBall(boss, centre, radius, time, 9, "max_wall_net", 1);
            drawShieldBall(null, centre, radius * 1.005, time, 9, "max_wall_crack", crackStrength);
            return;
        }

        double burstSeconds = seconds - CRACK_SECONDS;
        if (burstSeconds < 0.45) {
            double progress = burstSeconds / 0.45;
            Vec3 frontPos = towardsCamera(centre, radius * 0.8);
            drawSprite("max_orb", frontPos, radius * (0.8 + 0.5 * progress), WHITE, 1 - progress);
            drawSprite("max_flash", frontPos, radius * (1 + 0.5 * progress), WHITE, 1 - progress);
        }

        if (burstSeconds < 0.9) {
            double progress = burstSeconds / 0.9;
            submit("max_ring", false, consumer -> {
                addCameraRing(consumer, centre, radius * (1 + 1.2 * ease(progress)), WHITE, 1 - progress);
                addFloorRing(consumer, new Vec3(centre.x, boss.getY() + 0.1, centre.z), radius * (0.9 + 1.5 * ease(progress)), WHITE,
                        0.8 * (1 - progress));
            });
        }

        double fade = Math.max(0, 1 - burstSeconds / 1.5);
        if (fade <= 0) return;
        submit("max_wall_net", false, consumer -> {
            for (int i = 0; i < 120; i++) {
                Vec3 direction = getSpreadDirection(i, 120);
                if (direction.y < -0.6) continue;
                Vec3[] axes = getTumbleAxes(i, burstSeconds * (3 + 5 * pseudoRandom(i, 7)));
                double halfSize = (0.35 + 0.35 * pseudoRandom(i, 8)) * Math.max(0.15, 1 - 0.6 * burstSeconds);
                float textureSize = (float) (halfSize * 2 / TILE_SIZE);
                addQuad(consumer, getShardPos(centre, direction, radius, burstSeconds, i), axes[0].scale(halfSize), axes[1].scale(halfSize),
                        (float) pseudoRandom(i, 9), (float) pseudoRandom(i, 10), textureSize, textureSize, glowColour(WHITE, fade));
            }
        });

        submit("white", false, consumer -> {
            for (int i = 0; i < 90; i++) {
                double twinkle = 0.6 + 0.4 * Math.sin(burstSeconds * 16 + i * 1.9);
                int rgb = PINK;
                if (i % 4 == 0) rgb = WHITE;
                else if (i % 4 == 1) rgb = PALE;
                addBillboard(consumer, getShardPos(centre, getSpreadDirection(i, 90), radius, burstSeconds * 1.2, i + 40),
                        0.06 + 0.11 * pseudoRandom(i, 12), rgb, fade * twinkle);
            }
        });
    }

    private static double[] computeCirclePoints(int sides, DoubleUnaryOperator function) {
        return IntStream.rangeClosed(0, sides).mapToDouble(i -> function.applyAsDouble(i * Math.PI * 2 / sides)).toArray();
    }

    private static Vec3 getShardPos(Vec3 centre, Vec3 direction, double radius, double seconds, int seed) {
        double distance = radius + (2.5 + 4.5 * pseudoRandom(seed, 17)) * (1 - Math.exp(-3 * seconds));
        return centre.add(direction.scale(distance)).add(0, -2.6 * seconds * seconds, 0);
    }

    static void drawDefeat(SvRaidFxClient.Scene scene, double frame, Vec3 feet, @Nullable Entity boss) {
        camera = CameraAxes.getCurrent();
        drawOrder = 10;
        double height = Math.max(1, scene.height);
        double width = Math.clamp(scene.width, 0.6, height * 1.2);
        Vec3 centre = feet.add(0, height * 0.5, 0);
        float white = BossGlow.getBossLight(scene);
        if (white > 0.02f && frame < 85) drawSprite("max_orb", towardsCamera(centre, -width * 0.4), height * 0.72, HOT_PINK, 0.5 * white);
        List<Puff> puffs = new ArrayList<>();
        if (frame < 100) addDefeatPuffs(puffs, frame, centre, height, width);
        if (frame >= 14 && frame < 84) drawDefeatBolts((int) (frame / 5), feet, height, width);
        if (frame >= 45 && frame < 70) {
            double progress = (frame - 45) / 25;
            submit("max_ring", false, consumer -> addCameraRing(consumer, centre, height * (0.2 + 0.6 * ease(progress)), WHITE,
                    0.8 * (1 - progress)));
        }

        if (frame >= 78) drawExplosion(frame, feet, centre, height, width, puffs);
        if (frame >= 96 && frame < 152) {
            double ownHeight;
            if (boss == null) ownHeight = height * 0.3;
            else ownHeight = Math.min(height, SvRaidIntroClient.getDrawnHeight(boss));
            drawShrinkSwirl(frame, feet, height, ownHeight);
        }

        if (frame >= 153 && frame < 220) {
            double progress = (frame - 153) / 67;
            submit("max_ring", false, consumer -> addFloorRing(consumer, feet.add(0, 0.1, 0), 1.5 + 5 * ease(progress), PINK,
                    0.8 * (1 - progress)));
        }
        if (!puffs.isEmpty()) drawPuffs(puffs);
    }

    private static void addDefeatPuffs(List<Puff> puffs, double frame, Vec3 centre, double height, double width) {
        for (int i = 0; i < 15; i++) {
            double age = (frame - (1 + i * 5.2)) / 24;
            if (age < 0 || age >= 1) continue;
            Vec3 direction = getSpreadDirection((i * 7) % 15, 15);
            Vec3 pos = towardsCamera(centre.add(direction.x * width * 0.42, direction.y * height * 0.4, direction.z * width * 0.42),
                    width * 0.4);
            for (int j = 0; j < 3; j++) {
                Vec3 offset = getSpreadDirection(i * 3 + j, 45).scale(height * 0.07 * ease(age * 2));
                puffs.add(new Puff(pos.add(offset).add(0, height * 0.04 * age, 0),
                        height * (0.05 + 0.035 * pseudoRandom(i, j)) * (0.5 + 0.5 * ease(age * 4)), age, i * 3 + j));
            }
            if (age < 0.3) {
                double flashFade = 1 - age / 0.3;
                drawSprite("max_flash", pos, height * 0.16 * (1.3 - 0.5 * flashFade), WHITE, flashFade);
            }
        }
    }

    private static void drawDefeatBolts(int step, Vec3 feet, double height, double width) {
        submit("max_bolt", false, consumer -> {
            for (int seed = step * 2; seed < step * 2 + 2; seed++) {
                double angle = pseudoRandom(seed, 1) * Math.PI * 2;
                double distance = width * (0.3 + 0.3 * pseudoRandom(seed, 2));
                Vec3 foot = feet.add(Math.cos(angle) * distance, height * 0.15 * pseudoRandom(seed, 3), Math.sin(angle) * distance);
                addBolt(consumer, foot, height * (0.6 + 0.5 * pseudoRandom(seed, 4)), height * 0.16, (int) (4 * pseudoRandom(seed, 5)),
                        PINK, 0.9);
            }
        });
    }

    private static void drawShrinkSwirl(double frame, Vec3 feet, double height, double ownHeight) {
        double progress = (frame - 96) / 56;
        double strength = Math.min(1, Math.min(progress * 5, (1 - progress) * 3)) * 0.8;
        submit("max_swirl", false, consumer -> {
            for (int i = 0; i < 2; i++) {
                double halfSize = (height * 0.95 * (1 - ease(progress)) + ownHeight * 0.35) * (1 - 0.3 * i);
                addSpunBillboard(consumer, feet.add(0, ownHeight * 0.5, 0), halfSize, -frame * 0.16 - i * 1.7, WHITE,
                        strength * (1 - 0.35 * i));
            }
        });
    }

    private static void drawPuffs(List<Puff> puffs) {
        drawOrder = 40;
        puffs.sort(Comparator.comparingDouble((Puff puff) -> puff.pos.distanceToSqr(camera.pos())).reversed());
        submit("max_puff", true, consumer -> {
            for (Puff puff : puffs) {
                int stage = 3;
                if (puff.age < 0.1) stage = 0;
                else if (puff.age < 0.5) stage = 1;
                else if (puff.age < 0.78) stage = 2;
                Vec3 right = camera.right(), up = camera.up();
                for (int turn = puff.seed * 7 & 3; turn > 0; turn--) {
                    Vec3 previousRight = right;
                    right = up;
                    up = previousRight.scale(-1);
                }
                if ((puff.seed * 5 & 4) != 0) right = right.scale(-1);
                addQuad(consumer, puff.pos, right.scale(puff.halfSize), up.scale(puff.halfSize), stage * 0.25f, 0, 0.25f, 1, 0xFFFFFFFF);
            }
        });
    }

    private static void drawExplosion(double frame, Vec3 feet, Vec3 centre, double height, double width, List<Puff> puffs) {
        double seconds = (frame - 78) / 60;
        for (int i = 0; i < 12; i++) {
            double age = (frame - 78 - i % 3) / (34 + 14 * pseudoRandom(i, 1));
            if (age < 0 || age >= 1) continue;
            Vec3 direction = getSpreadDirection(i, 12);
            Vec3 pos = towardsCamera(centre.add(direction.x * width * 0.45, direction.y * height * 0.4, direction.z * width * 0.45)
                    .add(direction.scale(height * 0.12 * seconds)), width * 0.35);
            puffs.add(new Puff(pos, height * (0.22 + 0.09 * pseudoRandom(i, 2)) * (0.55 + 0.45 * ease(seconds / 0.15)), age, 100 + i));
        }

        for (int i = 0; i < 44; i++) {
            double age = (frame - 80 - 4 * pseudoRandom(i, 3)) / (40 + 34 * pseudoRandom(i, 4));
            if (age < 0 || age >= 1) continue;
            Vec3 direction = getSpreadDirection(i, 44);
            direction = new Vec3(direction.x, direction.y * 0.75 + 0.25, direction.z).normalize();
            double distance = height * (0.2 + (0.35 + 0.55 * pseudoRandom(i, 5)) * (1 - Math.exp(-seconds / 0.22)));
            puffs.add(new Puff(centre.add(direction.scale(distance)).add(0, height * 0.1 * seconds, 0),
                    height * (0.07 + 0.08 * pseudoRandom(i, 6)) * (0.5 + 0.5 * ease(seconds / 0.2)), age, 200 + i));
        }

        for (int i = 0; i < 20; i++) {
            double age = (frame - 84) / (44 + 24 * pseudoRandom(i, 7));
            if (age < 0 || age >= 1) continue;
            double angle = i * Math.PI * 2 / 20 + pseudoRandom(i, 8) * 0.25;
            double distance = width * 0.3 + height * 1.1 * (1 - Math.exp(-seconds / 0.4));
            double halfSize = height * (0.06 + 0.05 * pseudoRandom(i, 9));
            puffs.add(new Puff(feet.add(Math.cos(angle) * distance, halfSize * 0.7, Math.sin(angle) * distance), halfSize,
                    0.15 + 0.85 * age, 300 + i));
        }

        if (frame < 104) {
            double progress = (frame - 78) / 26;
            Vec3 frontPos = towardsCamera(centre, width * 0.6);
            int previousOrder = drawOrder;
            drawOrder = 50;
            drawSprite("max_flash", frontPos, height * (0.9 + 0.5 * progress), WHITE, 1 - progress * 1.3);
            drawSprite("max_orb", frontPos, height * (0.5 + 0.6 * ease(progress)), HOT_PINK, 0.8 - progress);
            drawOrder = previousOrder;
        }

        if (frame >= 80 && frame < 140) {
            double progress = (frame - 80) / 60;
            submit("max_ring", false, consumer -> {
                addCameraRing(consumer, centre, height * (0.35 + ease(progress)), WHITE, 1 - progress);
                addFloorRing(consumer, feet.add(0, 0.12, 0), height * (0.4 + 1.4 * ease(progress)), PALE, 1 - progress);
            });
        }

        if (frame < 82 || frame >= 200) return;
        double sparkSeconds = (frame - 82) / 60;
        submit("white", false, consumer -> {
            for (int i = 0; i < 110; i++) {
                double progress = sparkSeconds / (0.8 + 1.1 * pseudoRandom(i, 10));
                if (progress >= 1) continue;
                Vec3 pos = centre.add(getSpreadDirection(i, 110)
                        .scale(height * (0.25 + (0.4 + 0.9 * pseudoRandom(i, 11)) * (1 - Math.exp(-sparkSeconds / 0.35)))))
                        .add(0, -0.9 * sparkSeconds * sparkSeconds, 0);
                if (pos.y < feet.y + 0.1) continue;
                int rgb = PINK;
                if (i % 5 == 0) rgb = WHITE;
                else if (i % 3 == 0) rgb = RED;
                addBillboard(consumer, pos, 0.07 + 0.12 * pseudoRandom(i, 13), rgb,
                        (1 - progress) * (0.7 + 0.3 * Math.sin(sparkSeconds * 18 + i)));
            }
        });
    }

    static void drawStorm(SvRaidFxClient.Scene scene, double frame, Vec3 feet, boolean isBlast) {
        camera = CameraAxes.getCurrent();
        drawOrder = 10;
        double strength;
        double blastProgress;
        if (isBlast) {
            strength = 1;
            blastProgress = ease((frame - 130) / 125);
        } else {
            strength = ease(frame / 100);
            blastProgress = 0;
        }

        double turn = frame / 60 * (1 + blastProgress);
        int strikeStep = (int) (frame / 7);
        double sinceStrike = frame / 7 - strikeStep;
        boolean hasStrike = pseudoRandom(strikeStep, 31) < 0.35 + 0.45 * blastProgress;
        double flash = hasStrike ? Math.max(0, 1 - sinceStrike * 1.6) : 0;
        double cloudHeight = 26 - 9 * strength - 3 * blastProgress;
        drawStormCloud(feet.add(0, cloudHeight, 0), turn, strength, flash);
        submit("max_squall", true, consumer -> {
            addWindWall(consumer, feet, 34 - 8 * strength - 6 * blastProgress, -1, 24, turn * 0.22, 10, 0.95 * strength, flash);
            addWindWall(consumer, feet, 27 - 9 * strength - 5 * blastProgress, -1, 19, turn * 0.42, 7, 0.85 * strength, flash);
            addWindWall(consumer, feet, 18 - 8.5 * strength, -0.5, 13, turn * 0.8, 4, 0.7 * strength, flash);
        });

        drawStormDebris(frame, feet, turn, strength);
        if (hasStrike && strength > 0.2 && sinceStrike < 0.75) {
            int strikes = 1 + (int) (2.99 * pseudoRandom(strikeStep, 32) * (0.5 + 0.5 * blastProgress));
            drawStrikes(feet, strikeStep * 3, strikes, sinceStrike, cloudHeight, strength);
        }
        if (isBlast && frame >= 60) drawBlastGlow(scene, frame, feet, blastProgress);
        if (isBlast && frame >= 140) drawBlast(frame, feet, turn);
    }

    private static void drawStormCloud(Vec3 pos, double turn, double strength, double flash) {
        double cloudSize = 34;
        double cloudAngle = turn * 1.1;
        Vec3 cloudAxisX = new Vec3(Math.cos(cloudAngle) * cloudSize, 0, Math.sin(cloudAngle) * cloudSize);
        Vec3 cloudAxisZ = new Vec3(-Math.sin(cloudAngle) * cloudSize, 0, Math.cos(cloudAngle) * cloudSize);
        int cloudShade = (int) (190 + 65 * flash);
        submit("max_storm", true, consumer -> addQuad(consumer, pos, cloudAxisX, cloudAxisZ, 0, 0, 1, 1,
                (int) (235 * strength) << 24 | greyColour(cloudShade)));
    }

    private static void drawStormDebris(double frame, Vec3 feet, double turn, double strength) {
        submit("max_chip", true, consumer -> {
            for (int i = 0; i < 46; i++) {
                double riseProgress = (frame / 60 * (0.16 + 0.16 * pseudoRandom(i, 1)) + pseudoRandom(i, 2)) % 1;
                double radius = (6 + 14 * pseudoRandom(i, 3)) * (1.1 - 0.25 * riseProgress);
                double angle = i * 2.39996 + turn * (1.6 + 1.2 * pseudoRandom(i, 4));
                Vec3 pos = feet.add(Math.cos(angle) * radius, riseProgress * 13, Math.sin(angle) * radius);
                if (pos.distanceToSqr(camera.pos()) < 9) continue;
                double halfSize = (0.22 + 0.3 * pseudoRandom(i, 5)) * Math.min(1, riseProgress * 8) * Math.min(1, (1 - riseProgress) * 4)
                        * strength;
                addQuad(consumer, pos, camera.right().scale(halfSize), camera.up().scale(halfSize), (i & 1) * 0.5f, (i >> 1 & 1) * 0.5f,
                        0.5f, 0.5f, 0xFFFFFFFF);
            }
        });

        submit("white", false, consumer -> {
            for (int i = 0; i < 70; i++) {
                double riseProgress = (frame / 60 * (0.3 + 0.4 * pseudoRandom(i, 6)) + pseudoRandom(i, 7)) % 1;
                double radius = 3 + 17 * pseudoRandom(i, 8);
                double angle = i * 2.39996 + turn * 2.2;
                Vec3 pos = feet.add(Math.cos(angle) * radius, riseProgress * 15, Math.sin(angle) * radius);
                if (pos.distanceToSqr(camera.pos()) < 9) continue;
                addBillboard(consumer, pos, 0.07 + 0.07 * pseudoRandom(i, 9), i % 4 == 0 ? PALE : HOT_PINK,
                        strength * Math.min(1, (1 - riseProgress) * 3) * 0.9);
            }
        });
    }

    private static void drawStrikes(Vec3 feet, int firstStrike, int count, double sinceStrike, double cloudHeight, double strength) {
        double fade = sinceStrike < 0.4 ? 1 : 1 - (sinceStrike - 0.4) / 0.35;
        submit("max_bolt", false, consumer -> {
            for (int i = firstStrike; i < firstStrike + count; i++) {
                addBolt(consumer, getStrikePos(feet, i, strength), cloudHeight + 1, 4.4, (int) (4 * pseudoRandom(i, 35)), WHITE, fade);
            }
        });

        submit("max_flash", false, consumer -> {
            for (int i = firstStrike; i < firstStrike + count; i++) {
                addBillboard(consumer, getStrikePos(feet, i, strength).add(0, 0.5, 0), 2.2, WHITE, fade);
            }
        });
        submit("max_ring", false, consumer -> {
            for (int i = firstStrike; i < firstStrike + count; i++) {
                addFloorRing(consumer, getStrikePos(feet, i, strength).add(0, 0.3, 0), 1 + 3.5 * sinceStrike, PINK, fade);
            }
        });
    }

    private static void drawBlastGlow(SvRaidFxClient.Scene scene, double frame, Vec3 feet, double blastProgress) {
        double swell = ease((frame - 60) / 90) * (1 + 0.06 * Math.sin(getSeconds() * 18));
        Vec3 behindBoss = towardsCamera(feet.add(0, scene.height * 0.5, 0), -scene.width * 0.4);
        submit("max_orb", false, consumer -> {
            addBillboard(consumer, behindBoss, scene.height * (0.75 * swell + 0.35 * blastProgress), WHITE, 0.8 * swell);
            if (blastProgress > 0) addBillboard(consumer, behindBoss, scene.height * (0.4 + 0.4 * blastProgress), WHITE, blastProgress);
        });
    }

    private static void drawBlast(double frame, Vec3 feet, double turn) {
        double progress = Math.min(1, (frame - 140) / 115);
        double radius = 4 + 18 * progress * progress;
        double fade = Math.min(1, progress * 4);
        submit("max_squall", true, consumer -> {
            addWindWall(consumer, feet, radius, -0.5, 18, -turn * 1.3, 6, fade, 0.5 + 0.5 * progress);
            addWindWall(consumer, feet, radius * 0.8, -0.5, 20, turn * 1.6, 5, fade, 1);
        });
        submit("max_ring", false, consumer -> {
            for (int i = 0; i < 3; i++) {
                double ringProgress = (frame / 34 + i / 3.0) % 1;
                addFloorRing(consumer, feet.add(0, 0.1, 0), 2 + 20 * ringProgress, WHITE, (1 - ringProgress) * fade);
            }
        });
    }

    private static Vec3 getStrikePos(Vec3 feet, int seed, double strength) {
        double angle = pseudoRandom(seed, 33) * Math.PI * 2;
        double radius = (24 - 9 * strength) * (0.4 + 0.6 * pseudoRandom(seed, 34));
        return feet.add(Math.cos(angle) * radius, -0.2, Math.sin(angle) * radius);
    }

    private static void addWindWall(VertexConsumer consumer, Vec3 feet, double radius, double bottom, double top, double turn, int tiles,
            double alpha, double flash) {
        if (alpha <= 0.01 || radius <= 0) return;

        Vec3 cameraOffset = camera.pos().subtract(feet);
        double cameraDistance = Math.hypot(cameraOffset.x, cameraOffset.z);
        double[] heights = {0, 0.12, 0.4, 0.72, 1};
        double[] rowAlphas = {0, 0.9, 1, 0.75, 0};
        int shade = (int) (185 + 70 * Math.min(1, flash));
        for (int side = 0; side < WIND_SIDES; side++) {
            for (int j = 0; j < 4; j++) {
                for (int[] corner : CORNERS) {
                    int cornerSide = side + corner[0];
                    int cornerRow = j + corner[1];
                    double rowRadius = radius * (1 + 0.22 * heights[cornerRow] * heights[cornerRow]);
                    Vec3 pos = new Vec3(WIND_COS[cornerSide] * rowRadius, bottom + (top - bottom) * heights[cornerRow],
                            WIND_SIN[cornerSide] * rowRadius).subtract(cameraOffset);
                    double fade = alpha * rowAlphas[cornerRow];
                    if (cameraDistance > rowRadius) {
                        fade *= 1 - 0.85 * Math.clamp(2 * (WIND_COS[cornerSide] * cameraOffset.x + WIND_SIN[cornerSide] * cameraOffset.z)
                                / cameraDistance, 0, 1);
                    }
                    fade *= Math.clamp((Math.sqrt(pos.x * pos.x + pos.z * pos.z + pos.y * pos.y) - 1.5) / 4, 0, 1);
                    addVertex(consumer, pos, (float) ((double) cornerSide / WIND_SIDES * tiles + turn % 1),
                            (float) ((top - bottom) * (1 - heights[cornerRow]) / 10),
                            (int) (255 * Math.clamp(fade, 0, 1)) << 24 | greyColour(shade));
                }
            }
        }
    }

    private static void addBolt(VertexConsumer consumer, Vec3 foot, double height, double width, int variant, int rgb, double brightness) {
        Vec3 right = new Vec3(camera.right().x, 0, camera.right().z);
        if (right.lengthSqr() < 1e-6) return;
        addQuad(consumer, foot.add(0, height / 2, 0), right.normalize().scale(width / 2), new Vec3(0, height / 2, 0), (variant & 3) * 0.25f,
                0, 0.25f, 1, glowColour(rgb, brightness));
    }

    private static void addBillboard(VertexConsumer consumer, Vec3 centre, double halfSize, int rgb, double brightness) {
        if (halfSize > 0 && brightness > 0.02) {
            addQuad(consumer, centre, camera.right().scale(halfSize), camera.up().scale(halfSize), 0, 0, 1, 1, glowColour(rgb, brightness));
        }
    }

    private static void addSpunBillboard(VertexConsumer consumer, Vec3 centre, double halfSize, double angle, int rgb, double brightness) {
        double cos = Math.cos(angle) * halfSize, sin = Math.sin(angle) * halfSize;
        if (brightness > 0.02) {
            addQuad(consumer, centre, camera.right().scale(cos).add(camera.up().scale(sin)),
                    camera.up().scale(cos).subtract(camera.right().scale(sin)), 0, 0, 1, 1, glowColour(rgb, brightness));
        }
    }

    private static void addFloorRing(VertexConsumer consumer, Vec3 centre, double radius, int rgb, double brightness) {
        addRing(consumer, centre, new Vec3(1, 0, 0), new Vec3(0, 0, 1), radius, rgb, brightness);
    }

    private static void addCameraRing(VertexConsumer consumer, Vec3 centre, double radius, int rgb, double brightness) {
        addRing(consumer, centre, camera.right(), camera.up(), radius, rgb, brightness);
    }

    private static void addRing(VertexConsumer consumer, Vec3 centre, Vec3 axisX, Vec3 axisY, double radius, int rgb, double brightness) {
        if (brightness <= 0.02 || radius <= 0.1) return;
        double width = Math.min(1.5, radius * 0.5);
        int tiles = Math.max(1, (int) Math.round(radius * Math.PI * 2 / 2));
        int colour = glowColour(rgb, brightness);
        for (int i = 0; i < RING_SIDES; i++) {
            for (int[] corner : CORNERS) {
                int side = i + corner[0];
                double cornerRadius = corner[1] == 1 ? radius : radius - width;
                Vec3 pos = centre.subtract(camera.pos()).add(axisX.scale(RING_COS[side] * cornerRadius))
                        .add(axisY.scale(RING_SIN[side] * cornerRadius));
                addVertex(consumer, pos, (float) side / RING_SIDES * tiles, corner[1] == 1 ? 0.999f : 0.001f, colour);
            }
        }
    }

    private static void addQuad(VertexConsumer consumer, Vec3 centre, Vec3 axisX, Vec3 axisY, float u, float v, float uSize, float vSize,
            int colour) {
        Vec3 left = centre.subtract(camera.pos()).subtract(axisX);
        Vec3 right = centre.subtract(camera.pos()).add(axisX);
        addVertex(consumer, left.add(axisY), u, v, colour);
        addVertex(consumer, left.subtract(axisY), u, v + vSize, colour);
        addVertex(consumer, right.subtract(axisY), u + uSize, v + vSize, colour);
        addVertex(consumer, right.add(axisY), u + uSize, v, colour);
    }

    private static void addVertex(VertexConsumer consumer, Vec3 pos, float u, float v, int colour) {
        consumer.addVertex((float) pos.x, (float) pos.y, (float) pos.z).setUv(u, v).setColor(colour);
    }

    private static int greyColour(int shade) { return shade << 16 | shade << 8 | shade; }

    private static int glowColour(int rgb, double brightness) {
        rgb = DynamaxPalette.tint(rgb);
        double steppedBrightness = Math.round(Math.clamp(brightness, 0, 1) * 16) / 16.0;
        return 0xFF000000
                | (int) ((rgb >> 16 & 255) * steppedBrightness) << 16
                | (int) ((rgb >> 8 & 255) * steppedBrightness) << 8
                | (int) ((rgb & 255) * steppedBrightness);
    }
}
