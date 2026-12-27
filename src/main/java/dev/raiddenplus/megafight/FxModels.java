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
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Draws the scripted moves' MODEL layers. */
final class FxModels implements FxScript.Models {
    private static final FxModels ME = new FxModels();
    private static final MultiBufferSource.BufferSource BUFFERS = MultiBufferSource.immediate(new ByteBufferBuilder(1 << 16));

    private static final class Shown {
        final FloatingState state = new FloatingState();
        double age;
        boolean drawn;
    }

    private record Size(PosableModel model, double low, double high) {
    }

    private static final Map<Object, Shown> SHOWN = new HashMap<>();
    private static final Map<String, Size> SIZES = new HashMap<>();
    private static final Set<String> FAILED = new HashSet<>();
    private static Vec3 camera = Vec3.ZERO;

    private FxModels() {
    }

    static FxScript.Models frame(Vec3 cam) {
        camera = cam;
        for (Shown s : SHOWN.values()) {
            s.drawn = false;
        }
        return ME;
    }

    static void flush() {
        if (SHOWN.isEmpty()) return;
        BUFFERS.endBatch();
        SHOWN.values().removeIf(s -> !s.drawn);
    }

    static void clear() {
        SHOWN.clear();
    }

    @Override
    public void draw(Object key, String model, double x, double y, double z, double fx, double fz, double w, double h, double age) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || FAILED.contains(model)) return;
        ResourceLocation id = ResourceLocation.parse(model);
        if (!VaryingModelRepository.INSTANCE.getVariations().containsKey(id)) {
            fail(model, null);
            return;
        }
        Shown shown = SHOWN.computeIfAbsent(key, k -> new Shown());
        shown.drawn = true;
        PosableModel posable = null;
        try {
            posable = pose(id, shown.state, (float) Math.max(0, age - shown.age) * 20);
            shown.age = age;
            Size size = SIZES.get(model);
            if (size == null || size.model != posable) SIZES.put(model, size = measure(posable));
            double tall = Math.max(1e-3, size.high - size.low);
            float across = (float) (w / tall);
            float up = (float) (h / tall);
            PoseStack poses = new PoseStack();
            poses.translate(x - camera.x, y - camera.y, z - camera.z);
            poses.mulPose(Axis.YP.rotation((float) Math.PI + (float) Math.atan2(fx, fz)));
            poses.translate(0, -size.low * up, 0);
            poses.scale(across, up, across);
            poses.scale(-1, -1, 1);
            int light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(x, y + h * 0.5, z));
            posable.setLayerContext(BUFFERS, shown.state, VaryingModelRepository.INSTANCE.getLayers(id, shown.state));
            posable.render(posable.getContext(), poses,
                    BUFFERS.getBuffer(RenderType.entityCutout(VaryingModelRepository.INSTANCE.getTexture(id, shown.state))), light,
                    OverlayTexture.NO_OVERLAY, -1);
        } catch (RuntimeException e) {
            fail(model, e);
        } finally {
            if (posable != null) {
                posable.resetLayerContext();
                posable.setDefault();
            }
        }
    }

    @Override
    public void bomb(double x, double y, double z, double size, double t, double age, double falls) {
        FlowerBomb.draw(new Vec3(x, y, z), size, t, age, falls, camera);
    }

    private static PosableModel pose(ResourceLocation id, FloatingState state, float ticks) {
        state.setCurrentAspects(Set.of());
        PosableModel model = VaryingModelRepository.INSTANCE.getPoser(id, state);
        RenderContext context = new RenderContext();
        model.setContext(context);
        context.put(RenderContext.Companion.getTEXTURE(), VaryingModelRepository.INSTANCE.getTexture(id, state));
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
        double[] y = {Double.MAX_VALUE, -Double.MAX_VALUE};
        Vector3f v = new Vector3f();
        root.visit(new PoseStack(), (pose, path, index, cube) -> {
            for (int c = 0; c < 8; c++) {
                pose.pose()
                        .transformPosition(((c & 1) == 0 ? cube.minX : cube.maxX) / 16f, ((c & 2) == 0 ? cube.minY : cube.maxY) / 16f,
                                ((c & 4) == 0 ? cube.minZ : cube.maxZ) / 16f, v);
                y[0] = Math.min(y[0], -v.y());
                y[1] = Math.max(y[1], -v.y());
            }
        });
        if (y[1] <= y[0]) throw new IllegalStateException("nothing in it to measure");
        return new Size(model, y[0], y[1]);
    }

    private static void fail(String model, @Nullable RuntimeException e) {
        FAILED.add(model);
        if (e == null) {
            RaidDenPlus.LOGGER.warn("Mega fight: Cobblemon has no model called {}, so it isn't drawn", model);
        } else {
            RaidDenPlus.LOGGER.warn("Mega fight: couldn't draw Cobblemon's model {}, so it's left out", model, e);
        }
    }
}
