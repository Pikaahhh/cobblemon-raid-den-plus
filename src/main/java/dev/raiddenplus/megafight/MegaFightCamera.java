package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

public final class MegaFightCamera {
    public static final float ZOOM = 0.75f;
    public static final float HEIGHT = 0.35f;
    public static final float SHOULDER = 0.3f;

    public static final float LOCKED_ZOOM = 0.68f;
    public static final float LOCKED_HEIGHT = 0.2f;
    public static final float LOCKED_SHOULDER = 0.85f;

    public static final float LOOK_OVER_UP = 4;
    public static final float LOOK_OVER_BACK = 4;
    static final double PULL_MARGIN = 0.35;
    static final double MIN_PULL_DISTANCE = 1.1;
    private static final float SHAKE_MS = 260;
    private static final float SHAKE_SPEED = 0.09f;

    static boolean active;
    static boolean running;
    static int rollLockTicks;
    static int megaLockTicks;
    private static Vec3 smoothedEye;
    private static long lastEyeUpdate;
    private static long lastLockUpdate;
    private static long lastLookOverUpdate;
    private static long lastPullUpdate;
    private static long shakeAt;
    private static long bossHiddenSince;
    private static float lockAmount;
    private static float shakeStrength;
    private static float lookOverAmount;
    private static float lookOverTarget;
    private static float yawBeforeMouse, pitchBeforeMouse;
    private static double pulledBlocks;

    private MegaFightCamera() {}

    public static boolean isActive() { return active; }

    public static boolean isMovementLocked() {
        LocalPlayer player = Minecraft.getInstance().player;
        return active && (rollLockTicks > 0 || megaLockTicks > 0 || MegaFightRoll.isGettingUp(player) || MegaFightRoll.isDown(player));
    }

    public static float getWalkSpeed() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (active && !running && player != null && !player.isSprinting() && !player.isShiftKeyDown() && !player.isSpectator()) {
            return 0.53f;
        }
        return 1;
    }

    private static float millisSince(long now, long last) {
        if (last == 0) return 16;
        return Math.min(100, now - last);
    }

    private static float getPartial() {
        return Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true);
    }

    public static Vec3 getSmoothEye(Vec3 eye) {
        long now = Util.getMillis();
        if (smoothedEye == null || smoothedEye.distanceToSqr(eye) > 16) smoothedEye = eye;
        else smoothedEye = smoothedEye.lerp(eye, 1 - Math.exp(-Math.min(100, now - lastEyeUpdate) / 70f));
        lastEyeUpdate = now;
        return smoothedEye;
    }

    public static float getLockAmount() {
        long now = Util.getMillis();
        lockAmount += ((MegaFightClient.lockOn ? 1 : 0) - lockAmount) * (1 - (float) Math.exp(-millisSince(now, lastLockUpdate) / 400));
        lastLockUpdate = now;
        return lockAmount;
    }

    public static float getLookOverAmount(Vec3 camera, Vec3 cameraAbove) {
        long now = Util.getMillis();
        PokemonEntity boss = MegaFightClient.getBoss();
        double hiddenAmount;
        if (boss == null || !MegaFightClient.lockOn) hiddenAmount = 0;
        else hiddenAmount = PartnerSizesClient.getHiddenAmount(camera, boss, getPartial());
        double shareRevealed;
        if (hiddenAmount < 0.3) shareRevealed = 0;
        else shareRevealed = hiddenAmount - PartnerSizesClient.getHiddenAmount(cameraAbove, boss, getPartial());
        if (shareRevealed < 0.15) bossHiddenSince = now;
        float wantedAmount = 0;
        if (now - bossHiddenSince >= 300) wantedAmount = (float) Math.min(1, shareRevealed / 0.4);
        float smoothing = 1 - (float) Math.exp(-2 * millisSince(now, lastLookOverUpdate) / 900);
        lastLookOverUpdate = now;
        lookOverTarget += (wantedAmount - lookOverTarget) * smoothing;
        lookOverAmount += (lookOverTarget - lookOverAmount) * smoothing;
        return lookOverAmount < 0.002f ? 0 : lookOverAmount;
    }

    public static float getClearDistance(Vec3 from, Vec3 lookDirection, float distance) {
        long now = Util.getMillis();
        double wantedPull = distance - PartnerSizesClient.getCameraRoom(from, lookDirection.scale(-1), distance, getPartial());
        pulledBlocks += (wantedPull - pulledBlocks) * (1
                - Math.exp(-millisSince(now, lastPullUpdate) / (wantedPull > pulledBlocks ? 180f : 500f)));
        lastPullUpdate = now;
        if (pulledBlocks < 0.01) return distance;
        return (float) Math.max(Math.min(distance, MIN_PULL_DISTANCE), distance - pulledBlocks);
    }

    public static float getExtraPitch(Vec3 oldCamera, Vec3 newCamera) {
        PokemonEntity boss = MegaFightClient.getBoss();
        if (boss == null) return 0;
        Vec3 aimPoint = boss.getPosition(getPartial()).add(0, boss.getBbHeight() * MegaFightClient.LOCK_HEIGHT, 0);
        return (float) ((pitchTo(oldCamera, aimPoint) - pitchTo(newCamera, aimPoint)) * Mth.RAD_TO_DEG);
    }

    private static double pitchTo(Vec3 from, Vec3 target) {
        return Math.atan2(target.y - from.y, Math.max(0.5, Math.hypot(target.x - from.x, target.z - from.z)));
    }

    public static Vec3 getShake() { return getHitShake().add(MegaEvolveFx.getCameraShake()); }

    private static Vec3 getHitShake() {
        long age = Util.getMillis() - shakeAt;
        if (age >= SHAKE_MS) shakeStrength = 0;
        if (shakeStrength <= 0) return Vec3.ZERO;
        float fade = 1 - age / SHAKE_MS;
        float size = shakeStrength * fade * fade;
        return new Vec3(Mth.sin(age * SHAKE_SPEED) * size, Mth.sin(age * SHAKE_SPEED * 1.37f + 1.1f) * size * 0.7f,
                Mth.cos(age * SHAKE_SPEED * 0.83f) * size);
    }

    static void startShake(float strength) {
        float newStrength = Mth.clamp(strength, 0, 1) * 0.18f;
        if (newStrength < getHitShake().length()) return;
        shakeStrength = newStrength;
        shakeAt = Util.getMillis();
    }

    static void reset() {
        smoothedEye = null;
        rollLockTicks = megaLockTicks = 0;
        lockAmount = shakeStrength = lookOverAmount = lookOverTarget = 0;
        lastLookOverUpdate = lastPullUpdate = 0;
        pulledBlocks = 0;
        bossHiddenSince = Util.getMillis();
    }

    public static boolean scroll(double amount) {
        return MegaFightClient.isActive() && MegaFightClient.scroll(amount);
    }

    public static void beforeMouse() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (!active || player == null) return;
        yawBeforeMouse = player.getYRot();
        pitchBeforeMouse = player.getXRot();
    }

    public static void afterMouse() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (active && player != null) MegaFightClient.turnCamera(player.getYRot() - yawBeforeMouse, player.getXRot() - pitchBeforeMouse);
    }
}
