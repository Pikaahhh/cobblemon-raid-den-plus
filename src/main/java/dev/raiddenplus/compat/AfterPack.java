package dev.raiddenplus.compat;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.shaders.FogShape;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.level.material.FogType;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Draws the raid effects over a shader pack's finished picture. Iris masks off draws made with shaders it doesn't know, so
 * while a pack is in use the effects' draws are kept as they are made and {@link #finish} draws them after the pack's last
 * pass, tested against the world's depth.
 * <p>Render types join in through {@link #type}. Without a pack they draw as usual.
 */
public final class AfterPack {
    /** The order the kept draws are made in, which is the order they would have without a pack. */
    public static final int EARLY = 0, BODY = 1, RIM = 2, HALO = 3, GLOW = 4, FX_GLOW = 5, LATE = 6;
    /** For a type that takes its stage from when it is drawn ({@link #stage}). */
    public static final int AS_DRAWN = -1;

    private record Draw(int stage, int seq, Type type, VertexBuffer buffer, boolean pooled, boolean offsetUniform, float x, float y, float z, Matrix4f view) {}
    private static final List<Draw> DRAWS = new ArrayList<>();
    private static final Comparator<Draw> IN_ORDER = (a, b) -> a.stage != b.stage ? Integer.compare(a.stage, b.stage) : Integer.compare(a.seq, b.seq);
    private static final Map<RenderType, RenderType> WRAPPED = new HashMap<>();

    /** Reused each frame. Every CHECK frames the spare ones are freed. */
    private static final ArrayDeque<VertexBuffer> FREE = new ArrayDeque<>();
    private static final int CHECK = 200;
    private static int used, most, frames;

    private static boolean recording, particlesHeld, drawingParticles, warned;
    private static int stage = LATE;
    // the frame's matrices and fog
    private static final Matrix4f VIEW = new Matrix4f(), PROJECTION = new Matrix4f(), MOVED = new Matrix4f();
    private static final float[] FOG = new float[4];
    private static float fogStart, fogEnd;
    private static FogShape fogShape = FogShape.SPHERE;

    static @Nullable ShaderInstance denHaze, sceneDepth;
    private static int colourOnly, scaledTarget, scaledDepth, scaledWidth, scaledHeight;

    private AfterPack() {}

    /**
     * Wraps a render type so it is drawn after the pack when there is one.
     * @param sorts  whether its quads are sorted far to near, as given to RenderType.create
     * @param stage  the stage it belongs to, or AS_DRAWN
     * @param nudged whether to pull it slightly nearer. Packs with temporal anti-aliasing jitter the world by up to half a
     *     pixel, which would cut into effects lying on blocks or bodies.
     * @param shadow the type to draw in the pack's shadow map (same vertex format), or null for no shadow
     */
    public static RenderType type(RenderType real, boolean sorts, int stage, boolean nudged, @Nullable RenderType shadow) {
        return ShaderPacks.IRIS ? new Type(real, sorts, stage, nudged, shadow) : real;
    }

    /**
     * For one of Minecraft's own see-through types that writes no depth, drawn after the entities. The pack would let a
     * den's sky draw over it.
     */
    public static RenderType overlay(RenderType real, boolean sorts) {
        return ShaderPacks.IRIS ? WRAPPED.computeIfAbsent(real, k -> new Type(k, sorts, LATE, true, null)) : real;
    }

    /**
     * Passes everything to the real type, except that draws are kept for later while a pack draws the world and go to the
     * shadow type (or nowhere) in its shadow map.
     */
    private static final class Type extends RenderType {
        private static final Runnable NOTHING = () -> {};
        private final RenderType real;
        private final @Nullable RenderType shadow;
        private final int stage;
        private final boolean nudged;

        Type(RenderType real, boolean sorts, int stage, boolean nudged, @Nullable RenderType shadow) {
            super(real.toString(), real.format(), real.mode(), real.bufferSize(), real.affectsCrumbling(), sorts, NOTHING, NOTHING);
            this.real = real;
            this.shadow = shadow;
            this.stage = stage;
            this.nudged = nudged;
        }

        /** The type to draw with, or null to draw nothing yet. */
        private @Nullable RenderType now() {
            return ShaderPacks.shadowPass() ? shadow : recording ? null : real;
        }

        @Override
        public void setupRenderState() {
            RenderType t = now();
            if (t != null) t.setupRenderState();
        }

        @Override
        public void clearRenderState() {
            RenderType t = now();
            if (t != null) t.clearRenderState();
        }

        @Override
        public void draw(MeshData mesh) {
            RenderType t = now();
            if (t != null) t.draw(mesh);
            else if (ShaderPacks.shadowPass()) mesh.close();
            else keep(this, mesh);
        }

        @Override
        public Optional<RenderType> outline() {
            return real.outline();
        }

        @Override
        public boolean isOutline() {
            return real.isOutline();
        }
    }

    /** Called before the entities, once the pack's shadow map is done. */
    static void begin(RenderLevelStageEvent context) {
        release();
        particlesHeld = false;
        recording = ShaderPacks.on();
        if (!recording) return;
        VIEW.set(RenderSystem.getModelViewStack()).mul(context.getModelViewMatrix());
        PROJECTION.set(RenderSystem.getProjectionMatrix());
        System.arraycopy(RenderSystem.getShaderFogColor(), 0, FOG, 0, 4);
        fogStart = RenderSystem.getShaderFogStart();
        fogEnd = RenderSystem.getShaderFogEnd();
        fogShape = RenderSystem.getShaderFogShape();
    }

    static boolean recording() {
        return recording;
    }

    /** Sets the stage for draws made from here on. */
    static void stage(int now) {
        stage = now;
    }

    private static void keep(Type type, MeshData mesh) {
        VertexBuffer buffer = FREE.isEmpty() ? new VertexBuffer(VertexBuffer.Usage.DYNAMIC) : FREE.removeLast();
        buffer.bind();
        buffer.upload(mesh);
        VertexBuffer.unbind();
        used++;
        add(type, buffer, true, false, 0, 0, 0);
    }

    /** Keeps a BakedMesh's draw. Returns false when it should be drawn straight away. */
    static boolean keep(RenderType type, VertexBuffer buffer, boolean offsetUniform, float x, float y, float z) {
        if (!recording || !(type instanceof Type t)) return false;
        add(t, buffer, false, offsetUniform, x, y, z);
        return true;
    }

    private static void add(Type type, VertexBuffer buffer, boolean pooled, boolean offsetUniform, float x, float y, float z) {
        DRAWS.add(new Draw(type.stage == AS_DRAWN ? stage : type.stage, DRAWS.size(), type, buffer, pooled, offsetUniform, x, y, z,
                new Matrix4f(RenderSystem.getModelViewMatrix())));
    }

    /**
     * Whether the particle engine should skip drawing. In a den with a pack, {@link #finish} draws the particles over the
     * den's sky instead.
     */
    public static boolean holdsParticles() {
        if (!recording || drawingParticles || SvRaidDensClient.type() == null) return false;
        particlesHeld = true;
        return true;
    }

    private static void release() {
        for (Draw d : DRAWS) if (d.pooled) FREE.addLast(d.buffer);
        DRAWS.clear();
    }

    /** Draws everything kept, after the pack's last pass and before the hand's depth clear (mixin.AfterPackMixin). */
    public static void finish() {
        if (!recording) return;
        recording = false;
        stage = LATE;
        if (DRAWS.isEmpty() && !particlesHeld) return;
        Minecraft mc = Minecraft.getInstance();
        RenderTarget main = mc.getMainRenderTarget();
        float[] fog = RenderSystem.getShaderFogColor().clone();
        float start = RenderSystem.getShaderFogStart(), end = RenderSystem.getShaderFogEnd();
        FogShape shape = RenderSystem.getShaderFogShape();
        Matrix4fStack views = RenderSystem.getModelViewStack();
        RenderSystem.backupProjectionMatrix();
        views.pushMatrix();
        try {
            // the pack's last pass leaves its own state behind
            RenderSystem.depthMask(true);
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.disableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.enableCull();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.setShaderColor(1, 1, 1, 1);
            RenderSystem.setShaderFogColor(FOG[0], FOG[1], FOG[2], FOG[3]);
            RenderSystem.setShaderFogStart(fogStart);
            RenderSystem.setShaderFogEnd(fogEnd);
            RenderSystem.setShaderFogShape(fogShape);
            RenderSystem.setProjectionMatrix(PROJECTION, VertexSorting.DISTANCE_TO_ORIGIN);
            views.set(VIEW);
            RenderSystem.applyModelViewMatrix();
            main.bindWrite(true);
            float scale = IrisLink.renderScale();
            boolean scaled = scale < 1 && sceneDepth != null;
            if (scaled) scaledTarget(main, scale);
            haze(mc, main, scaled);
            DRAWS.sort(IN_ORDER);
            for (Draw d : DRAWS) draw(d);
            if (particlesHeld) particles(mc);
        } catch (RuntimeException e) {
            if (!warned) RaidDenPlus.LOGGER.warn("Couldn't draw the raid effects over the shader pack", e);
            warned = true;
        } finally {
            release();
            trim();
            RenderSystem.disablePolygonOffset();
            RenderSystem.depthMask(true);
            main.bindWrite(true);
            views.popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.restoreProjectionMatrix();
            RenderSystem.setShaderFogColor(fog[0], fog[1], fog[2], fog[3]);
            RenderSystem.setShaderFogStart(start);
            RenderSystem.setShaderFogEnd(end);
            RenderSystem.setShaderFogShape(shape);
        }
    }

    private static void draw(Draw d) {
        RenderType type = d.type.real;
        type.setupRenderState();
        ShaderInstance shader = RenderSystem.getShader();
        if (shader != null) {
            if (d.type.nudged) {
                RenderSystem.enablePolygonOffset();
                RenderSystem.polygonOffset(-1.25f, -8f);
            }
            Matrix4f view = d.view;
            if (d.offsetUniform) RaidRender.denOffset(d.x, d.y, d.z);
            else if (!d.pooled) view = MOVED.set(view).translate(d.x, d.y, d.z);
            d.buffer.bind();
            d.buffer.drawWithShader(view, PROJECTION, shader);
            VertexBuffer.unbind();
            if (d.offsetUniform) RaidRender.denOffset(0, 0, 0);
            if (d.type.nudged) RenderSystem.disablePolygonOffset();
        }
        type.clearRenderState();
    }

    /** Draws every particle at once with Minecraft's shader. The level renderer draws solid and see-through particles in two filtered
     *  calls, and Iris only changes those. */
    private static void particles(Minecraft mc) {
        drawingParticles = true;
        try {
            mc.particleEngine.render(mc.gameRenderer.lightTexture(), mc.gameRenderer.getMainCamera(), mc.getTimer().getGameTimeDeltaPartialTick(false));
        } finally {
            drawingParticles = false;
        }
    }

    /** Frees buffers that weren't needed in the last CHECK frames. */
    private static void trim() {
        most = Math.max(most, used);
        used = 0;
        if (++frames < CHECK) return;
        while (FREE.size() > most) FREE.removeFirst().close();
        frames = 0;
        most = 0;
    }

    /**
     * The den's fog, normally done by mixin.SvDenFogMixin, since packs replace Minecraft's fog. It reads the world's depth,
     * so the depth texture can't be attached while it draws.
     */
    private static void haze(Minecraft mc, RenderTarget main, boolean scaled) {
        String type = SvRaidDensClient.type();
        Camera camera = mc.gameRenderer.getMainCamera();
        if (denHaze == null || type == null || SvDenRenderer.fogOff || camera.getFluidInCamera() != FogType.NONE || SvDenRenderer.fogColour(type) < 0) return;
        if (colourOnly == 0) colourOnly = GlStateManager.glGenFramebuffers();
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, colourOnly);
        GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, main.getColorTextureId(), 0);
        denHaze.safeGetUniform("InverseMat").set(new Matrix4f(PROJECTION).mul(VIEW).invert());
        denHaze.safeGetUniform("Max").set(SvRaidDensClient.max() ? 1f : 0f);
        denHaze.safeGetUniform("Storm").set(SvRaidHudClient.storm());
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE);
        screen(denHaze, scaled ? scaledDepth : main.getDepthTextureId());
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        RenderSystem.depthMask(true);
        if (scaled) GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, scaledTarget);
        else main.bindWrite(false);
    }

    /** For a pack that renders at a lower resolution: binds the main colours with the world's depth scaled up to match. */
    private static void scaledTarget(RenderTarget main, float scale) {
        if (scaledTarget == 0) {
            scaledTarget = GlStateManager.glGenFramebuffers();
            scaledDepth = GlStateManager._genTexture();
        }
        if (scaledWidth != main.width || scaledHeight != main.height) {
            scaledWidth = main.width;
            scaledHeight = main.height;
            GlStateManager._bindTexture(scaledDepth);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, 0);
            GlStateManager._texImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_DEPTH_COMPONENT32F, scaledWidth, scaledHeight, 0, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, null);
        }
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, scaledTarget);
        GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, main.getColorTextureId(), 0);
        GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL11.GL_TEXTURE_2D, scaledDepth, 0);
        sceneDepth.safeGetUniform("Scale").set(scale);
        RenderSystem.colorMask(false, false, false, false);
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_ALWAYS);
        screen(sceneDepth, main.getDepthTextureId());
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.disableDepthTest();
        RenderSystem.colorMask(true, true, true, true);
    }

    /** Draws a full-screen quad. */
    private static void screen(ShaderInstance shader, int texture) {
        RenderSystem.disableCull();
        RenderSystem.setShader(() -> shader);
        RenderSystem.setShaderTexture(0, texture);
        BufferBuilder out = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
        out.addVertex(-1, -1, 0);
        out.addVertex(1, -1, 0);
        out.addVertex(1, 1, 0);
        out.addVertex(-1, 1, 0);
        BufferUploader.drawWithShader(out.buildOrThrow());
        RenderSystem.setShaderTexture(0, 0);
        RenderSystem.enableCull();
    }
}
