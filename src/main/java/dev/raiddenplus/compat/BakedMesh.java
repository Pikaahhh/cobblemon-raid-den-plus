package dev.raiddenplus.compat;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.renderer.RenderType;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

public final class BakedMesh {
    static final int MAX_UNUSED_FRAMES = 200;
    private static final List<BakedMesh> LOADED_MESHES = new ArrayList<>();
    private static int currentFrame;

    private final boolean offsetUniform;
    private @Nullable VertexBuffer buffer;
    private @Nullable Consumer<VertexConsumer> pendingGeometry;
    private boolean isBuilt;
    private int lastUsedFrame;

    public BakedMesh(boolean offsetUniform) { this.offsetUniform = offsetUniform; }
    public boolean isEmpty() { return !isBuilt && pendingGeometry == null; }
    public void rebuild(Consumer<VertexConsumer> geometry) { pendingGeometry = geometry; }

    void draw(RenderType type, float x, float y, float z) {
        lastUsedFrame = currentFrame;
        if (pendingGeometry != null) {
            MeshData mesh = RaidRender.buildMesh(type, pendingGeometry);
            pendingGeometry = null;
            if (mesh == null) {
                free();
            } else {
                if (buffer == null) {
                    buffer = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
                    LOADED_MESHES.add(this);
                }
                RaidRender.upload(buffer, mesh);
            }
            isBuilt = true;
        }

        if (buffer == null || AfterPack.keepDraw(type, buffer, offsetUniform, x, y, z)) return;

        type.setupRenderState();
        RaidRender.draw(buffer, RenderSystem.getModelViewMatrix(), RenderSystem.getProjectionMatrix(), offsetUniform, x, y, z);
        type.clearRenderState();
    }

    private void free() {
        if (buffer != null) {
            buffer.close();
            buffer = null;
            LOADED_MESHES.remove(this);
        }
        isBuilt = false;
    }

    static void freeUnused() {
        currentFrame++;
        for (int i = LOADED_MESHES.size() - 1; i >= 0; i--) {
            BakedMesh mesh = LOADED_MESHES.get(i);
            if (currentFrame - mesh.lastUsedFrame <= MAX_UNUSED_FRAMES) continue;
            mesh.free();
            mesh.pendingGeometry = null;
        }
    }
}
