package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.pokeball.PokeBalls;
import com.cobblemon.mod.common.entity.pokeball.EmptyPokeBallEntity;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokeball.PokeBall;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.arena.ArenaFx;
import dev.raiddenplus.arena.MaxCatchFx;
import dev.raiddenplus.arena.ShowSounds;
import dev.raiddenplus.arena.TransformStreaks;
import dev.raiddenplus.battleanim.BattleAnims;
import dev.raiddenplus.battleanim.BattleBall;
import dev.raiddenplus.battleanim.Motion;
import dev.raiddenplus.battleanim.SendOutFx;
import dev.raiddenplus.battleanim.gestures.DynamaxGesture;
import dev.raiddenplus.mega.DynamaxPalette;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Client half of the Max Raid capture scene. */
public final class MaxCatchClient {
    private static final double FPS = 60;
    private static final double SWORD_BALL = 0.1545;
    private static final double SMALL = 0.16;
    private static final Map<String, Double> BACK = Map.of("cut2", 1.6, "cut3", 2.2, "cut4", 1.25, "shake1", 1.25, "shake2", 1.25, "shake3",
            1.25, "success", 1.25);
    private static final double FLOOR = 0.15;
    private static final double HOVER = 0.6;
    private static final double[] TURNS = {0, 20, -20, 40, -40, 65, -65, 90, -90, 120, -120, 150, -150, 180};
    static final int START = MaxCatch.START;
    static final int RELEASE = MaxCatch.RELEASE;
    static final int OPEN = 424;
    static final int ARRIVE = 432;
    static final int SUCK = 460;
    static final int SHINE = 524;
    static final int ABSORB = 568;
    static final int INTO_BALL = 644;
    static final int FALL = 650;
    static final int LAND = 705;
    private static final double SKIP = DynamaxGesture.GRIP_ON;
    private static final double G_GROW = START + (DynamaxGesture.GROW_FROM - SKIP) * FPS;
    private static final double G_GROWN = START + (DynamaxGesture.GROW_TO - SKIP) * FPS;
    private static final double G_WIND = START + (DynamaxGesture.WIND_FROM - SKIP) * FPS;
    private static final double G_CUT = START + (DynamaxGesture.WIND_FROM - 0.1 - SKIP) * FPS;
    private static final PokeBall LOOK = PokeBalls.INSTANCE.getPREMIER_BALL();
    private static final double FLIGHT_T = (ARRIVE - RELEASE) / FPS;
    private static final double THROW_SPEED = 18;
    private static final double THROW_UP = 0.25;
    private static final int[][] NAGE_SOUNDS = {{442, 5}, {452, 6}, {465, 7}, {560, 8}, {708, 9}};
    private static final int[] SHAKE_SOUNDS = {14, 13, 16};
    private static final int FAILURE_SOUND = 4;
    static final int S_SOUND = 25;
    static final int S_CLICK = S_SOUND + 107;
    static final int S_SHRINK_FROM = S_CLICK - 32;
    static final int S_SHRINK_TO = S_CLICK;

    private record Fx(double at, String id) {
    }

    private static final Fx[] CAPTURE = {new Fx(0.0417, "capturesparks"), new Fx(0.0417, "capturestar"), new Fx(0.125, "afterspark")};
    private static final Fx[] CAPTURE_ANCIENT = {new Fx(0.0417, "hisuisendspark"), new Fx(0.0833, "hisuipuff"), new Fx(0.125, "hisuitrail"),
            new Fx(0.4583, "hisuispark"), new Fx(0.4583, "hisuicapturestar"), new Fx(0.5, "hisuiafterspark")};
    private static final double CAPTURE_SOUND = 0.034;
    private static final int RED = 0xFF2A60;
    private static final int PINK = 0xFF8CC8;
    private static final double FRONT_YAW = 0;
    private static final double HOLD = 8;

    private record Ball(Vec3 at, double r, double yaw, double pitch, double roll, boolean shown) {
    }

    private record Cam(Vec3 at, Vec3 way, double lens) {
    }

    private static final class Run {
        final MaxCatch.Play p;
        final long start = System.nanoTime();
        final PokeBall ball;
        final int total, resultAt;
        final int[] shakeAt = new int[3];
        final @Nullable ClientLevel level = Minecraft.getInstance().level;
        Vec3 feet = Vec3.ZERO;
        Vec3 player = Vec3.ZERO;
        Vec3 fwd = new Vec3(0, 0, 1);
        Vec3 side = new Vec3(-1, 0, 0);
        double height = 17;
        double width = 8;
        double dist = 12;
        @Nullable
        DynamaxPalette palette;
        double big = 0.3;
        double k = big / SWORD_BALL;
        Vec3 from = Vec3.ZERO;
        Vec3 ctrl = Vec3.ZERO;
        Vec3 hover = Vec3.ZERO;
        Vec3 ground = Vec3.ZERO;
        Vec3 motion = Vec3.ZERO;
        double decay;
        float yaw;
        Vec3 closeFrom = Vec3.ZERO;
        Vec3 closeTo = Vec3.ZERO;
        Vec3 closeAt = Vec3.ZERO;
        Vec3 behind = Vec3.ZERO;
        Vec3 behindAt = Vec3.ZERO;
        double gestureAt = Double.NaN;
        boolean ancient;
        final Map<String, Double> turns = new HashMap<>();
        @Nullable
        Cam lastCam;
        final Set<Integer> hidden = new HashSet<>();
        @Nullable
        Vec3 groundCam;
        final Set<Integer> heard = new HashSet<>();
        boolean ended;
        long endedAt;
        double lens = 40;

        Run(MaxCatch.Play p) {
            this.p = p;
            PokeBall b = null;
            ResourceLocation id = ResourceLocation.tryParse(p.ball());
            if (id != null) b = PokeBalls.getPokeBall(id);
            ball = b != null ? b : PokeBalls.INSTANCE.getPOKE_BALL();
            int at = MaxCatch.NAGE_END;
            for (int i = 0; i < 3; i++) {
                shakeAt[i] = at;
                if (i < p.shakes()) at += MaxCatch.SHAKE[i];
            }
            resultAt = at;
            total = START + MaxCatch.frames(p.shakes(), p.success());
        }

