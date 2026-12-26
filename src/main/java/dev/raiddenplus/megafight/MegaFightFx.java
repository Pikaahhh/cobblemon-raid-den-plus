package dev.raiddenplus.megafight;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Draws the Mega fight's own effects in the world. */
final class MegaFightFx {
    static final float ORB_CORE = 0.1f;
    static final float ORB_RING = 0.17f;
    static final float ORB_GLOW = 0.27f;
    static final float ORB_HOVER = 0.3f;
    static final float ORB_BOB = 0.06f;
    static final long ORB_EASE_MS = 100;
    static final int ORB_BLINK = 60;
    static final int ORB_CORE_RGB = 0xF6FFD8;
    static final int ORB_RGB = 0xB6F03C;
    static final float GROUND_LIFT = 0.06f;
    static final float LINE_WIDTH = 0.12f;
    static final float AIM_GAP = 0.3f;
    static final int SEGMENTS = 48;
    static final int WHITE = 0xFFFFFF;
    static final int RED = 0xFF2A3A;
    static final int DARK_RED = 0xB0101E;
    static final long DEST_MIN_MS = 800;
    static final float PIXEL = 0.0625f;
    static final int STREAM_TRAIL = 6;
    static final float STREAM_ARC = 1.5f;
    private static final float MARKER_ARC = 0.9f;
    static final float BUBBLE_SIZE = 0.75f;
    static final float BUBBLE_IN = 0.15f;
    static final float BUBBLE_OUT = 0.2f;
    static final float BUBBLE_FILL = 60;
    static final float BUBBLE_FLARE = 0.12f;
    static final float BUBBLE_FLARE_FILL = 90;
    private static final int MARKER_PULSE = 2;
    private static final double BRACKET_NEAR = 4.5;
    private static final int OUTER_ARCS = 2;
    private static final int INNER_ARCS = 3;
    private static final int STEPS = 12;
    private static final int MARKER_LEAST = 10;
    private static final int MARKER_SMALL = 16;
    private static final float OUTER_GAP = 0.52f;
    private static final float INNER_GAP = 0.52f;
    private static final float INNER_SHARE = 0.71f;
    private static final float OUTER_TURN = 1f;
    private static final float INNER_TURN = 2.3f;
    private static final int[] ARC_SHADES = {0x0B6E70, 0x12B5AC, 0x5CF2E0};
    private static final int ARC_TIP = 0xD6FFF8;
    private static final int[] REVIVE_OFF = {0x1B4BA0, 0x3C86F2, 0xA6D2FF};
    private static final int[] REVIVE_ON = {0x1C8038, 0x45D466, 0xC2FFCB};
    private static final String[] ARROW = {".ooooooo.", "ohhhhrrro", ".ohhrrdo.", "..ohrdo..", "...odo...", "....o...."};
    private static final String ARROW_KEYS = "ohrd";
    private static final int[] ARROW_SHADES = {0x5E0B12, 0xFF9A88, 0xFF342C, 0xC21A20};
    private static final double ARROW_HEIGHT = 1.3;
    private static final int[] ARROW_DROP = {9, 5, 2, 0, 2, 3, 2, 0};
    private static final int[] ARROW_BOB = {0, 0, 1, 2, 2, 2, 1, 0};

    private record OrbView(Vec3 from, Vec3 to, long at, int age) {
    }

    private record Timed(int kind, int entity, Vec3 from, int rgb, long born, long ms) {
    }

    private record MarkView(MegaFightNet.Mark mark, long at, long first, MegaFightNet.Mark from, int layer) {
    }

    private static final double LAYER = 0.008;
    private static final double FILL = 0.004;
    private static final int LAYERS = 16;

    private static int layer(Collection<MarkView> on) {
        for (int i = 0; i < LAYERS; i++) {
            boolean free = true;
            for (MarkView v : on) {
                free &= v.layer != i;
            }
            if (free) return i;
        }
        return LAYERS - 1;
    }

