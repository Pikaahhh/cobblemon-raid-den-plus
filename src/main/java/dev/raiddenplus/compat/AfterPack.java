package dev.raiddenplus.compat;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.shaders.FogShape;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import dev.raiddenplus.RaidDenPlus;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.level.material.FogType;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.lwjgl.opengl.*;

import java.util.*;

// Shader packs change how our effects look so these wait until the pack is done and get drawn over the top
public final class AfterPack {
    public static final int EARLY = 0;
    public static final int BODY = 1;
    public static final int RIM = 2;
    public static final int HALO = 3;
    public static final int GLOW = 4;
    public static final int FX_GLOW = 5;
    public static final int LATE = 6;
    public static final int OVER = 7;
    public static final int AS_DRAWN = -1;
    private static final int FRAMES_BETWEEN_TRIMS = 200;

    private record Draw(int stage, KeptRenderType type, VertexBuffer buffer, boolean isPooled, boolean offsetUniform, float x, float y,
            float z, Matrix4f view) {}

    private record Fog(float[] colour, float start, float end, FogShape shape) {
        static Fog capture() {
            return new Fog(RenderSystem.getShaderFogColor().clone(), RenderSystem.getShaderFogStart(), RenderSystem.getShaderFogEnd(),
                    RenderSystem.getShaderFogShape());
        }

        void apply() {
            RenderSystem.setShaderFogColor(colour[0], colour[1], colour[2], colour[3]);
            RenderSystem.setShaderFogStart(start);
            RenderSystem.setShaderFogEnd(end);
            RenderSystem.setShaderFogShape(shape);
        }
    }

    private static final List<Draw> KEPT_DRAWS = new ArrayList<>();
    private static final Map<RenderType, RenderType> WRAPPED_TYPES = new HashMap<>();
    private static final ArrayDeque<VertexBuffer> FREE_BUFFERS = new ArrayDeque<>();
    private static int usedBuffers;
    private static int mostUsedBuffers;
    private static int framesSinceTrim;

    private static boolean recording;
    private static boolean particlesHeld;
    private static boolean drawingParticles;
    private static boolean warned;
    private static int currentStage = LATE;
    private static final Matrix4f VIEW = new Matrix4f();
    private static final Matrix4f PROJECTION = new Matrix4f();
    private static Fog frameFog;

    static @Nullable ShaderInstance denHaze, sceneDepth;
    private static int colourFramebuffer;
    private static int scaledFramebuffer;
    private static int scaledDepth;
    private static int scaledWidth, scaledHeight;

    public static RenderType wrapType(RenderType real, boolean sorts, int stage, boolean nudged, @Nullable RenderType shadow) {
        return ShaderPacks.IRIS_INSTALLED ? new KeptRenderType(real, sorts, stage, nudged, shadow) : real;
    }

    public static RenderType wrapOverlay(RenderType real, boolean sorts) {
        if (ShaderPacks.IRIS_INSTALLED) {
            return WRAPPED_TYPES.computeIfAbsent(real,
                original -> new KeptRenderType(original, sorts, LATE, true, null));
        }
        return real;
    }

    private static final class KeptRenderType extends RenderType {
        private final RenderType real;
        private final @Nullable RenderType shadow;
        private final int stage;
        private final boolean nudged;

        KeptRenderType(RenderType real, boolean sorts, int stage, boolean nudged, @Nullable RenderType shadow) {
            super(real.toString(), real.format(), real.mode(), real.bufferSize(), real.affectsCrumbling(), sorts, () -> {}, () -> {});
            this.real = real;
            this.shadow = shadow;
            this.stage = stage;
            this.nudged = nudged;
        }

        private @Nullable RenderType getCurrentType() {
            if (ShaderPacks.isShadowPass()) return shadow;
            if (recording) return null;
            return real;
        }

        @Override
        public void setupRenderState() {
            RenderType renderType = getCurrentType();
            if (renderType != null) renderType.setupRenderState();
        }

        @Override
        public void clearRenderState() {
            RenderType renderType = getCurrentType();
            if (renderType != null) renderType.clearRenderState();
        }

        @Override
        public void draw(MeshData mesh) {
            RenderType renderType = getCurrentType();
            if (renderType != null) {
                renderType.draw(mesh);
            } else if (ShaderPacks.isShadowPass()) {
                mesh.close();
            } else {
                usedBuffers++;
                VertexBuffer buffer;
                if (FREE_BUFFERS.isEmpty()) buffer = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
                else buffer = FREE_BUFFERS.removeLast();
                addDraw(this, RaidRender.upload(buffer, mesh), true, false, 0, 0, 0);
            }
        }

