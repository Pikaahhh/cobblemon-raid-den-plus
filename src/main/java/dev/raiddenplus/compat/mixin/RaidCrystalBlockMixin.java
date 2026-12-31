package dev.raiddenplus.compat.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.necro.raid.dens.common.blocks.block.RaidCrystalBlock;
import com.necro.raid.dens.common.blocks.entity.RaidCrystalBlockEntity;
import com.necro.raid.dens.common.raids.RaidSession;
import com.necro.raid.dens.common.raids.helpers.RaidHelper;
import dev.raiddenplus.compat.*;
import dev.raiddenplus.maps.DenRecords;
import dev.raiddenplus.megaden.MegaDens;
import dev.raiddenplus.megaden.RedDistortions;
import dev.raiddenplus.megafight.MegaRaids;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = RaidCrystalBlock.class, remap = false)
public abstract class RaidCrystalBlockMixin {
    @Inject(method = "startRaid", at = @At("HEAD"))
    private void raid_den_plus$typeOn(Player player, RaidCrystalBlockEntity crystal, CallbackInfoReturnable<Boolean> info) {
        // Makes the boss count as the crystal's type while the raid starts, typeOff stops it again
        SvRaidTypes.setFromCrystal(crystal);
    }

    @Inject(method = "startRaid", at = @At("RETURN"))
    private void raid_den_plus$typeOff(CallbackInfoReturnable<Boolean> info) { SvRaidTypes.setTera(null); }

    @Inject(method = {"getShape", "method_9530"}, at = @At("HEAD"), cancellable = true, remap = false)
    private void raid_den_plus$maxDenShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context,
            CallbackInfoReturnable<VoxelShape> info) {
        RedDistortions.Distortion distortion = RedDistortions.get(level.getBlockEntity(pos));
        if (distortion != null) info.setReturnValue(distortion.getShape());
        else if (raid_den_plus$isMaxCrystal(state, level, pos)) info.setReturnValue(MaxDenShape.SHAPE);
        else if (level.getBlockEntity(pos) instanceof MegaDens.Marked crystal && MegaDens.showsStone(crystal)) {
            info.setReturnValue(MegaDens.SHAPE);
        }
    }

    @Inject(method = {"getCollisionShape", "method_9549"}, at = @At("HEAD"), cancellable = true, remap = false)
    private void raid_den_plus$maxDenCollision(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context,
            CallbackInfoReturnable<VoxelShape> info) {
        if (RedDistortions.get(level.getBlockEntity(pos)) != null) info.setReturnValue(Shapes.empty());
        else if (raid_den_plus$isMaxCrystal(state, level, pos)) info.setReturnValue(MaxDenShape.SHAPE);
    }

    @Inject(method = {"onRemove", "method_9536"}, at = @At("HEAD"), remap = false)
    private void raid_den_plus$forgetKind(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved,
            CallbackInfo info) {
        if (!(level instanceof ServerLevel serverLevel) || state.is(newState.getBlock())) return;
        DenRecords.get(serverLevel).setPlacedKind(pos, null);
    }

    @Unique
    private static boolean raid_den_plus$isMaxCrystal(BlockState state, BlockGetter level, BlockPos pos) {
        if (!MaxDenShape.isMaxCrystal(state)) return false;
        BlockEntity crystal = level.getBlockEntity(pos);
        return crystal == null || !StandardDens.isStandard(crystal);
    }

    @Inject(method = "startRaid", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$openLobby(Player player, RaidCrystalBlockEntity crystal, CallbackInfoReturnable<Boolean> info) {
        Boolean lobbyResult = SvRaidLobby.onCrystalClicked(player, crystal);
        if (lobbyResult == null) return;
        SvRaidTypes.setTera(null);
        info.setReturnValue(lobbyResult);
    }

    // Opening the lobby counts as a failed click. Without this the block in your hand gets placed
    @ModifyReturnValue(method = {"useWithoutItem", "method_55766"}, at = @At("RETURN"), remap = false)
    private InteractionResult raid_den_plus$noPlacing(InteractionResult result) {
        return result == InteractionResult.FAIL ? InteractionResult.CONSUME : result;
    }

    @Inject(method = "requestJoinRaid", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$noLateJoin(Player player, RaidCrystalBlockEntity crystal, ItemStack key,
            CallbackInfoReturnable<Boolean> info) {
        RaidSession raid = RaidHelper.ACTIVE_RAIDS.get(crystal.getUuid());
        if (StandardDens.isStandard(crystal) || raid != null && !SvRaidAccess.isInOurDen(raid) && !MegaRaids.isMegaRaid(raid)) {
            if (player instanceof ServerPlayer raider && LevelCap.keepsOut(raider)) info.setReturnValue(false);
            return;
        }
        player.displayClientMessage(Component.translatable("raid_den_plus.raid.in_progress"), true);
        info.setReturnValue(false);
    }
}
