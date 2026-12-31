package dev.raiddenplus.compat;

import net.minecraft.world.phys.Vec3;

import java.util.*;

final class TeraCatchQuads {
    record Quad(String texture, boolean isGlow, Vec3 a, Vec3 b, Vec3 c, Vec3 d, float u0, float v0, float u1, float v1, int argb,
            double distance) {}

    interface Layer {
        void draw(String texture, boolean isGlow, List<Quad> quads);
    }

    private final List<Quad> opaque = new ArrayList<>();
    private final List<Quad> seeThrough = new ArrayList<>();
    private final List<Quad> glowing = new ArrayList<>();
    private final Vec3 cameraPos;

    TeraCatchQuads(Vec3 cameraPos) { this.cameraPos = cameraPos; }

    void addQuad(String texture, boolean isGlow, Vec3 a, Vec3 b, Vec3 c, Vec3 d, float u0, float v0, float u1, float v1, int argb) {
        double distance = a.add(b).add(c).add(d).scale(0.25).distanceTo(cameraPos);
        Quad quad = new Quad(texture, isGlow, a, b, c, d, u0, v0, u1, v1, argb, distance);
        if (isGlow) glowing.add(quad);
        else if (argb >>> 24 == 255) opaque.add(quad);
        else seeThrough.add(quad);
    }

    void drawLayers(Layer layer) {
        opaque.sort(Comparator.comparing(Quad::texture));
        // See-through ones have to go back to front or they'd hide each other
        seeThrough.sort(Comparator.comparingDouble(Quad::distance).reversed());
        glowing.sort(Comparator.comparing(Quad::texture));
        for (List<Quad> quads : List.of(opaque, seeThrough, glowing)) {
            int start = 0;
            for (int i = 1; i <= quads.size(); i++) {
                if (i < quads.size() && quads.get(i).texture.equals(quads.get(start).texture)) continue;
                layer.draw(quads.get(start).texture, quads.get(start).isGlow, quads.subList(start, i));
                start = i;
            }
        }
    }
}
