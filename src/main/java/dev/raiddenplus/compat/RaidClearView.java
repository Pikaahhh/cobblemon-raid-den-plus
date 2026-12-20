package dev.raiddenplus.compat;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.helper.HelperNpc;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Keeps the battle camera's view of the boss clear in a raid, for this player only. A trainer or a raider's Pokémon isn't
 * drawn (mixin.RaidHideTrainersMixin) while it is too close to the camera or fills too much of the picture. This player's
 * own Pokémon and the boss are always drawn.
 * <p>MaxWaitCams passes a shot's whole path as it starts, so people are hidden from the cut and don't vanish mid-shot. In a
 * Tera raid, where the camera already avoids most people, whoever covers most of the boss is hidden as well (covers).
 */
public final class RaidClearView {
    /** How close a body may be to the camera, in blocks, and the same for a giant (GIANT tall or more). */
    static final double NEAR = 4.5, NEAR_GIANT = 1, GIANT = 4;
    /** Shares of the picture's height a body may fill: in front of the boss, and anywhere. */
    static final double SHARE = 0.3, MOST = 0.5;
    /** How much wider than its hitbox a Pokémon is drawn. */
    private static final double DRAWN = 1.6;
    /** How long someone stays hidden after they were last in the way, in nanoseconds. */
    private static final long LINGER = 1_000_000_000L;

    /** One point of a shot: the eye, its direction and its lens. covers also hides anyone who covers the boss. */
    record Spot(Vec3 eye, Vec3 way, double lens, boolean covers) {
        Spot(Vec3 eye, Vec3 way, double lens) {
            this(eye, way, lens, false);
        }
    }

    /** Entity ids, and when each is drawn again (nanoTime). */
    private static final Map<Integer, Long> HIDDEN = new HashMap<>();
    private static boolean on;

    private RaidClearView() {
    }

    /** Called each frame before the camera is placed. Everyone is drawn unless a resting shot has the camera. */
    public static void frame() {
        on = false;
    }

    /** Called when another shot or scene starts. */
    static void cut() {
        HIDDEN.clear();
    }

    /** Keeps the last resting shot's result while the camera stays where it is. */
    static void stay() {
        on = true;
    }

    static boolean hides(Entity entity) {
        return on && !HIDDEN.isEmpty() && HIDDEN.containsKey(entity.getId());
    }

    /**
     * Checks a resting shot. whole means spots is its full path, so anyone in the way of any part of it stays hidden until
     * the cut.
     */
    static void look(Minecraft mc, List<Spot> spots, boolean whole, Vec3 bossFeet, double bossTop, @Nullable Entity boss, @Nullable Entity own) {
        on = true;
        long now = System.nanoTime();
        HIDDEN.values().removeIf(until -> until < now);
        if (mc.level == null || spots.isEmpty()) return;
        AABB about = new AABB(bossFeet, bossFeet).inflate(64, 40, 64);
        for (Entity e : mc.level.getEntities((Entity) null, about, e -> e instanceof Player || e instanceof HelperNpc || e instanceof PokemonEntity)) {
            if (e == boss || e == own || e.isRemoved() || HIDDEN.getOrDefault(e.getId(), 0L) == Long.MAX_VALUE) continue;
            String why = null;
            for (Spot s : spots) if ((why = inTheWay(s, e, bossFeet, bossTop)) != null) break;
            if (why == null) continue;
            if (HIDDEN.put(e.getId(), whole ? Long.MAX_VALUE : now + LINGER) == null) {
                RaidDenPlus.LOGGER.debug("Battle camera: {} not drawn in this shot ({})", e.getName().getString(), why);
            }
        }
    }

    private static @Nullable String inTheWay(Spot s, Entity e, Vec3 bossFeet, double bossTop) {
        double h = RaidCamClient.height(e), w = RaidCamClient.width(e) * 0.5;
        Vec3 p = e.position();
        AABB box = new AABB(p.x - w, p.y, p.z - w, p.x + w, p.y + h, p.z + w);
        double far = Math.sqrt(box.distanceToSqr(s.eye));
        if (far < (h >= GIANT ? NEAR_GIANT : NEAR)) return "right by the camera";
        if (s.covers && covers(s, e, box, bossFeet, bossTop)) return "covering the boss";
        if (h >= GIANT) return null;
        Vec3 to = box.getCenter().subtract(s.eye);
        double share = h / (2 * to.length() * Math.tan(Math.toRadians(s.lens) / 2));
        if (share < SHARE) return null;
        // half the picture's width at 16:9, plus the body's own
        double half = Math.atan(Math.tan(Math.toRadians(s.lens) / 2) * 16 / 9) + Math.atan2(w, to.length());
        if (share >= MOST && to.normalize().dot(s.way) > Math.cos(Math.min(half, Math.PI / 2))) return "filling the picture";
        for (double up : new double[] {0.15, 0.5, 0.85}) {
            if (box.inflate(0.2).clip(s.eye, bossFeet.add(0, bossTop * up, 0)).isPresent()) return "in front of the boss";
        }
        return null;
    }

    /** Whether the entity is in front of the boss's middle, tested at three heights. */
    private static boolean covers(Spot s, Entity e, AABB box, Vec3 bossFeet, double bossTop) {
        double wide = e instanceof PokemonEntity ? box.getXsize() * (DRAWN - 1) / 2 : 0;
        AABB drawn = box.inflate(wide, 0, wide);
        int over = 0;
        for (double up : new double[] {0.2, 0.5, 0.8}) if (drawn.clip(s.eye, bossFeet.add(0, bossTop * up, 0)).isPresent()) over++;
        return over >= 2;
    }
}
