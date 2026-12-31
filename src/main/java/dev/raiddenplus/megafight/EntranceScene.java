package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;

// Runs at 30 frames a second
final class EntranceScene {
    static final double FPS = 30;
    private static final int FADE_IN_START = 3;
    static final int EFFECT_START = 10;

    static final int BOSS_CUT = 46;
    static final int CRACK_1 = frameAt(3.1);
    static final int BURST = frameAt(6);
    static final int BREAK = frameAt(6.3);
    static final int ICON = frameAt(7.6);
    private static final int SHELL_CLOSED = frameAt(2.6);
    private static final int CRACK_2 = frameAt(4.15);
    private static final int CRACK_3 = frameAt(5.2);
    private static final int SHELL_GONE = frameAt(6.4);
    private static final int MEGA_GROWN = BREAK + 18;
    static final int TITLE = BREAK + 22;
    static final int ROAR = BREAK + 28;
    private static final int FADE_TO_WHITE = TITLE + 118;
    static final int FULLY_WHITE = FADE_TO_WHITE + 6;

    static final int FIGHT_START = FADE_TO_WHITE + 10;
    static final int WHITE_CLEARS = FIGHT_START + 2;
    static final int END = FIGHT_START + 12;
    static final int TICKS_UNTIL_FIGHT = ticks(FIGHT_START);

    private static final double EYE_HEIGHT = 1.55;
    private static final double BOSS_FOV = 50;
    private static final double TRAINER_FOV = 60;
    private static final double SHELL_FOV = 70;
    private static final double MAX_DISTANCE = 22;
    static final double SHELL_ANGLE = 15;
    static final double SHELL_CENTRE_HEIGHT = 1;
    private static final double MEGA_ANGLE = 32;
    private static final double[] SWELL_SCALES = {1, 1.12, 1.26, 1.45};

    record Cast(double x, double y, double z, double facingX, double facingZ, double plainHeight, double plainWidth, double megaHeight,
            double megaWidth, double plainHitbox, double megaHitbox, double trainerX, double trainerY, double trainerZ) {}

    static int ticks(int frame) { return (int) Math.ceil(frame / FPS * 20); }
    private static int frameAt(double seconds) { return EFFECT_START + (int) Math.round(seconds * FPS); }

    static double ease(double value, double from, double to) {
        double progress = Math.max(0, Math.min(1, (value - from) / (to - from)));
        return progress * progress * (3 - 2 * progress);
    }

    static double mix(double a, double b, double amount) { return a + (b - a) * amount; }
    private static double bossSize(double height, double width) { return Math.max(height, width / 1.4); }

    static double whiteOpacity(double frame) {
        if (frame < FADE_IN_START) return 1;
        if (frame < FADE_TO_WHITE) return 1 - ease(frame, FADE_IN_START, FADE_IN_START + 11);
        if (frame < FULLY_WHITE) return ease(frame, FADE_TO_WHITE, FULLY_WHITE);
        return 1 - ease(frame, WHITE_CLEARS, END);
    }

    static boolean isPlainVisible(double frame) { return frame >= BOSS_CUT - 1 && frame < BREAK; }
    static boolean isMegaVisible(double frame) { return frame >= BREAK; }

    static double plainGlow(double frame) {
        if (EntranceLayers.isEnabled(EntranceLayers.LIGHT)) return ease(frame, BOSS_CUT + 4, BOSS_CUT + 22);
        return 0;
    }

    static double megaGlow(double frame) {
        if (frame < BREAK || !EntranceLayers.isEnabled(EntranceLayers.GROW)) return 0;
        return 1 - ease(frame, BREAK + 4, MEGA_GROWN + 4);
    }

    static double megaScale(double frame, Cast cast) {
        if (!EntranceLayers.isEnabled(EntranceLayers.GROW)) return 1;
        double remaining = 1 - Math.max(0, Math.min(1, (frame - BREAK) / (MEGA_GROWN - BREAK)));
        return mix(Math.max(0.4, Math.min(0.8, cast.plainHeight / cast.megaHeight)), 1, 1 - remaining * remaining * remaining);
    }

    static double effectSize(double frame, Cast cast) {
        double plainSize = cast.plainHitbox;
        double megaSize = cast.megaHitbox;
        if (EntranceLayers.isEnabled(EntranceLayers.FIT)) {
            plainSize = Math.max(plainSize, Math.max((cast.plainHeight - SHELL_CENTRE_HEIGHT) / 1.2, cast.plainWidth / 2.5));
            megaSize = Math.max(megaSize, (1.15 * cast.megaHeight + 0.6) / 1.73);
        }
        if (!EntranceLayers.isEnabled(EntranceLayers.SWELL)) {
            return frame < BREAK ? plainSize : megaSize;
        }
        return mix(plainSize * swellScale(frame), megaSize, ease(frame, SHELL_GONE - 2, SHELL_GONE + 6));
    }

