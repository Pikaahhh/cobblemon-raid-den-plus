package dev.raiddenplus.megafight;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor.ABGR32;

// Mega Zeraora in ZA Mega has a two pixel hole in its legs
public final class ZeraoraTexture {
    private static final String TEXTURE = "textures/pokemon/0807_zeraora/zeraora_mega";
    private static final int TEXTURE_SIZE = 128;
    private static final int HOLE_X = 69;
    private static final int HOLE_Y = 29;
    private static final int HOLE_WIDTH = 2;

    private ZeraoraTexture() {}

    public static NativeImage fillHole(ResourceLocation texture, NativeImage image) {
        if (!texture.getPath().startsWith(TEXTURE) || image.getWidth() != TEXTURE_SIZE || image.getHeight() != TEXTURE_SIZE) return image;
        int colour = image.getPixelRGBA(HOLE_X - 1, HOLE_Y);
        for (int x = HOLE_X; x < HOLE_X + HOLE_WIDTH; x++) {
            if (ABGR32.alpha(image.getPixelRGBA(x, HOLE_Y)) == 0) image.setPixelRGBA(x, HOLE_Y, colour);
        }
        return image;
    }
}
