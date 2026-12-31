package dev.raiddenplus.maps;

import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public final class DenMark {
    public static final ResourceLocation ARROW = RaidDenPlus.id("textures/map/den_mark_arrow.png");
    private static final double REACHED_DISTANCE = 8;
    private static final double AWAY_DISTANCE = REACHED_DISTANCE + 4;
    private static @Nullable String awayFromKey;

    private static String getKey(MapDens.Den den) {
        BlockPos pos = den.pos();
        return "den|" + den.dimension() + "|" + pos.getX() + "|" + pos.getY() + "|" + pos.getZ();
    }

    public static boolean isMarked(MapDens.Den den) { return DenTracking.isTracked(getKey(den)); }

    public static void toggle(MapDens.Den den) {
        boolean isMarked = DenTracking.toggle(getKey(den));
        awayFromKey = null;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null) {
            minecraft.player.displayClientMessage(Component.translatable("map_dens.raid_den_plus." + (isMarked ? "tracking" : "untracked")),
                    true);
        }
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1f));
    }

    public static @Nullable MapDens.Den getMarkedDen() {
        String markedKey = DenTracking.getTrackedDen();
        if (markedKey == null) return null;
        for (MapDens.Den den : DenIcons.getDens()) if (markedKey.equals(getKey(den))) return den;
        return null;
    }

    static void tick(Minecraft minecraft) {
        MapDens.Den den = getMarkedDen();
        if (den == null || minecraft.level == null || minecraft.player == null || !den.isIn(minecraft.level.dimension())) return;
        double distanceSqr = minecraft.player.distanceToSqr(Vec3.atCenterOf(den.pos()));
        if (distanceSqr > AWAY_DISTANCE * AWAY_DISTANCE) awayFromKey = getKey(den);
        if (distanceSqr > REACHED_DISTANCE * REACHED_DISTANCE || !getKey(den).equals(awayFromKey)) return;
        awayFromKey = null;
        DenTracking.toggle(getKey(den));
    }

    static void onDensChanged(List<MapDens.Den> oldDens, List<MapDens.Den> newDens) {
        String markedKey = DenTracking.getTrackedDen();
        if (oldDens.stream().anyMatch(den -> den.active() && getKey(den).equals(markedKey))
                && newDens.stream().anyMatch(den -> !den.active() && getKey(den).equals(markedKey))) {
            DenTracking.toggle(markedKey);
        }
    }
}
