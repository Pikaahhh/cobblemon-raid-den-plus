package dev.raiddenplus.battle.mixin;

import com.mojang.blaze3d.audio.Channel;
import dev.raiddenplus.battle.RaidMusic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Channel.class)
public class MusicChannelStartMixin implements RaidMusic.ChannelStart {
    @Unique
    private volatile long raid_den_plus$playedAt;

    @Inject(method = "play", at = @At("RETURN"))
    private void raid_den_plus$onPlayed(CallbackInfo info) {
        long now = System.nanoTime();
        if (raid_den_plus$playedAt == 0) raid_den_plus$playedAt = now;
        RaidMusic.onChannelPlayed(this, now);
    }

    @Override public long raid_den_plus$playedAt() { return raid_den_plus$playedAt; }
}
