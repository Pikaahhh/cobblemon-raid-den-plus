package dev.raiddenplus.megafight;

/** Entity tags of the Mega fight, kept apart so FitPathMixin can read them without loading MegaFight. */
public final class MegaFightTags {
    public static final String FIGHT = "raid_den_plus.mega_fight";
    public static final String FIT_PATH = "raid_den_plus_fit_path";
    public static final int MEGA_REVEAL_TICKS = 21;
    public static final String OLD_MEGA = "raid_den_plus.old_mega";
    public static final int OLD_MEGA_REVEAL_TICKS = 36;

    private MegaFightTags() {
    }
}
