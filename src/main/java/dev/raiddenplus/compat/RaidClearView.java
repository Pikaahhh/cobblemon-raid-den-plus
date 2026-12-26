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

/** Keeps the battle camera's view of the boss clear in a raid, for this player only. */
public final class RaidClearView {
    static final double NEAR = 4.5;
    static final double NEAR_GIANT = 1;
    static final double GIANT = 4;
    static final double SHARE = 0.3;
    static final double MOST = 0.5;
    private static final double DRAWN = 1.6;
    private static final long LINGER = 1_000_000_000L;

    record Spot(Vec3 eye, Vec3 way, double lens, boolean covers) {
        Spot(Vec3 eye, Vec3 way, double lens) {
            this(eye, way, lens, false);
        }
    }

    private static final Map<Integer, Long> HIDDEN = new HashMap<>();
    private static boolean on;

    private RaidClearView() {
    }

    public static void frame() {
        on = false;
    }

    static void cut() {
        HIDDEN.clear();
    }

    static void stay() {
        on = true;
    }

    static boolean hides(Entity entity) {
        return on && !HIDDEN.isEmpty() && HIDDEN.containsKey(entity.getId());
    }

    static void look(Minecraft mc, List<Spot> spots, boolean whole, Vec3 bossFeet, double bossTop, @Nullable Entity boss,
            @Nullable Entity own) {
        on = true;
        long now = System.nanoTime();
        HIDDEN.values().removeIf(until -> until < now);
        if (mc.level == null || spots.isEmpty()) return;
        AABB about = new AABB(bossFeet, bossFeet).inflate(64, 40, 64);
        for (Entity e : mc.level.getEntities((Entity) null, about,
                e -> e instanceof Player || e instanceof HelperNpc || e instanceof PokemonEntity)) {
            if (e == boss || e == own || e.isRemoved() || HIDDEN.getOrDefault(e.getId(), 0L) == Long.MAX_VALUE) continue;
            String why = null;
            for (Spot s : spots) {
                if ((why = inTheWay(s, e, bossFeet, bossTop)) != null) break;
            }
            if (why == null) continue;
            if (HIDDEN.put(e.getId(), whole ? Long.MAX_VALUE : now + LINGER) == null) {
                RaidDenPlus.LOGGER.debug("Battle camera: {} not drawn in this shot ({})", e.getName().getString(), why);
            }
        }
    }

    private static @Nullable String inTheWay(Spot s, Entity e, Vec3 bossFeet, double bossTop) {
        double h = RaidCamClient.height(e);
        double w = RaidCamClient.width(e) * 0.5;
        Vec3 p = e.position();
        AABB box = new AABB(p.x - w, p.y, p.z - w, p.x + w, p.y + h, p.z + w);
        double far = Math.sqrt(box.distanceToSqr(s.eye));
        if (far < (h >= GIANT ? NEAR_GIANT : NEAR)) return "right by the camera";
        if (s.covers && covers(s, e, box, bossFeet, bossTop)) return "covering the boss";
        if (h >= GIANT) return null;
        Vec3 to = box.getCenter().subtract(s.eye);
        double share = h / (2 * to.length() * Math.tan(Math.toRadians(s.lens) / 2));
        if (share < SHARE) return null;
        double half = Math.atan(Math.tan(Math.toRadians(s.lens) / 2) * 16 / 9) + Math.atan2(w, to.length());
        if (share >= MOST && to.normalize().dot(s.way) > Math.cos(Math.min(half, Math.PI / 2))) return "filling the picture";
        for (double up : new double[]{0.15, 0.5, 0.85}) {
            if (box.inflate(0.2).clip(s.eye, bossFeet.add(0, bossTop * up, 0)).isPresent()) return "in front of the boss";
        }
        return null;
    }

    private static boolean covers(Spot s, Entity e, AABB box, Vec3 bossFeet, double bossTop) {
        double wide = e instanceof PokemonEntity ? box.getXsize() * (DRAWN - 1) / 2 : 0;
        AABB drawn = box.inflate(wide, 0, wide);
        int over = 0;
        for (double up : new double[]{0.2, 0.5, 0.8}) {
            if (drawn.clip(s.eye, bossFeet.add(0, bossTop * up, 0)).isPresent()) over++;
        }
        return over >= 2;
    }
}
