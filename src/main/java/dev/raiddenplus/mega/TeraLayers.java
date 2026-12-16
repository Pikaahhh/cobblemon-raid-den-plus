package dev.raiddenplus.mega;

import com.cobblemon.mod.common.client.entity.PokemonClientDelegate;
import net.minecraft.world.entity.Entity;
import com.cobblemon.mod.common.client.render.models.blockbench.FloatingState;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.ModelLayer;
import com.cobblemon.mod.common.client.render.ModelTextureSupplier;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.github.yajatkaul.mega_showdown.config.MegaShowdownConfig;
import com.github.yajatkaul.mega_showdown.render.renderTypes.MSDRenderTypes;
import com.mojang.blaze3d.platform.NativeImage;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.SvRaidFxClient;
import dev.raiddenplus.compat.SvRaidIntroClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tera crystal on a Pokémon's model layers as well as its body. Mega Showdown only swaps the render type of the body draw, so the
 * layers Cobblemon's PosableModel.render draws afterwards (glowing eyes and markings, flames, gems, wings, liquid) kept their own
 * colours over the crystal. mixin.TeraLayersMixin asks swap() for each layer's render type. For a Terastallized Pokémon
 * (TeraCrown.aspect) every layer except a scrolling one (the crystal would stop the scroll) gets mega.TeraCrystal's see-through
 * variant on the layer's own texture, so faint layers such as auras and liquid membranes read as Tera too. With TeraCrystal off,
 * Mega Showdown's shader is used instead, except on a mostly faint texture (over FAINT_SHARE of its visible texels under half alpha),
 * which that shader would wipe out; those layers are left as they are.
 */
public final class TeraLayers {
    /** The texture of the crystal layer swap() last handed out (render thread), null when the last one wasn't crystal. */
    private static @Nullable ResourceLocation crystalTexture;
    private static final PosableState BLANK = new FloatingState();
    static final float FAINT_SHARE = 0.25f;
    private static final Map<ResourceLocation, Boolean> SOLID = new ConcurrentHashMap<>();
    private static volatile boolean broken;

    private TeraLayers() {
    }

    /** The texture of the crystal layer just handed out by swap(), or null. */
    public static @Nullable ResourceLocation crystalTexture() {
        return crystalTexture;
    }

    /** The crystal render type for this layer of the model being drawn now (a Pokémon or its crown), or null to keep the layer's own. */
    public static @Nullable RenderType swap(PosableModel model, @Nullable ModelLayer layer) {
        crystalTexture = null;
        if (broken || layer == null || layer.getScrolling() != null) return null;
        PosableState state = model.getCurrentState();
        boolean crown = !(state instanceof PokemonClientDelegate);
        Entity entity = crown ? TeraCrown.crownEntity : ((PokemonClientDelegate) state).currentEntity;
        // on a crown only its see-through layer (the Stellar crown's outer crystals) changes; its other layers stay Mega Showdown's
        if (entity == null || crown && !layer.getTranslucent()) return null;
        if (state == null) state = BLANK;   // the crown's model has no state: PosableModel.render picks layer textures with a fresh one
        String aspect = TeraCrown.aspect(entity);
        if (aspect == null) return null;
        ModelTextureSupplier supplier = layer.getTexture();
        if (supplier == null) return null;
        try {
            if (MegaShowdownConfig.legacyTeraEffect) return null;
            ResourceLocation texture = supplier.invoke(state);
            if (texture == null) return null;
            // a raid boss drawn white is white all over, layers included
            if (SvRaidFxClient.crownWhite(entity) > 0.4f)
                return RenderType.entityCutout(SvRaidIntroClient.whiteTexture(texture));
            if (TeraCrystal.on()) {
                RenderType crystal = TeraCrystal.layerType(texture, aspect);
                if (crystal != null) {
                    crystalTexture = texture;
                    return crystal;
                }
            }
            if (!SOLID.computeIfAbsent(texture, TeraLayers::solid)) return null;
            return MSDRenderTypes.pokemonShader(texture, aspect);
        } catch (RuntimeException e) {
            broken = true;
            RaidDenPlus.LOGGER.warn("Couldn't get the Tera crystal for a model layer, layers keep their own look: {}", e.toString());
            return null;
        }
    }

    private static boolean solid(ResourceLocation texture) {
        Optional<Resource> found = Minecraft.getInstance().getResourceManager().getResource(texture);
        if (found.isEmpty()) return false;
        try (InputStream in = found.get().open(); NativeImage image = NativeImage.read(in)) {
            long seen = 0, faint = 0;
            for (int y = 0; y < image.getHeight(); y++) {
                for (int x = 0; x < image.getWidth(); x++) {
                    int alpha = image.getPixelRGBA(x, y) >>> 24;
                    if (alpha == 0) continue;
                    seen++;
                    if (alpha < 128) faint++;
                }
            }
            boolean solid = seen > 0 && faint <= FAINT_SHARE * seen;
            RaidDenPlus.LOGGER.debug("Tera layer {}: {} of {} visible texels faint, {}", texture, faint, seen,
                    solid ? "drawn as Tera crystal" : "left as it is");
            return solid;
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read Tera layer texture {}: {}", texture, e.toString());
            return false;
        }
    }
}
