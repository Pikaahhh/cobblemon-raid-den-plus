package dev.raiddenplus.screen;

import com.cobblemon.mod.common.api.gui.GuiUtilsKt;
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.api.types.ElementalType;
import com.cobblemon.mod.common.client.render.models.blockbench.FloatingState;
import com.cobblemon.mod.common.pokemon.Species;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.io.IOException;
import java.io.InputStream;
import java.util.*;

public final class PokemonIcons {
    public static final List<String> TERA_TYPES = List.of("normal", "fighting", "flying", "poison", "ground", "rock", "bug", "ghost",
            "steel", "fire", "water", "grass", "electric", "psychic", "ice", "dragon", "dark", "fairy", "stellar");
    private static final ResourceLocation TYPE_ICONS = ResourceLocation.fromNamespaceAndPath("cobblemon", "textures/gui/types.png");

    public static void drawTypeIcon(GuiGraphics graphics, ElementalType type, float x, float y, float size) {
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0);
        graphics.pose().scale(size / 36f, size / 36f, 1f);
        graphics.blit(TYPE_ICONS, 0, 0, 36f * type.getTextureXMultiplier(), 0f, 36, 36, 36 * 18, 36);
        graphics.pose().popPose();
    }

    public static @Nullable ResourceLocation getTeraIcon(@Nullable String type) {
        if (type == null || !TERA_TYPES.contains(type)) return null;
        return ResourceLocation.fromNamespaceAndPath("mega_showdown", "textures/gui/summary/tera_types/" + type + ".png");
    }

    // The numbers come from Cobblemon's party, where a portrait is 21 pixels wide
    static void drawPortrait(GuiGraphics graphics, ResourceLocation speciesId, Set<String> aspects, FloatingState state, float x, float y,
            float width, float height) {
        Species species = PokemonSpecies.getByIdentifier(speciesId);
        if (species == null) return;

        Matrix4f matrix = graphics.pose().last().pose();
        Vector3f topLeft = matrix.transformPosition(x, y, 0, new Vector3f());
        Vector3f bottomRight = matrix.transformPosition(x + width, y + height, 0, new Vector3f());
        graphics.enableScissor((int) Math.floor(topLeft.x), (int) Math.floor(topLeft.y), (int) Math.ceil(bottomRight.x),
                (int) Math.ceil(bottomRight.y));
        float scale = height / 21f;
        graphics.pose().pushPose();
        graphics.pose().translate(x + (width - 21 * scale) / 2f, y, 0);
        graphics.pose().scale(scale, scale, 1f);
        graphics.pose().translate(9.5f, -12f, 0);
        state.setCurrentAspects(aspects);
        GuiUtilsKt.drawPosablePortrait(speciesId, graphics.pose(), 13f, species.getForm(aspects).getBaseScale(), false, state, 0f, 0f, 0f,
                0f, 0f, 0f, true, 1f, 1f, 1f, 1f);
        graphics.pose().popPose();
        graphics.disableScissor();
    }

    // Remember to close this after (it's null if the texture doesn't exist)
    public static @Nullable NativeImage readImage(ResourceLocation texture) throws IOException {
        Resource resource = Minecraft.getInstance().getResourceManager().getResource(texture).orElse(null);
        if (resource == null) return null;
        try (InputStream input = resource.open()) {
            return NativeImage.read(input);
        }
    }
}
