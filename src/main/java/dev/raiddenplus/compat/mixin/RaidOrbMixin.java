package dev.raiddenplus.compat.mixin;

import com.github.yajatkaul.mega_showdown.gimmick.GimmickTurnCheck;
import dev.raiddenplus.compat.SvRaidOrb;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * In 5 star and higher raids, makes the Tera button follow the raid's Tera Orb charge (SvRaidOrb). Runs after Mega Showdown's own
 * check before each battle request.
 */
@Mixin(value = GimmickTurnCheck.class, remap = false)
public abstract class RaidOrbMixin {
    @Inject(method = "check", at = @At("TAIL"))
    private static void raid_den_plus$svRaidOrb(ServerPlayer player, CallbackInfo info) {
        SvRaidOrb.check(player);
    }
}
