package dev.raiddenplus.compat;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Raid geometry kept on the GPU between frames (RaidRender.submit with a mesh), written in the den's own frame and moved to the
 * camera at each draw: by the model-view matrix, or for the max_den shader by its DenOffset uniform. The renderer that holds it
 * calls {@link #rebuild} when the vertices change; the upload happens at the mesh's turn in RaidRender's queue, on the render
 * thread. A mesh that goes unused for UNUSED frames (the player left the den) frees its buffer.
 */
final class BakedMesh {
    private static final int UNUSED = 200;
    private static final List<BakedMesh> LIVE = new ArrayList<>();
    private static final Matrix4f VIEW = new Matrix4f();
    private static int frame;

    private final boolean offsetUniform;
    private @Nullable VertexBuffer buffer;
    private @Nullable Consumer<VertexConsumer> pending;
    private boolean built;
    private int used;

    /** offsetUniform: moved by max_den's DenOffset uniform rather than the model-view matrix. */
    BakedMesh(boolean offsetUniform) {
        this.offsetUniform = offsetUniform;
    }

    /** True when the mesh holds nothing yet (new, or freed after going unused) and needs a {@link #rebuild}. */
    boolean empty() {
        return !built && pending == null;
    }

    /** Has the mesh rewritten by body (den-frame vertices) at its next draw. */
    void rebuild(Consumer<VertexConsumer> body) {
        pending = body;
    }

    /** Draws the mesh with a render type, moved by (x, y, z) to camera-relative, the same way RaidRender.draw draws. */
    void draw(RenderType type, float x, float y, float z) {
        used = frame;
        if (pending != null) {
            BufferBuilder builder = Tesselator.getInstance().begin(type.mode(), type.format());
            pending.accept(builder);
            pending = null;
            MeshData mesh = builder.build();
            if (mesh == null) {
                free();
            } else {
                if (buffer == null) {
                    buffer = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
                    LIVE.add(this);
                }
                buffer.bind();
                buffer.upload(mesh);
                VertexBuffer.unbind();
            }
            built = true;   // an empty build stays built: nothing to draw until the next rebuild
        }
        if (buffer == null || AfterPack.keep(type, buffer, offsetUniform, x, y, z)) return;
        type.setupRenderState();
        ShaderInstance shader = RenderSystem.getShader();
        if (shader != null) {
            Matrix4f view = RenderSystem.getModelViewMatrix();
            if (offsetUniform) RaidRender.denOffset(x, y, z);
            else view = VIEW.set(view).translate(x, y, z);
            buffer.bind();
            buffer.drawWithShader(view, RenderSystem.getProjectionMatrix(), shader);
            VertexBuffer.unbind();
            if (offsetUniform) RaidRender.denOffset(0, 0, 0);
        }
        type.clearRenderState();
    }

    private void free() {
        if (buffer != null) {
            buffer.close();
            buffer = null;
            LIVE.remove(this);
        }
        built = false;
    }

    /** Once a frame (RaidRender): frees the buffers no one has drawn for a while. */
    static void sweep() {
        frame++;
        for (int i = LIVE.size() - 1; i >= 0; i--) {
            BakedMesh m = LIVE.get(i);
            if (frame - m.used > UNUSED) {
                m.free();
                m.pending = null;
            }
        }
    }
}