    private static final double MARK_JUMP = 4;

    private static MegaFightNet.Mark shown(MarkView v, long now) {
        MegaFightNet.Mark a = v.from;
        MegaFightNet.Mark b = v.mark;
        float k = Mth.clamp((now - v.at) / (float) ORB_EASE_MS, 0, 1);
        if (k >= 1 || Math.hypot(a.x() - b.x(), a.z() - b.z()) > MARK_JUMP) return b;
        return new MegaFightNet.Mark(b.id(), b.kind(), Mth.lerp(k, a.x(), b.x()), Mth.lerp(k, a.y(), b.y()), Mth.lerp(k, a.z(), b.z()),
                b.radius(), Mth.lerp(k, a.dx(), b.dx()), Mth.lerp(k, a.dz(), b.dz()), Mth.lerp(k, a.length(), b.length()), b.age(),
                b.duration());
    }

    private static final Map<Integer, OrbView> ORBS = new HashMap<>();
    private static final List<Timed> TIMED = new ArrayList<>();
    private static final Map<Integer, MarkView> MARKS = new HashMap<>();
    private static final Matrix4f FLAT = new Matrix4f();

    private MegaFightFx() {
    }

    static void cue(MegaFightNet.Cue cue) {
        if (cue.kind() == MegaFightNet.CUE_PROTECT) TIMED.removeIf(t -> t.kind == cue.kind() && t.entity == cue.entity());
        TIMED.add(new Timed(cue.kind(), cue.entity(), new Vec3(cue.x(), cue.y(), cue.z()), cue.rgb(), MegaFightClock.millis(),
                cue.ticks() * 50L));
    }

    static void orbs(List<MegaFightNet.OrbAt> now) {
        long t = MegaFightClock.millis();
        Map<Integer, OrbView> next = new HashMap<>();
        for (MegaFightNet.OrbAt o : now) {
            Vec3 to = new Vec3(o.x(), o.y(), o.z());
            OrbView old = ORBS.get(o.id());
            next.put(o.id(), new OrbView(old == null ? to : position(old, t), to, t, o.age()));
        }
        ORBS.clear();
        ORBS.putAll(next);
    }

    static void marks(List<MegaFightNet.Mark> now) {
        long t = MegaFightClock.millis();
        Map<Integer, MarkView> next = new HashMap<>();
        for (MegaFightNet.Mark m : now) {
            MarkView old = MARKS.get(m.id());
            if (old != null) next.put(m.id(), new MarkView(m, t, old.first, shown(old, t), old.layer));
        }
        for (Map.Entry<Integer, MarkView> e : MARKS.entrySet()) {
            MarkView v = e.getValue();
            if (!next.containsKey(e.getKey()) && v.mark.kind() == MegaFightNet.MARK_DEST && t - v.first < DEST_MIN_MS)
                next.put(e.getKey(), v);
        }
        for (MegaFightNet.Mark m : now) {
            if (!next.containsKey(m.id())) next.put(m.id(), new MarkView(m, t, t, m, layer(next.values())));
        }
        MARKS.clear();
        MARKS.putAll(next);
    }

    private static Vec3 position(OrbView v, long t) {
        return v.from.lerp(v.to, Mth.clamp((t - v.at) / (double) ORB_EASE_MS, 0, 1));
    }

    static void clear() {
        ORBS.clear();
        TIMED.clear();
        MARKS.clear();
    }

