package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.pokeball.PokeBalls;
import com.cobblemon.mod.common.entity.pokeball.EmptyPokeBallEntity;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokeball.PokeBall;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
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
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.CameraType;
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

/**
 * Client half of the Max Raid capture scene (MaxCatch is the server half). It follows Pokémon Sword's eg_hokaku sequences frame by
 * frame at 60 a second: their cameras and the ball's shakes come from max_raid/catch_cameras.json. It is drawn Minecraft style with
 * Cobblemon's own ball model (battleanim.BattleBall), the Dynamax ball in its own look (battleanim.GiantBall) and blocky lights
 * (arena.MaxCatchFx).
 * The giant is drawn into the ball by shrinking it onto the ball's centre (svwin.MaxCatchPullMixin) inside a red halo.
 * <ul>
 * <li>The throw: the scene starts the moment the player throws; Cobblemon's own ball never shows. The player plays the same
 *     DynamaxGesture as when they Dynamax (battleanim.BattleAnims.maxCatch), starting at START with the ball in both hands. It turns
 *     into the Dynamax ball as it grows (drawn in battleanim.GiantBall's look at every size), then is heaved two-handed and let go at
 *     RELEASE, with the Dynamax's own sounds and cameras (arena.ShowSounds, arena.ArenaCamera.dynamaxBeats). From the release the ball
 *     flies to the giant (ARRIVE), slowing to a stop, with nothing round it but its own energy layers. Cut 2 (frame 399) is close
 *     on the ball from the giant's side as it opens; cut 3 (509) looks past the ball at the giant as it shines, turns to red energy
 *     and is drawn in, then the ball shuts and falls; cut 4 (695) is low on the ground as it lands.</li>
 * <li>The shakes (eg_hokaku_02_yure01 to _04_yure03): the ball's own shake track and dust, the lens closing in a little each time.</li>
 * <li>Caught (eg_hokaku_05_success): at the click Cobblemon's normal capture success plays (the sound and particles from
 *     poke_ball.animation.json, or the Hisuian ones for an ancient ball), then the Dynamax ball shrinks back to its own size and is the
 *     kind thrown again. The rewards and their music come at frame 201 (SvRaidWinClient). Broken free (eg_hokaku_06_failure00,
 *     _07_failure01): the ball bursts and the red energy pours out while the camera pulls back along the ground.</li>
 * </ul>
 * Sword's cameras are in metres from the ball; Run.k converts them to blocks so the ball fills the picture as in the game. The
 * failure's pull-back uses the den's scale (MaxRaidOpening). Each shot is turned round the ball if needed until no block is in front
 * of the ball, the camera is not inside a block or the giant, and the player's own character is out of frame.
 */
public final class MaxCatchClient {
    private static final double FPS = 60;
    /** The radius of Sword's Dynamax ball in metres (eg_hokaku_01_nage_m_04), and of the normal ball in blocks, which it shrinks back
     *  to on a success. The grown ball's size is Run.big. */
    private static final double SWORD_BALL = 0.1545, SMALL = 0.16;
    /** How far each of Sword's shots is pulled back along its own line. At Sword's own distance the blocky ball fills cuts 2 and 3
     *  and pushes the giant out of cut 3. */
    private static final Map<String, Double> BACK = Map.of("cut2", 1.6, "cut3", 2.2, "cut4", 1.25, "shake1", 1.25, "shake2", 1.25, "shake3", 1.25,
            "success", 1.25);
    /** The lowest the camera goes above the giant's feet, and the ball's hover height as a share of the giant's height (Sword's cut 2:
     *  8.05 m up a 13.3 m giant). */
    private static final double FLOOR = 0.15, HOVER = 0.6;
    /** Turns tried round the ball for a shot, in degrees, in order. */
    private static final double[] TURNS = {0, 20, -20, 40, -40, 65, -65, 90, -90, 120, -120, 150, -150, 180};
    /** Key frames: the throw press (START) and the release (RELEASE) from MaxCatch, then eg_hokaku_01_nage's particle frames: the ball
     *  opens, reaches the giant, draws it in and falls. The gesture's own beats are G_GROW to G_CUT below. */
    static final int START = MaxCatch.START, RELEASE = MaxCatch.RELEASE, OPEN = 424, ARRIVE = 432, SUCK = 460, SHINE = 524, ABSORB = 568, INTO_BALL = 644,
            FALL = 650, LAND = 705;
    /** Where the Dynamax gesture starts, in its own seconds: both hands on the ball, skipping the recall. Below, the gesture's grow,
     *  wind-up and camera cut converted to Sword's frames. */
    private static final double SKIP = DynamaxGesture.GRIP_ON;
    private static final double G_GROW = START + (DynamaxGesture.GROW_FROM - SKIP) * FPS, G_GROWN = START + (DynamaxGesture.GROW_TO - SKIP) * FPS,
            G_WIND = START + (DynamaxGesture.WIND_FROM - SKIP) * FPS, G_CUT = START + (DynamaxGesture.WIND_FROM - 0.1 - SKIP) * FPS;
    /** The grown ball's model. The thrown ball turns into the Dynamax ball (this model in battleanim.GiantBall's look) as it grows, as
     *  in the Dynamax gesture, and is the thrown ball again once it has shrunk back after a success. */
    private static final PokeBall LOOK = PokeBalls.INSTANCE.getPREMIER_BALL();
    /** The flight time from the release to the giant (seconds), the speed leaving the hand (blocks per second) and how far above the
     *  straight line to the giant it is aimed. */
    private static final double FLIGHT_T = (ARRIVE - RELEASE) / FPS, THROW_SPEED = 18, THROW_UP = 0.25;
    /** Sound cues after the release as {frame, n} for Play_eg_hokaku_01_nage_0n, then each shake's and the failure's frame. Before the
     *  release the Dynamax gesture's own sounds play instead (arena.ShowSounds.dynamaxGestureSounds); a success uses Cobblemon's sound. */
    private static final int[][] NAGE_SOUNDS = {{442, 5}, {452, 6}, {465, 7}, {560, 8}, {708, 9}};
    private static final int[] SHAKE_SOUNDS = {14, 13, 16};
    private static final int FAILURE_SOUND = 4;
    /** Success frames: Sword's success sound starts (a swell, then its click 1.78 s in), the ball shrinks back to the thrown ball under
     *  the swell, and the click (Cobblemon's capture success) lands on the sound's click as the shrink ends. */
    static final int S_SOUND = 25, S_CLICK = S_SOUND + 107, S_SHRINK_FROM = S_CLICK - 32, S_SHRINK_TO = S_CLICK;

