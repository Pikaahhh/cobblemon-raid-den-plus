package dev.raiddenplus.compat;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.RaidDenPlus;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.*;
import java.util.function.Consumer;

import static dev.raiddenplus.compat.SvRaidFxRenderer.*;
import static dev.raiddenplus.compat.SvRaidShieldSize.*;

public final class SvRaidShieldRenderer {
    private static final double RAISE_SECONDS = 2.2;
    private static final double BREAK_SECONDS = 2.8;
    private static final double BURST_SECONDS = 0.8;
    private static final double BOSS_RESET_SECONDS = 1.9;
    private static final double WAVE_SECONDS = 1.5;
    private static final double NORMAL_RADIUS = 2.2;
    private static final double FINE_TEXTURE_RADIUS = 3.0;
    private static final double MAX_EFFECT_RADIUS = 3.0;
    private static final double ALL_PLATES_UP = 99;
    private static final int ICE = 0xCFF2FF;
    private static final int BLUE = 0x2C48E8;
    private static final int GOLD = 0xFFC878;

    private record Plate(Vec3 normal, Vec3 u, Vec3 v, double distance, double size) {}
    private record Cam(Vec3 pos, Vec3 right, Vec3 up) {}

    private static final List<Plate> PLATES = createPlates();
    private static int drawOrder;

    private static void draw(String texture, Consumer<VertexConsumer> body) {
        RaidRender.submit(40 + drawOrder++, RaidRender.getTexColorType(texture.replace('/', '_'),
                RaidDenPlus.id("textures/" + texture + ".png"), RaidRender.Blend.ADDITIVE, false), body);
    }

    static void submit(WorldRenderContext context) {
        SvRaidShieldClient.ActiveShield effect = SvRaidShieldClient.getCurrentEffect();
        Entity shielded = SvRaidShieldClient.getShieldedBoss();
        if (effect == null && shielded == null) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        SvRaidFxClient.Scene scene = SvRaidFxClient.getScene();
        if (scene != null && List.of(SvRaidFx.BEATEN, SvRaidFx.NO_CATCH, SvRaidFx.GAME_OVER, SvRaidFx.LOSE).contains(scene.kind)) return;
        Camera camera = mc.gameRenderer.getMainCamera();
        Vector3f right = new Vector3f(camera.getLookVector()).cross(camera.getUpVector()).normalize();
        Cam cam = new Cam(camera.getPosition(), new Vec3(right), new Vec3(camera.getUpVector()));
        double time = (System.nanoTime() / 1_000_000L % 600_000L) / 1000.0;
        drawOrder = 0;
        String denType = SvRaidDensClient.getDenType();
        int tint = SvRaidShieldClient.mixColours(ICE, SvDenRenderer.getTeraColour(denType == null ? "normal" : denType), 0.25f);
        Entity target = null;
        double seconds = 0;
        if (effect != null) {
            target = SvRaidShieldClient.findEntity(effect.bossId());
            seconds = effect.getSeconds();
        }

        int kind = -1;
        if (target != null) kind = effect.kind();
        boolean raising = kind == SvRaidShield.FX_RAISE && seconds < RAISE_SECONDS;
        boolean breaking = kind == SvRaidShield.FX_BREAK && seconds < BREAK_SECONDS;
        if (SvRaidDensClient.isMax()) {
            if (raising || breaking) MaxFxRenderer.drawShield(target, kind, seconds);
            else if (shielded != null) MaxFxRenderer.drawShield(shielded, -1, 0);
        } else if (raising) {
            drawRaise(cam, target, seconds, time, tint);
        } else if (breaking) {
            drawBreak(cam, target, seconds, time, tint);
        } else if (shielded != null) {
            drawGlow(cam, shielded, 1, time);
            drawShell(cam, shielded, time, tint, "sv_shield/plate", 1 + 1.6 * SvRaidShieldClient.getHitFlash(), ALL_PLATES_UP);
        }

        if (kind == SvRaidShield.FX_BOSS && seconds < BOSS_RESET_SECONDS) drawBossReset(cam, target, seconds);
        if (kind == SvRaidShield.FX_PLAYERS && seconds < WAVE_SECONDS) drawWave(cam, target, seconds / WAVE_SECONDS, 0xD8C8FF, true);
        if (kind == SvRaidShield.FX_ORB && seconds < WAVE_SECONDS) drawWave(cam, target, seconds / WAVE_SECONDS, 0x9CFFE0, false);
    }

    private static int scaleCount(int count, double radius) {
        return (int) Math.round(count * Math.max(1, Math.min(2.5, radius / NORMAL_RADIUS)));
    }