    static void render(RenderLevelStageEvent context) {
        Minecraft mc = Minecraft.getInstance();
        MegaFightNet.State s = MegaFightClient.state;
        if (!s.active() || mc.level == null) return;
        long now = MegaFightClock.millis();
        TIMED.removeIf(t -> now - t.born > t.ms);
        float partial = context.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 cam = context.getCamera().getPosition();
        Quaternionf facing = mc.getEntityRenderDispatcher().cameraOrientation();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        Matrix4fStack view = RenderSystem.getModelViewStack();
        view.pushMatrix();
        view.set(context.getModelViewMatrix());
        RenderSystem.applyModelViewMatrix();
        VertexConsumer vc = buffers.getBuffer(RenderType.debugQuads());
        float time = mc.level.getGameTime() + partial;
        for (int i = 0; i < LAYERS; i++) {
            for (MarkView v : MARKS.values()) {
                if (v.layer == i) mark(vc, facing, cam, v, now, time);
            }
        }
        Entity partner = s.partner() >= 0 ? mc.level.getEntity(s.partner()) : null;
        if (MegaFightClient.lockOn && partner != null) aimRing(vc, cam, partner, partial);
        for (Map.Entry<Integer, OrbView> e : ORBS.entrySet()) {
            OrbView v = e.getValue();
            int age = v.age + (int) ((now - v.at) / 50);
            if (age > MegaOrbs.LIFE_TICKS - ORB_BLINK && (age / 4) % 2 == 0) continue;
            Vec3 at = position(v, now).add(0, ORB_HOVER + Mth.sin(time * 0.15f + e.getKey()) * ORB_BOB, 0);
            orb(vc, facing, at, cam);
        }
        for (Timed t : TIMED) {
            Entity e = mc.level.getEntity(t.entity);
            if (e == null) continue;
            float progress = Mth.clamp((now - t.born) / (float) Math.max(1, t.ms), 0, 1);
            switch (t.kind) {
                case MegaFightNet.CUE_STREAM -> stream(vc, facing, cam, e, t, progress, partial);
                case MegaFightNet.CUE_PROTECT -> bubble(vc, facing, cam, e, t, progress, partial, now);
                default -> {
                }
            }
        }
        Entity boss = mc.level.getEntity(s.boss());
        if (boss != null && MegaFightClient.locked) {
            Vec3 at = boss.getPosition(partial).add(0, boss.getBbHeight() / 2, 0);
            float radius = Math.max(boss.getBbWidth(), boss.getBbHeight()) * 0.6f + 0.2f;
            if (at.distanceTo(cam) > Math.max(BRACKET_NEAR, radius * 1.8)) {
                PoseStack pose = place(at, cam, facing);
                float pixel = pixel(at, cam);
                float pulse = (int) (time / 20) % 2 == 0 ? 0 : MARKER_PULSE * pixel;
                brackets(pose.last().pose(), vc, radius + pulse, pixel);
            }
        }
        buffers.endBatch(RenderType.debugQuads());
        view.popMatrix();
        RenderSystem.applyModelViewMatrix();
    }