        double frame() {
            double f = START + (System.nanoTime() - start) / 1e9 * FPS;
            return ended ? total - 0.5 : f;
        }
    }

    private static @Nullable Run run;
    private static @Nullable Map<String, CatchTracks.Track> shots, balls;
    private static boolean drawFailed;

    private MaxCatchClient() {
    }

    static void init() {
        ClientPlayNetworking.registerGlobalReceiver(MaxCatch.Play.TYPE, (payload, context) -> start(payload));
        ClientTickEvents.END_CLIENT_TICK.register(MaxCatchClient::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            finish("disconnected");
            MaxCatchRocks.clear("disconnected");
        });
        WorldRenderEvents.AFTER_ENTITIES.register(ArenaFx::submitMaxCatch);
        ClientTickEvents.END_CLIENT_TICK.register(MaxCatchRocks::tick);
        WorldRenderEvents.AFTER_ENTITIES.register(MaxCatchRocks::submit);
    }

    private static void load() {
        if (shots != null) return;
        Map<String, CatchTracks.Track> cams = new HashMap<>();
        Map<String, CatchTracks.Track> bs = new HashMap<>();
        try (InputStreamReader in = new InputStreamReader(
                Minecraft.getInstance().getResourceManager().open(RaidDenPlus.id("max_raid/catch_cameras.json")), StandardCharsets.UTF_8)) {
            CatchTracks tracks = CatchTracks.read(in);
            cams.putAll(tracks.cameras);
            bs.putAll(tracks.balls);
            RaidDenPlus.LOGGER.debug("Loaded {} capture cameras and {} ball tracks", cams.size(), bs.size());
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.error("Couldn't read the Max capture cameras", e);
        }
        shots = cams;
        balls = bs;
    }

    private static double[] row(@Nullable CatchTracks.Track s, double f) {
        return s == null ? new double[]{0, 0, 3, 0, 0, -1, 0, 40} : s.at(f);
    }

    private static void start(MaxCatch.Play p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        load();
        if (run != null) finish("a new capture");
        MaxCatchRocks.clear("a new capture");
        Run r = new Run(p);
        Entity e = mc.level.getEntity(p.entity());
        Vec3 eye = mc.player.getEyePosition();
        Vec3 look = mc.player.getLookAngle();
        if (e != null) {
            r.palette = DynamaxPalette.of(e);
            r.feet = e.position();
            r.height = Math.max(3, SvRaidIntroClient.drawnHeight(e));
            r.width = Math.max(1.5, SvRaidIntroClient.drawnWidth(e));
        } else {
            Vec3 spot = SvRaidDensClient.bossSpot();
            r.feet = spot != null ? spot : new Vec3(eye.x + look.x * 14, mc.player.getY(), eye.z + look.z * 14);
        }
        r.player = mc.player.position();
        double big = BattleAnims.bigBallRadius(mc.player.getId());
        if (big > 0.01) {
            r.big = big;
            r.k = big / SWORD_BALL;
        }
        Vec3 flat = r.feet.subtract(r.player).multiply(1, 0, 1);
        r.dist = flat.length();
        if (flat.lengthSqr() < 0.25) flat = look.multiply(1, 0, 1);
        if (flat.lengthSqr() < 1e-6) flat = new Vec3(0, 0, 1);
        r.fwd = flat.normalize();
        r.side = new Vec3(-r.fwd.z, 0, r.fwd.x);
        r.yaw = (float) Math.toDegrees(Math.atan2(-r.fwd.x, r.fwd.z));
        r.ancient = r.ball.getName().getPath().startsWith("ancient");
        double near = r.width * 0.5 + 0.55 * r.k * BACK.get("cut2") + 1;
        double out = Math.max(near, Math.min(r.dist - 2.5, r.dist * 0.55));
        r.hover = r.feet.subtract(r.fwd.scale(out)).add(0, r.height * HOVER, 0);
        r.ground = r.feet.add(0, r.big, 0);
        face(mc, r.yaw);
        r.gestureAt = BattleAnims.maxCatch(mc.player.getId(), p.entity(), SKIP, r.ball);
        float partial = mc.getTimer().getGameTimeDeltaPartialTick(false);
        Vec3 held = Double.isNaN(r.gestureAt) ? null
                : BattleAnims.bigBallInWorld(mc.player.getId(), r.gestureAt + DynamaxGesture.RELEASE - 1e-3, partial);
        r.from = held != null ? held : inFront(r);
        Vec3 toHover = r.hover.subtract(r.from);
        r.motion = (toHover.lengthSqr() < 1e-6 ? r.fwd : toHover.normalize()).add(0, THROW_UP, 0).normalize().scale(THROW_SPEED);
        flightSetUp(r);
        String shot = pickShots(mc, r);
        run = r;
        ThirdPerson.hold(mc);
        RaidDenPlus.LOGGER.debug(
                "Max catch starts{}: {} (entity {}), {}, {} shake(s), {}{}; giant at ({}){} {} high, {} wide, player {} blocks away; "
                        + "ball leaves the hand at ({}) at {} blocks/s, reaches ({}, {} out) in {} s, decay {}; "
                        + "ground ({}); {} frames ({} s) from frame {}",
                p.preview() ? " (preview)" : "", e == null ? "NOT on this client" : e.getName().getString(), p.entity(), r.ball.getName(),
                p.shakes(), p.success() ? "caught" : "breaks free", p.critical() ? " (critical)" : "", fmt(r.feet),
                e == null ? " (guessed)" : "", f1(r.height), f1(r.width), f1(r.dist), fmt(r.from), f1(r.motion.length()), fmt(r.hover),
                f1(out), f1(FLIGHT_T), f1(r.decay), fmt(r.ground), r.total - START, f1((r.total - START) / FPS), START);
        RaidDenPlus.LOGGER.debug(
                "Max catch throw: Dynamax gesture{} with {} "
                        + "(from {} s), grows {} to {} s, throw from {} s, release at {} s (server ball from ({})); "
                        + "shrinks back to {} on success; close shot {}, behind shot at ({})",
                Double.isNaN(r.gestureAt) ? " COULD NOT START (not a body it poses): the ball drawn before the chest instead" : "",
                r.ball.getName(), f1(SKIP), f1((G_GROW - START) / FPS), f1((G_GROWN - START) / FPS), f1((G_WIND - START) / FPS),
                f1((RELEASE - START) / FPS), fmt(p.from()), r.ball.getName(), shot, fmt(r.behind));
    }

    static void face(Minecraft mc, float yaw) {
        if (mc.player == null) return;
        mc.player.setYRot(yaw);
        mc.player.yRotO = yaw;
        mc.player.setYHeadRot(yaw);
        mc.player.yHeadRotO = yaw;
        mc.player.setYBodyRot(yaw);
        mc.player.yBodyRotO = yaw;
    }

    private static final double[][] D_CLOSE = {{2.0, 2.0, 2.6, 2.6}, {1.4, 2.4, 1.9, 3.0}};
    private static final double D_CLOSE_Y = 1.6;
    private static final double D_CLOSE_AT = 1.45;
    private static final double D_CLOSE_FOV = 54;
    private static final double D_CLOSE_FOV_IN = 50;
    private static final double[] D_BEHIND = {3.4, 1.25, 2.3, 6.5, 1.9, 60};

    private static String pickShots(Minecraft mc, Run r) {
        String why = "the best there is: blocks in the way";
        boolean found = false;
        for (double sgn : new double[]{1, -1}) {
            Vec3 at = r.player.add(r.side.scale(0.15 * sgn)).add(0, D_CLOSE_AT, 0);
            for (double[] c : D_CLOSE) {
                Vec3 to = r.player.add(r.fwd.scale(c[0])).add(r.side.scale(sgn * c[1])).add(0, D_CLOSE_Y, 0);
                Vec3 from = r.player.add(r.fwd.scale(c[2])).add(r.side.scale(sgn * c[3])).add(0, D_CLOSE_Y + 0.05, 0);
                if (!found && (r.closeFrom == Vec3.ZERO || clear(mc, from, at) && clear(mc, to, at))) {
                    r.closeFrom = from;
                    r.closeTo = to;
                    r.closeAt = at;
                    if (clear(mc, from, at) && clear(mc, to, at)) {
                        found = true;
                        why = "on their " + (sgn > 0 ? "right" : "left") + " from (" + fmt(from) + ") to (" + fmt(to) + ")";
                    }
                }
            }
        }
        Vec3 chest = r.player.add(0, 1.2, 0);
        r.behind = Vec3.ZERO;
        for (double[] b : new double[][]{{1, 1}, {0.6, 1}, {1, -1}, {0.6, -1}}) {
            Vec3 cam = r.player.add(r.fwd.scale(-D_BEHIND[0] * b[0])).add(r.side.scale(D_BEHIND[1] * b[1])).add(0, D_BEHIND[2], 0);
            if (r.behind == Vec3.ZERO) r.behind = cam;
            if (clear(mc, cam, chest)) {
                r.behind = cam;
                break;
            }
        }
        r.behindAt = r.player.add(r.fwd.scale(D_BEHIND[3])).add(0, D_BEHIND[4], 0);
        return why;
    }

    private static Vec3 inFront(Run r) {
        return r.player.add(r.fwd.scale(0.55)).add(0, 1.1, 0);
    }

    static boolean clear(Minecraft mc, Vec3 cam, Vec3 to) {
        if (mc.level == null) return true;
        BlockPos bp = BlockPos.containing(cam);
        if (!mc.level.getBlockState(bp).getCollisionShape(mc.level, bp).isEmpty()) return false;
        return mc.level.clip(new ClipContext(cam, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty()))
                .getType() == HitResult.Type.MISS;
    }

    public static boolean hidesHands(int entity) {
        Run r = run;
        if (r == null) return false;
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && entity == mc.player.getId() && r.frame() < MaxCatch.CUT2;
    }

    private static void flightSetUp(Run r) {
        Vec3 way = r.hover.subtract(r.from);
        double far = way.length();
        double d = Math.max(0.5, far * 0.5);
        Vec3 dir = r.motion.lengthSqr() > 1e-6 ? r.motion.normalize() : far > 1e-6 ? way.normalize() : r.fwd;
        r.ctrl = r.from.add(dir.scale(d));
        double c = r.motion.length() / (2 * d);
        double k = 0;
        if (c * FLIGHT_T > 1.0001) {
            k = c;
            for (int i = 0; i < 80; i++) {
                k = c * (1 - Math.exp(-k * FLIGHT_T));
            }
        }
        r.decay = k;
    }

    private static double flightU(Run r, double f) {
        double t = Math.max(0, Math.min(FLIGHT_T, (f - RELEASE) / FPS));
        if (r.decay < 1e-4) return t / FLIGHT_T;
        return (1 - Math.exp(-r.decay * t)) / (1 - Math.exp(-r.decay * FLIGHT_T));
    }

    private static Vec3 flight(Run r, double f) {
        double u = flightU(r, f);
        double a = 1 - u;
        return r.from.scale(a * a).add(r.ctrl.scale(2 * a * u)).add(r.hover.scale(u * u));
    }

    static void rewards() {
        Run r = run;
        if (r != null && !r.p.preview()) finish("the rewards are up");
    }

    private static void finish(String why) {
        Run r = run;
        run = null;
        ThirdPerson.release(Minecraft.getInstance());
        if (r != null) {
            RaidDenPlus.LOGGER.debug("Max catch over ({}) at frame {}", why, (int) r.frame());
        }
    }

    public static boolean playing() {
        return run != null;
    }

    private static void tick(Minecraft mc) {
        Run r = run;
        if (r == null) return;
        if (mc.level == null || mc.player == null || mc.level != r.level) {
            finish("another level");
            return;
        }
        ThirdPerson.hold(mc);
        double f = r.frame();
        if (f < MaxCatch.CUT2) face(mc, r.yaw);
        sounds(r, f);
        MaxCatchRocks.update(f, LAND, r.ground, r.feet.y, groundCam(r).subtract(r.ground), r.big);
        if (!r.ended && f >= r.total) {
            if (r.p.preview()) {
                finish("played to its end");
                return;
            }
            r.ended = true;
            r.endedAt = System.nanoTime();
            RaidDenPlus.LOGGER.debug("Max catch finished at frame {}; holding the last shot for the rewards", r.total);
        }
        if (r.ended && (System.nanoTime() - r.endedAt) / 1e9 > HOLD) finish("no rewards came in " + (int) HOLD + " s");
    }

    private static int part(Run r, double f) {
        if (f < MaxCatch.NAGE_END) return 0;
        for (int i = 0; i < r.p.shakes(); i++) {
            if (f < r.shakeAt[i] + MaxCatch.SHAKE[i]) return i + 1;
        }
        return 4;
    }

    private static double local(Run r, double f, int part) {
        return part == 0 ? f : part == 4 ? f - r.resultAt : f - r.shakeAt[part - 1];
    }

    private static void sounds(Run r, double f) {
        int part = part(r, f);
        double lf = local(r, f, part);
        if (part == 0) {
            List<Map.Entry<String, double[]>> dyn = ShowSounds.dynamaxGestureSounds();
            for (int i = 0; i < dyn.size(); i++) {
                double due = START + (dyn.get(i).getValue()[0] - SKIP) * FPS;
                if (dyn.get(i).getValue()[0] < SKIP - 1e-6) continue;
                if (f >= due && r.heard.add(50 + i)) {
                    if (f - due > 0.3 * FPS) continue;
                    Minecraft.getInstance()
                            .getSoundManager()
                            .play(SimpleSoundInstance.forUI(SoundEvent.createVariableRangeEvent(RaidDenPlus.id(dyn.get(i).getKey())), 1f,
                                    (float) dyn.get(i).getValue()[1]));
                }
            }
            for (int i = 0; i < NAGE_SOUNDS.length; i++) {
                if (lf >= NAGE_SOUNDS[i][0] && r.heard.add(i)) SvRaidIntroClient.maxSfx("catch_nage" + NAGE_SOUNDS[i][1]);
            }
        } else if (part <= 3) {
            if (lf >= SHAKE_SOUNDS[part - 1] && r.heard.add(100 + part)) SvRaidIntroClient.maxSfx("catch_shake");
        } else if (r.p.success()) {
            capture(r, f, (lf - S_CLICK) / FPS);
            if (lf >= S_SOUND && r.heard.add(202)) {
                SvRaidIntroClient.maxSfx("catch_success");
                RaidDenPlus.LOGGER.debug("Max catch frame {}: Sword's success sound", (int) f);
            }
        } else if (lf >= FAILURE_SOUND && r.heard.add(300)) {
            SvRaidIntroClient.maxSfx("catch_failure");
        }
    }

    private static void capture(Run r, double f, double since) {
        if (since < 0) return;
        Minecraft mc = Minecraft.getInstance();
        Ball b = ball(r, f);
        Vec3 at = r.ancient ? b.at().add(0, b.r(), 0) : b.at();
        String sound = r.ancient ? "poke_ball.capture_succeeded.ancient" : "poke_ball.capture_succeeded";
        if (since >= (r.ancient ? 0 : CAPTURE_SOUND) && r.heard.add(200)) {
            mc.getSoundManager()
                    .play(SimpleSoundInstance
                            .forUI(SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath("cobblemon", sound)), 1f, 1f));
        }
        Fx[] fx = r.ancient ? CAPTURE_ANCIENT : CAPTURE;
        for (int i = 0; i < fx.length; i++) {
            if (since < fx[i].at() || !r.heard.add(210 + i) || mc.level == null) continue;
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath("cobblemon", fx[i].id());
            boolean shown = SendOutFx.effect(id, at);
            RaidDenPlus.LOGGER.debug("Max catch frame {}: capture effect {} at ({}, {} across){}", (int) f, id, fmt(at), f1(b.r() * 2),
                    shown ? "" : " not found");
        }
    }

    private static double facing(Vec3 dir) {
        return Math.toDegrees(Math.atan2(-dir.x, -dir.z)) + FRONT_YAW;
    }

    private static Ball ball(Run r, double f) {
        int part = part(r, f);
        double lf = local(r, f, part);
        double restYaw = facing(groundCam(r).subtract(r.ground));
        if (part == 0) {
            if (f < RELEASE) {
                double u = (f - START) / FPS + SKIP;
                double rad = r.big * DynamaxGesture.radius(u) / DynamaxGesture.BIG_R;
                boolean ours = Double.isNaN(r.gestureAt);
                Vec3 at = inFront(r);
                if (!ours) {
                    Minecraft mc = Minecraft.getInstance();
                    Vec3 h = mc.player == null ? null
                            : BattleAnims.bigBallInWorld(mc.player.getId(), r.gestureAt + Math.min(u, DynamaxGesture.RELEASE - 1e-3), 0f);
                    if (h != null) at = h;
                }
                return new Ball(at, Math.max(SMALL * 0.5, rad), facing(r.fwd), 0, 0, ours);
            }
            if (f < ARRIVE) {
                double u = flightU(r, f);
                return new Ball(flight(r, f), r.big, facing(r.fwd), -1080 * u, 0, true);
            }
            if (f < FALL) return new Ball(r.hover.add(0, 0.04 * Math.sin((f - ARRIVE) / FPS * 3), 0), r.big, facing(r.fwd), 0, 0, true);
            if (f < LAND) {
                double u = (f - FALL) / (LAND - FALL);
                Vec3 flat = lerp(r.hover, r.ground, Motion.smooth(u));
                double y = r.hover.y + (r.ground.y - r.hover.y) * u * u;
                double turn = Motion.smooth(Math.min(1, (f - INTO_BALL) / 40.0));
                return new Ball(new Vec3(flat.x, y, flat.z), r.big, lerpAngle(facing(r.fwd), restYaw, turn), 360 * Motion.smooth(u), 0,
                        true);
            }
            double s = (f - LAND) / 12;
            double hop = s > 0 && s < 1 ? 0.12 * r.big * 4 * s * (1 - s) : 0;
            return new Ball(r.ground.add(0, hop, 0), r.big, restYaw, 0, 0, true);
        }
        if (part <= 3) {
            double[] t = row(balls == null ? null : balls.get("shake" + part), lf);
            Vec3 move = map(r, t[0], t[1], t[2]).scale(r.k);
            return new Ball(r.ground.add(move), r.big, restYaw + t[4], -t[3], -t[5], true);
        }
        if (r.p.success()) {
            double[] t = row(balls == null ? null : balls.get("success"), lf);
            double size = lf < S_SHRINK_FROM ? r.big
                    : lf < S_SHRINK_TO ? r.big + (SMALL - r.big) * Motion.smooth((lf - S_SHRINK_FROM) / (S_SHRINK_TO - S_SHRINK_FROM))
                            : SMALL;
            Vec3 move = map(r, t[0], 0, t[2]).scale(r.k);
            return new Ball(r.feet.add(0, size, 0).add(move), size, restYaw + t[4], -t[3], -t[5], true);
        }
        return new Ball(r.ground, r.big, restYaw, 0, 0, lf < 3);
    }

    static SvRaidFxClient.@Nullable View view() {
        Run r = run;
        if (r == null) return null;
        double f = r.frame();
        Cam c = camera(r, f, ball(r, f));
        r.lens = c.lens();
        r.lastCam = c;
        return SvRaidFxClient.look(c.at(), c.at().add(c.way().scale(10)));
    }

    static double lens() {
        Run r = run;
        return r == null ? 40 : r.lens;
    }

    private static Cam camera(Run r, double f, Ball b) {
        int part = part(r, f);
        double lf = local(r, f, part);
        if (part == 0) {
            if (f < G_CUT) return dynamaxClose(r, f);
            if (f < MaxCatch.CUT2) return dynamaxBehind(r, f, b);
            if (f < MaxCatch.CUT3) return sword(r, "cut2", f - MaxCatch.CUT2, r.hover);
            if (f < MaxCatch.CUT4) {
                Cam c = sword(r, "cut3", f - MaxCatch.CUT3, r.hover);
                double in = Motion.smooth((f - ABSORB) / (INTO_BALL + 20 - ABSORB));
                Vec3 at = lerp(c.at(), r.hover.add(c.at().subtract(r.hover).scale(0.5)), in);
                double ride = Motion.smooth((f - FALL) / 14);
                if (ride > 0) {
                    at = at.add(b.at().subtract(r.hover).scale(ride));
                    if (at.y < r.feet.y + FLOOR + 0.4) at = new Vec3(at.x, r.feet.y + FLOOR + 0.4, at.z);
                }
                Vec3 to = b.at().subtract(at);
                double follow = Motion.smooth((f - (INTO_BALL - 10)) / 25);
                Vec3 way = to.lengthSqr() < 1e-6 ? c.way() : lerp(c.way(), to.normalize(), follow).normalize();
                return new Cam(at, way, c.lens());
            }
            Cam c = sword(r, "cut4", f - MaxCatch.CUT4, r.ground);
            double settle = Motion.smooth((f - MaxCatch.CUT4) / (LAND + 12 - MaxCatch.CUT4));
            if (settle >= 1) return c;
            Vec3 to = b.at().subtract(c.at());
            return to.lengthSqr() < 1e-6 ? c : new Cam(c.at(), lerp(to.normalize(), c.way(), settle).normalize(), c.lens());
        }
        if (part <= 3) return sword(r, "shake" + part, lf, r.ground);
        if (r.p.success()) return sword(r, "success", lf, r.ground);
        return failure(r, lf);
    }

    private static Vec3 map(Run r, double x, double y, double z) {
        return r.side.scale(x).add(0, y, 0).add(r.fwd.scale(-z));
    }

    private static Vec3 turn(Vec3 v, double degrees) {
        if (degrees == 0) return v;
        double c = Math.cos(Math.toRadians(degrees));
        double s = Math.sin(Math.toRadians(degrees));
        return new Vec3(v.x * c - v.z * s, v.y, v.x * s + v.z * c);
    }

    private static Vec3 place(Run r, double[] row, Vec3 anchor, double turn, double across, double up) {
        Vec3 v = turn(r.side.scale(row[0] * across).add(0, row[1] * up, 0).add(r.fwd.scale(-row[2] * across)), turn);
        Vec3 at = anchor.add(v);
        return at.y < r.feet.y + FLOOR ? new Vec3(at.x, r.feet.y + FLOOR, at.z) : at;
    }

    private static Vec3 way(Run r, double[] row, double turn) {
        Vec3 w = turn(map(r, row[3], row[4], row[5]), turn);
        return w.lengthSqr() < 1e-8 ? r.fwd : w.normalize();
    }

    private static Cam sword(Run r, String key, double lf, Vec3 anchor) {
        CatchTracks.Track s = shots == null ? null : shots.get(key);
        double k = r.k * BACK.getOrDefault(key, 1.0);
        double t = turnFor(r, key, s, anchor, k, k);
        double[] row = row(s, lf);
        return new Cam(place(r, row, anchor, t, k, k), way(r, row, t), row[7]);
    }

    private static Vec3 groundCam(Run r) {
        if (r.groundCam == null) {
            r.groundCam = sword(r, "cut4", 0, r.ground).at();
        }
        return r.groundCam;
    }

    private static Cam failure(Run r, double lf) {
        String key = r.p.shakes() == 0 ? "fail0" : "fail1";
        CatchTracks.Track s = shots == null ? null : shots.get(key);
        double t = turnFor(r, key, s, r.ground, MaxRaidOpening.SCALE, MaxRaidOpening.RISE);
        double[] row = row(s, lf);
        Vec3 cam = place(r, row, r.ground, t, MaxRaidOpening.SCALE, MaxRaidOpening.RISE);
        Vec3 aim = r.ground.add(0, 1.2, 0);
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null) {
            HitResult hit = mc.level
                    .clip(new ClipContext(aim, cam, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty()));
            if (hit.getType() != HitResult.Type.MISS) {
                Vec3 back = cam.subtract(aim);
                double keep = Math.max(3, hit.getLocation().distanceTo(aim) - 0.6);
                cam = aim.add(back.normalize().scale(keep));
            }
        }
        Vec3 way = r.ground.add(0, 2.5, 0).subtract(cam);
        return new Cam(cam, way.lengthSqr() < 1e-6 ? r.fwd : way.normalize(), row[7]);
    }

    private static Cam dynamaxClose(Run r, double f) {
        double u = Motion.smooth((f - START) / Math.max(30, G_GROWN - START));
        Vec3 cam = lerp(r.closeFrom, r.closeTo, u);
        Vec3 to = r.closeAt.subtract(cam);
        return new Cam(cam, to.lengthSqr() < 1e-6 ? r.fwd.scale(-1) : to.normalize(), D_CLOSE_FOV + (D_CLOSE_FOV_IN - D_CLOSE_FOV) * u);
    }

    private static Cam dynamaxBehind(Run r, double f, Ball b) {
        Vec3 at = r.behindAt;
        if (f >= RELEASE) at = lerp(at, b.at(), Motion.smooth((f - RELEASE) / 14));
        Vec3 to = at.subtract(r.behind);
        return new Cam(r.behind, to.lengthSqr() < 1e-6 ? r.fwd : to.normalize(), D_BEHIND[5]);
    }

    private static double turnFor(Run r, String key, @Nullable CatchTracks.Track s, Vec3 anchor, double across, double up) {
        Double known = r.turns.get(key);
        if (known != null) return known;
        Minecraft mc = Minecraft.getInstance();
        double best = 0;
        int fewest = Integer.MAX_VALUE;
        String bestWhy = null;
        if (s != null && mc.level != null && mc.player != null) {
            int every = Math.max(1, s.frames() / 8);
            for (double t : TURNS) {
                int bad = 0;
                String why = null;
                for (int i = 0; i < s.frames(); i += every) {
                    double[] row = s.rows()[i];
                    String w = unusable(mc, r, place(r, row, anchor, t, across, up), way(r, row, t), row[7], anchor, key.equals("cut2"));
                    if (w != null) {
                        bad++;
                        if (why == null) why = w;
                    }
                }
                if (bad < fewest) {
                    fewest = bad;
                    best = t;
                    bestWhy = why;
                }
                if (bad == 0) break;
            }
        }
        r.turns.put(key, best);
        RaidDenPlus.LOGGER.debug("Max catch shot {}: {}{}", key,
                best == 0 ? "as it is" : "turned " + (int) best + " degrees round the ball",
                fewest > 0 && bestWhy != null ? " (best available: " + bestWhy + ")" : "");
        return best;
    }

    private static @Nullable String unusable(Minecraft mc, Run r, Vec3 cam, Vec3 way, double lens, Vec3 ball, boolean giantWhole) {
        if (mc.level == null || mc.player == null) return null;
        BlockPos bp = BlockPos.containing(cam);
        if (!mc.level.getBlockState(bp).getCollisionShape(mc.level, bp).isEmpty()) return "in a block";
        if (mc.level.clip(new ClipContext(cam, ball, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty()))
                .getType() != HitResult.Type.MISS)
            return "a block before the ball";
        if (giantWhole && Math.hypot(cam.x - r.feet.x, cam.z - r.feet.z) < r.width * 0.5 + 0.5 && cam.y < r.feet.y + r.height)
            return "inside the giant";
        if (showsPlayer(cam, way, lens, mc.player.position())) return "shows the own trainer";
        return null;
    }

    private static @Nullable String spoils(PokemonEntity p, Vec3 cam, Vec3 way, double lens) {
        double frameH = 2 * Math.tan(Math.toRadians(lens) / 2);
        double h = Math.max(p.getBbHeight(), Math.max(SvRaidIntroClient.drawnHeight(p), MaxGlow.highest(p, 0)));
        double w = Math.max(p.getBbWidth(), SvRaidIntroClient.drawnWidth(p));
        Vec3 feet = p.position();
        AABB box = new AABB(feet.x - w / 2, feet.y, feet.z - w / 2, feet.x + w / 2, feet.y + h, feet.z + w / 2);
        String name = p.getName().getString();
        if (box.inflate(0.3).contains(cam)) return "in a Pokémon (" + name + ")";
        double size = Math.max(h, w);
        boolean seen = false;
        for (int ix = 0; ix <= 6 && !seen; ix++) {
            for (int iy = 0; iy <= 8 && !seen; iy++) {
                for (int iz = 0; iz <= 6 && !seen; iz++) {
                    Vec3 pt = new Vec3(box.minX + box.getXsize() * ix / 6, box.minY + box.getYsize() * iy / 8,
                            box.minZ + box.getZsize() * iz / 6);
                    double d = pt.distanceTo(cam);
                    if (d > 0.1 && size / d >= 0.25 * frameH && inFrame(cam, way, lens, pt, 1.0)) seen = true;
                }
            }
        }
        if (seen) return "a Pokémon in the shot (" + name + ", " + String.format(Locale.ROOT, "%.0f", h) + " high)";
        return null;
    }

    private static boolean showsPlayer(Vec3 cam, Vec3 way, double lens, Vec3 feet) {
        for (double h : new double[]{0.1, 0.9, 1.8}) {
            for (double[] o : new double[][]{{0, 0}, {0.35, 0.35}, {-0.35, -0.35}, {0.35, -0.35}, {-0.35, 0.35}}) {
                if (inFrame(cam, way, lens, feet.add(o[0], h, o[1]), 1.08)) return true;
            }
        }
        return false;
    }

    private static boolean inFrame(Vec3 cam, Vec3 way, double lens, Vec3 point, double over) {
        Vec3 f = way.normalize();
        Vec3 right = f.cross(new Vec3(0, 1, 0));
        if (right.lengthSqr() < 1e-6) right = new Vec3(1, 0, 0);
        right = right.normalize();
        Vec3 up = right.cross(f).normalize();
        double tv = Math.tan(Math.toRadians(lens) / 2) * over;
        double th = tv * aspect();
        Vec3 d = point.subtract(cam);
        double along = d.dot(f);
        if (along <= 0.05 || d.length() > 96) return false;
        return Math.abs(d.dot(right)) / along < th && Math.abs(d.dot(up)) / along < tv;
    }

    static double aspect() {
        var w = Minecraft.getInstance().getWindow();
        return w.getScreenHeight() > 0 ? (double) w.getScreenWidth() / w.getScreenHeight() : 16.0 / 9.0;
    }

    static boolean owns(Entity e) {
        Run r = run;
        return r != null && e.getId() == r.p.entity();
    }

    public static boolean hides(Entity e) {
        Run r = run;
        if (r == null) return false;
        if (e.getId() == r.p.entity()) return r.frame() >= INTO_BALL;
        if (e instanceof EmptyPokeBallEntity thrown && thrown.getOwner() == Minecraft.getInstance().player) return true;
        Cam c = r.lastCam;
        if (!(e instanceof PokemonEntity p) || c == null) return false;
        if (r.hidden.contains(e.getId())) return true;
        String why = spoils(p, c.at(), c.way(), c.lens());
        if (why != null && r.hidden.add(e.getId())) {
            RaidDenPlus.LOGGER.debug("Max catch frame {}: {} left out of the picture while it would fill it ({})", (int) r.frame(),
                    p.getName().getString(), why);
        }
        return why != null;
    }

    public static boolean shows(Entity e) {
        Run r = run;
        if (r == null || e.getId() != r.p.entity()) return false;
        double f = r.frame();
        return f >= ABSORB && f < INTO_BALL;
    }

    public static double @Nullable [] pull(Entity e, float partial) {
        Run r = run;
        if (r == null || e.getId() != r.p.entity()) return null;
        double f = r.frame();
        if (f < ABSORB || f >= INTO_BALL) return null;
        double s = shrink(f);
        Vec3 at = e.getPosition(partial);
        Vec3 ball = ball(r, f).at();
        return new double[]{ball.x - at.x, ball.y - at.y, ball.z - at.z, s};
    }

    private static double shrink(double f) {
        if (f < ABSORB) return 1;
        double u = Math.min(1, (f - ABSORB) / (INTO_BALL - ABSORB));
        return Math.max(0.001, 1 - u * u * (3 - 2 * u));
    }

    static float @Nullable [] halo(Entity e) {
        Run r = run;
        if (r == null || e.getId() != r.p.entity()) return null;
        double f = r.frame();
        if (f < SUCK || f >= INTO_BALL) return null;
        if (f < SHINE) return new float[]{RED, (float) (1 + 0.4 * Motion.smooth((f - SUCK) / 40))};
        if (f < ABSORB) return new float[]{PINK, (float) (1.4 + 0.4 * Motion.smooth((f - SHINE) / 16))};
        return new float[]{RED, 1.8f};
    }

    public static int tint(Entity e, int color) {
        Run r = run;
        if (r == null || e.getId() != r.p.entity()) return color;
        double f = r.frame();
        if (f < SUCK || f >= INTO_BALL) return color;
        double g, b;
        if (f < SHINE) {
            double u = Motion.smooth((f - SUCK) / 40);
            g = 1 - 0.12 * u;
            b = 1 - 0.08 * u;
        } else if (f < ABSORB) {
            double u = Motion.smooth((f - SHINE) / 16);
            g = 0.88 - 0.1 * u;
            b = 0.92 - 0.02 * u;
        } else {
            double u = Motion.smooth((f - ABSORB) / 30);
            g = 0.78 - 0.2 * u;
            b = 0.9 - 0.25 * u;
        }
        int a = color >>> 24;
        int cr = color >> 16 & 255;
        int cg = color >> 8 & 255;
        int cb = color & 255;
        return palette(r).map(a << 24 | cr << 16 | (int) Math.round(cg * g) << 8 | (int) Math.round(cb * b));
    }

    public interface BallDraw {
        void draw(PokeBall ball, boolean giant, Vec3 at, double yaw, double pitch, double roll, double scale, double @Nullable [] open);
    }

    private static final double[][] OPEN_KEYS = {{0, 0, 0, 0}, {0.0833, 15, -5, 5}, {0.1667, -10, 50, -100}, {0.2083, -1.9, 55, -105},
            {0.3333, 22.5, 43, -84}, {0.4167, 22.5, 35, -70}};
    private static final double[][] SHUT_KEYS = {{0, 22.5, 35, -70}, {0.0833, 7.5, 40, -80}, {0.125, 0, 17.5, -39}, {0.1667, 0, -5, 2.5},
            {0.2083, 0, 0, 0}};

    private static double @Nullable [] open(double f) {
        if (f < OPEN || f >= INTO_BALL + 0.2083 * FPS) return null;
        if (f >= INTO_BALL) return keyed(SHUT_KEYS, (f - INTO_BALL) / FPS);
        double s = (f - OPEN) / FPS;
        if (s < 0.4167) return keyed(OPEN_KEYS, s);
        double a = s - 0.4167;
        return new double[]{22.5 - Math.sin(Math.toRadians(a * 900)) * 0.4 - Math.sin(Math.toRadians(a * 90)) * 2, 35,
                -70 + Math.sin(Math.toRadians(a * 900)) * 0.6 + Math.sin(Math.toRadians(a * 90)) * 3};
    }

    private static double[] keyed(double[][] keys, double s) {
        for (int i = 1; i < keys.length; i++) {
            if (s > keys[i][0]) continue;
            double u = (s - keys[i - 1][0]) / (keys[i][0] - keys[i - 1][0]);
            return new double[]{keys[i - 1][1] + (keys[i][1] - keys[i - 1][1]) * u, keys[i - 1][2] + (keys[i][2] - keys[i - 1][2]) * u,
                    keys[i - 1][3] + (keys[i][3] - keys[i - 1][3]) * u};
        }
        double[] last = keys[keys.length - 1];
        return new double[]{last[1], last[2], last[3]};
    }

    public static boolean drawing() {
        return run != null && !drawFailed;
    }

    public static void draw(TransformStreaks.Sink out, Vec3 cam, Vec3 eyeRight, Vec3 eyeUp, BallDraw drawBall) {
        Run r = run;
        if (r == null) return;
        DynamaxPalette before = DynamaxPalette.use(palette(r));
        try {
            drawAll(r, out, cam, eyeRight, eyeUp, drawBall);
        } catch (RuntimeException e) {
            drawFailed = true;
            RaidDenPlus.LOGGER.warn("Max catch drawing failed; the ball and its effects are turned off", e);
        } finally {
            DynamaxPalette.use(before);
        }
    }

    private static DynamaxPalette palette(Run r) {
        if (r.palette == null && r.level != null) {
            Entity e = r.level.getEntity(r.p.entity());
            if (e != null) r.palette = DynamaxPalette.of(e);
        }
        return r.palette == null ? DynamaxPalette.RED : r.palette;
    }

    private static void drawAll(Run r, TransformStreaks.Sink out, Vec3 camV, Vec3 eyeRightV, Vec3 eyeUpV, BallDraw drawBall) {
        double f = r.frame();
        double t = (System.nanoTime() - r.start) / 1e9;
        int part = part(r, f);
        double lf = local(r, f, part);
        Ball b = ball(r, f);
        double[] eye = xyz(camV);
        double[] er = xyz(eyeRightV);
        double[] eu = xyz(eyeUpV);
        double[] at = xyz(b.at());
        long seed = r.start;
        if (b.shown()) {
            boolean back = part == 4 && r.p.success() && lf >= S_SHRINK_TO;
            boolean notYet = part == 0 && f < RELEASE && DynamaxGesture.grown((f - START) / FPS + SKIP) < 0.04;
            double[] open = part == 0 ? open(f) : null;
            drawBall.draw(back || notYet ? r.ball : LOOK, !(back || notYet), b.at(), b.yaw(), b.pitch(), b.roll(),
                    b.r() / BattleBall.MIDDLE, open);
        }
        if (part == 0) {
            if (f >= SUCK && f < INTO_BALL) {
                double strength = f < SHINE ? 0.35 + 0.25 * Motion.smooth((f - SUCK) / 40)
                        : f < ABSORB ? 0.6 + 0.4 * Motion.smooth((f - SHINE) / 30) : 1 - Motion.smooth((f - (INTO_BALL - 14)) / 14);
                MaxCatchFx.stream(out, starts(r, f, b.at()), at, 0.2 + 0.01 * r.height, t, strength, seed + 3, eye, er, eu);
            }
        } else if (part == 4 && !r.p.success()) {
            MaxCatchFx.breakOut(out, at, r.big, lf / FPS, seed + 20, er, eu);
        }
    }

    private static double[][] starts(Run r, double f, Vec3 ball) {
        double s = shrink(f);
        int n = 12;
        double[][] out = new double[n][];
        Vec3 toBall = ball.subtract(r.feet).multiply(1, 0, 1);
        for (int k = 0; k < n; k++) {
            double az = 2 * Math.PI * (k + 0.37 * hash(r.start, k)) / n;
            double up = 0.15 + 0.8 * hash(r.start + 1, k);
            double rad = r.width * 0.35 * (0.5 + 0.5 * hash(r.start + 2, k));
            Vec3 p = r.feet.add(Math.cos(az) * rad, r.height * up, Math.sin(az) * rad);
            if (toBall.lengthSqr() > 1e-6 && p.subtract(r.feet).multiply(1, 0, 1).dot(toBall) < 0)
                p = p.add(toBall.normalize().scale(rad * 0.9));
            out[k] = xyz(ball.add(p.subtract(ball).scale(s)));
        }
        return out;
    }

    private static double hash(long a, long b) {
        long h = a * 0x9E3779B97F4A7C15L + b * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 31;
        h *= 0x94D049BB133111EBL;
        h ^= h >>> 29;
        return (h >>> 11) / (double) (1L << 53);
    }

    private static double[] xyz(Vec3 v) {
        return new double[]{v.x, v.y, v.z};
    }

    private static Vec3 lerp(Vec3 a, Vec3 b, double u) {
        return a.add(b.subtract(a).scale(u));
    }

    private static double lerpAngle(double a, double b, double u) {
        double d = ((b - a) % 360 + 540) % 360 - 180;
        return a + d * u;
    }

    private static String fmt(Vec3 v) {
        return String.format(Locale.ROOT, "%.1f %.1f %.1f", v.x, v.y, v.z);
    }

    private static String f1(double v) {
        return String.format(Locale.ROOT, "%.1f", v);
    }
}
