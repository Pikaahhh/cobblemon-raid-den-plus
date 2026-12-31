package dev.raiddenplus.compat;

import com.mojang.blaze3d.vertex.PoseStack;
import com.necro.raid.dens.common.blocks.block.RaidCrystalBlock;
import dev.raiddenplus.maps.DenIcons;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

public final class MaxDenSpot {
    private static final int BEAM_RED = 0xFF6E67;
    private static final Set<GlobalPos> KNOWN_DENS = ConcurrentHashMap.newKeySet();
    private static boolean drawFailed;
    private static BlockEntity beamCrystal;

    public static boolean draw(BlockEntity crystal, PoseStack pose, MultiBufferSource buffers, int light) {
        ClientLevel level = Minecraft.getInstance().level;
        if (drawFailed || level == null || crystal == null) return false;

        BlockPos pos = crystal.getBlockPos();
        GlobalPos denPos = GlobalPos.of(level.dimension(), pos.immutable());
        if (StandardDens.isStandard(crystal)) {
            KNOWN_DENS.remove(denPos);
            return false;
        }
        BlockState state = level.getBlockState(pos);
        if (MaxDenShape.isMaxCrystal(state)) KNOWN_DENS.add(denPos);
        boolean isActive = state.getOptionalValue(RaidCrystalBlock.ACTIVE).orElse(false);
        Boolean isMax;
        if (isActive) isMax = Boolean.valueOf(MaxDenShape.isMaxCrystal(state));
        else isMax = DenIcons.isInactiveMaxDen(level.dimension().location(), pos);
        if (!(isMax != null ? isMax : KNOWN_DENS.contains(denPos))) return false;
        drawFailed = !DenModel.draw("Max", isActive && !SvRaidHudClient.isCleared(pos), pose, buffers, light);
        return !drawFailed;
    }

    public static void clear() {
        KNOWN_DENS.clear();
        drawFailed = false;
    }

    public static HitResult pickDen(Entity camera, float partial, double range, HitResult previousHit) {
        ClientLevel level = Minecraft.getInstance().level;
        return pickDen(KNOWN_DENS, MaxDenShape.SHAPE, pos -> MaxDenShape.isMaxCrystal(level.getBlockState(pos))
                && !StandardDens.isStandard(level.getBlockEntity(pos)), camera, partial, range, previousHit);
    }

    // The game only checks the blocks your crosshair goes through and misses any parts that stick out
    static HitResult pickDen(Set<GlobalPos> dens, VoxelShape shape, Predicate<BlockPos> isDen, Entity camera, float partial, double range,
            HitResult previousHit) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || dens.isEmpty()) return previousHit;

        Vec3 eyePos = camera.getEyePosition(partial);
        Vec3 reachEnd = eyePos.add(camera.getViewVector(partial).scale(range));
        double nearestDistance;
        if (previousHit == null || previousHit.getType() == HitResult.Type.MISS) nearestDistance = Double.MAX_VALUE;
        else nearestDistance = previousHit.getLocation().distanceToSqr(eyePos);
        HitResult nearestHit = previousHit;
        for (GlobalPos den : dens) {
            BlockPos pos = den.pos();
            if (!den.dimension().equals(level.dimension()) || pos.distToCenterSqr(eyePos) > (range + 2) * (range + 2) || !isDen.test(pos)) {
                continue;
            }
            BlockHitResult hit = shape.clip(eyePos, reachEnd, pos);
            if (hit != null && hit.getLocation().distanceToSqr(eyePos) < nearestDistance) {
                nearestDistance = hit.getLocation().distanceToSqr(eyePos);
                nearestHit = hit;
            }
        }
        return nearestHit;
    }

    public static void setBeamCrystal(BlockEntity crystal) { beamCrystal = crystal; }

    public static int getBeamColour(int colour) {
        BlockEntity crystal = beamCrystal;
        if (crystal == null) return colour;
        if (MaxDenShape.isMaxCrystal(crystal.getBlockState()) && !StandardDens.isStandard(crystal)) return BEAM_RED;
        return MegaDenSpot.getBeamColour(crystal, colour);
    }
}
