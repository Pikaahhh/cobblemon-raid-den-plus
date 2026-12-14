package dev.raiddenplus.screen;

import com.cobblemon.mod.common.api.gui.GuiUtilsKt;
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.api.types.ElementalType;
import com.cobblemon.mod.common.client.render.models.blockbench.FloatingState;
import com.cobblemon.mod.common.pokemon.Species;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.Set;

/**
 * Pokémon drawing shared by the raid screens: Cobblemon's type icons (the raid card) and Cobblemon's party portrait (the lobby's
 * seats).
 */
public final class PokemonDrawing {
    static final ResourceLocation TYPES_BIG = ResourceLocation.fromNamespaceAndPath("cobblemon", "textures/gui/types.png");
    private static final int HUD_PORTRAIT = 21;
    private static final float HUD_PORTRAIT_X = 9.5f, HUD_PORTRAIT_Y = -12f, HUD_PORTRAIT_SCALE = 13f;

    private PokemonDrawing() {}

    /** Cobblemon's type icon, size design pixels across, from its 36 px sheet (types.png) rather than the 18 px one. */
    public static void typeIcon(GuiGraphics graphics, ElementalType type, float x, float y, float size) {
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0);
        graphics.pose().scale(size / 36f, size / 36f, 1f);
        graphics.blit(TYPES_BIG, 0, 0, 36f * type.getTextureXMultiplier(), 0f, 36, 36, 36 * 18, 36);
        graphics.pose().popPose();
    }

    /** Cobblemon's party HUD portrait, without animation, from a species and its aspects (a pick in the lobby). Draws nothing for a
     *  species this client doesn't have. */
    static void portrait(GuiGraphics graphics, ResourceLocation species, Set<String> aspects, FloatingState state, float x, float y, float w, float h) {
        Species found = PokemonSpecies.getByIdentifier(species);
        if (found == null) return;
        portrait(graphics, species, aspects, found.getForm(aspects).getBaseScale(), state, x, y, w, h);
    }

    private static void portrait(GuiGraphics graphics, ResourceLocation species, Set<String> aspects, float baseScale, FloatingState state, float x, float y, float w, float h) {
        // The scissor is in screen pixels, so the box goes through the pose's scale and offset (design screens draw scaled to fit).
        Matrix4f m = graphics.pose().last().pose();
        Vector3f a = m.transformPosition(x, y, 0, new Vector3f()), b = m.transformPosition(x + w, y + h, 0, new Vector3f());
        graphics.enableScissor((int) Math.floor(a.x), (int) Math.floor(a.y), (int) Math.ceil(b.x), (int) Math.ceil(b.y));
        float k = h / (float) HUD_PORTRAIT;
        graphics.pose().pushPose();
        graphics.pose().translate(x + (w - HUD_PORTRAIT * k) / 2f, y, 0);
        graphics.pose().scale(k, k, 1f);
        graphics.pose().translate(HUD_PORTRAIT_X, HUD_PORTRAIT_Y, 0);
        state.setCurrentAspects(aspects);
        GuiUtilsKt.drawPosablePortrait(species, graphics.pose(), HUD_PORTRAIT_SCALE, baseScale, false, state, 0f, 0f, 0f, 0f, 0f, 0f, true, 1f, 1f, 1f, 1f);
        graphics.pose().popPose();
        graphics.disableScissor();
    }
}
