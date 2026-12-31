package dev.raiddenplus.compat;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;

public final class RaidGui {
    public static BufferBuilder begin() {
        return Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
    }

    public static void addQuad(GuiGraphics graphics, BufferBuilder quads, int x, int y, float u, float v, int width, int height,
            int textureWidth, int textureHeight) {
        addQuad(graphics, quads, x, y, u, v, width, height, width, textureWidth, textureHeight);
    }

    static void addQuad(GuiGraphics graphics, BufferBuilder quads, int x, int y, float u, float v, int width, int height, int regionWidth,
            int textureWidth, int textureHeight) {
        if (width <= 0 || height <= 0) return;
        Matrix4f pose = graphics.pose().last().pose();
        float u0 = u / textureWidth;
        float u1 = (u + regionWidth) / textureWidth;
        float v0 = v / textureHeight;
        float v1 = (v + height) / textureHeight;
        quads.addVertex(pose, x, y, 0).setUv(u0, v0);
        quads.addVertex(pose, x, y + height, 0).setUv(u0, v1);
        quads.addVertex(pose, x + width, y + height, 0).setUv(u1, v1);
        quads.addVertex(pose, x + width, y, 0).setUv(u1, v0);
    }

    public static void draw(BufferBuilder quads, ResourceLocation texture, int argb) {
        MeshData mesh = quads.build();
        if (mesh == null) return;
        if ((argb >>> 24) == 0) {
            mesh.close();
            return;
        }
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor((argb >> 16 & 255) / 255f, (argb >> 8 & 255) / 255f, (argb & 255) / 255f, (argb >>> 24) / 255f);
        RenderSystem.setShaderTexture(0, texture);
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        BufferUploader.drawWithShader(mesh);
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        RenderSystem.disableBlend();
    }
}
