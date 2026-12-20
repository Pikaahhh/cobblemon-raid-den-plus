package dev.raiddenplus.compat;

import com.mojang.blaze3d.vertex.VertexConsumer;

/** A vertex consumer that draws nothing. */
final class NoVertices implements VertexConsumer {
    static final NoVertices INSTANCE = new NoVertices();

    private NoVertices() {}

    @Override
    public void addVertex(float x, float y, float z, int colour, float u, float v, int overlay, int light, float nx, float ny, float nz) {
    }

    @Override
    public VertexConsumer addVertex(float x, float y, float z) {
        return this;
    }

    @Override
    public VertexConsumer setColor(int r, int g, int b, int a) {
        return this;
    }

    @Override
    public VertexConsumer setUv(float u, float v) {
        return this;
    }

    @Override
    public VertexConsumer setUv1(int u, int v) {
        return this;
    }

    @Override
    public VertexConsumer setUv2(int u, int v) {
        return this;
    }

    @Override
    public VertexConsumer setNormal(float x, float y, float z) {
        return this;
    }
}
