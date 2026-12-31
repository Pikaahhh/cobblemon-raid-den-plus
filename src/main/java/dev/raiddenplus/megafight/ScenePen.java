package dev.raiddenplus.megafight;

import dev.raiddenplus.compat.RaidRender;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;

class ScenePen {
    static final class Batch {
        private float[] vertices = new float[5 * 256];
        private int[] colours = new int[256];
        int count;

        void addCorner(double x, double y, double z, double u, double v, int argb) {
            if (count == colours.length) {
                vertices = Arrays.copyOf(vertices, vertices.length * 2);
                colours = Arrays.copyOf(colours, count * 2);
            }
            vertices[count * 5] = (float) x;
            vertices[count * 5 + 1] = (float) y;
            vertices[count * 5 + 2] = (float) z;
            vertices[count * 5 + 3] = (float) u;
            vertices[count * 5 + 4] = (float) v;
            colours[count++] = argb;
        }

        void addCorner(double[] point, int argb) { addCorner(point[0], point[1], point[2], 0.5, 0.5, argb); }

        void draw(String name, ResourceLocation texture, RaidRender.Blend blend, double opacity) {
            if (count == 0) return;
            RaidRender.drawOnTop(RaidRender.getTexColorType(name, texture, blend, false), buffer -> {
                for (int corner = 0; corner < count; corner++) {
                    buffer.addVertex(vertices[corner * 5], vertices[corner * 5 + 1], vertices[corner * 5 + 2])
                            .setUv(vertices[corner * 5 + 3], vertices[corner * 5 + 4])
                            .setColor((int) ((colours[corner] >>> 24) * opacity) << 24 | colours[corner] & 0xFFFFFF);
                }
            });
        }
    }

    static final ResourceLocation TEXTURE = ResourceLocation.parse("cobblemon:textures/particle/white_ball.png");
    static final double PIXEL = 1 / 16.0;
    static final double[] X = {1, 0, 0};
    static final double[] Y = {0, 1, 0};
    static final double[] Z = {0, 0, 1};
    static final double[] HALO_LEVELS = {1, 0.82, 0.6, 0.38, 0.2, 0.08, 0};

    final Batch glow = new Batch();
    final Batch pixels = new Batch();
    double[] eye = new double[3];
    private final Batch unsortedPixels = new Batch();
    private long[] drawOrder = new long[4096];

    void begin(double[] eye) {
        this.eye = eye;
        glow.count = pixels.count = unsortedPixels.count = 0;
    }

    static double sumCornerDistances(double[] square) {
        double sum = 0;
        for (int i = 0; i < 12; i += 3) {
            sum += Math.sqrt(square[i] * square[i] + square[i + 1] * square[i + 1] + square[i + 2] * square[i + 2]);
        }
        return sum;
    }

    void addSquare(double[] corners, double distance, int argb) {
        int index = unsortedPixels.count / 4;
        if (index == drawOrder.length) drawOrder = Arrays.copyOf(drawOrder, index * 2);
        // For sorting by distance, furthest first. The other half of the number is which square it is
        drawOrder[index] = (long) (Integer.MAX_VALUE - Float.floatToIntBits((float) distance)) << 32 | index;
        for (int k = 0; k < 12; k += 3) unsortedPixels.addCorner(corners[k], corners[k + 1], corners[k + 2], 0.5, 0.5, argb);
    }

    void sortSquares() {
        int squareCount = unsortedPixels.count / 4;
        Arrays.sort(drawOrder, 0, squareCount);
        for (int i = 0; i < squareCount; i++) {
            for (int corner = (int) drawOrder[i] * 4, end = corner + 4; corner < end; corner++) {
                pixels.addCorner(unsortedPixels.vertices[corner * 5], unsortedPixels.vertices[corner * 5 + 1],
                        unsortedPixels.vertices[corner * 5 + 2], 0.5, 0.5, unsortedPixels.colours[corner]);
            }
        }
    }

    void addHalo(double[] centre, double[] right, double[] up, double radius, int sides, int rgb, double strength) {
        int bandCount = HALO_LEVELS.length - 1;
        for (int innerBand = 0; innerBand < bandCount; innerBand++) {
            for (int side = 0; side < sides; side++) {
                for (int corner = 0; corner < 4; corner++) {
                    int band;
                    if (corner == 0 || corner == 3) band = innerBand;
                    else band = innerBand + 1;
                    double distance = radius * band / bandCount;
                    double angle = 2 * Math.PI * (corner < 2 ? side : side + 1) / sides;
                    double x = Math.cos(angle) * distance, y = Math.sin(angle) * distance;
                    glow.addCorner(centre[0] + right[0] * x + up[0] * y, centre[1] + right[1] * x + up[1] * y,
                            centre[2] + right[2] * x + up[2] * y, 0.5, 0.5, argb(rgb, strength * HALO_LEVELS[band]));
                }
            }
        }
    }

    static double[] toArray(Vec3 v) { return new double[]{v.x, v.y, v.z}; }
    static double roundToQuarter(double a) { return Math.round(clamp01(a) * 4) / 4.0; }

    static double[] pointOnCircle(double angle, double distance, double y) {
        return new double[]{Math.cos(angle) * distance, y, Math.sin(angle) * distance};
    }

    static double[] normalise(double[] a) { return mul(a, 1 / Math.max(1e-9, lengthOf(a))); }
}
