package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.blocks.block.RaidCrystalBlock;
import com.necro.raid.dens.common.blocks.entity.RaidCrystalBlockEntity;
import dev.raiddenplus.compat.SvRaidLobby;
import dev.raiddenplus.compat.SvRaidTypes;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Opens the Tera Raid lobby (SvRaidLobby) where Raid Dens would start a raid at a crystal. Raid Dens has already run its own checks
 * by then (crystal active, not cleared by this player, player not in a raid, den empty). The lobby later starts the raid through
 * this same method. The crystal's type context set by RaidStartTypeMixin is cleared when the start is held.
 */
@Mixin(value = RaidCrystalBlock.class, remap = false)
public abstract class RaidLobbyMixin {
    @Inject(method = "startRaid", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$lobby(Player player, RaidCrystalBlockEntity crystal, CallbackInfoReturnable<Boolean> info) {
        Boolean held = SvRaidLobby.clicked(player, crystal);
        if (held == null) return;
        SvRaidTypes.set(null);
        info.setReturnValue(held);
    }
}
