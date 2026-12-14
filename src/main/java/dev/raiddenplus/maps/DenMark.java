package dev.raiddenplus.maps;

import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Marking a raid den: a click on a den's icon on the world map marks it, another click unmarks it. A marked den's icon pulses on the
 * world map and is bigger on the minimap, and like a tracked objective it gets a marker in the world with its distance
 * (DenHudMarker), drawn with the den's own icon. It is the one thing tracked (maps.DenTracking, keyed by KEY plus dimension
 * and position, kept per world or server), so marking a den untracks an objective and tracking an objective unmarks the den.
 * Beating the den unmarks it (changed), and so does coming within NEAR blocks of it (tick). Client only.
 */
public final class DenMark {
    private static final String KEY = "den|";
    private static final double NEAR = 8;
    /** Flat blocks the player must have been from the marked den before coming within NEAR unmarks it, so a den marked while
     *  standing at it isn't unmarked straight away; armed is the mark that has been that far. */
    private static final double AWAY = NEAR + 4;
    private static String armed;
    /** The chevron beside the in-world marker when it is held at the screen edge, also drawn when no den is marked. */
    public static final ResourceLocation ARROW = RaidDenPlus.id("textures/map/den_mark_arrow.png");

    private DenMark() {}

    private static String key(MapDens.Den den) {
        return KEY + den.dimension() + "|" + den.pos().getX() + "|" + den.pos().getY() + "|" + den.pos().getZ();
    }

    public static boolean marked(MapDens.Den den) {
        return DenTracking.tracked(key(den));
    }

    /** A click on its icon. */
    public static void toggle(MapDens.Den den) {
        boolean now = DenTracking.toggle(key(den));
        armed = null;
        RaidDenPlus.LOGGER.debug("Raid den at {} {}", den.pos().toShortString(), now ? "marked" : "unmarked");
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null) {
            minecraft.player.displayClientMessage(Component.translatable(now ? "map_dens.raid_den_plus.tracking" : "map_dens.raid_den_plus.untracked"), true);
        }
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1f));
    }

    /** The marked den, one this player has found here, or null. */
    public static MapDens.Den den() {
        String now = DenTracking.now();
        if (now == null || !now.startsWith(KEY)) return null;
        for (MapDens.Den den : DenIcons.dens()) if (now.equals(key(den))) return den;
        return null;
    }

    /** The marked den's own icon, its outline gold. */
    public static ResourceLocation icon() {
        MapDens.Den den = den();
        return den == null ? ARROW : DenIcons.marked(den);
    }

    /** Whether the marked den is in this dimension. */
    public static boolean in(ResourceKey<Level> shown) {
        MapDens.Den den = den();
        return den != null && den.in(shown);
    }

    /** Every client tick: a marked den reached is unmarked. */
    static void tick(Minecraft minecraft) {
        String now = DenTracking.now();
        if (now == null || !now.startsWith(KEY) || minecraft.level == null || minecraft.player == null) return;
        MapDens.Den den = den();
        if (den == null || !den.in(minecraft.level.dimension())) return;
        double d = minecraft.player.distanceToSqr(Vec3.atCenterOf(den.pos()));
        if (d > AWAY * AWAY) armed = now;
        if (d > NEAR * NEAR || !now.equals(armed)) return;
        armed = null;
        DenTracking.toggle(now);
        RaidDenPlus.LOGGER.debug("Raid den at {} reached: unmarked", den.pos().toShortString());
    }

    /** The server's dens came again: a marked one this player has just beaten is unmarked. */
    static void changed(List<MapDens.Den> from, List<MapDens.Den> to) {
        String now = DenTracking.now();
        if (now == null || !now.startsWith(KEY)) return;
        BlockPos was = null;
        for (MapDens.Den den : from) if (den.active() && now.equals(key(den))) was = den.pos();
        if (was == null) return;
        for (MapDens.Den den : to) if (!den.active() && now.equals(key(den))) {
            DenTracking.toggle(now);
            RaidDenPlus.LOGGER.debug("Raid den at {} beaten: unmarked", was.toShortString());
            return;
        }
    }
}
