package dev.raiddenplus.compat;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.necro.raid.dens.common.blocks.block.RaidCrystalBlock;
import dev.raiddenplus.maps.DenIcons;
import dev.raiddenplus.megaden.MegaDens;
import dev.raiddenplus.megaden.MegaStones;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.HitResult;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class MegaDenSpot {
    private static final int PINK = 0xF484E2;
    private static final Set<GlobalPos> SEEN_MEGA_DENS = ConcurrentHashMap.newKeySet();
    private static final Map<String, ItemStack> STONES = new ConcurrentHashMap<>();
    private static boolean modelFailed;

    public static boolean draw(BlockEntity crystal, PoseStack pose, MultiBufferSource buffers, int light, float partialTick) {
        ClientLevel world = Minecraft.getInstance().level;
        if (modelFailed || world == null || crystal == null || !isMegaDen(world, crystal)) return false;
        String stone = MegaDens.getStone(crystal);
        boolean active = stone != null && crystal.getBlockState().getOptionalValue(RaidCrystalBlock.ACTIVE).orElse(false)
                && !SvRaidHudClient.isCleared(crystal.getBlockPos());
        modelFailed = !DenModel.draw("Mega", active, pose, buffers, light);
        if (active && !modelFailed) renderStone(stone, world, pose, buffers, partialTick);
        return !modelFailed;
    }

    private static void renderStone(String id, ClientLevel world, PoseStack pose, MultiBufferSource buffers, float partialTick) {
        ItemStack stone = STONES.computeIfAbsent(id, key -> MegaStones.deserialize(key, world.registryAccess()));
        if (stone.isEmpty()) return;
        pose.pushPose();
        pose.translate(0, 1 + 0.05f * Mth.sin(getCycleProgress(world, 80, partialTick) * Mth.TWO_PI), 0);
        pose.mulPose(Axis.YP.rotationDegrees(getCycleProgress(world, 160, partialTick) * 360));
        pose.scale(0.5f, 0.5f, 0.5f);
        Minecraft.getInstance().getItemRenderer().renderStatic(stone, ItemDisplayContext.NONE, LightTexture.FULL_BRIGHT,
                OverlayTexture.NO_OVERLAY, pose, buffers, world, 0);
        pose.popPose();
    }

    private static float getCycleProgress(ClientLevel world, int ticks, float partialTick) {
        return (Math.floorMod(world.getGameTime(), ticks) + partialTick) / ticks;
    }

    private static boolean isMegaDen(ClientLevel world, BlockEntity crystal) {
        BlockPos pos = crystal.getBlockPos();
        GlobalPos globalPos = GlobalPos.of(world.dimension(), pos.immutable());
        if (MegaDens.getStone(crystal) != null) {
            SEEN_MEGA_DENS.add(globalPos);
            return true;
        }
        if (crystal.getBlockState().getOptionalValue(RaidCrystalBlock.ACTIVE).orElse(false) || StandardDens.isStandard(crystal)) {
            SEEN_MEGA_DENS.remove(globalPos);
            return false;
        }
        Boolean mega = DenIcons.isInactiveMegaDen(world.dimension().location(), pos);
        if (mega != null) return mega;
        return SEEN_MEGA_DENS.contains(globalPos);
    }

    public static void clear() {
        SEEN_MEGA_DENS.clear();
        STONES.clear();
        modelFailed = false;
    }

    public static HitResult pick(Entity camera, float partialTick, double range, HitResult currentHit) {
        ClientLevel world = Minecraft.getInstance().level;
        return MaxDenSpot.pickDen(SEEN_MEGA_DENS, MegaDens.SHAPE, pos -> MegaDens.getStone(world.getBlockEntity(pos)) != null, camera,
                partialTick, range, currentHit);
    }

    static int getBeamColour(BlockEntity crystal, int colour) {
        if (MegaDens.getStone(crystal) != null) return PINK;
        return colour;
    }
}
