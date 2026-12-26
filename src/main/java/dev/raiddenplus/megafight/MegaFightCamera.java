package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** What the Mega fight's client mixins read. */
public final class MegaFightCamera {
    public static final float ZOOM = 0.75f;
    public static final float RAISE = 0.35f;
    public static final float SHOULDER = 0.3f;
    public static final float AIM_ZOOM = 0.68f;
    public static final float AIM_RAISE = 0.2f;
    public static final float AIM_SHOULDER = 0.85f;
    public static final float AIM_EASE = 400;
    static final float FOLLOW_MS = 70;
    static final float SNAP = 4;
    static final float SHAKE_MAX = 0.18f;
    static final float SHAKE_MS = 260;
    static final float SHAKE_SPEED = 0.09f;
    static final double HIDDEN_FROM = 0.3;
    static final double SHOWS_LEAST = 0.15;
    static final double SHOWS_WHOLE = 0.4;
    static final long HIDDEN_WAIT = 300;
    public static final float CLEAR_UP = 4;
    public static final float CLEAR_BACK = 4;
    static final float CLEAR_EASE = 900;
    static final double PULL_OFF = 0.35;
    static final double PULL_LEAST = 1.1;
    static final float PULL_IN = 180;
    static final float PULL_OUT = 500;
    static boolean on;
    static int rollLock;
    static int megaStill;
    private static Vec3 smoothed;
    private static long lastMs, aimMs, shakeAt;
    private static float aim, shake, clear, clearTo;
    private static long clearMs, hiddenSince, pullMs;
    private static double pulled;
    private static float mouseYaw, mousePitch;

    private MegaFightCamera() {
    }

    public static boolean on() {
        return on;
    }

    public static boolean rollLocked() {
        return on && (rollLock > 0 || megaStill > 0 || MegaFightRoll.gettingUp(Minecraft.getInstance().player)
                || MegaFightRoll.isDown(Minecraft.getInstance().player));
    }

    static boolean running;
    private static final float WALK = 0.53f;

    public static float walks() {
        LocalPlayer p = Minecraft.getInstance().player;
        return on && !running && p != null && !p.isSprinting() && !p.isShiftKeyDown() && !p.isSpectator() ? WALK : 1;
    }

    public static Vec3 follow(Vec3 eye) {
        long now = Util.getMillis();
        if (smoothed == null || smoothed.distanceToSqr(eye) > SNAP * SNAP) {
            smoothed = eye;
        } else {
            float elapsed = Math.min(100, now - lastMs);
            smoothed = smoothed.lerp(eye, 1 - Math.exp(-elapsed / FOLLOW_MS));
        }
        lastMs = now;
        return smoothed;
    }

    public static float aim() {
        long now = Util.getMillis();
        float elapsed = aimMs == 0 ? 16 : Math.min(100, now - aimMs);
        aimMs = now;
        float want = MegaFightClient.lockOn ? 1 : 0;
        aim += (want - aim) * (1 - (float) Math.exp(-elapsed / AIM_EASE));
        return aim;
    }

    public static float clear(Vec3 camera, Vec3 over) {
        long now = Util.getMillis();
        float elapsed = clearMs == 0 ? 16 : Math.min(100, now - clearMs);
        clearMs = now;
        PokemonEntity boss = MegaFightClient.boss();
        float partial = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true);
        double hidden = boss == null || !MegaFightClient.lockOn ? 0 : PartnerSizesClient.hidden(camera, boss, partial);
        double shows = hidden < HIDDEN_FROM ? 0 : hidden - PartnerSizesClient.hidden(over, boss, partial);
        if (shows < SHOWS_LEAST) hiddenSince = now;
        float want = now - hiddenSince < HIDDEN_WAIT ? 0 : (float) Math.min(1, shows / SHOWS_WHOLE);
        float k = 1 - (float) Math.exp(-2 * elapsed / CLEAR_EASE);
        clearTo += (want - clearTo) * k;
        clear += (clearTo - clear) * k;
        return clear < 0.002f ? 0 : clear;
    }

    public static float pull(Vec3 from, Vec3 look, float back) {
        long now = Util.getMillis();
        float elapsed = pullMs == 0 ? 16 : Math.min(100, now - pullMs);
        pullMs = now;
        double want = back
                - PartnerSizesClient.room(from, look.scale(-1), back, Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true));
        pulled += (want - pulled) * (1 - Math.exp(-elapsed / (want > pulled ? PULL_IN : PULL_OUT)));
        return pulled < 0.01 ? back : (float) Math.max(Math.min(back, PULL_LEAST), back - pulled);
    }

    public static float tilt(Vec3 from, Vec3 to) {
        PokemonEntity boss = MegaFightClient.boss();
        if (boss == null) return 0;
        Vec3 at = boss.getPosition(Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true))
                .add(0, boss.getBbHeight() * MegaFightClient.LOCK_HEIGHT, 0);
        return (float) ((up(from, at) - up(to, at)) * Mth.RAD_TO_DEG);
    }

    private static double up(Vec3 from, Vec3 at) {
        return Math.atan2(at.y - from.y, Math.max(0.5, Math.hypot(at.x - from.x, at.z - from.z)));
    }

    public static Vec3 shake() {
        return kicked().add(MegaEvolveFx.shake());
    }

    private static Vec3 kicked() {
        if (shake <= 0) return Vec3.ZERO;
        long age = Util.getMillis() - shakeAt;
        if (age >= SHAKE_MS) {
            shake = 0;
            return Vec3.ZERO;
        }
        float fade = 1 - age / SHAKE_MS;
        float k = shake * fade * fade;
        return new Vec3(Mth.sin(age * SHAKE_SPEED) * k, Mth.sin(age * SHAKE_SPEED * 1.37f + 1.1f) * k * 0.7f,
                Mth.cos(age * SHAKE_SPEED * 0.83f) * k);
    }

    static void kick(float strength) {
        float k = Mth.clamp(strength, 0, 1) * SHAKE_MAX;
        if (k < kicked().length()) return;
        shake = k;
        shakeAt = Util.getMillis();
    }

    static void reset() {
        smoothed = null;
        rollLock = 0;
        megaStill = 0;
        aim = 0;
        shake = 0;
        clear = clearTo = 0;
        clearMs = pullMs = 0;
        pulled = 0;
        hiddenSince = Util.getMillis();
    }

    public static boolean scroll(double amount) {
        return MegaFightClient.active() && MegaFightClient.scroll(amount);
    }

    public static void beforeMouse() {
        Player p = Minecraft.getInstance().player;
        if (!on || p == null) return;
        mouseYaw = p.getYRot();
        mousePitch = p.getXRot();
    }

    public static void afterMouse() {
        Player p = Minecraft.getInstance().player;
        if (!on || p == null) return;
        MegaFightClient.turnCamera(p.getYRot() - mouseYaw, p.getXRot() - mousePitch);
    }
}
