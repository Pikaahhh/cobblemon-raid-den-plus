package dev.raiddenplus.arena;

/**
 * How far each transformation's visual effect reaches round its Pokémon, so the wide shot can frame all of it. The tables come from
 * simulating Mega Showdown 1.3.3's Snowstorm effects for Pokémon of entity size 0.5, 1, 2 and 3 (the larger of hitbox width and
 * height, as Cobblemon's ParticleStorm uses): the farthest any particle gets from the Pokémon's feet, counting its billboard's size,
 * the highest, and when the last one is gone (seconds from the effect's start). Anything below the floor is ignored. Sizes in between
 * are interpolated and larger ones extrapolated along the last step.
 * <ul>
 * <li>Dynamax has no particle effect: it uses the growth (to four times over 60 ticks, MegaShowdownConfig.dynamaxScaleFactor) and Mega
 *     Showdown's red clouds at the head locator (2.16 blocks out and up to 1.97 above it at scale one, scaled with the Pokémon).</li>
 * <li>Ultra Burst uses vanilla glow particles round the Pokémon: its box plus a block.</li>
 * </ul>
 * The Pokémon's own animation and the sparks off the trainer's item aren't counted.
 */
final class ArenaVfx {
    /** Blocks out from the Pokémon's feet (any way round), blocks up from them, seconds from the effect's start to its last particle. */
    record Reach(double out, double top, double ends) {
    }

    private static final double[] SIZES = {0.5, 1, 2, 3};
    /** Rows: out, top and ends at each of SIZES. */
    private static final double[][] MEGA = {{7.14, 7.14, 8.60, 10.29}, {6.60, 6.60, 9.81, 11.50}, {8.6, 8.6, 8.6, 8.6}};
    private static final double[][] TERA = {{6.31, 6.31, 12.60, 18.90}, {6.10, 6.10, 12.40, 18.70}, {6.55, 6.55, 6.55, 6.55}};
    private static final double[][] PRIMAL_GROUDON = {{11.38, 11.38, 11.49, 11.37}, {8.50, 8.50, 8.57, 8.57}, {6.75, 6.75, 6.75, 6.75}};
    private static final double[][] PRIMAL_KYOGRE = {{12.36, 12.36, 12.49, 12.36}, {8.50, 8.50, 8.57, 8.57}, {6.75, 6.75, 6.75, 6.75}};
    private static final double[][] ASH = {{2.50, 2.50, 3.33, 5.00}, {7.00, 7.00, 9.33, 14.00}, {6.05, 6.05, 6.05, 6.05}};
    private static final double[][] ZYGARDE = {{6.68, 6.68, 13.36, 20.04}, {7.57, 7.57, 14.14, 20.71}, {4.75, 4.75, 4.75, 4.75}};
    /** Dynamax's clouds at a scale of one (blocks: out from the head locator, up over it), and how long the growth takes. */
    static final double CLOUD_OUT = 34.6 / 16, CLOUD_UP = 31.5 / 16, GROW = 4.0, GROWTH = 3.0;
    /** Mega Showdown's own battle pause for each effect (battle_pause_apply, seconds from its start). */
    static final double PAUSE_MEGA = 10.3, PAUSE_OTHER = 4.0;

    private ArenaVfx() {
    }

    /** The effect of this kind (its item tells the form changes apart; Ash-Greninja's has none) on a Pokémon h0 tall and w0 wide before
     *  it transforms. */
    static Reach of(int kind, String item, double revealAfter, double h0, double w0) {
        double size = Math.max(h0, w0);
        return switch (kind) {
            case ArenaNet.MEGA -> table(MEGA, size);
            case ArenaNet.TERA -> table(TERA, size);
            case ArenaNet.DYNAMAX -> {
                // the grown size (DynamaxShow's ratio while one plays), its clouds, and the ball's red burst round its feet
                double grow = Double.isNaN(DynamaxShow.ratio()) ? GROW : DynamaxShow.ratio();
                double k = grow * Math.min(1.0, Math.max(0.5, h0));
                yield new Reach(Math.max(Math.max(w0 * grow / 2, CLOUD_OUT * k), DynamaxFx.burstOut(h0 * grow)),
                        Math.max(h0 * grow + CLOUD_UP * k, DynamaxFx.burstUp(h0 * grow)), DynamaxFx.EMERGE + DynamaxShow.SETTLED);
            }
            default -> {
                String it = item == null ? "" : item;
                if (it.endsWith("red_orb")) yield table(PRIMAL_GROUDON, size);
                if (it.endsWith("blue_orb")) yield table(PRIMAL_KYOGRE, size);
                if (it.endsWith("zygarde_cube")) yield table(ZYGARDE, size);
                if (it.endsWith("ultranecrozium_z")) yield new Reach(w0 / 2 + 1.0, h0 + 1.0, 1.0);
                yield table(ASH, size);
            }
        };
    }

    /** Mega Showdown's battle pause for the kind's effect (none for Dynamax: its growth doesn't pause the battle). */
    static double pause(int kind, String item) {
        // Terastallization is lengthened here (ArenaTransform.TERA_PAUSE, battleanim.mixin.ArenaPauseMixin)
        return kind == ArenaNet.MEGA ? PAUSE_MEGA : kind == ArenaNet.DYNAMAX ? GROWTH : kind == ArenaNet.TERA ? ArenaTransform.TERA_PAUSE : PAUSE_OTHER;
    }

    private static Reach table(double[][] rows, double size) {
        return new Reach(at(rows[0], size), at(rows[1], size), at(rows[2], size));
    }

    private static double at(double[] row, double size) {
        if (size <= SIZES[0]) return row[0];
        for (int i = 1; i < SIZES.length; i++)
            if (size <= SIZES[i]) return row[i - 1] + (row[i] - row[i - 1]) * (size - SIZES[i - 1]) / (SIZES[i] - SIZES[i - 1]);
        int n = SIZES.length - 1;
        double step = Math.max(0, (row[n] - row[n - 1]) / (SIZES[n] - SIZES[n - 1]));
        return row[n] + step * (size - SIZES[n]);
    }
}
