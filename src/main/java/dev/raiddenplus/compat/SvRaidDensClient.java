package dev.raiddenplus.compat;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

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

    private static BlockPos centre;              // the den the player is in, or null
    private static String type;                  // its Tera type; "stellar" in a Max den
    private static boolean max;                  // its marker is the Max den's
    private static int timer;

    public static void register() {
        SvDenRenderer.registerDev();
        ShaderPacksDev.register();
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> tick(Minecraft.getInstance()));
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
}
