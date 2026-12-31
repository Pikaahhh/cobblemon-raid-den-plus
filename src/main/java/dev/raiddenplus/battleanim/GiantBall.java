package dev.raiddenplus.battleanim;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.RaidRender;
import dev.raiddenplus.compat.SvRaidFxRenderer;
import dev.raiddenplus.mega.DynamaxPalette;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.*;

public final class GiantBall {
    static final ResourceLocation TEXTURE = RaidDenPlus.id("textures/dynamax/giant_ball.png");
    private static final ResourceLocation[] COLOUR_TEXTURES = getTextures("energy_colour_f", 4);
    private static final ResourceLocation[] GLOW_TEXTURES = getTextures("energy_glow_f", 4);
    private static final ResourceLocation[] HALO_TEXTURES = getTextures("halo_", 2);
    private static final double[] HALO_PULSE = {1, 0.82, 0.66, 0.82};
    private static final Shell[] SHELLS = {new Shell(0.35, 180, 17, 17, 7), new Shell(1.15, 110, 10, 10, 4),
            new Shell(2.15, 130, 12, 12, 5)};
    private static final int[][] CAP_CORNERS = {{0, 3, 2, 1}, {1, 2, 3, 0}};
    private static final List<Layers> QUEUED = new ArrayList<>();
    private static boolean warned;

    private record Shell(double gap, float width, float height, float top, float side) {}

    private record Quad(Vector3f[] corners, float u0, float v0, float u1, float v1, float distance) {
        void draw(VertexConsumer consumer, int colour) {
            for (int i = 0; i < 4; i++) {
                float cornerU = i == 1 || i == 2 ? u1 : u0;
                float cornerV = i < 2 ? v0 : v1;
                consumer.addVertex(corners[i].x, corners[i].y, corners[i].z).setUv(cornerU, cornerV).setColor(colour);
            }
        }
    }

    record Layers(List<List<Quad>> shells, int frame, DynamaxPalette palette) {
        void submit() { QUEUED.add(this); }

        private void draw(int pass) {
            List<Quad> quads = new ArrayList<>(shells.get(Math.max(0, pass - 1)));
            if (quads.isEmpty()) return;
            if (pass == 0) quads.sort((a, b) -> Float.compare(b.distance, a.distance));
            RenderType type;
            if (pass == 0) {
                type = RaidRender.getTexColorType(palette.getTexture("giant_ball_colour"), palette.getTexture(COLOUR_TEXTURES[frame]),
                        RaidRender.Blend.TRANSLUCENT, false);
            } else {
                type = SvRaidFxRenderer.getGlowType(palette.getTexture(pass == 1 ? GLOW_TEXTURES[frame] : HALO_TEXTURES[pass - 2]));
            }
            int grey = pass < 2 ? 255 : (int) Math.round(255 * HALO_PULSE[frame]);
            RaidRender.draw(type, consumer -> quads.forEach(quad -> quad.draw(consumer, 0xFF000000 | grey << 16 | grey << 8 | grey)));
        }
    }

    private static ResourceLocation[] getTextures(String name, int count) {
        ResourceLocation[] textures = new ResourceLocation[count];
        for (int i = 0; i < count; i++) textures[i] = RaidDenPlus.id("textures/dynamax/" + name + i + ".png");
        return textures;
    }

    public static void drawQueued() {
        if (QUEUED.isEmpty()) return;
        List<Layers> queued = List.copyOf(QUEUED);
        QUEUED.clear();
        // Finishes drawing the balls first because these layers go over them
        Minecraft.getInstance().renderBuffers().bufferSource().endBatch();
        for (int pass = 0; pass < 4; pass++) for (Layers layers : queued) layers.draw(pass);
    }

