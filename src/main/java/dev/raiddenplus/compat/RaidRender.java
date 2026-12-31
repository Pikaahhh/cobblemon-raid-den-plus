package dev.raiddenplus.compat;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.RenderStages;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.lwjgl.opengl.GL11;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

// Draws all of our effects. Add them with submit and they get drawn in order, before or after the entities
public final class RaidRender {
    public enum Blend {
        NONE, TRANSLUCENT, ADDITIVE, LIGHTNING
    }

    private record Job(int order, RenderType type, @Nullable Consumer<VertexConsumer> geometry, @Nullable BakedMesh mesh, float x, float y,
            float z) {}
    private record TypeKey(RenderStateShard shader, String name, ResourceLocation texture, Blend blend, boolean writeDepth) {}
    private record Cover(RenderType type, VertexBuffer buffer) {}
    private record CoverRequest(RenderType type, Consumer<VertexConsumer> geometry) {}

    private static final Runnable NOTHING = () -> {};

    private static @Nullable ShaderInstance texColorShader;
    private static @Nullable ShaderInstance teraCrystalShader;
    private static @Nullable ShaderInstance maxDenShader;
    private static @Nullable ShaderInstance denModelShader;
    private static @Nullable ShaderInstance coverShader;
    private static @Nullable ShaderInstance megaAreaShader;
    private static @Nullable ShaderInstance megaFadeShader;

    private static final RenderStateShard.ShaderStateShard TEX_COLOR_SHADER = new RenderStateShard.ShaderStateShard(() -> texColorShader);
    private static final RenderStateShard.ShaderStateShard MAX_DEN_SHADER = new RenderStateShard.ShaderStateShard(() -> maxDenShader);
    private static final RenderStateShard.ShaderStateShard COVER_SHADER = new RenderStateShard.ShaderStateShard(() -> coverShader);
    private static final RenderStateShard.ShaderStateShard MEGA_AREA_SHADER = new RenderStateShard.ShaderStateShard(() -> megaAreaShader);
    private static final RenderStateShard.ShaderStateShard MEGA_FADE_SHADER = new RenderStateShard.ShaderStateShard(() -> megaFadeShader);
    private static final RenderStateShard.ShaderStateShard TERA_CRYSTAL_SHADER = new RenderStateShard.ShaderStateShard(() ->
            teraCrystalShader);

    static final RenderType DEN_MODEL = RenderType.create("raid_den_plus_den_model", DefaultVertexFormat.NEW_ENTITY,
            VertexFormat.Mode.QUADS, 1536, RenderType.CompositeState.builder()
                    .setShaderState(new RenderStateShard.ShaderStateShard(() -> denModelShader))
                    .setTextureState(new RenderStateShard.TextureStateShard(TextureAtlas.LOCATION_BLOCKS, false, false))
                    .setLightmapState(RenderStateShard.LIGHTMAP)
                    .setOverlayState(RenderStateShard.OVERLAY)
                    .createCompositeState(false));

    private static final List<Consumer<RenderLevelStageEvent>> EARLY_COLLECTORS = new ArrayList<>();
    private static final List<Consumer<RenderLevelStageEvent>> LATE_COLLECTORS = new ArrayList<>();
    private static final List<Job> JOBS = new ArrayList<>();
    private static final Map<TypeKey, RenderType> TYPES = new HashMap<>();
    private static final Map<ResourceLocation, CompletableFuture<Void>> LOADED_TEXTURES = new HashMap<>();
    private static final MultiBufferSource.BufferSource RIM = MultiBufferSource.immediate(new ByteBufferBuilder(1 << 16));
    private static final MultiBufferSource.BufferSource HALO = MultiBufferSource.immediate(new ByteBufferBuilder(1 << 16));
    private static final MultiBufferSource.BufferSource GLOW = MultiBufferSource.immediate(new ByteBufferBuilder(1 << 16));
    private static final MultiBufferSource.BufferSource FX_GLOW = MultiBufferSource.immediate(new ByteBufferBuilder(1 << 16));

