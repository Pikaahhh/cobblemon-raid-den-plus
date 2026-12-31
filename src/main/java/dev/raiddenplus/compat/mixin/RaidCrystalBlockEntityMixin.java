package dev.raiddenplus.compat.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.necro.raid.dens.common.blocks.entity.RaidCrystalBlockEntity;
import com.necro.raid.dens.common.data.dimension.RaidRegion;
import dev.raiddenplus.compat.*;
import dev.raiddenplus.maps.DenRecords;
import dev.raiddenplus.megaden.MegaDens;
import dev.raiddenplus.megaden.RedDistortions;
import dev.raiddenplus.megafight.MegaRaids;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.UUID;

@Mixin(value = RaidCrystalBlockEntity.class, remap = false)
public abstract class RaidCrystalBlockEntityMixin implements StandardDens.Marked, MegaDens.Marked, RedDistortions.Marked {
    @Unique private boolean raid_den_plus$standard;
    @Unique private String raid_den_plus$stone;
    @Unique private RedDistortions.Distortion raid_den_plus$distortion;
    @Shadow private ResourceLocation raidBoss;

    @Unique
    private RaidCrystalBlockEntity raid_den_plus$self() { return (RaidCrystalBlockEntity) (Object) this; }

    @Override public boolean raid_den_plus$standard() { return raid_den_plus$standard; }
    @Override public String raid_den_plus$stone() { return raid_den_plus$stone; }
    @Override public RedDistortions.Distortion raid_den_plus$distortion() { return raid_den_plus$distortion; }

    @Override
    public void raid_den_plus$setDistortion(RedDistortions.Distortion distortion) { raid_den_plus$distortion = distortion; }

    @Inject(method = {"getUpdateTag", "method_16887"}, at = @At("RETURN"))
    private void raid_den_plus$writeMarks(CallbackInfoReturnable<CompoundTag> info) {
        ResourceLocation boss = raid_den_plus$self().getRaidBossLocation();
        if (StandardDens.isStandard(boss)) info.getReturnValue().putBoolean(StandardDens.KEY, true);
        String stone = MegaDens.getStoneOf(boss);
        if (stone != null) info.getReturnValue().putString(MegaDens.STONE_KEY, stone);
        RedDistortions.write(raid_den_plus$distortion, info.getReturnValue());
    }

    @Inject(method = {"saveAdditional", "method_11007"}, at = @At("TAIL"))
    private void raid_den_plus$saveDistortion(CompoundTag tag, HolderLookup.Provider provider, CallbackInfo info) {
        RedDistortions.write(raid_den_plus$distortion, tag);
    }

    @Inject(method = {"loadAdditional", "method_11014"}, at = @At("TAIL"))
    private void raid_den_plus$readMarks(CompoundTag tag, HolderLookup.Provider provider, CallbackInfo info) {
        raid_den_plus$standard = tag.getBoolean(StandardDens.KEY);
        if (tag.contains(MegaDens.STONE_KEY)) raid_den_plus$stone = tag.getString(MegaDens.STONE_KEY);
        else raid_den_plus$stone = null;
        raid_den_plus$distortion = RedDistortions.read(tag);
    }

    @Inject(method = "spawnRaid", at = @At("RETURN"))
    private void raid_den_plus$onRaidStarted(UUID player, RaidRegion region, CallbackInfoReturnable<Boolean> info) {
        if (!info.getReturnValueZ()) return;
        RaidCrystalBlockEntity self = raid_den_plus$self();
        StandardDens.onRaidStarted(self, region);
        OtherDens.onRaidStarted(self, region);
        MegaRaids.onRaidStarted(self.getUuid(), region);
    }

    @Inject(method = "setRaidBoss", at = @At("TAIL"))
    private void raid_den_plus$rollType(CallbackInfo info) {
        SvRaidTypes.queueRoll(raid_den_plus$self());
        StandardDens.onBossSet(raid_den_plus$self());
    }

    @Inject(method = "generateRaid", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$useShownBoss(Level level, BlockPos pos, BlockState state, CallbackInfo info) {
        RaidCrystalBlockEntity self = raid_den_plus$self();
        if (level instanceof ServerLevel serverLevel) DenRecords.get(serverLevel).onReset(pos);
        if (RedDistortions.leaveWall(level, pos, self)
                || !StandardDens.isStandard(self) && SvRaidCycle.takeShownBoss(level, pos, self, state)) {
            info.cancel();
        } else {
            if (StandardDens.onBossGenerating(level, pos, self, state)) raidBoss = null;
            MegaDens.beforeBossPick(level, pos, self, state);
        }
    }

    @Inject(method = "generateRaid", at = @At("RETURN"))
    private void raid_den_plus$afterBossPick(CallbackInfo info) {
        StandardDens.stopPicking();
        MegaDens.afterBossPick();
    }

    @WrapOperation(method = "generateRaidBoss", at = @At(value = "INVOKE", remap = true, target = "Lnet/minecraft/world/level/Level;setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)Z"))
    private boolean raid_den_plus$setCrystalBlock(Level level, BlockPos pos, BlockState state, int flags, Operation<Boolean> original) {
        return original.call(level, pos, state, DenBlocks.getUpdateFlags(level, pos, flags));
    }

    @WrapOperation(method = "setRaidBoss", at = {
            @At(value = "INVOKE", target = "Lcom/necro/raid/dens/common/blocks/entity/RaidCrystalBlockEntity;setChanged()V"),
            @At(value = "INVOKE", target = "Lcom/necro/raid/dens/common/blocks/entity/RaidCrystalBlockEntity;method_5431()V")})
    private void raid_den_plus$markChanged(RaidCrystalBlockEntity self, Operation<Void> original) {
        // Dens near the edge of a chunk would wait for the next chunk to load otherwise
        DenBlocks.markChanged(self, () -> original.call(self));
    }

    // max_clears is counted for each player instead of everyone together
    @Inject(method = "isAtMaxClears", at = @At("RETURN"), cancellable = true)
    private void raid_den_plus$perPlayer(CallbackInfoReturnable<Boolean> info) {
        RaidCrystalBlockEntity crystal = raid_den_plus$self();
        if (info.getReturnValueZ() && crystal.getRaidBoss() != null && !StandardDens.isStandard(crystal)) info.setReturnValue(false);
    }
}
