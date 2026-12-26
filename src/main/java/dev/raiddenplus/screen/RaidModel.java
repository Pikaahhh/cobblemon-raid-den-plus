package dev.raiddenplus.screen;

import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.client.gui.PokemonGuiUtilsKt;
import com.cobblemon.mod.common.client.gui.ProfileTransformType;
import com.cobblemon.mod.common.client.render.models.blockbench.FloatingState;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.repository.RenderContext;
import com.cobblemon.mod.common.client.render.models.blockbench.repository.VaryingModelRepository;
import com.cobblemon.mod.common.entity.PoseType;
import com.cobblemon.mod.common.pokemon.Species;
import com.cobblemon.mod.common.util.math.QuaternionUtilsKt;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

import java.io.IOException;
import java.io.InputStream;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** A Pokémon drawn whole on a raid card. */
public final class RaidModel {
    private static final float YAW = 325f;
    private static final float PITCH = 0f;
    public static final float YAW_LEFT = 360f - YAW;
    private static final float UNIT = 20f;
    private static final float PUSH = -4f;
    private static final int LIGHT = 13;
    private static final Map<ResourceLocation, ResourceLocation> ALPHA_ONLY = new HashMap<>();

    private final ResourceLocation species;
    private final Species form;
    private final Set<String> aspects;
    private final FloatingState state = new FloatingState();
    private final float yaw;
    private double @Nullable [] bounds;
    private boolean failed;
    private long lastFrame;

    private RaidModel(Species form, Set<String> aspects, float yaw) {
        this.yaw = yaw;
        this.form = form;
        this.species = form.getResourceIdentifier();
        this.aspects = aspects;
        state.setCurrentAspects(aspects);
    }

    public static @Nullable RaidModel of(String id, Collection<String> aspects, float yaw) {
        ResourceLocation key = id == null || id.isEmpty() ? null : ResourceLocation.tryParse(id);
        Species found = key == null ? null : PokemonSpecies.getByIdentifier(key);
        return found == null ? null : new RaidModel(found, new HashSet<>(aspects), yaw);
    }

    public boolean is(String id, Collection<String> them) {
        return species.toString().equals(id) && aspects.equals(new HashSet<>(them));
    }

    public void draw(GuiGraphics graphics, float cx, float feetY, float maxW, float maxH, int flat, float partialTick) {
        if (failed) return;
        double[] b = bounds();
        if (b == null) return;
        long now = System.nanoTime();
        float step = lastFrame == 0 ? 0f : (float) Math.max(0, Math.min(5, (now - lastFrame) / 1e9 * 20));
        lastFrame = now;
        float k = (float) Math.min(maxW / (b[1] - b[0]), maxH / (b[3] - b[2]));
        PoseStack poses = graphics.pose();
        graphics.flush();
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        poses.pushPose();
        try {
            poses.translate(cx - (b[0] + b[1]) / 2 * k, feetY - b[3] * k, 0);
            poses.scale(k, k, 1f);
            state.setCurrentAspects(aspects);
            ResourceLocation white = flat == 0 ? null : alphaOnly(VaryingModelRepository.INSTANCE.getTexture(species, state));
            if (white == null) {
                float shade = flat == 0 ? 1f : 0f;
                PokemonGuiUtilsKt.drawProfilePokemon(species, poses, turn(), PoseType.PROFILE, state, step, UNIT, ProfileTransformType.NONE,
                        false, false, shade, shade, shade, 1f, 0f, 0f, LIGHT);
            } else {
                place(poses);
                PosableModel model = posed(step);
                MultiBufferSource.BufferSource buffer = Minecraft.getInstance().renderBuffers().bufferSource();
                model.render(model.getContext(), poses, buffer.getBuffer(RenderType.text(white)), LightTexture.FULL_BRIGHT,
                        OverlayTexture.NO_OVERLAY, flat);
                buffer.endBatch();
                model.setDefault();
            }
        } catch (RuntimeException e) {
            failed = true;
            if (state.getCurrentModel() != null) state.getCurrentModel().setDefault();
            RaidDenPlus.LOGGER.warn("Couldn't draw the {} model on a raid card", species, e);
        } finally {
            poses.popPose();
            Minecraft.getInstance().renderBuffers().bufferSource().endBatch();
            Lighting.setupFor3DItems();
            RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        }
    }