    private static String getTexture(String name, double radius) {
        if (radius > FINE_TEXTURE_RADIUS) return name + "_fine";
        return name;
    }

    private static Vec3 moveTowardsCamera(Cam cam, Vec3 centre, double distance) {
        return centre.add(cam.pos.subtract(centre).normalize().scale(distance));
    }

    private static void drawGlow(Cam cam, Entity boss, double strength, double time) {
        Vec3 centre = getMiddle(boss);
        double radius = getRadius(boss);
        Vec3 awayFromCamera = centre.subtract(cam.pos).normalize();
        draw("sv_fx/glow", vertices -> drawBillboard(vertices, cam, centre.add(awayFromCamera.scale(radius * 0.9)), radius * 1.45, BLUE,
                0.55 * strength));
        draw("sv_fx/star4", vertices -> {
            int count = scaleCount(12, radius);
            for (int i = 0; i < count; i++) {
                double twinkle = Math.pow(0.5 + 0.5 * Math.sin(time * (1.4 + pseudoRandom(i, 3)) + i * 2.1), 3);
                Vec3 direction = rotateY(getSpreadDirection(i, count), time * 0.1 + i);
                drawBillboard(vertices, cam, centre.add(direction.scale(radius * (1.04 + 0.2 * pseudoRandom(i, 5)))), 0.08 + 0.14 * twinkle,
                        0xFFFFFF, twinkle * strength);
            }
        });
    }

    private static void drawShell(Cam cam, Entity boss, double time, int tint, String texture, double strength, double seconds) {
        Vec3 centre = getMiddle(boss);
        double radius = getRadius(boss);
        draw(getTexture(texture, radius), vertices -> {
            for (int i = 0; i < PLATES.size(); i++) {
                Plate plate = PLATES.get(i);
                double start = 0.3 + (1 - plate.normal.y) * 0.4;
                double homeProgress = Math.min(1, Math.max(0, (seconds - start) / 0.45));
                if (homeProgress <= 0) continue;
                homeProgress = ease(homeProgress);
                double spin = time * 0.15 + (1 - homeProgress) * 1.2;
                Vec3 normal = rotateY(plate.normal, spin);
                Vec3 pos = centre.add(normal.scale(radius * plate.distance
                        + (1 - homeProgress) * 1.3 * Math.min(radius, MAX_EFFECT_RADIUS)));
                double facing = Math.abs(normal.dot(cam.pos.subtract(pos).normalize()));
                double glint = Math.pow(0.5 + 0.5 * Math.sin(time * 1.6 - plate.normal.y * 2.5 + i * 0.4), 8);
                double brightness = (0.12 + 0.34 * (1 - facing) + 0.26 * glint) * strength + (1 - homeProgress) * 0.5;
                double halfSize = radius * plate.size * 0.97;
                drawQuad(vertices, cam, pos, rotateY(plate.u, spin).scale(halfSize), rotateY(plate.v, spin).scale(halfSize), tint,
                        brightness);
            }
        });
    }

    private static void drawRaise(Cam cam, Entity boss, double seconds, double time, int tint) {
        Vec3 centre = getMiddle(boss);
        double radius = getRadius(boss);
        double effectSize = Math.min(radius, MAX_EFFECT_RADIUS);
        drawGlow(cam, boss, ease((seconds - 0.3) / 1.2), time);
        drawShell(cam, boss, time, tint, "sv_shield/plate", 1 + 1.4 * Math.max(0, 1 - Math.abs(seconds - 1.4) / 0.5), seconds);
        if (seconds < 0.6) {
            Vec3 nearCamera = moveTowardsCamera(cam, centre, radius * 0.8);
            double brightness = seconds < 0.4 ? 1 : 1 - (seconds - 0.4) / 0.2;
            draw("sv_fx/orb", vertices -> drawBillboard(vertices, cam, nearCamera, effectSize * (0.2 + 1.1 * ease(seconds / 0.4)), 0xFFFFFF,
                    brightness));
        }

        if (seconds > 0.35) {
            double progress = (seconds - 0.35) / (RAISE_SECONDS - 0.35);
            double brightness = Math.min(1, (1 - progress) * 1.4);
            draw("sv_fx/ring_hard", vertices -> {
                drawBillboard(vertices, cam, centre, radius * 1.1 + effectSize * (0.05 + 0.5 * ease(progress)), 0xFFFFFF, brightness * 0.8);
                drawBillboard(vertices, cam, centre, radius * 1.1 + effectSize * (0.15 + 0.55 * ease(progress)), GOLD, brightness * 0.7);
            });
            drawSparkles(cam, centre, radius, seconds - 0.35, RAISE_SECONDS - 0.35, scaleCount(44, radius), 0);
        }
    }

