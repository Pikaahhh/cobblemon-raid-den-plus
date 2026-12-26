package dev.raiddenplus.compat;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.maps.DenIcons;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Draws a Max den's crystal as the Max den model and colours its beam red. */
public final class MaxDenSpot {
    private static final Set<GlobalPos> SEEN = ConcurrentHashMap.newKeySet();
    private static final int RED = 0xFF6E67;
    private static final DenModel[] MODELS = new DenModel[2];
    private static boolean failed;
    private static BlockEntity beaming;

    private MaxDenSpot() {
    }

    public static boolean draw(BlockEntity crystalEntity, PoseStack pose, MultiBufferSource buffers, int light) {
        ClientLevel world = Minecraft.getInstance().level;
        if (failed || world == null || crystalEntity == null) return false;
        BlockPos at = crystalEntity.getBlockPos();
        GlobalPos seen = GlobalPos.of(world.dimension(), at.immutable());
        if (StandardDens.is(crystalEntity)) {
            SEEN.remove(seen);
            return false;
        }
        BlockState crystal = world.getBlockState(at);
        if (MaxRaids.isMax(crystal)) SEEN.add(seen);
        if (MaxRaids.value(crystal, "is_active").equals("true")) {
            if (!MaxRaids.isMax(crystal)) return false;
        } else {
            Boolean said = DenIcons.maxOut(world.dimension().location(), at);
            if (!(said != null ? said : MaxRaids.isMax(crystal) || SEEN.contains(seen))) return false;
        }
        try {
            boolean lit = MaxRaids.value(crystal, "is_active").equals("true") && !SvRaidHudClient.cleared(at);
            DenModel model = MODELS[lit ? 0 : 1] = DenModel.of(MODELS[lit ? 0 : 1],
                    RaidDenPlus.id("max_raid/den_model/" + (lit ? "max_den" : "max_den_off") + ".json"));
            pose.pushPose();
            pose.translate(-0.5f, 0, -0.5f);
            model.draw(pose, buffers.getBuffer(Sheets.cutoutBlockSheet()), light);
            pose.popPose();
            return true;
        } catch (RuntimeException e) {
            failed = true;
            RaidDenPlus.LOGGER.warn("Couldn't draw the Max den model; falling back to the crystal", e);
            return false;
        }
    }

    public static void clear() {
        SEEN.clear();
    }

    public static HitResult pick(Entity camera, float partial, double range, HitResult was) {
        ClientLevel world = Minecraft.getInstance().level;
        if (world == null || SEEN.isEmpty()) return was;
        Vec3 eye = camera.getEyePosition(partial);
        Vec3 end = eye.add(camera.getViewVector(partial).scale(range));
        double best = was == null || was.getType() == HitResult.Type.MISS ? Double.MAX_VALUE : was.getLocation().distanceToSqr(eye);
        HitResult out = was;
        double reach = (range + 2) * (range + 2);
        for (GlobalPos seen : SEEN) {
            BlockPos pos = seen.pos();
            if (!seen.dimension().equals(world.dimension()) || pos.distToCenterSqr(eye) > reach) continue;
            if (!MaxDenShape.isMax(world.getBlockState(pos)) || StandardDens.is(world.getBlockEntity(pos))) continue;
            BlockHitResult hit = MaxDenShape.SHAPE.clip(eye, end, pos);
            if (hit == null) continue;
            double d = hit.getLocation().distanceToSqr(eye);
            if (d < best) {
                best = d;
                out = hit;
            }
        }
        return out;
    }

    public static void beaming(BlockEntity crystal) {
        beaming = crystal;
    }

    public static int beam(int colour) {
        BlockEntity crystal = beaming;
        if (crystal == null) return colour;
        return MaxRaids.isMax(crystal.getBlockState()) && !StandardDens.is(crystal) ? RED : MegaDenSpot.beam(crystal, colour);
    }
}
