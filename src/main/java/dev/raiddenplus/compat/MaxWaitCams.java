package dev.raiddenplus.compat;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * A Max raid's battle camera while players choose their moves: Sword's 39 raid camera shots (max_raid/wait_cameras.json),
 * each played once in shuffled order.
 * <p>The shots are in metres round the raid's centre, placed at SCALE blocks a metre along the ground and RISE up, as in
 * MaxRaidOpening, and kept at least FLOOR above the ground. A shot is skipped if it would pass through a block or the
 * player's Pokémon, go inside the boss or show the player's own character. Anyone else in the way isn't drawn
 * (RaidClearView). If no shot works, SvRaidIntroClient's own is used.
 * <p>A boss taller than Sword's (TALL_SWORD) scales every shot up to match.
 */
final class MaxWaitCams {
    static final double SCALE = MaxRaidOpening.SCALE, RISE = MaxRaidOpening.RISE, FLOOR = 1.0, CLEAR = 1.5;
    /** The closest a shot may come to the boss's centre, in boss heights. */
    static final double NEAREST = 1.1;
    /** The highest a shot may go above the boss's feet; MaxDenRenderer's storm layers start a little above this. */
    static final double HIGHEST = 30;
    /** Sword's boss in blocks: 13.3 m at RISE blocks a metre. */
    static final double TALL_SWORD = 13.3 * RISE;
    /** The player's own Pokémon may not stand between a shot and the boss when it is drawn at least this tall (blocks). */
    static final double OWN_GIANT = 3;
    private static final double FPS = 60;

    private record Cam(String name, int frames, int step, double[][] rows) {
    }

    private static @Nullable List<Cam> cams;
    private static final List<Integer> ORDER = new ArrayList<>();
    private static int next;
    private static @Nullable Cam playing;
    private static long startedAt;
    private static double pickedFor;
    private static double size = 1;
    private static double lens = -1;
    /** When the shot's path was last cleared of people, and how often that is repeated (nanoseconds). */
    private static long clearedAt;
    private static final long CLEAR_EVERY = 500_000_000L;
    /** Shots and reasons already logged as skipped, so each is logged once. */
    private static final Set<String> SKIPS_LOGGED = new HashSet<>();

    private MaxWaitCams() {
    }

    private static List<Cam> cams() {
        if (cams != null) return cams;
        List<Cam> read = new ArrayList<>();
        try (InputStreamReader in = new InputStreamReader(Minecraft.getInstance().getResourceManager().open(RaidDenPlus.id("max_raid/wait_cameras.json")), StandardCharsets.UTF_8)) {
            JsonObject json = JsonParser.parseReader(in).getAsJsonObject();
            int step = json.get("step").getAsInt();
            for (JsonElement e : json.getAsJsonArray("cameras")) {
                JsonObject c = e.getAsJsonObject();
                JsonArray rows = c.getAsJsonArray("rows");
                double[][] r = new double[rows.size()][];
                double lastLens = 50;
                for (int i = 0; i < r.length; i++) {
                    JsonArray a = rows.get(i).getAsJsonArray();
                    r[i] = new double[8];
                    for (int k = 0; k < 8; k++) r[i][k] = a.get(k).getAsDouble();
                    if (r[i][7] < 5) r[i][7] = lastLens;   // an animated lens reads 0 on its first frames; keep the previous value
                    lastLens = r[i][7];
                }
                read.add(new Cam(c.get("name").getAsString(), c.get("frames").getAsInt(), step, r));
            }
            RaidDenPlus.LOGGER.debug("Loaded {} Max raid battle camera shots", read.size());
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.error("Couldn't read the Max raid battle cameras", e);
        }
        cams = read;
        return read;
    }

    /** The field of view in degrees of the shot playing, or -1 when none is (for SvRaidIntroClient.battleLens). */
    static double lens() {
        return playing == null ? -1 : lens;
    }

    /** Called for another battle or scene, so the next battle starts on a new shot. */
    static void reset() {
        playing = null;
        lens = -1;
    }

