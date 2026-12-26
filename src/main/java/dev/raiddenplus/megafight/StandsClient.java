package dev.raiddenplus.megafight;

import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.RaidRender;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Client side of what bosses leave standing. */
final class StandsClient {
    private static final int ORDER_SOLID = 32;
    private static final int ORDER_BLEND = 34;
    private static final int ORDER_ADD = 35;

    private static final class Stand {
        int what, step;
        Vec3 at = Vec3.ZERO;
        Vec3 way = Vec3.ZERO;
        double high;
        double since;
        double lasts;
        double worn;
        double hitAt = -1;
    }

    private static final Map<Integer, Stand> ALL = new HashMap<>();

    private StandsClient() {
    }

    static void register() {
        RaidRender.collect(false, StandsClient::submit);
    }

    static void clear() {
        ALL.clear();
    }

    static void handle(MegaFightNet.Fx fx) {
        double t = HandFxClient.now();
        int step = fx.flags() & MegaFightNet.STAND_STEPS;
        if (step == MegaFightNet.STAND_OFF) {
            ALL.remove(fx.target());
            return;
        }
        Stand s = ALL.computeIfAbsent(fx.target(), k -> new Stand());
        if (step == MegaFightNet.STAND_WORN) {
            s.worn = fx.grow();
            s.hitAt = t;
            return;
        }
        s.what = fx.flags() & ~MegaFightNet.STAND_STEPS;
        s.step = step;
        s.at = new Vec3(fx.x(), fx.y(), fx.z());
        s.way = new Vec3(fx.dx(), fx.dy(), fx.dz());
        s.high = fx.radius();
        s.since = t;
        s.lasts = Math.max(1, fx.ticks()) / 20.0;
    }

    private static void draw(GuardPen p, int id, Stand s, double t) {
        double age = t - s.since;
        double x = s.at.x;
        double y = s.at.y;
        double z = s.at.z;
        boolean up = s.step == MegaFightNet.STAND_UP;
        switch (s.what & MegaFightNet.STAND_THINGS) {
            case MegaFightNet.STAND_ICICLE -> {
                if (up) {
                    StandFx.icicle(p, x, y, z, id, age);
                } else {
                    StandFx.icicleGone(p, x, y, z, id, age);
                }
            }
            case MegaFightNet.STAND_ROCK -> {
                if (up) {
                    StandFx.rock(p, x, y, z, id, age, t);
                } else if (s.step == MegaFightNet.STAND_THROWN) {
                    StandFx.rockThrown(p, x + s.way.x, y + s.way.y, z + s.way.z, x, y, z, age / s.lasts, id, t);
                } else {
                    StandFx.rockGone(p, x, y, z, id, age, s.step == MegaFightNet.STAND_BLOWN);
                }
            }
            default -> {
                double half = Math.hypot(s.way.x, s.way.z);
                double ax = s.way.x / half;
                double az = s.way.z / half;
                boolean heated = (s.what & MegaFightNet.STAND_HEATED) != 0;
                boolean front = (s.what & MegaFightNet.STAND_FRONT) != 0;
                if (up) {
                    StandFx.wall(p, x, y, z, ax, az, half, s.high, heated, front, s.worn, s.hitAt < 0 ? 1 : t - s.hitAt, age, t);
                } else {
                    StandFx.wallGone(p, x, y, z, ax, az, half, s.high, heated, front, age);
                }
            }
        }
    }

    private static final Map<String, ActsGuardClient.Quads[]> SHEETS = new LinkedHashMap<>();
    private static final String WHITE = "ruin_core";
    private static final float WHITE_AT = 0.5f / 64;
    private static final float[] PLAIN = {WHITE_AT, WHITE_AT, WHITE_AT, WHITE_AT, WHITE_AT, WHITE_AT, WHITE_AT, WHITE_AT};

    private static void submit(RenderLevelStageEvent ctx) {
        if (ALL.isEmpty() || !MegaFightClient.active()) return;
        double t = HandFxClient.now();
        ALL.values().removeIf(s -> s.step >= MegaFightNet.STAND_BROKEN && t - s.since > StandFx.GONE);
        for (ActsGuardClient.Quads[] q : SHEETS.values()) {
            q[0].n = q[1].n = q[2].n = 0;
        }
        Vec3 cam = ctx.getCamera().getPosition();
        Vector3f u = new Vector3f(ctx.getCamera().getUpVector());
        Vector3f l = new Vector3f(ctx.getCamera().getLookVector()).cross(u).normalize();
        GuardPen pen = new GuardPen(new GuardPen.Out() {
            @Override
            public void quad(String sheet, double[] p, float[] uv, int argb, boolean add) {
                quads(sheet)[add ? 1 : 0].add(p, sheet.isEmpty() ? PLAIN : uv, argb, cam);
            }

            @Override
            public void solid(String sheet, double[] p, float[] uv, int argb) {
                quads(sheet)[2].add(p, uv, argb, cam);
            }
        }, new double[]{cam.x, cam.y, cam.z}, new double[]{l.x, l.y, l.z}, new double[]{u.x, u.y, u.z});
        List<Map.Entry<Integer, Stand>> all = new ArrayList<>(ALL.entrySet());
        all.sort((a, b) -> Double.compare(b.getValue().at.distanceToSqr(cam), a.getValue().at.distanceToSqr(cam)));
        for (Map.Entry<Integer, Stand> e : all) {
            try {
                draw(pen, e.getKey(), e.getValue(), t);
            } catch (RuntimeException x) {
                ALL.remove(e.getKey());
                RaidDenPlus.LOGGER.error("Mega fight: drawing what stands in the arena failed and was stopped", x);
            }
        }
        SHEETS.forEach((sheet, q) -> {
            q[2].submit(type(sheet, false, true), ORDER_SOLID, false);
            q[0].submit(type(sheet, false, false), ORDER_BLEND, !sheet.isEmpty());
            q[1].submit(type(sheet, true, false), ORDER_ADD, false);
        });
    }

    private static ActsGuardClient.Quads[] quads(String sheet) {
        return SHEETS.computeIfAbsent(sheet,
                k -> new ActsGuardClient.Quads[]{new ActsGuardClient.Quads(), new ActsGuardClient.Quads(), new ActsGuardClient.Quads()});
    }

    private static RenderType type(String sheet, boolean add, boolean solid) {
        String name = sheet.isEmpty() ? WHITE : sheet;
        return RaidRender.texColor("mega_" + name + (add ? "_add" : solid ? "_solid" : "_blend"),
                RaidDenPlus.id("textures/mega_fx/" + name + ".png"), add ? RaidRender.Blend.LIGHTNING : RaidRender.Blend.TRANSLUCENT,
                solid);
    }
}
