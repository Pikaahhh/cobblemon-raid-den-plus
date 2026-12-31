package dev.raiddenplus.screen;

import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.ui.UiColours;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

public record CardLook(ResourceLocation background, BossBand band, int textColour, int ruleColour, int dimTextColour, int darkTextColour,
        int pickedColour, int pickedEdgeColour, int dividerColour, int scrollTrackColour, int slotRimColour, int slotColour,
        int silhouetteColour) {
    public static final int CREAM = 0xFF000000 | UiColours.CREAM_LIGHT;
    public static final int GOLD = 0xFF000000 | UiColours.GOLD;
    private static final int CREAM_DARK = 0xFF000000 | UiColours.CREAM_DARK;
    private static final int DIM = 0xFF000000 | UiColours.DIM;
    static final int INK = 0xFF000000 | UiColours.OUTLINE_DARK;
    public static final ResourceLocation MEGA_RIM_TEXTURE = BossBand.getUiTexture("rim_mega");

    public record BossBand(@Nullable ResourceLocation texture, int rimColour, int cornerColour, int starColour) {
        private static final int GOLD_STARS = 0xFFFFC83C;
        static final BossBand PLAIN = new BossBand(null, 0xFFB4A487, 0xFFB4A487, GOLD_STARS);
        static final BossBand SIX_STAR = new BossBand(getUiTexture("band_six"), 0xFFB8B4E8, 0xFF5C6497, 0xFFF447AA);
        static final BossBand SEVEN_STAR = new BossBand(getUiTexture("band_seven"), 0xFFFFE08A, 0xFFFFB000, 0xFF39A8EF);
        static final BossBand MAX = new BossBand(getUiTexture("band_max"), 0xFFFF9CD2, 0xFFC83C8C, GOLD_STARS);
        static final BossBand MEGA = new BossBand(getUiTexture("band_mega"), 0, 0, GOLD_STARS);

        static ResourceLocation getUiTexture(String name) {
            return RaidDenPlus.id("textures/gui/sv_raid/ui/" + name + ".png");
        }
    }

    public static final CardLook TERA = new CardLook(BossBand.getUiTexture("card_wash"), BossBand.PLAIN, CREAM, CREAM_DARK, DIM, INK, CREAM,
            CREAM_DARK, 0xFF000000 | UiColours.TEAL_DARK, 0xFF000000 | UiColours.TEAL_NIGHT, 0xFF4C685F, 0xFF5F8477, 0xFF263448);
    public static final CardLook MAX = new CardLook(BossBand.getUiTexture("card_wash_max"), BossBand.MAX, CREAM, CREAM_DARK, DIM, INK, CREAM,
            CREAM_DARK, 0xFF8A4C92, 0xFF2A0F34, 0xFF55265F, 0xFF7C4484, 0xFF180820);
    public static final CardLook MEGA = new CardLook(BossBand.getUiTexture("card_wash_mega"), BossBand.MEGA, 0xFFFCEAF6, 0xFFE2BED6,
            0xFFC59CBF, 0xFF3A0F33, 0xFFFADCEC, 0xFFE0B0CF, 0xFF6A2A72, 0xFF1A0620, 0xFF2E0E36, 0xFF5A1E62, 0xFF14040F);

    public BossBand getBand(int stars) {
        if (this != TERA || stars < 6) return band;
        return stars == 6 ? BossBand.SIX_STAR : BossBand.SEVEN_STAR;
    }
}
