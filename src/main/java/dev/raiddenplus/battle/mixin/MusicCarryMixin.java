package dev.raiddenplus.battle.mixin;

import com.google.common.collect.Multimap;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battle.RaidMusic;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.sounds.SoundSource;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import java.util.Map;

/** Keeps a fight's music playing while the sound engine stops everything else as the level changes. */
@Mixin(SoundEngine.class)
public abstract class MusicCarryMixin {
    @Shadow
    @Final
    private ChannelAccess channelAccess;
    @Shadow
    @Final
    private Map<SoundInstance, ChannelAccess.ChannelHandle> instanceToChannel;
    @Shadow
    @Final
    private Multimap<SoundSource, SoundInstance> instanceBySource;
    @Shadow
    @Final
    private List<TickableSoundInstance> tickingSounds;
    @Shadow
    @Final
    private Map<SoundInstance, Integer> soundDeleteTime;
    @Unique
    private SoundInstance raid_den_plus$kept;
    @Unique
    private ChannelAccess.ChannelHandle raid_den_plus$keptOn;
    @Unique
    private Integer raid_den_plus$keptFor;

    @Inject(method = "stopAll", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sounds/SoundEngineExecutor;flush()V", shift = At.Shift.AFTER))
    private void raid_den_plus$take(CallbackInfo info) {
        SoundInstance music = RaidMusic.carried();
        ChannelAccess.ChannelHandle handle = music == null ? null : instanceToChannel.remove(music);
        if (handle == null) return;
        if (!((ChannelAccessAccessor) channelAccess).raid_den_plus$channels().remove(handle)) return;
        raid_den_plus$kept = music;
        raid_den_plus$keptOn = handle;
        raid_den_plus$keptFor = soundDeleteTime.get(music);
    }

    @Inject(method = "stopAll", at = @At("TAIL"))
    private void raid_den_plus$putBack(CallbackInfo info) {
        SoundInstance music = raid_den_plus$kept;
        if (music == null) return;
        ((ChannelAccessAccessor) channelAccess).raid_den_plus$channels().add(raid_den_plus$keptOn);
        instanceToChannel.put(music, raid_den_plus$keptOn);
        instanceBySource.put(music.getSource(), music);
        if (raid_den_plus$keptFor != null) soundDeleteTime.put(music, raid_den_plus$keptFor);
        if (music instanceof TickableSoundInstance ticking) tickingSounds.add(ticking);
        RaidDenPlus.LOGGER.debug("{} plays on through the level change", music.getLocation());
        raid_den_plus$kept = null;
        raid_den_plus$keptOn = null;
    }
}
