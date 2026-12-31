package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.pokeball.PokeBalls;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokeball.PokeBall;
import dev.raiddenplus.battleanim.BattleAnims;
import dev.raiddenplus.battleanim.ModelParts;
import dev.raiddenplus.battleanim.gestures.DynamaxGesture;
import dev.raiddenplus.mega.DynamaxPalette;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.*;
import org.jetbrains.annotations.Nullable;

import java.util.*;

// Most of the camera is from Sword (at 60 frames a second) but scaled up for our giants
final class MaxCatchScene {
    record Ball(Vec3 pos, double radius, double yaw, double pitch, double roll, boolean isVisible) {}

    record Cam(Vec3 pos, Vec3 direction, double fov) {}

    private record CloseShot(Vec3 start, Vec3 end, Vec3 target) {}

    static final double FPS = 60;
    static final double GESTURE_START_SECONDS = DynamaxGesture.GRIPPED;
    static final int SCENE_START = MaxCatch.SCENE_START;
    static final int BALL_OPENS = 424;
    static final int PULL_START = 460;
    static final int SHINE_START = 524;
    static final int ABSORB_START = 568;
    static final int INTO_BALL = 644;
    static final int BALL_LANDS = 705;
    static final int CAPTURE_CLICK = 132;
    // The catch is split into parts. 0 is the throw, 1 to 3 are the shakes and then it's the result
    static final int RESULT_PART = 4;

    private static final int BALL_RELEASE = MaxCatch.BALL_RELEASE;
    private static final int BALL_ARRIVES = 432;
    private static final int BALL_FALLS = 650;

    private static final int SHRINK_START = CAPTURE_CLICK - 32;
    private static final double BALL_GROWN = SCENE_START + (DynamaxGesture.GROW_END - GESTURE_START_SECONDS) * FPS;
    private static final double BEHIND_SHOT_START = SCENE_START + (DynamaxGesture.WINDUP_START - 0.1 - GESTURE_START_SECONDS) * FPS;
    private static final double SMALL_BALL_RADIUS = 0.16;
    private static final double SWORD_BALL_RADIUS = 0.1545;
    private static final double FLIGHT_SECONDS = (BALL_ARRIVES - BALL_RELEASE) / FPS;
    private static final double MIN_CAMERA_HEIGHT = 0.15;
    private static final Map<String, Double> DISTANCE_SCALES = Map.of("cut2", 1.6, "cut3", 2.2);

    private static final double[] POSSIBLE_TURNS = {0, 20, -20, 40, -40, 65, -65, 90, -90, 120, -120, 150, -150, 180};
    private static final double[] DEFAULT_ROW = {0, 0, 3, 0, 0, -1, 0, 40};

    final MaxCatch.Play play;
    final long startTime = System.nanoTime();
    final PokeBall ball;
    final ClientLevel level;
    final Vec3 feet;
    final Vec3 ground;
    final double height, width;
    final double bigBallRadius;
    final float yaw;
    final Set<String> playedSounds = new HashSet<>();
    final Set<Integer> hiddenPokemon = new HashSet<>();

    @Nullable Cam currentCamera;

    boolean hasEnded;
    long endedAt;

    private final Minecraft mc = Minecraft.getInstance();
    private final CatchTracks tracks;
    private final int totalFrames;
    private final int resultStart;
    private final int[] shakeStarts = new int[3];
    private final Vec3 playerPos;
    private final Vec3 forward;
    private final Vec3 sideways;
    private final Vec3 hover;
    private final Vec3 throwPos;
    private final Vec3 throwCurve;
    private final Vec3 behindPlayer;
    private final CloseShot closeShot;
    private final double scale;
    private final double slowdown;
    private final double gestureStart;
    private final Map<String, Double> shotTurns = new HashMap<>();

    private @Nullable Vec3 groundCameraPos;
    private @Nullable DynamaxPalette palette;