    static @Nullable Layers capture(PosableModel model, PoseStack poseStack, double time) {
        if (!((Object) model.getRootPart() instanceof ModelPart root)) return warn("its model's root isn't a ModelPart");

        ModelPart.Cube[] halves = new ModelPart.Cube[2];
        ModelPart.Cube[] button = new ModelPart.Cube[1];
        Matrix4f[] poses = new Matrix4f[2];
        root.visit(poseStack, (pose, path, index, cube) -> {
            String name = path.substring(path.lastIndexOf('/') + 1);
            int half = -1;
            if (name.equals("lid")) half = 0;
            else if (name.equals("bottom")) half = 1;
            if (half < 0) return;
            if (halves[half] == null && isSize(cube, 8, 4, 8)) {
                halves[half] = cube;
                poses[half] = new Matrix4f(pose.pose());
            } else if (half == 0 && isSize(cube, 2, 2, 0)) button[0] = cube;
        });

        ModelPart.Cube lid = halves[0];
        ModelPart.Cube bottom = halves[1];
        if (lid == null || bottom == null) return warn("its lid or bottom 8 x 4 x 8 cube wasn't found (not poke_ball.geo.json's shape)");
        // Works out which way up the ball is and which way it's facing. The button is on the front
        int up = -1;
        if (button[0] != null && average(button[0].minY, button[0].maxY) < average(lid.minY, lid.maxY)) up = 1;
        int front = -1;
        if (button[0] == null || button[0].minZ < average(lid.minZ, lid.maxZ)) front = 1;
        List<List<Quad>> shells = List.of(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        for (int half = 0; half < 2; half++) {
            ModelPart.Cube cube = halves[half];
            float middle = half == 0 ? 6 : 2;
            Matrix4f pose = poses[half].translate(average(cube.minX, cube.maxX) / 16f, (average(cube.minY, cube.maxY) - up * middle) / 16f,
                    average(cube.minZ, cube.maxZ) / 16f).scale(1 / 16f, up / 16f, front / 16f);
            Vector3f centre = pose.transformPosition(new Vector3f(0, middle, 0));
            for (int layer = 0; layer < 3; layer++) {
                for (int face = 0; face < 5; face++) addFace(shells.get(layer), SHELLS[layer], half, face, pose, centre);
            }
        }
        return new Layers(shells, (int) Math.floor(time * 6) & 3, DynamaxPalette.getCurrent());
    }

    private static void addFace(List<Quad> quads, Shell shell, int half, int face, Matrix4f pose, Vector3f centre) {
        double halfWidth = 4 + shell.gap;
        double outerY = half == 0 ? 8 + shell.gap : -shell.gap;
        Vector3f[] corners = new Vector3f[4];
        for (int i = 0; i < 4; i++) {
            int corner;
            if (face == 0) corner = CAP_CORNERS[half][i];
            else corner = face - 1 + (i == 1 || i == 2 ? 1 : 0) & 3;
            boolean atEnd = face == 0 || (half == 0 ? i < 2 : i >= 2);
            double ringX = corner >= 2 ? -halfWidth : halfWidth;
            double ringY = 3;
            if (atEnd) ringY = outerY;
            else if (half == 0) ringY = 5;
            double ringZ;
            if (corner == 0 || corner == 3) ringZ = halfWidth;
            else ringZ = -halfWidth;
            corners[i] = pose.transformPosition(new Vector3f((float) ringX, (float) ringY, (float) ringZ));
        }

        Vector3f faceCentre = new Vector3f(corners[0]).add(corners[1]).add(corners[2]).add(corners[3]).mul(0.25f);
        Vector3f normal = new Vector3f(corners[1]).sub(corners[0]).cross(new Vector3f(corners[3]).sub(corners[0]));
        if (normal.dot(new Vector3f(faceCentre).sub(centre)) < 0) normal.negate();
        if (normal.dot(faceCentre) >= 0) return;
        float u = (half * 5 + face) * (shell.top + 1);
        float height = face == 0 ? shell.top : shell.side;
        // Otherwise the next face on the texture shows at the edge
        float inset = 0.02f;
        quads.add(new Quad(corners, (u + inset) / shell.width, inset / shell.height, (u + shell.top - inset) / shell.width,
                (height - inset) / shell.height, faceCentre.lengthSquared()));
    }

    private static boolean isSize(ModelPart.Cube cube, float x, float y, float z) {
        return isClose(cube.maxX - cube.minX, x) && isClose(cube.maxY - cube.minY, y) && isClose(cube.maxZ - cube.minZ, z);
    }

    private static boolean isClose(float size, float expected) {
        return Math.abs(Math.abs(size) - expected) < (expected == 0 ? 0.01f : 0.05f);
    }

    private static float average(float a, float b) { return (a + b) / 2; }

    private static @Nullable Layers warn(String reason) {
        if (!warned) {
            RaidDenPlus.LOGGER.warn("The Dynamax ball's energy layers can't be placed ({}), so the ball is drawn without them", reason);
        }
        warned = true;
        return null;
    }
}