    /** One of Cobblemon's capture success particles: seconds after the click, and the effect id in the cobblemon namespace. */
    private record Fx(double at, String id) {
    }

    /** Cobblemon's capture success, timed as in animation.poke_ball.capture (poke_ball.animation.json): the sound at 0.034 s and the
     *  particles at the ball's centre. An ancient ball (animation.ancient_poke_ball.capture) plays its sound at once and its Hisuian
     *  particles at the top of the ball. */
    private static final Fx[] CAPTURE = {new Fx(0.0417, "capturesparks"), new Fx(0.0417, "capturestar"), new Fx(0.125, "afterspark")},
            CAPTURE_ANCIENT = {new Fx(0.0417, "hisuisendspark"), new Fx(0.0833, "hisuipuff"), new Fx(0.125, "hisuitrail"), new Fx(0.4583, "hisuispark"),
                    new Fx(0.4583, "hisuicapturestar"), new Fx(0.5, "hisuiafterspark")};
    private static final double CAPTURE_SOUND = 0.034;
    /** Colours on the giant: the energy's red (as MaxGlow's) and the shine's pink. */
    private static final int RED = 0xFF2A60, PINK = 0xFF8CC8;
    /** Added to every ball facing, in degrees: the button faces the model's -z (battleanim.BattleBall). */
    private static final double FRONT_YAW = 0;
    /** The longest the last shot is held while waiting for the rewards, in seconds. */
    private static final double HOLD = 8;

    private record Shot(int frames, double[][] rows) {
    }

    private record Ball(Vec3 at, double r, double yaw, double pitch, double roll, boolean shown) {
    }

    private record Cam(Vec3 at, Vec3 way, double lens) {
    }

    /** A capture scene that is playing. */
    private static final class Run {
        final MaxCatch.Play p;
        final long start = System.nanoTime();
        final PokeBall ball;
        final int total, resultAt;
        final int[] shakeAt = new int[3];
        final @Nullable ClientLevel level = Minecraft.getInstance().level;
        /** The giant's feet, the player's feet, forward (player to giant, flat) and the player's right; the giant's drawn height and
         *  width and its distance. */
        Vec3 feet = Vec3.ZERO, player = Vec3.ZERO, fwd = new Vec3(0, 0, 1), side = new Vec3(-1, 0, 0);
        double height = 17, width = 8, dist = 12;
        /** The grown ball's radius in blocks, the same as the ball this player holds when they Dynamax (BattleAnims.bigBallRadius).
         *  k is blocks per game metre round the ball, so the ball fills Sword's shots as it does in the game. */
        double big = 0.3, k = big / SWORD_BALL;
        /** The flight: where the ball leaves the hand, the curve's control point, where it hangs at the giant and where it rests on the
         *  ground (its centre), and its velocity leaving the hand in blocks per second. */
        Vec3 from = Vec3.ZERO, ctrl = Vec3.ZERO, hover = Vec3.ZERO, ground = Vec3.ZERO, motion = Vec3.ZERO;
        /** The flight's slowing per second: speed falls off as e^(-decay * t), so it leaves at the throw's speed and comes to rest at
         *  the giant. 0 is an even speed. */
        double decay;
        /** The player's yaw towards the giant during the throw, and the Dynamax close shot and behind-the-shoulder shot positions. */
        float yaw;
        Vec3 closeFrom = Vec3.ZERO, closeTo = Vec3.ZERO, closeAt = Vec3.ZERO, behind = Vec3.ZERO, behindAt = Vec3.ZERO;
        /** When the Dynamax gesture started on BattleAnims' clock. NaN when it couldn't start; the ball is then drawn in front of the
         *  chest instead. */
        double gestureAt = Double.NaN;
        boolean ancient;
        /** Each shot's chosen turn round the ball. */
        final Map<String, Double> turns = new HashMap<>();
        /** This frame's shot (used by hides), and the other Pokémon hidden so far. */
        @Nullable Cam lastCam;
        final Set<Integer> hidden = new HashSet<>();
        @Nullable Vec3 groundCam;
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

        /** The current frame, counting from START at the throw press. */
        double frame() {
            double f = START + (System.nanoTime() - start) / 1e9 * FPS;
            return ended ? total - 0.5 : f;
        }
    }

    private static @Nullable Run run;
    private static @Nullable CameraType before;
    private static @Nullable Map<String, Shot> shots, balls;
    private static boolean drawFailed;

    private MaxCatchClient() {
    }