    MaxCatchScene(ClientLevel level, Entity player, MaxCatch.Play play, CatchTracks tracks) {
        this.level = level;
        this.play = play;
        this.tracks = tracks;
        ResourceLocation id = ResourceLocation.tryParse(play.ballId());
        PokeBall foundBall = id == null ? null : PokeBalls.getPokeBall(id);
        ball = foundBall == null ? PokeBalls.INSTANCE.getPOKE_BALL() : foundBall;
        int nextStart = MaxCatch.THROW_END;
        for (int i = 0; i < 3; i++) {
            shakeStarts[i] = nextStart;
            if (i < play.shakes()) nextStart += MaxCatch.SHAKE_FRAMES[i];
        }

        resultStart = nextStart;
        totalFrames = SCENE_START + MaxCatch.getSceneFrames(play.shakes(), play.isSuccess());

        Entity boss = level.getEntity(play.entityId());
        playerPos = player.position();
        if (boss != null) {
            palette = DynamaxPalette.fromEntity(boss);
            feet = boss.position();
            height = Math.max(3, SvRaidIntroClient.getDrawnHeight(boss));
            width = Math.max(1.5, SvRaidIntroClient.getDrawnWidth(boss));
        } else {
            Vec3 bossSpot = SvRaidDensClient.getBossPos();
            Vec3 ahead = player.getEyePosition().add(player.getLookAngle().scale(14));
            feet = bossSpot == null ? new Vec3(ahead.x, player.getY(), ahead.z) : bossSpot;
            height = 17;
            width = 8;
        }

        double heldRadius = BattleAnims.getBigBallRadius(player.getId());
        bigBallRadius = heldRadius > 0.01 ? heldRadius : 0.3;
        scale = bigBallRadius / SWORD_BALL_RADIUS;
        Vec3 toBoss = feet.subtract(playerPos).multiply(1, 0, 1);
        double bossDistance = toBoss.length();
        if (toBoss.lengthSqr() < 0.25) toBoss = player.getLookAngle().multiply(1, 0, 1);
        forward = toBoss.lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : toBoss.normalize();
        sideways = new Vec3(-forward.z, 0, forward.x);
        yaw = (float) Math.toDegrees(Math.atan2(-forward.x, forward.z));
        double hoverDistance = width * 0.5 + 0.55 * scale * DISTANCE_SCALES.get("cut2") + 1;
        hover = feet.subtract(forward.scale(Math.max(hoverDistance, Math.min(bossDistance - 2.5, bossDistance * 0.55))))
                .add(0, height * 0.6, 0);
        ground = feet.add(0, bigBallRadius, 0);
        MaxCatchClient.turnPlayer(mc, yaw);
        gestureStart = BattleAnims.startMaxCatch(player.getId(), play.entityId(), GESTURE_START_SECONDS, ball);
        throwPos = getHandPos(DynamaxGesture.RELEASE - 1e-3, mc.getTimer().getGameTimeDeltaPartialTick(false));

        Vec3 path = hover.subtract(throwPos);
        Vec3 motion = normaliseOr(path, forward).add(0, 0.25, 0).normalize().scale(18);
        double halfPath = Math.max(0.5, path.length() * 0.5);
        throwCurve = throwPos.add(motion.normalize().scale(halfPath));
        slowdown = computeSlowdown(motion.length() / (2 * halfPath));
        closeShot = findCloseShot();
        behindPlayer = findSpotBehindPlayer();
    }

    private static double computeSlowdown(double speed) {
        if (speed * FLIGHT_SECONDS <= 1.0001) return 0;
        double slowdown = speed;
        for (int i = 0; i < 80; i++) slowdown = speed * (1 - Math.exp(-slowdown * FLIGHT_SECONDS));
        return slowdown;
    }

    private CloseShot findCloseShot() {
        CloseShot firstShot = null;
        for (int side : new int[]{1, -1}) {
            Vec3 target = playerPos.add(sideways.scale(0.15 * side)).add(0, 1.45, 0);
            for (double[] spot : new double[][]{{2.0, 2.0, 2.6, 2.6}, {1.4, 2.4, 1.9, 3.0}}) {
                Vec3 end = playerPos.add(forward.scale(spot[0])).add(sideways.scale(side * spot[1])).add(0, 1.6, 0);
                Vec3 start = playerPos.add(forward.scale(spot[2])).add(sideways.scale(side * spot[3])).add(0, 1.6 + 0.05, 0);
                CloseShot shot = new CloseShot(start, end, target);
                if (MaxCatchClient.isViewClear(mc, start, target) && MaxCatchClient.isViewClear(mc, end, target)) return shot;
                if (firstShot == null) firstShot = shot;
            }
        }
        return firstShot;
    }

