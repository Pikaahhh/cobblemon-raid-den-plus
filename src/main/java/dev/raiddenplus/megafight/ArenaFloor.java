package dev.raiddenplus.megafight;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

public final class ArenaFloor {
    public static final int ROOF_TILES = 9;
    public static final int STREET_TILES = 11;
    public static final int RUINS_TILES = 204;
    private static final int GROUND_TILES = 31;
    private static final int PLAIN_TILES = 5;
    private static final int ROCK_SIZE = 12;
    public static final int LAWN_TILES = (GROUND_TILES + PLAIN_TILES) * 4;
    public static final int SAND_TILES = LAWN_TILES;
    public static final int SEWER_TILES = GROUND_TILES * 4;
    public static final int ROCK_TILES = ROCK_SIZE * ROCK_SIZE;

    private static final double[] STREET_RINGS = {8, 9.4, 10.9, 12.3, 13.8, 15.2, 19.2, 20.6, 22.2, 23.6, 25.2, 26.6};
    private static final int[] STREET_RING_TILES = {0, 6, 2, 8, 2, 6, 0, 6, 2, 8, 2, 6, 9};
    private static final Ground LAWN = Ground.read("lawn");
    private static final Ground SAND = Ground.read("sand");
    private static final Ground SEWER = Ground.read("sewer");
    private static final Ground RUINS = Ground.read("ruins");

    private ArenaFloor() {}

    public static int getTile(String floor, int x, int z) {
        return switch (floor) {
            case "street", "core" -> getStreetTile(x, z);
            case "lawn" -> getGroundTile(LAWN, x, z);
            case "sand" -> getGroundTile(SAND, x, z);
            case "sewer" -> SEWER.getTile(x, z) * 4 + getPatternTile(x, z, 2);
            case "sea", "lava", "hollow" -> getPatternTile(x, z, ROCK_SIZE);
            case "ruins" -> getRuinsTile(x, z);
            default -> getRoofTile(x, z);
        };
    }

    private static int getPatternTile(int x, int z, int size) {
        return Math.floorMod(x, size) + size * Math.floorMod(z, size);
    }

    private static int getRoofTile(int x, int z) {
        double sheet = hash(x, Math.floorDiv(z, 3));
        int sheetRow = 2;
        if (sheet < 0.4) sheetRow = 0;
        else if (sheet < 0.7) sheetRow = 1;
        return sheetRow * 3 + Math.floorMod(z, 3);
    }

    private static int getStreetTile(int x, int z) {
        double distance = Math.hypot(x + 0.5, z + 0.5);
        int ring = 0;
        while (ring < STREET_RINGS.length && distance >= STREET_RINGS[ring]) ring++;
        int tile = STREET_RING_TILES[ring];
        if (tile == 2) return 2 + getPatternTile(x, z, 2);
        if (tile == 8) return 8;
        return tile + (hash(x, z) < 0.4 ? 1 : 0);
    }

    private static int getGroundTile(Ground ground, int x, int z) {
        int tile = ground.getTile(x, z);
        if (tile == 0) {
            double random = hash(x, z);
            if (random >= 0.96) tile = GROUND_TILES + 4;
            else if (random >= 0.88) tile = GROUND_TILES + 3;
            else if (random >= 0.22) tile = GROUND_TILES + (int) ((random - 0.22) / 0.66 * 3);
        }
        return tile * 4 + getPatternTile(x, z, 2);
    }

    private static int getRuinsTile(int x, int z) {
        int corner = RUINS.getCorner(x, z);
        if ((corner & 4) != 0) return 188 + getPatternTile(x, z, 4);
        int paleCorners = corner & 1 | (RUINS.getCorner(x + 1, z) & 1) << 1 | (RUINS.getCorner(x, z + 1) & 1) << 2 | (RUINS.getCorner(x + 1,
                z + 1) & 1) << 3;
        if (paleCorners == 0) return (corner & 2) * 32 + getPatternTile(x, z, 8);
        return (paleCorners == 15 ? 128 : 132 + (paleCorners - 1) * 4) + getPatternTile(x, z, 2);
    }

    // The floor's map from its txt file, with the kind of ground at each corner. Blocks with two kinds get a mixed tile
    private record Ground(String[] rows) {
        static Ground read(String floor) {
            try (InputStream stream = ArenaFloor.class.getResourceAsStream("/data/raid_den_plus/mega_arena/" + floor + ".txt")) {
                return new Ground(new String(stream.readAllBytes(), StandardCharsets.US_ASCII).trim().split("\\s+"));
            } catch (IOException e) {
                throw new IllegalStateException("The Mega arena floor " + floor + " can't be read", e);
            }
        }

        int getCorner(int x, int z) {
            int half = rows.length / 2;
            return (Math.abs(x) > half || Math.abs(z) > half ? rows[0].charAt(0) : rows[z + half].charAt(x + half)) - '0';
        }

        int getTile(int x, int z) {
            int a = getCorner(x, z);
            int b = getCorner(x + 1, z);
            int c = getCorner(x, z + 1);
            int d = getCorner(x + 1, z + 1);
            int lowest = Math.min(Math.min(a, b), Math.min(c, d));
            int tile = lowest * 15;
            if (a > lowest) tile += 1;
            if (b > lowest) tile += 2;
            if (c > lowest) tile += 4;
            if (d > lowest) tile += 8;
            return tile;
        }
    }

    static double hash(int a, int b) {
        long h = (a * 0x9E3779B97F4A7C15L) ^ (b * 0xC2B2AE3D27D4EB4FL);
        h ^= h >>> 31;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 29;
        return (h >>> 11) * 0x1.0p-53;
    }
}
