package dev.raiddenplus.compat;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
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
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * The raids' world drawing. Every raid effect uses the same kind of render type ({@link #texColor}): position_tex_color, nearest
 * and repeating, both sides, depth tested, painted (TRANSLUCENT) or added (ADDITIVE) and mostly writing no depth. Its shader,
 * raid_tex_color, only drops fully clear pixels, where vanilla's drops everything under alpha 0.1.
 * <p>
 * Geometry is queued with {@link #submit} and drawn sorted by order (ties in the order submitted): orders below 0 before the
 * entities (once the solid and cutout terrain is down, so the den's walls don't cover a Tera Pokémon's halo), the rest after them.
 * Collectors added with {@link #collect} run once a frame at the same two points. Vertices are camera-relative; the model-view
 * matrix holds the camera's rotation. Static den geometry can go in a {@link BakedMesh} instead, kept between frames in the den's
 * frame and drawn in the same queue moved by the den's offset from the camera.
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
    private static @Nullable ShaderInstance texColor, teraCrystal, maxDen;
    private record TypeKey(boolean maxDen, String name, ResourceLocation texture, Blend blend, boolean writeDepth) {}
    private static final Map<TypeKey, RenderType> TYPES = new HashMap<>();
    /** Buffers for the extra copies of Pokémon drawn this frame, one per kind, so asking for one doesn't end the body's batch in
     *  the shared vanilla buffer. Drawn after the entities in this order: the Tera crystal's rim and halo (TeraRim), the glows
     *  (RaidGlowDrawMixin, RaidCrownGlowMixin, MaxGlow) and the scenes' glows (RaidFxGlowMixin). */
    private static final MultiBufferSource.BufferSource RIM = MultiBufferSource.immediate(new ByteBufferBuilder(1 << 16)),
            HALO = MultiBufferSource.immediate(new ByteBufferBuilder(1 << 16)),
            GLOW = MultiBufferSource.immediate(new ByteBufferBuilder(1 << 16)),
            FX_GLOW = MultiBufferSource.immediate(new ByteBufferBuilder(1 << 16));

    private RaidRender() {}

    /** Registers the shaders and the two world render hooks. Called from SvRaidDensClient; safe to call twice. */
    public static synchronized void init() {
        if (registered) return;
        registered = true;
        RaidDenPlus.modBus().addListener(RegisterShadersEvent.class, event -> {
            try {
                ResourceProvider resources = event.getResourceProvider();
                event.registerShader(new ShaderInstance(resources, RaidDenPlus.id("raid_tex_color"), DefaultVertexFormat.POSITION_TEX_COLOR), s -> texColor = s);
                event.registerShader(new ShaderInstance(resources, RaidDenPlus.id("max_den"), DefaultVertexFormat.POSITION_TEX_COLOR), s -> maxDen = s);
                event.registerShader(new ShaderInstance(resources, RaidDenPlus.id("tera_crystal"), DefaultVertexFormat.NEW_ENTITY), s -> teraCrystal = s);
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
        return GLOW;
    }

    /** The scenes' glow buffer (see RIM). */
    public static MultiBufferSource fxGlowBuffers() {
        return FX_GLOW;
    }

    /** The Tera crystal's rim and halo buffers (see RIM). */
    public static MultiBufferSource rimBuffers() {
        return RIM;
    }

    public static MultiBufferSource haloBuffers() {
        return HALO;
    }

    private static void beforeEntities(RenderLevelStageEvent context) {
        JOBS.clear();
        seq = 0;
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
        }
    }

    private static void afterEntities(RenderLevelStageEvent context) {
        RIM.endBatch();
        HALO.endBatch();
        GLOW.endBatch();
        FX_GLOW.endBatch();
        for (Consumer<RenderLevelStageEvent> c : LATE) run(c, context);
        drawJobs(false);
        JOBS.clear();
        BakedMesh.sweep();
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
                else draw(j.type, j.body);
            }
        } finally {
            NOW.clear();
        }
    }

    /** Draws one batch of a render type now. */
    public static void draw(RenderType type, Consumer<VertexConsumer> body) {
        BufferBuilder buffer = Tesselator.getInstance().begin(type.mode(), type.format());
        body.accept(buffer);
        MeshData mesh = buffer.build();
        if (mesh != null) type.draw(mesh);
    }

    /** The camera's place this frame. */
    public static Vec3 camera(RenderLevelStageEvent context) {
        return context.getCamera().getPosition();
    }

    private static final RenderStateShard.ShaderStateShard TEX_COLOR_SHADER = new RenderStateShard.ShaderStateShard(() -> texColor);
    private static final RenderStateShard.ShaderStateShard MAX_DEN_SHADER = new RenderStateShard.ShaderStateShard(() -> maxDen);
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
        return TYPES.computeIfAbsent(new TypeKey(false, name, texture, blend, writeDepth), k -> RenderType.create("raid_den_plus_" + name,
                DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.QUADS, 1536, false, false,
                RenderType.CompositeState.builder()
                        .setShaderState(TEX_COLOR_SHADER)
                        .setTextureState(texture(texture, true))
                        .setTransparencyState(transparency(blend))
                        .setCullState(RenderStateShard.NO_CULL)
                        .setDepthTestState(RenderStateShard.LEQUAL_DEPTH_TEST)
                        .setWriteMaskState(writeDepth ? RenderStateShard.COLOR_DEPTH_WRITE : RenderStateShard.COLOR_WRITE)
                        .createCompositeState(false)));
    }

    /** MaxDenRenderer's own shader (shaders/core/max_den): its camera from the den's grid point set at each draw. */
    public static RenderType maxDen(String name, ResourceLocation texture, Blend blend, boolean writeDepth) {
        return TYPES.computeIfAbsent(new TypeKey(true, name, texture, blend, writeDepth), k -> RenderType.create("raid_den_plus_" + name,
                DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.QUADS, 1536, false, false,
                RenderType.CompositeState.builder()
                        .setShaderState(MAX_DEN_SHADER)
                        .setTextureState(texture(texture, true))
                        .setTexturingState(new RenderStateShard.TexturingStateShard("raid_den_plus_den_camera", RaidRender::denCamera, () -> {}))
                        .setTransparencyState(transparency(blend))
                        .setCullState(RenderStateShard.NO_CULL)
                        .setDepthTestState(RenderStateShard.LEQUAL_DEPTH_TEST)
                        .setWriteMaskState(writeDepth ? RenderStateShard.COLOR_DEPTH_WRITE : RenderStateShard.COLOR_WRITE)
                        .createCompositeState(false)));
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