    private Vec3 findSpotBehindPlayer() {
        Vec3 firstPos = null;
        for (double sideOffset : new double[]{1.25, -1.25}) {
            for (double distanceScale : new double[]{1, 0.6}) {
                Vec3 pos = playerPos.add(forward.scale(-3.4 * distanceScale)).add(sideways.scale(sideOffset)).add(0, 2.3, 0);
                if (MaxCatchClient.isViewClear(mc, pos, playerPos.add(0, 1.2, 0))) return pos;
                if (firstPos == null) firstPos = pos;
            }
        }
        return firstPos;
    }

    DynamaxPalette getPalette() {
        if (palette == null) {
            Entity boss = level.getEntity(play.entityId());
            if (boss != null) palette = DynamaxPalette.fromEntity(boss);
        }
        if (palette == null) return DynamaxPalette.RED;
        return palette;
    }

    double getFrame() {
        if (hasEnded) return totalFrames - 0.5;
        return SCENE_START + (System.nanoTime() - startTime) / 1e9 * FPS;
    }

    boolean isOver(double frame) { return frame >= totalFrames; }

    int getPart(double frame) {
        if (frame < MaxCatch.THROW_END) return 0;
        for (int i = 0; i < Math.min(3, play.shakes()); i++) {
            if (frame < shakeStarts[i] + MaxCatch.SHAKE_FRAMES[i]) return i + 1;
        }
        return RESULT_PART;
    }

    double getPartFrame(double frame, int scenePart) {
        if (scenePart == 0) return frame;
        return frame - (scenePart == RESULT_PART ? resultStart : shakeStarts[scenePart - 1]);
    }

    static double easeSince(double frame, double start, double frames) {
        return ModelParts.smooth((frame - start) / frames);
    }

    static double getPokemonScale(double frame) {
        return Math.max(0.001, 1 - easeSince(frame, ABSORB_START, INTO_BALL - ABSORB_START));
    }

    Ball getBall(double frame) {
        int scenePart = getPart(frame);
        double partFrame = getPartFrame(frame, scenePart);
        double restYaw = getYaw(getGroundCameraPos().subtract(ground));
        if (scenePart == 0) return getThrownBall(frame, restYaw);

        if (scenePart != RESULT_PART) {
            double[] row = getRow(tracks.balls.get("shake" + scenePart), partFrame);
            return new Ball(ground.add(fromSwordAxes(row[0], row[1], row[2]).scale(scale)), bigBallRadius, restYaw + row[4], -row[3],
                    -row[5], true);
        }
        if (!play.isSuccess()) return new Ball(ground, bigBallRadius, restYaw, 0, 0, partFrame < 3);
        double[] row = getRow(tracks.balls.get("success"), partFrame);
        double radius = SMALL_BALL_RADIUS;
        if (partFrame < CAPTURE_CLICK) {
            radius = bigBallRadius + (SMALL_BALL_RADIUS - bigBallRadius) * easeSince(partFrame, SHRINK_START, CAPTURE_CLICK - SHRINK_START);
        }
        return new Ball(feet.add(0, radius, 0).add(fromSwordAxes(row[0], 0, row[2]).scale(scale)), radius, restYaw + row[4], -row[3],
                -row[5], true);
    }

