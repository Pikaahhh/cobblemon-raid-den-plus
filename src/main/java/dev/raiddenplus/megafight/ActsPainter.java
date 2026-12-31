package dev.raiddenplus.megafight;

import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.RaidRender;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.*;

final class ActsPainter implements GuardPen.Out {
    static final int ORDER_SOLID = 32;
    static final int ORDER_GROUND = 33;
    static final int ORDER_BLEND = 34;
    static final int ORDER_ADD = 35;
    private static final String WHITE = "ruin_core";

    private static final class Quads {
        final RenderType type;
        final ResourceLocation texture;
        final int order;
        final boolean sorted;
        float[] vertices = new float[20 * 256];
        int[] argb = new int[256];
        long[] sortKeys = new long[256];
        int count;

        Quads(RenderType type, ResourceLocation texture, int order, boolean sorted) {
            this.type = type;
            this.texture = texture;
            this.order = order;
            this.sorted = sorted;
        }

        void add(double[] corners, float[] uv, int colour, Vec3 cameraPos) {
            if (count == argb.length) {
                vertices = Arrays.copyOf(vertices, vertices.length * 2);
                argb = Arrays.copyOf(argb, count * 2);
                sortKeys = Arrays.copyOf(sortKeys, count * 2);
            }

            int offset = count * 20;
            float sumX = 0, sumY = 0, sumZ = 0;
            for (int k = 0; k < 12; k += 3) {
                sumX += vertices[offset + k] = (float) (corners[k] - cameraPos.x);
                sumY += vertices[offset + k + 1] = (float) (corners[k + 1] - cameraPos.y);
                sumZ += vertices[offset + k + 2] = (float) (corners[k + 2] - cameraPos.z);
            }

            System.arraycopy(uv, 0, vertices, offset + 12, 8);
            argb[count] = colour;
            // Draws the furthest squares first or the close ones wouldn't blend over them. The low half is which square it is
            if (sorted) {
                sortKeys[count] = (long) (Integer.MAX_VALUE - Float.floatToIntBits(sumX * sumX + sumY * sumY + sumZ * sumZ)) << 32 | count;
            }
            count++;
        }

        void submit() {
            if (count == 0 || !RaidRender.loadTexture(texture).isDone()) return;
            if (sorted) Arrays.sort(sortKeys, 0, count);
            RaidRender.submit(order, type, consumer -> {
                for (int i = 0; i < count; i++) {
                    int quad = sorted ? (int) sortKeys[i] : i;
                    int offset = quad * 20;
                    for (int k = 0; k < 4; k++) {
                        consumer.addVertex(vertices[offset + k * 3], vertices[offset + k * 3 + 1], vertices[offset + k * 3 + 2])
                                .setUv(vertices[offset + 12 + k * 2], vertices[offset + 13 + k * 2]).setColor(argb[quad]);
                    }
                }
            });
        }
    }

    private final Map<String, Quads[]> sheets = new LinkedHashMap<>();
    private final List<ActView> views = new ArrayList<>();
    private final boolean sortsPlain;
    private Vec3 cameraPos = Vec3.ZERO;

    ActsPainter(boolean sortsPlain) { this.sortsPlain = sortsPlain; }

    void addView(String move, ActView view) {
        views.add(view);
        BossActsClient.addView(move, view);
    }

    void draw(WorldRenderContext context, boolean hidden) {
        if (!MegaFightClient.isActive()) return;
        ActView.partialTick = context.tickCounter().getGameTimeDeltaPartialTick(false);
        GuardPen pen = createPen(context);
        pen.isGroundHidden = hidden;
        double now = HandFxClient.now();
        for (ActView view : views) {
            try {
                view.draw(pen, now);
            } catch (RuntimeException e) {
                view.clear();
                RaidDenPlus.LOGGER.error("Mega fight: drawing {} failed and was stopped", view.getClass().getSimpleName(), e);
            }
        }
        submit();
    }

    GuardPen createPen(WorldRenderContext context) {
        for (Quads[] sheet : sheets.values()) {
            for (Quads quads : sheet) quads.count = 0;
        }
        Vector3f right = getRightVector(context.camera()), up = context.camera().getUpVector();
        cameraPos = context.camera().getPosition();
        return new GuardPen(this, new double[]{cameraPos.x, cameraPos.y, cameraPos.z}, new double[]{right.x, right.y, right.z},
                new double[]{up.x, up.y, up.z});
    }

    static Vector3f getRightVector(Camera camera) {
        return new Vector3f(camera.getLookVector()).cross(camera.getUpVector()).normalize();
    }

    void submit() {
        for (Quads[] sheet : sheets.values()) {
            sheet[2].submit();
            sheet[0].submit();
            sheet[1].submit();
        }
    }

    @Override public void quad(String sheet, double[] corners, float[] uv, int argb, boolean add) {
        getQuads(sheet)[add ? 1 : 0].add(corners, uv, argb, cameraPos);
    }

    @Override public void solid(String sheet, double[] corners, float[] uv, int argb) {
        getQuads(sheet)[2].add(corners, uv, argb, cameraPos);
    }

    private Quads[] getQuads(String sheet) {
        Quads[] existing = sheets.get(sheet);
        if (existing != null) return existing;
        return sheets.computeIfAbsent(sheet, key -> {
            boolean isGround = sheet.equals(GuardPen.GROUND_SHEET);
            boolean isPlain = sheet.isEmpty();
            String texture = sheet;
            if (isGround || isPlain) texture = WHITE;
            String name = "mega_" + texture.replaceAll("[:/.]", "_");
            ResourceLocation id = getTexture(texture);
            Quads blended = new Quads(getType(name + "_blend", texture, RaidRender.Blend.TRANSLUCENT, false), id,
                    isGround ? ORDER_GROUND : ORDER_BLEND, !isGround && (sortsPlain || !isPlain));
            Quads added = new Quads(getType(name + "_add", texture, RaidRender.Blend.LIGHTNING, false), id, ORDER_ADD, false);
            Quads solid = new Quads(getType(name + "_solid", texture, RaidRender.Blend.TRANSLUCENT, true), id, ORDER_SOLID, false);
            return new Quads[]{blended, added, solid};
        });
    }

    static RenderType getType(String name, String texture, RaidRender.Blend blend, boolean solid) {
        return RaidRender.getTexColorType(name, getTexture(texture), blend, solid);
    }

    private static ResourceLocation getTexture(String texture) {
        if (texture.contains(":")) return ResourceLocation.parse(texture);
        return RaidDenPlus.id("textures/mega_fx/" + texture + ".png");
    }

    static RenderType getWhiteType() {
        return getType("ruin_core_blend", WHITE, RaidRender.Blend.TRANSLUCENT, false);
    }
}
