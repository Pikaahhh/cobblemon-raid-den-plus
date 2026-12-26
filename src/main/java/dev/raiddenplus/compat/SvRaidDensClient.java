package dev.raiddenplus.compat;

import dev.raiddenplus.Packets;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Client side of the raid dens. */
public final class SvRaidDensClient {
    private static final String RAID_DIMENSION = "cobblemonraiddens:raid_dimension";
    private static final int SPACING = 2000;
    private static final int CHECK_EVERY = 20;
    private static final int[] MARKER = {0, -3, -15};
    private static final double ORIGIN_X = 0.5;
    private static final double ORIGIN_Z = -14.5;

    private static BlockPos centre;
    private static String type;
    private static boolean max;
    private static int timer;

    public static void register() {
        Packets.onClient(StandardDens.Inside.TYPE, payload -> StandardDens.clientInside(payload.standard()));
        Packets.onClient(OtherDens.Inside.TYPE, payload -> OtherDens.told(payload));
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> {
            StandardDens.clientInside(false);
            OtherDens.told(OtherDens.Inside.NONE);
        });
        SvDenRenderer.registerDev();
        ShaderPacksDev.register();
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> tick(Minecraft.getInstance()));
        RaidRender.init();
        RaidRender.collect(true, context -> {
            BlockPos c = centre;
            String t = type;
            if (c == null || t == null || OtherDens.here() != null) return;
            if (max()) {
                MaxDenRenderer.submit(context, c.getX() + ORIGIN_X, c.getY(), c.getZ() + ORIGIN_Z);
            } else {
                SvDenRenderer.submit(context, c.getX() + ORIGIN_X, c.getY(), c.getZ() + ORIGIN_Z, t);
            }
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

    static void now(Minecraft mc) {
        if (mc.level != null && mc.player != null && mc.level.dimension().location().toString().equals(RAID_DIMENSION)) find(mc);
    }

    private static void find(Minecraft mc) {
        if (StandardDens.at(mc.player)) {
            centre = null;
            type = null;
            max = false;
            return;
        }
        double px = mc.player.getX();
        double pz = mc.player.getZ();
        BlockPos c = new BlockPos((int) Math.round(px / SPACING) * SPACING, 0, (int) Math.round(pz / SPACING) * SPACING);
        OtherDens.Inside other = OtherDens.here();
        if (other != null) {
            centre = c;
            type = other.kind();
            max = type.equals(MaxRaids.STELLAR);
            return;
        }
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

    public static Vec3 bossSpot() {
        BlockPos c = centre;
        OtherDens.Inside other = OtherDens.here();
        if (c != null && other != null) return new Vec3(other.x(), other.y(), other.z());
        return c == null ? null : new Vec3(c.getX() + ORIGIN_X, c.getY() + (max() ? 0.0 : 1.0), c.getZ() + ORIGIN_Z);
    }

    public static String type() {
        return type;
    }

    public static boolean max() {
        return max;
    }
}
