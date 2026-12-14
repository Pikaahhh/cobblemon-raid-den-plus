package dev.raiddenplus.look;

import dev.raiddenplus.RaidDenPlus;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * One lens for every cutscene. Each scripted camera draws at its own vertical degrees, whatever the player's FOV setting, FOV Effects
 * slider or dynamic FOV (sprinting, flying, Speed and Slowness).
 *
 * <p>Scenes register a Lens from their client register(), and CutsceneFovMixin calls apply once a frame on the value from
 * GameRenderer.getFov. The first registered lens that is on (lowest order) wins; with none on, the player's own FOV is used unchanged.
 * The game value apply passes to every lens is the player's own lens, for a scene that eases out of or back into their view.
 */
public final class CutsceneFov {
    /** The narrowest and widest any cutscene lens is drawn (degrees). */
    public static final double MIN = 5, MAX = 110;
    /** What a lens gives when its scene isn't on. */
    public static final double OFF = Double.NaN;
    /** The order scenes register at, minus a little to go first. One scene is on at a time, so it only matters if two ever overlap. */
    public static final int ORDER_OTHER = 1000;

    /** A scene's lens now in degrees, or OFF. game is the lens the game would draw with this frame (the player's FOV with its effects,
     *  or another mod's lens), for a scene that eases out of or back into the player's own view. */
    @FunctionalInterface
    public interface Lens {
        double fov(double game);
    }

    private record Entry(String name, int order, Lens lens) {
    }

    private static final List<Entry> LENSES = new ArrayList<>();
    private static volatile List<Entry> snapshot = List.of();
    /** Lenses that have thrown, so each is logged once. */
    private static final Set<String> FAILED = ConcurrentHashMap.newKeySet();

    private CutsceneFov() {
    }

    /** Adds a scene's lens, once, from its client register(). A second lens under the same name replaces the first. */
    public static synchronized void register(String name, int order, Lens lens) {
        LENSES.removeIf(e -> e.name.equals(name));
        LENSES.add(new Entry(name, order, lens));
        LENSES.sort((a, b) -> Integer.compare(a.order, b.order));
        snapshot = List.copyOf(LENSES);
    }

    /** The lens to draw with: the first scene lens that is on, else game unchanged (CutsceneFovMixin). A lens that throws counts as
     *  off. */
    public static double apply(double game) {
        for (Entry e : snapshot) {
            double fov;
            try {
                fov = e.lens.fov(game);
            } catch (RuntimeException ex) {
                if (FAILED.add(e.name)) RaidDenPlus.LOGGER.warn("Cutscene lens {} failed, treating it as off", e.name, ex);
                continue;
            }
            if (on(fov)) return clamp(fov);
        }
        return game;
    }

    private static boolean on(double fov) {
        return !Double.isNaN(fov) && fov > 0;
    }

    private static double clamp(double fov) {
        return Math.max(MIN, Math.min(MAX, fov));
    }
}