    private Quaternionf turn() {
        return QuaternionUtilsKt.fromEulerXYZDegrees(new Quaternionf(), new Vector3f(PITCH, yaw, 0f));
    }

    private void place(PoseStack poses) {
        poses.scale(UNIT, UNIT, -UNIT);
        poses.translate(0f, 0f, PUSH);
        poses.mulPose(turn());
    }

    private PosableModel posed(float partialTick) {
        state.setCurrentAspects(aspects);
        PosableModel model = VaryingModelRepository.INSTANCE.getPoser(species, state);
        RenderContext context = new RenderContext();
        model.setContext(context);
        context.put(RenderContext.Companion.getTEXTURE(), VaryingModelRepository.INSTANCE.getTextureNoSubstitute(species, state));
        context.put(RenderContext.Companion.getSCALE(), form.getForm(aspects).getBaseScale());
        context.put(RenderContext.Companion.getSPECIES(), species);
        context.put(RenderContext.Companion.getASPECTS(), aspects);
        context.put(RenderContext.Companion.getRENDER_STATE(), RenderContext.RenderState.PROFILE);
        context.put(RenderContext.Companion.getPOSABLE_STATE(), state);
        context.put(RenderContext.Companion.getDO_QUIRKS(), false);
        state.setCurrentModel(model);
        state.setPoseToFirstSuitable(PoseType.PROFILE);
        state.updatePartialTicks(partialTick);
        model.applyAnimations(null, state, 0f, 0f, 0f, 0f, 0f);
        return model;
    }

    private double @Nullable [] bounds() {
        if (bounds != null || failed) return bounds;
        PosableModel model = null;
        try {
            model = posed(0f);
            if (!((Object) model.getRootPart() instanceof ModelPart root)) {
                failed = true;
                RaidDenPlus.LOGGER.warn("The {} model has no root part to measure", species);
                return null;
            }
            PoseStack stack = new PoseStack();
            place(stack);
            double[] out = {Double.MAX_VALUE, -Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE};
            Vector3f v = new Vector3f();
            root.visit(stack, (pose, path, index, cube) -> {
                Matrix4f m = pose.pose();
                for (int c = 0; c < 8; c++) {
                    float x = ((c & 1) == 0 ? cube.minX : cube.maxX) / 16f;
                    float y = ((c & 2) == 0 ? cube.minY : cube.maxY) / 16f;
                    float z = ((c & 4) == 0 ? cube.minZ : cube.maxZ) / 16f;
                    m.transformPosition(x, y, z, v);
                    out[0] = Math.min(out[0], v.x());
                    out[1] = Math.max(out[1], v.x());
                    out[2] = Math.min(out[2], v.y());
                    out[3] = Math.max(out[3], v.y());
                }
            });
            if (out[1] > out[0] && out[3] > out[2]) {
                bounds = out;
            } else {
                failed = true;
            }
        } catch (RuntimeException e) {
            failed = true;
            RaidDenPlus.LOGGER.warn("Couldn't measure the {} model", species, e);
        } finally {
            if (model != null) model.setDefault();
        }
        return bounds;
    }

    private static @Nullable ResourceLocation alphaOnly(ResourceLocation texture) {
        if (ALPHA_ONLY.containsKey(texture)) return ALPHA_ONLY.get(texture);
        ResourceLocation out = null;
        Minecraft mc = Minecraft.getInstance();
        try {
            Optional<Resource> resource = mc.getResourceManager().getResource(texture);
            if (resource.isPresent()) {
                try (InputStream in = resource.get().open()) {
                    NativeImage image = NativeImage.read(in);
                    for (int y = 0; y < image.getHeight(); y++) {
                        for (int x = 0; x < image.getWidth(); x++) {
                            image.setPixelRGBA(x, y, image.getPixelRGBA(x, y) | 0x00FFFFFF);
                        }
                    }
                    out = RaidDenPlus.id("raid_silhouette/" + texture.getNamespace() + "/" + texture.getPath());
                    mc.getTextureManager().register(out, new DynamicTexture(image));
                }
            }
        } catch (IOException e) {
            RaidDenPlus.LOGGER.warn("Couldn't make a flat copy of {} ({}); drawing it black", texture, e.toString());
            out = null;
        }
        ALPHA_ONLY.put(texture, out);
        return out;
    }
}
