package dev.raiddenplus.compat;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.RenderStages;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceProvider;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4fStack;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * The raids' world drawing. Effects use one kind of render type ({@link #texColor}): position_tex_color, nearest filtering,
 * both sides, depth tested, translucent or additive, and mostly writing no depth. Its shader, raid_tex_color, only drops
 * fully clear pixels, where vanilla's drops everything under alpha 0.1.
 * <p>Geometry is queued with {@link #submit} and drawn in order: orders below 0 before the entities, the rest after them.
 * Collectors added with {@link #collect} run once a frame at the same two points. Vertices are camera-relative. Static den
 * geometry can be kept in a {@link BakedMesh} and drawn in the same queue.
 * <p>Minecraft draws water, particles, clouds and rain after this, and would paint them over effects that write no depth.
 * Outside the dens, the more solid parts of each effect are therefore written to the depth buffer once the queue is drawn
 * ({@link #cover}).
 * <p>With a shader pack in use {@link AfterPack} keeps the draws until the pack has finished, so every effect's render
 * type must come from here or go through AfterPack.type or overlay.
 */
public final class RaidRender {
    /** NONE, TRANSLUCENT (painted), ADDITIVE (one plus one), LIGHTNING (source alpha plus one). */
    public enum Blend { NONE, TRANSLUCENT, ADDITIVE, LIGHTNING }

    private static final List<Consumer<RenderLevelStageEvent>> EARLY = new ArrayList<>(), LATE = new ArrayList<>();
    private record Job(int order, int seq, RenderType type, @Nullable Consumer<VertexConsumer> body, @Nullable BakedMesh mesh, float x, float y, float z) {}
    private static final List<Job> JOBS = new ArrayList<>(), NOW = new ArrayList<>();
    private static final Comparator<Job> BY_ORDER = (a, b) -> a.order != b.order ? Integer.compare(a.order, b.order) : Integer.compare(a.seq, b.seq);
    private static int seq;
    private static boolean registered;
    private static @Nullable ShaderInstance texColor, teraCrystal, maxDen, cover;
    private record TypeKey(boolean maxDen, String name, ResourceLocation texture, Blend blend, boolean writeDepth) {}
    private static final Map<TypeKey, RenderType> TYPES = new HashMap<>();
    /** Buffers for the extra copies of Pokémon drawn this frame, one per kind, so asking for one doesn't end the body's batch in
     *  the shared vanilla buffer. Drawn after the entities in this order: the Tera crystal's rim and halo (TeraRim), the glows
     *  (RaidGlowDrawMixin, RaidCrownGlowMixin, MaxGlow) and the scenes' glows (RaidFxGlowMixin). */
    private static final MultiBufferSource.BufferSource RIM = MultiBufferSource.immediate(new ByteBufferBuilder(1 << 16)),
            HALO = MultiBufferSource.immediate(new ByteBufferBuilder(1 << 16)),
            GLOW = MultiBufferSource.immediate(new ByteBufferBuilder(1 << 16)),
            FX_GLOW = MultiBufferSource.immediate(new ByteBufferBuilder(1 << 16));
    /** Used during a shader pack's shadow pass, where the copies aren't wanted. */
    private static final MultiBufferSource NO_BUFFERS = type -> NoVertices.INSTANCE;

    /** The depth-only version of each render type that writes no depth itself. */
    private static final Map<RenderType, RenderType> COVER_OF = new IdentityHashMap<>();
    private record CoverKey(ResourceLocation texture, Blend blend) {}
    private static final Map<CoverKey, RenderType> COVER_TYPES = new HashMap<>();
    /** Drawn this frame but not yet in the depth buffer. */
    private record Cover(RenderType type, VertexBuffer buffer) {}
    private record Asked(RenderType type, Consumer<VertexConsumer> body) {}
    private static final List<Cover> COVERS = new ArrayList<>();
    private static final List<Asked> ASKED = new ArrayList<>();
    /** One vertex buffer for each entry of COVERS, reused each frame and freed after UNUSED frames without use. */
    private static final List<VertexBuffer> COVER_BUFFERS = new ArrayList<>();
    private static final int UNUSED = 200;
    private static int idle;
    /** Whether anything used one of the buffers above this frame. */
    private static boolean copies;

    private RaidRender() {}

    /** Registers the shaders and the two world render hooks. Called from SvRaidDensClient; safe to call twice. */
    public static synchronized void init() {
        if (registered) return;
        registered = true;
        RaidDenPlus.modBus().addListener(RegisterShadersEvent.class, event -> {
            try {
                ResourceProvider resources = event.getResourceProvider();
                event.registerShader(new ShaderInstance(resources, RaidDenPlus.id("raid_tex_color"), DefaultVertexFormat.POSITION_TEX_COLOR), s -> texColor = s);
                event.registerShader(new ShaderInstance(resources, RaidDenPlus.id("raid_cover"), DefaultVertexFormat.POSITION_TEX_COLOR), s -> cover = s);
                event.registerShader(new ShaderInstance(resources, RaidDenPlus.id("max_den"), DefaultVertexFormat.POSITION_TEX_COLOR), s -> maxDen = s);
                event.registerShader(new ShaderInstance(resources, RaidDenPlus.id("tera_crystal"), DefaultVertexFormat.NEW_ENTITY), s -> teraCrystal = s);
                if (ShaderPacks.IRIS) {
                    event.registerShader(new ShaderInstance(resources, RaidDenPlus.id("den_haze"), DefaultVertexFormat.POSITION), s -> AfterPack.denHaze = s);
                    event.registerShader(new ShaderInstance(resources, RaidDenPlus.id("scene_depth"), DefaultVertexFormat.POSITION), s -> AfterPack.sceneDepth = s);
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
        RenderStages.beforeEntities(RaidRender::beforeEntities);
        RenderStages.afterEntities(RaidRender::afterEntities);
    }

    /** A frame's collector, run before the entities (early) or after them. */
    public static void collect(boolean early, Consumer<RenderLevelStageEvent> collector) {
        (early ? EARLY : LATE).add(collector);
    }

    /** Queues geometry for this frame: body writes camera-relative quads, drawn in order (see the class Javadoc). */
    public static void submit(int order, RenderType type, Consumer<VertexConsumer> body) {
        JOBS.add(new Job(order, seq++, type, body, null, 0, 0, 0));
    }

    /** Queues a baked mesh for this frame, moved by (x, y, z) from its den frame to camera-relative and drawn in order like submit's
     *  geometry. */
    static void submit(int order, RenderType type, BakedMesh mesh, float x, float y, float z) {
        JOBS.add(new Job(order, seq++, type, null, mesh, x, y, z));
    }

    /** The glow buffer (see RIM). */
    public static MultiBufferSource glowBuffers() {
        return copies(GLOW);
    }

    /** The scenes' glow buffer (see RIM). */
    public static MultiBufferSource fxGlowBuffers() {
        return copies(FX_GLOW);
    }

    /** The Tera crystal's rim and halo buffers (see RIM). */
    public static MultiBufferSource rimBuffers() {
        return copies(RIM);
    }

    public static MultiBufferSource haloBuffers() {
        return copies(HALO);
    }

    private static MultiBufferSource copies(MultiBufferSource.BufferSource buffers) {
        if (ShaderPacks.shadowPass()) return NO_BUFFERS;
        copies = true;
        return buffers;
    }

    private static void beforeEntities(RenderLevelStageEvent context) {
        JOBS.clear();
        COVERS.clear();
        ASKED.clear();
        seq = 0;
        AfterPack.begin(context);
        AfterPack.stage(AfterPack.EARLY);
        for (Consumer<RenderLevelStageEvent> c : EARLY) run(c, context);
        // this event comes before Minecraft puts the camera's turn on the model-view stack (it does so just before the entities)
        Matrix4fStack view = RenderSystem.getModelViewStack();
        view.pushMatrix();
        view.mul(context.getModelViewMatrix());
        RenderSystem.applyModelViewMatrix();
        try {
            drawJobs(true);
        } finally {
            view.popMatrix();
            RenderSystem.applyModelViewMatrix();
            AfterPack.stage(AfterPack.GLOW);   // for what the entities draw from here on
        }
    }

    private static void afterEntities(RenderLevelStageEvent context) {
        boolean bodies = copies && bodiesFirst();
        copies = false;
        RIM.endBatch();
        HALO.endBatch();
        GLOW.endBatch();
        AfterPack.stage(AfterPack.FX_GLOW);
        FX_GLOW.endBatch();
        AfterPack.stage(AfterPack.LATE);
        for (Consumer<RenderLevelStageEvent> c : LATE) run(c, context);
        if (!bodies && !JOBS.isEmpty()) bodiesFirst();
        drawJobs(false);
        JOBS.clear();
        BakedMesh.sweep();
        sweepCovers();
        drawCovers();
    }

    /**
     * Iris without a pack draws the entities after the water, which would put them over effects in front of them. Outside
     * the dens they are drawn now instead, as in vanilla.
     */
    private static boolean bodiesFirst() {
        if (!ShaderPacks.IRIS || !covers()) return false;
        Minecraft.getInstance().renderBuffers().bufferSource().endBatch();
        return true;
    }

    // ------------------------------------------------------------------ hiding what is drawn later

    /** Whether effects should go in the depth buffer too. Dens have no water or weather, and shader packs draw theirs first. */
    private static boolean covers() {
        return !AfterPack.recording() && SvRaidDensClient.type() == null;
    }

    /**
     * For an effect drawn after the entities outside this queue that writes no depth: adds its quads (position, texture,
     * colour, camera-relative) to the depth buffer at the end of the frame.
     */
    public static void cover(ResourceLocation texture, Blend blend, Consumer<VertexConsumer> body) {
        if (covers()) ASKED.add(new Asked(coverType(texture, blend), body));
    }

    /** Called in the last phase after the entities (arena.ArenaFx). Covers everything drawn since the queue. */
    public static void coverRest() {
        for (Asked a : ASKED) {
            MeshData mesh = mesh(a.type, a.body);
            if (mesh != null) COVERS.add(new Cover(a.type, upload(mesh)));
        }
        ASKED.clear();
        drawCovers();
    }

    private static void drawCovers() {
        if (COVERS.isEmpty()) return;
        idle = 0;
        for (Cover c : COVERS) draw(c.type, c.buffer);
        COVERS.clear();
    }

    /** Uploads the mesh to a buffer that lasts until the next drawCovers. */
    private static VertexBuffer upload(MeshData mesh) {
        if (COVERS.size() == COVER_BUFFERS.size()) COVER_BUFFERS.add(new VertexBuffer(VertexBuffer.Usage.DYNAMIC));
        VertexBuffer buffer = COVER_BUFFERS.get(COVERS.size());
        buffer.bind();
        buffer.upload(mesh);
        VertexBuffer.unbind();
        return buffer;
    }

    private static void draw(RenderType type, VertexBuffer buffer) {
        type.setupRenderState();
        ShaderInstance shader = RenderSystem.getShader();
        if (shader != null) {
            buffer.bind();
            buffer.drawWithShader(RenderSystem.getModelViewMatrix(), RenderSystem.getProjectionMatrix(), shader);
            VertexBuffer.unbind();
        }
        type.clearRenderState();
    }

    private static void sweepCovers() {
        if (COVER_BUFFERS.isEmpty() || ++idle <= UNUSED || !COVERS.isEmpty()) return;
        COVER_BUFFERS.forEach(VertexBuffer::close);
        COVER_BUFFERS.clear();
    }

    /** Writes depth only, where the texture drawn with this blend makes up at least half of the picture. */
    private static RenderType coverType(ResourceLocation texture, Blend blend) {
        return COVER_TYPES.computeIfAbsent(new CoverKey(texture, blend), k -> RenderType.create("raid_den_plus_cover",
                DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.QUADS, 1536, false, false,
                RenderType.CompositeState.builder()
                        .setShaderState(COVER_SHADER)
                        .setTextureState(texture(texture, true))
                        .setTexturingState(new RenderStateShard.TexturingStateShard("raid_den_plus_cover_" + blend, () -> {
                            if (cover != null) cover.safeGetUniform("Light").set(blend == Blend.ADDITIVE ? 2 : blend == Blend.LIGHTNING ? 1 : 0);
                        }, () -> {}))
                        .setTransparencyState(RenderStateShard.NO_TRANSPARENCY)
                        .setCullState(RenderStateShard.NO_CULL)
                        .setDepthTestState(RenderStateShard.LEQUAL_DEPTH_TEST)
                        .setWriteMaskState(RenderStateShard.DEPTH_WRITE)
                        .createCompositeState(false)));
    }

    private static void run(Consumer<RenderLevelStageEvent> c, RenderLevelStageEvent context) {
        try {
            c.accept(context);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("A raid effect failed to draw", e);
        }
    }

    /** Draws the queued jobs below order 0 (before) or the rest (after), sorted by order then as submitted. */
    private static void drawJobs(boolean before) {
        NOW.clear();
        for (Job j : JOBS) if ((j.order < 0) == before) NOW.add(j);
        if (NOW.isEmpty()) return;
        if (before) JOBS.removeIf(j -> j.order < 0);
        NOW.sort(BY_ORDER);
        try {
            for (Job j : NOW) {
                if (j.mesh != null) j.mesh.draw(j.type, j.x, j.y, j.z);
                else draw(j.type, j.body, !before);
            }
        } finally {
            NOW.clear();
        }
    }

    /** Draws one batch straight away, after the entities and before {@link #coverRest}. */
    public static void draw(RenderType type, Consumer<VertexConsumer> body) {
        draw(type, body, true);
    }

    private static void draw(RenderType type, Consumer<VertexConsumer> body, boolean covering) {
        MeshData mesh = mesh(type, body);
        if (mesh == null) return;
        RenderType depth = covering && covers() ? COVER_OF.get(type) : null;
        if (depth == null) {
            type.draw(mesh);
            return;
        }
        VertexBuffer buffer = upload(mesh);
        draw(type, buffer);
        COVERS.add(new Cover(depth, buffer));
    }

    private static @Nullable MeshData mesh(RenderType type, Consumer<VertexConsumer> body) {
        BufferBuilder buffer = Tesselator.getInstance().begin(type.mode(), type.format());
        body.accept(buffer);
        return buffer.build();
    }

    /** The camera's place this frame. */
    public static Vec3 camera(RenderLevelStageEvent context) {
        return context.getCamera().getPosition();
    }

    private static final RenderStateShard.ShaderStateShard TEX_COLOR_SHADER = new RenderStateShard.ShaderStateShard(() -> texColor);
    private static final RenderStateShard.ShaderStateShard MAX_DEN_SHADER = new RenderStateShard.ShaderStateShard(() -> maxDen);
    private static final RenderStateShard.ShaderStateShard COVER_SHADER = new RenderStateShard.ShaderStateShard(() -> cover);
    static final RenderStateShard.ShaderStateShard TERA_CRYSTAL_SHADER = new RenderStateShard.ShaderStateShard(() -> teraCrystal);

    /** The Tera crystal's shader state (mega.TeraCrystal's render types). */
    public static RenderStateShard.ShaderStateShard teraCrystalShaderState() {
        return TERA_CRYSTAL_SHADER;
    }

    /** The Tera crystal's shader (mega.TeraCrystal sets its uniforms per render type), or null before the shaders load. */
    public static @Nullable ShaderInstance teraCrystalShader() {
        return teraCrystal;
    }

    static RenderStateShard.TransparencyStateShard transparency(Blend blend) {
        return switch (blend) {
            case NONE -> RenderStateShard.NO_TRANSPARENCY;
            case TRANSLUCENT -> RenderStateShard.TRANSLUCENT_TRANSPARENCY;
            case ADDITIVE -> RenderStateShard.ADDITIVE_TRANSPARENCY;
            case LIGHTNING -> RenderStateShard.LIGHTNING_TRANSPARENCY;
        };
    }

    /** A texture nearest-filtered, repeating or clamped. The wrap mode belongs to the texture object, so it's set at each draw. */
    static RenderStateShard.EmptyTextureStateShard texture(ResourceLocation id, boolean repeat) {
        return new RenderStateShard.EmptyTextureStateShard(() -> {
            var texture = Minecraft.getInstance().getTextureManager().getTexture(id);
            texture.setFilter(false, false);
            RenderSystem.setShaderTexture(0, texture.getId());
            RenderSystem.bindTexture(texture.getId());
            int wrap = repeat ? GL11.GL_REPEAT : GL12.GL_CLAMP_TO_EDGE;
            RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, wrap);
            RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, wrap);
        }, () -> {});
    }

    /** position_tex_color quads with a nearest, repeating texture, both sides, depth tested, blended as given and writing depth or
     *  not. Cached per name, texture, blend and depth write. */
    public static RenderType texColor(String name, ResourceLocation texture, Blend blend, boolean writeDepth) {
        return TYPES.computeIfAbsent(new TypeKey(false, name, texture, blend, writeDepth), k -> {
            RenderType type = AfterPack.type(RenderType.create("raid_den_plus_" + name,
                    DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.QUADS, 1536, false, false,
                    RenderType.CompositeState.builder()
                            .setShaderState(TEX_COLOR_SHADER)
                            .setTextureState(texture(texture, true))
                            .setTransparencyState(transparency(blend))
                            .setCullState(RenderStateShard.NO_CULL)
                            .setDepthTestState(RenderStateShard.LEQUAL_DEPTH_TEST)
                            .setWriteMaskState(writeDepth ? RenderStateShard.COLOR_DEPTH_WRITE : RenderStateShard.COLOR_WRITE)
                            .createCompositeState(false)), false, AfterPack.AS_DRAWN, !writeDepth, null);
            if (!writeDepth) COVER_OF.put(type, coverType(texture, blend));
            return type;
        });
    }

    /** MaxDenRenderer's own shader (shaders/core/max_den): its camera from the den's grid point set at each draw. */
    public static RenderType maxDen(String name, ResourceLocation texture, Blend blend, boolean writeDepth) {
        return TYPES.computeIfAbsent(new TypeKey(true, name, texture, blend, writeDepth), k -> AfterPack.type(RenderType.create("raid_den_plus_" + name,
                DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.QUADS, 1536, false, false,
                RenderType.CompositeState.builder()
                        .setShaderState(MAX_DEN_SHADER)
                        .setTextureState(texture(texture, true))
                        .setTexturingState(new RenderStateShard.TexturingStateShard("raid_den_plus_den_camera", RaidRender::denCamera, () -> {}))
                        .setTransparencyState(transparency(blend))
                        .setCullState(RenderStateShard.NO_CULL)
                        .setDepthTestState(RenderStateShard.LEQUAL_DEPTH_TEST)
                        .setWriteMaskState(writeDepth ? RenderStateShard.COLOR_DEPTH_WRITE : RenderStateShard.COLOR_WRITE)
                        .createCompositeState(false)), false, AfterPack.AS_DRAWN, !writeDepth, null));
    }

    /** The camera relative to the Max den's grid point: grid = round(camera block xz / 2000) * 2000. */
    private static void denCamera() {
        if (maxDen == null) return;
        Vec3 c = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        double gx = Math.round(Math.floor(c.x) / 2000.0) * 2000.0, gz = Math.round(Math.floor(c.z) / 2000.0) * 2000.0;
        maxDen.safeGetUniform("DenCamera").set((float) (c.x - gx), (float) c.y, (float) (c.z - gz));
    }

    /** max_den's DenOffset: what its vertices are moved by to camera-relative, zero for everything but MaxDenRenderer's baked parts. */
    static void denOffset(float x, float y, float z) {
        if (maxDen == null) return;
        maxDen.safeGetUniform("DenOffset").set(x, y, z);
    }
}
