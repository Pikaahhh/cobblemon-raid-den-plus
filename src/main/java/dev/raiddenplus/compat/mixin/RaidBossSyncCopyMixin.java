package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.data.raid.RaidBoss;
import com.necro.raid.dens.common.network.packets.RaidBossSyncPacket;
import dev.raiddenplus.RaidDenPlus;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.*;

// A boss can change while the packet is still being written
@Mixin(value = RaidBossSyncPacket.class, remap = false)
public abstract class RaidBossSyncCopyMixin {
    @Shadow @Final @Mutable private Collection<RaidBoss> registry;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void raid_den_plus$copyBosses(CallbackInfo info) {
        List<RaidBoss> copy = new ArrayList<>(this.registry);
        copy.removeIf(boss -> {
            try {
                if (boss.getDisplaySpeciesIdentifier() == null) boss.createDisplayAspects();
                return false;
            } catch (RuntimeException e) {
                // One broken boss would stop everyone joining
                RaidDenPlus.LOGGER.warn("Couldn't work out what the raid boss {} looks like, so it isn't sent to players", boss.getId(), e);
                return true;
            }
        });
        this.registry = copy;
    }
}
