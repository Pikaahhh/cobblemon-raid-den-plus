package dev.raiddenplus.megafight;

import com.mojang.blaze3d.systems.RenderSystem;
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

import java.util.*;
import java.util.stream.IntStream;

final class MegaFightFx {
    private static final float PIXEL = 0.0625f;
    private static final float LINE_WIDTH = 0.12f;
    private static final float ORB_HOVER_HEIGHT = 0.3f;
    private static final double LAYER_HEIGHT = 0.008;
    private static final double FILL_DEPTH = 0.004;

    private static final int MAX_LAYERS = 16;
    private static final int EASE_MS = 100;
    private static final int MIN_DESTINATION_MS = 800;
    private static final int FRAMES_PER_SECOND = 12;

    private static final int WHITE = 0xFFFFFF;
    private static final int RED = 0xFF2A3A;
    private static final int ORB_CORE_RGB = 0xF6FFD8;
    private static final int ORB_RGB = 0xB6F03C;

    private static final int[] ARC_SHADES = {0x0B6E70, 0x12B5AC, 0x5CF2E0};
    private static final int[] REVIVE_IDLE_SHADES = {0x1B4BA0, 0x3C86F2, 0xA6D2FF};
    private static final int[] REVIVE_ACTIVE_SHADES = {0x1C8038, 0x45D466, 0xC2FFCB};

    private static final String[] ARROW_PIXELS = {".ooooooo.", "ohhhhrrro", ".ohhrrdo.", "..ohrdo..", "...odo...", "....o...."};
    private static final String ARROW_KEYS = "ohrd";
    private static final int[] ARROW_SHADES = {0x5E0B12, 0xFF9A88, 0xFF342C, 0xC21A20};
    private static final int[] ARROW_DROP_HEIGHTS = {9, 5, 2, 0, 2, 3, 2, 0};
    private static final int[] ARROW_BOB_HEIGHTS = {0, 0, 1, 2, 2, 2, 1, 0};

    private record OrbView(Vec3 from, Vec3 to, long receivedAt, int ageTicks) {}

    private record TimedEffect(int kind, int entityId, Vec3 from, int rgb, long startedAt, long durationMillis) {}

    private record MarkView(MegaFightNet.Mark mark, long receivedAt, long firstSeenAt, MegaFightNet.Mark previous, int layer) {}

    private interface PixelShape {
        boolean covers(float x, float y);
    }

    private static final Map<Integer, OrbView> ORBS = new HashMap<>();
    private static final List<TimedEffect> TIMED_EFFECTS = new ArrayList<>();
    private static final Map<Integer, MarkView> MARKS = new HashMap<>();

    private static VertexConsumer vertices;
    private static Vec3 cameraPos;
    private static Quaternionf cameraRotation;
    private static long now;
    private static float time;
    private static float partialTick;

    private MegaFightFx() {}

    static void addCue(MegaFightNet.Cue cue) {
        if (cue.kind() == MegaFightNet.CUE_PROTECT) {
            TIMED_EFFECTS.removeIf(timed -> timed.kind == cue.kind() && timed.entityId == cue.entity());
        }
        TIMED_EFFECTS.add(new TimedEffect(cue.kind(), cue.entity(), new Vec3(cue.x(), cue.y(), cue.z()), cue.rgb(),
                MegaFightClock.getMillis(), cue.ticks() * 50L));
    }

    static void updateOrbs(List<MegaFightNet.OrbAt> orbs) {
        long millis = MegaFightClock.getMillis();
        Map<Integer, OrbView> next = new HashMap<>();
        for (MegaFightNet.OrbAt orb : orbs) {
            Vec3 newPosition = new Vec3(orb.x(), orb.y(), orb.z());
            OrbView oldView = ORBS.get(orb.id());
            next.put(orb.id(), new OrbView(oldView == null ? newPosition : getOrbPosition(oldView, millis), newPosition, millis,
                    orb.age()));
        }
        ORBS.clear();
        ORBS.putAll(next);
    }

    private static Vec3 getOrbPosition(OrbView view, long millis) {
        return view.from.lerp(view.to, Mth.clamp((millis - view.receivedAt) / (double) EASE_MS, 0, 1));
    }