    // The effect's depth gets drawn afterwards or water and clouds behind it would show on top
    private static final Map<RenderType, RenderType> COVER_TYPES = new IdentityHashMap<>();
    private static final List<Cover> PENDING_COVERS = new ArrayList<>();
    private static final List<CoverRequest> REQUESTED_COVERS = new ArrayList<>();
    private static final List<VertexBuffer> COVER_BUFFERS = new ArrayList<>();
    private static final Matrix4f MOVED_VIEW = new Matrix4f();
    private static int idleFrames;
    private static boolean registered;
    private static boolean glowsUsed;

    // Where glows go while something else is drawing the Pokemon, like for its shadow or to measure it
    public static @Nullable MultiBufferSource glowOverride;
    public static Consumer<ShaderInstance> megaUniforms = shader -> {};

    public static synchronized void init() {
        if (registered) return;
        registered = true;
        RaidDenPlus.modBus.addListener(RegisterShadersEvent.class, event -> {
            registerShader(event, "raid_tex_color", DefaultVertexFormat.POSITION_TEX_COLOR, shader -> texColorShader = shader);
            registerShader(event, "raid_cover", DefaultVertexFormat.POSITION_TEX_COLOR, shader -> coverShader = shader);
            registerShader(event, "den_model", DefaultVertexFormat.NEW_ENTITY, shader -> denModelShader = shader);
            registerShader(event, "max_den", DefaultVertexFormat.POSITION_TEX_COLOR, shader -> maxDenShader = shader);
            registerShader(event, "mega_area", DefaultVertexFormat.POSITION_TEX_COLOR, shader -> megaAreaShader = shader);
            registerShader(event, "tera_crystal", DefaultVertexFormat.NEW_ENTITY, shader -> teraCrystalShader = shader);
            registerShader(event, "mega_fade", DefaultVertexFormat.NEW_ENTITY, shader -> megaFadeShader = shader);
            if (!ShaderPacks.IRIS_INSTALLED) return;
            registerShader(event, "den_haze", DefaultVertexFormat.POSITION, shader -> AfterPack.denHaze = shader);
            registerShader(event, "scene_depth", DefaultVertexFormat.POSITION, shader -> AfterPack.sceneDepth = shader);
        });
        RenderStages.onBeforeEntities(RaidRender::beforeEntities);
        RenderStages.onAfterEntities(RaidRender::afterEntities);
    }

