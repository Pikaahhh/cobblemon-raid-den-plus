package dev.raiddenplus.megafight;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** How each Rogue Mega arena's floor is laid: which of its tiles lies at a block. */
public final class ArenaFloor {
    private ArenaFloor() {
    }

    public static final int ROOF_TILES = 9;

    public static int roof(int x, int z) {
        double sheet = hash(x, Math.floorDiv(z, 3));
        return (sheet < 0.4 ? 0 : sheet < 0.7 ? 1 : 2) * 3 + Math.floorMod(z, 3);
    }

    public static final int STREET_TILES = 11;
    private static final double[] STREET_RINGS = {8, 9.4, 10.9, 12.3, 13.8, 15.2, 19.2, 20.6, 22.2, 23.6, 25.2, 26.6};
    private static final int[] STREET_OF = {0, 6, 2, 8, 2, 6, 0, 6, 2, 8, 2, 6, 9};

    public static int street(int x, int z) {
        double far = Math.hypot(x + 0.5, z + 0.5);
        int k = 0;
        while (k < STREET_RINGS.length && far >= STREET_RINGS[k]) {
            k++;
        }
        int tile = STREET_OF[k];
        return tile == 2 ? 2 + Math.floorMod(x, 2) + 2 * Math.floorMod(z, 2) : tile == 8 ? 8 : tile + (hash(x, z) < 0.4 ? 1 : 0);
    }

    private record Ground(byte[][] map) {
        static Ground read(String floor) {
            try (InputStream in = ArenaFloor.class.getResourceAsStream("/data/raid_den_plus/mega_arena/" + floor + ".txt")) {
                if (in == null) throw new IOException("missing");
                String[] rows = new String(in.readAllBytes(), StandardCharsets.US_ASCII).trim().split("\\s+");
                byte[][] map = new byte[rows.length][];
                for (int z = 0; z < rows.length; z++) {
                    map[z] = new byte[rows[z].length()];
                    for (int x = 0; x < map[z].length; x++) {
                        map[z][x] = (byte) (rows[z].charAt(x) - '0');
                    }
                }
                return new Ground(map);
            } catch (IOException e) {
                throw new IllegalStateException("The Mega arena floor " + floor + " can't be read", e);
            }
        }

        private int corner(int x, int z) {
            int half = map.length / 2;
            return Math.abs(x) > half || Math.abs(z) > half ? map[0][0] : map[z + half][x + half];
        }

        int tile(int x, int z) {
            int a = corner(x, z);
            int b = corner(x + 1, z);
            int c = corner(x, z + 1);
            int d = corner(x + 1, z + 1);
            int low = Math.min(Math.min(a, b), Math.min(c, d));
            return low * 15 + (a > low ? 1 : 0) + (b > low ? 2 : 0) + (c > low ? 4 : 0) + (d > low ? 8 : 0);
        }
    }

    private static final int GROUND = 31;
    private static final Ground LAWN = Ground.read("lawn");
    private static final Ground SAND = Ground.read("sand");
    private static final Ground SEWER = Ground.read("sewer");

    private static final int PLAIN = 5;
    public static final int LAWN_TILES = (GROUND + PLAIN) * 4;
    public static final int SAND_TILES = (GROUND + PLAIN) * 4;
    public static final int SEWER_TILES = GROUND * 4;

    private static int ground(Ground map, boolean plain, int x, int z) {
        int tile = map.tile(x, z);
        if (plain && tile == 0) {
            double h = hash(x, z);
            tile = h < 0.22 ? 0 : h < 0.88 ? GROUND + (int) ((h - 0.22) / 0.66 * 3) : h < 0.96 ? GROUND + 3 : GROUND + 4;
        }
        return tile * 4 + Math.floorMod(x, 2) + 2 * Math.floorMod(z, 2);
    }

    private static final int ROCK = 12;
    public static final int ROCK_TILES = ROCK * ROCK;

    private static int rock(int x, int z) {
        return Math.floorMod(x, ROCK) + ROCK * Math.floorMod(z, ROCK);
    }

    public static final int RUINS_TILES = 204;
    private static final Ground RUINS = Ground.read("ruins");

    private static int ruinsAt(int x, int z) {
        int half = RUINS.map.length / 2;
        return Math.abs(x) > half || Math.abs(z) > half ? 0 : RUINS.map[z + half][x + half];
    }

    private static int ruins(int x, int z) {
        int here = ruinsAt(x, z);
        if ((here & 4) != 0) return 188 + Math.floorMod(x, 4) + 4 * Math.floorMod(z, 4);
        int pale = here & 1 | (ruinsAt(x + 1, z) & 1) << 1 | (ruinsAt(x, z + 1) & 1) << 2 | (ruinsAt(x + 1, z + 1) & 1) << 3;
        if (pale == 0) return (here & 2) * 32 + Math.floorMod(x, 8) + 8 * Math.floorMod(z, 8);
        return (pale == 15 ? 128 : 132 + (pale - 1) * 4) + Math.floorMod(x, 2) + 2 * Math.floorMod(z, 2);
    }

    public static int tile(String floor, int x, int z) {
        return switch (floor) {
            case "street", "core" -> street(x, z);
            case "lawn" -> ground(LAWN, true, x, z);
            case "sand" -> ground(SAND, true, x, z);
            case "sewer" -> ground(SEWER, false, x, z);
            case "sea", "lava", "hollow" -> rock(x, z);
            case "ruins" -> ruins(x, z);
            default -> roof(x, z);
        };
    }

    static double hash(int a, int b) {
        long h = (a * 0x9E3779B97F4A7C15L) ^ (b * 0xC2B2AE3D27D4EB4FL);
        h ^= h >>> 31;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 29;
        return (h >>> 11) * 0x1.0p-53;
    }
}
