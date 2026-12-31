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
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

import java.io.IOException;
import java.util.*;

public final class RaidModel {
    private static final float MODEL_SCALE = 20f;
    public static final Map<ResourceLocation, ResourceLocation> SILHOUETTE_TEXTURES = new HashMap<>();

    private final ResourceLocation id;
    private final Species species;
    private final Set<String> aspects;
    private final FloatingState state = new FloatingState();
    private double @Nullable [] bounds;
    private boolean failed;
    private long lastFrame;

    private RaidModel(Species species, Set<String> aspects) {
        this.species = species;
        this.aspects = aspects;
        id = species.getResourceIdentifier();
        state.setCurrentAspects(aspects);
    }

    public static @Nullable RaidModel create(String id, Collection<String> aspects) {
        ResourceLocation speciesId;
        if (id == null || id.isEmpty()) speciesId = null;
        else speciesId = ResourceLocation.tryParse(id);
        Species species = speciesId == null ? null : PokemonSpecies.getByIdentifier(speciesId);
        if (species == null) return null;
        return new RaidModel(species, new HashSet<>(aspects));
    }

    public boolean matches(String id, Collection<String> otherAspects) {
        return this.id.toString().equals(id) && aspects.equals(new HashSet<>(otherAspects));
    }

    public void draw(GuiGraphics graphics, float centreX, float feetY, float maxWidth, float maxHeight, int silhouetteColour) {
        if (failed) return;

        double[] modelBounds = getBounds();
        failed = modelBounds == null;
        if (failed) return;
        long now = System.nanoTime();
        float elapsedTicks = 0f;
        if (lastFrame != 0) elapsedTicks = (float) Math.max(0, Math.min(5, (now - lastFrame) / 1e9 * 20));
        lastFrame = now;
        float scale = (float) Math.min(maxWidth / (modelBounds[1] - modelBounds[0]), maxHeight / (modelBounds[3] - modelBounds[2]));
        PoseStack poses = graphics.pose();
        graphics.flush();
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        poses.pushPose();
        try {
            poses.translate(centreX - (modelBounds[0] + modelBounds[1]) / 2 * scale, feetY - modelBounds[3] * scale, 0);
            poses.scale(scale, scale, 1f);
            state.setCurrentAspects(aspects);
            ResourceLocation silhouetteTexture = null;
            if (silhouetteColour != 0) {
                silhouetteTexture = getSilhouetteTexture(VaryingModelRepository.INSTANCE.getTexture(id, state));
            }
            if (silhouetteTexture == null) {
                float shade = silhouetteColour == 0 ? 1f : 0f;
                PokemonGuiUtilsKt.drawProfilePokemon(id, poses, getRotation(), PoseType.PROFILE, state, elapsedTicks, MODEL_SCALE,
                        ProfileTransformType.NONE, false, false, shade, shade, shade, 1f, 0f, 0f, 13);
            } else {
                applyModelTransform(poses);
                PosableModel model = poseModel(elapsedTicks);
                MultiBufferSource.BufferSource buffer = Minecraft.getInstance().renderBuffers().bufferSource();
                model.render(model.getContext(), poses, buffer.getBuffer(RenderType.text(silhouetteTexture)), LightTexture.FULL_BRIGHT,
                        OverlayTexture.NO_OVERLAY, silhouetteColour);
                buffer.endBatch();
                model.setDefault();
            }
        } catch (RuntimeException e) {
            failed = true;
            if (state.getCurrentModel() != null) state.getCurrentModel().setDefault();
            RaidDenPlus.LOGGER.warn("Couldn't draw the {} model on a raid card", id, e);
        } finally {
            poses.popPose();
            Minecraft.getInstance().renderBuffers().bufferSource().endBatch();
            Lighting.setupFor3DItems();
            RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        }
    }

    private Quaternionf getRotation() {
        return QuaternionUtilsKt.fromEulerXYZDegrees(new Quaternionf(), new Vector3f(0f, 35f, 0f));
    }

    private void applyModelTransform(PoseStack poses) {
        poses.scale(MODEL_SCALE, MODEL_SCALE, -MODEL_SCALE);
        poses.translate(0f, 0f, -4f);
        poses.mulPose(getRotation());
    }

    private PosableModel poseModel(float partialTick) {
        state.setCurrentAspects(aspects);
        PosableModel model = VaryingModelRepository.INSTANCE.getPoser(id, state);
        RenderContext context = new RenderContext();
        model.setContext(context);
        context.put(RenderContext.Companion.getTEXTURE(), VaryingModelRepository.INSTANCE.getTextureNoSubstitute(id, state));
        context.put(RenderContext.Companion.getSCALE(), species.getForm(aspects).getBaseScale());
        context.put(RenderContext.Companion.getSPECIES(), id);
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

    private double @Nullable [] getBounds() {
        if (bounds != null) return bounds;

        PosableModel model = null;
        try {
            model = poseModel(0f);
            if (!((Object) model.getRootPart() instanceof ModelPart root)) {
                RaidDenPlus.LOGGER.warn("The {} model has no root part to measure", id);
                return null;
            }
            PoseStack stack = new PoseStack();
            applyModelTransform(stack);
            double[] measured = {Double.MAX_VALUE, -Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE};
            Vector3f vector = new Vector3f();
            root.visit(stack, (pose, path, index, cube) -> {
                Matrix4f matrix = pose.pose();
                for (int corner = 0; corner < 8; corner++) {
                    float x = ((corner & 1) == 0 ? cube.minX : cube.maxX) / 16f;
                    float y = ((corner & 2) == 0 ? cube.minY : cube.maxY) / 16f;
                    float z = ((corner & 4) == 0 ? cube.minZ : cube.maxZ) / 16f;
                    matrix.transformPosition(x, y, z, vector);
                    measured[0] = Math.min(measured[0], vector.x());
                    measured[1] = Math.max(measured[1], vector.x());
                    measured[2] = Math.min(measured[2], vector.y());
                    measured[3] = Math.max(measured[3], vector.y());
                }
            });
            if (measured[1] > measured[0] && measured[3] > measured[2]) bounds = measured;
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't measure the {} model", id, e);
        } finally {
            if (model != null) model.setDefault();
        }
        return bounds;
    }

    private static @Nullable ResourceLocation getSilhouetteTexture(ResourceLocation texture) {
        if (SILHOUETTE_TEXTURES.containsKey(texture)) return SILHOUETTE_TEXTURES.get(texture);
        ResourceLocation silhouette = null;
        try {
            NativeImage image = PokemonIcons.readImage(texture);
            if (image != null) {
                image.applyToAllPixels(pixel -> pixel | 0xFFFFFF);
                silhouette = RaidDenPlus.id("raid_silhouette/" + texture.getNamespace() + "/" + texture.getPath());
                Minecraft.getInstance().getTextureManager().register(silhouette, new DynamicTexture(image));
            }
        } catch (IOException e) {
            RaidDenPlus.LOGGER.warn("Couldn't make a flat copy of {} ({}); drawing it black", texture, e.toString());
        }
        SILHOUETTE_TEXTURES.put(texture, silhouette);
        return silhouette;
    }
}
