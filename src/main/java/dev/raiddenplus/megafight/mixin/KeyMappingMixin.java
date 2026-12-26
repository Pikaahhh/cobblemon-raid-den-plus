package dev.raiddenplus.megafight.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import dev.raiddenplus.megafight.MegaFightKeys;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

/** Lets the Mega fight's controls share keys with other controls. */
@Mixin(KeyMapping.class)
public abstract class KeyMappingMixin {
    @Shadow
    @Final
    private static Map<String, KeyMapping> ALL;
    @Shadow
    @Final
    private static Map<InputConstants.Key, KeyMapping> MAP;

    @Inject(method = "resetMapping", at = @At("TAIL"))
    private static void raid_den_plus$shareMegaFightKeys(CallbackInfo ci) {
        for (KeyMapping mine : MegaFightKeys.keys) {
            if (mine.isUnbound()) continue;
            InputConstants.Key key = KeyBindingHelper.getBoundKeyOf(mine);
            if (MAP.get(key) != mine) continue;
            KeyMapping other = null;
            for (KeyMapping mapping : ALL.values()) {
                if (mapping != mine && !MegaFightKeys.is(mapping) && mapping.same(mine)) other = mapping;
            }
            if (other != null) MAP.put(key, other);
        }
    }
}
