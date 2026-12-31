package dev.raiddenplus.megafight;

import java.util.ArrayList;
import java.util.List;

import static dev.raiddenplus.maxmove.MaxMoveFx.hash;

final class ObstacleShape {
    record Part(double x, double z, double halfX, double halfZ, double bottom, double top) {}

    static final double ICICLE_HEIGHT = 6;
    static final double ROCK_HEIGHT = 3;
    static final double WALL_HALF_THICKNESS = 0.5;
    private static final double MAX_BOX_HEIGHT = 3;
    private static final double PANE_WIDTH = 3.2;
    private static final double PANE_HEIGHT = 3.6;
    private static final Part[] BOULDER_BOXES = {new Part(0, 0, 1.15, 1.15, 0.35, 2.65), new Part(0, 0, 1.5, 0.82, 0.7, 2.3),
            new Part(0, 0, 0.82, 1.5, 0.66, 2.26), new Part(0, 0, 1.36, 1.2, 0.92, 2.02), new Part(0, 0, 1.2, 1.36, 0.96, 2.08),
            new Part(0.04, 0, 0.8, 0.86, 0, ROCK_HEIGHT - 0.06), new Part(0.02, 0.04, 1.02, 0.74, 0.14, 2.86),
            new Part(-0.02, 0, 0.7, 1.06, 0.18, 2.82), new Part(0.62, 0.52, 0.56, 0.6, 1.5, 2.72),
            new Part(-0.42, -0.3, 0.5, 0.44, 2.5, ROCK_HEIGHT)};
    private static final List<Part> BOULDER_COLLISION = List.of(new Part(0, 0, 1.5, 0.82, 0, 2.3), new Part(0, 0, 0.82, 1.5, 0, 2.3),
            new Part(0, 0, 1.26, 1.26, 0, 2.3), new Part(0, 0, 0.9, 0.9, 2.3, ROCK_HEIGHT));
    static final List<Part> ICICLE_COLLISION = List.of(new Part(0, 0, 1.5, 1.5, 0, 2), new Part(0, 0, 1.5, 0.5, 2, 4),
            new Part(0, 0, 0.5, 1.5, 2, 4), new Part(0, 0, 0.5, 0.5, 4, ICICLE_HEIGHT));
    static final List<Part> WHIRLPOOL_COLLISION = List.of(new Part(0, 0, 0.8, 0.45, 0, 3), new Part(0, 0, 0.45, 0.8, 0, 3));

    private ObstacleShape() {}

    static List<Part> createIcicle(int id) {
        List<Part> boxes = new ArrayList<>();
        addShaft(boxes, 0, 0, 0.42, ICICLE_HEIGHT - 0.95, 3);
        for (int spike = 0; spike < 5; spike++) {
            double angle = 2 * Math.PI * (spike + 0.5 * hash(id, spike)) / 5;
            addShaft(boxes, Math.cos(angle) * 0.52, Math.sin(angle) * 0.52, 0.36 + 0.06 * hash(id, spike + 10L),
                    3.1 + 1.3 * hash(id, spike + 20L), 2);
        }

        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                int cell = (x + 1) * 3 + z + 1;
                if (cell == 4) continue;
                boolean isCorner = x != 0 && z != 0;
                double halfWidth = (isCorner ? 0.36 : 0.44) + 0.06 * hash(id, cell + 40L);
                double extraHeight = hash(id, cell + 50L);
                double spikeX;
                if (x == 0) spikeX = 0.3 * (hash(id, cell + 30L) - 0.5);
                else spikeX = x * (1.5 - halfWidth);
                double spikeZ;
                if (z == 0) spikeZ = 0.3 * (hash(id, cell + 60L) - 0.5);
                else spikeZ = z * (1.5 - halfWidth);
                double height = isCorner ? 1.3 + 0.6 * extraHeight : 2.5 + extraHeight;
                int tipSteps = isCorner ? 1 : 2;
                addShaft(boxes, spikeX, spikeZ, halfWidth, height, tipSteps);
            }
        }
        boxes.add(new Part(0, 0, 1.22, 1.22, 0, 1.25));
        return boxes;
    }

    private static void addShaft(List<Part> boxes, double x, double z, double halfWidth, double height, int tipSteps) {
        for (double bottom = 0; bottom < height; bottom += MAX_BOX_HEIGHT) {
            boxes.add(new Part(x, z, halfWidth, halfWidth, bottom, Math.min(height, bottom + MAX_BOX_HEIGHT)));
        }
        for (int i = 1; i <= tipSteps; i++) {
            double stepHalfWidth = halfWidth * (1 - i / (tipSteps + 0.9));
            double stepHeight = 0.95 / tipSteps * (tipSteps == 1 ? 0.45 : 1);
            boxes.add(new Part(x, z, stepHalfWidth, stepHalfWidth, height + (i - 1) * stepHeight, height + i * stepHeight));
        }
    }

    static List<Part> createRock(int id) {
        List<Part> boxes = new ArrayList<>();
        for (Part box : BOULDER_BOXES) {
            for (int i = 0; i < (id & 3); i++) box = new Part(-box.z, box.x, box.halfZ, box.halfX, box.bottom, box.top);
            boxes.add(box);
        }
        return boxes;
    }

    static List<Part> getRockCollision() { return BOULDER_COLLISION; }
    static int getPaneColumns(double length) { return (int) Math.ceil(length / PANE_WIDTH) | 1; }

    static int getPaneRows(double height) {
        return Math.max(1, (int) Math.ceil(height / PANE_HEIGHT - 0.01));
    }
}