    static void updateMarks(List<MegaFightNet.Mark> marks) {
        long millis = MegaFightClock.getMillis();
        Map<Integer, MarkView> next = new HashMap<>();
        for (MegaFightNet.Mark mark : marks) {
            MarkView oldView = MARKS.get(mark.id());
            if (oldView != null) {
                next.put(mark.id(), new MarkView(mark, millis, oldView.firstSeenAt, getShownMark(oldView, millis), oldView.layer));
            }
        }

        MARKS.forEach((id, view) -> {
            if (view.mark.kind() == MegaFightNet.MARK_DEST && millis - view.firstSeenAt < MIN_DESTINATION_MS) next.putIfAbsent(id, view);
        });
        for (MegaFightNet.Mark mark : marks) {
            if (!next.containsKey(mark.id())) next.put(mark.id(), new MarkView(mark, millis, millis, mark, findFreeLayer(next.values())));
        }
        MARKS.clear();
        MARKS.putAll(next);
    }

    private static int findFreeLayer(Collection<MarkView> usedMarks) {
        return IntStream.range(0, MAX_LAYERS).filter(i -> usedMarks.stream().noneMatch(view -> view.layer == i)).findFirst()
                .orElse(MAX_LAYERS - 1);
    }

    private static MegaFightNet.Mark getShownMark(MarkView view, long millis) {
        MegaFightNet.Mark from = view.previous, to = view.mark;
        float progress = Mth.clamp((millis - view.receivedAt) / (float) EASE_MS, 0, 1);
        if (progress >= 1 || Math.hypot(from.x() - to.x(), from.z() - to.z()) > 4) return to;
        return new MegaFightNet.Mark(to.id(), to.kind(), Mth.lerp(progress, from.x(), to.x()), Mth.lerp(progress, from.y(), to.y()),
                Mth.lerp(progress, from.z(), to.z()), to.radius(), Mth.lerp(progress, from.dx(), to.dx()),
                Mth.lerp(progress, from.dz(), to.dz()), Mth.lerp(progress, from.length(), to.length()), to.age(), to.duration());
    }

    static void clear() {
        ORBS.clear();
        TIMED_EFFECTS.clear();
        MARKS.clear();
    }

    static void render(RenderLevelStageEvent event) {
        Minecraft mc = Minecraft.getInstance();
        MegaFightNet.State state = MegaFightClient.state;
        if (!state.active() || mc.level == null) return;

        now = MegaFightClock.getMillis();
        TIMED_EFFECTS.removeIf(timed -> now - timed.startedAt > timed.durationMillis);
        partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        time = mc.level.getGameTime() + partialTick;
        cameraPos = event.getCamera().getPosition();
        cameraRotation = mc.getEntityRenderDispatcher().cameraOrientation();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        Matrix4fStack modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix();
        modelView.set(event.getModelViewMatrix());
        RenderSystem.applyModelViewMatrix();
        vertices = buffers.getBuffer(RenderType.debugQuads());
        MARKS.values().stream().sorted(Comparator.comparingInt(MarkView::layer)).forEach(MegaFightFx::drawMark);
        Entity partner = null;
        if (state.partner().entity() >= 0) partner = mc.level.getEntity(state.partner().entity());
        if (MegaFightClient.lockOn && partner != null) drawAimRing(partner);
        ORBS.forEach(MegaFightFx::drawOrb);
        for (TimedEffect timed : TIMED_EFFECTS) {
            Entity entity = mc.level.getEntity(timed.entityId);
            if (entity == null) continue;
            float progress = Mth.clamp((now - timed.startedAt) / (float) Math.max(1, timed.durationMillis), 0, 1);
            if (timed.kind == MegaFightNet.CUE_STREAM) drawOrbStream(entity, timed, progress);
            if (timed.kind == MegaFightNet.CUE_PROTECT) drawProtectBubble(entity, timed, progress);
        }

        Entity boss = mc.level.getEntity(state.boss().entity());
        if (boss != null && MegaFightClient.locked) drawLockBrackets(boss);
        buffers.endBatch(RenderType.debugQuads());
        modelView.popMatrix();
        RenderSystem.applyModelViewMatrix();
    }