    private static void drawBreak(Cam cam, Entity boss, double seconds, double time, int tint) {
        Vec3 centre = getMiddle(boss);
        double radius = getRadius(boss);
        double effectSize = Math.min(radius, MAX_EFFECT_RADIUS);
        if (seconds < BURST_SECONDS) {
            drawGlow(cam, boss, 1, time);
            boolean isCracked = seconds > 0.35;
            double strength = 1.4;
            if (isCracked) {
                strength = 2 + 2 * (seconds - 0.35) / (BURST_SECONDS - 0.35) + (((int) (seconds * 20) & 1) == 0 ? 0.6 : 0);
            }
            drawShell(cam, boss, time, tint, isCracked ? "sv_shield/plate_crack" : "sv_shield/plate", strength, ALL_PLATES_UP);
            return;
        }

        double sinceBurst = seconds - BURST_SECONDS;
        if (sinceBurst < 0.35) {
            Vec3 nearCamera = moveTowardsCamera(cam, centre, radius * 0.8);
            draw("sv_fx/orb", vertices -> drawBillboard(vertices, cam, nearCamera, effectSize * (0.9 + 0.9 * ease(sinceBurst / 0.2)),
                    0xFFFFFF, 1 - sinceBurst / 0.35));
            draw("sv_fx/rays", vertices -> drawBillboard(vertices, cam, nearCamera, effectSize * (1.4 + 2 * sinceBurst), 0xFFFFFF,
                    0.9 * (1 - sinceBurst / 0.35)));
        }

        double fade = Math.max(0, 1 - sinceBurst / 1.2);
        if (fade > 0) {
            draw(getTexture("sv_shield/plate_crack", radius), vertices -> {
                for (int i = 0; i < PLATES.size(); i++) {
                    Plate plate = PLATES.get(i);
                    Vec3[] axes = getTumbleAxes(i, sinceBurst * (4 + 4 * pseudoRandom(i, 7)));
                    double halfSize = radius * plate.size * 0.97 * (0.75 - 0.35 * sinceBurst);
                    if (halfSize > 0) {
                        drawQuad(vertices, cam, getFlungPos(centre, plate.normal, radius, sinceBurst, i), axes[0].scale(halfSize),
                                axes[1].scale(halfSize), tint, fade);
                    }
                }
            });
            draw("sv_shield/shard", vertices -> {
                int count = scaleCount(56, radius);
                for (int i = 0; i < count; i++) {
                    Vec3[] axes = getTumbleAxes(i, sinceBurst * (6 + 8 * pseudoRandom(i, 11)));
                    double halfSize = Math.min(radius, NORMAL_RADIUS) * (0.06 + 0.16 * pseudoRandom(i, 13));
                    drawQuad(vertices, cam, getFlungPos(centre, getSpreadDirection(i, count), radius, sinceBurst * 1.25, i + 40),
                            axes[0].scale(halfSize), axes[1].scale(halfSize), 0xFFFFFF, fade);
                }
            });
        }
        drawSparkles(cam, centre, radius, sinceBurst, BREAK_SECONDS - BURST_SECONDS, scaleCount(60, radius), 1);
    }

    private static Vec3 getFlungPos(Vec3 centre, Vec3 direction, double radius, double sinceBurst, int i) {
        double distance = radius * 0.95 + Math.min(radius, MAX_EFFECT_RADIUS)
                * ((1.6 + 1.4 * pseudoRandom(i, 17)) * (1 - Math.exp(-3 * sinceBurst)));
        return centre.add(direction.scale(distance)).add(0, -2.2 * sinceBurst * sinceBurst, 0);
    }

    private static void drawSparkles(Cam cam, Vec3 centre, double radius, double seconds, double duration, int count, int salt) {
        draw("sv_fx/star4", vertices -> {
            for (int i = 0; i < count; i++) {
                double lifetime = duration * (0.55 + 0.45 * pseudoRandom(i, 21 + salt));
                double progress = seconds / lifetime;
                if (progress >= 1) continue;
                double flight = (0.4 + 1.1 * pseudoRandom(i, 23 + salt)) * (1 - Math.exp(-2.5 * seconds));
                Vec3 pos = centre.add(getSpreadDirection(i, count).scale(radius + Math.min(radius, MAX_EFFECT_RADIUS) * flight))
                        .add(0, -0.25 * seconds * seconds, 0);
                double twinkle = 0.6 + 0.4 * Math.sin(seconds * 14 + i * 1.9);
                int rgb = switch (i % 5) {
                    case 0 -> 0xA8FFC8;
                    case 1 -> 0xC8A8FF;
                    case 2 -> 0xFFE088;
                    default -> 0xFFFFFF;
                };
                drawBillboard(vertices, cam, pos, 0.1 + 0.2 * pseudoRandom(i, 29), rgb, (1 - progress) * twinkle);
            }
        });
    }

