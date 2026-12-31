package dev.raiddenplus.mega;

import com.cobblemon.mod.common.client.entity.PokemonClientDelegate;
import com.cobblemon.mod.common.client.render.ModelLayer;
import com.cobblemon.mod.common.client.render.ModelTextureSupplier;
import com.cobblemon.mod.common.client.render.models.blockbench.*;
import com.github.yajatkaul.mega_showdown.config.MegaShowdownConfig;
import com.github.yajatkaul.mega_showdown.render.renderTypes.MSDRenderTypes;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.BossGlow;
import dev.raiddenplus.compat.IntroTextures;
import dev.raiddenplus.screen.PokemonIcons;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class TeraLayers {
    private static final PosableState DEFAULT_STATE = new FloatingState();
    private static final float MAX_FAINT_SHARE = 0.25f;
    public static final Map<ResourceLocation, Boolean> SOLID_TEXTURES = new ConcurrentHashMap<>();
    public static volatile boolean broken;
    private static @Nullable Entity rimEntity;
    private static @Nullable ResourceLocation rimTexture;

    public static VertexConsumer addRim(PoseStack pose, VertexConsumer consumer) {
        if (rimEntity == null) return consumer;
        return TeraRim.addRim(rimEntity, pose, consumer, rimTexture);
    }

    public static @Nullable RenderType getCrystalLayer(PosableModel model, @Nullable ModelLayer layer) {
        rimEntity = null;
        if (broken || layer == null || layer.getScrolling() != null) return null;

        PosableState state = model.getCurrentState();
        boolean isCrown = !(state instanceof PokemonClientDelegate);
        Entity entity = isCrown ? TeraCrown.crownEntity : ((PokemonClientDelegate) state).currentEntity;
        if (entity == null || isCrown && !layer.getTranslucent()) return null;
        String aspect = TeraCrown.getTeraAspect(entity);
        ModelTextureSupplier supplier = layer.getTexture();
        if (aspect == null || supplier == null) return null;
        try {
            if (MegaShowdownConfig.legacyTeraEffect) return null;
            ResourceLocation texture = supplier.invoke(state == null ? DEFAULT_STATE : state);
            if (texture == null) return null;
            if (BossGlow.getCrownWhiteness(entity) > 0.4f) return RenderType.entityCutout(IntroTextures.getWhiteTexture(texture));
            RenderType crystal = TeraCrystal.getLayerType(texture, aspect);
            if (crystal == null) {
                if (SOLID_TEXTURES.computeIfAbsent(texture, TeraLayers::isMostlySolid)) {
                    return MSDRenderTypes.pokemonShader(texture, aspect);
                }
                return null;
            }
            if (isCrown || layer.getTranslucent() && TeraCrown.isSpecies(entity, TeraCrown.TERAPAGOS)) {
                rimEntity = entity;
                rimTexture = texture;
            }
            return crystal;
        } catch (RuntimeException e) {
            broken = true;
            RaidDenPlus.LOGGER.warn("Couldn't get the Tera crystal for a model layer, layers keep their own look: {}", e.toString());
            return null;
        }
    }

    private static boolean isMostlySolid(ResourceLocation texture) {
        try (NativeImage image = PokemonIcons.readImage(texture)) {
            if (image == null) return false;
            long visiblePixels = 0, faintPixels = 0;
            for (int y = 0; y < image.getHeight(); y++) {
                for (int x = 0; x < image.getWidth(); x++) {
                    int alpha = image.getPixelRGBA(x, y) >>> 24;
                    if (alpha > 0) visiblePixels++;
                    if (alpha > 0 && alpha < 128) faintPixels++;
                }
            }
            return visiblePixels > 0 && faintPixels <= MAX_FAINT_SHARE * visiblePixels;
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read Tera layer texture {}: {}", texture, e.toString());
            return false;
        }
    }
}
