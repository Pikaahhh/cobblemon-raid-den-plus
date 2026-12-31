package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.client.render.models.blockbench.FloatingState;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.repository.RenderContext;
import com.cobblemon.mod.common.client.render.models.blockbench.repository.VaryingModelRepository;
import com.cobblemon.mod.common.entity.PoseType;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.bodyacts.FlowerBomb;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.*;

final class FxModels implements FxScript.Models {
    private static final FxModels INSTANCE = new FxModels();
    private static final MultiBufferSource.BufferSource BUFFERS = MultiBufferSource.immediate(new ByteBufferBuilder(1 << 16));
    private static final VaryingModelRepository MODELS = VaryingModelRepository.INSTANCE;
    private static final Map<Object, Shown> SHOWN_MODELS = new HashMap<>();
    private static final Map<String, Size> MODEL_SIZES = new HashMap<>();
    private static final Set<String> FAILED_MODELS = new HashSet<>();
    private static Vec3 camera = Vec3.ZERO;

    private static final class Shown {
        final FloatingState state = new FloatingState();
        double age;
        boolean drawn;
    }

    private record Size(PosableModel model, double bottom, double height) {}

    private FxModels() {}

    static FxScript.Models startFrame(Vec3 cameraPos) {
        camera = cameraPos;
        for (Shown shown : SHOWN_MODELS.values()) shown.drawn = false;
        return INSTANCE;
    }

    static void flush() {
        if (SHOWN_MODELS.isEmpty()) return;
        BUFFERS.endBatch();
        SHOWN_MODELS.values().removeIf(shown -> !shown.drawn);
    }

    static void clear() { SHOWN_MODELS.clear(); }

    @Override
    public void draw(Object key, String model, double x, double y, double z, double facingX, double facingZ, double width, double height,
            double age) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || FAILED_MODELS.contains(model)) return;

        ResourceLocation id = ResourceLocation.parse(model);
        if (!MODELS.getVariations().containsKey(id)) {
            FAILED_MODELS.add(model);
            RaidDenPlus.LOGGER.warn("Mega fight: Cobblemon has no model called {}, so it isn't drawn", model);
            return;
        }

        Shown shown = SHOWN_MODELS.computeIfAbsent(key, k -> new Shown());
        shown.drawn = true;
        PosableModel posable = null;
        try {
            posable = poseModel(id, shown.state, (float) Math.max(0, age - shown.age) * 20);
            shown.age = age;
            Size size = MODEL_SIZES.get(model);
            if (size == null || size.model != posable) MODEL_SIZES.put(model, size = measure(posable));
            float widthScale = (float) (width / size.height);
            float heightScale = (float) (height / size.height);
            PoseStack poses = new PoseStack();
            poses.translate(x - camera.x, y - camera.y, z - camera.z);
            poses.mulPose(Axis.YP.rotation((float) Math.PI + (float) Math.atan2(facingX, facingZ)));
            poses.translate(0, -size.bottom * heightScale, 0);
            poses.scale(widthScale, heightScale, widthScale);
            poses.scale(-1, -1, 1);
            int light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(x, y + height * 0.5, z));
            posable.setLayerContext(BUFFERS, shown.state, MODELS.getLayers(id, shown.state));
            var buffer = BUFFERS.getBuffer(RenderType.entityCutout(MODELS.getTexture(id, shown.state)));
            posable.render(posable.getContext(), poses, buffer, light, OverlayTexture.NO_OVERLAY, -1);
        } catch (RuntimeException e) {
            FAILED_MODELS.add(model);
            RaidDenPlus.LOGGER.warn("Mega fight: couldn't draw Cobblemon's model {}, so it's left out", model, e);
        } finally {
            if (posable != null) {
                posable.resetLayerContext();
                posable.setDefault();
            }
        }
    }

    @Override
    public void drawFlowerBomb(double x, double y, double z, double size, double time, double age, double fallProgress) {
        FlowerBomb.draw(new Vec3(x, y, z), size, time, age, fallProgress, camera);
    }

    private static PosableModel poseModel(ResourceLocation id, FloatingState state, float ticks) {
        state.setCurrentAspects(Set.of());
        PosableModel model = MODELS.getPoser(id, state);
        RenderContext context = new RenderContext();
        model.setContext(context);
        context.put(RenderContext.Companion.getTEXTURE(), MODELS.getTexture(id, state));
        context.put(RenderContext.Companion.getSCALE(), 1f);
        context.put(RenderContext.Companion.getSPECIES(), id);
        context.put(RenderContext.Companion.getASPECTS(), Set.of());
        context.put(RenderContext.Companion.getRENDER_STATE(), RenderContext.RenderState.WORLD);
        context.put(RenderContext.Companion.getPOSABLE_STATE(), state);
        state.setCurrentModel(model);
        if (state.getCurrentPose() == null) state.setPoseToFirstSuitable(PoseType.STAND);
        state.updatePartialTicks(ticks);
        model.applyAnimations(null, state, 0f, 0f, 0f, 0f, 0f);
        return model;
    }

    private static Size measure(PosableModel model) {
        if (!((Object) model.getRootPart() instanceof ModelPart root)) throw new IllegalStateException("no root part to measure");
        double[] heights = {Double.MAX_VALUE, -Double.MAX_VALUE};
        Vector3f vector = new Vector3f();
        root.visit(new PoseStack(), (pose, path, index, cube) -> {
            for (int corner = 0; corner < 8; corner++) {
                float cornerX = (corner & 1) == 0 ? cube.minX : cube.maxX;
                float cornerY = (corner & 2) == 0 ? cube.minY : cube.maxY;
                float cornerZ = (corner & 4) == 0 ? cube.minZ : cube.maxZ;
                pose.pose().transformPosition(cornerX / 16f, cornerY / 16f, cornerZ / 16f, vector);
                heights[0] = Math.min(heights[0], -vector.y());
                heights[1] = Math.max(heights[1], -vector.y());
            }
        });
        if (heights[1] <= heights[0]) throw new IllegalStateException("nothing in it to measure");
        return new Size(model, heights[0], Math.max(1e-3, heights[1] - heights[0]));
    }
}
