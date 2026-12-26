package dev.raiddenplus.compat;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;

/** Draws tinted GUI textures. */
public final class RaidGui {
    private RaidGui() {
    }

    public static void blit(GuiGraphics g, ResourceLocation texture, int x, int y, float u, float v, int w, int h, int texW, int texH,
            int argb) {
        blit(g, texture, x, y, u, v, w, h, w, h, texW, texH, argb);
    }

    public static void blit(GuiGraphics g, ResourceLocation texture, int x, int y, float u, float v, int w, int h, int uw, int vh, int texW,
            int texH, int argb) {
        if (w <= 0 || h <= 0 || (argb >>> 24) == 0) return;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor((argb >> 16 & 255) / 255f, (argb >> 8 & 255) / 255f, (argb & 255) / 255f, (argb >>> 24) / 255f);
        g.blit(texture, x, y, w, h, u, v, uw, vh, texW, texH);
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        RenderSystem.disableBlend();
    }

    public static BufferBuilder begin() {
        return Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
    }

    public static void add(GuiGraphics g, BufferBuilder quads, int x, int y, float u, float v, int w, int h, int texW, int texH) {
        add(g, quads, x, y, u, v, w, h, w, h, texW, texH);
    }

    public static void add(GuiGraphics g, BufferBuilder quads, int x, int y, float u, float v, int w, int h, int uw, int vh, int texW,
            int texH) {
        if (w <= 0 || h <= 0) return;
        Matrix4f pose = g.pose().last().pose();
        float u0 = (u + 0f) / texW;
        float u1 = (u + uw) / texW;
        float v0 = (v + 0f) / texH;
        float v1 = (v + vh) / texH;
        int x2 = x + w;
        int y2 = y + h;
        quads.addVertex(pose, x, y, 0).setUv(u0, v0);
        quads.addVertex(pose, x, y2, 0).setUv(u0, v1);
        quads.addVertex(pose, x2, y2, 0).setUv(u1, v1);
        quads.addVertex(pose, x2, y, 0).setUv(u1, v0);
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