    private static double swellScale(double frame) {
        int stage = crackStage(frame);
        double seconds = framesSinceCrack(frame) / FPS;
        if (stage < 0) return 1;
        return mix(SWELL_SCALES[stage], SWELL_SCALES[stage + 1], 1 - Math.exp(-14 * seconds) * Math.cos(16 * seconds));
    }

    static double shellRadius(double frame, Cast cast) {
        return 1.4 * Math.max(1, effectSize(Math.min(frame, BURST), cast));
    }

    static int crackStage(double frame) {
        if (frame < CRACK_1) return -1;
        if (frame < CRACK_2) return 0;
        return frame < CRACK_3 ? 1 : 2;
    }

    static double framesSinceCrack(double frame) {
        int lastCrack = CRACK_3;
        if (frame < CRACK_2) lastCrack = CRACK_1;
        else if (frame < CRACK_3) lastCrack = CRACK_2;
        return frame - lastCrack;
    }

    static boolean isBlockingView(double frame, double distance) {
        return frame >= BOSS_CUT && distance < 16;
    }

    static double clearedDistance(double distance) {
        if (EntranceLayers.isEnabled(EntranceLayers.CLEAR)) return 0.3 * distance;
        return 0;
    }

    static double hazeOpacity(double frame) { return 0.7 * ease(frame, BREAK, MEGA_GROWN); }

    static double[] headTurnTowardsBoss(double frame, Cast cast, double trainerX, double trainerY, double trainerZ) {
        double toBossX = cast.x - trainerX, toBossZ = cast.z - trainerZ;
        double ahead = -(toBossX * cast.facingX + toBossZ * cast.facingZ);
        double right = toBossX * cast.facingZ - toBossZ * cast.facingX;
        double lookHeight;
        if (frame < SHELL_CLOSED) lookHeight = 0.6 * cast.plainHeight;
        else if (frame < BREAK) lookHeight = 0.4 * (SHELL_CENTRE_HEIGHT + shellRadius(frame, cast));
        else lookHeight = cast.megaHeight * mix(0.4, 0.72, ease(frame, BREAK, MEGA_GROWN));
        return new double[]{Math.toDegrees(Math.atan2(right, ahead)),
                -Math.toDegrees(Math.atan2(cast.y + lookHeight - trainerY - EYE_HEIGHT, Math.max(1, ahead)))};
    }

    private static SceneCamera getCameraAround(Cast cast, double degrees, double distance, double height, double pitch, double fov) {
        double angle = Math.toRadians(degrees);
        double sin = Math.sin(angle), cos = Math.cos(angle);
        double dx = cast.facingX * cos + cast.facingZ * sin;
        double dz = cast.facingZ * cos - cast.facingX * sin;
        return new SceneCamera(new Vec3(cast.x + dx * distance, cast.y + height, cast.z + dz * distance),
                Math.toDegrees(Math.atan2(dx, -dz)), pitch, fov);
    }

    static double widenFov(double fov, double factor, double maxFov) {
        return Math.min(maxFov, 2 * Math.toDegrees(Math.atan(Math.tan(Math.toRadians(fov / 2)) * factor)));
    }

    private static SceneCamera getTrainerCamera(double frame, Cast cast) {
        double progress = ease(frame, 0, BOSS_CUT + 6);
        double angle = -Math.toRadians(mix(50, 40, progress));
        double sin = Math.sin(angle), cos = Math.cos(angle);
        double dx = -cast.facingX * cos + cast.facingZ * sin;
        double dz = -cast.facingZ * cos - cast.facingX * sin;
        double distance = mix(1.95, 2.15, progress);
        double sideways = mix(0.5, 0.3, progress);
        Vec3 pos = new Vec3(cast.trainerX + dx * distance + dz * sideways, cast.trainerY + mix(0.5, 0.75, progress),
                cast.trainerZ + dz * distance - dx * sideways);
        return new SceneCamera(pos, Math.toDegrees(Math.atan2(dx, -dz)), -mix(25, 19, progress), TRAINER_FOV);
    }

    private static SceneCamera getPlainCamera(double frame, Cast cast) {
        double size = bossSize(cast.plainHeight, cast.plainWidth);
        double distance = 2.55 * size * mix(1.05, 1, ease(frame, BOSS_CUT, SHELL_CLOSED)) + cast.plainWidth * 0.35;
        return getCameraAround(cast, 0, distance, Math.max(0.45, 0.5 * size), -5.5, BOSS_FOV);
    }

