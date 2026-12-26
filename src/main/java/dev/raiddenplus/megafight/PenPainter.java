package dev.raiddenplus.megafight;

import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.RaidRender;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Vector3f;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

/** What a GuardPen draws in a frame, sheet by sheet: what lies on the ground in its own order, then what's blended from the back, then
 * what's added. */
final class PenPainter {
    private static final int ORDER_GROUND = 33;
    private static final int ORDER_BLEND = 34;
    private static final int ORDER_ADD = 35;
    private static final String WHITE = "ruin_core";
    private static final float WHITE_AT = 0.5f / 64;
    private static final float[] PLAIN = {WHITE_AT, WHITE_AT, WHITE_AT, WHITE_AT, WHITE_AT, WHITE_AT, WHITE_AT, WHITE_AT};

    private static final class Quads {
        float[] at = new float[20 * 256];
        int[] argb = new int[256];
        long[] key = new long[256];
        int n;

        void add(double[] p, float[] uv, int colour, Vec3 cam) {
            if (n == argb.length) {
                at = Arrays.copyOf(at, at.length * 2);
                argb = Arrays.copyOf(argb, n * 2);
                key = Arrays.copyOf(key, n * 2);
            }
            int o = n * 20;
            float mx = 0;
            float my = 0;
            float mz = 0;
            for (int k = 0; k < 12; k += 3) {
                mx += at[o + k] = (float) (p[k] - cam.x);
                my += at[o + k + 1] = (float) (p[k + 1] - cam.y);
                mz += at[o + k + 2] = (float) (p[k + 2] - cam.z);
            }
            System.arraycopy(uv, 0, at, o + 12, 8);
            argb[n] = colour;
            key[n] = (long) (Integer.MAX_VALUE - Float.floatToIntBits(mx * mx + my * my + mz * mz)) << 32 | n;
            n++;
        }

        void submit(RenderType type, int order, boolean sorted) {
            if (n == 0) return;
            if (sorted) Arrays.sort(key, 0, n);
            RaidRender.submit(order, type, out -> {
                for (int i = 0; i < n; i++) {
                    int q = sorted ? (int) key[i] : i;
                    int o = q * 20;
                    for (int k = 0; k < 4; k++) {
                        out.addVertex(at[o + k * 3], at[o + k * 3 + 1], at[o + k * 3 + 2])
                                .setUv(at[o + 12 + k * 2], at[o + 13 + k * 2])
                                .setColor(argb[q]);
                    }
                }
            });
        }
    }

    private final Map<String, Quads[]> sheets = new LinkedHashMap<>();

    GuardPen pen(RenderLevelStageEvent ctx) {
        for (Quads[] q : sheets.values()) {
            q[0].n = q[1].n = 0;
        }
        Vec3 cam = ctx.getCamera().getPosition();
        Vector3f u = new Vector3f(ctx.getCamera().getUpVector());
        Vector3f l = new Vector3f(ctx.getCamera().getLookVector()).cross(u).normalize();
        return new GuardPen((sheet, p, uv, argb, add) -> {
            Quads[] q = sheets.computeIfAbsent(sheet, k -> new Quads[]{new Quads(), new Quads()});
            q[add ? 1 : 0].add(p, sheet.isEmpty() || sheet.equals(GuardPen.GROUND) ? PLAIN : uv, argb, cam);
        }, new double[]{cam.x, cam.y, cam.z}, new double[]{l.x, l.y, l.z}, new double[]{u.x, u.y, u.z});
    }

    void submit() {
        sheets.forEach((sheet, q) -> {
            boolean ground = sheet.equals(GuardPen.GROUND);
            q[0].submit(type(sheet, false), ground ? ORDER_GROUND : ORDER_BLEND, !ground);
            q[1].submit(type(sheet, true), ORDER_ADD, false);
        });
    }

    private static RenderType type(String sheet, boolean add) {
        String name = sheet.isEmpty() || sheet.equals(GuardPen.GROUND) ? WHITE : sheet;
        return RaidRender.texColor("mega_" + name + (add ? "_add" : "_blend"), RaidDenPlus.id("textures/mega_fx/" + name + ".png"),
                add ? RaidRender.Blend.LIGHTNING : RaidRender.Blend.TRANSLUCENT, false);
    }
}