    private Ball getThrownBall(double frame, double restYaw) {
        double forwardYaw = getYaw(forward);
        if (frame < BALL_RELEASE) {
            double gestureSeconds = (frame - SCENE_START) / FPS + GESTURE_START_SECONDS;
            double radius = Math.max(SMALL_BALL_RADIUS * 0.5,
                    bigBallRadius * DynamaxGesture.getBallRadius(gestureSeconds) / DynamaxGesture.BIG_BALL_RADIUS);
            return new Ball(getHandPos(Math.min(gestureSeconds, DynamaxGesture.RELEASE - 1e-3), 0), radius, forwardYaw, 0, 0,
                    Double.isNaN(gestureStart));
        }

        if (frame < BALL_ARRIVES) {
            double progress = getFlightProgress(frame);
            Vec3 pos = throwPos.scale((1 - progress) * (1 - progress)).add(throwCurve.scale(2 * (1 - progress) * progress))
                    .add(hover.scale(progress * progress));
            return new Ball(pos, bigBallRadius, forwardYaw, -1080 * progress, 0, true);
        }

        if (frame < BALL_FALLS) {
            return new Ball(hover.add(0, 0.04 * Math.sin((frame - BALL_ARRIVES) / FPS * 3), 0), bigBallRadius, forwardYaw, 0, 0, true);
        }

        if (frame < BALL_LANDS) {
            double progress = (frame - BALL_FALLS) / (BALL_LANDS - BALL_FALLS);
            Vec3 flat = lerp(hover, ground, ModelParts.smooth(progress));
            Vec3 pos = new Vec3(flat.x, hover.y + (ground.y - hover.y) * progress * progress, flat.z);
            double turn = ((restYaw - forwardYaw) % 360 + 540) % 360 - 180;
            return new Ball(pos, bigBallRadius, forwardYaw + turn * easeSince(frame, INTO_BALL, 40),
                    360 * ModelParts.smooth(progress), 0, true);
        }
        double hopProgress = Math.min(1, (frame - BALL_LANDS) / 12);
        return new Ball(ground.add(0, 0.12 * bigBallRadius * 4 * hopProgress * (1 - hopProgress), 0), bigBallRadius, restYaw, 0, 0, true);
    }

    private Vec3 getHandPos(double gestureSeconds, float partial) {
        Vec3 heldPos;
        if (mc.player == null || Double.isNaN(gestureStart)) heldPos = null;
        else heldPos = BattleAnims.getBigBallInWorld(mc.player.getId(), gestureStart + gestureSeconds, partial);
        if (heldPos != null) return heldPos;
        return playerPos.add(forward.scale(0.55)).add(0, 1.1, 0);
    }

    private double getFlightProgress(double frame) {
        double seconds = Math.max(0, Math.min(FLIGHT_SECONDS, (frame - BALL_RELEASE) / FPS));
        if (slowdown < 1e-4) return seconds / FLIGHT_SECONDS;
        return (1 - Math.exp(-slowdown * seconds)) / (1 - Math.exp(-slowdown * FLIGHT_SECONDS));
    }

    Cam getCamera(double frame, Ball ball) {
        int scenePart = getPart(frame);
        double partFrame = getPartFrame(frame, scenePart);
        if (scenePart == RESULT_PART) {
            if (play.isSuccess()) return getSwordShot("success", partFrame, ground);
            return getFailureShot(partFrame);
        }
        if (scenePart != 0) return getSwordShot("shake" + scenePart, partFrame, ground);

        if (frame < BEHIND_SHOT_START) {
            double progress = easeSince(frame, SCENE_START, Math.max(30, BALL_GROWN - SCENE_START));
            Vec3 cameraPos = lerp(closeShot.start, closeShot.end, progress);
            return new Cam(cameraPos, normaliseOr(closeShot.target.subtract(cameraPos), forward.scale(-1)), 54 - 4 * progress);
        }
        if (frame < MaxCatch.SECOND_SHOT_START) {
            Vec3 target = playerPos.add(forward.scale(6.5)).add(0, 1.9, 0);
            if (frame >= BALL_RELEASE) target = lerp(target, ball.pos, easeSince(frame, BALL_RELEASE, 14));
            return new Cam(behindPlayer, normaliseOr(target.subtract(behindPlayer), forward), 60);
        }

        if (frame < MaxCatch.THIRD_SHOT_START) return getSwordShot("cut2", frame - MaxCatch.SECOND_SHOT_START, hover);
        if (frame < MaxCatch.FOURTH_SHOT_START) return getFallingShot(frame, ball);
        Cam camera = getSwordShot("cut4", frame - MaxCatch.FOURTH_SHOT_START, ground);
        double settled = easeSince(frame, MaxCatch.FOURTH_SHOT_START, BALL_LANDS + 12 - MaxCatch.FOURTH_SHOT_START);
        if (settled >= 1) return camera;
        return new Cam(camera.pos,
                lerp(normaliseOr(ball.pos.subtract(camera.pos), camera.direction), camera.direction, settled).normalize(), camera.fov);
    }