    private static void drawMark(MarkView view) {
        MegaFightNet.Mark mark = getShownMark(view, now);
        float progress = 1;
        if (mark.duration() > 0) progress = Mth.clamp((mark.age() + (now - view.receivedAt) / 50f) / mark.duration(), 0, 1);
        double x = mark.x();
        double y = mark.y() + 0.06f + view.layer * LAYER_HEIGHT;
        double z = mark.z();
        float radius = mark.radius();
        int pulse = Math.round(230 * (0.85f + 0.15f * Mth.sin(time * 0.9f)));
        switch (mark.kind()) {
            case MegaFightNet.MARK_RING -> {
                drawRing(x, y, z, radius - LINE_WIDTH, radius, WHITE, pulse);
                drawDisc(x, y, z, radius, WHITE, Math.round(25 + 55 * progress));
                if (progress > 0.03f) drawRing(x, y, z, radius * progress - LINE_WIDTH, radius * progress, WHITE, 220);
            }
            case MegaFightNet.MARK_AREA -> {
                int rgb = HandFx.getMainColour((int) mark.length());
                drawRing(x, y, z, radius - LINE_WIDTH, radius, rgb, 210);
                drawDisc(x, y, z, radius, rgb, Math.round(15 + 25 * progress));
            }
            case MegaFightNet.MARK_REVIVE -> {
                int[] shades = mark.dx() > 0.5f ? REVIVE_ACTIVE_SHADES : REVIVE_IDLE_SHADES;
                drawDisc(x, y - FILL_DEPTH, z, radius, shades[1], (int) (time / 10) % 2 == 0 ? 34 : 46);
                for (int i = 0; i < 3; i++) drawRing(x, y, z, radius - (3 - i) * PIXEL, radius - (2 - i) * PIXEL, shades[2 - i], 235);
            }
            case MegaFightNet.MARK_LINE -> {
                Vec3 direction = new Vec3(mark.dx(), 0, mark.dz());
                if (direction.lengthSqr() < 1.0E-4) return;
                direction = direction.normalize();
                float length = mark.length();
                float edge = LINE_WIDTH / 2;
                double sideX = -direction.z * (radius - edge);
                double sideZ = direction.x * (radius - edge);
                drawRect(x, y - FILL_DEPTH, z, direction, 0, length, radius, WHITE, Math.round(25 + 45 * progress));
                drawRect(x, y - FILL_DEPTH / 2, z, direction, 0, length * progress, radius, WHITE, 70);
                drawRect(x + sideX, y, z + sideZ, direction, 0, length, edge, WHITE, pulse);
                drawRect(x - sideX, y, z - sideZ, direction, 0, length, edge, WHITE, pulse);
                drawRect(x, y, z, direction, length - LINE_WIDTH, length, radius, WHITE, pulse);
            }
            case MegaFightNet.MARK_DEST -> {
                float age = (now - view.firstSeenAt) / 1000f;
                int outer = Math.max(10, Math.round(radius / PIXEL));
                int thickness = outer < 16 ? 2 : 3;
                drawTurningArcs(x, y, z, outer, thickness, 2, age);
                drawTurningArcs(x, y, z, Math.min(Math.round(outer * 0.71f), outer - thickness - 2), thickness, 3, age * 2.3f);
                drawArrow(new Vec3(x, y, z), age);
            }
            case MegaFightNet.MARK_BIG_RING -> {
                float edge = radius + (mark.length() - radius) * progress;
                drawRing(x, y, z, radius, radius + 0.35f, RED, Math.round(255 * (0.7f + 0.3f * Mth.sin(time * 1.3f))));
                drawRing(x, y, z, edge - LINE_WIDTH, edge, RED, 200);
                drawDisc(x, y, z, edge, 0xB0101E, Math.round(20 + 40 * progress));
            }
            default -> {
            }
        }
    }

    private static void drawAimRing(Entity partner) {
        UserPath.Pose movePose = UserMoves.getPose(partner);
        if (movePose != null && movePose.hidden()) return;
        Vec3 pos = partner.getPosition(partialTick);
        if (movePose != null) pos = pos.add(movePose.x(), 0, movePose.z());
        float radius = partner.getBbWidth() / 2 + 0.3f;
        drawRing(pos.x, pos.y + 0.06f, pos.z, radius - LINE_WIDTH, radius, WHITE, 220);
    }

    private static void drawDisc(double x, double y, double z, float radius, int rgb, int alpha) {
        drawRing(x, y - FILL_DEPTH, z, 0, radius, rgb, alpha);
    }