    private static void drawBossReset(Cam cam, Entity boss, double seconds) {
        Vec3 centre = getMiddle(boss);
        Vec3 feet = boss.position().add(0, 0.08, 0);
        double radius = Math.min(getRadius(boss), MAX_EFFECT_RADIUS);
        double waveStart = 0.8;
        if (seconds < waveStart + 0.3) {
            double progress = Math.min(1, seconds / waveStart);
            double brightness = seconds < waveStart ? progress : 1 - (seconds - waveStart) / 0.3;
            Vec3 nearCamera = moveTowardsCamera(cam, centre, radius * 0.7);
            draw("sv_fx/glow", vertices -> drawBillboard(vertices, cam, nearCamera, radius * (0.7 + 0.5 * progress), 0x8CB8FF,
                    brightness * 0.7));
            draw("sv_fx/star4", vertices -> {
                for (int i = 0; i < 20; i++) {
                    double inwardProgress = (seconds * 1.6 + pseudoRandom(i, 31)) % 1;
                    drawBillboard(vertices, cam, centre.add(getSpreadDirection(i, 20).scale(radius * (1.6 - 1.2 * inwardProgress))), 0.14,
                            0xC8E0FF, inwardProgress * brightness);
                }
            });
        }

        if (seconds < waveStart) return;
        double progress = (seconds - waveStart) / (BOSS_RESET_SECONDS - waveStart);
        double brightness = 1 - progress;
        draw("sv_fx/ring_soft", vertices -> {
            drawOnFloor(vertices, cam, feet, radius * (0.6 + 3 * ease(progress)), 0xBFD8FF, brightness);
            drawOnFloor(vertices, cam, feet, radius * (0.4 + 2 * ease(progress)), 0xFFFFFF, brightness * 0.8);
        });

        draw("sv_fx/beam", vertices -> {
            for (int i = 0; i < 18; i++) {
                double angle = i * Math.PI * 2 / 18 + pseudoRandom(i, 37) * 0.3;
                double lean = 0.25 + 0.35 * pseudoRandom(i, 41);
                Vec3 side = new Vec3(Math.cos(angle), 0, Math.sin(angle));
                Vec3 from = feet.add(side.scale(radius * (0.9 + 0.6 * progress)));
                Vec3 dir = side.scale(lean).add(0, 1, 0).normalize();
                double beamLength = radius * (0.8 + 1.4 * pseudoRandom(i, 43)) * ease(progress * 2.5);
                drawBeam(vertices, cam, from.add(dir.scale(radius * progress * 0.9)),
                        from.add(dir.scale(radius * progress * 0.9 + beamLength)), 0.16, 0xE8F2FF, brightness);
            }
        });
        drawSparkles(cam, centre, radius, seconds - waveStart, BOSS_RESET_SECONDS - waveStart, 28, 2);
    }

    private static void drawWave(Cam cam, Entity boss, double progress, int rgb, boolean isOutwards) {
        Vec3 centre = getMiddle(boss);
        Vec3 feet = boss.position().add(0, 0.1, 0);
        double radius = Math.min(getRadius(boss), MAX_EFFECT_RADIUS);
        double maxRadius = 15;
        double easedProgress = ease(progress);
        double distance = radius + (maxRadius - radius) * (isOutwards ? easedProgress : 1 - easedProgress);
        double brightness = Math.min(1, (1 - progress) * 1.6);
        draw("sv_fx/ring_soft", vertices -> {
            for (int i = 0; i < 3; i++) {
                drawOnFloor(vertices, cam, feet.add(0, i * 0.5, 0), Math.max(0.2, distance - i * 0.7), rgb, brightness * (0.8 - i * 0.2));
            }
        });

        draw("sv_fx/glow", vertices -> drawBillboard(vertices, cam, moveTowardsCamera(cam, centre, radius * 0.7), radius * 1.1, rgb,
                isOutwards ? brightness * 0.6 * (1 - easedProgress) : 0.6 * easedProgress * brightness));
        draw("sv_fx/star4", vertices -> {
            for (int i = 0; i < 40; i++) {
                double angle = i * 2.399963;
                double spread = 0.75 + 0.25 * pseudoRandom(i, 47);
                Vec3 pos = centre.add(Math.cos(angle) * distance * spread, (pseudoRandom(i, 53) - 0.4) * 2,
                        Math.sin(angle) * distance * spread);
                drawBillboard(vertices, cam, pos, 0.16, i % 3 == 0 ? 0xFFFFFF : rgb, brightness);
            }
        });
    }

