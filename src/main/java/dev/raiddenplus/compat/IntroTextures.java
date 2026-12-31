package dev.raiddenplus.compat;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.mojang.blaze3d.platform.NativeImage;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.megafight.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.util.*;

// Makes the boss light up during the intro, when it Mega Evolves and when it's beaten
public final class IntroTextures {
    private static final Map<Integer, ResourceLocation> SEEN_TEXTURES = new HashMap<>();
    private static final Map<ResourceLocation, ResourceLocation> WHITE_TEXTURES = new HashMap<>();
    private static final Map<ResourceLocation, ResourceLocation> LIGHT_TEXTURES = new HashMap<>();

    private IntroTextures() {}

    private static float getMegaLight(Entity entity) {
        return Math.max(Math.max(MegaEvolveFx.getLight(entity), FormChangeFx.glowStrength(entity)),
                Math.max(MegaEntranceClient.getLight(entity), MegaDefeatClient.getLight(entity)));
    }

    private static float getMegaEdge(Entity entity) {
        return Math.max(MegaEvolveFx.getEdgeLight(entity), MegaDefeatClient.getEdgeLight(entity));
    }

    public static float getWhiteness(Entity entity) {
        float mega = getMegaLight(entity);
        if (mega > 0) return mega;
        if (!SvRaidIntroClient.isActive() || !(entity instanceof PokemonEntity) || entity.getId() != SvRaidIntroClient.intro.bossId()) {
            return 0;
        }
        double frame = SvRaidIntroClient.getFrame();
        if (frame >= 142 && frame < SvRaidIntroClient.PULLED_BACK_FRAME) return 1;
        return 0;
    }

    public static void rememberTexture(Entity entity, ResourceLocation texture) {
        if (SvRaidIntroClient.intro != null || getMegaLight(entity) > 0 || getMegaEdge(entity) > 0) {
            SEEN_TEXTURES.put(entity.getId(), texture);
        }
        MaxGlow.rememberTexture(entity, texture);
        RogueRim.rememberTexture(entity, texture);
    }

    public static @Nullable SvRaidIntroClient.Glow getGlow(Entity entity) {
        ResourceLocation texture = SEEN_TEXTURES.get(entity.getId());
        if (texture == null || !(entity instanceof PokemonEntity pokemon)) return null;

        float megaLight = getMegaLight(entity);
        float megaEdge = getMegaEdge(entity);
        if (megaLight > 0 || megaEdge > 0) {
            float edgeWidth = entity.getBbHeight() * 0.014f;
            float rimLight = Math.max(megaLight, megaEdge);
            boolean isBright = MegaDefeatClient.getLight(entity) > 0 || MegaEvolveFx.getLight(entity) > 0
                    || FormChangeFx.glowStrength(entity) > 0;
            float bodyLight = isBright ? Math.min(0.9f, 2.2f * megaLight) : 0.8f * megaLight;
            return new SvRaidIntroClient.Glow(getLightTexture(texture), megaEdge > megaLight ? 0xFF5AF0 : 0xF6B4FF,
                    new float[]{0, edgeWidth, 2.2f * edgeWidth},
                    new float[]{Math.max(bodyLight, 0.12f * megaEdge), 0.45f * rimLight, 0.2f * rimLight});
        }

        if (!SvRaidIntroClient.isActive()) return null;
        float edgeWidth = (float) (Math.max(0.5, SvRaidIntroClient.getDrawnHeight(entity)) * 0.014);
        double frame = SvRaidIntroClient.getFrame();
        float white = getWhiteness(entity);
        if (white > 0) {
            return new SvRaidIntroClient.Glow(getLightTexture(texture), 0xFFFFFF,
                    new float[]{0, edgeWidth, 2.2f * edgeWidth, 3.8f * edgeWidth},
                    new float[]{white, 0.45f * white, 0.22f * white, 0.1f * white});
        }

        if (entity.getId() != SvRaidIntroClient.intro.bossId() || frame < SvRaidIntroClient.PULLED_BACK_FRAME
                || frame >= SvRaidIntroClient.PULLED_BACK_FRAME + 28) {
            return null;
        }
        float fade = (float) (1 - (frame - SvRaidIntroClient.PULLED_BACK_FRAME) / 28);
        return new SvRaidIntroClient.Glow(getLightTexture(texture), getTeraColour(pokemon), new float[]{0, edgeWidth},
                new float[]{0.22f * fade, 0.12f * fade});
    }

    static int getTeraColour(@Nullable Entity entity) {
        if (!(entity instanceof PokemonEntity pokemon)) {
            String type = SvRaidDensClient.getDenType();
            return SvDenRenderer.getTeraColour(type == null || type.equals("stellar") ? "normal" : type);
        }
        return SvDenRenderer.getTeraColour(pokemon.getPokemon().getAspects().stream().filter(aspect -> aspect.startsWith("msd:tera_"))
                .map(aspect -> aspect.substring(9)).findFirst().orElse(pokemon.getPokemon().getTeraType().showdownId()));
    }

    public static ResourceLocation getWhiteTexture(ResourceLocation id) {
        return WHITE_TEXTURES.computeIfAbsent(id, original -> createSolidCopy(original, "raid_white/", false));
    }

    public static ResourceLocation getLightTexture(ResourceLocation id) {
        return LIGHT_TEXTURES.computeIfAbsent(id, original -> createSolidCopy(original, "raid_light/", true));
    }

    static void forgetTextures(Minecraft mc) {
        // If a copy failed then it's the Pokemon's real texture and we can't remove that
        for (var copies : List.of(WHITE_TEXTURES, LIGHT_TEXTURES)) {
            copies.forEach((original, copy) -> { if (!copy.equals(original)) mc.getTextureManager().release(copy); });
        }
        for (Map<?, ?> textures : List.of(WHITE_TEXTURES, LIGHT_TEXTURES, SEEN_TEXTURES)) textures.clear();
    }

    // The glow gets added on top so black is the same as nothing
    private static ResourceLocation createSolidCopy(ResourceLocation original, String folder, boolean isLight) {
        Minecraft mc = Minecraft.getInstance();
        try (InputStream stream = mc.getResourceManager().open(original)) {
            NativeImage image = NativeImage.read(stream);
            image.applyToAllPixels(colour -> {
                if (!isLight) return colour | 0xFFFFFF;
                return colour >>> 24 > 25 ? 0xFFFFFFFF : 0xFF000000;
            });
            ResourceLocation copy = RaidDenPlus.id(folder + original.getNamespace() + "/" + original.getPath());
            mc.getTextureManager().register(copy, new DynamicTexture(image));
            return copy;
        } catch (IOException e) {
            RaidDenPlus.LOGGER.warn("Couldn't make a glow copy of texture {}: {}", original, e.toString());
            return original;
        }
    }
}
