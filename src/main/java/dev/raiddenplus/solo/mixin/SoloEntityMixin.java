package dev.raiddenplus.solo.mixin;

import dev.raiddenplus.solo.BattleSounds;
import dev.raiddenplus.solo.SoloTag;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.UUID;

/** Lets any entity be sent to one player only (SoloEntities, kept in memory). Such a copy is never saved, and the sounds it makes itself
 *  (steps, ambient, hurt: Entity.playSound) go to that player alone. A raid Pokémon's own sounds go out through solo.BattleSounds
 *  instead (everyone in its raid hears them, wherever they stand). */
@Mixin(Entity.class)
public abstract class SoloEntityMixin implements SoloTag {
    @Unique
    private @Nullable UUID raid_den_plus$solo;

    @Override
    public @Nullable UUID raid_den_plus$soloFor() {
        return raid_den_plus$solo;
    }

    @Override
    public void raid_den_plus$soloFor(@Nullable UUID player) {
        raid_den_plus$solo = player;
    }

    @Inject(method = "shouldBeSaved", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$notSaved(CallbackInfoReturnable<Boolean> cir) {
        if (raid_den_plus$solo != null) cir.setReturnValue(false);
    }

    @Inject(method = "playSound(Lnet/minecraft/sounds/SoundEvent;FF)V", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$heardByOne(SoundEvent sound, float volume, float pitch, CallbackInfo ci) {
        if (BattleSounds.fromEntity((Entity) (Object) this, sound, volume, pitch)) {
            ci.cancel();
            return;
        }
        if (raid_den_plus$solo == null) return;
        Entity self = (Entity) (Object) this;
        if (!(self.level() instanceof ServerLevel level)) return;
        ci.cancel();
        if (self.isSilent() || !(level.getPlayerByUUID(raid_den_plus$solo) instanceof ServerPlayer player)) return;
        double range = sound.getRange(volume);
        if (player.distanceToSqr(self) > range * range) return;
        player.connection.send(new ClientboundSoundPacket(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound), self.getSoundSource(), self.getX(), self.getY(), self.getZ(),
                volume, pitch, level.getRandom().nextLong()));
    }
}
