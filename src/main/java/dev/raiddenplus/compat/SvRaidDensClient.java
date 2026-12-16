package dev.raiddenplus.compat;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.List;
import java.util.Map;

/**
 * Client side of the raid dens (SvRaidDens). Raid Dens puts every raid's region on a 2000-block grid at y 0 of its raid dimension,
 * so the player's den is at the nearest grid point C. The block at C + MARKER says which den it is: a Cobblemon gem block names the
 * Tera type, amethyst marks the Max den structure (type "stellar", {@link #max}), and anything else isn't one of this mod's dens. Inside
 * one, SvDenRenderer or MaxDenRenderer draws the walls, floor light, plinth skin, god ray, glints and dust round the den's origin
 * C + (0.5, 0, -14.5).
 */
public final class SvRaidDensClient {
    private static final String RAID_DIMENSION = "cobblemonraiddens:raid_dimension";
    private static final int SPACING = 2000, CHECK_EVERY = 20;
    private static final int[] MARKER = {0, -3, -15};
    private static final double ORIGIN_X = 0.5, ORIGIN_Z = -14.5;
    /** Raid Dens' RaidType colours for the motes, with Dark lightened so it shows. */
    private static final Map<String, Integer> COLOURS = Map.ofEntries(
        Map.entry("normal", 0xF9FFFE), Map.entry("fighting", 0xFF7A2B), Map.entry("flying", 0xADCEF1), Map.entry("poison", 0x8A4FC7),
        Map.entry("ground", 0xC08A30), Map.entry("rock", 0xB56C4D), Map.entry("bug", 0x7BB44E), Map.entry("ghost", 0x6A4ADF),
        Map.entry("steel", 0x829CA7), Map.entry("fire", 0xE0483B), Map.entry("water", 0x4973E0), Map.entry("grass", 0x3DD346),
        Map.entry("electric", 0xE8B706), Map.entry("psychic", 0xD03290), Map.entry("ice", 0x7EC8F0), Map.entry("dragon", 0x3060C0),
        Map.entry("dark", 0x6A5A8A), Map.entry("fairy", 0xE070B0));
    private static final List<String> WHEEL = List.of("fire", "electric", "bug", "grass", "ice", "water", "flying", "dragon", "poison",
        "psychic", "fairy", "fighting");

    private static BlockPos centre;              // the den the player is in, or null
    private static String type;                  // its Tera type; "stellar" in a Max den
    private static boolean max;                  // its marker is the Max den's
    private static int timer;

    public static void register() {
        SvDenRenderer.registerDev();
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> SvRaidDensClient.tick(Minecraft.getInstance()));
        RaidRender.init();
        // early, so the den's walls are drawn before the entities
        RaidRender.collect(true, context -> {
            BlockPos c = centre;
            String t = type;
            if (c == null || t == null) return;
            if (max()) MaxDenRenderer.submit(context, c.getX() + ORIGIN_X, c.getY(), c.getZ() + ORIGIN_Z);
            else SvDenRenderer.submit(context, c.getX() + ORIGIN_X, c.getY(), c.getZ() + ORIGIN_Z, t);
        });
    }

    private static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null || !mc.level.dimension().location().toString().equals(RAID_DIMENSION)) {
            centre = null;
            type = null;
            max = false;
            timer = 0;
            return;
        }
        if (timer-- <= 0) {
            timer = CHECK_EVERY;
            find(mc);
        }
    }

    /** Checks again which den the player is in, for the start of the raid intro, since the last check may predate the den loading. */
    static void now(Minecraft mc) {
        if (mc.level != null && mc.player != null && mc.level.dimension().location().toString().equals(RAID_DIMENSION)) find(mc);
    }

    private static void find(Minecraft mc) {
        double px = mc.player.getX(), pz = mc.player.getZ();
        BlockPos c = new BlockPos((int) Math.round(px / SPACING) * SPACING, 0, (int) Math.round(pz / SPACING) * SPACING);
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(mc.level.getBlockState(c.offset(MARKER[0], MARKER[1], MARKER[2])).getBlock());
        String path = id.getPath();
        max = id.getNamespace().equals("minecraft") && path.equals("amethyst_block");
        if (max) {
            centre = c;
            type = MaxRaids.STELLAR;
        } else if (id.getNamespace().equals("cobblemon") && path.endsWith("_gem_block")) {
            centre = c;
            type = path.substring(0, path.length() - "_gem_block".length());
        } else {
            centre = null;
            type = null;
        }
    }

    /** The boss's spot in the den the player is in (its raid_pois boss spot), or null. */
    public static Vec3 bossSpot() {
        BlockPos c = centre;
        return c == null ? null : new Vec3(c.getX() + ORIGIN_X, c.getY() + (max() ? 0.0 : 1.0), c.getZ() + ORIGIN_Z);
    }

    /** The Tera type of the den the player is in ("stellar" for Stellar), or null. */
    public static String type() {
        return type;
    }

    /** Whether the den the player is in is a Max den (MaxRaids): told by its marker, as the server's MaxRaids.isMaxDen does, not by
     *  the raid's type. */
    public static boolean max() {
        return max;
    }

    /** A lightened glitter colour for a den of that type; Stellar picks one at random from the type wheel. */
    public static int colour(String t, RandomSource random) {
        int c = t == null ? 0xF9FFFE : t.equals("stellar") ? COLOURS.get(WHEEL.get(random.nextInt(WHEEL.size()))) : COLOURS.getOrDefault(t, 0xF9FFFE);
        return lighten(c);
    }

    private static int lighten(int c) {
        int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
        return ((r + (255 - r) / 3) << 16) | ((g + (255 - g) / 3) << 8) | (b + (255 - b) / 3);
    }
}