    /** Called from SvRaidWinClient.register. */
    static void init() {
        ClientPlayNetworking.registerGlobalReceiver(MaxCatch.Play.TYPE, (payload, context) -> start(payload));
        ClientTickEvents.END_CLIENT_TICK.register(MaxCatchClient::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            finish("disconnected");
            MaxCatchRocks.clear("disconnected");
        });
        WorldRenderEvents.AFTER_ENTITIES.register(ArenaFx::submitMaxCatch);
        // the rocks outlive the capture, so they have their own tick and drawing
        ClientTickEvents.END_CLIENT_TICK.register(MaxCatchRocks::tick);
        WorldRenderEvents.AFTER_ENTITIES.register(MaxCatchRocks::submit);
    }

    private static void load() {
        if (shots != null) return;
        Map<String, Shot> cams = new HashMap<>(), bs = new HashMap<>();
        try (InputStreamReader in = new InputStreamReader(Minecraft.getInstance().getResourceManager().open(RaidDenPlus.id("max_raid/catch_cameras.json")), StandardCharsets.UTF_8)) {
            JsonObject json = JsonParser.parseReader(in).getAsJsonObject();
            int step = json.get("step").getAsInt();
            for (Map.Entry<String, JsonElement> e : json.getAsJsonObject("cameras").entrySet()) cams.put(e.getKey(), read(e.getValue().getAsJsonObject(), step));
            for (Map.Entry<String, JsonElement> e : json.getAsJsonObject("balls").entrySet()) bs.put(e.getKey(), read(e.getValue().getAsJsonObject(), step));
            RaidDenPlus.LOGGER.debug("Loaded {} capture cameras and {} ball tracks", cams.size(), bs.size());
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.error("Couldn't read the Max capture cameras", e);
        }
        shots = cams;
        balls = bs;
    }

    /** Reads a track as one row per frame; the file has a row every step frames, filled in between here. */
    private static Shot read(JsonObject o, int step) {
        int frames = o.get("frames").getAsInt();
        JsonArray rows = o.getAsJsonArray("rows");
        double[][] r = new double[rows.size()][];
        for (int i = 0; i < r.length; i++) {
            JsonArray a = rows.get(i).getAsJsonArray();
            r[i] = new double[a.size()];
            for (int k = 0; k < a.size(); k++) r[i][k] = a.get(k).getAsDouble();
        }
        double[][] each = new double[frames][];
        for (int f = 0; f < frames; f++) {
            double at = Math.min(r.length - 1, f / (double) step);
            int i = Math.min((int) at, Math.max(0, r.length - 2));
            int j = Math.min(r.length - 1, i + 1);
            double u = Math.max(0, Math.min(1, at - i));
            each[f] = new double[r[0].length];
            for (int k = 0; k < each[f].length; k++) each[f][k] = r[i][k] + (r[j][k] - r[i][k]) * u;
        }
        return new Shot(frames, each);
    }

    private static double[] row(@Nullable Shot s, double f) {
        if (s == null) return new double[]{0, 0, 3, 0, 0, -1, 0, 40};
        int i = (int) Math.max(0, Math.min(s.frames() - 1, Math.floor(f)));
        int j = Math.min(s.frames() - 1, i + 1);
        double u = Math.max(0, Math.min(1, f - i));
        double[] out = new double[s.rows()[i].length];
        for (int k = 0; k < out.length; k++) out[k] = s.rows()[i][k] + (s.rows()[j][k] - s.rows()[i][k]) * u;
        return out;
    }

    private static void start(MaxCatch.Play p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        load();
        if (run != null) finish("a new capture");
        MaxCatchRocks.clear("a new capture");
        Run r = new Run(p);
        Entity e = mc.level.getEntity(p.entity());
        Vec3 eye = mc.player.getEyePosition(), look = mc.player.getLookAngle();
        if (e != null) {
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
        // far enough out that cut 2's camera, on the giant's side of the ball, stays clear of the giant
        double near = r.width * 0.5 + 0.55 * r.k * BACK.get("cut2") + 1, out = Math.max(near, Math.min(r.dist - 2.5, r.dist * 0.55));
        r.hover = r.feet.subtract(r.fwd.scale(out)).add(0, r.height * HOVER, 0);
        r.ground = r.feet.add(0, r.big, 0);
        // the Dynamax gesture on the player's model, turned to the giant; the flight starts where it lets go of the ball
        face(mc, r);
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
        if (before == null && mc.options.getCameraType().isFirstPerson()) {
            before = mc.options.getCameraType();
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        }
        RaidDenPlus.LOGGER.debug("Max catch starts{}: {} (entity {}), {}, {} shake(s), {}{}; giant at ({}){} {} high, {} wide, player {} blocks away; "
                        + "ball leaves the hand at ({}) at {} blocks/s, reaches ({}, {} out) in {} s, decay {}; "
                        + "ground ({}); {} frames ({} s) from frame {}",
                p.preview() ? " (preview)" : "", e == null ? "NOT on this client" : e.getName().getString(), p.entity(), r.ball.getName(), p.shakes(),
                p.success() ? "caught" : "breaks free", p.critical() ? " (critical)" : "", fmt(r.feet), e == null ? " (guessed)" : "", f1(r.height),
                f1(r.width), f1(r.dist), fmt(r.from), f1(r.motion.length()), fmt(r.hover), f1(out), f1(FLIGHT_T), f1(r.decay), fmt(r.ground),
                r.total - START, f1((r.total - START) / FPS), START);
        RaidDenPlus.LOGGER.debug("Max catch throw: Dynamax gesture{} with {} "
                        + "(from {} s), grows {} to {} s, throw from {} s, release at {} s (server ball from ({})); "
                        + "shrinks back to {} on success; close shot {}, behind shot at ({})",
                Double.isNaN(r.gestureAt) ? " COULD NOT START (not a body it poses): the ball drawn before the chest instead" : "", r.ball.getName(), f1(SKIP),
                f1((G_GROW - START) / FPS), f1((G_GROWN - START) / FPS), f1((G_WIND - START) / FPS), f1((RELEASE - START) / FPS), fmt(p.from()),
                r.ball.getName(), shot, fmt(r.behind));
    }

    /** Turns the player's head and body to face the giant; tick() keeps it so through the throw. */
    private static void face(Minecraft mc, Run r) {
        if (mc.player == null) return;
        mc.player.setYRot(r.yaw);
        mc.player.yRotO = r.yaw;
        mc.player.setYHeadRot(r.yaw);
        mc.player.yHeadRotO = r.yaw;
        mc.player.setYBodyRot(r.yaw);
        mc.player.yBodyRotO = r.yaw;
    }

    /** The Dynamax camera positions, copied from arena.ArenaCamera. D_CLOSE rows are {to forward, to aside, from forward, from aside}
     *  at D_CLOSE_Y high, looking D_CLOSE_AT up the chest; D_BEHIND is {back, aside, up, look ahead, look up, fov}. */
    private static final double[][] D_CLOSE = {{2.0, 2.0, 2.6, 2.6}, {1.4, 2.4, 1.9, 3.0}};
    private static final double D_CLOSE_Y = 1.6, D_CLOSE_AT = 1.45, D_CLOSE_FOV = 54, D_CLOSE_FOV_IN = 50;
    private static final double[] D_BEHIND = {3.4, 1.25, 2.3, 6.5, 1.9, 60};

    /** Picks the Dynamax shots for this player, as ArenaCamera.dynamaxBeats does: the close shot on their right, else their left,
     *  whichever path is clear of blocks with the chest in view; then the shot behind them over the right shoulder, closer in if that is
     *  blocked, else over the left. Returns a description for the log. */
    private static String pickShots(Minecraft mc, Run r) {
        String why = "the best there is: blocks in the way";
        boolean found = false;
        for (double sgn : new double[] {1, -1}) {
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
        for (double[] b : new double[][] {{1, 1}, {0.6, 1}, {1, -1}, {0.6, -1}}) {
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

    /** Where the ball is held when the Dynamax gesture couldn't start: in front of the chest. */
    private static Vec3 inFront(Run r) {
        return r.player.add(r.fwd.scale(0.55)).add(0, 1.1, 0);
    }

    /** Whether a camera at cam is outside blocks and can see to. */
    private static boolean clear(Minecraft mc, Vec3 cam, Vec3 to) {
        if (mc.level == null) return true;
        BlockPos bp = BlockPos.containing(cam);
        if (!mc.level.getBlockState(bp).getCollisionShape(mc.level, bp).isEmpty()) return false;
        return mc.level.clip(new ClipContext(cam, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty())).getType() == HitResult.Type.MISS;
    }

    /** Whether this entity's held items should be hidden: the local player's, until cut 2 (mixin.MaxCatchHandsMixin). */
    public static boolean hidesHands(int entity) {
        Run r = run;
        if (r == null) return false;
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && entity == mc.player.getId() && r.frame() < MaxCatch.CUT2;
    }

    /** Sets up the flight: a curve that leaves along the throw's motion (ctrl is half way out along it) and ends where the ball hangs.
     *  Its speed starts at the throw's own, so the ball doesn't crawl out of the hand, and falls off to nothing at the giant. */
    private static void flightSetUp(Run r) {
        Vec3 way = r.hover.subtract(r.from);
        double far = way.length(), d = Math.max(0.5, far * 0.5);
        Vec3 dir = r.motion.lengthSqr() > 1e-6 ? r.motion.normalize() : far > 1e-6 ? way.normalize() : r.fwd;
        r.ctrl = r.from.add(dir.scale(d));
        // the starting speed along the curve is 2 d u'(0), with u'(0) = k / (1 - e^(-k T)); solve for the k that gives the throw's speed
        double c = r.motion.length() / (2 * d), k = 0;
        if (c * FLIGHT_T > 1.0001) {
            k = c;
            for (int i = 0; i < 80; i++) k = c * (1 - Math.exp(-k * FLIGHT_T));
        }
        r.decay = k;
    }

    /** How far along its flight the ball is at frame f: 0 at the release, 1 at the giant. */
    private static double flightU(Run r, double f) {
        double t = Math.max(0, Math.min(FLIGHT_T, (f - RELEASE) / FPS));
        if (r.decay < 1e-4) return t / FLIGHT_T;
        return (1 - Math.exp(-r.decay * t)) / (1 - Math.exp(-r.decay * FLIGHT_T));
    }

    private static Vec3 flight(Run r, double f) {
        double u = flightU(r, f), a = 1 - u;
        return r.from.scale(a * a).add(r.ctrl.scale(2 * a * u)).add(r.hover.scale(u * u));
    }

    /** Called by SvRaidWinClient when the rewards arrive; ends the held last shot. */
    static void rewards() {
        Run r = run;
        if (r != null && !r.p.preview()) finish("the rewards are up");
    }

    private static void finish(String why) {
        Run r = run;
        run = null;
        Minecraft mc = Minecraft.getInstance();
        if (before != null) {
            mc.options.setCameraType(before);
            before = null;
        }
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
        // keep third person even if something (the battle ending, F5) switched back to first person
        if (mc.options.getCameraType().isFirstPerson()) {
            if (before == null) before = mc.options.getCameraType();
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        }
        double f = r.frame();
        if (f < MaxCatch.CUT2) face(mc, r);
        sounds(r, f);
        // the rocks push up out of the ground as the ball lands and stay until the den is left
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

    /** The part playing at frame f: 0 the throw, 1 to 3 a shake, 4 the result. */
    private static int part(Run r, double f) {
        if (f < MaxCatch.NAGE_END) return 0;
        for (int i = 0; i < r.p.shakes(); i++) if (f < r.shakeAt[i] + MaxCatch.SHAKE[i]) return i + 1;
        return 4;
    }

    /** Frame f counted from the start of its part. */
    private static double local(Run r, double f, int part) {
        return part == 0 ? f : part == 4 ? f - r.resultAt : f - r.shakeAt[part - 1];
    }

    private static void sounds(Run r, double f) {
        int part = part(r, f);
        double lf = local(r, f, part);
        if (part == 0) {
            // the Dynamax gesture's own sounds on its clock (ShowSounds' table)
            List<Map.Entry<String, double[]>> dyn = ShowSounds.dynamaxGestureSounds();
            for (int i = 0; i < dyn.size(); i++) {
                double due = START + (dyn.get(i).getValue()[0] - SKIP) * FPS;
                if (dyn.get(i).getValue()[0] < SKIP - 1e-6) continue;   // the band's call belongs to the skipped recall
                if (f >= due && r.heard.add(50 + i)) {
                    if (f - due > 0.3 * FPS) continue;   // as in ShowSounds, a cue this late is skipped
                    Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(
                            SoundEvent.createVariableRangeEvent(RaidDenPlus.id(dyn.get(i).getKey())), 1f, (float) dyn.get(i).getValue()[1]));
                }
            }
            for (int i = 0; i < NAGE_SOUNDS.length; i++) if (lf >= NAGE_SOUNDS[i][0] && r.heard.add(i)) SvRaidIntroClient.maxSfx("catch_nage" + NAGE_SOUNDS[i][1]);
        } else if (part <= 3) {
            if (lf >= SHAKE_SOUNDS[part - 1] && r.heard.add(100 + part)) SvRaidIntroClient.maxSfx("catch_shake");
        } else if (r.p.success()) {
            capture(r, f, (lf - S_CLICK) / FPS);
            // Sword's one success sound (1.9 s) carries the ball's shrink and ends on its click, which the ball's click lands on
            if (lf >= S_SOUND && r.heard.add(202)) {
                SvRaidIntroClient.maxSfx("catch_success");
                RaidDenPlus.LOGGER.debug("Max catch frame {}: Sword's success sound", (int) f);
            }
        } else if (lf >= FAILURE_SOUND && r.heard.add(300)) SvRaidIntroClient.maxSfx("catch_failure");
    }

    /** Plays Cobblemon's capture success (CAPTURE); since is seconds after the click. Each cue plays once. */
    private static void capture(Run r, double f, double since) {
        if (since < 0) return;
        Minecraft mc = Minecraft.getInstance();
        Ball b = ball(r, f);
        Vec3 at = r.ancient ? b.at().add(0, b.r(), 0) : b.at();
        String sound = r.ancient ? "poke_ball.capture_succeeded.ancient" : "poke_ball.capture_succeeded";
        if (since >= (r.ancient ? 0 : CAPTURE_SOUND) && r.heard.add(200)) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(
                    SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath("cobblemon", sound)), 1f, 1f));
        }
        Fx[] fx = r.ancient ? CAPTURE_ANCIENT : CAPTURE;
        for (int i = 0; i < fx.length; i++) {
            if (since < fx[i].at() || !r.heard.add(210 + i) || mc.level == null) continue;
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath("cobblemon", fx[i].id());
            boolean shown = SendOutFx.effect(id, at);
            RaidDenPlus.LOGGER.debug("Max catch frame {}: capture effect {} at ({}, {} across){}", (int) f, id, fmt(at),
                    f1(b.r() * 2), shown ? "" : " not found");
        }
    }

    /** The yaw in degrees that turns the ball's button towards dir. */
    private static double facing(Vec3 dir) {
        return Math.toDegrees(Math.atan2(-dir.x, -dir.z)) + FRONT_YAW;
    }

    private static Ball ball(Run r, double f) {
        int part = part(r, f);
        double lf = local(r, f, part);
        double restYaw = facing(groundCam(r).subtract(r.ground));
        if (part == 0) {
            if (f < RELEASE) {
                // in both hands: BattleAnims and BattleBall draw the gesture's ball, so ours is hidden and only tracked; if the gesture
                // couldn't start, ours is drawn in front of the chest at the gesture's size
                double u = (f - START) / FPS + SKIP, rad = r.big * DynamaxGesture.radius(u) / DynamaxGesture.BIG_R;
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
                // in flight: the same size all the way, tumbling forward and slowing with the flight
                double u = flightU(r, f);
                return new Ball(flight(r, f), r.big, facing(r.fwd), -1080 * u, 0, true);
            }
            if (f < FALL) return new Ball(r.hover.add(0, 0.04 * Math.sin((f - ARRIVE) / FPS * 3), 0), r.big, facing(r.fwd), 0, 0, true);
            if (f < LAND) {
                double u = (f - FALL) / (LAND - FALL);
                Vec3 flat = lerp(r.hover, r.ground, Motion.smooth(u));
                double y = r.hover.y + (r.ground.y - r.hover.y) * u * u;
                double turn = Motion.smooth(Math.min(1, (f - INTO_BALL) / 40.0));
                return new Ball(new Vec3(flat.x, y, flat.z), r.big, lerpAngle(facing(r.fwd), restYaw, turn), 360 * Motion.smooth(u), 0, true);
            }
            double s = (f - LAND) / 12;
            double hop = s > 0 && s < 1 ? 0.12 * r.big * 4 * s * (1 - s) : 0;
            return new Ball(r.ground.add(0, hop, 0), r.big, restYaw, 0, 0, true);
        }
        if (part <= 3) {
            // the ball's own shake track (eg_hokaku_0N_yure0N_m: its origin's offset and X Y Z turns in degrees, in the game's frame)
            double[] t = row(balls == null ? null : balls.get("shake" + part), lf);
            Vec3 move = map(r, t[0], t[1], t[2]).scale(r.k);
            return new Ball(r.ground.add(move), r.big, restYaw + t[4], -t[3], -t[5], true);
        }
        if (r.p.success()) {
            double[] t = row(balls == null ? null : balls.get("success"), lf);
            double size = lf < S_SHRINK_FROM ? r.big : lf < S_SHRINK_TO ? r.big + (SMALL - r.big) * Motion.smooth((lf - S_SHRINK_FROM) / (S_SHRINK_TO - S_SHRINK_FROM)) : SMALL;
            Vec3 move = map(r, t[0], 0, t[2]).scale(r.k);
            return new Ball(r.feet.add(0, size, 0).add(move), size, restYaw + t[4], -t[3], -t[5], true);
        }
        return new Ball(r.ground, r.big, restYaw, 0, 0, lf < 3);
    }

    /** This frame's shot for RaidFxCameraMixin (through SvRaidFxClient.view), or null when no capture is playing. */
    static SvRaidFxClient.@Nullable View view(float partial) {
        Run r = run;
        if (r == null) return null;
        double f = r.frame();
        Cam c = camera(r, f, ball(r, f));
        r.lens = c.lens();
        r.lastCam = c;
        return SvRaidFxClient.look(c.at(), c.at().add(c.way().scale(10)));
    }

    /** The shot's vertical field of view in degrees. */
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
                // move half way in as the giant goes in, so the ball doesn't shrink to a few pixels in an empty sky
                Cam c = sword(r, "cut3", f - MaxCatch.CUT3, r.hover);
                double in = Motion.smooth((f - ABSORB) / (INTO_BALL + 20 - ABSORB));
                Vec3 at = lerp(c.at(), r.hover.add(c.at().subtract(r.hover).scale(0.5)), in);
                // then ride down with the falling ball so it stays the same size until cut 4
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
            // Sword's cut 4 waits on the ground for the ball; this one opens on it still falling and settles to Sword's aim as it lands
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

    /** Converts Sword's x, y, z (across, up, out) to the world: across is the player's right, out is back towards the player. */
    private static Vec3 map(Run r, double x, double y, double z) {
        return r.side.scale(x).add(0, y, 0).add(r.fwd.scale(-z));
    }

    private static Vec3 turn(Vec3 v, double degrees) {
        if (degrees == 0) return v;
        double c = Math.cos(Math.toRadians(degrees)), s = Math.sin(Math.toRadians(degrees));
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

    /** One of Sword's shots round the ball, anchored where the ball is in that cut, at Run.k blocks per metre. */
    private static Cam sword(Run r, String key, double lf, Vec3 anchor) {
        Shot s = shots == null ? null : shots.get(key);
        double k = r.k * BACK.getOrDefault(key, 1.0);
        double t = turnFor(r, key, s, anchor, k, k);
        double[] row = row(s, lf);
        return new Cam(place(r, row, anchor, t, k, k), way(r, row, t), row[7]);
    }

    /** Where the ground shots' camera stands; the ball on the ground turns to face it. */
    private static Vec3 groundCam(Run r) {
        if (r.groundCam == null) {
            r.groundCam = sword(r, "cut4", 0, r.ground).at();
        }
        return r.groundCam;
    }

    /** The failure shot (eg_hokaku_06_failure00 after no shake, _07_failure01 after some): Sword's pull-back along the ground at the
     *  den's scale, stopped short of blocks, looking at where the ball was. */
    private static Cam failure(Run r, double lf) {
        String key = r.p.shakes() == 0 ? "fail0" : "fail1";
        Shot s = shots == null ? null : shots.get(key);
        double t = turnFor(r, key, s, r.ground, MaxRaidOpening.SCALE, MaxRaidOpening.RISE);
        double[] row = row(s, lf);
        Vec3 cam = place(r, row, r.ground, t, MaxRaidOpening.SCALE, MaxRaidOpening.RISE);
        Vec3 aim = r.ground.add(0, 1.2, 0);
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null) {
            HitResult hit = mc.level.clip(new ClipContext(aim, cam, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty()));
            if (hit.getType() != HitResult.Type.MISS) {
                Vec3 back = cam.subtract(aim);
                double keep = Math.max(3, hit.getLocation().distanceTo(aim) - 0.6);
                cam = aim.add(back.normalize().scale(keep));
            }
        }
        Vec3 way = r.ground.add(0, 2.5, 0).subtract(cam);
        return new Cam(cam, way.lengthSqr() < 1e-6 ? r.fwd : way.normalize(), row[7]);
    }

    /** The Dynamax close shot (as ArenaCamera.dynamaxBeats): in front of and to the side of the player while the ball grows, pushing in
     *  on the chest as the field of view narrows a little. */
    private static Cam dynamaxClose(Run r, double f) {
        double u = Motion.smooth((f - START) / Math.max(30, G_GROWN - START));
        Vec3 cam = lerp(r.closeFrom, r.closeTo, u);
        Vec3 to = r.closeAt.subtract(cam);
        return new Cam(cam, to.lengthSqr() < 1e-6 ? r.fwd.scale(-1) : to.normalize(), D_CLOSE_FOV + (D_CLOSE_FOV_IN - D_CLOSE_FOV) * u);
    }

    /** The Dynamax shot over the player's shoulder during the throw (as ArenaCamera.dynamaxBeats), looking ahead; from the release it
     *  turns to follow the ball. */
    private static Cam dynamaxBehind(Run r, double f, Ball b) {
        Vec3 at = r.behindAt;
        if (f >= RELEASE) at = lerp(at, b.at(), Motion.smooth((f - RELEASE) / 14));
        Vec3 to = at.subtract(r.behind);
        return new Cam(r.behind, to.lengthSqr() < 1e-6 ? r.fwd : to.normalize(), D_BEHIND[5]);
    }

    /** A shot's turn round the ball, worked out once per shot: the first of TURNS that passes every check across the shot, else the
     *  one with the fewest failures. */
    private static double turnFor(Run r, String key, @Nullable Shot s, Vec3 anchor, double across, double up) {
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
        RaidDenPlus.LOGGER.debug("Max catch shot {}: {}{}", key, best == 0 ? "as it is" : "turned " + (int) best + " degrees round the ball",
                fewest > 0 && bestWhy != null ? " (best available: " + bestWhy + ")" : "");
        return best;
    }

    /** Why a camera position won't do, or null if it will: inside a block, a block between it and the ball, inside the giant (cut 2,
     *  while the giant is whole), or the player in frame. Other Pokémon don't move the shot; hides() hides any that would fill it. */
    private static @Nullable String unusable(Minecraft mc, Run r, Vec3 cam, Vec3 way, double lens, Vec3 ball, boolean giantWhole) {
        if (mc.level == null || mc.player == null) return null;
        BlockPos bp = BlockPos.containing(cam);
        if (!mc.level.getBlockState(bp).getCollisionShape(mc.level, bp).isEmpty()) return "in a block";
        if (mc.level.clip(new ClipContext(cam, ball, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty())).getType() != HitResult.Type.MISS)
            return "a block before the ball";
        if (giantWhole && Math.hypot(cam.x - r.feet.x, cam.z - r.feet.z) < r.width * 0.5 + 0.5 && cam.y < r.feet.y + r.height) return "inside the giant";
        if (showsPlayer(cam, way, lens, mc.player.position())) return "shows the own trainer";
        return null;
    }

    /** Why another Pokémon spoils a shot, or null: the camera is inside it, or it takes up a quarter of the frame's height or more
     *  anywhere in the picture. Its box is the size it is drawn (the largest of SvRaidIntroClient's drawn size, MaxGlow's highest point
     *  and its hitbox), since a Dynamaxed Pokémon is drawn far bigger than its hitbox. */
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
        // sample a grid through the box, not just its corners: a big one close by can fill a side with every corner off screen
        for (int ix = 0; ix <= 6 && !seen; ix++)
            for (int iy = 0; iy <= 8 && !seen; iy++)
                for (int iz = 0; iz <= 6 && !seen; iz++) {
                    Vec3 pt = new Vec3(box.minX + box.getXsize() * ix / 6, box.minY + box.getYsize() * iy / 8, box.minZ + box.getZsize() * iz / 6);
                    double d = pt.distanceTo(cam);
                    if (d > 0.1 && size / d >= 0.25 * frameH && inFrame(cam, way, lens, pt, 1.0)) seen = true;
                }
        if (seen) return "a Pokémon in the shot (" + name + ", " + String.format(Locale.ROOT, "%.0f", h) + " high)";
        return null;
    }

    /** Whether the player standing at feet is in the picture from cam looking along way, with a small margin. */
    private static boolean showsPlayer(Vec3 cam, Vec3 way, double lens, Vec3 feet) {
        for (double h : new double[]{0.1, 0.9, 1.8})
            for (double[] o : new double[][]{{0, 0}, {0.35, 0.35}, {-0.35, -0.35}, {0.35, -0.35}, {-0.35, 0.35}})
                if (inFrame(cam, way, lens, feet.add(o[0], h, o[1]), 1.08)) return true;
        return false;
    }

    /** Whether a point is in the picture; over scales the edges outwards. */
    private static boolean inFrame(Vec3 cam, Vec3 way, double lens, Vec3 point, double over) {
        Vec3 f = way.normalize(), right = f.cross(new Vec3(0, 1, 0));
        if (right.lengthSqr() < 1e-6) right = new Vec3(1, 0, 0);
        right = right.normalize();
        Vec3 up = right.cross(f).normalize();
        double tv = Math.tan(Math.toRadians(lens) / 2) * over, th = tv * aspect();
        Vec3 d = point.subtract(cam);
        double along = d.dot(f);
        if (along <= 0.05 || d.length() > 96) return false;
        return Math.abs(d.dot(right)) / along < th && Math.abs(d.dot(up)) / along < tv;
    }

    private static double aspect() {
        var w = Minecraft.getInstance().getWindow();
        return w.getScreenHeight() > 0 ? (double) w.getScreenWidth() / w.getScreenHeight() : 16.0 / 9.0;
    }

    /** Whether this is the capture's Pokémon. */
    static boolean owns(Entity e) {
        Run r = run;
        return r != null && e.getId() == r.p.entity();
    }

    /** For RaidFxHideMixin: whether to skip drawing this entity. The giant is hidden once it is inside the ball. */
    public static boolean hides(Entity e) {
        Run r = run;
        if (r == null) return false;
        if (e.getId() == r.p.entity()) return r.frame() >= INTO_BALL;
        // Cobblemon's own thrown ball, in case it shows for a tick before the server removes it
        if (e instanceof EmptyPokeBallEntity thrown && thrown.getOwner() == Minecraft.getInstance().player) return true;
        // as a last resort, hide any other Pokémon that would fill the picture, such as the player's own Dynamaxed Pokémon standing
        // beside them (as SvRaidFxClient.blocks does for the raid's own scenes)
        Cam c = r.lastCam;
        if (!(e instanceof PokemonEntity p) || c == null) return false;
        if (r.hidden.contains(e.getId())) return true;   // stays hidden to the end, so it doesn't pop in and out between shots
        String why = spoils(p, c.at(), c.way(), c.lens());
        if (why != null && r.hidden.add(e.getId())) {
            RaidDenPlus.LOGGER.debug("Max catch frame {}: {} left out of the picture while it would fill it ({})", (int) r.frame(), p.getName().getString(), why);
        }
        return why != null;
    }

    /** For RaidFxHideMixin: keeps drawing the giant while it is drawn in, even off screen, since its box stays put while it is drawn
     *  at the ball. */
    public static boolean shows(Entity e) {
        Run r = run;
        if (r == null || e.getId() != r.p.entity()) return false;
        double f = r.frame();
        return f >= ABSORB && f < INTO_BALL;
    }

    /** For svwin.MaxCatchPullMixin while the giant is drawn in: {ball offset from its feet x, y, z, scale}, or null. */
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

    /** The giant's drawn scale while it goes in (c03c_absorb to c03c_catch_intoball01). */
    private static double shrink(double f) {
        if (f < ABSORB) return 1;
        double u = Math.min(1, (f - ABSORB) / (INTO_BALL - ABSORB));
        return Math.max(0.001, 1 - u * u * (3 - 2 * u));
    }

    /** For MaxGlow.of: the giant's halo as {rgb, brightness}, or null for its normal one. Red as the pull starts, pink while it shines,
     *  then red as it goes in. */
    static float @Nullable [] halo(Entity e) {
        Run r = run;
        if (r == null || e.getId() != r.p.entity()) return null;
        double f = r.frame();
        if (f < SUCK || f >= INTO_BALL) return null;
        if (f < SHINE) return new float[]{RED, (float) (1 + 0.4 * Motion.smooth((f - SUCK) / 40))};
        if (f < ABSORB) return new float[]{PINK, (float) (1.4 + 0.4 * Motion.smooth((f - SHINE) / 16))};
        return new float[]{RED, 1.8f};
    }

    /** For RaidGlowDrawMixin: the giant's body colour (ARGB, multiplied into its texture), shifting to pink through the shine and red as
     *  it goes in. Multiplying can only darken or tint. */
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
        int a = color >>> 24, cr = color >> 16 & 255, cg = color >> 8 & 255, cb = color & 255;
        return a << 24 | cr << 16 | (int) Math.round(cg * g) << 8 | (int) Math.round(cb * b);
    }

    /** Draws Cobblemon's ball model centred at at, turned by yaw, then pitch, then roll, at a model scale. open holds the bones' turns
     *  ({ball, bottom, lid} in degrees, as BattleBall.world takes them), or null when shut. giant draws it in battleanim.GiantBall's
     *  look, its texture and energy layers opening with the halves. */
    public interface BallDraw {
        void draw(PokeBall ball, boolean giant, Vec3 at, double yaw, double pitch, double roll, double scale, double @Nullable [] open);
    }

    /** The ball opening in midair while it draws the giant in, using Cobblemon's open, open_idle and shut keyframes from
     *  poke_ball.animation.json ({seconds, ball, bottom, lid} in degrees about x, linear between keys). It opens at OPEN and shuts at
     *  INTO_BALL. The numbers are kept here because the ball isn't a posable entity: Cobblemon resolves open_idle's q.anim_time
     *  through an entity's own Molang runtime. */
    private static final double[][] OPEN_KEYS = {{0, 0, 0, 0}, {0.0833, 15, -5, 5}, {0.1667, -10, 50, -100}, {0.2083, -1.9, 55, -105},
            {0.3333, 22.5, 43, -84}, {0.4167, 22.5, 35, -70}};
    private static final double[][] SHUT_KEYS = {{0, 22.5, 35, -70}, {0.0833, 7.5, 40, -80}, {0.125, 0, 17.5, -39}, {0.1667, 0, -5, 2.5}, {0.2083, 0, 0, 0}};

    /** The ball's open turns at frame f, or null when shut. */
    private static double @Nullable [] open(double f) {
        if (f < OPEN || f >= INTO_BALL + 0.2083 * FPS) return null;
        if (f >= INTO_BALL) return keyed(SHUT_KEYS, (f - INTO_BALL) / FPS);
        double s = (f - OPEN) / FPS;
        if (s < 0.4167) return keyed(OPEN_KEYS, s);
        // open_idle: the lid and ball sway slightly (Cobblemon's Molang, q.anim_time in seconds, sines in degrees)
        double a = s - 0.4167;
        return new double[] {22.5 - Math.sin(Math.toRadians(a * 900)) * 0.4 - Math.sin(Math.toRadians(a * 90)) * 2, 35,
                -70 + Math.sin(Math.toRadians(a * 900)) * 0.6 + Math.sin(Math.toRadians(a * 90)) * 3};
    }

    private static double[] keyed(double[][] keys, double s) {
        for (int i = 1; i < keys.length; i++) {
            if (s > keys[i][0]) continue;
            double u = (s - keys[i - 1][0]) / (keys[i][0] - keys[i - 1][0]);
            return new double[] {keys[i - 1][1] + (keys[i][1] - keys[i - 1][1]) * u, keys[i - 1][2] + (keys[i][2] - keys[i - 1][2]) * u,
                    keys[i - 1][3] + (keys[i][3] - keys[i - 1][3]) * u};
        }
        double[] last = keys[keys.length - 1];
        return new double[] {last[1], last[2], last[3]};
    }

    public static boolean drawing() {
        return run != null && !drawFailed;
    }

    /** Draws this frame's ball and effects as quads in world coordinates. */
    public static void draw(TransformStreaks.Sink out, Vec3 cam, Vec3 eyeRight, Vec3 eyeUp, BallDraw drawBall) {
        Run r = run;
        if (r == null) return;
        try {
            drawAll(r, out, cam, eyeRight, eyeUp, drawBall);
        } catch (RuntimeException e) {
            drawFailed = true;
            RaidDenPlus.LOGGER.warn("Max catch drawing failed; the ball and its effects are turned off", e);
        }
    }

    private static void drawAll(Run r, TransformStreaks.Sink out, Vec3 camV, Vec3 eyeRightV, Vec3 eyeUpV, BallDraw drawBall) {
        double f = r.frame(), t = (System.nanoTime() - r.start) / 1e9;
        int part = part(r, f);
        double lf = local(r, f, part);
        Ball b = ball(r, f);
        double[] eye = xyz(camV), er = xyz(eyeRightV), eu = xyz(eyeUpV), at = xyz(b.at());
        long seed = r.start;
        if (b.shown()) {
            // the Dynamax ball (LOOK in battleanim.GiantBall's look, its energy layers opening with the halves) throughout and nothing
            // round it, through the shrink after a success, then the thrown ball again
            boolean back = part == 4 && r.p.success() && lf >= S_SHRINK_TO;
            // only drawn before the release when the gesture couldn't start: the thrown ball until it starts to grow, as in BattleAnims
            boolean notYet = part == 0 && f < RELEASE && DynamaxGesture.grown((f - START) / FPS + SKIP) < 0.04;
            double[] open = part == 0 ? open(f) : null;
            drawBall.draw(back || notYet ? r.ball : LOOK, !(back || notYet), b.at(), b.yaw(), b.pitch(), b.roll(), b.r() / BattleBall.MIDDLE, open);
        }
        if (part == 0) {
            // the giant drawn in as red energy: the capture itself, not an effect round the ball
            if (f >= SUCK && f < INTO_BALL) {
                double strength = f < SHINE ? 0.35 + 0.25 * Motion.smooth((f - SUCK) / 40) : f < ABSORB ? 0.6 + 0.4 * Motion.smooth((f - SHINE) / 30)
                        : 1 - Motion.smooth((f - (INTO_BALL - 14)) / 14);
                MaxCatchFx.stream(out, starts(r, f, b.at()), at, 0.2 + 0.01 * r.height, t, strength, seed + 3, eye, er, eu);
            }
        } else if (part == 4 && !r.p.success()) {
            MaxCatchFx.breakOut(out, at, r.big, lf / FPS, seed + 20, er, eu);
        }
    }

    /** Where the red energy leaves the giant now: points on its side facing the ball, scaled with the giant as it shrinks onto it. */
    private static double[][] starts(Run r, double f, Vec3 ball) {
        double s = shrink(f);
        int n = 12;
        double[][] out = new double[n][];
        Vec3 toBall = ball.subtract(r.feet).multiply(1, 0, 1);
        for (int k = 0; k < n; k++) {
            double az = 2 * Math.PI * (k + 0.37 * hash(r.start, k)) / n, up = 0.15 + 0.8 * hash(r.start + 1, k);
            double rad = r.width * 0.35 * (0.5 + 0.5 * hash(r.start + 2, k));
            Vec3 p = r.feet.add(Math.cos(az) * rad, r.height * up, Math.sin(az) * rad);
            if (toBall.lengthSqr() > 1e-6 && p.subtract(r.feet).multiply(1, 0, 1).dot(toBall) < 0) p = p.add(toBall.normalize().scale(rad * 0.9));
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