        @Override public Optional<RenderType> outline() { return real.outline(); }
        @Override public boolean isOutline() { return real.isOutline(); }
    }

    static void beginFrame(WorldRenderContext context) {
        releaseBuffers();
        particlesHeld = false;
        recording = ShaderPacks.isPackOn();
        if (!recording) return;
        VIEW.set(RenderSystem.getModelViewStack()).mul(context.positionMatrix());
        PROJECTION.set(RenderSystem.getProjectionMatrix());
        frameFog = Fog.capture();
    }

    static boolean isRecording() { return recording; }
    static void setStage(int stage) { currentStage = stage; }

    static boolean keepDraw(RenderType type, VertexBuffer buffer, boolean offsetUniform, float x, float y, float z) {
        if (!recording || !(type instanceof KeptRenderType wrapped)) return false;
        addDraw(wrapped, buffer, false, offsetUniform, x, y, z);
        return true;
    }

    private static void addDraw(KeptRenderType type, VertexBuffer buffer, boolean pooled, boolean offsetUniform, float x,
            float y, float z) {
        KEPT_DRAWS.add(new Draw(type.stage == AS_DRAWN ? currentStage : type.stage, type, buffer, pooled, offsetUniform, x, y, z,
                new Matrix4f(RenderSystem.getModelViewMatrix())));
    }

    // Den particles have to wait too or the haze covers them
    public static boolean holdsParticles() {
        if (!recording || drawingParticles || SvRaidDensClient.getDenType() == null) return false;
        if (!IrisLink.canHoldParticles(Minecraft.getInstance().particleEngine)) return false;
        particlesHeld = true;
        return true;
    }

    private static void releaseBuffers() {
        for (Draw draw : KEPT_DRAWS) if (draw.isPooled) FREE_BUFFERS.addLast(draw.buffer);
        KEPT_DRAWS.clear();
    }

    public static void drawOverPack() {
        if (!recording) return;

        recording = false;
        currentStage = LATE;
        if (KEPT_DRAWS.isEmpty() && !particlesHeld) return;
        Minecraft mc = Minecraft.getInstance();
        RenderTarget mainTarget = mc.getMainRenderTarget();
        Fog previousFog = Fog.capture();
        Matrix4fStack viewStack = RenderSystem.getModelViewStack();
        RenderSystem.backupProjectionMatrix();
        viewStack.pushMatrix();
        try {
            RenderSystem.depthMask(true);
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.disableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.enableCull();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.setShaderColor(1, 1, 1, 1);
            frameFog.apply();
            RenderSystem.setProjectionMatrix(PROJECTION, VertexSorting.DISTANCE_TO_ORIGIN);
            viewStack.set(VIEW);
            RenderSystem.applyModelViewMatrix();
            mainTarget.bindWrite(true);
            float scale = IrisLink.getRenderScale();
            boolean scaled = scale < 1 && sceneDepth != null;
            if (scaled) prepareScaledTarget(mainTarget, scale);
            drawHaze(mc, mainTarget, scaled);
            KEPT_DRAWS.sort(Comparator.comparingInt(Draw::stage));
            for (Draw draw : KEPT_DRAWS) if (draw.stage < OVER) draw(draw);
            if (particlesHeld) drawParticles(mc);
            for (Draw draw : KEPT_DRAWS) if (draw.stage >= OVER) draw(draw);
        } catch (RuntimeException e) {
            if (!warned) RaidDenPlus.LOGGER.warn("Couldn't draw the raid effects over the shader pack", e);
            warned = true;
        } finally {
            releaseBuffers();
            trimBuffers();
            RenderSystem.disablePolygonOffset();
            RenderSystem.depthMask(true);
            mainTarget.bindWrite(true);
            viewStack.popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.restoreProjectionMatrix();
            previousFog.apply();
        }
    }

    private static void draw(Draw draw) {
        draw.type.real.setupRenderState();
        if (draw.type.nudged) {
            RenderSystem.enablePolygonOffset();
            RenderSystem.polygonOffset(-1.25f, -8f);
        }
        RaidRender.draw(draw.buffer, draw.view, PROJECTION, draw.offsetUniform, draw.x, draw.y, draw.z);
        if (draw.type.nudged) RenderSystem.disablePolygonOffset();
        draw.type.real.clearRenderState();
    }