    private static void mark(VertexConsumer vc, Quaternionf facing, Vec3 cam, MarkView v, long now, float time) {
        MegaFightNet.Mark m = shown(v, now);
        float ticks = m.age() + (now - v.at) / 50f;
        float p = m.duration() <= 0 ? 1 : Mth.clamp(ticks / m.duration(), 0, 1);
        double x = m.x();
        double y = m.y() + GROUND_LIFT + v.layer * LAYER;
        double z = m.z();
        float r = m.radius();
        switch (m.kind()) {
            case MegaFightNet.MARK_RING -> {
                float pulse = 0.85f + 0.15f * Mth.sin(time * 0.9f);
                ring(vc, cam, x, y, z, r - LINE_WIDTH, r, WHITE, Math.round(230 * pulse));
                disc(vc, cam, x, y, z, r, WHITE, Math.round(25 + 55 * p));
                if (p > 0.03f) ring(vc, cam, x, y, z, Math.max(0, r * p - LINE_WIDTH), r * p, WHITE, 220);
            }
            case MegaFightNet.MARK_AREA -> {
                int rgb = HandFx.main((int) m.length());
                ring(vc, cam, x, y, z, r - LINE_WIDTH, r, rgb, 210);
                disc(vc, cam, x, y, z, r, rgb, Math.round(15 + 25 * p));
            }
            case MegaFightNet.MARK_REVIVE -> {
                int[] c = m.dx() > 0.5f ? REVIVE_ON : REVIVE_OFF;
                disc(vc, cam, x, y - FILL, z, r, c[1], (int) (time / 10) % 2 == 0 ? 34 : 46);
                for (int i = 0; i < 3; i++) {
                    ring(vc, cam, x, y, z, r - (3 - i) * PIXEL, r - (2 - i) * PIXEL, c[2 - i], 235);
                }
            }
            case MegaFightNet.MARK_LINE -> {
                Vec3 along = new Vec3(m.dx(), 0, m.dz());
                if (along.lengthSqr() < 1.0E-4) return;
                along = along.normalize();
                float length = m.length();
                float pulse = 0.85f + 0.15f * Mth.sin(time * 0.9f);
                rect(vc, cam, x, y - FILL, z, along, 0, length, r, WHITE, Math.round(25 + 45 * p));
                rect(vc, cam, x, y - FILL / 2, z, along, 0, length * p, r, WHITE, 70);
                Vec3 side = new Vec3(-along.z, 0, along.x);
                rect(vc, cam, x + side.x * (r - LINE_WIDTH / 2), y, z + side.z * (r - LINE_WIDTH / 2), along, 0, length, LINE_WIDTH / 2,
                        WHITE, Math.round(230 * pulse));
                rect(vc, cam, x - side.x * (r - LINE_WIDTH / 2), y, z - side.z * (r - LINE_WIDTH / 2), along, 0, length, LINE_WIDTH / 2,
                        WHITE, Math.round(230 * pulse));
                rect(vc, cam, x, y, z, along, length - LINE_WIDTH, length, r, WHITE, Math.round(230 * pulse));
            }
            case MegaFightNet.MARK_DEST -> {
                float age = (now - v.first) / 1000f;
                int outer = Math.max(MARKER_LEAST, Math.round(r / PIXEL));
                int wide = outer < MARKER_SMALL ? 2 : 3;
                arcs(vc, cam, x, y, z, outer, wide, OUTER_ARCS, OUTER_GAP, age * OUTER_TURN);
                arcs(vc, cam, x, y, z, Math.min(Math.round(outer * INNER_SHARE), outer - wide - 2), wide, INNER_ARCS, INNER_GAP,
                        age * INNER_TURN);
                arrow(vc, Minecraft.getInstance().gameRenderer.getMainCamera().getYRot(), cam, new Vec3(x, y, z), age);
            }
            case MegaFightNet.MARK_BIG_RING -> {
                float pulse = 0.7f + 0.3f * Mth.sin(time * 1.3f);
                float edge = r + (m.length() - r) * p;
                ring(vc, cam, x, y, z, r, r + 0.35f, RED, Math.round(255 * pulse));
                ring(vc, cam, x, y, z, edge - LINE_WIDTH, edge, RED, 200);
                disc(vc, cam, x, y, z, edge, DARK_RED, Math.round(20 + 40 * p));
            }
            case MegaFightNet.MARK_BIG_FIELD -> {
            }
            default -> {
            }
        }
    }

    private static void aimRing(VertexConsumer vc, Vec3 cam, Entity partner, float partial) {
        UserPath.Pose gone = UserMoves.pose(partner);
        if (gone != null && gone.hidden()) return;
        Vec3 at = gone == null ? partner.getPosition(partial) : partner.getPosition(partial).add(gone.x(), 0, gone.z());
        float r = partner.getBbWidth() / 2 + AIM_GAP;
        ring(vc, cam, at.x, at.y + GROUND_LIFT, at.z, r - LINE_WIDTH, r, WHITE, 220);
    }

