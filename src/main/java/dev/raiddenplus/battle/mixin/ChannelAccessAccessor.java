package dev.raiddenplus.battle.mixin;

import net.minecraft.client.sounds.ChannelAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Set;

/** Every sound channel in use, for MusicCarryMixin. */
@Mixin(ChannelAccess.class)
public interface ChannelAccessAccessor {
    @Accessor("channels")
    Set<ChannelAccess.ChannelHandle> raid_den_plus$channels();
}