    private static void drawParticles(Minecraft mc) {
        if (!IrisLink.showAllParticles(mc.particleEngine)) return;
        drawingParticles = true;
        try {
            mc.particleEngine.render(mc.gameRenderer.lightTexture(), mc.gameRenderer.getMainCamera(),
                    mc.getTimer().getGameTimeDeltaPartialTick(false));
        } finally {
            drawingParticles = false;
        }
    }

    private static void trimBuffers() {
        mostUsedBuffers = Math.max(mostUsedBuffers, usedBuffers);
        usedBuffers = 0;
        if (++framesSinceTrim < FRAMES_BETWEEN_TRIMS) return;
        while (FREE_BUFFERS.size() > mostUsedBuffers) FREE_BUFFERS.removeFirst().close();
        framesSinceTrim = 0;
        mostUsedBuffers = 0;
    }

    // Shader packs replace the game's fog, which means drawing the den's fog again here
    private static void drawHaze(Minecraft mc, RenderTarget mainTarget, boolean scaled) {
        String type = SvRaidDensClient.getDenType();
        if (denHaze == null || type == null || SvDenRenderer.fogOff || SvDenRenderer.getFogColour(type) < 0
                || mc.gameRenderer.getMainCamera().getFluidInCamera() != FogType.NONE) {
            return;
        }

        // The den's haze gets drawn onto this one. It has no depth because the haze needs to read it
        if (colourFramebuffer == 0) colourFramebuffer = GlStateManager.glGenFramebuffers();
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, colourFramebuffer);
        attachTexture(GL30.GL_COLOR_ATTACHMENT0, mainTarget.getColorTextureId());
        denHaze.safeGetUniform("InverseMat").set(new Matrix4f(PROJECTION).mul(VIEW).invert());
        denHaze.safeGetUniform("Max").set(SvRaidDensClient.isMax() ? 1f : 0f);
        denHaze.safeGetUniform("Storm").set(SvRaidHudClient.getStormStrength());
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE);
        drawFullScreen(denHaze, scaled ? scaledDepth : mainTarget.getDepthTextureId());
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        RenderSystem.depthMask(true);
        if (scaled) GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, scaledFramebuffer);
        else mainTarget.bindWrite(false);
    }

    // Some packs render at a lower resolution and their depth has to be stretched to match
    private static void prepareScaledTarget(RenderTarget mainTarget, float scale) {
        if (scaledFramebuffer == 0) {
            scaledFramebuffer = GlStateManager.glGenFramebuffers();
            scaledDepth = GlStateManager._genTexture();
        }
        if (scaledWidth != mainTarget.width || scaledHeight != mainTarget.height) {
            scaledWidth = mainTarget.width;
            scaledHeight = mainTarget.height;
            GlStateManager._bindTexture(scaledDepth);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, 0);
            GlStateManager._texImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_DEPTH_COMPONENT32F, scaledWidth, scaledHeight, 0,
                    GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, null);
        }

        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, scaledFramebuffer);
        attachTexture(GL30.GL_COLOR_ATTACHMENT0, mainTarget.getColorTextureId());
        attachTexture(GL30.GL_DEPTH_ATTACHMENT, scaledDepth);
        sceneDepth.safeGetUniform("Scale").set(scale);
        RenderSystem.colorMask(false, false, false, false);
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_ALWAYS);
        drawFullScreen(sceneDepth, mainTarget.getDepthTextureId());
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.disableDepthTest();
        RenderSystem.colorMask(true, true, true, true);
    }

    private static void attachTexture(int attachment, int texture) {
        GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, attachment, GL11.GL_TEXTURE_2D, texture, 0);
    }

    private static void drawFullScreen(ShaderInstance shader, int texture) {
        RenderSystem.disableCull();
        RenderSystem.setShader(() -> shader);
        RenderSystem.setShaderTexture(0, texture);
        BufferBuilder builder = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
        builder.addVertex(-1, -1, 0);
        builder.addVertex(1, -1, 0);
        builder.addVertex(1, 1, 0);
        builder.addVertex(-1, 1, 0);
        BufferUploader.drawWithShader(builder.buildOrThrow());
        RenderSystem.setShaderTexture(0, 0);
        RenderSystem.enableCull();
    }
}