    private static void ring(VertexConsumer vc, Vec3 cam, double x, double y, double z, float inner, float outer, int rgb, int alpha) {
        if (outer <= 0 || alpha <= 0) return;
        inner = Math.max(0, inner);
        double g = PIXEL;
        int k0 = (int) Math.floor((z - outer) / g);
        int k1 = (int) Math.ceil((z + outer) / g);
        for (int k = k0; k < k1; k++) {
            double zc = (k + 0.5) * g;
            double dz = zc - z;
            if (Math.abs(dz) >= outer) continue;
            double wo = Math.sqrt(outer * outer - dz * dz);
            double x0 = snap(x - wo);
            double x1 = snap(x + wo);
            if (inner > 0 && Math.abs(dz) < inner) {
                double wi = Math.sqrt(inner * inner - dz * dz);
                double i0 = snap(x - wi);
                double i1 = snap(x + wi);
                if (i0 - x0 < g) i0 = x0 + g;
                if (x1 - i1 < g) i1 = x1 - g;
                span(vc, cam, x0, i0, k * g, (k + 1) * g, y, rgb, alpha);
                span(vc, cam, i1, x1, k * g, (k + 1) * g, y, rgb, alpha);
            } else {
                span(vc, cam, x0, x1, k * g, (k + 1) * g, y, rgb, alpha);
            }
        }
    }

    private static void arcs(VertexConsumer vc, Vec3 cam, double x, double y, double z, int outer, int wide, int count, float gap,
            float turned) {
        double cx = snap(x);
        double cz = snap(z);
        double part = 2 * Math.PI / count;
        double turn = Math.floor(turned * STEPS * 2) / (STEPS * 2);
        int inner = outer - wide;
        for (int k = -outer; k < outer; k++) {
            int from = 0;
            int rgb = -1;
            for (int i = -outer; i <= outer; i++) {
                int c = -1;
                double px = i + 0.5;
                double pz = k + 0.5;
                double d = Math.sqrt(px * px + pz * pz);
                if (d < outer && d >= inner) {
                    double a = Mth.positiveModulo(Math.atan2(pz, px) - turn, part);
                    if (a < part - gap) {
                        c = (part - gap - a) * d < 3 ? ARC_TIP : ARC_SHADES[Math.min(wide - 1, (int) (outer - d))];
                    }
                }
                if (c == rgb) continue;
                if (rgb >= 0) {
                    span(vc, cam, cx + from * PIXEL, cx + i * PIXEL, cz + k * PIXEL, cz + (k + 1) * PIXEL, y, rgb, 235);
                }
                from = i;
                rgb = c;
            }
        }
    }

    private static void arrow(VertexConsumer vc, float yaw, Vec3 cam, Vec3 ground, float age) {
        int frame = (int) (age * STEPS);
        int up = frame < ARROW_DROP.length ? ARROW_DROP[frame] : ARROW_BOB[frame % ARROW_BOB.length];
        Vec3 at = ground.add(0, ARROW_HEIGHT, 0);
        float px = pixel(at, cam);
        Matrix4f m = place(at, cam, new Quaternionf().rotationY((float) Math.PI - yaw * Mth.DEG_TO_RAD)).last().pose();
        for (int row = 0; row < ARROW.length; row++) {
            for (int col = 0; col < ARROW[row].length(); col++) {
                int key = ARROW_KEYS.indexOf(ARROW[row].charAt(col));
                if (key >= 0) {
                    square(m, vc, (col - ARROW[row].length() / 2f) * px, (ARROW.length - 1 - row + up) * px, px, ARROW_SHADES[key], 255);
                }
            }
        }
    }

    private static void disc(VertexConsumer vc, Vec3 cam, double x, double y, double z, float radius, int rgb, int alpha) {
        ring(vc, cam, x, y - FILL, z, 0, radius, rgb, alpha);
    }

