package dev.raiddenplus.arena;

final class EffectSizes {
    record Reach(double sideways, double height) {}

    // How far out and how high each transformation's effects go, measured for Pokemon of these sizes
    private static final double[] MEASURED_SIZES = {0.5, 1, 2, 3};
    private static final double[][] MEGA = {{7.14, 7.14, 8.60, 10.29}, {6.60, 6.60, 9.81, 11.50}};
    private static final double[][] TERA = {{6.31, 6.31, 12.60, 18.90}, {6.10, 6.10, 12.40, 18.70}};
    private static final double[][] PRIMAL_GROUDON = {{11.38, 11.38, 11.49, 11.37}, {8.50, 8.50, 8.57, 8.57}};
    private static final double[][] PRIMAL_KYOGRE = {{12.36, 12.36, 12.49, 12.36}, {8.50, 8.50, 8.57, 8.57}};
    private static final double[][] ASH = {{2.50, 2.50, 3.33, 5.00}, {7.00, 7.00, 9.33, 14.00}};
    private static final double[][] ZYGARDE = {{6.68, 6.68, 13.36, 20.04}, {7.57, 7.57, 14.14, 20.71}};
    private static final double CLOUD_REACH = 34.6 / 16;
    private static final double CLOUD_HEIGHT = 31.5 / 16;

    static Reach getReach(int kind, String item, double height, double width) {
        double size = Math.max(height, width);
        if (kind == TransformPackets.MEGA) return lookUpReach(MEGA, size);
        if (kind == TransformPackets.TERA) return lookUpReach(TERA, size);
        if (kind == TransformPackets.DYNAMAX) {
            double growth = DynamaxShow.getGrowth();
            double cloudScale = growth * Math.clamp(height, 0.5, 1);
            return new Reach(Math.max(Math.max(width * growth / 2, CLOUD_REACH * cloudScale), DynamaxFx.getBurstWidth(height * growth)),
                    Math.max(height * growth + CLOUD_HEIGHT * cloudScale, DynamaxFx.getBurstHeight(height * growth)));
        }
        if (item.endsWith("ultranecrozium_z")) return new Reach(width / 2 + 1.0, height + 1.0);
        double[][] rows = ASH;
        if (item.endsWith("red_orb")) rows = PRIMAL_GROUDON;
        else if (item.endsWith("blue_orb")) rows = PRIMAL_KYOGRE;
        else if (item.endsWith("zygarde_cube")) rows = ZYGARDE;
        return lookUpReach(rows, size);
    }

    static Reach getQuickReach(double height, double width) {
        double size = Math.max(1, Math.max(height, width));
        return new Reach(1.7 * size, 1.5 + 1.3 * size);
    }

    static double getSeconds(int kind, String item) {
        if (kind == TransformPackets.MEGA) return 8.6;
        if (kind == TransformPackets.TERA) return 6.55;
        return item.endsWith("ultranecrozium_z") ? 1 : 4;
    }

    private static Reach lookUpReach(double[][] rows, double size) {
        return new Reach(interpolate(rows[0], size), interpolate(rows[1], size));
    }

    private static double interpolate(double[] row, double size) {
        if (size <= MEASURED_SIZES[0]) return row[0];
        int i = 1;
        while (i < 3 && size > MEASURED_SIZES[i]) i++;
        double slope = (row[i] - row[i - 1]) / (MEASURED_SIZES[i] - MEASURED_SIZES[i - 1]);
        if (size > MEASURED_SIZES[3]) return row[3] + Math.max(0, slope) * (size - MEASURED_SIZES[3]);
        return row[i - 1] + slope * (size - MEASURED_SIZES[i - 1]);
    }
}
