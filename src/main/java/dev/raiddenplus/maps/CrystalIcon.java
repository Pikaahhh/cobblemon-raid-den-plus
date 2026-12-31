package dev.raiddenplus.maps;

import com.google.gson.*;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.util.FastColor.ABGR32;

import java.util.*;

final class CrystalIcon {
    private static final int SIZE = 96;
    private static final int SCALE = 4;
    private static final int CENTRE_X = 12;
    private static final int TOP_Y = 20;

    private record Face(double[] origin, double[] sideU, double[] sideV, int u, int v, int uSize, int vSize, float shade) {}

    private final List<Face> faces = new ArrayList<>();

    CrystalIcon(JsonObject geometryFile) {
        JsonObject geometry = geometryFile.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
        for (JsonElement bone : geometry.getAsJsonArray("bones")) {
            JsonArray cubes = bone.getAsJsonObject().getAsJsonArray("cubes");
            if (cubes != null) for (JsonElement cube : cubes) addCube(cube.getAsJsonObject());
        }
    }

    private void addCube(JsonObject cube) {
        double[] from = readVector(cube, "origin");
        double[] size = readVector(cube, "size");
        double[] pivot = readVector(cube, "pivot");
        double[] rotation = readVector(cube, "rotation");
        JsonArray uv = cube.getAsJsonArray("uv");
        int u = uv.get(0).getAsInt(), v = uv.get(1).getAsInt();
        int width = (int) size[0];
        int height = (int) size[1];
        int depth = (int) size[2];
        double[][] corners = new double[8][]; // The corners of the box, the far side adds 1 for x, 2 for y and 4 for z
        for (int i = 0; i < 8; i++) {
            double[] corner = {from[0] + (i & 1) * size[0], from[1] + (i >> 1 & 1) * size[1], from[2] + (i >> 2) * size[2]};
            corners[i] = toImageSpace(rotate(corner, pivot, rotation));
        }

        addFace(corners[3], corners[2], corners[1], u + depth, v + depth, width, height, 1f);
        addFace(corners[6], corners[7], corners[4], u + 2 * depth + width, v + depth, width, height, 1f);
        addFace(corners[7], corners[3], corners[5], u, v + depth, depth, height, 0.8f);
        addFace(corners[2], corners[6], corners[0], u + depth + width, v + depth, depth, height, 0.8f);
        addFace(corners[7], corners[6], corners[3], u + depth, v, width, depth, 1f);
        addFace(corners[1], corners[0], corners[5], u + depth + width, v, width, depth, 0.6f);
    }

    private void addFace(double[] origin, double[] cornerU, double[] cornerV, int u, int v, int uSize, int vSize, float shade) {
        faces.add(new Face(origin, subtract(cornerU, origin), subtract(cornerV, origin), u, v, uSize, vSize, shade));
    }

    NativeImage draw(NativeImage texture) {
        NativeImage image = new NativeImage(SIZE, SIZE, true);
        double[] depths = new double[SIZE * SIZE];
        Arrays.fill(depths, Double.MAX_VALUE);
        for (Face face : faces) {
            double det = face.sideU[0] * face.sideV[1] - face.sideU[1] * face.sideV[0];
            if (Math.abs(det) < 1e-9) continue;
            double minX = face.origin[0] + Math.min(0, face.sideU[0]) + Math.min(0, face.sideV[0]);
            double maxX = face.origin[0] + Math.max(0, face.sideU[0]) + Math.max(0, face.sideV[0]);
            double minY = face.origin[1] + Math.min(0, face.sideU[1]) + Math.min(0, face.sideV[1]);
            double maxY = face.origin[1] + Math.max(0, face.sideU[1]) + Math.max(0, face.sideV[1]);
            for (int pixelY = Math.max(0, (int) (minY * SCALE) - 1); pixelY < Math.min(SIZE, (int) (maxY * SCALE) + 2); pixelY++) {
                for (int pixelX = Math.max(0, (int) (minX * SCALE) - 1); pixelX < Math.min(SIZE, (int) (maxX * SCALE) + 2); pixelX++) {
                    double x = (pixelX + 0.5) / SCALE - face.origin[0];
                    double y = (pixelY + 0.5) / SCALE - face.origin[1];
                    double alongU = (x * face.sideV[1] - y * face.sideV[0]) / det;
                    double alongV = (face.sideU[0] * y - face.sideU[1] * x) / det;
                    if (alongU < 0 || alongU >= 1 || alongV < 0 || alongV >= 1) continue;
                    double z = face.origin[2] + alongU * face.sideU[2] + alongV * face.sideV[2];
                    if (z >= depths[pixelY * SIZE + pixelX]) continue;
                    int colour = texture.getPixelRGBA(Math.min(texture.getWidth() - 1, (int) (face.u + alongU * face.uSize)),
                            Math.min(texture.getHeight() - 1, (int) (face.v + alongV * face.vSize)));
                    if (ABGR32.alpha(colour) < 8) continue;
                    depths[pixelY * SIZE + pixelX] = z;
                    image.setPixelRGBA(pixelX, pixelY, ABGR32.color(255, Math.round(ABGR32.blue(colour) * face.shade),
                            Math.round(ABGR32.green(colour) * face.shade), Math.round(ABGR32.red(colour) * face.shade)));
                }
            }
        }
        return image;
    }

    private static double[] toImageSpace(double[] point) {
        return new double[]{CENTRE_X - point[0], TOP_Y - point[1], point[2]};
    }

    // Bedrock models turn around z first, then y and then x
    private static double[] rotate(double[] point, double[] pivot, double[] degrees) {
        double x = point[0] - pivot[0], y = point[1] - pivot[1], z = point[2] - pivot[2];
        double rx = Math.toRadians(degrees[0]), ry = Math.toRadians(degrees[1]), rz = Math.toRadians(degrees[2]);
        double x1 = x * Math.cos(rz) - y * Math.sin(rz);
        double y1 = x * Math.sin(rz) + y * Math.cos(rz);
        double x2 = x1 * Math.cos(ry) + z * Math.sin(ry);
        double z2 = -x1 * Math.sin(ry) + z * Math.cos(ry);
        return new double[]{x2 + pivot[0], y1 * Math.cos(rx) - z2 * Math.sin(rx) + pivot[1],
                y1 * Math.sin(rx) + z2 * Math.cos(rx) + pivot[2]};
    }

    private static double[] subtract(double[] a, double[] b) {
        return new double[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }

    private static double[] readVector(JsonObject cube, String key) {
        JsonArray array = cube.getAsJsonArray(key);
        if (array == null) return new double[3];
        return new double[]{array.get(0).getAsDouble(), array.get(1).getAsDouble(), array.get(2).getAsDouble()};
    }
}
