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
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.IOException;
import java.io.InputStream;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * A Pokémon drawn whole on a raid card: the boss's silhouette on the lobby card (RaidLobbyScreen) and on a den's map card
 * (maps.DenCard), and the caught or beaten Pokémon on the rewards card (RaidRewardsScreen). It is Cobblemon's model seen from a level
 * camera (no tilt, Cobblemon's summary three-quarter turn YAW), so it stands flat on its feet, in its profile pose and idle
 * animation. Its extents are measured once in that pose from its cubes' corners, then it is scaled to fit a box and put with its
 * lowest point on the feet line and its middle on the axis.
 * <p>
 * Full colour goes through Cobblemon's own drawProfilePokemon (the NONE transform at its GUI scale of 20), as a layer of its own:
 * the depth is cleared before (so the card under it can't hide any of it) and after (so whatever is drawn next goes over it).
 * <p>
 * Flat colour (the silhouettes): the model goes through vanilla's text render type (no lighting, no additive blending, the
 * texture's alpha cut out, full-bright lightmap) with a copy of its texture that keeps only the alpha (white, made once per
 * texture), times the colour, so every face is exactly that colour and the texture's see-through parts stay see-through. If the
 * texture can't be read it is drawn black through drawProfilePokemon's colour, as the Pokédex draws an unseen one.
 */
public final class RaidModel {
    /** Cobblemon's summary turn (its ModelWidget's three-quarter view), with no tilt: a level camera. */
    private static final float YAW = 325f, PITCH = 0f;
    /** YAW turned the other way: looking left across the screen, for one standing on its right (YAW looks right). */
    public static final float YAW_LEFT = 360f - YAW;
    /** Cobblemon's GUI model scale and its push back, as drawProfilePokemon's NONE transform. */
    private static final float UNIT = 20f, PUSH = -4f;
    /** The block light drawProfilePokemon is given. */
    private static final int LIGHT = 13;
    private static final Map<ResourceLocation, ResourceLocation> ALPHA_ONLY = new HashMap<>();

    private final ResourceLocation species;
    private final Species form;
    private final Set<String> aspects;
    private final FloatingState state = new FloatingState();
    private final float yaw;
    private double @Nullable [] bounds;
    private boolean failed;
    /** System.nanoTime() of the last draw (0 before the first), for the animation's real-time step. */
    private long lastFrame;

    private RaidModel(Species form, Set<String> aspects, float yaw) {
        this.yaw = yaw;
        this.form = form;
        this.species = form.getResourceIdentifier();
        this.aspects = aspects;
        state.setCurrentAspects(aspects);
    }

    /** The model for a species id ("cobblemon:alakazam") and its aspects turned to yaw, or null for one this client doesn't have. */
    public static @Nullable RaidModel of(String id, Collection<String> aspects, float yaw) {
        ResourceLocation key = id == null || id.isEmpty() ? null : ResourceLocation.tryParse(id);
        Species found = key == null ? null : PokemonSpecies.getByIdentifier(key);
        return found == null ? null : new RaidModel(found, new HashSet<>(aspects), yaw);
    }

    /** Whether this is the model for that species and aspects. */
    public boolean is(String id, Collection<String> them) {
        return species.toString().equals(id) && aspects.equals(new HashSet<>(them));
    }

    /**
     * Draws it with its lowest point on feetY and its middle on cx, as big as fits maxW x maxH (card pixels); flat 0 for its own
     * colours, else that ARGB colour all over. The animation moves on by the real time since the last draw, not partialTick.
     */
    public void draw(GuiGraphics graphics, float cx, float feetY, float maxW, float maxH, int flat, float partialTick) {
        if (failed) return;
        double[] b = bounds();
        if (b == null) return;
        // Cobblemon's floating state adds what it is given on every frame, so a partial tick each frame would play the animation
        // faster the higher the frame rate; the real time since the last frame, in ticks, keeps it at its own speed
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
            // the fit scales x and y only: depth stays at Cobblemon's own GUI depth (its x20 and push of 4), so the model doesn't
            // z-fight
            poses.scale(k, k, 1f);
            state.setCurrentAspects(aspects);
            ResourceLocation white = flat == 0 ? null : alphaOnly(VaryingModelRepository.INSTANCE.getTexture(species, state));
            if (white == null) {
                float shade = flat == 0 ? 1f : 0f;
                PokemonGuiUtilsKt.drawProfilePokemon(species, poses, turn(), PoseType.PROFILE, state, step, UNIT,
                        ProfileTransformType.NONE, false, false, shade, shade, shade, 1f, 0f, 0f, LIGHT);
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

    /** The level camera's turn. */
    private Quaternionf turn() {
        return QuaternionUtilsKt.fromEulerXYZDegrees(new Quaternionf(), new Vector3f(PITCH, yaw, 0f));
    }

    /** The level camera: Cobblemon's GUI scale (z flipped), its push back, the turn. */
    private void place(PoseStack poses) {
        poses.scale(UNIT, UNIT, -UNIT);
        poses.translate(0f, 0f, PUSH);
        poses.mulPose(turn());
    }

    /** The model in its profile pose at this moment, its render context filled as Cobblemon's drawProfilePokemon fills it. */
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

    /** {minX, maxX, minY, maxY} in card pixels per unit of draw's scale, in the profile pose at rest; null when it can't be measured
     *  (it is then not drawn). */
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
            // every cube's eight corners through its part's pose (model pixels are sixteenths of a unit, as ModelPart draws them)
            Vector3f v = new Vector3f();
            root.visit(stack, (pose, path, index, cube) -> {
                Matrix4f m = pose.pose();
                for (int c = 0; c < 8; c++) {
                    float x = ((c & 1) == 0 ? cube.minX : cube.maxX) / 16f, y = ((c & 2) == 0 ? cube.minY : cube.maxY) / 16f,
                            z = ((c & 4) == 0 ? cube.minZ : cube.maxZ) / 16f;
                    m.transformPosition(x, y, z, v);
                    out[0] = Math.min(out[0], v.x());
                    out[1] = Math.max(out[1], v.x());
                    out[2] = Math.min(out[2], v.y());
                    out[3] = Math.max(out[3], v.y());
                }
            });
            if (out[1] > out[0] && out[3] > out[2]) bounds = out;
            else failed = true;
        } catch (RuntimeException e) {
            failed = true;
            RaidDenPlus.LOGGER.warn("Couldn't measure the {} model", species, e);
        } finally {
            if (model != null) model.setDefault();
        }
        return bounds;
    }

    /** A copy of a model texture that keeps only its alpha (white everywhere), registered once; null when it can't be read. */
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
                        for (int x = 0; x < image.getWidth(); x++) image.setPixelRGBA(x, y, image.getPixelRGBA(x, y) | 0x00FFFFFF);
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
