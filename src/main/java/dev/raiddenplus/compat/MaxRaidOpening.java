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

/** A Max raid's opening, following Pokémon Sword's raid intro in place of the Tera raid's shots before the throws. */
final class MaxRaidOpening {
    static final double LENGTH = SvRaidIntro.MAX_OPENING;
    static final double FADE = 15;
    static final double ZOOM = 377;
    static final double ZOOM_END = 398;
    static final double SHOUT = 400;
    static final double SHOUT_END = 434;
    static final double SHAKE = 403;
    static final double SHAKE_END = 429;
    private static final double READY = 13;
    private static final double READY_GAP = 14;
    static final double SCALE = 1.2;
    static final double RISE = 1.3;
    private static final double TR_ACROSS = -0.21;
    private static final double TR_OUT = 8.49;
    private static final double BOTTOM = -4;
    private static final double CLOUDS = 1.15;
    private static final double TOP_AT = 0.88;
    private static final double LENS_LEAST = 31;
    private static final double LENS_MOST = 54;
    private static final double FIT = 250;
    private static final double FITTED = 300;

    private MaxRaidOpening() {
    }

    record Shot(Vec3 cam, Vec3 look, double lens, float roll) {
    }

    private static double @Nullable [][] rows;
    private static int step = 5;
    private static boolean tried;

    static boolean ready() {
        if (tried) return rows != null;
        tried = true;
        try (InputStreamReader in = new InputStreamReader(
                Minecraft.getInstance().getResourceManager().open(RaidDenPlus.id("max_raid/opening_camera.json")),
                StandardCharsets.UTF_8)) {
            JsonObject json = JsonParser.parseReader(in).getAsJsonObject();
            step = json.get("step").getAsInt();
            JsonArray list = json.getAsJsonArray("rows");
            double[][] read = new double[list.size()][8];
            for (int i = 0; i < read.length; i++) {
                for (int j = 0; j < 8; j++) {
                    read[i][j] = list.get(i).getAsJsonArray().get(j).getAsDouble();
                }
            }
            if (step < 1 || (read.length - 1) * step < LENGTH - 1)
                throw new IllegalStateException(read.length + " rows of " + step + " frames");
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

    static void line(List<Integer> ids, Vec3 first) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !LINE.isEmpty()) return;
        LINE.addAll(ids);
        LINE.sort(Comparator.comparingDouble(id -> {
            Entity e = mc.level.getEntity(id);
            return e == null ? Double.MAX_VALUE : e.position().distanceToSqr(first);
        }));
        BattleAnims.introStance(new ArrayList<>(LINE));
        RaidDenPlus.LOGGER.debug("Max raid opening with {} trainers", LINE.size());
    }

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

    static Shot shot(double o, Vec3 boss, double height, double floor, Vec3 first, Vec3 forward) {
        double[] s = sample(o);
        Vec3 across = new Vec3(forward.z, 0, -forward.x);
        Vec3 cam = new Vec3(first.x, floor, first.z).add(across.scale((s[0] - TR_ACROSS) * SCALE))
                .add(forward.scale(-(s[2] - TR_OUT) * SCALE))
                .add(0, s[1] * RISE, 0);
        Vec3 flat = across.scale(s[3]).add(forward.scale(-s[5]));
        double pitch = Math.toDegrees(Math.atan2(s[4] * RISE, flat.length() * SCALE));
        double lens = s[7];
        flat = flat.normalize();
        double w = Motion.smooth((o - FIT) / (FITTED - FIT));
        if (w > 0) {
            double top = Math
                    .toDegrees(Math.atan2(boss.y + height * CLOUDS - cam.y, Math.max(1, Math.hypot(boss.x - cam.x, boss.z - cam.z))));
            double fit = Mth.clamp((top - BOTTOM) / TOP_AT, LENS_LEAST, LENS_MOST);
            lens = Mth.lerp(w, lens, fit);
            pitch = Mth.lerp(w, pitch, BOTTOM + fit / 2);
        }
        double p = Math.toRadians(pitch);
        Vec3 look = cam.add(flat.scale(10 * Math.cos(p))).add(0, 10 * Math.sin(p), 0);
        if (o >= SHAKE) {
            look = look.add(SvRaidIntroClient.shake(o, SHAKE, SHAKE_END, 0.08 + 0.16 * (SHAKE_END - o) / (SHAKE_END - SHAKE), across));
        }
        return new Shot(cam, look, lens, (float) -s[6]);
    }

    private static double[] sample(double o) {
        double[][] r = rows;
        double at = Mth.clamp(o / step, 0, r.length - 1);
        int i = Math.min((int) at, r.length - 2);
        double u = at - i;
        double[] a = r[Math.max(0, i - 1)];
        double[] b = r[i];
        double[] c = r[i + 1];
        double[] d = r[Math.min(r.length - 1, i + 2)];
        double[] out = new double[8];
        for (int j = 0; j < 8; j++) {
            out[j] = 0.5 * (2 * b[j] + (c[j] - a[j]) * u + (2 * a[j] - 5 * b[j] + 4 * c[j] - d[j]) * u * u
                    + (3 * b[j] - a[j] - 3 * c[j] + d[j]) * u * u * u);
        }
        return out;
    }
}