    private static void drawRing(double x, double y, double z, float inner, float outer, int rgb, int alpha) {
        if (outer <= 0 || alpha <= 0) return;

        inner = Math.max(0, inner);
        for (int row = Mth.floor((z - outer) / PIXEL), lastRow = Mth.ceil((z + outer) / PIXEL); row < lastRow; row++) {
            double z0 = row * (double) PIXEL;
            double dz = z0 + PIXEL / 2 - z;
            if (Math.abs(dz) >= outer) continue;
            double halfWidth = Math.sqrt(outer * outer - dz * dz);
            double x0 = snapToPixel(x - halfWidth);
            double x1 = snapToPixel(x + halfWidth);
            if (inner > 0 && Math.abs(dz) < inner) {
                double holeHalfWidth = Math.sqrt(inner * inner - dz * dz);
                double holeX0 = snapToPixel(x - holeHalfWidth);
                double holeX1 = snapToPixel(x + holeHalfWidth);
                drawSpan(x0, holeX0 - x0 < PIXEL ? x0 + PIXEL : holeX0, z0, y, rgb, alpha);
                drawSpan(x1 - holeX1 < PIXEL ? x1 - PIXEL : holeX1, x1, z0, y, rgb, alpha);
            } else {
                drawSpan(x0, x1, z0, y, rgb, alpha);
            }
        }
    }

    private static void drawTurningArcs(double x, double y, double z, int outer, int thickness, int count, float seconds) {
        double centreX = snapToPixel(x), centreZ = snapToPixel(z);
        double arcSpacing = 2 * Math.PI / count;
        double arcLength = arcSpacing - 0.52f;
        double rotation = Math.floor(seconds * FRAMES_PER_SECOND * 2) / (FRAMES_PER_SECOND * 2);
        for (int row = -outer; row < outer; row++) {
            int startCol = 0, rgb = -1;
            for (int col = -outer; col <= outer; col++) {
                int pixelRgb = -1;
                double px = col + 0.5, pz = row + 0.5;
                double distance = Math.sqrt(px * px + pz * pz);
                if (distance < outer && distance >= outer - thickness) {
                    double angle = Mth.positiveModulo(Math.atan2(pz, px) - rotation, arcSpacing);
                    if (angle < arcLength) {
                        if ((arcLength - angle) * distance < 3) pixelRgb = 0xD6FFF8;
                        else pixelRgb = ARC_SHADES[Math.min(thickness - 1, (int) (outer - distance))];
                    }
                }
                if (pixelRgb == rgb) continue;
                if (rgb >= 0) drawSpan(centreX + startCol * PIXEL, centreX + col * PIXEL, centreZ + row * PIXEL, y, rgb, 235);
                startCol = col;
                rgb = pixelRgb;
            }
        }
    }

    private static void drawRect(double x, double y, double z, Vec3 direction, double from, double to, float halfWidth, int rgb,
            int alpha) {
        if (to <= from || alpha <= 0) return;

        double sideX = -direction.z * halfWidth, sideZ = direction.x * halfWidth;
        double[] cornerX = {x + direction.x * from + sideX, x + direction.x * to + sideX, x + direction.x * to - sideX,
                x + direction.x * from - sideX};
        double[] cornerZ = {z + direction.z * from + sideZ, z + direction.z * to + sideZ, z + direction.z * to - sideZ,
                z + direction.z * from - sideZ};
        int row = Mth.floor(Arrays.stream(cornerZ).min().getAsDouble() / PIXEL);
        int lastRow = Mth.ceil(Arrays.stream(cornerZ).max().getAsDouble() / PIXEL);
        for (; row < lastRow; row++) {
            double z0 = row * (double) PIXEL;
            double rowCentre = z0 + PIXEL / 2;
            double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE;
            for (int corner = 0; corner < 4; corner++) {
                int nextCorner = (corner + 1) % 4;
                if ((cornerZ[corner] - rowCentre) * (cornerZ[nextCorner] - rowCentre) > 0 || cornerZ[corner] == cornerZ[nextCorner]) {
                    continue;
                }
                double crossingX = cornerX[corner] + (cornerX[nextCorner] - cornerX[corner])
                        * ((rowCentre - cornerZ[corner]) / (cornerZ[nextCorner] - cornerZ[corner]));
                minX = Math.min(minX, crossingX);
                maxX = Math.max(maxX, crossingX);
            }
            if (maxX < minX) continue;
            double x0 = snapToPixel(minX);
            drawSpan(x0, Math.max(snapToPixel(maxX), x0 + PIXEL), z0, y, rgb, alpha);
        }
    }

