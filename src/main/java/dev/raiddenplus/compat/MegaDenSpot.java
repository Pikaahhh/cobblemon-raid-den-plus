package dev.raiddenplus.compat;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.maps.DenIcons;
import dev.raiddenplus.megaden.MegaDens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Draws a Mega den's crystal as four crystal petals out of broken rock and its boss's Mega Stone turning over it, and its beam pink. */
public final class MegaDenSpot {
    private static final int PINK = 0xF484E2;
    private static final int TURN = 160;
    private static final int BOB = 80;
    private static final float STONE_Y = 16f / 16;
    private static final float STONE_SIZE = 0.5f;
    private static final float BOB_BY = 0.05f;
    private static final Set<GlobalPos> SEEN = ConcurrentHashMap.newKeySet();
    private static final Map<String, ItemStack> STONES = new ConcurrentHashMap<>();
    private static final DenModel[] MODELS = new DenModel[2];
    private static boolean failed;

    private MegaDenSpot() {
    }

    public static boolean draw(BlockEntity crystal, PoseStack pose, MultiBufferSource buffers, int light, float partial) {
        ClientLevel world = Minecraft.getInstance().level;
        if (failed || world == null || crystal == null || !is(world, crystal)) return false;
        String stone = MegaDens.stone(crystal);
        boolean lit = stone != null && MaxRaids.value(crystal.getBlockState(), "is_active").equals("true")
                && !SvRaidHudClient.cleared(crystal.getBlockPos());
        try {
            DenModel model = MODELS[lit ? 0 : 1] = DenModel.of(MODELS[lit ? 0 : 1],
                    RaidDenPlus.id("max_raid/den_model/" + (lit ? "mega_den" : "mega_den_off") + ".json"));
            pose.pushPose();
            pose.translate(-0.5f, 0, -0.5f);
            model.draw(pose, buffers.getBuffer(Sheets.cutoutBlockSheet()), light);
            pose.popPose();
        } catch (RuntimeException e) {
            failed = true;
            RaidDenPlus.LOGGER.warn("Couldn't draw the Mega den model; falling back to the crystal", e);
            return false;
        }
        if (lit) stone(stone, world, pose, buffers, partial);
        return true;
    }

    private static void stone(String id, ClientLevel world, PoseStack pose, MultiBufferSource buffers, float partial) {
        ItemStack stone = STONES.computeIfAbsent(id, MegaDenSpot::item);
        if (stone.isEmpty()) return;
        float turn = (Math.floorMod(world.getGameTime(), TURN) + partial) / TURN;
        float bob = (Math.floorMod(world.getGameTime(), BOB) + partial) / BOB;
        pose.pushPose();
        pose.translate(0, STONE_Y + BOB_BY * Mth.sin(bob * Mth.TWO_PI), 0);
        pose.mulPose(Axis.YP.rotationDegrees(turn * 360));
        pose.scale(STONE_SIZE, STONE_SIZE, STONE_SIZE);
        Minecraft.getInstance()
                .getItemRenderer()
                .renderStatic(stone, ItemDisplayContext.NONE, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, pose, buffers, world, 0);
        pose.popPose();
    }

    private static ItemStack item(String id) {
        ResourceLocation key = ResourceLocation.tryParse(id);
        return key == null ? ItemStack.EMPTY : BuiltInRegistries.ITEM.getOptional(key).map(ItemStack::new).orElse(ItemStack.EMPTY);
    }

    private static boolean is(ClientLevel world, BlockEntity crystal) {
        BlockPos at = crystal.getBlockPos();
        GlobalPos place = GlobalPos.of(world.dimension(), at.immutable());
        if (MegaDens.stone(crystal) != null) {
            SEEN.add(place);
            return true;
        }
        if (MaxRaids.value(crystal.getBlockState(), "is_active").equals("true") || StandardDens.is(crystal)) {
            SEEN.remove(place);
            return false;
        }
        Boolean said = DenIcons.megaOut(world.dimension().location(), at);
        return said != null ? said : SEEN.contains(place);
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
        for (GlobalPos place : SEEN) {
            BlockPos pos = place.pos();
            if (!place.dimension().equals(world.dimension()) || pos.distToCenterSqr(eye) > (range + 2) * (range + 2)) continue;
            BlockEntity crystal = world.getBlockEntity(pos);
            if (crystal == null || MegaDens.stone(crystal) == null) continue;
            BlockHitResult hit = MegaDens.SHAPE.clip(eye, end, pos);
            if (hit != null && hit.getLocation().distanceToSqr(eye) < best) {
                best = hit.getLocation().distanceToSqr(eye);
                out = hit;
            }
        }
        return out;
    }

    static int beam(BlockEntity crystal, int colour) {
        return MegaDens.stone(crystal) != null ? PINK : colour;
    }
}
