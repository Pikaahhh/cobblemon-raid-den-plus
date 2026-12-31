package dev.raiddenplus.compat;

import com.mojang.blaze3d.vertex.VertexConsumer;

public class RaidGlowConsumer implements VertexConsumer {
    protected static final float[] NO_LAYERS = {};
    private final VertexConsumer base;
    protected final VertexConsumer glow;
    private final float[] pushDistances;
    private final int[] colours;
    private float x, y, z;
    private float u, v;
    private final float[] quadData = new float[32];
    private int cornerCount;
    protected final float[] grownCorners = new float[12];
    private final float[] edgeDirections = new float[24];

    public RaidGlowConsumer(VertexConsumer base, VertexConsumer glow, float[] pushDistances, float[] strength, int rgb) {
        this.base = base;
        this.glow = glow;
        this.pushDistances = pushDistances;
        colours = new int[pushDistances.length];
        for (int i = 0; i < pushDistances.length; i++) {
            colours[i] = 0xFF;
            for (int shift = 16; shift >= 0; shift -= 8) {
                colours[i] = colours[i] << 8 | Math.round(255 * Math.min(1, (rgb >> shift & 255) / 255f * strength[i]));
            }
        }
    }

    private void addCorner(float px, float py, float pz, float pu, float pv, float nx, float ny, float nz) {
        int offset = cornerCount * 8;
        quadData[offset] = px;
        quadData[offset + 1] = py;
        quadData[offset + 2] = pz;
        quadData[offset + 3] = pu;
        quadData[offset + 4] = pv;
        quadData[offset + 5] = nx;
        quadData[offset + 6] = ny;
        quadData[offset + 7] = nz;
        cornerCount = (cornerCount + 1) % 4;
        if (cornerCount == 0) drawGlow(quadData);
    }

    protected void drawGlow(float[] quad) {
        for (int layer = 0; layer < pushDistances.length; layer++) {
            // There's no point drawing black since it doesn't add any light
            if (colours[layer] == 0xFF000000) continue;
            for (int corner = 0; corner < 32; corner += 8) {
                glow.addVertex(quad[corner] + quad[corner + 5] * pushDistances[layer],
                        quad[corner + 1] + quad[corner + 6] * pushDistances[layer],
                        quad[corner + 2] + quad[corner + 7] * pushDistances[layer]).setColor(colours[layer])
                        .setUv(quad[corner + 3], quad[corner + 4]);
            }
        }
    }

    protected final void computeEdges(float[] quad) {
        for (int corner = 0; corner < 4; corner++) {
            int next = (corner + 1) % 4;
            computeEdge(quad, corner * 8, next * 8, corner * 6, next * 6 + 3);
        }
    }

    private void computeEdge(float[] quad, int from, int to, int edgeIndex, int oppositeIndex) {
        float x = quad[from] - quad[to];
        float y = quad[from + 1] - quad[to + 1];
        float z = quad[from + 2] - quad[to + 2];
        float length = (float) Math.sqrt(x * x + y * y + z * z);
        boolean noLength = length < 1e-4f;
        edgeDirections[edgeIndex] = noLength ? 0 : x / length;
        edgeDirections[edgeIndex + 1] = noLength ? 0 : y / length;
        edgeDirections[edgeIndex + 2] = noLength ? 0 : z / length;
        for (int i = 0; i < 3; i++) edgeDirections[oppositeIndex + i] = -edgeDirections[edgeIndex + i];
    }

    // Makes a face of the model a bit bigger for outlines and glows. Only pushing it out leaves gaps at the corners
    protected final void growQuad(float[] quad, float distance) {
        for (int corner = 0; corner < 4; corner++) {
            for (int axis = 0; axis < 3; axis++) {
                grownCorners[corner * 3 + axis] = quad[corner * 8 + axis] + quad[corner * 8 + 5 + axis] * distance
                        + edgeDirections[corner * 6 + axis] * distance + edgeDirections[corner * 6 + 3 + axis] * distance;
            }
        }
    }

    @Override
    public void addVertex(float x, float y, float z, int color, float u, float v, int overlay, int light, float nx, float ny, float nz) {
        base.addVertex(x, y, z, color, u, v, overlay, light, nx, ny, nz);
        addCorner(x, y, z, u, v, nx, ny, nz);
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

    @Override
    public VertexConsumer setNormal(float nx, float ny, float nz) {
        base.setNormal(nx, ny, nz);
        addCorner(x, y, z, u, v, nx, ny, nz);
        return this;
    }
}