    private static void drawSpan(double x0, double x1, double z, double y, int rgb, int alpha) {
        if (x1 <= x0) return;
        float ax = (float) (x0 - cameraPos.x);
        float bx = (float) (x1 - cameraPos.x);
        float az = (float) (z - cameraPos.z);
        float bz = (float) (z + PIXEL - cameraPos.z);
        float cy = (float) (y - cameraPos.y);
        int argb = alpha << 24 | rgb & 0xFFFFFF;
        vertices.addVertex(ax, cy, az).setColor(argb);
        vertices.addVertex(bx, cy, az).setColor(argb);
        vertices.addVertex(bx, cy, bz).setColor(argb);
        vertices.addVertex(ax, cy, bz).setColor(argb);
    }

    private static double snapToPixel(double value) { return Math.round(value / PIXEL) * (double) PIXEL; }

    private static void drawOrb(int id, OrbView view) {
        int age = view.ageTicks + (int) ((now - view.receivedAt) / 50);
        if (age > MegaOrbs.LIFE_TICKS - 60 && age / 4 % 2 == 0) return;
        Vec3 pos = getOrbPosition(view, now).add(0, ORB_HOVER_HEIGHT + Mth.sin(time * 0.15f + id) * 0.06f, 0);
        Matrix4f matrix = createMatrix(pos, cameraRotation);
        float pixelSize = getPixelSize(pos);
        drawCircle(matrix, 0.27f, pixelSize, ORB_RGB, 70);
        drawCircle(matrix, 0.17f, pixelSize, ORB_RGB, 230);
        drawCircle(matrix, 0.1f, pixelSize, ORB_CORE_RGB, 255);
    }

    private static void drawArrow(Vec3 ground, float age) {
        int frame = (int) (age * FRAMES_PER_SECOND);
        int heightPixels;
        if (frame < ARROW_DROP_HEIGHTS.length) heightPixels = ARROW_DROP_HEIGHTS[frame];
        else heightPixels = ARROW_BOB_HEIGHTS[frame % ARROW_BOB_HEIGHTS.length];
        Vec3 pos = ground.add(0, 1.3, 0);
        float pixelSize = getPixelSize(pos);
        float yaw = Minecraft.getInstance().gameRenderer.getMainCamera().getYRot();
        Matrix4f matrix = createMatrix(pos, new Quaternionf().rotationY((float) Math.PI - yaw * Mth.DEG_TO_RAD));
        for (int row = 0; row < ARROW_PIXELS.length; row++) {
            for (int col = 0; col < ARROW_PIXELS[row].length(); col++) {
                int shade = ARROW_KEYS.indexOf(ARROW_PIXELS[row].charAt(col));
                if (shade < 0) continue;
                drawSquare(matrix, (col - ARROW_PIXELS[row].length() / 2f) * pixelSize,
                        (ARROW_PIXELS.length - 1 - row + heightPixels) * pixelSize, pixelSize, ARROW_SHADES[shade], 255);
            }
        }
    }

    private static void drawOrbStream(Entity entity, TimedEffect timed, float progress) {
        Vec3 from = timed.from.add(0, ORB_HOVER_HEIGHT, 0);
        Vec3 to = entity.getPosition(partialTick).add(0, entity.getBbHeight() * 0.6, 0);
        Vec3 control = from.lerp(to, 0.5).add(0, 1.5, 0);
        for (int trail = 0; trail < 6; trail++) {
            float trailProgress = progress - trail * 0.06f;
            if (trailProgress < 0) break;
            float remaining = 1 - trailProgress;
            Vec3 pos = from.scale(remaining * remaining).add(control.scale(2 * remaining * trailProgress))
                    .add(to.scale(trailProgress * trailProgress));
            float pixelSize = getPixelSize(pos) * (trail == 0 ? 2f : 1.3f);
            drawSquare(createMatrix(pos, cameraRotation), -pixelSize / 2, -pixelSize / 2, pixelSize, trail == 0 ? ORB_CORE_RGB : timed.rgb,
                    Math.round(255 * (1 - trail / 6f)));
        }
    }

