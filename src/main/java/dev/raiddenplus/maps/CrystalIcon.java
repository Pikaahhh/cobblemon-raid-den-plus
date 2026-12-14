package dev.raiddenplus.maps;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.util.FastColor;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Draws Raid Dens' crystal model flat from the front into a small image, for the den map icons. The model is read from its
 * Bedrock geometry file and drawn with the given texture: every cube face is projected straight onto the image, nearest face wins,
 * sides a little darker than the front.
 */
final class CrystalIcon {
    private static final int SIZE = 96, SCALE = 4, CENTRE_X = 12, TOP_Y = 20;

    private record Face(double[] origin, double[] s, double[] t, int u, int v, int du, int dv, float shade) {}

    private final List<Face> faces = new ArrayList<>();

    CrystalIcon(JsonObject geometryFile) {
        JsonObject geometry = geometryFile.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
        for (JsonElement bone : geometry.getAsJsonArray("bones")) {
            JsonArray cubes = bone.getAsJsonObject().getAsJsonArray("cubes");
            if (cubes == null) continue;
            for (JsonElement cube : cubes) addCube(cube.getAsJsonObject());
        }
    }

    private void addCube(JsonObject cube) {
        double[] o = vec(cube, "origin"), size = vec(cube, "size"), pivot = vec(cube, "pivot"), rotation = vec(cube, "rotation");
        JsonArray uv = cube.getAsJsonArray("uv");
        int u = uv.get(0).getAsInt(), v = uv.get(1).getAsInt();
        int w = (int) size[0], h = (int) size[1], d = (int) size[2];
        double x0 = o[0], x1 = o[0] + size[0], y0 = o[1], y1 = o[1] + size[1], z0 = o[2], z1 = o[2] + size[2];
        // Box UV layout: top row up and down, second row east, north, west, south.
        face(pivot, rotation, new double[]{x1, y1, z0}, new double[]{x0, y1, z0}, new double[]{x1, y0, z0}, u + d, v + d, w, h, 1f);
        face(pivot, rotation, new double[]{x0, y1, z1}, new double[]{x1, y1, z1}, new double[]{x0, y0, z1}, u + 2 * d + w, v + d, w, h, 1f);
        face(pivot, rotation, new double[]{x1, y1, z1}, new double[]{x1, y1, z0}, new double[]{x1, y0, z1}, u, v + d, d, h, 0.8f);
        face(pivot, rotation, new double[]{x0, y1, z0}, new double[]{x0, y1, z1}, new double[]{x0, y0, z0}, u + d + w, v + d, d, h, 0.8f);
        face(pivot, rotation, new double[]{x1, y1, z1}, new double[]{x0, y1, z1}, new double[]{x1, y1, z0}, u + d, v, w, d, 1f);
        face(pivot, rotation, new double[]{x1, y0, z0}, new double[]{x0, y0, z0}, new double[]{x1, y0, z1}, u + d + w, v, w, d, 0.6f);
    }

    private void face(double[] pivot, double[] rotation, double[] o, double[] s, double[] t, int u, int v, int du, int dv, float shade) {
        double[] origin = view(rotate(o, pivot, rotation));
        double[] sEnd = view(rotate(s, pivot, rotation)), tEnd = view(rotate(t, pivot, rotation));
        faces.add(new Face(origin, minus(sEnd, origin), minus(tEnd, origin), u, v, du, dv, shade));
    }

