package dev.raiddenplus.compat;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battleanim.BattleAnims;
import dev.raiddenplus.battleanim.Motion;
import dev.raiddenplus.battleanim.gestures.Gestures;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * A Max raid's opening, following Pokémon Sword's raid intro (sequence ee326, 531 frames at 60 a second) in place of the Tera raid's
 * shots before the throws. SvRaidIntroClient plays it first, then carries on with its own timeline from the line shot (frame 402),
 * so every later beat is the Tera raid's, SvRaidIntro.MAX_LATER seconds later.
 * <ul>
 * <li>Camera: the game's path (max_raid/opening_camera.json): close on the first trainer's boots from the boss's side, up to their
 *     face, round past the outermost trainer at waist height, then behind the line and back along the ground. It is placed from the
 *     first trainer (the game's TR_1) at SCALE blocks per metre along the ground and RISE up, since Minecraft's trainers are taller,
 *     and mirrored, because the game's two-trainer side is on the other side here. From frame 250 to 300 its tilt and field of view
 *     ease to fit the whole giant, whatever its height.</li>
 * <li>The trainers take their battle stance with a clenched fist (gestures.ReadyGesture, for the game's ba_g_combine01), one after
 *     another from frame 13, every 14 frames.</li>
 * <li>The boss is a giant from the start (SvRaidIntro sets its look as the intro begins). It roars at SvRaidIntro.MAX_ROAR (its cry
 *     layered loud with a long echo round the den, MaxCryEcho.bossRoar, the moment it is first seen), white
 *     lines streak in from the screen's edges from 377 to 398, the shout's wind comes off it at 400 and the camera shakes from 403
 *     to 429 (SvRaidStageFx.opening).</li>
 * </ul>
 */
final class MaxRaidOpening {
    static final double LENGTH = SvRaidIntro.MAX_OPENING, FADE = 15, ZOOM = 377, ZOOM_END = 398, SHOUT = 400, SHOUT_END = 434, SHAKE = 403, SHAKE_END = 429;
    /** Frames: the first trainer's fist, and the gap between one trainer's and the next. */
    private static final double READY = 13, READY_GAP = 14;
    /** Blocks per game metre along the ground, and up. */
    static final double SCALE = 1.2, RISE = 1.3;
    /** The game's first trainer in metres: across, and out from the boss. */
    private static final double TR_ACROSS = -0.21, TR_OUT = 8.49;
    /** The final framing: the frame's bottom edge in degrees, the boss's top including its clouds (as a share of its height), where
     *  that top sits up the frame, the field of view limits, and the frames over which it eases in. */
    private static final double BOTTOM = -4, CLOUDS = 1.15, TOP_AT = 0.88, LENS_LEAST = 31, LENS_MOST = 54, FIT = 250, FITTED = 300;

    private MaxRaidOpening() {
    }

    /** A camera shot: position, look-at point (10 blocks away), field of view in degrees and roll in radians. */
    record Shot(Vec3 cam, Vec3 look, double lens, float roll) {
    }

    private static double @Nullable [][] rows;
    private static int step = 5;
    private static boolean tried;

    /** Whether the camera path loaded (read once); without it the Tera raid's intro plays instead. */
    static boolean ready() {
        if (tried) return rows != null;
        tried = true;
        try (InputStreamReader in = new InputStreamReader(Minecraft.getInstance().getResourceManager().open(RaidDenPlus.id("max_raid/opening_camera.json")), StandardCharsets.UTF_8)) {
            JsonObject json = JsonParser.parseReader(in).getAsJsonObject();
            step = json.get("step").getAsInt();
            JsonArray list = json.getAsJsonArray("rows");
            double[][] read = new double[list.size()][8];
            for (int i = 0; i < read.length; i++) for (int j = 0; j < 8; j++) read[i][j] = list.get(i).getAsJsonArray().get(j).getAsDouble();
            if (step < 1 || (read.length - 1) * step < LENGTH - 1) throw new IllegalStateException(read.length + " rows of " + step + " frames");
            rows = read;
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read the Max raid opening camera; using the Tera raid intro", e);
        }
        return rows != null;
    }

    private static final List<Integer> LINE = new ArrayList<>();
    private static int readied;
    private static boolean roared;

    static void begin() {
        LINE.clear();
        readied = 0;
        roared = false;
    }

    /** Sets the line's trainers (entity ids), ordered by distance from the first trainer's spot. */
    static void line(List<Integer> ids, Vec3 first) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !LINE.isEmpty()) return;
        LINE.addAll(ids);
        LINE.sort(Comparator.comparingDouble(id -> {
            Entity e = mc.level.getEntity(id);
            return e == null ? Double.MAX_VALUE : e.position().distanceToSqr(first);
        }));
        // everyone takes their battle stance before the white fades, so nobody snaps into it on the first shot; the fists still come
        // one after another
        BattleAnims.introStance(new ArrayList<>(LINE));
        RaidDenPlus.LOGGER.debug("Max raid opening with {} trainers", LINE.size());
    }

    /** Called each client tick of the opening, at frame o; boss is the boss's entity id. */
    static void tick(double o, int boss) {
        Minecraft mc = Minecraft.getInstance();
        if (!roared && o >= SvRaidIntro.MAX_ROAR && mc.level != null) {
            roared = true;
            MaxCryEcho.bossRoar(mc.level.getEntity(boss));
        }
        while (readied < LINE.size() && o >= READY + READY_GAP * readied) {
            int id = LINE.get(readied++);
            BattleAnims.introStance(List.of(id));
            BattleAnims.transform(id, -1, Gestures.READY);
            RaidDenPlus.LOGGER.debug("Max raid opening: trainer {} of {} ready (frame {})", readied, LINE.size(), (int) o);
        }
    }

    /** The shot at frame o, given the boss's feet and drawn height, the line's floor height, the first trainer's position and the
     *  direction from the line to the boss. */
    static Shot shot(double o, Vec3 boss, double height, double floor, Vec3 first, Vec3 forward) {
        double[] s = sample(o);
        Vec3 across = new Vec3(forward.z, 0, -forward.x);   // to the players' left, mirroring the game
        Vec3 cam = new Vec3(first.x, floor, first.z).add(across.scale((s[0] - TR_ACROSS) * SCALE)).add(forward.scale(-(s[2] - TR_OUT) * SCALE))
                .add(0, s[1] * RISE, 0);
        Vec3 flat = across.scale(s[3]).add(forward.scale(-s[5]));
        double pitch = Math.toDegrees(Math.atan2(s[4] * RISE, flat.length() * SCALE)), lens = s[7];
        flat = flat.normalize();
        // at the end, frame everything from the trainers' feet to the giant's top
        double w = Motion.smooth((o - FIT) / (FITTED - FIT));
        if (w > 0) {
            double top = Math.toDegrees(Math.atan2(boss.y + height * CLOUDS - cam.y, Math.max(1, Math.hypot(boss.x - cam.x, boss.z - cam.z))));
            double fit = Mth.clamp((top - BOTTOM) / TOP_AT, LENS_LEAST, LENS_MOST);
            lens = Mth.lerp(w, lens, fit);
            pitch = Mth.lerp(w, pitch, BOTTOM + fit / 2);
        }
        double p = Math.toRadians(pitch);
        Vec3 look = cam.add(flat.scale(10 * Math.cos(p))).add(0, 10 * Math.sin(p), 0);
        if (o >= SHAKE) look = look.add(SvRaidIntroClient.shake(o, SHAKE, SHAKE_END, 0.08 + 0.16 * (SHAKE_END - o) / (SHAKE_END - SHAKE), across));
        return new Shot(cam, look, lens, (float) -s[6]);
    }

    /** The path at frame o, interpolated through its samples (Catmull-Rom). */
    private static double[] sample(double o) {
        double[][] r = rows;
        double at = Mth.clamp(o / step, 0, r.length - 1);
        int i = Math.min((int) at, r.length - 2);
        double u = at - i;
        double[] a = r[Math.max(0, i - 1)], b = r[i], c = r[i + 1], d = r[Math.min(r.length - 1, i + 2)], out = new double[8];
        for (int j = 0; j < 8; j++) {
            out[j] = 0.5 * (2 * b[j] + (c[j] - a[j]) * u + (2 * a[j] - 5 * b[j] + 4 * c[j] - d[j]) * u * u + (3 * b[j] - a[j] - 3 * c[j] + d[j]) * u * u * u);
        }
        return out;
    }
}