    private static void drawProtectBubble(Entity entity, TimedEffect timed, float progress) {
        Vec3 pos = entity.getPosition(partialTick).add(0, entity.getBbHeight() / 2, 0);
        float growth = 1;
        if (progress < 0.15f) growth = progress / 0.15f;
        else if (progress > 1 - 0.2f) growth = (1 - progress) / 0.2f;
        float blockFlash = 0;
        for (TimedEffect other : TIMED_EFFECTS) {
            if (other.kind == MegaFightNet.CUE_BLOCKED && other.entityId == timed.entityId) {
                blockFlash = Math.max(blockFlash, 1 - (now - other.startedAt) / (float) Math.max(1, other.durationMillis));
            }
        }

        Matrix4f matrix = createMatrix(pos, cameraRotation);
        float pixelSize = getPixelSize(pos) * 2;
        float radius = Math.max(entity.getBbWidth(), entity.getBbHeight()) * 0.75f * (0.6f + 0.4f * growth) * (1 + 0.12f * blockFlash);
        drawCircle(matrix, radius, pixelSize, timed.rgb, Math.round((60 + 90 * blockFlash) * growth));
        drawShape(matrix, radius, pixelSize, 0xDFF2FF, Math.round(200 * growth), (x, y) -> {
            float distance = Mth.sqrt(x * x + y * y);
            return distance <= radius && distance >= radius - pixelSize;
        });
    }

    private static void drawLockBrackets(Entity boss) {
        Vec3 pos = boss.getPosition(partialTick).add(0, boss.getBbHeight() / 2, 0);
        float radius = Math.max(boss.getBbWidth(), boss.getBbHeight()) * 0.6f + 0.2f;
        if (!(pos.distanceTo(cameraPos) > Math.max(4.5, radius * 1.8))) return;
        float pixelSize = getPixelSize(pos);
        float inner = radius + ((int) (time / 20) % 2 == 0 ? 0 : 2 * pixelSize);
        drawShape(createMatrix(pos, cameraRotation), inner + pixelSize, pixelSize, 0xFF5A5A, 230, (x, y) -> {
            float distance = Mth.sqrt(x * x + y * y);
            return distance >= inner && distance < inner + pixelSize && Math.abs(Mth.atan2(y, Math.abs(x))) <= 0.9f;
        });
    }

    private static void drawCircle(Matrix4f matrix, float radius, float pixelSize, int rgb, int alpha) {
        drawShape(matrix, radius, pixelSize, rgb, alpha, (x, y) -> x * x + y * y <= radius * radius);
    }

    private static void drawShape(Matrix4f matrix, float reach, float pixelSize, int rgb, int alpha, PixelShape shape) {
        int cells = Mth.ceil(reach / pixelSize) + 1;
        for (int i = -cells; i < cells; i++) {
            for (int j = -cells; j < cells; j++) {
                if (shape.covers((i + 0.5f) * pixelSize, (j + 0.5f) * pixelSize)) {
                    drawSquare(matrix, i * pixelSize, j * pixelSize, pixelSize, rgb, alpha);
                }
            }
        }
    }

    private static void drawSquare(Matrix4f matrix, float x, float y, float size, int rgb, int alpha) {
        int argb = alpha << 24 | rgb & 0xFFFFFF;
        vertices.addVertex(matrix, x, y, 0.05f).setColor(argb);
        vertices.addVertex(matrix, x + size, y, 0.05f).setColor(argb);
        vertices.addVertex(matrix, x + size, y + size, 0.05f).setColor(argb);
        vertices.addVertex(matrix, x, y + size, 0.05f).setColor(argb);
    }

    private static Matrix4f createMatrix(Vec3 pos, Quaternionf rotation) {
        return new Matrix4f().translate((float) (pos.x - cameraPos.x), (float) (pos.y - cameraPos.y), (float) (pos.z - cameraPos.z))
                .rotate(rotation);
    }

    private static float getPixelSize(Vec3 pos) {
        return PIXEL * Math.max(1f, (float) pos.distanceTo(cameraPos) / 6f);
    }
}
