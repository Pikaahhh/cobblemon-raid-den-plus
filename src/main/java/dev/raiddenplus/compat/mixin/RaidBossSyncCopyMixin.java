package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.data.raid.RaidBoss;
import com.necro.raid.dens.common.network.packets.RaidBossSyncPacket;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Works around a race in Raid Dens' boss sync packet. The packet is built from RaidRegistry.getCache(), a live view of a cache that
 * loads and expires bosses on other threads, but it is written later on the network thread. A boss loaded or expired between
 * writing the count and the entries leaves the count wrong, and the joining client is kicked with "Failed to decode packet ...
 * raid_boss_sync". We copy the registry when the packet is made and build the display aspects there where we can (writeEntry
 * still builds any that fail). On the client the packet already holds a plain list with display species set, so nothing changes.
 */
@Mixin(value = RaidBossSyncPacket.class, remap = false)
public abstract class RaidBossSyncCopyMixin {
    @Shadow
    @Final
    @Mutable
    private Collection<RaidBoss> registry;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void raid_den_plus$copy(Collection<RaidBoss> live, CallbackInfo info) {
        List<RaidBoss> copy = new ArrayList<>(this.registry);
        for (RaidBoss boss : copy) {
            if (boss.getDisplaySpeciesIdentifier() != null) continue;
            try {
                boss.createDisplayAspects();
            } catch (RuntimeException ignored) {
                // writeEntry builds it instead
            }
        }
        this.registry = copy;
    }
}