    /**
     * This frame's camera as {position, look-at point, (roll, 0, 0)}, given the boss's feet, the flat direction from the player's
     * Pokémon to the boss, and the player's Pokémon. Returns null when no shot can be used, so the caller uses its own.
     */
    static @Nullable Vec3[] rig(Minecraft mc, Vec3 boss, Vec3 forward, @Nullable PokemonEntity boss3d, PokemonEntity own) {
        List<Cam> all = cams();
        if (all.isEmpty() || mc.level == null || mc.player == null) return null;
        long now = System.nanoTime();
        Cam c = playing;
        if (c != null && (now - startedAt) / 1e9 * FPS >= c.frames() - 1) c = null;
        // pick a new shot if the player's Pokémon has grown since (a Dynamax), or the camera could end up inside it
        if (c != null && Math.abs(own.getBbHeight() - pickedFor) > 0.2 * Math.max(1, pickedFor)) {
            RaidDenPlus.LOGGER.debug("Battle camera rw_{} dropped: own Pokémon grew from {} to {} high", c.name(),
                    String.format(Locale.ROOT, "%.1f", pickedFor), String.format(Locale.ROOT, "%.1f", own.getBbHeight()));
            c = null;
        }
        boolean cut = c == null;
        if (cut) {
            RaidClearView.cut();
            size = sizeFor(boss3d);
            c = pick(mc, all, boss, forward, boss3d, own);
            playing = c;
            pickedFor = own.getBbHeight();
            startedAt = now;
            if (c == null) {
                lens = -1;
                return null;
            }
            RaidDenPlus.LOGGER.debug("Battle camera rw_{} ({} s, scaled {}x)", c.name(), String.format(Locale.ROOT, "%.1f", c.frames() / FPS),
                    String.format(Locale.ROOT, "%.2f", size));
        }
        double f = Math.min(c.frames() - 1, (now - startedAt) / 1e9 * FPS);
        double[] s = sample(c, f);
        lens = s[7];
        Vec3 cam = place(boss, forward, s, boss.y);
        Vec3 way = level(way(forward, s));
        List<RaidClearView.Spot> path = new ArrayList<>();
        if (cut || now - clearedAt > CLEAR_EVERY) {   // repeated for Pokémon sent out during the shot
            clearedAt = now;
            for (int i = (int) (f / c.step()); i < c.rows().length; i++) {
                double[] at = c.rows()[i];
                path.add(new RaidClearView.Spot(place(boss, forward, at, boss.y), level(way(forward, at)), at[7]));
            }
        }
        RaidClearView.look(mc, path, true, boss, bossTop(boss3d), boss3d, own);
        return new Vec3[]{cam, cam.add(way.scale(10)), new Vec3(s[6], 0, 0)};
    }

    /** The steepest a shot may look up. Sword's low shots at the giant come out about 29 degrees up here, which looks too steep. */
    static final double MOST_UP = Math.toRadians(14);

    private static Vec3 level(Vec3 way) {
        double flat = Math.sqrt(way.x * way.x + way.z * way.z);
        if (flat < 1e-6 || way.y <= flat * Math.tan(MOST_UP)) return way;
        return new Vec3(way.x, flat * Math.tan(MOST_UP), way.z).normalize();
    }

    private static Vec3 across(Vec3 forward) {
        return new Vec3(forward.z, 0, -forward.x);   // the game's across, mirrored as in MaxRaidOpening
    }

    /** Converts the game's position s to the world. out is towards the trainers (against forward). */
    private static Vec3 place(Vec3 boss, Vec3 forward, double[] s, double floor) {
        Vec3 p = boss.add(across(forward).scale(s[0] * SCALE * size)).add(forward.scale(-s[2] * SCALE * size));
        return new Vec3(p.x, Math.max(floor + FLOOR, boss.y + s[1] * RISE * size), p.z);
    }

    private static double bossTop(@Nullable PokemonEntity boss3d) {
        return boss3d == null ? 10 : Math.max(2, RaidCamClient.height(boss3d));
    }

    /** The boss's height over Sword's boss's, never below 1. */
    private static double sizeFor(@Nullable PokemonEntity boss3d) {
        return boss3d == null ? 1 : Math.max(1, bossTop(boss3d) / TALL_SWORD);
    }

    private static Vec3 way(Vec3 forward, double[] s) {
        Vec3 w = across(forward).scale(s[3] * SCALE).add(forward.scale(-s[5] * SCALE)).add(0, s[4] * RISE, 0);
        return w.lengthSqr() < 1e-8 ? forward : w.normalize();
    }

    /** The camera's values at frame f, interpolated between samples. */
    private static double[] sample(Cam c, double f) {
        double[][] r = c.rows();
        double at = Math.min(r.length - 1, f / c.step());
        int i = Math.min((int) at, r.length - 2);
        if (i < 0) return r[0];
        double u = at - i;
        double[] out = new double[8];
        for (int k = 0; k < 8; k++) out[k] = r[i][k] + (r[i + 1][k] - r[i][k]) * u;
        return out;
    }