    private static void registerShader(RegisterShadersEvent event, String name, VertexFormat format, Consumer<ShaderInstance> loaded) {
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), RaidDenPlus.id(name), format), loaded);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static void addCollector(boolean early, Consumer<RenderLevelStageEvent> collector) {
        (early ? EARLY_COLLECTORS : LATE_COLLECTORS).add(collector);
    }

    // Lower orders get drawn first and anything under 0 goes before the entities
    public static void submit(int order, RenderType type, Consumer<VertexConsumer> geometry) {
        if (glowOverride == null) JOBS.add(new Job(order, type, geometry, null, 0, 0, 0));
    }

    public static void submit(int order, RenderType type, BakedMesh mesh, float x, float y, float z) {
        JOBS.add(new Job(order, type, null, mesh, x, y, z));
    }

    public static MultiBufferSource getGlowBuffers() { return chooseBuffers(GLOW); }
    public static MultiBufferSource getFxGlowBuffers() { return chooseBuffers(FX_GLOW); }
    public static MultiBufferSource getRimBuffers() { return chooseBuffers(RIM); }
    public static MultiBufferSource getHaloBuffers() { return chooseBuffers(HALO); }

    private static MultiBufferSource chooseBuffers(MultiBufferSource buffers) {
        if (glowOverride != null) return glowOverride;
        if (ShaderPacks.isShadowPass()) return type -> NoVertices.INSTANCE;
        glowsUsed = true;
        return buffers;
    }

    private static void beforeEntities(RenderLevelStageEvent event) {
        JOBS.clear();
        PENDING_COVERS.clear();
        REQUESTED_COVERS.clear();
        SvRaidStageFx.newFrame();
        AfterPack.beginFrame(event);
        AfterPack.setStage(AfterPack.EARLY);
        for (Consumer<RenderLevelStageEvent> collector : EARLY_COLLECTORS) runCollector(collector, event);
        Matrix4fStack view = RenderSystem.getModelViewStack();
        view.pushMatrix();
        view.mul(event.getModelViewMatrix());
        RenderSystem.applyModelViewMatrix();
        try {
            drawJobs(true);
        } finally {
            view.popMatrix();
            RenderSystem.applyModelViewMatrix();
            AfterPack.setStage(AfterPack.GLOW);
        }
    }

    private static void afterEntities(RenderLevelStageEvent event) {
        boolean entitiesDrawn = glowsUsed && drawEntitiesFirst();
        glowsUsed = false;
        RIM.endBatch();
        HALO.endBatch();
        GLOW.endBatch();
        AfterPack.setStage(AfterPack.FX_GLOW);
        FX_GLOW.endBatch();
        AfterPack.setStage(AfterPack.LATE);
        for (Consumer<RenderLevelStageEvent> collector : LATE_COLLECTORS) runCollector(collector, event);
        if (!entitiesDrawn && !JOBS.isEmpty()) drawEntitiesFirst();
        drawJobs(false);
        JOBS.clear();
        BakedMesh.freeUnused();
        if (!COVER_BUFFERS.isEmpty() && ++idleFrames > BakedMesh.MAX_UNUSED_FRAMES && PENDING_COVERS.isEmpty()) {
            COVER_BUFFERS.forEach(VertexBuffer::close);
            COVER_BUFFERS.clear();
        }
        drawCovers();
    }

    // Iris hasn't drawn the Pokemon yet at this point and the glows need to go on top of them
    private static boolean drawEntitiesFirst() {
        if (!ShaderPacks.IRIS_INSTALLED || !shouldCover()) return false;
        Minecraft.getInstance().renderBuffers().bufferSource().endBatch();
        return true;
    }

    private static boolean shouldCover() {
        return !AfterPack.isRecording() && SvRaidDensClient.getDenType() == null;
    }

    public static void requestCover(ResourceLocation texture, Blend blend, Consumer<VertexConsumer> geometry) {
        if (shouldCover()) REQUESTED_COVERS.add(new CoverRequest(getCoverType(texture, blend), geometry));
    }

    public static void drawRequestedCovers() {
        for (CoverRequest request : REQUESTED_COVERS) {
            MeshData mesh = buildMesh(request.type, request.geometry);
            if (mesh != null) PENDING_COVERS.add(new Cover(request.type, uploadCover(mesh)));
        }
        REQUESTED_COVERS.clear();
        drawCovers();
    }

    private static void drawCovers() {
        if (PENDING_COVERS.isEmpty()) return;
        idleFrames = 0;
        for (Cover cover : PENDING_COVERS) draw(cover.type, cover.buffer);
        PENDING_COVERS.clear();
    }

    private static VertexBuffer uploadCover(MeshData mesh) {
        if (PENDING_COVERS.size() == COVER_BUFFERS.size()) COVER_BUFFERS.add(new VertexBuffer(VertexBuffer.Usage.DYNAMIC));
        return upload(COVER_BUFFERS.get(PENDING_COVERS.size()), mesh);
    }

    static VertexBuffer upload(VertexBuffer buffer, MeshData mesh) {
        buffer.bind();
        buffer.upload(mesh);
        VertexBuffer.unbind();
        return buffer;
    }

    private static void runCollector(Consumer<RenderLevelStageEvent> collector, RenderLevelStageEvent event) {
        try {
            collector.accept(event);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("A raid effect failed to draw", e);
        }
    }

    private static void drawJobs(boolean beforeEntities) {
        List<Job> jobs = JOBS.stream().filter(job -> job.order < 0 == beforeEntities).sorted(Comparator.comparingInt(Job::order)).toList();
        if (beforeEntities) JOBS.removeIf(job -> job.order < 0);
        for (Job job : jobs) {
            if (job.mesh != null) job.mesh.draw(job.type, job.x, job.y, job.z);
            else draw(job.type, job.geometry, !beforeEntities);
        }
    }

    public static void draw(RenderType type, Consumer<VertexConsumer> geometry) {
        draw(type, geometry, true);
    }

    public static void drawOnTop(RenderType type, Consumer<VertexConsumer> geometry) {
        AfterPack.setStage(AfterPack.OVER);
        try {
            draw(type, geometry, false);
        } finally {
            AfterPack.setStage(AfterPack.LATE);
        }
    }

    private static void draw(RenderType type, Consumer<VertexConsumer> geometry, boolean withCover) {
        MeshData mesh = buildMesh(type, geometry);
        if (mesh == null) return;
        RenderType coverType = null;
        if (withCover && shouldCover()) coverType = COVER_TYPES.get(type);
        if (coverType == null) {
            type.draw(mesh);
            return;
        }
        VertexBuffer buffer = uploadCover(mesh);
        draw(type, buffer);
        PENDING_COVERS.add(new Cover(coverType, buffer));
    }

    private static void draw(RenderType type, VertexBuffer buffer) {
        type.setupRenderState();
        draw(buffer, RenderSystem.getModelViewMatrix(), RenderSystem.getProjectionMatrix(), false, 0, 0, 0);
        type.clearRenderState();
    }

    static void draw(VertexBuffer buffer, Matrix4f view, Matrix4f projection, boolean offsetUniform, float x, float y, float z) {
        ShaderInstance shader = RenderSystem.getShader();
        if (shader == null) return;
        if (offsetUniform) shader.safeGetUniform("DenOffset").set(x, y, z);
        else view = MOVED_VIEW.set(view).translate(x, y, z);
        buffer.bind();
        buffer.drawWithShader(view, projection, shader);
        VertexBuffer.unbind();
        if (offsetUniform) shader.safeGetUniform("DenOffset").set(0f, 0f, 0f);
    }

    static @Nullable MeshData buildMesh(RenderType type, Consumer<VertexConsumer> geometry) {
        BufferBuilder buffer = Tesselator.getInstance().begin(type.mode(), type.format());
        geometry.accept(buffer);
        return buffer.build();
    }

    public static Vec3 getCameraPos(RenderLevelStageEvent event) {
        return event.getCamera().getPosition();
    }

    public static RenderStateShard.ShaderStateShard getTeraCrystalState() { return TERA_CRYSTAL_SHADER; }
    public static @Nullable ShaderInstance getTeraCrystalShader() { return teraCrystalShader; }
    public static @Nullable ShaderInstance getMegaFadeShader() { return megaFadeShader; }

    public static RenderType createMegaFadeType(ResourceLocation texture, boolean cull, Runnable uniforms) {
        return RenderType.create("raid_den_plus_mega_fade", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, true, false,
                RenderType.CompositeState.builder()
                        .setShaderState(MEGA_FADE_SHADER)
                        .setTextureState(new RenderStateShard.TextureStateShard(texture, false, false))
                        .setTexturingState(new RenderStateShard.TexturingStateShard("raid_den_plus_mega_fade", uniforms, NOTHING))
                        .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                        .setCullState(cull ? RenderStateShard.CULL : RenderStateShard.NO_CULL)
                        .setLightmapState(RenderStateShard.LIGHTMAP)
                        .setOverlayState(RenderStateShard.OVERLAY)
                        .createCompositeState(true));
    }

    // Big textures take up to 50 ms to read so that happens in the background
    public static CompletableFuture<Void> loadTexture(ResourceLocation id) {
        return LOADED_TEXTURES.computeIfAbsent(id, texture -> Minecraft.getInstance().getTextureManager()
                .preload(texture, Util.backgroundExecutor()));
    }

    public static RenderType getTexColorType(String name, ResourceLocation texture, Blend blend, boolean writeDepth) {
        RenderType type = getType(TEX_COLOR_SHADER, name, texture, blend, writeDepth, NOTHING);
        if (!writeDepth) COVER_TYPES.computeIfAbsent(type, renderType -> getCoverType(texture, blend));
        return type;
    }

    public static RenderType getMaxDenType(String name, ResourceLocation texture, Blend blend, boolean writeDepth) {
        return getType(MAX_DEN_SHADER, name, texture, blend, writeDepth, RaidRender::setDenCamera);
    }

    public static RenderType getMegaAreaType(String name, ResourceLocation texture, Blend blend, boolean writeDepth) {
        return getType(MEGA_AREA_SHADER, name, texture, blend, writeDepth, RaidRender::setMegaAreaUniforms);
    }

    private static RenderType getType(RenderStateShard.ShaderStateShard shader, String name, ResourceLocation texture, Blend blend,
            boolean writeDepth, Runnable uniforms) {
        return TYPES.computeIfAbsent(new TypeKey(shader, name, texture, blend, writeDepth),
                key -> AfterPack.wrapType(createType(shader, name, texture, uniforms, switch (blend) {
                    case NONE -> RenderStateShard.NO_TRANSPARENCY;
                    case TRANSLUCENT -> RenderStateShard.TRANSLUCENT_TRANSPARENCY;
                    case ADDITIVE -> RenderStateShard.ADDITIVE_TRANSPARENCY;
                    case LIGHTNING -> RenderStateShard.LIGHTNING_TRANSPARENCY;
                }, writeDepth ? RenderStateShard.COLOR_DEPTH_WRITE : RenderStateShard.COLOR_WRITE), false, AfterPack.AS_DRAWN, !writeDepth,
                        null));
    }

    private static RenderType getCoverType(ResourceLocation texture, Blend blend) {
        return TYPES.computeIfAbsent(new TypeKey(COVER_SHADER, "cover", texture, blend, true),
                key -> createType(COVER_SHADER, "cover", texture, () -> {
                    if (coverShader != null) {
                        int lightMode = 0;
                        if (blend == Blend.ADDITIVE) lightMode = 2;
                        else if (blend == Blend.LIGHTNING) lightMode = 1;
                        coverShader.safeGetUniform("Light").set(lightMode);
                    }
                }, RenderStateShard.NO_TRANSPARENCY, RenderStateShard.DEPTH_WRITE));
    }

    private static RenderType createType(RenderStateShard.ShaderStateShard shader, String name, ResourceLocation textureId,
            Runnable uniforms, RenderStateShard.TransparencyStateShard blend, RenderStateShard.WriteMaskStateShard writeMask) {
        return RenderType.create("raid_den_plus_" + name, DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.QUADS, 1536, false,
                false, RenderType.CompositeState.builder()
                        .setShaderState(shader)
                        .setTextureState(new RenderStateShard.EmptyTextureStateShard(() -> {
                            var texture = Minecraft.getInstance().getTextureManager().getTexture(textureId);
                            texture.setFilter(false, false);
                            RenderSystem.setShaderTexture(0, texture.getId());
                            RenderSystem.bindTexture(texture.getId());
                            RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL11.GL_REPEAT);
                            RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL11.GL_REPEAT);
                        }, NOTHING))
                        .setTexturingState(new RenderStateShard.TexturingStateShard("raid_den_plus_" + name, uniforms, NOTHING))
                        .setTransparencyState(blend)
                        .setCullState(RenderStateShard.NO_CULL)
                        .setDepthTestState(RenderStateShard.LEQUAL_DEPTH_TEST)
                        .setWriteMaskState(writeMask)
                        .createCompositeState(false));
    }

    private static void setMegaAreaUniforms() {
        if (megaAreaShader == null) return;
        megaAreaShader.safeGetUniform("MegaTime").set((Util.getMillis() % 3_600_000L) / 1000f);
        megaUniforms.accept(megaAreaShader);
    }

    // Floats aren't accurate enough this far out (dens are 2000 blocks apart) so count from the nearest den
    private static void setDenCamera() {
        if (maxDenShader == null) return;
        Vec3 cameraPos = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        double denX = Math.round(Math.floor(cameraPos.x) / 2000.0) * 2000.0;
        double denZ = Math.round(Math.floor(cameraPos.z) / 2000.0) * 2000.0;
        maxDenShader.safeGetUniform("DenCamera").set((float) (cameraPos.x - denX), (float) cameraPos.y, (float) (cameraPos.z - denZ));
    }
}