    private static List<Plate> createPlates() {
        double goldenRatio = (1 + Math.sqrt(5)) / 2;
        List<Vec3> points = new ArrayList<>();
        for (int sign = -1; sign <= 1; sign += 2) {
            for (int z = -1; z <= 1; z += 2) {
                points.add(new Vec3(0, sign, z * goldenRatio).normalize());
                points.add(new Vec3(sign, z * goldenRatio, 0).normalize());
                points.add(new Vec3(z * goldenRatio, 0, sign).normalize());
            }
        }

        List<Plate> plates = new ArrayList<>();
        double edgeLength = points.stream().skip(1).mapToDouble(points.getFirst()::distanceTo).min().getAsDouble() * 1.01;
        for (int i = 0; i < 12; i++) {
            for (int j = i + 1; j < 12; j++) {
                for (int k = j + 1; k < 12; k++) {
                    Vec3 a = points.get(i);
                    Vec3 b = points.get(j);
                    Vec3 c = points.get(k);
                    if (a.distanceTo(b) > edgeLength || b.distanceTo(c) > edgeLength || a.distanceTo(c) > edgeLength) continue;
                    plates.add(createPlate(a.add(b).add(c).normalize(), a, 0.915, 0.4036));
                }
            }
        }

        for (Vec3 point : points) {
            plates.add(createPlate(point, Math.abs(point.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0), 0.94, 0.3433));
        }
        return plates;
    }

    private static Plate createPlate(Vec3 normal, Vec3 towards, double distance, double size) {
        Vec3 v = towards.subtract(normal.scale(towards.dot(normal))).normalize();
        Vec3 u = v.cross(normal).normalize();
        return new Plate(normal, u, v, distance, size * 16 / 15.5);
    }

    private static Vec3 rotateY(Vec3 vector, double angle) {
        double cos = Math.cos(angle), sin = Math.sin(angle);
        return new Vec3(vector.x * cos - vector.z * sin, vector.y, vector.x * sin + vector.z * cos);
    }

    private static void drawBillboard(VertexConsumer vertices, Cam cam, Vec3 centre, double halfSize, int rgb, double brightness) {
        if (halfSize > 0) drawQuad(vertices, cam, centre, cam.right.scale(halfSize), cam.up.scale(halfSize), rgb, brightness);
    }

    private static void drawOnFloor(VertexConsumer vertices, Cam cam, Vec3 centre, double halfSize, int rgb, double brightness) {
        drawQuad(vertices, cam, centre, new Vec3(halfSize, 0, 0), new Vec3(0, 0, halfSize), rgb, brightness);
    }

    private static void drawBeam(VertexConsumer vertices, Cam cam, Vec3 start, Vec3 end, double width, int rgb, double brightness) {
        Vec3 along = end.subtract(start);
        Vec3 middle = start.add(along.scale(0.5));
        Vec3 side = along.cross(middle.subtract(cam.pos));
        if (along.lengthSqr() < 1e-6 || side.lengthSqr() < 1e-8) return;
        drawQuad(vertices, cam, middle, side.normalize().scale(width / 2), along.scale(0.5), rgb, brightness);
    }

    private static void drawQuad(VertexConsumer vertices, Cam cam, Vec3 centre, Vec3 u, Vec3 v, int rgb, double brightness) {
        double steppedBrightness = Math.round(Math.max(0, Math.min(1, brightness)) * 16) / 16.0;
        if (steppedBrightness <= 0) return;
        int colour = 0xFF000000
                | (int) ((rgb >> 16 & 255) * steppedBrightness) << 16
                | (int) ((rgb >> 8 & 255) * steppedBrightness) << 8
                | (int) ((rgb & 255) * steppedBrightness);
        Vec3 corner = centre.subtract(cam.pos);
        addCorner(vertices, corner.subtract(u).add(v), 0, 0, colour);
        addCorner(vertices, corner.subtract(u).subtract(v), 0, 1, colour);
        addCorner(vertices, corner.add(u).subtract(v), 1, 1, colour);
        addCorner(vertices, corner.add(u).add(v), 1, 0, colour);
    }

    private static void addCorner(VertexConsumer vertices, Vec3 pos, float u, float v, int colour) {
        vertices.addVertex((float) pos.x, (float) pos.y, (float) pos.z).setUv(u, v).setColor(colour);
    }
}
