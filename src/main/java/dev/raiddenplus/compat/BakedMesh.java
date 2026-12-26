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

/** Raid geometry kept on the GPU between frames, written in the den's own frame and moved to the camera at each draw. */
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

    BakedMesh(boolean offsetUniform) {
        this.offsetUniform = offsetUniform;
    }

    boolean empty() {
        return !built && pending == null;
    }

    void rebuild(Consumer<VertexConsumer> body) {
        pending = body;
    }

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
            built = true;
        }
        if (buffer == null || AfterPack.keep(type, buffer, offsetUniform, x, y, z)) return;
        type.setupRenderState();
        ShaderInstance shader = RenderSystem.getShader();
        if (shader != null) {
            Matrix4f view = RenderSystem.getModelViewMatrix();
            if (offsetUniform) {
                RaidRender.denOffset(x, y, z);
            } else {
                view = VIEW.set(view).translate(x, y, z);
            }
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
