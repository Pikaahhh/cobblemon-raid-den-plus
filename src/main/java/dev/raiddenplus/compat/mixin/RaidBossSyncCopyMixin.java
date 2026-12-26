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

/** Works around a race in Raid Dens' boss sync packet. */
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
            }
        }
        this.registry = copy;
    }
}
