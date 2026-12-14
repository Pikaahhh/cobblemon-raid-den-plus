package dev.raiddenplus.battleanim.mixin;

import com.github.yajatkaul.mega_showdown.api.codec.particles.SnowStormParticle;
import dev.raiddenplus.arena.ArenaTransform;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Lengthens the battle wait of an arena Terastallization. Mega Showdown's SnowStormParticle.applyBattle asks the battle to wait
 * battle_pause seconds as its effect starts (4 in tera_init_*.json). Right after an arena hold lets a Terastallization go,
 * arena.ArenaTransform.pause turns that into ArenaTransform.TERA_PAUSE so the battle waits through the end of the sequence. Every
 * other effect keeps Mega Showdown's value.
 */
@Mixin(value = SnowStormParticle.class, remap = false)
public abstract class ArenaPauseMixin {
    @ModifyVariable(method = "applyBattle", at = @At("HEAD"), argsOnly = true, ordinal = 0, remap = false)
    private float raid_den_plus$arenaPause(float pause) {
        return ArenaTransform.pause(pause);
    }
}
