package dev.raiddenplus.compat;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.google.gson.*;
import dev.raiddenplus.LeftWorld;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.arena.ArenaCamera;
import dev.raiddenplus.battleanim.BattleAnims;
import dev.raiddenplus.battleanim.gestures.Gestures;
import dev.raiddenplus.look.CutsceneFov;
import dev.raiddenplus.look.CutsceneHud;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public final class MaxSignalShow {
    private static final double FPS = 60;
    private static final double SOUND_SECONDS = 12 / FPS;
    private static final double END_SECONDS = CheerFx.SIGNAL_END_FRAME / FPS;
    private static final double MAX_WAIT_SECONDS = 30;
    private static final double DISTANCE_SCALE = 3.0;
    private static final double HEIGHT_SCALE = 1.4;
    private static final double PITCH_SCALE = 0.3;
    private static final double CHEST_SCREEN_X = 0.5;
    private static final double CHEST_HEIGHT = 1.15;
    private static final double DEFAULT_FOV = 35.5;
    private static final double[] POSSIBLE_DISTANCES = {1, 0.8, 0.65, 0.5};

    private record Row(Vec3 offset, Vec3 direction, double fov) {}
    private record Shot(Vec3 camera, Vec3 target) {}

    private static final class Show {
        final int entityId;
        final double startTime = getSeconds();
        boolean playedGesture;
        boolean playedSound;
        boolean hasCamera;
        boolean isOwnPlayer;
        boolean isMirrored;
        boolean startedInBattle;
        boolean startedInDen;
        double cameraTurn;
        double distance = 1;
        @Nullable CameraType previousCamera;

        Show(int entityId) { this.entityId = entityId; }
        double getFrame() { return (getSeconds() - startTime) * FPS; }
    }

    private static final List<Show> SHOWS = new ArrayList<>();
    private static @Nullable List<Row> cameraRows;
    private static int framesPerRow = 3;
    private static int waitingEntityId = -1;
    private static double waitingSince;

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(MaxChance.Signal.TYPE,
                (payload, context) -> onSignal(context.client(), payload.entityId()));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            startWaiting(mc);
            updateShows();
        });

        RaidRender.init();
        RaidRender.addCollector(false, context -> {
            updateShows();
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null) return;
            float partial = context.tickCounter().getGameTimeDeltaPartialTick(false);
            for (Show show : SHOWS) {
                if (!(mc.level.getEntity(show.entityId) instanceof LivingEntity trainer) || trainer.isRemoved()) continue;
                Vec3 feet = trainer.getPosition(partial);
                CheerFx.drawSignal(context, feet, getHandPos(trainer, feet, getBodyYaw(trainer, partial)), trainer.getScale(),
                        show.getFrame());
            }
        });

        LeftWorld.onLeave(() -> {
            for (Show show : SHOWS) giveCameraBack(Minecraft.getInstance(), show);
            SHOWS.clear();
        });
        CutsceneFov.register("max raid signal", CutsceneFov.BASE_ORDER - 6, normalFov -> {
            Show show = getShowWithCamera();
            if (show == null) return CutsceneFov.OFF;
            return getCameraRow(show.getFrame()).fov;
        });
    }

    private static double getSeconds() { return SceneClock.seconds(); }

    private static float getBodyYaw(LivingEntity trainer, float partial) {
        return Mth.rotLerp(partial, trainer.yBodyRotO, trainer.yBodyRot);
    }

    private static boolean isLeftHanded(LivingEntity trainer) {
        return trainer.getMainArm() == HumanoidArm.LEFT;
    }

    private static @Nullable Show getShowWithCamera() {
        return SHOWS.stream().filter(show -> show.hasCamera).findFirst().orElse(null);
    }

    private static Vec3 getHandPos(LivingEntity trainer, Vec3 feet, float yaw) {
        Vec3 drawnHand = BattleAnims.getRecentHandPosition(trainer.getId(), 0.25);
        if (drawnHand != null) return drawnHand;
        Vec3 forward = Vec3.directionFromRotation(0, yaw);
        double scale = trainer.getScale();
        return feet.add(new Vec3(-forward.z, 0, forward.x).scale(0.8 * (isLeftHanded(trainer) ? -1 : 1) * scale))
                .add(forward.scale(0.1 * scale)).add(0, 0.85 * scale, 0);
    }

    private static List<Row> getCameraRows() {
        if (cameraRows != null) return cameraRows;

        cameraRows = new ArrayList<>();
        try (InputStreamReader reader = new InputStreamReader(
                Minecraft.getInstance().getResourceManager().open(RaidDenPlus.id("max_raid/signal_camera.json")), StandardCharsets.UTF_8)) {
            JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
            framesPerRow = json.get("step").getAsInt();
            for (JsonElement element : json.getAsJsonArray("rows")) {
                double[] values = element.getAsJsonArray().asList().stream().mapToDouble(JsonElement::getAsDouble).toArray();
                cameraRows.add(new Row(new Vec3(values[0], values[1], values[2]), new Vec3(values[3], values[4], values[5]), values[7]));
            }
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read the Dynamax signal camera ({}); using a fixed shot", e.toString());
        }

        if (cameraRows.isEmpty()) {
            cameraRows.add(new Row(new Vec3(-0.629, 0.700, -0.090), new Vec3(0.84, 0.16, 0.52).normalize(), DEFAULT_FOV));
        }
        return cameraRows;
    }

    private static Row getCameraRow(double frame) {
        List<Row> cameraRows = getCameraRows();
        double rowIndex = Math.max(0, frame / framesPerRow);
        int i = Math.min(cameraRows.size() - 1, (int) Math.floor(rowIndex));
        double progress = Math.min(1, rowIndex - i);
        Row from = cameraRows.get(i);
        Row to = cameraRows.get(Math.min(cameraRows.size() - 1, i + 1));
        return new Row(from.offset.lerp(to.offset, progress), from.direction.lerp(to.direction, progress).normalize(),
                from.fov + (to.fov - from.fov) * progress);
    }

    // Flipped for left handed players
    private static Vec3 toWorld(double x, double y, double z, float yaw, boolean isMirrored) {
        Vec3 forward = Vec3.directionFromRotation(0, yaw);
        return new Vec3(-forward.z, 0, forward.x).scale(isMirrored ? x : -x).add(forward.scale(z)).add(0, y, 0);
    }

    private static Shot createShot(Show show, Vec3 feet, float yaw, double scale, double frame) {
        Row row = getCameraRow(frame);
        Vec3 camera = feet.add(toWorld(row.offset.x, 0, row.offset.z, yaw, show.isMirrored).scale(DISTANCE_SCALE * show.distance * scale))
                .add(0, row.offset.y * HEIGHT_SCALE * scale, 0);
        Vec3 direction = toWorld(row.direction.x, row.direction.y * PITCH_SCALE, row.direction.z, yaw, show.isMirrored);
        double cos = Math.cos(show.cameraTurn), sin = Math.sin(show.cameraTurn);
        return new Shot(camera, camera.add(direction.x * cos - direction.z * sin, direction.y, direction.x * sin + direction.z * cos));
    }

    private static boolean canSee(Shot shot, double fov, double aspect, Vec3 point) {
        Vec3 forward = shot.target.subtract(shot.camera).normalize();
        Vec3 right = forward.cross(new Vec3(0, 1, 0)).normalize();
        Vec3 toPoint = point.subtract(shot.camera);
        double depth = toPoint.dot(forward);
        double halfHeight = Math.tan(Math.toRadians(fov) / 2);
        return depth > 0.01 && Math.abs(toPoint.dot(right) / depth / halfHeight / aspect) < 1.05
                && Math.abs(toPoint.dot(right.cross(forward)) / depth / halfHeight) < 1.05;
    }

    private static boolean canSee(Shot shot, double fov, double aspect, AABB box) {
        for (double x : new double[]{box.minX, box.maxX}) {
            for (double y : new double[]{box.minY, (box.minY + box.maxY) / 2, box.maxY}) {
                for (double z : new double[]{box.minZ, box.maxZ}) if (canSee(shot, fov, aspect, new Vec3(x, y, z))) return true;
            }
        }
        return canSee(shot, fov, aspect, box.getCenter());
    }

    private static boolean findCameraSpot(Minecraft mc, Show show, LivingEntity trainer) {
        Vec3 feet = trainer.position();
        float yaw = trainer.yBodyRot;
        double scale = trainer.getScale();
        double aspect = Math.max(0.5, mc.getWindow().getWidth() / (double) Math.max(1, mc.getWindow().getHeight()));
        double fov = getCameraRow(0).fov;
        show.isMirrored = isLeftHanded(trainer);
        for (boolean isStrict : new boolean[]{true, false}) {
            for (double distance : POSSIBLE_DISTANCES) {
                show.distance = distance;
                show.cameraTurn = getCameraTurn(show, feet, yaw, scale, aspect);
                Shot firstShot = createShot(show, feet, yaw, scale, 0);
                Shot lastShot = createShot(show, feet, yaw, scale, END_SECONDS * FPS);
                boolean isClear;
                if (isStrict) {
                    isClear = ArenaCamera.isPortraitClear(trainer, firstShot.camera, firstShot.target, fov)
                        && ArenaCamera.isPortraitClear(trainer, lastShot.camera, lastShot.target, fov);
                } else {
                    isClear = ArenaCamera.isPortraitOpen(trainer, firstShot.camera) && ArenaCamera.isPortraitOpen(trainer, lastShot.camera);
                }

                AABB playerBox = mc.player.getBoundingBox();
                if (isClear && (show.isOwnPlayer || !canSee(firstShot, fov, aspect, playerBox)
                        && !canSee(lastShot, fov, aspect, playerBox))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static double getCameraTurn(Show show, Vec3 feet, float yaw, double scale, double aspect) {
        show.cameraTurn = 0;
        Shot shot = createShot(show, feet, yaw, scale, 0);
        Vec3 direction = shot.target.subtract(shot.camera);
        Vec3 toChest = feet.add(0, CHEST_HEIGHT * scale, 0).subtract(shot.camera);
        double chestAngle = Math.atan(CHEST_SCREEN_X * aspect * Math.tan(Math.toRadians(getCameraRow(0).fov) / 2));
        double wantedYaw = Math.atan2(-toChest.x, toChest.z) + (show.isMirrored ? -chestAngle : chestAngle);
        return Math.toRadians(Mth.wrapDegrees(Math.toDegrees(wantedYaw - Math.atan2(-direction.x, direction.z))));
    }

    private static boolean isBusy() {
        return SvRaidIntroClient.isActive() || CutsceneHud.getPlayingFilm() != null || SvRaidFxClient.isPlaying();
    }

    private static void onSignal(Minecraft mc, int entityId) {
        waitingEntityId = isBusy() ? entityId : -1;
        waitingSince = getSeconds();
        if (waitingEntityId < 0) startShow(mc, entityId);
    }

    private static void startWaiting(Minecraft mc) {
        if (waitingEntityId < 0) return;
        int entityId = waitingEntityId;
        if (mc.level == null || getSeconds() - waitingSince > MAX_WAIT_SECONDS
                || SvRaidDensClient.getDenType() == null && !SvRaidIntroClient.isActive()) {
            waitingEntityId = -1;
        } else if (!isBusy() && CobblemonClient.INSTANCE.getBattle() != null) {
            waitingEntityId = -1;
            startShow(mc, entityId);
        }
    }

    private static void startShow(Minecraft mc, int entityId) {
        if (mc.level == null || mc.player == null) return;

        for (Show oldShow : SHOWS) giveCameraBack(mc, oldShow);
        SHOWS.removeIf(oldShow -> oldShow.entityId == entityId);
        Show show = new Show(entityId);
        SHOWS.add(show);
        show.isOwnPlayer = entityId == mc.player.getId();
        show.startedInDen = SvRaidDensClient.getDenType() != null;
        show.startedInBattle = CobblemonClient.INSTANCE.getBattle() != null;
        if (!(mc.level.getEntity(entityId) instanceof LivingEntity trainer)) return;
        if (!isOver(mc, show) && findCameraSpot(mc, show, trainer)) {
            show.hasCamera = true;
            if (mc.options.getCameraType() != CameraType.THIRD_PERSON_BACK) {
                show.previousCamera = mc.options.getCameraType();
                mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            }
        }
        updateShows();
    }

    private static boolean isOver(Minecraft mc, Show show) {
        return getSeconds() - show.startTime >= END_SECONDS || mc.level == null || mc.player == null || !mc.player.isAlive()
                || !(mc.level.getEntity(show.entityId) instanceof LivingEntity trainer) || trainer.isRemoved() || trainer.isDeadOrDying()
                || show.startedInBattle && CobblemonClient.INSTANCE.getBattle() == null
                || show.startedInDen && SvRaidDensClient.getDenType() == null
                || ArenaCamera.isTransforming(show.entityId) || ArenaCamera.isTransforming(mc.player.getId()) || isBusy();
    }

    private static void giveCameraBack(Minecraft mc, Show show) {
        show.hasCamera = false;
        if (show.previousCamera != null) mc.options.setCameraType(show.previousCamera);
        show.previousCamera = null;
    }

    private static void updateShows() {
        Minecraft mc = Minecraft.getInstance();
        for (Show show : List.copyOf(SHOWS)) {
            // Read the time before isOver() does or the show can end without giving the camera back
            double seconds = getSeconds() - show.startTime;
            if (show.hasCamera && isOver(mc, show)) giveCameraBack(mc, show);
            if (!show.playedGesture) {
                show.playedGesture = true;
                if (mc.level != null && mc.level.getEntity(show.entityId) instanceof LivingEntity trainer) {
                    BattleAnims.startGesture(show.entityId, -1, Gestures.SIGNAL, 0, "mega_showdown:dynamax_band",
                            isLeftHanded(trainer) ? 2 : 1);
                }
            }
            if (mc.isPaused()) BattleAnims.holdGestureAt(show.entityId, Gestures.SIGNAL, seconds);
            if (!show.playedSound && seconds >= SOUND_SECONDS) {
                show.playedSound = true;
                SvRaidIntroClient.playMaxRaidSound("dyn_signal");
            }
            if (seconds >= END_SECONDS) SHOWS.remove(show);
        }
    }

    public static SvRaidIntroClient.@Nullable View getCameraView(float partial) {
        updateShows();
        Show show = getShowWithCamera();
        Minecraft mc = Minecraft.getInstance();
        if (show == null || mc.level == null || !(mc.level.getEntity(show.entityId) instanceof LivingEntity trainer)) return null;
        Shot shot = createShot(show, trainer.getPosition(partial), getBodyYaw(trainer, partial), trainer.getScale(), show.getFrame());
        return IntroCamera.toView(shot.camera, shot.target);
    }
}