    /** The next usable shot in the shuffled order (each tried once per round), or null when none is. */
    private static @Nullable Cam pick(Minecraft mc, List<Cam> all, Vec3 boss, Vec3 forward, @Nullable PokemonEntity boss3d, PokemonEntity own) {
        for (int tries = 0; tries < all.size(); tries++) {
            if (next >= ORDER.size()) {
                ORDER.clear();
                for (int i = 0; i < all.size(); i++) ORDER.add(i);
                Collections.shuffle(ORDER);
                next = 0;
            }
            Cam c = all.get(ORDER.get(next++));
            String why = unusable(mc, c, boss, forward, boss3d, own);
            if (why == null) return c;
            if (SKIPS_LOGGED.add(c.name() + why)) RaidDenPlus.LOGGER.debug("Battle camera rw_{} skipped ({})", c.name(), why);
        }
        return null;
    }

    /** A block this close ahead of the camera rules a shot out. */
    private static final double AHEAD = 6;

    /** Whether a block is between a and b. */
    private static boolean blocked(Minecraft mc, Vec3 a, Vec3 b) {
        return mc.level.clip(new ClipContext(a, b, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty())).getType() != HitResult.Type.MISS;
    }

    /** Why a shot can't be used here, or null if it can. */
    private static @Nullable String unusable(Minecraft mc, Cam c, Vec3 boss, Vec3 forward, @Nullable PokemonEntity boss3d, PokemonEntity own) {
        // a Dynamaxed Pokémon is drawn taller than its box
        double ownH = Math.max(own.getBbHeight(), RaidCamClient.height(own));
        double ownW = Math.max(own.getBbWidth(), SvRaidIntroClient.drawnWidth(own)) * 0.5;
        AABB ownDrawn = new AABB(own.getX() - ownW, own.getY(), own.getZ() - ownW, own.getX() + ownW, own.getY() + ownH, own.getZ() + ownW);
        AABB ownBox = ownDrawn.inflate(CLEAR);
        double bossR = boss3d == null ? 3 : Math.max(3, Math.max(boss3d.getBbWidth(), SvRaidIntroClient.drawnWidth(boss3d)) * 0.6 + 2);
        double bossTop = bossTop(boss3d);
        Entity me = mc.player;
        for (int i = 0; i < c.rows().length; i++) {
            double[] s = c.rows()[i];
            Vec3 cam = place(boss, forward, s, boss.y);
            if (ownBox.contains(cam)) return "through the own Pokemon";
            if (cam.y > boss.y + HIGHEST) return "up in the storm";
            if (Math.hypot(cam.x - boss.x, cam.z - boss.z) < bossR && cam.y < boss.y + bossTop) return "inside the boss";
            // only the wider shots: the game's close-ups at the giant's feet just fill the screen with it here
            if (cam.distanceTo(boss.add(0, bossTop * 0.5, 0)) < NEAREST * bossTop) return "too close to the boss";
            BlockPos bp = BlockPos.containing(cam);
            if (!mc.level.getBlockState(bp).getCollisionShape(mc.level, bp).isEmpty()) return "in a block";
            // the den's rocks must not block the view: the boss's middle and head and the player's Pokémon in clear sight, no block just
            // ahead
            if (blocked(mc, cam, boss.add(0, bossTop * 0.5, 0)) || blocked(mc, cam, boss.add(0, bossTop * 0.85, 0))) return "rocks before the boss";
            if (blocked(mc, cam, own.position().add(0, own.getBbHeight() * 0.5, 0))) return "rocks before the own Pokemon";
            if (ownH >= OWN_GIANT && ownDrawn.deflate(0.2).clip(cam, boss.add(0, bossTop * 0.5, 0)).isPresent()) return "the own giant in front of the boss";
            if (blocked(mc, cam, cam.add(way(forward, s).scale(AHEAD)))) return "rocks just ahead";
            // the player's own character must not be in the picture
            if (me != null) {
                Vec3 way = way(forward, s);
                Vec3 to = me.position().add(0, 1, 0).subtract(cam);
                double d = to.length();
                double half = Math.toRadians(s[7]) / 2 * 1.9;   // roughly the screen's half width at 16:9
                if (d < 40 && to.normalize().dot(way) > Math.cos(half)) return "shows the own trainer";
            }
        }
        // the boss must be in view on the shot's middle frame
        double[] s = c.rows()[c.rows().length / 2];
        Vec3 cam = place(boss, forward, s, boss.y), to = boss.add(0, bossTop * 0.5, 0).subtract(cam);
        if (to.normalize().dot(way(forward, s)) < Math.cos(Math.toRadians(s[7]) * 0.9)) return "the boss not in it";
        return null;
    }
}
