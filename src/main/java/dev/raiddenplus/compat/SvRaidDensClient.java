package dev.raiddenplus.compat;

import com.necro.raid.dens.common.util.RaidUtils;
import dev.raiddenplus.LeftWorld;
import dev.raiddenplus.dev.DevBuild;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

public final class SvRaidDensClient {
    private static final double ORIGIN_X = 0.5;
    private static final double ORIGIN_Z = -14.5;
    private static BlockPos centre;
    private static String denType;
    private static boolean isMax;
    private static int ticksUntilCheck;

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(StandardDens.InsideDenPacket.TYPE,
                (payload, context) -> StandardDens.setClientInside(payload.standard()));
        ClientPlayNetworking.registerGlobalReceiver(OtherDens.InsideDenPacket.TYPE, (payload, context) -> OtherDens.setCurrentDen(payload));
        LeftWorld.onLeave(() -> {
            StandardDens.setClientInside(false);
            OtherDens.setCurrentDen(OtherDens.InsideDenPacket.NONE);
        });

        SvDenRenderer.registerDev();
        if (DevBuild.isDevBuild()) ShaderPacksDev.register();
        ClientTickEvents.END_CLIENT_TICK.register(SvRaidDensClient::tick);
        RaidRender.init();
        RaidRender.addCollector(true, context -> {
            if (centre == null || denType == null || OtherDens.getCurrentDen() != null) return;
            if (isMax) MaxDenRenderer.submit(context, centre.getX() + ORIGIN_X, centre.getY(), centre.getZ() + ORIGIN_Z);
            else SvDenRenderer.submit(context, centre.getX() + ORIGIN_X, centre.getY(), centre.getZ() + ORIGIN_Z, denType);
        });
    }

    private static void tick(Minecraft mc) {
        if (!isInRaid(mc)) {
            centre = null;
            denType = null;
            isMax = false;
            ticksUntilCheck = 0;
        } else if (ticksUntilCheck-- <= 0) {
            ticksUntilCheck = 20;
            updateDen(mc);
        }
    }

    static void updateNow(Minecraft mc) { if (isInRaid(mc)) updateDen(mc); }

    private static boolean isInRaid(Minecraft mc) {
        return mc.level != null && mc.player != null
                && RaidUtils.isRaidDimension(mc.level);
    }

    private static void updateDen(Minecraft mc) {
        BlockPos denCentre = SvRaidDens.getDenCentre(mc.player.position());
        OtherDens.InsideDenPacket otherDen = OtherDens.getCurrentDen();
        String foundType;
        if (StandardDens.isInStandardDen(mc.player)) foundType = null;
        else if (otherDen != null) foundType = otherDen.kind();
        else foundType = SvRaidDens.readDenType(mc.level, denCentre);
        centre = foundType == null ? null : denCentre;
        denType = foundType;
        isMax = foundType != null && (otherDen != null ? foundType.equals(MaxRaids.STELLAR)
                : SvRaidDens.getMarker(mc.level, denCentre).is(Blocks.AMETHYST_BLOCK));
    }

    public static Vec3 getBossPos() {
        if (centre == null) return null;
        OtherDens.InsideDenPacket otherDen = OtherDens.getCurrentDen();
        if (otherDen != null) return new Vec3(otherDen.x(), otherDen.y(), otherDen.z());
        return new Vec3(centre.getX() + ORIGIN_X, centre.getY() + (isMax ? 0.0 : 1.0), centre.getZ() + ORIGIN_Z);
    }

    public static String getDenType() { return denType; }
    public static boolean isMax() { return isMax; }
}
