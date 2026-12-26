package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.blocks.entity.RaidCrystalBlockEntity;
import com.necro.raid.dens.common.data.dimension.RaidRegion;
import dev.raiddenplus.compat.OtherDens;
import dev.raiddenplus.compat.StandardDens;
import dev.raiddenplus.megaden.MegaDens;
import dev.raiddenplus.megafight.MegaRaids;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.UUID;

/** Tells clients which crystals are standard dens', and a Mega den's Mega Stone, in the data each is sent with, and notes where such a
 * crystal's raid is held. */
@Mixin(value = RaidCrystalBlockEntity.class, remap = false)
public abstract class StandardCrystalMixin implements StandardDens.Marked, MegaDens.Marked {
    @Unique
    private boolean raid_den_plus$standard;
    @Unique
    private String raid_den_plus$stone;

    @Override
    public boolean raid_den_plus$standard() {
        return raid_den_plus$standard;
    }

    @Override
    public String raid_den_plus$stone() {
        return raid_den_plus$stone;
    }

    @Inject(method = {"getUpdateTag", "method_16887"}, at = @At("RETURN"))
    private void raid_den_plus$mark(HolderLookup.Provider provider, CallbackInfoReturnable<CompoundTag> info) {
        if (StandardDens.is(((RaidCrystalBlockEntity) (Object) this).getRaidBossLocation()))
            info.getReturnValue().putBoolean(StandardDens.KEY, true);
        String stone = MegaDens.stoneOf(((RaidCrystalBlockEntity) (Object) this).getRaidBossLocation());
        if (stone != null) info.getReturnValue().putString(MegaDens.STONE, stone);
    }

    @Inject(method = {"loadAdditional", "method_11014"}, at = @At("TAIL"))
    private void raid_den_plus$marked(CompoundTag tag, HolderLookup.Provider provider, CallbackInfo info) {
        raid_den_plus$standard = tag.getBoolean(StandardDens.KEY);
        raid_den_plus$stone = tag.contains(MegaDens.STONE) ? tag.getString(MegaDens.STONE) : null;
    }

    @Inject(method = "spawnRaid", at = @At("RETURN"))
    private void raid_den_plus$started(UUID player, RaidRegion region, CallbackInfoReturnable<Boolean> info) {
        if (!info.getReturnValueZ()) return;
        StandardDens.started((RaidCrystalBlockEntity) (Object) this, region);
        OtherDens.started((RaidCrystalBlockEntity) (Object) this, region);
        MegaRaids.started(((RaidCrystalBlockEntity) (Object) this).getUuid(), region);
    }
}