    private static void rect(VertexConsumer vc, Vec3 cam, double x, double y, double z, Vec3 along, double from, double to, float half,
            int rgb, int alpha) {
        if (to <= from || alpha <= 0) return;
        double sx = -along.z * half;
        double sz = along.x * half;
        double[][] c = {{x + along.x * from + sx, z + along.z * from + sz}, {x + along.x * to + sx, z + along.z * to + sz},
                {x + along.x * to - sx, z + along.z * to - sz}, {x + along.x * from - sx, z + along.z * from - sz}};
        double minZ = Double.MAX_VALUE;
        double maxZ = -Double.MAX_VALUE;
        for (double[] q : c) {
            minZ = Math.min(minZ, q[1]);
            maxZ = Math.max(maxZ, q[1]);
        }
        double g = PIXEL;
        for (int k = (int) Math.floor(minZ / g), k1 = (int) Math.ceil(maxZ / g); k < k1; k++) {
            double zc = (k + 0.5) * g;
            double lo = Double.MAX_VALUE;
            double hi = -Double.MAX_VALUE;
            for (int i = 0; i < 4; i++) {
                double[] a = c[i];
                double[] b2 = c[(i + 1) % 4];
                if ((a[1] - zc) * (b2[1] - zc) > 0 || a[1] == b2[1]) continue;
                double t = (zc - a[1]) / (b2[1] - a[1]);
                double xc = a[0] + (b2[0] - a[0]) * t;
                lo = Math.min(lo, xc);
                hi = Math.max(hi, xc);
            }
            if (hi < lo) continue;
            double x0 = snap(lo);
            double x1 = snap(hi);
            if (x1 - x0 < g) x1 = x0 + g;
            span(vc, cam, x0, x1, k * g, (k + 1) * g, y, rgb, alpha);
        }
    }

    private static void span(VertexConsumer vc, Vec3 cam, double x0, double x1, double z0, double z1, double y, int rgb, int alpha) {
        if (x1 <= x0) return;
        int r = rgb >> 16 & 255;
        int g = rgb >> 8 & 255;
        int b = rgb & 255;
        float ax = (float) (x0 - cam.x);
        float bx = (float) (x1 - cam.x);
        float az = (float) (z0 - cam.z);
        float bz = (float) (z1 - cam.z);
        float cy = (float) (y - cam.y);
        vc.addVertex(FLAT, ax, cy, az).setColor(r, g, b, alpha);
        vc.addVertex(FLAT, bx, cy, az).setColor(r, g, b, alpha);
        vc.addVertex(FLAT, bx, cy, bz).setColor(r, g, b, alpha);
        vc.addVertex(FLAT, ax, cy, bz).setColor(r, g, b, alpha);
    }

    private static double snap(double v) {
        return Math.round(v / PIXEL) * PIXEL;
    }

    private static void stream(VertexConsumer vc, Quaternionf facing, Vec3 cam, Entity e, Timed t, float progress, float partial) {
        Vec3 from = t.from.add(0, ORB_HOVER, 0);
        Vec3 to = e.getPosition(partial).add(0, e.getBbHeight() * 0.6, 0);
        Vec3 control = from.lerp(to, 0.5).add(0, STREAM_ARC, 0);
        for (int k = 0; k < STREAM_TRAIL; k++) {
            float p = progress - k * 0.06f;
            if (p < 0) break;
            float q = 1 - p;
            Vec3 at = from.scale(q * q).add(control.scale(2 * q * p)).add(to.scale(p * p));
            Matrix4f m = place(at, cam, facing).last().pose();
            float px = pixel(at, cam) * (k == 0 ? 2f : 1.3f);
            square(m, vc, -px / 2, -px / 2, px, k == 0 ? ORB_CORE_RGB : t.rgb, Math.round(255 * (1 - k / (float) STREAM_TRAIL)));
        }
    }