    private Cam getFallingShot(double frame, Ball ball) {
        Cam camera = getSwordShot("cut3", frame - MaxCatch.THIRD_SHOT_START, hover);
        Vec3 pos = lerp(camera.pos, hover.add(camera.pos.subtract(hover).scale(0.5)),
                easeSince(frame, ABSORB_START, INTO_BALL + 20 - ABSORB_START));
        double followed = easeSince(frame, BALL_FALLS, 14);
        if (followed > 0) pos = keepAboveFloor(pos.add(ball.pos.subtract(hover).scale(followed)), MIN_CAMERA_HEIGHT + 0.4);
        Vec3 direction = normaliseOr(ball.pos.subtract(pos), camera.direction);
        return new Cam(pos, lerp(camera.direction, direction, easeSince(frame, INTO_BALL - 10, 25)).normalize(), camera.fov);
    }

    private Cam getFailureShot(double partFrame) {
        String key = play.shakes() == 0 ? "fail0" : "fail1";
        Cam camera = createShot(getRow(tracks.cameras.get(key), partFrame), ground,
                getShotTurn(key, ground, MaxRaidOpening.DISTANCE_SCALE, MaxRaidOpening.HEIGHT_SCALE), MaxRaidOpening.DISTANCE_SCALE,
                MaxRaidOpening.HEIGHT_SCALE);
        Vec3 pos = camera.pos;
        Vec3 target = ground.add(0, 1.2, 0);
        HitResult hit = null;
        if (mc.level != null) hit = MaxCatchClient.findBlockBetween(mc.level, target, pos);
        if (hit != null && hit.getType() != HitResult.Type.MISS) {
            pos = target.add(pos.subtract(target).normalize().scale(Math.max(3, hit.getLocation().distanceTo(target) - 0.6)));
        }
        return new Cam(pos, normaliseOr(ground.add(0, 2.5, 0).subtract(pos), forward), camera.fov);
    }

    private Cam getSwordShot(String key, double partFrame, Vec3 anchor) {
        double distanceScale = scale * DISTANCE_SCALES.getOrDefault(key, 1.25);
        return createShot(getRow(tracks.cameras.get(key), partFrame), anchor, getShotTurn(key, anchor, distanceScale, distanceScale),
                distanceScale, distanceScale);
    }

    private Cam createShot(double[] row, Vec3 anchor, double turn, double sideScale, double heightScale) {
        Vec3 pos = keepAboveFloor(anchor.add(rotate(fromSwordAxes(row[0] * sideScale, row[1] * heightScale, row[2] * sideScale), turn)),
                MIN_CAMERA_HEIGHT);
        Vec3 direction = rotate(fromSwordAxes(row[3], row[4], row[5]), turn);
        return new Cam(pos, direction.lengthSqr() < 1e-8 ? forward : direction.normalize(), row[7]);
    }

    Vec3 getGroundCameraPos() {
        if (groundCameraPos == null) groundCameraPos = getSwordShot("cut4", 0, ground).pos;
        return groundCameraPos;
    }

    private double getShotTurn(String key, Vec3 anchor, double sideScale, double heightScale) {
        return shotTurns.computeIfAbsent(key, missingKey -> findBestTurn(key, anchor, sideScale, heightScale));
    }

    private double findBestTurn(String key, Vec3 anchor, double sideScale, double heightScale) {
        CatchTracks.Track track = tracks.cameras.get(key);
        if (track == null || mc.level == null || mc.player == null) return 0;

        double bestTurn = 0;
        int fewestBlocked = Integer.MAX_VALUE;
        for (double turn : POSSIBLE_TURNS) {
            int blocked = 0;
            for (int i = 0; i < track.frames(); i += Math.max(1, track.frames() / 8)) {
                Cam camera = createShot(track.rows()[i], anchor, turn, sideScale, heightScale);
                if (!MaxCatchClient.isViewClear(mc, camera.pos, anchor) || key.equals("cut2") && isInsideGiant(camera.pos)
                        || isPlayerVisible(camera)) {
                    blocked++;
                }
            }
            if (blocked == 0) return turn;
            if (blocked < fewestBlocked) {
                fewestBlocked = blocked;
                bestTurn = turn;
            }
        }
        return bestTurn;
    }

