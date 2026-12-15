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

/**
 * Tinted GUI blits: GuiGraphics.blit with an ARGB colour set as the shader colour, and blending on, which the plain blit lacks.
 * Every GuiGraphics.blit is its own draw, so many regions of one texture in one colour can go through begin, add and draw
 * instead: the same quads GuiGraphics.blit would make, in the same order, drawn together.
 */
public final class RaidGui {
    private RaidGui() {}

    /** Draws the w x h region at (u, v) unscaled. */
    public static void blit(GuiGraphics g, ResourceLocation texture, int x, int y, float u, float v, int w, int h, int texW, int texH, int argb) {
        blit(g, texture, x, y, u, v, w, h, w, h, texW, texH, argb);
    }

    /** Draws the uw x vh region at (u, v) stretched to w x h. */
    public static void blit(GuiGraphics g, ResourceLocation texture, int x, int y, float u, float v, int w, int h, int uw, int vh, int texW, int texH,
                            int argb) {
        if (w <= 0 || h <= 0 || (argb >>> 24) == 0) return;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor((argb >> 16 & 255) / 255f, (argb >> 8 & 255) / 255f, (argb & 255) / 255f, (argb >>> 24) / 255f);
        g.blit(texture, x, y, w, h, u, v, uw, vh, texW, texH);
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        RenderSystem.disableBlend();
    }

    /** Starts a batch of blits. Nothing else may use the Tesselator until it's drawn. */
    public static BufferBuilder begin() {
        return Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
    }

    /** Adds the w x h region at (u, v) unscaled. */
    public static void add(GuiGraphics g, BufferBuilder quads, int x, int y, float u, float v, int w, int h, int texW, int texH) {
        add(g, quads, x, y, u, v, w, h, w, h, texW, texH);
    }

    /** Adds the uw x vh region at (u, v) stretched to w x h, worked out just as GuiGraphics.blit does it. */
    public static void add(GuiGraphics g, BufferBuilder quads, int x, int y, float u, float v, int w, int h, int uw, int vh, int texW, int texH) {
        if (w <= 0 || h <= 0) return;
        Matrix4f pose = g.pose().last().pose();
        float u0 = (u + 0f) / texW, u1 = (u + uw) / texW, v0 = (v + 0f) / texH, v1 = (v + vh) / texH;
        int x2 = x + w, y2 = y + h;
        quads.addVertex(pose, x, y, 0).setUv(u0, v0);
        quads.addVertex(pose, x, y2, 0).setUv(u0, v1);
        quads.addVertex(pose, x2, y2, 0).setUv(u1, v1);
        quads.addVertex(pose, x2, y, 0).setUv(u1, v0);
    }

    /** Draws a batch from begin in one go, with the same state blit sets. */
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
