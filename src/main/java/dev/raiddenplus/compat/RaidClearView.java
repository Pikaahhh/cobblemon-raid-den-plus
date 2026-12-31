package dev.raiddenplus.compat;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.helper.HelperNpc;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.*;

public final class RaidClearView {
    private static final double NEAR_DISTANCE = 4.5;
    private static final double GIANT_NEAR_DISTANCE = 1;
    private static final double GIANT_HEIGHT = 4;
    private static final double MIN_SCREEN_SHARE = 0.3;
    private static final double BLOCKING_SCREEN_SHARE = 0.5;
    private static final double DRAWN_WIDTH_SCALE = 1.6;
    private static final long HIDE_NANOS = 1_000_000_000L;

    record Spot(Vec3 eye, Vec3 direction, double lens, boolean checksCover) {}

    private static final Map<Integer, Long> HIDDEN_UNTIL = new HashMap<>();
    private static boolean hiding;

    public static void startFrame() { hiding = false; }
    static void showEveryone() { HIDDEN_UNTIL.clear(); }
    static void keepHiding() { hiding = true; }
    static boolean isHidden(Entity entity) { return hiding && HIDDEN_UNTIL.containsKey(entity.getId()); }

    // Anything in the way stays hidden for the whole shot or it'd pop in and out
    static void hideBlockers(Minecraft mc, List<Spot> spots, boolean wholeShot, Vec3 bossFeet, double bossHeight, @Nullable Entity boss,
            @Nullable Entity ownPokemon) {
        hiding = true;
        long now = System.nanoTime();
        HIDDEN_UNTIL.values().removeIf(until -> until < now);
        if (mc.level == null || spots.isEmpty()) return;
        for (Entity entity : mc.level.getEntities((Entity) null, new AABB(bossFeet, bossFeet).inflate(64, 40, 64),
                entity -> entity instanceof Player || entity instanceof HelperNpc || entity instanceof PokemonEntity)) {
            if (entity == boss || entity == ownPokemon || entity.isRemoved()
                    || HIDDEN_UNTIL.getOrDefault(entity.getId(), 0L) == Long.MAX_VALUE) {
                continue;
            }
            if (spots.stream().anyMatch(spot -> isInTheWay(spot, entity, bossFeet, bossHeight))) {
                HIDDEN_UNTIL.put(entity.getId(), wholeShot ? Long.MAX_VALUE : now + HIDE_NANOS);
            }
        }
    }

    private static boolean isInTheWay(Spot spot, Entity entity, Vec3 bossFeet, double bossHeight) {
        AABB box = RaidCamClient.getDrawnBox(entity);
        double height = RaidCamClient.getHeight(entity);
        double halfWidth = RaidCamClient.getWidth(entity) * 0.5;
        if (Math.sqrt(box.distanceToSqr(spot.eye)) < (height >= GIANT_HEIGHT ? GIANT_NEAR_DISTANCE : NEAR_DISTANCE)) return true;

        if (spot.checksCover) {
            double extraWidth = 0;
            if (entity instanceof PokemonEntity) extraWidth = box.getXsize() * (DRAWN_WIDTH_SCALE - 1) / 2;
            if (countBlockedLines(box.inflate(extraWidth, 0, extraWidth), spot.eye, bossFeet, bossHeight, 0.2, 0.5, 0.8) >= 2) return true;
        }
        if (height >= GIANT_HEIGHT) return false;
        Vec3 toEntity = box.getCenter().subtract(spot.eye);
        double tanHalfLens = Math.tan(Math.toRadians(spot.lens) / 2);
        double screenAmount = height / (2 * toEntity.length() * tanHalfLens);
        if (screenAmount < MIN_SCREEN_SHARE) return false;
        double aspect = Math.max(16 / 9.0, MaxCatchClient.getAspectRatio());
        double halfAngle = Math.atan(tanHalfLens * aspect) + Math.atan2(halfWidth, toEntity.length());
        if (screenAmount >= BLOCKING_SCREEN_SHARE
                && toEntity.normalize().dot(spot.direction) > Math.cos(Math.min(halfAngle, Math.PI / 2))) {
            return true;
        }
        return countBlockedLines(box.inflate(0.2), spot.eye, bossFeet, bossHeight, 0.15, 0.5, 0.85) > 0;
    }

    private static int countBlockedLines(AABB box, Vec3 eye, Vec3 bossFeet, double bossHeight, double... heightShares) {
        int blocked = 0;
        for (double heightShare : heightShares) if (box.clip(eye, bossFeet.add(0, bossHeight * heightShare, 0)).isPresent()) blocked++;
        return blocked;
    }
}