    private static SceneCamera getShellCamera(double frame, Cast cast) {
        double radius = mix(shellRadius(SHELL_CLOSED, cast), shellRadius(BURST, cast), 0.45 + 0.55 * ease(frame, CRACK_1, CRACK_3 + 12));
        double distance = Math.min(MAX_DISTANCE, 1.7 * radius + 0.6);
        return getCameraAround(cast, SHELL_ANGLE, distance, Math.max(0.6, 0.12 * distance), -10, SHELL_FOV);
    }

    private static SceneCamera getMegaCamera(double frame, Cast cast) {
        double size = bossSize(cast.megaHeight, cast.megaWidth);
        double wantedDistance = (mix(1.25, 1.5, ease(frame, MEGA_GROWN, ICON + 6)) + 0.3 * ease(frame, ICON - 10, FULLY_WHITE)) * size
                + 0.35 * cast.megaWidth;
        double distance = Math.min(MAX_DISTANCE, wantedDistance);
        double height = Math.max(0.6, 0.07 * distance);
        return getCameraAround(cast, MEGA_ANGLE, distance, height,
                -Math.max(13.5, Math.toDegrees(Math.atan2(0.42 * size - height, distance))),
                widenFov(BOSS_FOV, wantedDistance / distance, 84));
    }

    // Goes around the boss instead of through it
    private static SceneCamera blendCameras(SceneCamera start, SceneCamera end, double progress, Cast cast) {
        double startX = start.pos().x - cast.x, startZ = start.pos().z - cast.z;
        double endX = end.pos().x - cast.x, endZ = end.pos().z - cast.z;
        double startAngle = Math.atan2(startZ, startX);
        double angle = startAngle + Math.IEEEremainder(Math.atan2(endZ, endX) - startAngle, 2 * Math.PI) * progress;
        double distance = mix(Math.hypot(startX, startZ), Math.hypot(endX, endZ), progress);
        SceneCamera straight = start.moveTo(end, progress);
        return new SceneCamera(new Vec3(cast.x + Math.cos(angle) * distance, straight.pos().y, cast.z + Math.sin(angle) * distance),
                straight.yaw(), straight.pitch(), straight.fov());
    }

    static SceneCamera getCamera(double frame, Cast cast) {
        SceneCamera camera;
        if (frame < BOSS_CUT) {
            camera = getTrainerCamera(frame, cast);
        } else {
            if (frame < BREAK - 4) {
                camera = blendCameras(getPlainCamera(frame, cast), getShellCamera(frame, cast),
                    ease(frame, BOSS_CUT + 8, SHELL_CLOSED + 6), cast);
            } else {
                camera = blendCameras(getShellCamera(frame, cast), getMegaCamera(frame, cast),
                        ease(frame, BREAK - 4, MEGA_GROWN + 4), cast);
            }
            double x = camera.pos().x - cast.x, z = camera.pos().z - cast.z;
            double distance = Math.hypot(x, z);
            double thrownBack = Math.max(0, Math.min(MAX_DISTANCE, 2.1 * shellRadius(BURST, cast) + 2.5) - distance) * ease(frame,
                    BURST - 1, BREAK)
                    * (1 - ease(frame, BREAK + 1, MEGA_GROWN + 8));
            Vec3 pos = new Vec3(cast.x + x * (1 + thrownBack / distance), camera.pos().y, cast.z + z * (1 + thrownBack / distance));
            camera = new SceneCamera(pos, camera.yaw(), camera.pitch(), camera.fov());
        }

        double shake = 0;
        if (EntranceLayers.isEnabled(EntranceLayers.SHAKE) && crackStage(frame) >= 0 && frame < BURST) {
            shake = 0.01 * (1 + 0.5 * crackStage(frame)) * shellRadius(frame, cast) * (1 - ease(framesSinceCrack(frame), 2, 12));
        }
        if (frame >= BREAK && frame < MEGA_GROWN) {
            shake = 0.012 * bossSize(cast.megaHeight, cast.megaWidth) * (1 - ease(frame, BREAK, MEGA_GROWN));
        } else if (frame >= ROAR && frame < ROAR + 30) {
            shake = 0.015 * bossSize(cast.megaHeight, cast.megaWidth) * (1 - ease(frame, ROAR + 8, ROAR + 30));
        }
        return camera.shake(frame, shake);
    }

    static double noise(double time, int channel) {
        long i = (long) Math.floor(time);
        return mix(hash(i, channel), hash(i + 1, channel), ease(time - i, 0, 1)) * 2 - 1;
    }

    static double hash(long i, long j) {
        long h = i * 0x9E3779B97F4A7C15L + j * 0xC2B2AE3D27D4EB4FL;
        h = (h ^ h >>> 32) * 0xD6E8FEB86659FD93L;
        h = (h ^ h >>> 32) * 0xD6E8FEB86659FD93L;
        return ((h ^ h >>> 32) >>> 12) / (double) (1L << 52);
    }
}
