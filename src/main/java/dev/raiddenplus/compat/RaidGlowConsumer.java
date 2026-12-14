package dev.raiddenplus.compat;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;

/**
 * Passes a Pokémon's vertices on to its own buffer and copies them full-bright to a glow buffer: the body itself, plus shells
 * pushed out along the face normals, each fainter than the last, so the Pokémon shines with a stepped halo round it. Used for the
 * raid intro's glow (SvRaidIntroClient.glow) and the raid scenes' (SvRaidFxClient.glow).
 */
public class RaidGlowConsumer implements VertexConsumer {
    private static final int FULL_BRIGHT = 0xF000F0;
    private final VertexConsumer base;
    protected final VertexConsumer glow;
    private final float[] push, strength;
    private final float r, g, b;
    private float x, y, z, u, v;

    /** push: how far each copy sits out along the normal (blocks); strength: how bright it is (0 to 1); rgb: the light's colour. */
    public RaidGlowConsumer(VertexConsumer base, VertexConsumer glow, float[] push, float[] strength, int rgb) {
        this.base = base;
        this.glow = glow;
        this.push = push;
        this.strength = strength;
        this.r = (rgb >> 16 & 255) / 255f;
        this.g = (rgb >> 8 & 255) / 255f;
        this.b = (rgb & 255) / 255f;
    }

    // a quad's four corners (x y z u v nx ny nz each), buffered so each copy gets whole quads
    private final float[] quad = new float[32];
    private int corners;

    private void copies(float px, float py, float pz, float pu, float pv, float nx, float ny, float nz) {
        int o = corners * 8;
        quad[o] = px;
        quad[o + 1] = py;
        quad[o + 2] = pz;
        quad[o + 3] = pu;
        quad[o + 4] = pv;
        quad[o + 5] = nx;
        quad[o + 6] = ny;
        quad[o + 7] = nz;
        if (++corners < 4) return;
        corners = 0;
        emit(quad);
    }

    /** Writes the copies of one whole quad. MaxGlow overrides this. */
    protected void emit(float[] quad) {
        for (int i = 0; i < push.length; i++) {
            float s = strength[i], d = push[i];
            int c = 0xFF000000 | Math.round(255 * Math.min(1, r * s)) << 16 | Math.round(255 * Math.min(1, g * s)) << 8 | Math.round(255 * Math.min(1, b * s));
            for (int k = 0; k < 32; k += 8) {
                glow.addVertex(quad[k] + quad[k + 5] * d, quad[k + 1] + quad[k + 6] * d, quad[k + 2] + quad[k + 7] * d, c, quad[k + 3], quad[k + 4],
                        OverlayTexture.NO_OVERLAY, FULL_BRIGHT, quad[k + 5], quad[k + 6], quad[k + 7]);
            }
        }
    }

    @Override
    public void addVertex(float x, float y, float z, int color, float u, float v, int overlay, int light, float nx, float ny, float nz) {
        base.addVertex(x, y, z, color, u, v, overlay, light, nx, ny, nz);
        copies(x, y, z, u, v, nx, ny, nz);
    }

    @Override
    public VertexConsumer addVertex(float x, float y, float z) {
        this.x = x;
        this.y = y;
        this.z = z;
        base.addVertex(x, y, z);
        return this;
    }

    @Override
    public VertexConsumer setColor(int r, int g, int b, int a) {
        base.setColor(r, g, b, a);
        return this;
    }

    @Override
    public VertexConsumer setColor(int argb) {
        base.setColor(argb);
        return this;
    }

    @Override
    public VertexConsumer setUv(float u, float v) {
        this.u = u;
        this.v = v;
        base.setUv(u, v);
        return this;
    }

    @Override
    public VertexConsumer setUv1(int u, int v) {
        base.setUv1(u, v);
        return this;
    }

    @Override
    public VertexConsumer setUv2(int u, int v) {
        base.setUv2(u, v);
        return this;
    }


    /** The normal is the entity format's last element, so the vertex is complete here. */
    @Override
    public VertexConsumer setNormal(float nx, float ny, float nz) {
        base.setNormal(nx, ny, nz);
        copies(x, y, z, u, v, nx, ny, nz);
        return this;
    }
}
