package dev.raiddenplus.ui;

/**
 * The UI palette: teal with gold, in place of Legends Z-A's navy, slate and lime. Screens use these as
 * {@code 0xAA000000 | UiColours.ROLE}, so each keeps its own opacity and only the colour comes from here. All values are 0xRRGGBB.
 *
 * <p>Not recoloured: the HP bar's green, yellow and red, type colours, gender marks and red warnings.
 */
public final class UiColours {
    private UiColours() {}

    // Base colours. The _NIGHT and _DEEP values are darker steps of the same hue.
    public static final int TEAL_NIGHT = 0x192320, TEAL_DEEP = 0x293934, TEAL_DARK = 0x4F6E64, TEAL = 0x6E9E91, TEAL_LIGHT = 0xA1DCBB;
    public static final int GOLD = 0xF0C245, GOLD_DARK = 0xB88F24;
    public static final int CREAM_DARK = 0xCBBEA4, CREAM_LIGHT = 0xF6E7C5, TAN = 0xB4A487;
    public static final int PARCH_LIGHT = 0xFDE29D;
    public static final int BROWN_NIGHT = 0x2C1207, OUTLINE_DARK = 0x3A1809;

    // Roles, with the Z-A colour each replaces in brackets.
    /** Screen backgrounds and dimmed worlds (Z-A's darkest navy). */
    public static final int NIGHT = TEAL_NIGHT;
    /** Bar backs and level tags (Z-A's 0x10182C). */
    public static final int DEEP = BROWN_NIGHT;
    /** The raid card's cream band rim and corner stripe, also the talk box's: CREAM_DARK 35% of the way to 0x8A7552. */
    public static final int CARD_RIM = TAN;
    /** Dim secondary words (Z-A's 0xA8B2C8). */
    public static final int DIM = 0x8DB5A4;
    /** Dark words on the light panels (Z-A's 0x2A2E4C / 0x36364C). */
    public static final int INK = OUTLINE_DARK;
}