    private boolean isInsideGiant(Vec3 pos) {
        return Math.hypot(pos.x - feet.x, pos.z - feet.z) < width * 0.5 + 0.5 && pos.y < feet.y + height;
    }

    private boolean isPlayerVisible(Cam camera) {
        for (double y : new double[]{0.1, 0.9, 1.8}) {
            for (double[] offset : new double[][]{{0, 0}, {0.35, 0.35}, {-0.35, -0.35}, {0.35, -0.35}, {-0.35, 0.35}}) {
                if (isInFrame(camera, mc.player.position().add(offset[0], y, offset[1]), 1.08)) return true;
            }
        }
        return false;
    }

    static boolean isInTheWay(PokemonEntity pokemon, Cam camera) {
        double height = Math.max(pokemon.getBbHeight(),
                Math.max(SvRaidIntroClient.getDrawnHeight(pokemon), MaxGlow.getTopHeight(pokemon, 0)));
        double width = Math.max(pokemon.getBbWidth(), SvRaidIntroClient.getDrawnWidth(pokemon));
        Vec3 feet = pokemon.position();
        AABB box = new AABB(feet.x - width / 2, feet.y, feet.z - width / 2, feet.x + width / 2, feet.y + height, feet.z + width / 2);
        if (box.inflate(0.3).contains(camera.pos)) return true;
        double minViewSize = 0.25 * 2 * Math.tan(Math.toRadians(camera.fov) / 2);
        if (Math.max(height, width) < 0.999 * minViewSize * Math.sqrt(box.distanceToSqr(camera.pos))) return false;
        for (int x = 0; x <= 6; x++) {
            for (int y = 0; y <= 8; y++) {
                for (int z = 0; z <= 6; z++) {
                    Vec3 point = new Vec3(box.minX + box.getXsize() * x / 6, box.minY + box.getYsize() * y / 8,
                            box.minZ + box.getZsize() * z / 6);
                    double distance = point.distanceTo(camera.pos);
                    if (distance > 0.1 && Math.max(height, width) / distance >= minViewSize && isInFrame(camera, point, 1)) return true;
                }
            }
        }
        return false;
    }

    private static boolean isInFrame(Cam camera, Vec3 point, double margin) {
        Vec3 forward = camera.direction.normalize();
        Vec3 right = normaliseOr(forward.cross(new Vec3(0, 1, 0)), new Vec3(1, 0, 0));
        Vec3 up = right.cross(forward).normalize();
        double halfHeight = Math.tan(Math.toRadians(camera.fov) / 2) * margin;
        Vec3 toPoint = point.subtract(camera.pos);
        double ahead = toPoint.dot(forward);
        if (ahead <= 0.05 || toPoint.length() > 96) return false;
        return Math.abs(toPoint.dot(right)) / ahead < halfHeight * MaxCatchClient.getAspectRatio()
                && Math.abs(toPoint.dot(up)) / ahead < halfHeight;
    }

    private static double[] getRow(@Nullable CatchTracks.Track track, double frame) {
        if (track == null) return DEFAULT_ROW;
        return track.getRow(frame);
    }

    // Turns a spot from Sword's den into one in ours. In Sword -z goes from the player to the boss
    private Vec3 fromSwordAxes(double x, double y, double z) {
        return sideways.scale(x).add(0, y, 0).add(forward.scale(-z));
    }

    private Vec3 keepAboveFloor(Vec3 pos, double floor) {
        if (pos.y < feet.y + floor) return new Vec3(pos.x, feet.y + floor, pos.z);
        return pos;
    }

    private static double getYaw(Vec3 direction) {
        return Math.toDegrees(Math.atan2(-direction.x, -direction.z));
    }

    private static Vec3 normaliseOr(Vec3 vector, Vec3 fallback) {
        return vector.lengthSqr() < 1e-6 ? fallback : vector.normalize();
    }

    private static Vec3 lerp(Vec3 from, Vec3 to, double progress) {
        return from.add(to.subtract(from).scale(progress));
    }

    private static Vec3 rotate(Vec3 vector, double degrees) {
        double cos = Math.cos(Math.toRadians(degrees)), sin = Math.sin(Math.toRadians(degrees));
        return new Vec3(vector.x * cos - vector.z * sin, vector.y, vector.x * sin + vector.z * cos);
    }
}