    private static void bubble(VertexConsumer vc, Quaternionf facing, Vec3 cam, Entity e, Timed t, float progress, float partial,
            long now) {
        Vec3 at = e.getPosition(partial).add(0, e.getBbHeight() / 2, 0);
        float r = Math.max(e.getBbWidth(), e.getBbHeight()) * BUBBLE_SIZE;
        float grow = progress < BUBBLE_IN ? progress / BUBBLE_IN : progress > 1 - BUBBLE_OUT ? (1 - progress) / BUBBLE_OUT : 1;
        float flare = 0;
        for (Timed b : TIMED) {
            if (b.kind == MegaFightNet.CUE_BLOCKED && b.entity == t.entity)
                flare = Math.max(flare, 1 - (now - b.born) / (float) Math.max(1, b.ms));
        }
        Matrix4f m = place(at, cam, facing).last().pose();
        float px = pixel(at, cam) * 2;
        float rr = r * (0.6f + 0.4f * grow) * (1 + BUBBLE_FLARE * flare);
        discFacing(m, vc, rr, px, t.rgb, Math.round((BUBBLE_FILL + BUBBLE_FLARE_FILL * flare) * grow));
        ringFacing(m, vc, rr, px, 0xDFF2FF, Math.round(200 * grow));
    }

    private static void ringFacing(Matrix4f m, VertexConsumer vc, float radius, float px, int rgb, int alpha) {
        int cells = Mth.ceil(radius / px) + 1;
        for (int i = -cells; i < cells; i++) {
            for (int j = -cells; j < cells; j++) {
                float x = (i + 0.5f) * px;
                float y = (j + 0.5f) * px;
                float d = Mth.sqrt(x * x + y * y);
                if (d > radius || d < radius - px) continue;
                square(m, vc, i * px, j * px, px, rgb, alpha);
            }
        }
    }

    private static PoseStack place(Vec3 at, Vec3 cam, Quaternionf facing) {
        PoseStack pose = new PoseStack();
        pose.translate(at.x - cam.x, at.y - cam.y, at.z - cam.z);
        pose.mulPose(facing);
        return pose;
    }

    private static float pixel(Vec3 at, Vec3 cam) {
        return PIXEL * Math.max(1f, (float) at.distanceTo(cam) / 6f);
    }

    private static void orb(VertexConsumer vc, Quaternionf facing, Vec3 at, Vec3 cam) {
        Matrix4f m = place(at, cam, facing).last().pose();
        float px = pixel(at, cam);
        discFacing(m, vc, ORB_GLOW, px, ORB_RGB, 70);
        discFacing(m, vc, ORB_RING, px, ORB_RGB, 230);
        discFacing(m, vc, ORB_CORE, px, ORB_CORE_RGB, 255);
    }

    private static void discFacing(Matrix4f m, VertexConsumer vc, float radius, float px, int rgb, int alpha) {
        int cells = Mth.ceil(radius / px);
        for (int i = -cells; i < cells; i++) {
            for (int j = -cells; j < cells; j++) {
                float x = (i + 0.5f) * px;
                float y = (j + 0.5f) * px;
                if (x * x + y * y > radius * radius) continue;
                square(m, vc, i * px, j * px, px, rgb, alpha);
            }
        }
    }

    private static void brackets(Matrix4f m, VertexConsumer vc, float radius, float pixel) {
        int cells = Mth.ceil((radius + pixel) / pixel);
        for (int i = -cells; i <= cells; i++) {
            for (int j = -cells; j <= cells; j++) {
                float x = (i + 0.5f) * pixel;
                float y = (j + 0.5f) * pixel;
                float r = Mth.sqrt(x * x + y * y);
                if (r < radius || r >= radius + pixel) continue;
                if (Math.abs(Mth.atan2(y, Math.abs(x))) > MARKER_ARC) continue;
                square(m, vc, i * pixel, j * pixel, pixel, 0xFF5A5A, 230);
            }
        }
    }

    private static void square(Matrix4f m, VertexConsumer vc, float x, float y, float size, int rgb, int alpha) {
        int r = rgb >> 16 & 255;
        int g = rgb >> 8 & 255;
        int b = rgb & 255;
        vc.addVertex(m, x, y, 0.05f).setColor(r, g, b, alpha);
        vc.addVertex(m, x + size, y, 0.05f).setColor(r, g, b, alpha);
        vc.addVertex(m, x + size, y + size, 0.05f).setColor(r, g, b, alpha);
        vc.addVertex(m, x, y + size, 0.05f).setColor(r, g, b, alpha);
    }
}
