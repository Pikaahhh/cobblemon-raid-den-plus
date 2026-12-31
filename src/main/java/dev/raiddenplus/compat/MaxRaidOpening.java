package dev.raiddenplus.compat;

import com.google.gson.Gson;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battleanim.BattleAnims;
import dev.raiddenplus.battleanim.ModelParts;
import dev.raiddenplus.battleanim.gestures.Gestures;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.Reader;
import java.util.*;

// Same camera moves as the Max Raid intro in Pokemon Sword
final class MaxRaidOpening {
    static final double LENGTH = SvRaidIntro.MAX_OPENING_FRAMES;
    static final double FADE_FRAMES = 15;
    static final double ZOOM_START = 377;
    static final double ZOOM_END = 398;
    static final double SHOUT_START = 400;
    static final double SHOUT_END = 434;

    static final double DISTANCE_SCALE = 1.2;
    static final double HEIGHT_SCALE = 1.3;
    private static final double SHAKE_START = 403;
    private static final double SHAKE_END = 429;
    private static final double READY_START = 13;

    private static final double READY_GAP = 14;
    private static final double TRAINER_ACROSS = -0.21;
    private static final double TRAINER_AWAY = 8.49;
    private static final double BOTTOM_PITCH = -4;
    private static final double CLOUD_HEIGHT_SCALE = 1.15;
    private static final double CLOUD_SCREEN_HEIGHT = 0.88;
    private static final double MIN_FOV = 31;
    private static final double MAX_FOV = 54;
    private static final double FIT_START = 250;
    private static final double FIT_END = 300;

    record Shot(Vec3 camera, Vec3 lookAt, double fov, float roll) {}

    private record Track(int step, double[][] rows) {}

    private static @Nullable Track cameraTrack;
    private static boolean triedLoading;
    private static final List<Integer> TRAINER_LINE = new ArrayList<>();
    private static int readyTrainers;
    private static boolean hasRoared;

    static boolean loadTrack() {
        if (triedLoading) return cameraTrack != null;
        triedLoading = true;
        try (Reader reader = Minecraft.getInstance().getResourceManager().openAsReader(RaidDenPlus.id("max_raid/opening_camera.json"))) {
            Track loadedTrack = new Gson().fromJson(reader, Track.class);
            if (loadedTrack.step < 1 || (loadedTrack.rows.length - 1) * loadedTrack.step < LENGTH - 1
                    || Arrays.stream(loadedTrack.rows).anyMatch(row -> row.length < 8)) {
                throw new IllegalStateException(loadedTrack.rows.length + " rows of " + loadedTrack.step + " frames");
            }
            cameraTrack = loadedTrack;
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read the Max raid opening camera; using the Tera raid intro", e);
        }
        return cameraTrack != null;
    }

    static void reset() {
        TRAINER_LINE.clear();
        readyTrainers = 0;
        hasRoared = false;
    }

    static void lineUpTrainers(List<Integer> ids, Vec3 firstTrainer) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !TRAINER_LINE.isEmpty()) return;
        TRAINER_LINE.addAll(ids);
        TRAINER_LINE.sort(Comparator.comparingDouble(id -> {
            Entity entity = mc.level.getEntity(id);
            if (entity == null) return Double.MAX_VALUE;
            return entity.position().distanceToSqr(firstTrainer);
        }));
        BattleAnims.startIntroStance(List.copyOf(TRAINER_LINE));
    }

    static void tick(double frame, int bossId) {
        Minecraft mc = Minecraft.getInstance();
        if (!hasRoared && frame >= SvRaidIntro.MAX_ROAR_FRAME && mc.level != null) {
            hasRoared = true;
            MaxCryEcho.playBossRoar(mc.level.getEntity(bossId));
        }
        while (readyTrainers < TRAINER_LINE.size() && frame >= READY_START + READY_GAP * readyTrainers) {
            int id = TRAINER_LINE.get(readyTrainers++);
            BattleAnims.startIntroStance(List.of(id));
            BattleAnims.startGesture(id, -1, Gestures.READY);
        }
    }

    static Shot getShot(double frame, Vec3 boss, double height, double floor, Vec3 firstTrainer, Vec3 forward) {
        double[] row = sampleTrack(frame);
        Vec3 across = new Vec3(forward.z, 0, -forward.x);
        Vec3 camera = new Vec3(firstTrainer.x, floor, firstTrainer.z).add(across.scale((row[0] - TRAINER_ACROSS) * DISTANCE_SCALE))
                .add(forward.scale(-(row[2] - TRAINER_AWAY) * DISTANCE_SCALE)).add(0, row[1] * HEIGHT_SCALE, 0);
        Vec3 direction = across.scale(row[3]).add(forward.scale(-row[5]));
        double pitch = Math.toDegrees(Math.atan2(row[4] * HEIGHT_SCALE, direction.length() * DISTANCE_SCALE));
        double fov = row[7];
        double fitProgress = ModelParts.smooth((frame - FIT_START) / (FIT_END - FIT_START));
        // Bosses come in all sizes so it zooms until the clouds fit
        if (fitProgress > 0) {
            double distance = Math.max(1, Math.hypot(boss.x - camera.x, boss.z - camera.z));
            double cloudPitch = Math.toDegrees(Math.atan2(boss.y + height * CLOUD_HEIGHT_SCALE - camera.y, distance));
            double fittedFov = Mth.clamp((cloudPitch - BOTTOM_PITCH) / CLOUD_SCREEN_HEIGHT, MIN_FOV, MAX_FOV);
            fov = Mth.lerp(fitProgress, fov, fittedFov);
            pitch = Mth.lerp(fitProgress, pitch, BOTTOM_PITCH + fittedFov / 2);
        }

        double pitchRadians = Math.toRadians(pitch);
        Vec3 look = camera.add(direction.normalize().scale(10 * Math.cos(pitchRadians))).add(0, 10 * Math.sin(pitchRadians), 0)
                .add(IntroCamera.getShake(frame, SHAKE_START, SHAKE_END,
                0.08 + 0.16 * (SHAKE_END - frame) / (SHAKE_END - SHAKE_START), across));
        return new Shot(camera, look, fov, (float) -row[6]);
    }

    private static double[] sampleTrack(double frame) {
        double[][] rows = cameraTrack.rows;
        double rowIndex = Mth.clamp(frame / cameraTrack.step, 0, rows.length - 1);
        int i = Math.min((int) rowIndex, rows.length - 2);
        double progress = rowIndex - i;
        double[] before = rows[Math.max(0, i - 1)];
        double[] from = rows[i], to = rows[i + 1];
        double[] after = rows[Math.min(rows.length - 1, i + 2)];
        double[] blended = new double[8];
        for (int j = 0; j < 8; j++) {
            blended[j] = 0.5 * (2 * from[j] + (to[j] - before[j]) * progress
                    + (2 * before[j] - 5 * from[j] + 4 * to[j] - after[j]) * progress * progress
                    + (3 * from[j] - before[j] - 3 * to[j] + after[j]) * progress * progress * progress);
        }
        return blended;
    }
}
