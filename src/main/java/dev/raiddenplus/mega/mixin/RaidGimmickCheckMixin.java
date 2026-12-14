package dev.raiddenplus.mega.mixin;

import com.github.yajatkaul.mega_showdown.gimmick.GimmickTurnCheck;
import dev.raiddenplus.compat.MaxChance;
import dev.raiddenplus.compat.RaidGimmicks;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Applies the raids' gimmick rules after Mega Showdown's GimmickTurnCheck.check, which runs once per battle request and decides the
 * key items that offer each gimmick (Cobblemon's cobblemon:dynamax_band for Dynamax). compat.MaxChance gives the band to the Max
 * raider whose turn it is to Dynamax and takes it from the others, and compat.RaidGimmicks removes the transformations a raider has
 * already used and Dynamax in our Tera raids. Outside our raids Mega Showdown's own check stands.
 */
@Mixin(value = GimmickTurnCheck.class, remap = false)
public class RaidGimmickCheckMixin {
    @Inject(method = "check", at = @At("TAIL"), remap = false)
    private static void raid_den_plus$raidGimmicks(ServerPlayer player, CallbackInfo info) {
        MaxChance.check(player);
        RaidGimmicks.strip(player);
    }
}
