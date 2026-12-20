package dev.raiddenplus.compat;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Collects one frame of the Tera catch's quads (TeraCatchFx) and returns them in runs of one texture: the solid ones, then
 * the see-through ones far to near, then the glowing ones.
 */
final class TeraCatchQuads implements TeraCatchFx.Sink {
    /** One quad, as Sink.quad takes it. */
    record Quad(String texture, boolean glow, Vec3 a, Vec3 b, Vec3 c, Vec3 d, float u0, float v0, float u1, float v1, int argb, double far) {
    }

    interface Layer {
        void draw(String texture, boolean glow, List<Quad> quads);
    }

    private final List<Quad> all = new ArrayList<>();
    private final Vec3 cam;

    TeraCatchQuads(Vec3 cam) {
        this.cam = cam;
    }

    @Override
    public void quad(String texture, boolean glow, Vec3 a, Vec3 b, Vec3 c, Vec3 d, float u0, float v0, float u1, float v1, int argb) {
        all.add(new Quad(texture, glow, a, b, c, d, u0, v0, u1, v1, argb, a.add(b).add(c).add(d).scale(0.25).distanceTo(cam)));
    }

    void layers(Layer out) {
        List<Quad> solid = new ArrayList<>(), clear = new ArrayList<>(), light = new ArrayList<>();
        for (Quad q : all) (q.glow ? light : q.argb >>> 24 == 255 ? solid : clear).add(q);
        solid.sort(Comparator.comparing(Quad::texture));
        clear.sort(Comparator.comparingDouble(Quad::far).reversed());
        light.sort(Comparator.comparing(Quad::texture));
        runs(solid, out);
        runs(clear, out);
        runs(light, out);
    }

    private static void runs(List<Quad> all, Layer out) {
        int from = 0;
        for (int i = 1; i <= all.size(); i++) {
            if (i < all.size() && all.get(i).texture.equals(all.get(from).texture)) continue;
            out.draw(all.get(from).texture, all.get(from).glow, all.subList(from, i));
            from = i;
        }
    }
}