    /** The model drawn with this texture, SIZE x SIZE, transparent round it. */
    NativeImage draw(NativeImage texture) {
        NativeImage image = new NativeImage(SIZE, SIZE, true);
        double[] depth = new double[SIZE * SIZE];
        Arrays.fill(depth, Double.MAX_VALUE);
        int tw = texture.getWidth(), th = texture.getHeight();
        for (Face f : faces) {
            double det = f.s[0] * f.t[1] - f.s[1] * f.t[0];
            if (Math.abs(det) < 1e-9) continue;
            double minX = Math.min(Math.min(f.origin[0], f.origin[0] + f.s[0]), Math.min(f.origin[0] + f.t[0], f.origin[0] + f.s[0] + f.t[0]));
            double maxX = Math.max(Math.max(f.origin[0], f.origin[0] + f.s[0]), Math.max(f.origin[0] + f.t[0], f.origin[0] + f.s[0] + f.t[0]));
            double minY = Math.min(Math.min(f.origin[1], f.origin[1] + f.s[1]), Math.min(f.origin[1] + f.t[1], f.origin[1] + f.s[1] + f.t[1]));
            double maxY = Math.max(Math.max(f.origin[1], f.origin[1] + f.s[1]), Math.max(f.origin[1] + f.t[1], f.origin[1] + f.s[1] + f.t[1]));
            for (int py = Math.max(0, (int) (minY * SCALE) - 1); py < Math.min(SIZE, (int) (maxY * SCALE) + 2); py++) {
                for (int px = Math.max(0, (int) (minX * SCALE) - 1); px < Math.min(SIZE, (int) (maxX * SCALE) + 2); px++) {
                    double x = (px + 0.5) / SCALE - f.origin[0], y = (py + 0.5) / SCALE - f.origin[1];
                    double a = (x * f.t[1] - y * f.t[0]) / det, b = (f.s[0] * y - f.s[1] * x) / det;
                    if (a < 0 || a >= 1 || b < 0 || b >= 1) continue;
                    double z = f.origin[2] + a * f.s[2] + b * f.t[2];
                    if (z >= depth[py * SIZE + px]) continue;
                    int colour = texture.getPixelRGBA(Math.min(tw - 1, (int) (f.u + a * f.du)), Math.min(th - 1, (int) (f.v + b * f.dv)));
                    if (FastColor.ABGR32.alpha(colour) < 8) continue;
                    depth[py * SIZE + px] = z;
                    image.setPixelRGBA(px, py, shaded(colour, f.shade));
                }
            }
        }
        return image;
    }

    private static int shaded(int abgr, float shade) {
        return FastColor.ABGR32.color(255, Math.round(FastColor.ABGR32.blue(abgr) * shade), Math.round(FastColor.ABGR32.green(abgr) * shade),
                Math.round(FastColor.ABGR32.red(abgr) * shade));
    }

    /** Model pixels to image pixels: x flipped (Bedrock's x runs the other way), y down, looking along +z. */
    private static double[] view(double[] p) {
        return new double[]{CENTRE_X - p[0], TOP_Y - p[1], p[2]};
    }

    /** Bedrock rotation about the pivot, in degrees, applied z, then y, then x. */
    private static double[] rotate(double[] p, double[] pivot, double[] degrees) {
        double x = p[0] - pivot[0], y = p[1] - pivot[1], z = p[2] - pivot[2];
        double rx = Math.toRadians(degrees[0]), ry = Math.toRadians(degrees[1]), rz = Math.toRadians(degrees[2]);
        double nx = x * Math.cos(rz) - y * Math.sin(rz), ny = x * Math.sin(rz) + y * Math.cos(rz);
        x = nx;
        y = ny;
        nx = x * Math.cos(ry) + z * Math.sin(ry);
        double nz = -x * Math.sin(ry) + z * Math.cos(ry);
        x = nx;
        z = nz;
        ny = y * Math.cos(rx) - z * Math.sin(rx);
        nz = y * Math.sin(rx) + z * Math.cos(rx);
        return new double[]{x + pivot[0], ny + pivot[1], nz + pivot[2]};
    }

    private static double[] minus(double[] a, double[] b) {
        return new double[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }

    private static double[] vec(JsonObject cube, String key) {
        JsonArray array = cube.getAsJsonArray(key);
        if (array == null) return new double[3];
        return new double[]{array.get(0).getAsDouble(), array.get(1).getAsDouble(), array.get(2).getAsDouble()};
    }
}
